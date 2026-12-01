#!/usr/bin/env bash
# Read-only production database checks for SRH CinePass GitHub Actions workflows.
#
# This script is intentionally READ-ONLY. It never issues DDL or DML and never
# creates, modifies or deletes schema_migrations rows. It is shared by:
#   .github/workflows/production-schema-repair.yml
#   .github/workflows/production-database-migrations.yml
#
# Every query uses the mysql client with:
#   --protocol=TCP --ssl-mode=REQUIRED --connect-timeout=10
# Credentials are supplied through a mode-0600 option file with an EXIT trap.
# Diagnostics are redacted so passwords, the JDBC URL and the user are never
# printed, even if the client echoes them.
#
# Usage:
#   production-db-checks.sh <mode>
#
# Modes (all read-only):
#   identity-tls          Identity + TLS in ONE mysql session (single query pair)
#   repair-preflight      identity-tls + baseline + prerequisite tables
#   baseline              schema_migrations existence and record count
#   prerequisites         Core tables and their primary keys
#   conflicts             Recovery-scope column type conflicts
#   duplicates            Duplicate blockers
#   orphans               Orphan blockers
#   blockers              duplicates + orphans
#   migration-preflight   identity-tls + read-only preflight.sql
#   migration-baseline    baseline via migration naming conventions
#   repair-verify         Post-repair read-only counts
#   conflict-checks       identity-tls + the three allowlisted SELECT checks
#
set -euo pipefail

EXPECTED_HOST="mysql-35843000-srhcinepass.i.aivencloud.com"
EXPECTED_PORT="22727"
EXPECTED_DB="defaultdb"
MYSQL_BIN="${PROD_DB_MYSQL_BIN:-mysql}"
SCRIPT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"

usage() {
  echo "Usage: $0 <identity-tls|repair-preflight|baseline|prerequisites|conflicts|duplicates|orphans|blockers|migration-preflight|migration-baseline|repair-verify|conflict-checks>" >&2
}

fail() {
  echo "ERROR: $*" >&2
  exit 1
}

info() {
  echo ":: $*"
}

MODE="${1:-}"
case "$MODE" in
  identity-tls|repair-preflight|baseline|prerequisites|conflicts|duplicates|orphans|blockers|migration-preflight|migration-baseline|repair-verify|conflict-checks) ;;
  *) usage; fail "unknown or missing check mode" ;;
esac

# --- Credentials: validate presence, never print values -------------------
[ -n "${PROD_DB_URL:-}" ] || fail "PROD_DB_URL is missing or empty"
[ -n "${PROD_DB_USER:-}" ] || fail "PROD_DB_USER is missing or empty"
[ -n "${PROD_DB_PASSWORD:-}" ] || fail "PROD_DB_PASSWORD is missing or empty"

redact() {
  local text="$1"
  text="${text//"$PROD_DB_PASSWORD"/<redacted-password>}"
  text="${text//"$PROD_DB_URL"/<redacted-url>}"
  text="${text//"$PROD_DB_USER"/<redacted-user>}"
  printf '%s' "$text"
}

# --- Parse and validate the JDBC target -----------------------------------
case "$PROD_DB_URL" in
  jdbc:mysql://*) ;;
  *) fail "PROD_DB_URL must start with jdbc:mysql://" ;;
esac
url="${PROD_DB_URL#jdbc:mysql://}"
url="${url%%\?*}"
hostport="${url%%/*}"
db="${url#*/}"
host="${hostport%%:*}"
port="${hostport##*:}"
if [ "$port" = "$hostport" ] || [ -z "$port" ]; then port=3306; fi
[ -n "$host" ] && [ -n "$db" ] || fail "could not parse host/database from PROD_DB_URL"
[ "$host" = "$EXPECTED_HOST" ] || fail "unexpected database host (expected the Aiven host)"
[ "$port" = "$EXPECTED_PORT" ] || fail "unexpected database port (expected 22727)"
[ "$db" = "$EXPECTED_DB" ] || fail "unexpected database name (expected defaultdb)"

# --- Secure temporary credentials file ------------------------------------
OPTFILE="$(mktemp)"
chmod 600 "$OPTFILE"
trap 'rm -f "$OPTFILE"' EXIT
printf '[client]\npassword=%s\n' "$PROD_DB_PASSWORD" > "$OPTFILE"

