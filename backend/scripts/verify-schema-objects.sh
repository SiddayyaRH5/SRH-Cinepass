#!/usr/bin/env bash
# Object-level schema reconciliation for SRH CinePass migrations 000-016.
#
# READ-ONLY against production. Generates:
#   1. a per-migration report with one of five statuses:
#        FULLY VERIFIED | PARTIALLY PRESENT | MISSING | CONFLICT | CONDITIONALLY BLOCKED
#   2. a guarded, additive-only repair SQL file containing DDL for genuinely
#      missing objects only. Conditional indexes with duplicate blockers are
#      excluded and reported as CONDITIONALLY BLOCKED.
#
# Usage:
#   verify-schema-objects.sh <manifest> <report-out> <repair-sql-out> [mode]
# Modes:
#   report        (default) write report + repair SQL, always exit 0
#   gate-repair   additionally fail if any CONFLICT or CONDITIONALLY BLOCKED
#   gate-complete additionally fail unless all 17 migrations are FULLY VERIFIED
#
# Credentials: PROD_DB_URL / PROD_DB_USER / PROD_DB_PASSWORD (never printed).
# All MySQL calls use --protocol=TCP --ssl-mode=REQUIRED and a mode-0600
# option file removed by an EXIT trap.
set -euo pipefail

usage() {
  echo "Usage: $0 <manifest> <report-out> <repair-sql-out> [report|gate-repair|gate-complete]" >&2
}

[ $# -ge 3 ] || { usage; exit 2; }
MANIFEST="$1"
REPORT="$2"
REPAIR="$3"
MODE="${4:-report}"
case "$MODE" in
  report|gate-repair|gate-complete) ;;
  *) usage; exit 2 ;;
esac
[ -f "$MANIFEST" ] || { echo "ERROR: manifest not found: $MANIFEST" >&2; exit 1; }
[ -n "${PROD_DB_URL:-}" ] || { echo "ERROR: PROD_DB_URL is missing or empty" >&2; exit 1; }
[ -n "${PROD_DB_USER:-}" ] || { echo "ERROR: PROD_DB_USER is missing or empty" >&2; exit 1; }
[ -n "${PROD_DB_PASSWORD:-}" ] || { echo "ERROR: PROD_DB_PASSWORD is missing or empty" >&2; exit 1; }

EXPECTED_HOST="mysql-35843000-srhcinepass.i.aivencloud.com"
EXPECTED_PORT="22727"
EXPECTED_DB="defaultdb"
MYSQL_BIN="${PROD_DB_MYSQL_BIN:-mysql}"

url="${PROD_DB_URL#jdbc:mysql://}"
url="${url%%\?*}"
hostport="${url%%/*}"
db="${url#*/}"
host="${hostport%%:*}"
port="${hostport##*:}"
if [ "$port" = "$hostport" ] || [ -z "$port" ]; then port=3306; fi
case "$PROD_DB_URL" in jdbc:mysql://*) ;; *) echo "ERROR: PROD_DB_URL must start with jdbc:mysql://" >&2; exit 1 ;; esac
[ -n "$host" ] && [ -n "$db" ] || { echo "ERROR: could not parse PROD_DB_URL" >&2; exit 1; }
[ "$host" = "$EXPECTED_HOST" ] || { echo "ERROR: unexpected database host" >&2; exit 1; }
[ "$port" = "$EXPECTED_PORT" ] || { echo "ERROR: unexpected database port" >&2; exit 1; }
[ "$db" = "$EXPECTED_DB" ] || { echo "ERROR: unexpected database name" >&2; exit 1; }

OPTFILE="$(mktemp)"
chmod 600 "$OPTFILE"
trap 'rm -f "$OPTFILE"' EXIT
printf '[client]\npassword=%s\n' "$PROD_DB_PASSWORD" > "$OPTFILE"

TMP="$(mktemp -d)"
trap 'rm -f "$OPTFILE"; rm -rf "$TMP"' EXIT
SQLFILE="$TMP/verify.sql"
RAW="$TMP/raw.tsv"
: > "$SQLFILE"
: > "$RAW"

sqlq() { printf "'%s'" "${1//\'/\'\'}"; }
nospace() { printf '%s' "${1// /}"; }
escddl() { printf '%s' "${1//\'/\'\'}"; }

expected_type() {
  local t="${1%%(*}"
  [ "$t" = "boolean" ] && t="tinyint"
  printf '%s' "$t"
}

default_match() {
  # Return a SQL IN-list of accepted COLUMN_DEFAULT spellings.
  local d="$1"
  if [ "$d" = "-" ]; then
    printf "('','NULL')"
  elif [ "$d" = "0" ] || [ "$d" = "FALSE" ]; then
    printf "('0','FALSE','false')"
  else
    printf "(%s)" "$(sqlq "$d")"
  fi
}

