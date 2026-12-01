#!/usr/bin/env bash
# Automated tests for backend/scripts/production-db-checks.sh.
#
# Uses a simulated mysql client (no production connection, no DDL/DML) to
# exercise every read-only check mode and all TLS failure paths.
set -euo pipefail

ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")/../../.." && pwd)"
CHECKS="$ROOT/backend/scripts/production-db-checks.sh"
TMP="$(mktemp -d)"
trap 'rm -rf "$TMP"' EXIT
BIN="$TMP/bin"
mkdir -p "$BIN"

export FAKE_LOG="$TMP/mysql.log"
export FAKE_OPTMODE_LOG="$TMP/optmode.log"
: > "$FAKE_LOG"
: > "$FAKE_OPTMODE_LOG"

export PROD_DB_URL="jdbc:mysql://mysql-35843000-srhcinepass.i.aivencloud.com:22727/defaultdb"
export PROD_DB_USER="checks_test_user"
export PROD_DB_PASSWORD="ChecksTestPass!456"

PASSED=0
FAILED=0
RUN_OUT=""
RUN_RC=0

pass() { printf 'PASS: %s\n' "$1"; PASSED=$((PASSED + 1)); }
fail() { printf 'FAIL: %s\n' "$1"; FAILED=$((FAILED + 1)); }

write_fake_mysql() {
  cat > "$BIN/mysql" <<'FAKE'
#!/usr/bin/env bash
set -u
printf '%s\n' "$*" >> "$FAKE_LOG"

for a in "$@"; do
  case "$a" in
    --defaults-extra-file=*)
      f="${a#--defaults-extra-file=}"
      printf '%s\n' "$(stat -c '%a' "$f" 2>/dev/null || echo unknown)" >> "$FAKE_OPTMODE_LOG"
      ;;
  esac
done

sql=""
for a in "$@"; do
  case "$a" in
    SELECT*|SHOW*) sql="$a" ;;
  esac
done

case "${FAKE_SCENARIO:-success}" in
  connection_failure)
    echo "ERROR 2002 (HY000): Can't connect to MySQL server" >&2
    exit 1
    ;;
  bad_credentials)
    echo "ERROR 1045 (28000): Access denied for user 'checks_test_user'" >&2
    exit 1
    ;;
esac

if [ -n "$sql" ]; then
  case "$sql" in
    *"SHOW SESSION STATUS"*)
      case "${FAKE_SCENARIO:-success}" in
        empty_tls)
          printf 'IDENTITY\tdefaultdb\tmysql-35843000-3\t22727\t8.4.8\t%s@%%\n' "$PROD_DB_USER"
          printf 'Ssl_version\t\n'
          printf 'Ssl_cipher\t\n'
          ;;
        no_tls_rows)
          printf 'IDENTITY\tdefaultdb\tmysql-35843000-3\t22727\t8.4.8\t%s@%%\n' "$PROD_DB_USER"
          ;;
        unexpected)
          printf 'unexpected-column\tunexpected-value\n'
          ;;
        wrong_identity)
          printf 'IDENTITY\totherdb\tother-host\t3306\t8.0.36\t%s@%%\n' "$PROD_DB_USER"
          printf 'Ssl_version\tTLSv1.2\n'
          printf 'Ssl_cipher\tTLS_AES_256_GCM_SHA384\n'
          ;;
        secret_echo)
          printf 'IDENTITY\tdefaultdb\tmysql-35843000-3\t22727\t8.4.8\t%s@%%\n' "$PROD_DB_USER"
          printf 'Ssl_version\tTLSv1.3\n'
          printf 'Ssl_cipher\tTLS_AES_128_GCM_SHA256\n'
          printf 'DEBUG password=%s url=%s user=%s\n' "$PROD_DB_PASSWORD" "$PROD_DB_URL" "$PROD_DB_USER"
          ;;
        *)
          printf 'IDENTITY\tdefaultdb\tmysql-35843000-3\t22727\t8.4.8\t%s@%%\n' "$PROD_DB_USER"
          printf 'Ssl_version\tTLSv1.3\n'
          printf 'Ssl_cipher\tTLS_AES_128_GCM_SHA256\n'
          ;;
      esac
      ;;
    *"INFORMATION_SCHEMA.TABLE_CONSTRAINTS"*)
      printf 'users\t1\nbookings\t1\ntickets\t1\nshows\t1\n'
      ;;
    *"INFORMATION_SCHEMA.TABLES"*"schema_migrations"*)
      printf '1\n'
      ;;
    *"INFORMATION_SCHEMA.COLUMNS"*)
      printf ''
      ;;
    *"schema_migrations"*)
      printf '0\n'
      ;;
    *"booking_seats"*"seat_number IS NULL"*)
      n=0
      [ "${FAKE_SCENARIO:-success}" = "conflict_violation" ] && n=2
      printf 'booking_seats.seat_number IS NULL\t%s\n' "$n"
      ;;
    *"seats"*"show_id IS NULL"*)
      n=0
      [ "${FAKE_SCENARIO:-success}" = "conflict_violation" ] && n=1
      printf 'seats.show_id IS NULL\t%s\n' "$n"
      ;;
    *"support_tickets"*"version IS NULL OR version < 0"*)
      n=0
      [ "${FAKE_SCENARIO:-success}" = "conflict_violation" ] && n=3
      printf 'support_tickets.version NULL or negative\t%s\n' "$n"
      ;;
    *)
      printf ''
      ;;
  esac
