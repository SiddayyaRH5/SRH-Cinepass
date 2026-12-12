#!/usr/bin/env bash
# Truthful migration-baseline reconciliation for SRH CinePass.
#
# Never inserts a row merely because some effects exist. Only migrations whose
# OBJECT-LEVEL verification report says FULLY VERIFIED may be recorded. Rows
# use the exact SHA-256 of the repository file and CURRENT_TIMESTAMP(6) at the
# moment of insertion. No timestamps are backdated; no history is reset; no
# checksum is invented.
#
# Usage:
#   reconcile-baseline.sh <verification-report> <migrations-dir> [gate|gate-prefix|apply]
# Modes:
#   gate         read-only: fail unless every migration is FULLY VERIFIED and
#                schema_migrations has one checksum-correct row per migration.
#   gate-prefix  read-only: fail unless the applied migrations form a contiguous
#                prefix of FULLY VERIFIED, checksum-correct rows and the pending
#                suffix contains no CONFLICT or CONDITIONALLY BLOCKED object.
#                This is the safe gate to run BEFORE applying pending migrations.
#   apply        insert rows; refuses unless every baseline migration is FULLY VERIFIED
#
set -euo pipefail

usage() {
  echo "Usage: $0 <verification-report> <migrations-dir> [gate|gate-prefix|apply]" >&2
}

[ $# -ge 2 ] || { usage; exit 2; }
REPORT="$1"
MIGDIR="$2"
MODE="${3:-gate}"
case "$MODE" in gate|gate-prefix|apply) ;; *) usage; exit 2 ;; esac
[ -f "$REPORT" ] || { echo "ERROR: verification report not found: $REPORT" >&2; exit 1; }
[ -d "$MIGDIR" ] || { echo "ERROR: migrations directory not found: $MIGDIR" >&2; exit 1; }
MIGRATIONS=(000 001 002 003 004 005 006 007 008 009 010 011 012 013 014 015 016 017 018 019)
for n in "${MIGRATIONS[@]}"; do
  comp=( "$MIGDIR"/${n}_*.sql )
  [ -f "${comp[0]}" ] || { echo "ERROR: missing migration file for $n" >&2; exit 1; }
done
[ -n "${PROD_DB_URL:-}" ] || { echo "ERROR: PROD_DB_URL is missing or empty" >&2; exit 1; }
[ -n "${PROD_DB_USER:-}" ] || { echo "ERROR: PROD_DB_USER is missing or empty" >&2; exit 1; }
[ -n "${PROD_DB_PASSWORD:-}" ] || { echo "ERROR: PROD_DB_PASSWORD is missing or empty" >&2; exit 1; }

EXPECTED_HOST="mysql-35843000-srhcinepass.i.aivencloud.com"
EXPECTED_PORT="22727"
EXPECTED_DB="defaultdb"
MYSQL_BIN="${PROD_DB_MYSQL_BIN:-mysql}"

url="${PROD_DB_URL#jdbc:mysql://}"; url="${url%%\?*}"
hostport="${url%%/*}"; db="${url#*/}"
host="${hostport%%:*}"; port="${hostport##*:}"
if [ "$port" = "$hostport" ] || [ -z "$port" ]; then port=3306; fi
case "$PROD_DB_URL" in jdbc:mysql://*) ;; *) echo "ERROR: PROD_DB_URL must start with jdbc:mysql://" >&2; exit 1 ;; esac
[ "$host" = "$EXPECTED_HOST" ] || { echo "ERROR: unexpected database host" >&2; exit 1; }
[ "$port" = "$EXPECTED_PORT" ] || { echo "ERROR: unexpected database port" >&2; exit 1; }
[ "$db" = "$EXPECTED_DB" ] || { echo "ERROR: unexpected database name" >&2; exit 1; }

OPTFILE="$(mktemp)"
chmod 600 "$OPTFILE"
trap 'rm -f "$OPTFILE"' EXIT
printf '[client]\npassword=%s\n' "$PROD_DB_PASSWORD" > "$OPTFILE"

mysql_cmd() {
  "$MYSQL_BIN" \
    --defaults-extra-file="$OPTFILE" \
    --host="$host" --port="$port" --user="$PROD_DB_USER" --database="$db" \
    --protocol=TCP --ssl-mode=REQUIRED --connect-timeout=10 \
    --batch --skip-column-names --default-character-set=utf8mb4 \
    "$@"
}

sqlq() { printf "'%s'" "${1//\'/\'\'}"; }

# --- Report classification ---------------------------------------------------
# gate / apply require every migration to be FULLY VERIFIED. gate-prefix
# accepts a pending suffix, but only when it is genuinely unapplied/partial:
# a FULLY VERIFIED migration after a pending one means effects exist without
# truthful history and must be reconciled explicitly before the runner starts.
declare -A CLASS=()
while IFS=$'\t' read -r mig cls detail; do
  [ -n "${mig:-}" ] || continue
  CLASS["$mig"]="$cls"
done < "$REPORT"

not_verified=0
PREFIX_COUNT="${#MIGRATIONS[@]}"
if [ "$MODE" != "gate-prefix" ]; then
  for n in "${MIGRATIONS[@]}"; do
    cls="${CLASS[$n]:-MISSING}"
    if [ "$cls" != "FULLY VERIFIED" ]; then
      echo "ERROR: migration $n is $cls (expected FULLY VERIFIED)" >&2
      not_verified=$((not_verified + 1))
    fi
  done
  if [ "$not_verified" -gt 0 ]; then
    echo "ERROR: $not_verified migration(s) are not fully verified; refusing to create/modify a partial baseline" >&2
    exit 1
  fi
