#!/usr/bin/env bash
# Object-level schema reconciliation for SRH CinePass migrations listed in the manifest.
#
# READ-ONLY against production. Generates:
#   1. a per-migration report with one of five statuses:
#        FULLY VERIFIED | PARTIALLY PRESENT | MISSING | CONFLICT | CONDITIONALLY BLOCKED
#   2. a guarded, additive-only repair SQL file containing DDL for genuinely
#      missing objects only. Conditional indexes with duplicate blockers are
#      excluded and reported as CONDITIONALLY BLOCKED.
#
# Usage:
#   verify-schema-objects.sh <manifest> <report-out> <repair-sql-out> [mode] [diag-out]
# diag-out (optional) defaults to <report-out without .tsv>-conflicts.tsv and
# contains one row per CONFLICT with expected, actual, mismatching attributes
# and whether the original migration SQL explicitly requires the attribute.
# Modes:
#   report        (default) write report + repair SQL, always exit 0
#   gate-repair   additionally fail if any CONFLICT or CONDITIONALLY BLOCKED
#   gate-complete additionally fail unless every manifest migration is FULLY VERIFIED
#
# Manifest kinds beginning with "final-" (final-column / final-fk) assert a
# shape produced by a migration that changes an object created earlier. They
# are ignored by report/gate-repair because the old shape is expected before
# the migration runs, and are enforced only by gate-complete after it.
#
# Credentials: PROD_DB_URL / PROD_DB_USER / PROD_DB_PASSWORD (never printed).
# All MySQL calls use --protocol=TCP --ssl-mode=REQUIRED and a mode-0600
# option file removed by an EXIT trap.
set -euo pipefail

usage() {
  echo "Usage: $0 <manifest> <report-out> <repair-sql-out> [report|gate-repair|gate-complete] [diag-out]" >&2
}

[ $# -ge 3 ] || { usage; exit 2; }
MANIFEST="$1"
REPORT="$2"
REPAIR="$3"
MODE="${4:-report}"
DIAG_OUT="${5:-${REPORT%.tsv}-conflicts.tsv}"
case "$MODE" in
  report|gate-repair|gate-complete) ;;
  *) usage; exit 2 ;;
esac
# Create an empty, valid TSV before any database work. This guarantees the
# artifact exists even if verification exits non-zero because of conflicts.
mkdir -p "$(dirname "$DIAG_OUT")"
printf 'migration\tobject_type\ttable\tobject\texpected\tactual\tmismatching_attributes\tmigration_sql_requires\n' > "$DIAG_OUT"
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
DIAGFILE="$TMP/diag.sql"
DIAGRAW="$TMP/diag.tsv"
TABLESFILE="$TMP/tables"
: > "$SQLFILE"
: > "$RAW"
: > "$DIAGFILE"
: > "$DIAGRAW"
: > "$TABLESFILE"

sqlq() { printf "'%s'" "${1//\'/\'\'}"; }
nospace() { printf '%s' "${1// /}"; }
escddl() { printf '%s' "${1//\'/\'\'}"; }

# Local FK columns are not a separate manifest field; they are authoritative in
# the repair DDL, e.g. `FOREIGN KEY (location_id) REFERENCES locations (id)`.
fk_local_cols() {
  local ddl="$1"
  if [[ "$ddl" =~ FOREIGN[[:space:]]+KEY[[:space:]]*\(([^\)]*)\) ]]; then
    printf '%s' "${BASH_REMATCH[1]// /}"
  fi
}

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