else
  cat > /dev/null
fi
FAKE
  chmod +x "$BIN/mysql"
}
write_fake_mysql
export PATH="$BIN:$PATH"

run_mode() {
  local mode="$1" scenario="$2"
  RUN_RC=0
  if RUN_OUT="$(FAKE_SCENARIO="$scenario" bash "$CHECKS" "$mode" 2>&1)"; then
    RUN_RC=0
  else
    RUN_RC=$?
  fi
}

run_conflict_sql() {
  local file="$1" scenario="${2:-success}"
  RUN_RC=0
  if RUN_OUT="$(FAKE_SCENARIO="$scenario" PROD_DB_CONFLICT_SQL="$file" bash "$CHECKS" conflict-checks 2>&1)"; then
    RUN_RC=0
  else
    RUN_RC=$?
  fi
}

expect_zero() {
  if [ "$RUN_RC" -eq 0 ]; then pass "$1"; else fail "$1 (rc=$RUN_RC output=$RUN_OUT)"; fi
}
expect_nonzero() {
  if [ "$RUN_RC" -ne 0 ]; then pass "$1"; else fail "$1 (expected non-zero)"; fi
}
expect_contains() {
  case "$RUN_OUT" in
    *"$2"*) pass "$1" ;;
    *) fail "$1 (missing '$2')" ;;
  esac
}
expect_not_contains() {
  case "$RUN_OUT" in
    *"$2"*) fail "$1 (unexpected '$2')" ;;
    *) pass "$1" ;;
  esac
}

echo "===== 1. Successful TLSv1.3 connection ====="
run_mode identity-tls success
expect_zero "successful TLSv1.3 connection exits 0"
expect_contains "successful TLSv1.3 reports TLS verified" "TLS verified"
expect_contains "successful TLSv1.3 reports Ssl_version" "Ssl_version: TLSv1.3"

echo "===== 2. SQL output containing BOTH TLS variables ====="
expect_contains "Ssl_cipher is parsed from the same output" "Ssl_cipher: TLS_AES_128_GCM_SHA256"
expect_contains "identity row is parsed" "database=defaultdb"

echo "===== 3. Empty TLS status ====="
run_mode identity-tls empty_tls
expect_nonzero "empty TLS status exits non-zero"
expect_contains "empty TLS status has precise message" "Ssl_version is empty"
expect_contains "empty TLS status prints complete diagnostic output" "IDENTITY"

echo "===== 4. No TLS rows returned ====="
run_mode identity-tls no_tls_rows
expect_nonzero "no TLS rows exits non-zero"
expect_contains "no TLS rows has precise message" "Ssl_version is empty"
expect_contains "no TLS rows prints the query output" "Ssl_version:"

echo "===== 5. Connection failure ====="
run_mode identity-tls connection_failure
expect_nonzero "connection failure exits non-zero"
expect_contains "connection failure is precise" "identity/TLS query failed"

echo "===== 6. Unexpected query output ====="
run_mode identity-tls unexpected
expect_nonzero "unexpected output exits non-zero"
expect_contains "unexpected output is precise" "database identity mismatch"

echo "===== 7. Wrong identity ====="
run_mode identity-tls wrong_identity
expect_nonzero "wrong identity exits non-zero"
expect_contains "wrong identity is precise" "database identity mismatch"