while IFS=$'\t' read -r mig kind tbl name f1 f2 f3 f4 blocker ddl; do
  case "$mig" in ''|'#'*) continue ;; esac
  printf -v M "'%s'" "${mig//\'/\'\'}"
  printf -v T "'%s'" "${tbl//\'/\'\'}"
  printf -v N "'%s'" "${name//\'/\'\'}"
  case "$kind" in
    table)
      printf '%s\n' \
        "SELECT $M,'table',$T,$N," \
        " CASE WHEN COUNT(*)=0 THEN 'MISSING'" \
        "      WHEN MAX(ENGINE)='InnoDB' AND MAX(TABLE_COLLATION) LIKE 'utf8mb4%' THEN 'OK'" \
        "      ELSE 'CONFLICT' END,'' FROM INFORMATION_SCHEMA.TABLES" \
        " WHERE TABLE_SCHEMA=DATABASE() AND TABLE_NAME=$T;" >> "$SQLFILE"
      ;;
    pk)
      cols="${f1// /}"
      printf -v cols "'%s'" "$cols"
      printf '%s\n' \
        "SELECT $M,'pk',$T,$N," \
        " CASE WHEN COUNT(*)=0 THEN 'MISSING'" \
        "      WHEN (SELECT REPLACE(GROUP_CONCAT(k.COLUMN_NAME ORDER BY k.ORDINAL_POSITION SEPARATOR ','),' ','')" \
        "            FROM INFORMATION_SCHEMA.KEY_COLUMN_USAGE k" \
        "            WHERE k.TABLE_SCHEMA=DATABASE() AND k.TABLE_NAME=$T AND k.CONSTRAINT_NAME='PRIMARY')=$cols" \
        "      THEN 'OK' ELSE 'CONFLICT' END,'' FROM INFORMATION_SCHEMA.TABLE_CONSTRAINTS" \
        " WHERE TABLE_SCHEMA=DATABASE() AND TABLE_NAME=$T AND CONSTRAINT_TYPE='PRIMARY KEY';" >> "$SQLFILE"
      ;;
    column)
      dtype="${f1%%(*}"
      [ "$dtype" = "boolean" ] && dtype="tinyint"
      printf -v dtype "'%s'" "$dtype"
      printf -v nullable "'%s'" "$f2"
      if [ "$f3" = "-" ]; then
        defs="('','NULL')"
      elif [ "$f3" = "0" ] || [ "$f3" = "FALSE" ]; then
        defs="('0','FALSE','false')"
      else
        printf -v q "'%s'" "${f3//\'/\'\'}"
        defs="($q)"
      fi
      printf '%s\n' \
        "SELECT $M,'column',$T,$N," \
        " CASE WHEN COUNT(*)=0 THEN 'MISSING'" \
        "      WHEN MAX(DATA_TYPE)=$dtype AND MAX(IS_NULLABLE)=$nullable" \
        "       AND REPLACE(IFNULL(MAX(COLUMN_DEFAULT),''),'''','') IN $defs" \
        "      THEN 'OK' ELSE 'CONFLICT' END,'' FROM INFORMATION_SCHEMA.COLUMNS" \
        " WHERE TABLE_SCHEMA=DATABASE() AND TABLE_NAME=$T AND COLUMN_NAME=$N;" >> "$SQLFILE"
      ;;
    index|unique)
      nu=1; [ "$kind" = "unique" ] && nu=0
      cols="${f1// /}"
      printf -v cols "'%s'" "$cols"
      printf '%s\n' \
        "SELECT $M,'$kind',$T,$N," \
        " CASE WHEN COUNT(DISTINCT INDEX_NAME)=0 THEN 'MISSING'" \
        "      WHEN MAX(NON_UNIQUE)=$nu AND" \
        "           (SELECT REPLACE(GROUP_CONCAT(s2.COLUMN_NAME ORDER BY s2.SEQ_IN_INDEX SEPARATOR ','),' ','')" \
        "            FROM INFORMATION_SCHEMA.STATISTICS s2" \
        "            WHERE s2.TABLE_SCHEMA=DATABASE() AND s2.TABLE_NAME=$T AND s2.INDEX_NAME=$N)=$cols" \
        "      THEN 'OK' ELSE 'CONFLICT' END,'' FROM INFORMATION_SCHEMA.STATISTICS" \
        " WHERE TABLE_SCHEMA=DATABASE() AND TABLE_NAME=$T AND INDEX_NAME=$N;" >> "$SQLFILE"
      ;;
    fk)
      printf -v ref "'%s'" "$f1"
      rcols="${f2// /}"
      printf -v rcols "'%s'" "$rcols"
      printf -v ou "'%s'" "$f3"
      printf -v od "'%s'" "$f4"
      printf '%s\n' \
        "SELECT $M,'fk',$T,$N," \
        " CASE WHEN COUNT(*)=0 THEN 'MISSING'" \
        "      WHEN MAX(k.REFERENCED_TABLE_NAME)=$ref AND" \
        "           (SELECT REPLACE(GROUP_CONCAT(k2.COLUMN_NAME ORDER BY k2.ORDINAL_POSITION SEPARATOR ','),' ','')" \
        "            FROM INFORMATION_SCHEMA.KEY_COLUMN_USAGE k2" \
        "            WHERE k2.TABLE_SCHEMA=DATABASE() AND k2.TABLE_NAME=$T AND k2.CONSTRAINT_NAME=$N)=$rcols AND" \
        "           (SELECT REPLACE(GROUP_CONCAT(k2.REFERENCED_COLUMN_NAME ORDER BY k2.ORDINAL_POSITION SEPARATOR ','),' ','')" \
        "            FROM INFORMATION_SCHEMA.KEY_COLUMN_USAGE k2" \
        "            WHERE k2.TABLE_SCHEMA=DATABASE() AND k2.TABLE_NAME=$T AND k2.CONSTRAINT_NAME=$N)='id' AND" \
        "           MAX(rc.UPDATE_RULE)=$ou AND MAX(rc.DELETE_RULE)=$od" \
        "      THEN 'OK' ELSE 'CONFLICT' END,''" \
        " FROM INFORMATION_SCHEMA.KEY_COLUMN_USAGE k" \
        " JOIN INFORMATION_SCHEMA.REFERENTIAL_CONSTRAINTS rc" \
        "   ON rc.CONSTRAINT_SCHEMA=k.CONSTRAINT_SCHEMA AND rc.CONSTRAINT_NAME=k.CONSTRAINT_NAME AND rc.TABLE_NAME=k.TABLE_NAME" \
        " WHERE k.TABLE_SCHEMA=DATABASE() AND k.TABLE_NAME=$T AND k.CONSTRAINT_NAME=$N;" >> "$SQLFILE"
      ;;
    *)
      echo "ERROR: unknown manifest kind '$kind'" >&2
      exit 1
      ;;
  esac

  if [ "$blocker" != "-" ]; then
    printf '%s\n' \
      "SELECT $M,'blocker',$T,$N," \
      " CASE WHEN ($blocker) > 0 THEN 'BLOCK' ELSE 'CLEAR' END, CAST(($blocker) AS CHAR);" >> "$SQLFILE"
  fi
