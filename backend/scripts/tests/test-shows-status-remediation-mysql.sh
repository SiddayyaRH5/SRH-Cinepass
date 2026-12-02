#!/usr/bin/env bash
# Integration test for the guarded shows.status ENUM remediation.
#
# Runs against a DISPOSABLE MySQL 8.4 container only. It never reads a real
# database URL and the apply-script wrapper can only reach the container, so
# production/Aiven is unreachable from this test.
#
# Coverage:
#   * reproduces the production ERROR 1054 caused by ANSI_QUOTES + "..." literals
#   * applies the corrected SQL and verifies all five ENUM values
#   * verifies the column stays nullable and existing rows are unchanged
#   * verifies a second execution is idempotent
#   * verifies an unexpected column definition is refused, not altered
#   * verifies the same SQL works with an empty sql_mode as well
set -euo pipefail

ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")/../../.." && pwd)"
SQL="$ROOT/backend/database/repair/production-shows-status-remediation.sql"
APPLY="$ROOT/backend/scripts/apply-shows-status-remediation.sh"
IMAGE="${MYSQL_TEST_IMAGE:-mysql:8.4}"
# Disposable container password, generated per run. It is never printed and
# only exists for the lifetime of the throw-away container.
ROOT_PW="srh_${RANDOM}_${RANDOM}_$(date +%s)"
DB="testdb"

PASSED=0
FAILED=0
pass() { printf 'PASS: %s\n' "$1"; PASSED=$((PASSED + 1)); }
fail() { printf 'FAIL: %s\n' "$1"; FAILED=$((FAILED + 1)); }
expect_eq() { if [ "$1" = "$2" ]; then pass "$3"; else fail "$3 (expected '$2', got '$1')"; fi; }
expect_contains() { case "$1" in *"$2"*) pass "$3" ;; *) fail "$3 (missing '$2')" ;; esac; }

if ! command -v docker >/dev/null 2>&1 || ! docker info >/dev/null 2>&1; then
  echo "SKIP: docker is unavailable; MySQL 8.4 integration test not run"
  exit 0
fi

TMP="$(mktemp -d)"
CONTAINER="srh-enum-test-$$-$RANDOM"
cleanup() {
  docker rm -f "$CONTAINER" >/dev/null 2>&1 || true
  rm -rf "$TMP"
}
trap cleanup EXIT

echo "===== 1. Start disposable MySQL 8.4 with ANSI_QUOTES ====="
# ANSI_QUOTES is the production-relevant mode: it makes "..." an identifier.
if docker run -d --name "$CONTAINER" \
    -e MYSQL_ROOT_PASSWORD="$ROOT_PW" -e MYSQL_DATABASE="$DB" \
    "$IMAGE" --sql-mode=ANSI_QUOTES >/dev/null 2>&1; then
  pass "started $IMAGE with sql_mode=ANSI_QUOTES"
else
  fail "could not start $IMAGE"
  printf '\nTOTAL: %d passed, %d failed\n' "$PASSED" "$FAILED"
  exit 1
fi

# `mysqladmin ping` returns 0 even on access denied, so require a real query.
ready=0
for _ in $(seq 1 180); do
  if docker exec "$CONTAINER" mysql -uroot -p"$ROOT_PW" -N -e "SELECT 1" >/dev/null 2>&1; then
    ready=1
    break
  fi
  sleep 1
done
if [ "$ready" = 1 ]; then pass 'MySQL accepted an authenticated query'; else fail 'MySQL did not become ready'; fi
if [ "$ready" != 1 ]; then
  docker logs "$CONTAINER" 2>&1 | tail -30 || true
  printf '\nTOTAL: %d passed, %d failed\n' "$PASSED" "$FAILED"
  exit 1
fi

mysql_exec() {
  docker exec -i "$CONTAINER" mysql -uroot -p"$ROOT_PW" --batch --skip-column-names "$DB" "$@"
}
mysql_file() {
  docker exec -i "$CONTAINER" mysql -uroot -p"$ROOT_PW" --batch --skip-column-names "$DB" < "$1"
}