echo "===== 8. Missing credentials ====="
before_lines="$(wc -l < "$FAKE_LOG")"
saved_password="$PROD_DB_PASSWORD"
unset PROD_DB_PASSWORD
run_mode identity-tls success
export PROD_DB_PASSWORD="$saved_password"
expect_nonzero "missing password exits non-zero"
expect_contains "missing password is precise" "PROD_DB_PASSWORD is missing or empty"
after_lines="$(wc -l < "$FAKE_LOG")"
if [ "$before_lines" = "$after_lines" ]; then pass "missing password makes no mysql call"; else fail "missing password made a mysql call"; fi

echo "===== 9. Single session, flags and option-file mode ====="
: > "$FAKE_LOG"
: > "$FAKE_OPTMODE_LOG"
run_mode identity-tls success
expect_zero "single-session test succeeds"
mysql_calls="$(wc -l < "$FAKE_LOG")"
if [ "$mysql_calls" = "1" ]; then pass "identity and TLS use ONE mysql invocation"; else fail "expected 1 mysql invocation, got $mysql_calls"; fi
if grep -qF -- "--protocol=TCP" "$FAKE_LOG"; then pass "--protocol=TCP present"; else fail "--protocol=TCP missing"; fi
if grep -qF -- "--ssl-mode=REQUIRED" "$FAKE_LOG"; then pass "--ssl-mode=REQUIRED present"; else fail "--ssl-mode=REQUIRED missing"; fi
if grep -qF -- "--connect-timeout=10" "$FAKE_LOG"; then pass "--connect-timeout=10 present"; else fail "--connect-timeout=10 missing"; fi
if grep -qF -- "SHOW SESSION STATUS WHERE Variable_name IN ('Ssl_version','Ssl_cipher')" "$FAKE_LOG"; then pass "single SHOW SESSION STATUS query used"; else fail "SHOW SESSION STATUS query missing"; fi
opt_mode="$(sed -n '1p' "$FAKE_OPTMODE_LOG")"
if [ -z "$opt_mode" ]; then
  fail "credentials option file was never passed to mysql"
else
  case "$(uname -s)" in
    MINGW*|MSYS*|CYGWIN*)
      # Windows filesystems do not enforce POSIX mode bits (mktemp itself
      # reports 644 here), so verify the restrictive chmod call in source.
      if grep -qF 'chmod 600 "$OPTFILE"' "$CHECKS"; then
        pass "chmod 600 enforced in source (POSIX bits unavailable on this FS; client saw mode $opt_mode)"
      else
        fail "chmod 600 missing from source"
      fi
      ;;
    *)
      if [ "$opt_mode" = "600" ]; then pass "credentials option file is mode 600"; else fail "option file mode was '$opt_mode'"; fi
      ;;
  esac
fi

echo "===== 10. Secrets are never printed ====="
run_mode identity-tls success
expect_not_contains "password not printed" "$PROD_DB_PASSWORD"
expect_not_contains "JDBC URL not printed" "$PROD_DB_URL"
expect_not_contains "user not printed" "$PROD_DB_USER"
run_mode identity-tls secret_echo
expect_zero "client echoing secrets still succeeds"
expect_contains "echoed password is redacted" "<redacted-password>"
expect_contains "echoed URL is redacted" "<redacted-url>"
expect_not_contains "echoed password not leaked" "$PROD_DB_PASSWORD"
expect_not_contains "echoed URL not leaked" "$PROD_DB_URL"

echo "===== 11. set -euo pipefail and no nested bash -c ====="
if grep -qF 'set -euo pipefail' "$CHECKS"; then pass "script enables set -euo pipefail"; else fail "script lacks set -euo pipefail"; fi
if grep -qF "bash -c '" "$CHECKS"; then fail "nested bash -c single quotes found"; else pass "no nested bash -c single quotes"; fi
if grep -qF 'awk ' "$CHECKS" || grep -qF 'cut ' "$CHECKS" || grep -qF 'sed ' "$CHECKS"; then fail "external text utilities used"; else pass "no awk/cut/sed in check script"; fi
RUN_RC=0
if RUN_OUT="$(FAKE_SCENARIO=success bash -u "$CHECKS" identity-tls 2>&1)"; then RUN_RC=0; else RUN_RC=$?; fi
expect_zero "runs under bash -u"
expect_not_contains "no unbound-variable error" "unbound variable"

