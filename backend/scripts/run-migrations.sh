#!/usr/bin/env bash
# Apply SRH CinePass migrations in deterministic order with a session-scoped
# advisory lock. Requires a dedicated migration account with DDL privileges.
# Credentials are read from the environment and are never echoed.
#
# IMPORTANT: MySQL GET_LOCK()/RELEASE_LOCK() are session-scoped. Every SQL
# statement in this runner therefore goes through ONE persistent mysql
# connection (a pair of FIFOs held open for the whole run). Using mysql -e
# per statement would silently release the lock between calls.
set -euo pipefail
# A failed mysql process closes the FIFO; writes must fail with EPIPE rather
# than killing the shell before the error can be reported and the lock freed.
trap '' PIPE

SCRIPT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
MIGRATIONS_DIR="$SCRIPT_DIR/../database/migrations"

: "${MIGRATION_DB_URL:?MIGRATION_DB_URL is required (jdbc:mysql://host:port/db)}"
: "${MIGRATION_DB_USER:?MIGRATION_DB_USER is required}"
: "${MIGRATION_DB_PASSWORD:?MIGRATION_DB_PASSWORD is required}"

LOCK_NAME="cinepass_schema_migrations"
LOCK_TIMEOUT="${MIGRATION_LOCK_TIMEOUT:-600}"
case "$LOCK_TIMEOUT" in
  ''|*[!0-9]*) echo "MIGRATION_LOCK_TIMEOUT must be a non-negative integer" >&2; exit 1 ;;
esac

case "$MIGRATION_DB_URL" in
  jdbc:mysql://*) ;;
  *) echo "Only jdbc:mysql:// URLs are supported" >&2; exit 1 ;;
esac

JDBC="${MIGRATION_DB_URL#jdbc:mysql://}"
JDBC="${JDBC%%\?*}"
HOSTPORT="${JDBC%%/*}"
DATABASE="${JDBC#*/}"
HOST="${HOSTPORT%%:*}"
PORT="${HOSTPORT##*:}"
if [ "$PORT" = "$HOSTPORT" ] || [ -z "$PORT" ]; then PORT=3306; fi

# Test seam only: the default is the mysql client installed in the image.
MYSQL_BIN="${MIGRATION_MYSQL_BIN:-mysql}"

TMP_DIR="$(mktemp -d)"
IN_FIFO="$TMP_DIR/mysql.in"
OUT_FIFO="$TMP_DIR/mysql.out"
ERR_LOG="$TMP_DIR/mysql.err"
mkfifo "$IN_FIFO" "$OUT_FIFO"

# ONE long-lived connection for version check, lock, migrations and release.
# Credentials go through a mode-0600 option file (removed with TMP_DIR by the
# EXIT trap below) rather than a password environment variable, and the session
# is explicitly TCP with TLS required so Aiven cannot be reached over plaintext.
OPTFILE="$TMP_DIR/client.cnf"
# Create the file first, restrict it, then write the secret. `chmod` on a
# non-existent path fails under `set -e`, which previously aborted every run
# before the first SQL statement.
: > "$OPTFILE"
chmod 600 "$OPTFILE"
printf '[client]\npassword=%s\n' "$MIGRATION_DB_PASSWORD" > "$OPTFILE"
"$MYSQL_BIN" \
  --defaults-extra-file="$OPTFILE" \
  --host "$HOST" --port "$PORT" --user "$MIGRATION_DB_USER" \
  --database "$DATABASE" --batch --skip-column-names --unbuffered \
  --protocol=TCP --ssl-mode=REQUIRED --connect-timeout=10 \
  --default-character-set=utf8mb4 \
  < "$IN_FIFO" > "$OUT_FIFO" 2> "$ERR_LOG" &
MYSQL_PID=$!

# Opening these descriptors blocks until the mysql process has opened both
# FIFO ends, which guarantees the session is ready before any SQL is sent.
exec 3>"$IN_FIFO"
exec 4<"$OUT_FIFO"

LOCK_HELD=0

sql_quote() {
  printf "'%s'" "$(printf '%s' "$1" | sed "s/'/''/g")"
}

fail_session() {
  echo "$1" >&2
  if [ -s "$ERR_LOG" ]; then
    echo "--- mysql diagnostics ---" >&2
    tail -n 20 "$ERR_LOG" >&2
  fi
  exit 1
}

