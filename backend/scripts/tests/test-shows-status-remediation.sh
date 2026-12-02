#!/usr/bin/env bash
# Tests for the guarded shows.status remediation SQL and its apply script.
# Uses a fake mysql client. No production connection, no DDL/DML executed.
set -euo pipefail

ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")/../../.." && pwd)"
SQL="$ROOT/backend/database/repair/production-shows-status-remediation.sql"
APPLY="$ROOT/backend/scripts/apply-shows-status-remediation.sh"
TMP="$(mktemp -d)"
trap 'rm -rf "$TMP"' EXIT
BIN="$TMP/bin"
mkdir -p "$BIN"

cat > "$BIN/mysql" <<'SH'
#!/usr/bin/env bash
set -euo pipefail
query=""
args=("$@")
for ((i = 0; i < ${#args[@]}; i++)); do
  if [ "${args[$i]}" = "-e" ] && [ $((i + 1)) -lt ${#args[@]} ]; then
    query="${args[$((i + 1))]}"
  fi
done
if [ -n "$query" ]; then
  printf '%s\n' "$query" >> "${FAKE_QUERY_LOG:?}"
  printf '%s\n' "${FAKE_VERIFY_RESULT:-1}"
else
  cat > "${FAKE_SQL_CAPTURE:?}"
fi
exit "${FAKE_MYSQL_EXIT:-0}"
SH
chmod +x "$BIN/mysql"

PASSWORD_SENTINEL="S3cretShouldNeverAppear"
export PROD_DB_USER="recon_test_user"
export PROD_DB_PASSWORD="$PASSWORD_SENTINEL"
export MYSQL_BIN="$BIN/mysql"

PASSED=0
FAILED=0
pass() { printf 'PASS: %s\n' "$1"; PASSED=$((PASSED + 1)); }
fail() { printf 'FAIL: %s\n' "$1"; FAILED=$((FAILED + 1)); }
expect_contains() { case "$1" in *"$2"*) pass "$3" ;; *) fail "$3 (missing '$2')" ;; esac; }

run_apply() {
  local out="$1"
  shift
  local rc=0
  if "$@" > "$out" 2>&1; then rc=0; else rc=$?; fi
  return "$rc"
}

echo '===== 1. Remediation SQL is narrow, guarded and additive ====='
if [ -f "$SQL" ]; then pass 'remediation SQL exists'; else fail 'remediation SQL missing'; fi

alter_count="$(grep -c 'ALTER TABLE shows MODIFY COLUMN status ENUM(' "$SQL" || true)"
if [ "$alter_count" -eq 1 ]; then pass 'exactly one targeted ALTER statement'; else fail "ALTER count=$alter_count"; fi

if grep -qF 'CHAR(39)' "$SQL" && grep -qF 'CONCAT(' "$SQL"; then
  pass 'dynamic SQL builds ENUM quotes with CHAR(39)/CONCAT'
else
  fail 'dynamic SQL does not use CHAR(39)/CONCAT'
fi

# Regression guard for the production ERROR 1054: with ANSI_QUOTES, "..." is
# an identifier, so executable SQL must never use double-quoted literals.
if grep -v '^[[:space:]]*--' "$SQL" | grep -q '"'; then
  fail 'remediation SQL contains double-quoted literals (ANSI_QUOTES hazard)'
else
  pass 'remediation SQL avoids double-quoted literals (ANSI_QUOTES safe)'
fi

if grep -v '^[[:space:]]*--' "$SQL" | grep -qF 'LOCATE("'; then
  fail 'fragile double-quoted LOCATE expression returned'
else
  pass 'no double-quoted LOCATE expression'
fi

for value in CANCELLED COMPLETED EXPIRED SCHEDULED ARCHIVED; do
  if grep -qF "'$value'" "$SQL"; then pass "value $value present"; else fail "value $value missing"; fi
done

if grep -qF "') NULL'" "$SQL"; then
  pass 'generated ALTER preserves NULL nullability'
else
  fail 'generated ALTER does not preserve NULL nullability'
fi

for destructive in DROP TRUNCATE DELETE UPDATE INSERT REPLACE CREATE; do
  if grep -qiE "\\b$destructive\\b" "$SQL"; then fail "destructive keyword $destructive present"; else pass "no $destructive statement"; fi
done

expect_contains "$(cat "$SQL")" 'INFORMATION_SCHEMA.COLUMNS' 'guard reads INFORMATION_SCHEMA.COLUMNS'
expect_contains "$(cat "$SQL")" "TABLE_NAME = 'shows'" 'guard pins table shows'
expect_contains "$(cat "$SQL")" "COLUMN_NAME = 'status'" 'guard pins column status'
expect_contains "$(cat "$SQL")" 'IS_NULLABLE' 'guard checks nullability'
expect_contains "$(cat "$SQL")" '@current_nullable = '"'"'YES'"'"'' 'guard requires nullable column'
expect_contains "$(cat "$SQL")" 'GUARD REFUSED' 'guard has an explicit refusal branch'
expect_contains "$(cat "$SQL")" 'already present' 'guard is idempotent when ARCHIVED exists'
for token in PREPARE EXECUTE DEALLOCATE; do
  expect_contains "$(cat "$SQL")" "$token" "guard uses $token"
done

echo '===== 2. Apply script rejects unsafe targets ====='
run_apply "$TMP/out" env PROD_DB_URL="jdbc:mysql://evil.example.com:22727/defaultdb" bash "$APPLY" "$SQL" \
  && fail 'wrong host accepted' || pass 'wrong host rejected'
expect_contains "$(cat "$TMP/out")" 'unexpected database host' 'wrong host reports precise error'

run_apply "$TMP/out" env PROD_DB_URL="jdbc:mysql://mysql-35843000-srhcinepass.i.aivencloud.com:3306/defaultdb" bash "$APPLY" "$SQL" \
  && fail 'wrong port accepted' || pass 'wrong port rejected'
expect_contains "$(cat "$TMP/out")" 'unexpected database port' 'wrong port reports precise error'

run_apply "$TMP/out" env PROD_DB_URL="jdbc:mysql://mysql-35843000-srhcinepass.i.aivencloud.com:22727/otherdb" bash "$APPLY" "$SQL" \
  && fail 'wrong database accepted' || pass 'wrong database rejected'
expect_contains "$(cat "$TMP/out")" 'unexpected database name' 'wrong database reports precise error'

run_apply "$TMP/out" env PROD_DB_URL="jdbc:mysql://mysql-35843000-srhcinepass.i.aivencloud.com:22727/defaultdb" bash "$APPLY" "$TMP/missing.sql" \
  && fail 'missing SQL file accepted' || pass 'missing SQL file rejected'
expect_contains "$(cat "$TMP/out")" 'not found' 'missing SQL file reports precise error'

echo '===== 3. Apply script applies exactly the approved SQL and verifies ====='
export PROD_DB_URL="jdbc:mysql://mysql-35843000-srhcinepass.i.aivencloud.com:22727/defaultdb"
export FAKE_SQL_CAPTURE="$TMP/captured.sql"
export FAKE_QUERY_LOG="$TMP/queries.log"
export FAKE_VERIFY_RESULT=1
rm -f "$FAKE_SQL_CAPTURE" "$FAKE_QUERY_LOG"

if run_apply "$TMP/out" bash "$APPLY" "$SQL"; then pass 'apply succeeds with verified post-condition'; else fail 'apply failed on happy path'; fi
if [ -f "$FAKE_SQL_CAPTURE" ] && cmp -s "$SQL" "$FAKE_SQL_CAPTURE"; then
  pass 'apply streams exactly the approved remediation SQL'
else
  fail 'apply did not stream the approved SQL unchanged'
fi
if [ -f "$FAKE_QUERY_LOG" ] && grep -qF "COLUMN_NAME='status'" "$FAKE_QUERY_LOG" \
   && grep -qF "'ARCHIVED'" "$FAKE_QUERY_LOG"; then
  pass 'post-condition verifies the ARCHIVED value'
else
  fail 'post-condition query missing or incomplete'
fi
if grep -qF "$PASSWORD_SENTINEL" "$TMP/out"; then fail 'password leaked to output'; else pass 'password is not printed'; fi

echo '===== 4. Apply script fails closed when the post-condition is not met ====='
export FAKE_VERIFY_RESULT=0
rm -f "$FAKE_SQL_CAPTURE" "$FAKE_QUERY_LOG"
if run_apply "$TMP/out" bash "$APPLY" "$SQL"; then
  fail 'apply accepted failed post-condition'
else
  pass 'apply rejects failed post-condition'
fi
expect_contains "$(cat "$TMP/out")" 'post-condition failed' 'failed post-condition reports precise error'

echo '===== 5. Shell syntax ====='
if bash -n "$APPLY"; then pass 'apply script passes bash -n'; else fail 'apply script syntax error'; fi

printf '\nTOTAL: %d passed, %d failed\n' "$PASSED" "$FAILED"
if [ "$FAILED" -gt 0 ]; then exit 1; fi