ddl_requires() {
  local ddl="$1" kind="$2" f1="$3" f2="$4" f3="$5" f4="$6" out=""
  local token
  case "$kind" in
    column|final-column)
      [[ "$ddl" == *"$f1"* ]] && out="${out}type "
      [ "$f2" = "NO" ] && [[ "$ddl" == *"NOT NULL"* ]] && out="${out}nullability "
      [ "$f3" != "-" ] && [[ "$ddl" == *"$f3"* ]] && out="${out}default "
      ;;
    table)
      [[ "$ddl" == *"$f1"* ]] && out="${out}engine "
      [[ "$ddl" == *"$f3"* ]] && out="${out}collation "
      ;;
    index|unique|pk)
      [[ "$ddl" == *"${f1// /}"* ]] && out="${out}columns "
      ;;
    fk|final-fk)
      local lc
      lc="$(fk_local_cols "$ddl")"
      [[ "$ddl" == *"$f1"* ]] && out="${out}referenced_table "
      [ -n "$lc" ] && [[ "$ddl" == *"FOREIGN KEY ($lc)"* ]] && out="${out}local_columns "
      [ "$f3" != "-" ] && [[ "$ddl" == *"ON UPDATE $f3"* ]] && out="${out}on_update "
      [ "$f4" != "-" ] && [[ "$ddl" == *"ON DELETE $f4"* ]] && out="${out}on_delete "
      ;;
  esac
  [ -n "$out" ] && printf '%s' "${out% }" || printf 'none'
}