mysql_cmd() {
  "$MYSQL_BIN" \
    --defaults-extra-file="$OPTFILE" \
    --host="$host" --port="$port" \
    --user="$PROD_DB_USER" --database="$db" \
    --protocol=TCP --ssl-mode=REQUIRED --connect-timeout=10 \
    --batch --skip-column-names --default-character-set=utf8mb4 \
    "$@"
}

# --- Identity and TLS verification ----------------------------------------
# The identity probe and the TLS status query are sent to ONE mysql process,
# therefore to ONE authenticated TCP/TLS session. This is the fix for the
# recurring "Ssl_version is empty" failure: two separate mysql -e calls used
# separate connections, and their SQL was mangled by nested shell quoting.
verify_identity_and_tls() {
  info "Identity and TLS verification (single authenticated TCP/TLS session)"
  local sql="SELECT 'IDENTITY', DATABASE(), @@hostname, @@port, VERSION(), CURRENT_USER(); SHOW SESSION STATUS WHERE Variable_name IN ('Ssl_version','Ssl_cipher');"
  local raw
  if ! raw="$(mysql_cmd -e "$sql" 2>&1)"; then
    echo ":: mysql diagnostics (redacted):" >&2
    printf '%s\n' "$(redact "$raw")" >&2
    fail "identity/TLS query failed on the authenticated session"
  fi

  # Print the complete non-secret diagnostic output (requirement: never hide
  # an empty TLS result behind a generic failure message).
  echo ":: Identity/TLS query output (redacted):"
  printf '%s\n' "$(redact "$raw")"

  local tab f1 f2 f3 f4 f5 f6
  tab="$(printf '\t')"
  local db_name="" host_name="" port_num="" version="" db_user="" ssl_version="" ssl_cipher=""
  while IFS="$tab" read -r f1 f2 f3 f4 f5 f6; do
    case "$f1" in
      IDENTITY)
        db_name="$f2"
        host_name="$f3"
        port_num="$f4"
        version="$f5"
        db_user="$f6"
        ;;
      Ssl_version) ssl_version="$f2" ;;
      Ssl_cipher) ssl_cipher="$f2" ;;
    esac
  done <<< "$raw"

  echo ":: Session identity: database=$db_name hostname=$host_name port=$port_num version=$version user=$(redact "$db_user")"
  echo "Ssl_version: $ssl_version"
  echo "Ssl_cipher: $ssl_cipher"

  [ "$db_name" = "$EXPECTED_DB" ] || fail "database identity mismatch (DATABASE() returned an unexpected value)"
  [ "$port_num" = "$EXPECTED_PORT" ] || fail "port identity mismatch (@@port returned an unexpected value)"
  case "$version" in
    8.4.*) ;;
    *) fail "unexpected MySQL version: $version" ;;
  esac
  if [ -z "$ssl_version" ]; then
    fail "TLS is not active (Ssl_version is empty in SHOW SESSION STATUS output)"
  fi
  if [ -z "$ssl_cipher" ]; then
    fail "TLS is not active (Ssl_cipher is empty in SHOW SESSION STATUS output)"
  fi
  info "Identity verified; TLS verified (Ssl_version and Ssl_cipher present)"
}

# --- Baseline state --------------------------------------------------------
check_baseline() {
  info "Baseline state (schema_migrations)"
  local exists
  if ! exists="$(mysql_cmd -e "SELECT COUNT(*) FROM INFORMATION_SCHEMA.TABLES WHERE TABLE_SCHEMA=DATABASE() AND TABLE_NAME='schema_migrations';" 2>/dev/null)"; then
    fail "could not check schema_migrations existence"
  fi
  echo "schema_migrations exists: $exists"
  if [ "$exists" = "1" ]; then
    local count
    if ! count="$(mysql_cmd -e "SELECT COUNT(*) FROM schema_migrations;" 2>/dev/null)"; then
      fail "could not count schema_migrations rows"
    fi
    echo "schema_migrations records: $count"
  else
    echo "schema_migrations records: 0 (table missing)"
  fi
}

# --- Prerequisite tables ---------------------------------------------------
check_prerequisites() {
  info "Prerequisite tables"
  mysql_cmd -e "SELECT t.TABLE_NAME, (SELECT COUNT(*) FROM INFORMATION_SCHEMA.TABLE_CONSTRAINTS tc WHERE tc.TABLE_SCHEMA=DATABASE() AND tc.TABLE_NAME=t.TABLE_NAME AND tc.CONSTRAINT_TYPE='PRIMARY KEY') AS pk_count FROM INFORMATION_SCHEMA.TABLES t WHERE t.TABLE_SCHEMA=DATABASE() AND t.TABLE_NAME IN ('users','bookings','tickets','shows') ORDER BY t.TABLE_NAME;"
}