create_four_value_table() {
  mysql_exec <<'SQL'
DROP TABLE IF EXISTS shows;
CREATE TABLE shows (
  id BIGINT NOT NULL AUTO_INCREMENT PRIMARY KEY,
  status ENUM('CANCELLED','COMPLETED','EXPIRED','SCHEDULED') NULL
);
INSERT INTO shows (status) VALUES ('SCHEDULED'), (NULL), ('CANCELLED');
SQL
}

column_type() {
  mysql_exec -e "SELECT COLUMN_TYPE FROM INFORMATION_SCHEMA.COLUMNS WHERE TABLE_SCHEMA=DATABASE() AND TABLE_NAME='shows' AND COLUMN_NAME='status';"
}
column_nullable() {
  mysql_exec -e "SELECT IS_NULLABLE FROM INFORMATION_SCHEMA.COLUMNS WHERE TABLE_SCHEMA=DATABASE() AND TABLE_NAME='shows' AND COLUMN_NAME='status';"
}

create_four_value_table
expect_eq "$(column_type)" "enum('CANCELLED','COMPLETED','EXPIRED','SCHEDULED')" 'fixture starts as the production four-value ENUM'
expect_eq "$(column_nullable)" 'YES' 'fixture starts nullable'

echo "===== 2. Reproduce the exact production ERROR 1054 ====="
cat > "$TMP/broken-ansi-quotes.sql" <<'SQL'
SET @current_type = (
    SELECT COLUMN_TYPE
    FROM INFORMATION_SCHEMA.COLUMNS
    WHERE TABLE_SCHEMA = DATABASE()
      AND TABLE_NAME = 'shows'
      AND COLUMN_NAME = 'status'
);
SET @has_archived = LOCATE("'ARCHIVED'", IFNULL(@current_type, '')) > 0;
SELECT @has_archived;
SQL

set +e
broken_out="$(mysql_file "$TMP/broken-ansi-quotes.sql" 2>&1)"
broken_rc=$?
set -e
if [ "$broken_rc" -ne 0 ]; then pass 'the pre-fix ANSI_QUOTES statement fails'; else fail 'the pre-fix statement unexpectedly succeeded'; fi
expect_contains "$broken_out" 'ERROR 1054' 'regression reproduces ERROR 1054'
expect_contains "$broken_out" "Unknown column ''ARCHIVED''" 'regression reproduces Unknown column ARCHIVED'
expect_eq "$(column_type)" "enum('CANCELLED','COMPLETED','EXPIRED','SCHEDULED')" 'failed run left the column unchanged'

echo "===== 3. Apply the corrected SQL through the apply script ====="
# The wrapper drops connection options and always talks to the container.
cat > "$TMP/mysql" <<SH
#!/usr/bin/env bash
set -euo pipefail
args=()
while [ "\$#" -gt 0 ]; do
  case "\$1" in
    --defaults-extra-file=*|--host=*|--port=*|--user=*|--database=*|--protocol=*|--ssl-mode=*|--connect-timeout=*)
      shift ;;
    --host|--port|--user|--database)
      shift 2 ;;
    *)
      args+=("\$1"); shift ;;
  esac
done
if [ "\${#args[@]}" -gt 0 ]; then
  exec docker exec -i "$CONTAINER" mysql -uroot -p"$ROOT_PW" --batch --skip-column-names "$DB" "\${args[@]}"
else
  exec docker exec -i "$CONTAINER" mysql -uroot -p"$ROOT_PW" --batch --skip-column-names "$DB"
fi
SH
chmod +x "$TMP/mysql"

export PROD_DB_URL="jdbc:mysql://127.0.0.1:3306/$DB"
export PROD_DB_USER="root"
export PROD_DB_PASSWORD="$ROOT_PW"
export EXPECTED_DB_HOST="127.0.0.1"
export EXPECTED_DB_PORT="3306"
export EXPECTED_DB_NAME="$DB"
export MYSQL_BIN="$TMP/mysql"

run_apply() {
  local out="$1"
  if bash "$APPLY" "$SQL" > "$out" 2>&1; then return 0; else return 1; fi
}