while IFS=$'\t' read -r mig kind tbl name f1 f2 f3 f4 blocker ddl; do
  case "$mig" in ''|'#'*) continue ;; esac
  # "final-*" rows assert the shape produced by a migration whose objects
  # already exist with an earlier shape. They must not be evaluated by the
  # pre-apply gate (before the migration runs they are expected to differ), but
  # gate-complete must enforce them after all migrations are applied.
  if [[ "$kind" == final-* && "$MODE" != "gate-complete" ]]; then
    continue
  fi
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
    column|final-column)
      # A manifest nullability of "-" means the attribute is legitimately
      # changed by a later migration (for example 017 makes bookings.show_id
      # nullable). The SQL shape is still verified here; the later migration
      # must carry an explicit row that enforces the final nullability.
      nullcond=""
      if [ "$f2" != "-" ]; then
        printf -v nullable "'%s'" "$f2"
        nullcond=" AND MAX(IS_NULLABLE)=$nullable"
      fi
      # A manifest default of "-" means "no default requirement" (the legacy
      # migration default may legitimately differ from production). Only an
      # explicitly recorded default is enforced.
      defcond=""
      if [ "$f3" != "-" ]; then
        if [ "$f3" = "0" ] || [ "$f3" = "FALSE" ]; then
          defs="('0','FALSE','false')"
        else
          printf -v q "'%s'" "${f3//\'/\'\'}"
          defs="($q)"
        fi
        defcond=" AND REPLACE(IFNULL(MAX(COLUMN_DEFAULT),''),'''','') IN $defs"
      fi
      if [ "$f1" = "enum" ]; then
        # Exact ENUM value-set validation, order independent. CHAR(39)/CHAR(34)
        # convert the COLUMN_TYPE single-quoted list into a JSON array.
        enum_values="${f4// /}"
        IFS=',' read -ra enum_items <<< "$enum_values"
        enum_count=${#enum_items[@]}
        json_expr="(SELECT CAST(CONCAT('[',REPLACE(REPLACE(REPLACE(COLUMN_TYPE,'enum(',''),')',''),CHAR(39),CHAR(34)),']') AS JSON) FROM INFORMATION_SCHEMA.COLUMNS WHERE TABLE_SCHEMA=DATABASE() AND TABLE_NAME=$T AND COLUMN_NAME=$N)"
        enum_cond="JSON_LENGTH($json_expr)=$enum_count"
        for ev in "${enum_items[@]}"; do
          printf -v jv "'\"%s\"'" "$ev"
          enum_cond="$enum_cond AND JSON_CONTAINS($json_expr,$jv)"
        done
        printf '%s\n' \
          "SELECT $M,'$kind',$T,$N," \
          " CASE WHEN COUNT(*)=0 THEN 'MISSING'" \
          "      WHEN 1=1$nullcond AND $enum_cond$defcond" \
          "      THEN 'OK' ELSE 'CONFLICT' END,'' FROM INFORMATION_SCHEMA.COLUMNS" \
          " WHERE TABLE_SCHEMA=DATABASE() AND TABLE_NAME=$T AND COLUMN_NAME=$N;" >> "$SQLFILE"
      else
        dtype="${f1%%(*}"
        [ "$dtype" = "boolean" ] && dtype="tinyint"
        printf -v dtype "'%s'" "$dtype"
        printf '%s\n' \
          "SELECT $M,'$kind',$T,$N," \
          " CASE WHEN COUNT(*)=0 THEN 'MISSING'" \
          "      WHEN MAX(DATA_TYPE)=$dtype$nullcond$defcond" \
          "      THEN 'OK' ELSE 'CONFLICT' END,'' FROM INFORMATION_SCHEMA.COLUMNS" \
          " WHERE TABLE_SCHEMA=DATABASE() AND TABLE_NAME=$T AND COLUMN_NAME=$N;" >> "$SQLFILE"
      fi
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
    fk|final-fk)
      # Manifest FK fields: f1=referenced table, f2=referenced column(s),
      # f3=ON UPDATE rule, f4=ON DELETE rule. The local FK column(s) are taken
      # from the repair DDL. Verify BOTH sides so the check is not weakened.
      printf -v ref "'%s'" "$f1"
      rcols="${f2// /}"
      printf -v rcols "'%s'" "$rcols"
      lcols="$(fk_local_cols "$ddl")"
      if [ -z "$lcols" ]; then
        echo "ERROR: cannot derive local FK columns for $tbl.$name from repair DDL" >&2
        exit 1
      fi
      printf -v lcols "'%s'" "$lcols"
      # "-" here means a later migration changes the rule (017 re-creates
      # fk_core_bookings_show with ON DELETE SET NULL). The FK identity and its
      # referenced/local columns are still verified; the final rule is enforced
      # by the later migration's explicit manifest row.
      rulecond=""
      if [ "$f3" != "-" ]; then
        printf -v ou "'%s'" "$f3"
        rulecond="$rulecond AND MAX(rc.UPDATE_RULE)=$ou"
      fi
      if [ "$f4" != "-" ]; then
        printf -v od "'%s'" "$f4"
        rulecond="$rulecond AND MAX(rc.DELETE_RULE)=$od"
      fi
      printf '%s\n' \
        "SELECT $M,'$kind',$T,$N," \
        " CASE WHEN COUNT(*)=0 THEN 'MISSING'" \
        "      WHEN MAX(k.REFERENCED_TABLE_NAME)=$ref AND" \
        "           (SELECT REPLACE(GROUP_CONCAT(k2.REFERENCED_COLUMN_NAME ORDER BY k2.ORDINAL_POSITION SEPARATOR ','),' ','')" \
        "            FROM INFORMATION_SCHEMA.KEY_COLUMN_USAGE k2" \
        "            WHERE k2.TABLE_SCHEMA=DATABASE() AND k2.TABLE_NAME=$T AND k2.CONSTRAINT_NAME=$N)=$rcols AND" \
        "           (SELECT REPLACE(GROUP_CONCAT(k2.COLUMN_NAME ORDER BY k2.ORDINAL_POSITION SEPARATOR ','),' ','')" \
        "            FROM INFORMATION_SCHEMA.KEY_COLUMN_USAGE k2" \
        "            WHERE k2.TABLE_SCHEMA=DATABASE() AND k2.TABLE_NAME=$T AND k2.CONSTRAINT_NAME=$N)=$lcols$rulecond" \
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

  printf '%s\n' "$tbl" >> "$TABLESFILE"

  if [ "$blocker" != "-" ]; then
    printf '%s\n' \
      "SELECT $M,'blocker',$T,$N," \
      " CASE WHEN ($blocker) > 0 THEN 'BLOCK' ELSE 'CLEAR' END, CAST(($blocker) AS CHAR);" >> "$SQLFILE"
  fi
done < "$MANIFEST"

# --- Read-only definition capture for every manifest table ------------------
TLIST=""
while IFS= read -r tb; do
  [ -z "$tb" ] && continue
  printf -v q "'%s'" "${tb//\'/\'\'}"
  if [ -z "$TLIST" ]; then TLIST="$q"; else TLIST="$TLIST,$q"; fi
done < <(sort -u "$TABLESFILE")