else
  PREFIX_COUNT=0
  pending=0
  for n in "${MIGRATIONS[@]}"; do
    cls="${CLASS[$n]:-MISSING}"
    if [ "$pending" -eq 0 ] && [ "$cls" = "FULLY VERIFIED" ]; then
      PREFIX_COUNT=$((PREFIX_COUNT + 1))
      continue
    fi
    pending=1
    case "$cls" in
      "FULLY VERIFIED")
        echo "ERROR: migration $n is FULLY VERIFIED after a pending migration; reconcile the baseline before applying" >&2
        exit 1
        ;;
      CONFLICT|"CONDITIONALLY BLOCKED")
        echo "ERROR: pending migration $n is $cls; refusing to apply migrations over a conflict" >&2
        exit 1
        ;;
    esac
  done
fi

# --- Exact checksums from repository files --------------------------------
declare -A SUM=()
for n in "${MIGRATIONS[@]}"; do
  comp=( "$MIGDIR"/${n}_*.sql )
  file="${comp[0]}"
  sum="$(sha256sum "$file" | cut -d' ' -f1)"
  [ ${#sum} -eq 64 ] || { echo "ERROR: bad checksum for $n" >&2; exit 1; }
  SUM["$n"]="$sum"
done

if [ "$MODE" = "apply" ]; then
  mysql_cmd -e "CREATE TABLE IF NOT EXISTS schema_migrations (
    filename VARCHAR(120) NOT NULL PRIMARY KEY,
    checksum CHAR(64) NOT NULL,
    applied_at DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6)
  ) ENGINE=InnoDB"
  for n in "${MIGRATIONS[@]}"; do
    comp=( "$MIGDIR"/${n}_*.sql )
    file="$(basename "${comp[0]}")"
    existing="$(mysql_cmd -e "SELECT checksum FROM schema_migrations WHERE filename=$(sqlq "$file");" 2>/dev/null || true)"
    if [ -n "$existing" ]; then
      if [ "$existing" != "${SUM[$n]}" ]; then
        echo "ERROR: checksum mismatch for $file; STOP (will not overwrite)" >&2
        exit 1
      fi
      echo "Verified existing baseline row: $file"
      continue
    fi
    mysql_cmd -e "INSERT INTO schema_migrations (filename, checksum, applied_at) VALUES ($(sqlq "$file"), $(sqlq "${SUM[$n]}"), CURRENT_TIMESTAMP(6));"
    echo "Recorded truthful baseline row: $file"
  done
fi

# --- Gate: complete prefix, unique, checksum-correct baseline --------------
exists="$(mysql_cmd -e "SELECT COUNT(*) FROM INFORMATION_SCHEMA.TABLES WHERE TABLE_SCHEMA=DATABASE() AND TABLE_NAME='schema_migrations';" 2>/dev/null)"
if [ "$exists" != "1" ]; then
  echo "ERROR: schema_migrations does not exist" >&2
  exit 1
fi
count="$(mysql_cmd -e "SELECT COUNT(*) FROM schema_migrations;" 2>/dev/null)"
case "$count" in
  ''|*[!0-9]*) echo "ERROR: could not read schema_migrations row count" >&2; exit 1 ;;
esac
# Every repository migration, ordered, so history rows added after the
# 000-019 baseline (020_audience_reviews, 021_user_seat_preferences, ...) are
# validated instead of making the gate expect exactly 20 rows forever.
ALL_FILES=( "$MIGDIR"/*.sql )
TOTAL="${#ALL_FILES[@]}"
if [ "$MODE" = "gate" ]; then
  if [ "$count" != "$TOTAL" ]; then
    echo "ERROR: expected all $TOTAL repository migrations applied, found $count" >&2
    exit 1
  fi
elif [ "$count" -lt "$PREFIX_COUNT" ]; then
  echo "ERROR: expected at least $PREFIX_COUNT baseline rows, found $count" >&2
  exit 1
else
  # Baseline migrations recorded in history must also have verified effects;
  # rows beyond the baseline (020+) are validated by checksum below.
  baseline_applied=$(( count < ${#MIGRATIONS[@]} ? count : ${#MIGRATIONS[@]} ))
  if [ "$baseline_applied" -gt "$PREFIX_COUNT" ]; then
    echo "ERROR: schema_migrations records $baseline_applied baseline migration(s) but only $PREFIX_COUNT have verified effects; reconcile before applying" >&2
    exit 1
  fi
fi
if [ "$count" -gt "$TOTAL" ]; then
  echo "ERROR: schema_migrations has $count rows but only $TOTAL migrations exist" >&2
  exit 1
fi
for ((i = 0; i < count; i++)); do
  file="$(basename "${ALL_FILES[$i]}")"
  rows="$(mysql_cmd -e "SELECT COUNT(*) FROM schema_migrations WHERE filename=$(sqlq "$file");" 2>/dev/null)"
  if [ "$rows" != "1" ]; then
    echo "ERROR: history row for $file is missing or duplicated" >&2
    exit 1
  fi
  stored="$(mysql_cmd -e "SELECT checksum FROM schema_migrations WHERE filename=$(sqlq "$file");" 2>/dev/null)"
  expected="$(sha256sum "${ALL_FILES[$i]}" | cut -d' ' -f1)"
  if [ "$stored" != "$expected" ]; then
    echo "ERROR: checksum mismatch for $file; STOP" >&2
    exit 1
  fi
done

echo ":: baseline gate passed: $count rows, checksums match repository files"