# --- Column type conflicts -------------------------------------------------
check_conflicts() {
  info "Conflict check (fail closed)"
  local q="SELECT TABLE_NAME, COLUMN_NAME, DATA_TYPE FROM INFORMATION_SCHEMA.COLUMNS WHERE TABLE_SCHEMA=DATABASE() AND ((TABLE_NAME='booking_cancellation_units' AND COLUMN_NAME='booking_id' AND DATA_TYPE<>'bigint') OR (TABLE_NAME='booking_cancellation_units' AND COLUMN_NAME='seat_number' AND DATA_TYPE<>'varchar') OR (TABLE_NAME='booking_cancellation_units' AND COLUMN_NAME='allocated_amount_paise' AND DATA_TYPE<>'bigint') OR (TABLE_NAME='booking_cancellation_units' AND COLUMN_NAME='status' AND DATA_TYPE<>'varchar') OR (TABLE_NAME='booking_refunds' AND COLUMN_NAME='allocation_key' AND DATA_TYPE<>'varchar') OR (TABLE_NAME='booking_refunds' AND COLUMN_NAME='attempt_count' AND DATA_TYPE<>'int') OR (TABLE_NAME='ticket_admissions' AND COLUMN_NAME='booking_id' AND DATA_TYPE<>'bigint') OR (TABLE_NAME='ticket_admissions' AND COLUMN_NAME='ticket_id' AND DATA_TYPE<>'bigint') OR (TABLE_NAME='ticket_admissions' AND COLUMN_NAME='seat_number' AND DATA_TYPE<>'varchar'));"
  local conflicts
  if ! conflicts="$(mysql_cmd -e "$q" 2>/dev/null)"; then
    fail "conflict check could not be completed (query failed)"
  fi
  if [ -n "$conflicts" ]; then
    echo "CONFLICT detected:" >&2
    printf '%s\n' "$conflicts" >&2
    exit 1
  fi
  echo ":: Conflict check passed"
}

# --- Duplicate blockers ----------------------------------------------------
check_dup() {
  local table="$1" sql="$2"
  local exists rows
  if ! exists="$(mysql_cmd -e "SELECT COUNT(*) FROM INFORMATION_SCHEMA.TABLES WHERE TABLE_SCHEMA=DATABASE() AND TABLE_NAME='$table';" 2>/dev/null)"; then
    fail "could not check existence of $table"
  fi
  if [ "$exists" = "0" ]; then
    echo ":: $table: MISSING (will be created by repair)"
    return 0
  fi
  if ! rows="$(mysql_cmd -e "$sql" 2>/dev/null)"; then
    fail "duplicate check failed for $table"
  fi
  if [ -n "$rows" ]; then
    echo "DUPLICATE BLOCKER in $table:" >&2
    printf '%s\n' "$rows" >&2
    exit 1
  fi
  echo ":: $table: no duplicates"
}

check_duplicates() {
  info "Duplicate-blocker check (fail closed)"
  check_dup "shows" "SELECT movie_id, theater_id, show_time FROM shows GROUP BY movie_id, theater_id, show_time HAVING COUNT(*) > 1;"
  check_dup "movie" "SELECT tmdb_id FROM movie WHERE tmdb_id IS NOT NULL GROUP BY tmdb_id HAVING COUNT(*) > 1;"
  check_dup "reward_redemptions" "SELECT booking_id FROM reward_redemptions WHERE booking_id IS NOT NULL GROUP BY booking_id HAVING COUNT(*) > 1;"
  check_dup "booking_refunds" "SELECT allocation_key FROM booking_refunds WHERE allocation_key IS NOT NULL GROUP BY allocation_key HAVING COUNT(*) > 1;"
  check_dup "ticket_admissions" "SELECT admission_key FROM ticket_admissions GROUP BY admission_key HAVING COUNT(*) > 1;"
  check_dup "ticket_admissions" "SELECT booking_id, seat_number FROM ticket_admissions GROUP BY booking_id, seat_number HAVING COUNT(*) > 1;"
  echo ":: Duplicate-blocker check passed"
}