cat >> "$DIAGFILE" <<SQL
SELECT 'table', TABLE_NAME, TABLE_NAME,
       CONCAT(ENGINE,'|',TABLE_COLLATION)
FROM INFORMATION_SCHEMA.TABLES
WHERE TABLE_SCHEMA=DATABASE() AND TABLE_NAME IN ($TLIST);
SELECT 'column', TABLE_NAME, COLUMN_NAME,
       CONCAT(COLUMN_TYPE,'|',IS_NULLABLE,'|',IFNULL(COLUMN_DEFAULT,'<NULL>'))
FROM INFORMATION_SCHEMA.COLUMNS
WHERE TABLE_SCHEMA=DATABASE() AND TABLE_NAME IN ($TLIST);
SELECT 'index', TABLE_NAME, INDEX_NAME,
       CONCAT(REPLACE(GROUP_CONCAT(COLUMN_NAME ORDER BY SEQ_IN_INDEX SEPARATOR ','),' ',''),'|',MAX(NON_UNIQUE))
FROM INFORMATION_SCHEMA.STATISTICS
WHERE TABLE_SCHEMA=DATABASE() AND TABLE_NAME IN ($TLIST)
GROUP BY TABLE_NAME, INDEX_NAME;
SELECT 'pk', k.TABLE_NAME, 'PRIMARY',
       REPLACE(GROUP_CONCAT(k.COLUMN_NAME ORDER BY k.ORDINAL_POSITION SEPARATOR ','),' ','')
FROM INFORMATION_SCHEMA.KEY_COLUMN_USAGE k
WHERE k.TABLE_SCHEMA=DATABASE() AND k.TABLE_NAME IN ($TLIST) AND k.CONSTRAINT_NAME='PRIMARY'
GROUP BY k.TABLE_NAME;
SELECT 'fk', k.TABLE_NAME, k.CONSTRAINT_NAME,
       CONCAT(MAX(k.REFERENCED_TABLE_NAME),'|',
              REPLACE(GROUP_CONCAT(k.REFERENCED_COLUMN_NAME ORDER BY k.ORDINAL_POSITION SEPARATOR ','),' ',''),'|',
              REPLACE(GROUP_CONCAT(k.COLUMN_NAME ORDER BY k.ORDINAL_POSITION SEPARATOR ','),' ',''),'|',
              MAX(rc.UPDATE_RULE),'|',MAX(rc.DELETE_RULE))
FROM INFORMATION_SCHEMA.KEY_COLUMN_USAGE k
JOIN INFORMATION_SCHEMA.REFERENTIAL_CONSTRAINTS rc
  ON rc.CONSTRAINT_SCHEMA=k.CONSTRAINT_SCHEMA AND rc.CONSTRAINT_NAME=k.CONSTRAINT_NAME AND rc.TABLE_NAME=k.TABLE_NAME
WHERE k.TABLE_SCHEMA=DATABASE() AND k.TABLE_NAME IN ($TLIST)
GROUP BY k.TABLE_NAME, k.CONSTRAINT_NAME;
SQL

# One authenticated TCP/TLS session, read-only SELECTs only.
"$MYSQL_BIN" \
  --defaults-extra-file="$OPTFILE" \
  --host="$host" --port="$port" --user="$PROD_DB_USER" --database="$db" \
  --protocol=TCP --ssl-mode=REQUIRED --connect-timeout=10 \
  --batch --skip-column-names --default-character-set=utf8mb4 \
  < "$SQLFILE" > "$RAW"

"$MYSQL_BIN" \
  --defaults-extra-file="$OPTFILE" \
  --host="$host" --port="$port" --user="$PROD_DB_USER" --database="$db" \
  --protocol=TCP --ssl-mode=REQUIRED --connect-timeout=10 \
  --batch --skip-column-names --default-character-set=utf8mb4 \
  < "$DIAGFILE" > "$DIAGRAW"