echo "===== 12. Invalid target is rejected ====="
saved_url="$PROD_DB_URL"
export PROD_DB_URL="jdbc:mysql://wrong.example.invalid:3306/wrongdb"
run_mode identity-tls success
export PROD_DB_URL="$saved_url"
expect_nonzero "unexpected host exits non-zero"
expect_contains "unexpected host is precise" "unexpected database host"

echo "===== 13. Read-only guarantee ====="
if grep -iE '^[[:space:]]*(CREATE|ALTER|DROP|INSERT|UPDATE|DELETE|REPLACE|TRUNCATE)[[:space:]]' "$CHECKS"; then
  fail "check script contains a DDL/DML statement"
else
  pass "check script contains no DDL/DML statement"
fi
if grep -qF 'production-schema-repair.sql' "$CHECKS"; then fail "repair SQL referenced by check script"; else pass "repair SQL not referenced by check script"; fi

echo "===== 14. All other read-only modes ====="
for mode in repair-preflight baseline prerequisites conflicts duplicates orphans blockers migration-preflight migration-baseline repair-verify conflict-checks; do
  run_mode "$mode" success
  expect_zero "mode $mode exits 0"
done

echo "===== 15. Shared migration runner hardening ====="
RUNNER="$ROOT/backend/scripts/run-migrations.sh"
if grep -qF -- '--protocol=TCP' "$RUNNER" && grep -qF -- '--ssl-mode=REQUIRED' "$RUNNER"; then
  pass "migration runner enforces TCP + TLS"
else
  fail "migration runner lacks TCP/TLS flags"
fi
if grep -qF -- '--defaults-extra-file=' "$RUNNER" && grep -qF 'chmod 600 "$OPTFILE"' "$RUNNER"; then
  pass "migration runner uses a mode-0600 option file"
else
  fail "migration runner lacks secure option file"
fi
if grep -qF 'MYSQL_PWD' "$RUNNER"; then
  fail "migration runner still uses MYSQL_PWD"
else
  pass "migration runner no longer uses MYSQL_PWD"
fi

echo "===== 16. Read-only conflict validation (allowlisted SELECTs only) ====="
CONFLICT_SQL="$ROOT/backend/database/repair/production-conflict-readonly-checks.sql"
if [ -f "$CONFLICT_SQL" ]; then pass "conflict validation SQL exists"; else fail "conflict validation SQL missing"; fi
if grep -iE '^[[:space:]]*(CREATE|ALTER|DROP|INSERT|UPDATE|DELETE|REPLACE|TRUNCATE|GRANT|REVOKE|PREPARE|EXECUTE|SET)[[:space:]]' "$CONFLICT_SQL"; then
  fail "conflict validation SQL file contains DDL/DML"
else
  pass "conflict validation SQL file is SELECT-only"
fi

: > "$FAKE_LOG"
run_mode conflict-checks success
expect_zero "conflict-checks exits 0 when all counts are zero"
expect_contains "seat_number count printed" "booking_seats.seat_number IS NULL = 0"
expect_contains "show_id count printed" "seats.show_id IS NULL = 0"
expect_contains "version count printed" "support_tickets.version IS NULL OR version < 0 = 0"
expect_contains "success message printed" "All three read-only conflict validations returned 0"
mysql_calls="$(wc -l < "$FAKE_LOG")"
if [ "$mysql_calls" = "4" ]; then pass "identity/TLS + exactly three data queries (4 calls)"; else fail "expected 4 mysql calls, got $mysql_calls"; fi
first_call="$(sed -n '1p' "$FAKE_LOG")"
case "$first_call" in
  *"SHOW SESSION STATUS"*) pass "identity/TLS verified before any data query" ;;
  *) fail "first mysql call was not the identity/TLS probe" ;;
esac
if grep -qF -- "--protocol=TCP" "$FAKE_LOG" && grep -qF -- "--ssl-mode=REQUIRED" "$FAKE_LOG"; then
  pass "conflict checks enforce TCP + TLS"
else
  fail "conflict checks lack TCP/TLS flags"
fi
expect_not_contains "password not printed by conflict checks" "$PROD_DB_PASSWORD"
expect_not_contains "JDBC URL not printed by conflict checks" "$PROD_DB_URL"

