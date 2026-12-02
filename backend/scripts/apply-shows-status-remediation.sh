#!/usr/bin/env bash
# Apply the approved, guarded shows.status ENUM remediation.
#
# Usage: apply-shows-status-remediation.sh <remediation-sql-file>
#
# This script is intentionally narrow:
#   * it only targets the production Aiven database (host/port/name pinned),
#   * it reads credentials from the environment (never prints them),
#   * it applies exactly the SQL file passed on the command line,
#   * it then runs a read-only post-condition that requires a nullable
#     shows.status ENUM containing all four original values plus ARCHIVED.
#
# It is invoked by the protected GitHub-hosted workflow only.
set -euo pipefail

SQL_FILE="${1:-}"
[ -n "$SQL_FILE" ] || { echo "ERROR: remediation SQL file argument is required" >&2; exit 1; }
[ -f "$SQL_FILE" ] || { echo "ERROR: remediation SQL file not found: $SQL_FILE" >&2; exit 1; }

: "${PROD_DB_URL:?PROD_DB_URL is required}"
: "${PROD_DB_USER:?PROD_DB_USER is required}"
: "${PROD_DB_PASSWORD:?PROD_DB_PASSWORD is required}"

case "$PROD_DB_URL" in
  jdbc:mysql://*) ;;
  *) echo "ERROR: PROD_DB_URL must start with jdbc:mysql://" >&2; exit 1 ;;
esac

url="${PROD_DB_URL#jdbc:mysql://}"
url="${url%%\?*}"
hostport="${url%%/*}"
db="${url#*/}"
host="${hostport%%:*}"
port="${hostport##*:}"
if [ "$port" = "$hostport" ] || [ -z "$port" ]; then port=3306; fi

EXPECTED_HOST="${EXPECTED_DB_HOST:-mysql-35843000-srhcinepass.i.aivencloud.com}"
EXPECTED_PORT="${EXPECTED_DB_PORT:-22727}"
EXPECTED_DB="${EXPECTED_DB_NAME:-defaultdb}"

[ "$host" = "$EXPECTED_HOST" ] || { echo "ERROR: unexpected database host" >&2; exit 1; }
[ "$port" = "$EXPECTED_PORT" ] || { echo "ERROR: unexpected database port" >&2; exit 1; }
[ "$db" = "$EXPECTED_DB" ] || { echo "ERROR: unexpected database name" >&2; exit 1; }

optfile="$(mktemp)"
chmod 600 "$optfile"
trap 'rm -f "$optfile"' EXIT
printf '[client]\npassword=%s\n' "$PROD_DB_PASSWORD" > "$optfile"

MYSQL_BIN="${MYSQL_BIN:-mysql}"

run_mysql() {
  "$MYSQL_BIN" --defaults-extra-file="$optfile" \
    --host="$host" --port="$port" --user="$PROD_DB_USER" --database="$db" \
    --protocol=TCP --ssl-mode=REQUIRED --connect-timeout=10 \
    --batch --skip-column-names --default-character-set=utf8mb4 "$@"
}

echo ":: Applying guarded shows.status remediation"
run_mysql < "$SQL_FILE"

# Read-only post-condition. A single COUNT row of 1 means the column is a
# nullable ENUM that still contains every original value and now contains
# ARCHIVED. Any other result fails closed.
VERIFY_SQL="SELECT COUNT(*) FROM INFORMATION_SCHEMA.COLUMNS
WHERE TABLE_SCHEMA=DATABASE() AND TABLE_NAME='shows' AND COLUMN_NAME='status'
  AND IS_NULLABLE='YES'
  AND COLUMN_TYPE LIKE '%''CANCELLED''%'
  AND COLUMN_TYPE LIKE '%''COMPLETED''%'
  AND COLUMN_TYPE LIKE '%''EXPIRED''%'
  AND COLUMN_TYPE LIKE '%''SCHEDULED''%'
  AND COLUMN_TYPE LIKE '%''ARCHIVED''%';"

result="$(run_mysql -e "$VERIFY_SQL")"
if [ "$result" != "1" ]; then
  echo "ERROR: shows.status post-condition failed (expected 1, got '$result')" >&2
  exit 1
fi
echo ":: shows.status remediation verified (nullable ENUM with ARCHIVED)"