declare -A OKCNT=() MISSCNT=() CONFCNT=() CONDBLK=()
declare -A BLOCKER=() MISSINGOBJ=() CONFLICTOBJ=() ACTUAL=()
tab="$(printf '\t')"
while IFS="$tab" read -r mig kind tbl name status extra; do
  [ -z "${mig:-}" ] && continue
  if [ "$kind" = "blocker" ]; then
    BLOCKER["$mig|$name"]="$status"
    continue
  fi
  case "$status" in
    OK) OKCNT["$mig"]=$(( ${OKCNT[$mig]:-0} + 1 )) ;;
    CONFLICT)
      CONFCNT["$mig"]=$(( ${CONFCNT[$mig]:-0} + 1 ))
      CONFLICTOBJ["$mig|$kind|$tbl|$name"]=1
      ;;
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

MANIFEST_MIGRATIONS=()
while IFS= read -r mig; do
  MANIFEST_MIGRATIONS+=("$mig")
done < <(awk -F'\t' '$1 !~ /^#/ && NF > 2 { print $1 }' "$MANIFEST" | sort -u)

for mig in "${MANIFEST_MIGRATIONS[@]}"; do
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
    column|final-column)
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
    fk|final-fk)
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

# --- Conflict diagnostics: expected vs actual from INFORMATION_SCHEMA -------
while IFS="$tab" read -r dkind dtbl dname ddef; do
  [ -z "${dkind:-}" ] && continue
  ACTUAL["$dtbl|$dkind|$dname"]="$ddef"
done < "$DIAGRAW"

norm_enum() {
  local s="$1"
  s="${s#enum(}"; s="${s%)}"
  s="${s//\'/}"; s="${s// /}"
  printf '%s' "$s"
}

enum_set_equal() {
  local a b
  a="$(norm_enum "$1")"; b="$(norm_enum "$2")"
  [ "$a" = "$b" ] && return 0
  local IFS=,
  local -A seen=()
  local -a aa=() bb=()
  read -ra aa <<< "$a"
  read -ra bb <<< "$b"
  [ "${#aa[@]}" -eq "${#bb[@]}" ] || return 1
  local x
  for x in "${aa[@]}"; do seen["$x"]=1; done
  for x in "${bb[@]}"; do [ -n "${seen[$x]:-}" ] || return 1; done
  return 0
}

expect_def() {
  local kind="$1" f1="$2" f2="$3" f3="$4" f4="$5" ddl="${6:-}" nu
  case "$kind" in
    column|final-column)
      if [ "$f1" = "enum" ]; then
        printf 'type=enum(%s)|null=%s|default=%s' "${f4// /}" "$f2" "$f3"
      else
        printf 'type=%s|null=%s|default=%s' "${f1%%(*}" "$f2" "$f3"
      fi
      ;;
    table)  printf 'engine=%s|collation=%s' "$f1" "$f3" ;;
    index|unique) nu=1; [ "$kind" = "unique" ] && nu=0; printf 'columns=%s|non_unique=%s' "${f1// /}" "$nu" ;;
    fk|final-fk) printf 'ref=%s|cols=%s|local=%s|on_update=%s|on_delete=%s' "$f1" "${f2// /}" "$(fk_local_cols "$ddl")" "$f3" "$f4" ;;
    pk) printf 'columns=%s' "${f1// /}" ;;
  esac
}

norm_default() {
  local d="$1"
  [ "$d" = "-" ] && { printf '<none>'; return; }
  [ "$d" = "<NULL>" ] || [ -z "$d" ] || [ "$d" = "NULL" ] && { printf '<none>'; return; }
  [ "$d" = "FALSE" ] || [ "$d" = "false" ] && { printf '0'; return; }
  printf '%s' "$d"
}