run_mode conflict-checks conflict_violation
expect_nonzero "conflict-checks fails on non-zero offending rows"
expect_contains "seat_number violation count is exact" "booking_seats.seat_number IS NULL = 2"
expect_contains "show_id violation count is exact" "seats.show_id IS NULL = 1"
expect_contains "version violation count is exact" "support_tickets.version IS NULL OR version < 0 = 3"
expect_contains "failure names the unexpected counts" "unexpected non-zero counts"

cat > "$TMP/ddl.sql" <<'SQL'
SELECT 'booking_seats.seat_number IS NULL' AS check_name, COUNT(*) AS offending_rows FROM booking_seats WHERE seat_number IS NULL;
ALTER TABLE seats ADD COLUMN evil INT;
SELECT 'seats.show_id IS NULL' AS check_name, COUNT(*) AS offending_rows FROM seats WHERE show_id IS NULL;
SQL
before_calls="$(wc -l < "$FAKE_LOG")"
run_conflict_sql "$TMP/ddl.sql"
after_calls="$(wc -l < "$FAKE_LOG")"
expect_nonzero "DDL in conflict SQL is rejected"
expect_contains "DDL rejection names the allowlist" "not one of the three approved SELECTs"
if [ "$before_calls" = "$after_calls" ]; then pass "DDL rejected before any mysql call"; else fail "DDL file caused a mysql call before rejection"; fi

cat > "$TMP/dml.sql" <<'SQL'
SELECT 'booking_seats.seat_number IS NULL' AS check_name, COUNT(*) AS offending_rows FROM booking_seats WHERE seat_number IS NULL;
UPDATE seats SET show_id = 1;
SELECT 'seats.show_id IS NULL' AS check_name, COUNT(*) AS offending_rows FROM seats WHERE show_id IS NULL;
SQL
run_conflict_sql "$TMP/dml.sql"
expect_nonzero "DML in conflict SQL is rejected"
expect_contains "DML rejection names the allowlist" "not one of the three approved SELECTs"

cat > "$TMP/extra.sql" <<'SQL'
SELECT 'booking_seats.seat_number IS NULL' AS check_name, COUNT(*) AS offending_rows FROM booking_seats WHERE seat_number IS NULL;
SELECT 'seats.show_id IS NULL' AS check_name, COUNT(*) AS offending_rows FROM seats WHERE show_id IS NULL;
SELECT 'support_tickets.version NULL or negative' AS check_name, COUNT(*) AS offending_rows FROM support_tickets WHERE version IS NULL OR version < 0;
SELECT 1;
SQL
run_conflict_sql "$TMP/extra.sql"
expect_nonzero "extra fourth statement is rejected"
expect_contains "extra statement reports the exact count" "must contain exactly 3 statements (found 4)"

cat > "$TMP/reordered.sql" <<'SQL'
SELECT 'seats.show_id IS NULL' AS check_name, COUNT(*) AS offending_rows FROM seats WHERE show_id IS NULL;
SELECT 'booking_seats.seat_number IS NULL' AS check_name, COUNT(*) AS offending_rows FROM booking_seats WHERE seat_number IS NULL;
SELECT 'support_tickets.version NULL or negative' AS check_name, COUNT(*) AS offending_rows FROM support_tickets WHERE version IS NULL OR version < 0;
SQL
run_conflict_sql "$TMP/reordered.sql"
expect_nonzero "reordered approved statements are rejected"
expect_contains "reorder rejection is explicit" "statement 1 is not one of the three approved SELECTs"

cat > "$TMP/wrong-table.sql" <<'SQL'
SELECT 'booking_seats.seat_number IS NULL' AS check_name, COUNT(*) AS offending_rows FROM booking_seats WHERE seat_number IS NULL;
SELECT 'seats.show_id IS NULL' AS check_name, COUNT(*) AS offending_rows FROM users WHERE show_id IS NULL;
SELECT 'support_tickets.version NULL or negative' AS check_name, COUNT(*) AS offending_rows FROM support_tickets WHERE version IS NULL OR version < 0;
SQL
run_conflict_sql "$TMP/wrong-table.sql"
expect_nonzero "SELECT against an unapproved table is rejected"
expect_contains "unapproved SELECT names the allowlist" "not one of the three approved SELECTs"

run_conflict_sql "$TMP/does-not-exist.sql"
expect_nonzero "missing conflict SQL file is rejected"
expect_contains "missing file is precise" "read-only conflict SQL file not found"

printf '\nTOTAL: %d passed, %d failed\n' "$PASSED" "$FAILED"
if [ "$FAILED" -gt 0 ]; then exit 1; fi