if run_apply "$TMP/apply1.out"; then pass 'first apply succeeds'; else fail 'first apply failed'; fi
expect_contains "$(cat "$TMP/apply1.out")" 'remediation verified' 'apply reports post-condition success'
expect_eq "$(column_type)" "enum('CANCELLED','COMPLETED','EXPIRED','SCHEDULED','ARCHIVED')" 'ENUM now has all five values'
expect_eq "$(column_nullable)" 'YES' 'column remains nullable'

rows="$(mysql_exec -e "SELECT id, IFNULL(status,'<NULL>') FROM shows ORDER BY id;")"
expected_rows=$'1\tSCHEDULED\n2\t<NULL>\n3\tCANCELLED'
expect_eq "$rows" "$expected_rows" 'all pre-existing rows and values are unchanged'

echo "===== 4. Second execution is idempotent ====="
if run_apply "$TMP/apply2.out"; then pass 'second apply succeeds'; else fail 'second apply failed'; fi
expect_contains "$(cat "$TMP/apply2.out")" 'ARCHIVED already present' 'second apply takes the no-change branch'
expect_eq "$(column_type)" "enum('CANCELLED','COMPLETED','EXPIRED','SCHEDULED','ARCHIVED')" 'second apply leaves the five-value ENUM intact'
rows2="$(mysql_exec -e "SELECT id, IFNULL(status,'<NULL>') FROM shows ORDER BY id;")"
expect_eq "$rows2" "$expected_rows" 'second apply leaves rows unchanged'

echo "===== 5. Unexpected definition is refused, not altered ====="
mysql_exec -e "ALTER TABLE shows MODIFY COLUMN status VARCHAR(20) NULL;"
set +e
guard_out="$(mysql_file "$SQL" 2>&1)"
guard_rc=$?
set -e
if [ "$guard_rc" -eq 0 ]; then pass 'guard refusal statement executes cleanly'; else fail 'guard refusal statement errored'; fi
expect_contains "$guard_out" 'GUARD REFUSED' 'unexpected definition reports GUARD REFUSED'
expect_eq "$(column_type)" 'varchar(20)' 'guard did not alter the unexpected column'

if run_apply "$TMP/apply3.out"; then
  fail 'apply script accepted an unexpected definition'
else
  pass 'apply script rejects an unexpected definition'
fi
expect_contains "$(cat "$TMP/apply3.out")" 'GUARD REFUSED' 'apply output shows the refusal'
expect_contains "$(cat "$TMP/apply3.out")" 'post-condition failed' 'apply fails closed on the post-condition'
expect_eq "$(column_type)" 'varchar(20)' 'rejected run left the unexpected column unchanged'

echo "===== 6. Corrected SQL also works without ANSI_QUOTES ====="
mysql_exec -e "SET GLOBAL sql_mode='';"
create_four_value_table
expect_eq "$(mysql_exec -e 'SELECT @@SESSION.sql_mode;')" '' 'new session has empty sql_mode'
if run_apply "$TMP/apply4.out"; then pass 'apply succeeds under empty sql_mode'; else fail 'apply failed under empty sql_mode'; fi
expect_eq "$(column_type)" "enum('CANCELLED','COMPLETED','EXPIRED','SCHEDULED','ARCHIVED')" 'five-value ENUM created under empty sql_mode'
expect_eq "$(column_nullable)" 'YES' 'column remains nullable under empty sql_mode'
rows4="$(mysql_exec -e "SELECT id, IFNULL(status,'<NULL>') FROM shows ORDER BY id;")"
expect_eq "$rows4" "$expected_rows" 'rows unchanged under empty sql_mode'

echo "===== 7. Shell syntax ====="
if bash -n "$APPLY"; then pass 'apply script passes bash -n'; else fail 'apply script syntax error'; fi
if bash -n "${BASH_SOURCE[0]}"; then pass 'integration test passes bash -n'; else fail 'integration test syntax error'; fi

printf '\nTOTAL: %d passed, %d failed\n' "$PASSED" "$FAILED"
if [ "$FAILED" -gt 0 ]; then exit 1; fi