mismatch_flags() {
  local kind="$1" exp="$2" act="$3" flags="" e1 e2 e3 e4 a1 a2 a3 a4
  case "$kind" in
    column|final-column)
      IFS='|' read -r e1 e2 e3 <<< "$exp"
      IFS='|' read -r a1 a2 a3 <<< "$act"
      e3raw="${e3#default=}"
      a3="$(norm_default "$a3")"; e3="$(norm_default "$e3raw")"
      case "$e1" in
        type=enum\(*) enum_set_equal "${e1#type=}" "$a1" || flags="${flags}type " ;;
        *) [ "$e1" = "type=${a1%%(*}" ] || flags="${flags}type " ;;
      esac
      [ "$e2" = "null=-" ] || [ "$e2" = "null=$a2" ] || flags="${flags}nullability "
      # "-" means no default requirement, so a differing production default is
      # not a conflict.
      [ "$e3raw" = "-" ] || [ "$e3" = "$a3" ] || flags="${flags}default "
      ;;
    table)
      IFS='|' read -r e1 e2 <<< "$exp"
      IFS='|' read -r a1 a2 <<< "$act"
      [ "$e1" = "engine=$a1" ] || flags="${flags}engine "
      [ "$e2" = "collation=$a2" ] || flags="${flags}collation "
      ;;
    index|unique)
      IFS='|' read -r e1 e2 <<< "$exp"
      IFS='|' read -r a1 a2 <<< "$act"
      [ "$e1" = "columns=$a1" ] || flags="${flags}column_order "
      [ "$e2" = "non_unique=$a2" ] || flags="${flags}uniqueness "
      ;;
    fk|final-fk)
      IFS='|' read -r e1 e2 e3 e4 e5 <<< "$exp"
      IFS='|' read -r a1 a2 a3 a4 a5 <<< "$act"
      [ "$e1" = "ref=$a1" ] || flags="${flags}referenced_table "
      [ "$e2" = "cols=$a2" ] || flags="${flags}referenced_columns "
      [ "$e3" = "local=$a3" ] || flags="${flags}local_columns "
      [ "$e4" = "on_update=-" ] || [ "$e4" = "on_update=$a4" ] || flags="${flags}on_update "
      [ "$e5" = "on_delete=-" ] || [ "$e5" = "on_delete=$a5" ] || flags="${flags}on_delete "
      ;;
    pk)
      [ "$exp" = "columns=$act" ] || flags="${flags}columns "
      ;;
  esac
  [ -n "$flags" ] && printf '%s' "${flags% }" || printf 'unresolved'
}

printf 'migration\tobject_type\ttable\tobject\texpected\tactual\tmismatching_attributes\tmigration_sql_requires\n' > "$DIAG_OUT"
while IFS=$'\t' read -r mig kind tbl name f1 f2 f3 f4 blocker ddl; do
  case "$mig" in ''|'#'*) continue ;; esac
  ckey="$mig|$kind|$tbl|$name"
  [ -n "${CONFLICTOBJ[$ckey]:-}" ] || continue
  lookup="$kind"
  case "$lookup" in
    unique) lookup="index" ;;
    final-column) lookup="column" ;;
    final-fk) lookup="fk" ;;
  esac
  exp="$(expect_def "$kind" "$f1" "$f2" "$f3" "$f4" "$ddl")"
  act="${ACTUAL[$tbl|$lookup|$name]:-<not captured>}"
  mm="$(mismatch_flags "$kind" "$exp" "$act")"
  req="$(ddl_requires "$ddl" "$kind" "$f1" "$f2" "$f3" "$f4")"
  printf '%s\t%s\t%s\t%s\t%s\t%s\t%s\t%s\n' "$mig" "$kind" "$tbl" "$name" "$exp" "$act" "$mm" "$req" >> "$DIAG_OUT"
done < "$MANIFEST"
echo ":: Conflict diagnostics written to $DIAG_OUT ($(($(wc -l < "$DIAG_OUT") - 1)) conflicts)"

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
    offenders=()
    while IFS=$'\t' read -r mig cls detail; do
      if [ "$cls" != "FULLY VERIFIED" ]; then
        bad=$((bad + 1))
        offenders+=("$mig ($cls)")
      fi
    done < "$REPORT"
    if [ "$bad" -gt 0 ]; then
      echo "ERROR: $bad migration(s) are not FULLY VERIFIED: ${offenders[*]}" >&2
      echo "ERROR: apply the missing objects through the protected migration workflow before deploying." >&2
      exit 1
    fi
    echo ":: gate-complete passed"
    ;;
esac