# --- Orphan blockers -------------------------------------------------------
check_orphan() {
  local table="$1" sql="$2"
  local exists rows
  if ! exists="$(mysql_cmd -e "SELECT COUNT(*) FROM INFORMATION_SCHEMA.TABLES WHERE TABLE_SCHEMA=DATABASE() AND TABLE_NAME='$table';" 2>/dev/null)"; then
    fail "could not check existence of $table"
  fi
  if [ "$exists" = "0" ]; then
    echo ":: $table: MISSING (nothing to verify)"
    return 0
  fi
  if ! rows="$(mysql_cmd -e "$sql" 2>/dev/null)"; then
    fail "orphan check failed for $table"
  fi
  if [ -n "$rows" ]; then
    echo "ORPHAN BLOCKER in $table:" >&2
    printf '%s\n' "$rows" >&2
    exit 1
  fi
  echo ":: $table: no orphans"
}

check_orphans() {
  info "Orphan-blocker check (fail closed)"
  check_orphan "booking_cancellation_units" "SELECT cu.id FROM booking_cancellation_units cu LEFT JOIN bookings b ON b.id=cu.booking_id WHERE b.id IS NULL;"
  check_orphan "booking_cancellations" "SELECT c.id FROM booking_cancellations c LEFT JOIN bookings b ON b.id=c.booking_id WHERE b.id IS NULL;"
  check_orphan "booking_refunds" "SELECT r.id FROM booking_refunds r LEFT JOIN bookings b ON b.id=r.booking_id WHERE b.id IS NULL;"
  check_orphan "booking_refunds" "SELECT r.id FROM booking_refunds r LEFT JOIN booking_cancellations c ON c.id=r.cancellation_id WHERE c.id IS NULL;"
  check_orphan "ticket_admissions" "SELECT a.id FROM ticket_admissions a LEFT JOIN bookings b ON b.id=a.booking_id WHERE b.id IS NULL;"
  check_orphan "ticket_admissions" "SELECT a.id FROM ticket_admissions a LEFT JOIN tickets t ON t.id=a.ticket_id WHERE t.id IS NULL;"
  check_orphan "ticket_admissions" "SELECT a.id FROM ticket_admissions a LEFT JOIN shows s ON s.id=a.show_id WHERE s.id IS NULL;"
  check_orphan "ticket_admissions" "SELECT a.id FROM ticket_admissions a LEFT JOIN users u ON u.id=a.admitted_by_user_id WHERE u.id IS NULL;"
  echo ":: Orphan-blocker check passed"
}

# --- Read-only migration preflight SQL ------------------------------------
run_migration_preflight_sql() {
  info "Running preflight.sql (read-only)"
  local script_dir default_sql preflight_sql
  script_dir="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
  default_sql="$script_dir/../database/migration-validation/preflight.sql"
  preflight_sql="${PROD_DB_PREFLIGHT_SQL:-$default_sql}"
  [ -f "$preflight_sql" ] || fail "preflight.sql not found: $preflight_sql"
  mysql_cmd < "$preflight_sql"
}

# --- Post-repair verification (read-only) ---------------------------------
repair_verify() {
  info "Post-repair verification (read-only)"
  echo ":: Required tables (expect 5)"
  mysql_cmd -e "SELECT COUNT(*) FROM INFORMATION_SCHEMA.TABLES WHERE TABLE_SCHEMA=DATABASE() AND TABLE_NAME IN ('booking_cancellation_units','booking_cancellations','booking_refunds','ticket_admissions','razorpay_unmatched_refund_events');"
  echo ":: Required columns on booking_cancellation_units (expect 2)"
  mysql_cmd -e "SELECT COUNT(*) FROM INFORMATION_SCHEMA.COLUMNS WHERE TABLE_SCHEMA=DATABASE() AND TABLE_NAME='booking_cancellation_units' AND COLUMN_NAME IN ('refundable_amount_paise','version');"
  echo ":: Required index (expect 1)"
  mysql_cmd -e "SELECT COUNT(*) FROM INFORMATION_SCHEMA.STATISTICS WHERE TABLE_SCHEMA=DATABASE() AND TABLE_NAME='shows' AND INDEX_NAME='idx_shows_show_time_status';"
  info "Verification queries complete"
}