# Read stdout until the unique sentinel row emitted after each statement.
# A dead mysql process produces EOF, which is always an error.
read_token() {
  local token="$1" line
  while IFS= read -r line <&4; do
    case "$line" in
      "$token|"*) printf '%s' "${line#*|}"; return 0 ;;
    esac
  done
  if ! kill -0 "$MYSQL_PID" 2>/dev/null; then
    echo "Migration database session ended unexpectedly" >&2
    if [ -s "$ERR_LOG" ]; then tail -n 20 "$ERR_LOG" >&2; fi
  fi
  return 1
}

# Evaluate a scalar SQL expression on the persistent connection.
session_value() {
  local expr="$1" token="CINEPASS_Q_${RANDOM}_${SECONDS}"
  printf "SELECT CONCAT('%s','|',COALESCE(CAST((%s) AS CHAR),''));\n" "$token" "$expr" >&3 || return 1
  read_token "$token"
}

# Execute a statement on the persistent connection; any SQL error terminates
# mysql before the sentinel is written, so this function cannot report success.
session_exec() {
  local sql="$1" token="CINEPASS_X_${RANDOM}_${SECONDS}" result
  printf "%s;\nSELECT CONCAT('%s','|','ok');\n" "$sql" "$token" >&3 || return 1
  result="$(read_token "$token")" || return 1
  [ "$result" = "ok" ]
}

# Execute a whole migration file on the same connection.
session_exec_file() {
  local file="$1" token="CINEPASS_F_${RANDOM}_${SECONDS}" result
  { cat "$file"; printf "\nSELECT CONCAT('%s','|','ok');\n" "$token"; } >&3 || return 1
  result="$(read_token "$token")" || return 1
  [ "$result" = "ok" ]
}

cleanup() {
  local rc=$?
  # Release on the SAME connection that acquired the lock. Closing the
  # connection is a second, independent guarantee that the lock is freed.
  if [ "$LOCK_HELD" = "1" ] && kill -0 "$MYSQL_PID" 2>/dev/null; then
    # Wait for the release acknowledgement on the same connection so the
    # release is confirmed before the session is closed.
    session_value "RELEASE_LOCK($(sql_quote "$LOCK_NAME"))" >/dev/null 2>&1 || true
  fi
  exec 3>&- 4<&- || true
  if kill -0 "$MYSQL_PID" 2>/dev/null; then
    kill "$MYSQL_PID" 2>/dev/null || true
    wait "$MYSQL_PID" 2>/dev/null || true
  fi
  rm -rf "$TMP_DIR"
  return "$rc"
}
trap cleanup EXIT
trap 'exit 130' INT
trap 'exit 143' TERM

VERSION="$(session_value 'VERSION()')" || fail_session "Could not determine MySQL version"
case "$VERSION" in
  8.4.*) ;;
  *) fail_session "Expected MySQL 8.4, found $VERSION" ;;
esac

LOCK_RESULT="$(session_value "GET_LOCK($(sql_quote "$LOCK_NAME"), $LOCK_TIMEOUT)")" \
  || fail_session "Could not acquire migration lock"
if [ "$LOCK_RESULT" != "1" ]; then
  fail_session "Could not acquire migration lock; another instance may be migrating"
fi
LOCK_HELD=1

session_exec "CREATE TABLE IF NOT EXISTS schema_migrations (
  filename VARCHAR(120) NOT NULL PRIMARY KEY,
  checksum CHAR(64) NOT NULL,
  applied_at DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6)
) ENGINE=InnoDB" \
  || fail_session "Failed to create schema_migrations"

for file in "$MIGRATIONS_DIR"/*.sql; do
  name="$(basename "$file")"
  checksum="$(sha256sum "$file" | cut -d' ' -f1)"
  existing="$(session_value "(SELECT checksum FROM schema_migrations WHERE filename=$(sql_quote "$name") LIMIT 1)")" \
    || fail_session "Could not read migration history for $name"

  if [ -n "$existing" ]; then
    if [ "$existing" != "$checksum" ]; then
      fail_session "Checksum mismatch for $name; migration was modified after application"
    fi
    echo "Skip $name (already applied)"
    continue
  fi

  echo "Apply $name"
  session_exec_file "$file" || fail_session "Failed to apply $name"
  session_exec "INSERT INTO schema_migrations (filename, checksum) VALUES ($(sql_quote "$name"), $(sql_quote "$checksum"))" \
    || fail_session "Failed to record $name"
done

echo "All migrations applied successfully"