done < "$MANIFEST"

# One authenticated TCP/TLS session# One authenticated TCP/TLS session, read-only SELECTs only.
"$MYSQL_BIN" \
  --defaults-extra-file="$OPTFILE" \
  --host="$host" --port="$port" --user="$PROD_DB_USER" --database="$db" \
  --protocol=TCP --ssl-mode=REQUIRED --connect-timeout=10 \
  --batch --skip-column-names --default-character-set=utf8mb4 \
  < "$SQLFILE" > "$RAW"

declare -A OKCNT=() MISSCNT=() CONFCNT=() CONDBLK=()
declare -A BLOCKER=() MISSINGOBJ=()
tab="$(printf '\t')"
while IFS="$tab" read -r mig kind tbl name status extra; do
  [ -z "${mig:-}" ] && continue
  if [ "$kind" = "blocker" ]; then
    BLOCKER["$mig|$name"]="$status"
    continue
  fi
  case "$status" in
    OK) OKCNT["$mig"]=$(( ${OKCNT[$mig]:-0} + 1 )) ;;
    CONFLICT) CONFCNT["$mig"]=$(( ${CONFCNT[$mig]:-0} + 1 )) ;;
    MISSING)
      MISSCNT["$mig"]=$(( ${MISSCNT[$mig]:-0} + 1 ))
      MISSINGOBJ["$mig|$kind|$tbl|$name"]=1
      ;;
  esac
done < "$RAW"

# A missing conditional object with duplicate blockers is CONDITIONALLY BLOCKED,
# not PARTIALLY PRESENT and never FULLY VERIFIED.
while IFS=$'\t' read -r mig kind tbl name f1 f2 f3 f4 blocker ddl; do
  case "$mig" in ''|'#'*) continue ;; esac
  key="$mig|$kind|$tbl|$name"
  if [ -n "${MISSINGOBJ[$key]:-}" ] && [ "${BLOCKER[$mig|$name]:-}" = "BLOCK" ]; then
    CONDBLK["$mig"]=$(( ${CONDBLK[$mig]:-0} + 1 ))
    MISSCNT["$mig"]=$(( ${MISSCNT[$mig]:-0} - 1 ))
    unset 'MISSINGOBJ[$key]'
  fi
done < "$MANIFEST"