# --- Read-only conflict data validation ------------------------------------
# Executes EXACTLY the three approved SELECT checks from
# backend/database/repair/production-conflict-readonly-checks.sql.
#
# The SQL file is read with pure bash and every statement must match one of
# the three hardcoded allowlisted statements, in order. Any DDL/DML, extra
# statement, reordering or unexpected text aborts BEFORE a single query is
# sent, so this mode cannot execute DDL or DML. Identity and TLS are verified
# in one authenticated session before the data checks run.
conflict_checks() {
  info "Read-only conflict data validation (SELECT only)"
  local sql_file="${PROD_DB_CONFLICT_SQL:-$SCRIPT_DIR/../database/repair/production-conflict-readonly-checks.sql}"
  [ -f "$sql_file" ] || fail "read-only conflict SQL file not found: $sql_file"

  # Load, strip -- comments, collapse whitespace and split on ';'.
  local buffer="" line
  while IFS= read -r line || [ -n "$line" ]; do
    line="${line%%--*}"
    line="${line%$'\r'}"
    local -a words=()
    read -r -a words <<< "$line" || true
    if [ "${#words[@]}" -gt 0 ]; then
      buffer+=" ${words[*]}"
    fi
  done < "$sql_file"
  buffer="${buffer#"${buffer%%[![:space:]]*}"}"
  buffer="${buffer%"${buffer##*[![:space:]]}"}"

  local -a statements=()
  local rest="$buffer" stmt
  while [ -n "$rest" ]; do
    case "$rest" in
      *';'*)
        stmt="${rest%%;*}"
        rest="${rest#*;}"
        ;;
      *)
        stmt="$rest"
        rest=""
        ;;
    esac
    stmt="${stmt#"${stmt%%[![:space:]]*}"}"
    stmt="${stmt%"${stmt##*[![:space:]]}"}"
    if [ -n "$stmt" ]; then
      statements+=("$stmt")
    fi
  done

  [ "${#statements[@]}" -eq 3 ] || \
    fail "read-only conflict SQL must contain exactly 3 statements (found ${#statements[@]})"

  local e1="select 'booking_seats.seat_number is null' as check_name, count(*) as offending_rows from booking_seats where seat_number is null"
  local e2="select 'seats.show_id is null' as check_name, count(*) as offending_rows from seats where show_id is null"
  local e3="select 'support_tickets.version null or negative' as check_name, count(*) as offending_rows from support_tickets where version is null or version < 0"
  local -a expected=("$e1" "$e2" "$e3")
  local -a labels=(
    "booking_seats.seat_number IS NULL"
    "seats.show_id IS NULL"
    "support_tickets.version IS NULL OR version < 0"
  )

  local i lower
  for i in 0 1 2; do
    lower="${statements[$i],,}"
    if [ "$lower" != "${expected[$i]}" ]; then
      fail "read-only conflict SQL statement $((i + 1)) is not one of the three approved SELECTs"
    fi
  done

  # Authenticate and verify identity/TLS BEFORE running any data query.
  verify_identity_and_tls

  local violations=0 out name count
  for i in 0 1 2; do
    if ! out="$(mysql_cmd -e "${statements[$i]}" 2>&1)"; then
      printf '%s\n' "$(redact "$out")" >&2
      fail "conflict validation query failed: ${labels[$i]}"
    fi
    IFS=$'\t' read -r name count <<< "$out"
    case "$count" in
      ''|*[!0-9]*) fail "conflict validation query returned a non-numeric count for ${labels[$i]}" ;;
    esac
    echo ":: ${labels[$i]} = $count"
    if [ "$count" -ne 0 ]; then
      violations=$((violations + 1))
    fi
  done

  if [ "$violations" -ne 0 ]; then
    fail "$violations conflict validation check(s) returned unexpected non-zero counts"
  fi
  info "All three read-only conflict validations returned 0 offending rows"
}

# --- Dispatch --------------------------------------------------------------
case "$MODE" in
  identity-tls) verify_identity_and_tls ;;
  repair-preflight)
    verify_identity_and_tls
    check_baseline
    check_prerequisites
    ;;
  baseline) check_baseline ;;
  prerequisites) check_prerequisites ;;
  conflicts) check_conflicts ;;
  duplicates) check_duplicates ;;
  orphans) check_orphans ;;
  blockers)
    check_duplicates
    check_orphans
    ;;
  migration-preflight)
    verify_identity_and_tls
    run_migration_preflight_sql
    ;;
  migration-baseline) check_baseline ;;
  repair-verify) repair_verify ;;
  conflict-checks) conflict_checks ;;
esac

info "Read-only check '$MODE' completed successfully"