: > "$REPORT"
: > "$REPAIR"
{
  echo "-- Generated by verify-schema-objects.sh."
  echo "-- Additive only. No DROP / TRUNCATE / DELETE / UPDATE."
  echo "-- Execute ONLY through the approved GitHub-hosted workflow."
  echo "-- Migration 011 effects must never be applied from a local session."
  echo "SET @dbname = DATABASE();"
} >> "$REPAIR"

for mig in 000 001 002 003 004 005 006 007 008 009 010 011 012 013 014 015 016; do
  ok=${OKCNT[$mig]:-0}; miss=${MISSCNT[$mig]:-0}
  conf=${CONFCNT[$mig]:-0}; cond=${CONDBLK[$mig]:-0}
  if [ "$conf" -gt 0 ]; then
    cls="CONFLICT"
  elif [ "$cond" -gt 0 ]; then
    cls="CONDITIONALLY BLOCKED"
  elif [ "$ok" -gt 0 ] && [ "$miss" -gt 0 ]; then
    cls="PARTIALLY PRESENT"
  elif [ "$miss" -gt 0 ]; then
    cls="MISSING"
  elif [ "$ok" -gt 0 ]; then
    cls="FULLY VERIFIED"
  else
    cls="MISSING"
  fi
  printf '%s\t%s\tok=%d missing=%d conflict=%d condblocked=%d\n' "$mig" "$cls" "$ok" "$miss" "$conf" "$cond" >> "$REPORT"
done

while IFS=$'\t' read -r mig kind tbl name f1 f2 f3 f4 blocker ddl; do
  case "$mig" in ''|'#'*) continue ;; esac
  key="$mig|$kind|$tbl|$name"
  [ -n "${MISSINGOBJ[$key]:-}" ] || continue
  printf -v T "'%s'" "${tbl//\'/\'\'}"
  printf -v N "'%s'" "${name//\'/\'\'}"
  D="${ddl//\'/\'\'}"
  echo "-- $mig $kind $tbl.$name" >> "$REPAIR"
  case "$kind" in
    table)
      echo "$ddl" >> "$REPAIR"
      ;;
    column)
      cat >> "$REPAIR" <<SQL
SET @c=(SELECT COUNT(*) FROM INFORMATION_SCHEMA.COLUMNS WHERE TABLE_SCHEMA=@dbname AND TABLE_NAME=$T AND COLUMN_NAME=$N);
SET @s=IF(@c>0,'SELECT 1','$D');
PREPARE st FROM @s; EXECUTE st; DEALLOCATE PREPARE st;
SQL
      ;;
    pk)
      cat >> "$REPAIR" <<SQL
SET @c=(SELECT COUNT(*) FROM INFORMATION_SCHEMA.TABLE_CONSTRAINTS WHERE TABLE_SCHEMA=@dbname AND TABLE_NAME=$T AND CONSTRAINT_TYPE='PRIMARY KEY');
SET @s=IF(@c>0,'SELECT 1','$D');
PREPARE st FROM @s; EXECUTE st; DEALLOCATE PREPARE st;
SQL
      ;;
    index|unique)
      cat >> "$REPAIR" <<SQL
SET @c=(SELECT COUNT(*) FROM INFORMATION_SCHEMA.STATISTICS WHERE TABLE_SCHEMA=@dbname AND TABLE_NAME=$T AND INDEX_NAME=$N);
SET @s=IF(@c>0,'SELECT 1','$D');
PREPARE st FROM @s; EXECUTE st; DEALLOCATE PREPARE st;
SQL
      ;;
    fk)
      cat >> "$REPAIR" <<SQL
SET @c=(SELECT COUNT(*) FROM INFORMATION_SCHEMA.TABLE_CONSTRAINTS WHERE TABLE_SCHEMA=@dbname AND TABLE_NAME=$T AND CONSTRAINT_NAME=$N);
SET @s=IF(@c>0,'SELECT 1','$D');
PREPARE st FROM @s; EXECUTE st; DEALLOCATE PREPARE st;
SQL
      ;;
  esac
done < "$MANIFEST"

echo ":: Object verification summary"
cat "$REPORT"

case "$MODE" in
  gate-repair)
    if grep -qE $'\t(CONFLICT|CONDITIONALLY BLOCKED)\t' "$REPORT"; then
      echo "ERROR: object verification found CONFLICT or CONDITIONALLY BLOCKED migrations" >&2
      exit 1
    fi
    echo ":: gate-repair passed"
    ;;
  gate-complete)
    bad=0
    while IFS=$'\t' read -r mig cls detail; do
      [ "$cls" = "FULLY VERIFIED" ] || bad=$((bad + 1))
    done < "$REPORT"
    if [ "$bad" -gt 0 ]; then
      echo "ERROR: $bad migration(s) are not FULLY VERIFIED; refusing to proceed" >&2
      exit 1
    fi
    echo ":: gate-complete passed"
    ;;
esac
