#!/usr/bin/env bash
# Tests for object-level verification and truthful baseline reconciliation.
# Uses a simulated mysql client. No production connection, no DDL/DML executed.
set -euo pipefail

ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")/../../.." && pwd)"
VERIFY="$ROOT/backend/scripts/verify-schema-objects.sh"
BASELINE="$ROOT/backend/scripts/reconcile-baseline.sh"
MANIFEST="$ROOT/backend/database/migration-validation/object-manifest.tsv"
MIGDIR="$ROOT/backend/database/migrations"
TMP="$(mktemp -d)"
trap 'rm -rf "$TMP"' EXIT
BIN="$TMP/bin"
mkdir -p "$BIN"

export FAKE_STATE="$TMP/state.json"
export FAKE_MIGDIR="$MIGDIR"
export FAKE_FIXTURE="$ROOT/backend/scripts/tests/fixtures/production-conflicts-21.tsv"
export FAKE_MANIFEST="$MANIFEST"

# GitHub runners provide python3 natively; provide a local shim when absent.
if ! command -v python3 >/dev/null 2>&1; then
  PY="$(command -v python3.13 || command -v python)"
  [ -n "$PY" ] || { echo "python3 required for simulated mysql" >&2; exit 1; }
  printf '#!/usr/bin/env bash\nexec "%s" "$@"\n' "$PY" > "$BIN/python3"
  chmod +x "$BIN/python3"
fi

cat > "$BIN/mysql" <<'PY'
#!/usr/bin/env python3
import sys, os, re, json, glob, hashlib
sql = ''
for i, a in enumerate(sys.argv[1:]):
    if a == '-e' and i + 1 < len(sys.argv[1:]):
        sql = sys.argv[1:][i + 1]
if not sql:
    sql = sys.stdin.read()
dump = os.environ.get('FAKE_SQL_DUMP', '')
if dump:
    with open(dump, 'a') as fh:
        fh.write(sql + '\n;\n')
scenario = os.environ.get('FAKE_SCENARIO', 'full')
state_path = os.environ.get('FAKE_STATE', '')
migdir = os.environ.get('FAKE_MIGDIR', '')
fixture_path = os.environ.get('FAKE_FIXTURE', '')
fixture_rows = []
if fixture_path and os.path.exists(fixture_path):
    import csv
    with open(fixture_path, newline='') as fh:
        for row in csv.DictReader(fh, delimiter='\t'):
            fixture_rows.append((row['migration'], row['kind'] if 'kind' in row else row['object_type'],
                                 row['table'], row['object'], row['actual']))
state = {}
if state_path and os.path.exists(state_path):
    state = json.load(open(state_path))
manifest = {}
manifest_path = os.environ.get('FAKE_MANIFEST', '')
if manifest_path and os.path.exists(manifest_path):
    for line in open(manifest_path, encoding='utf-8'):
        if not line.strip() or line.startswith('#'):
            continue
        p = line.rstrip('\r\n').split('\t')
        manifest[(p[0], p[1], p[2], p[3])] = p
if scenario.startswith('baseline') and not state:
    for f in sorted(glob.glob(os.path.join(migdir, '*.sql'))):
        name = os.path.basename(f)
        if scenario == 'baseline_prefix' and name.startswith(
                ('017_', '018_', '019_', '020_', '021_', '022_', '023_')):
            continue
        state[name] = hashlib.sha256(open(f, 'rb').read()).hexdigest()

def checksum(fn):
    for f in glob.glob(os.path.join(migdir, '*.sql')):
        if os.path.basename(f) == fn:
            return hashlib.sha256(open(f, 'rb').read()).hexdigest()
    return ''

# (migration, table, object, actual definition) for the 11 reported conflicts.
eleven = [
 ('004','movie','status','varchar(255)|YES|<NULL>'),
 ('004','movie','source','varchar(255)|YES|<NULL>'),
 ('006','movie_interactions','view_count','int|NO|<NULL>'),
 ('006','user_preferences','preferred_genres','varchar(255)|YES|<NULL>'),
 ('008','support_tickets','source','varchar(20)|NO|<NULL>'),
 ('008','support_tickets','priority','varchar(20)|NO|<NULL>'),
 ('008','support_tickets','status','varchar(20)|NO|<NULL>'),
 ('008','support_tickets','ticket_reference','varchar(255)|NO|<NULL>'),
 ('008','support_notifications','is_read','tinyint(1)|NO|<NULL>'),
 ('008','support_messages','internal_note','tinyint(1)|NO|<NULL>'),
  ('015','support_tickets','version','bigint|NO|<NULL>'),
]

fixture_keys = set((m, t, o) for m, k, t, o, a in fixture_rows)
archived_keys = set((m, t, o) for m, k, t, o, a in fixture_rows
                    if t == 'shows' and o == 'status')

if scenario.startswith('baseline'):
    for stmt in sql.split(';'):
        s = stmt.strip()
        if not s:
            continue
        up = s.upper()
        if 'INFORMATION_SCHEMA.TABLES' in up and 'SCHEMA_MIGRATIONS' in up:
            print('1')
        elif up.startswith('CREATE TABLE IF NOT EXISTS SCHEMA_MIGRATIONS'):
            pass
        elif up.startswith('INSERT INTO SCHEMA_MIGRATIONS'):
            m = re.search(r"VALUES \('([^']+)',\s*'([^']+)'", s)
            if m:
                state[m.group(1)] = m.group(2)
        elif 'COUNT(*) FROM SCHEMA_MIGRATIONS' in up and 'FILENAME=' in up:
            m = re.search(r"filename='([^']+)'", s, re.I)
            fn = m.group(1) if m else ''
            if scenario == 'baseline_partial' and fn.startswith('016_'):
                print('0')
            else:
                print('1' if fn in state else '0')
        elif 'COUNT(*) FROM SCHEMA_MIGRATIONS' in up:
            print(str(len(state)))
        elif 'SELECT CHECKSUM FROM SCHEMA_MIGRATIONS' in up:
            m = re.search(r"filename='([^']+)'", s, re.I)
            fn = m.group(1) if m else ''
            val = state.get(fn, '')
            if scenario == 'baseline_badsum' and fn.startswith('016_'):
                val = '0' * 64
            print(val)
    if state_path:
        json.dump(state, open(state_path, 'w'))
    sys.exit(0)

# ---- object verification scenarios ----
pat = re.compile(r"SELECT\s+'(\d{3})','([\w-]+)','([\w]+)','([\w]+)'", re.I)
for stmt in sql.split(';'):
    s = stmt.strip()
    low = s.lower()
    if low.startswith("select 'column', table_name"):
        rows = []
        if scenario == 'eleven_conflicts':
            rows = eleven
        elif scenario in ('fixture_conflicts', 'one_missing_archived'):
            for fm, fk, ft, fo, fa in fixture_rows:
                if scenario == 'one_missing_archived' and (fm, ft, fo) not in archived_keys:
                    continue
                rows.append((fm, ft, fo, fa))
        for mig, tbl, name, actual in rows:
            print('\t'.join(['column', tbl, name, actual]))
        continue
    if scenario == 'eleven_conflicts' and low.startswith("select 'table', table_name"):
        continue
    if scenario == 'eleven_conflicts' and (low.startswith("select 'index'") or low.startswith("select 'pk'") or low.startswith("select 'fk'")):
        continue
    if low.startswith("select 'column', table_name") or low.startswith("select 'table', table_name") or low.startswith("select 'index'") or low.startswith("select 'pk'") or low.startswith("select 'fk'"):
        continue
    m = pat.search(s)
    if not m:
        continue
    mig, kind, tbl, name = m.groups()
    if kind == 'blocker':
        status = 'BLOCK' if scenario == 'cond_block' else 'CLEAR'
        print('\t'.join([mig, kind, tbl, name, status, '1' if status == 'BLOCK' else '0']))
        continue
    if scenario == 'full':
        status = 'OK'
    elif scenario == 'missing_1012':
        status = 'MISSING' if mig in ('010', '011', '012', '016') else 'OK'
    elif scenario == 'eleven_conflicts':
        status = 'CONFLICT' if (mig, tbl, name) in [(x[0], x[1], x[2]) for x in eleven] else 'OK'
    elif scenario == 'conflict':
        status = 'CONFLICT' if (mig, tbl, name) == ('010', 'booking_cancellation_units', 'seat_number') else 'OK'
    elif scenario == 'fixture_conflicts':
        status = 'CONFLICT' if (mig, tbl, name) in fixture_keys else 'OK'
    elif scenario == 'one_missing_archived':
        status = 'CONFLICT' if (mig, tbl, name) in archived_keys else 'OK'
    elif scenario == 'nullability_ok':
        status = 'OK'
    elif scenario == 'cond_block':
        status = 'MISSING' if kind == 'unique' and name in (
            'uk_shows_movie_theatre_time', 'uk_movie_tmdb_id', 'uk_reward_redemptions_booking') else 'OK'
    elif scenario == 'empty':
        status = 'MISSING'
    elif scenario == 'pending_017':
        status = 'MISSING' if mig in ('017', '018', '019') else 'OK'
    elif scenario == 'missing_022':
        status = 'MISSING' if mig == '022' else 'OK'
    elif scenario == 'missing_023':
        status = 'MISSING' if mig == '023' else 'OK'
    elif scenario == 'pre_017':
        # Production before 017: bookings.show_id / ticket_admissions.show_id
        # are NOT NULL and fk_core_bookings_show is ON DELETE RESTRICT. The
        # historical manifest rows must defer those attributes to 017.
        key = (mig, kind, tbl, name)
        row = manifest.get(key)
        if mig in ('017', '018', '019'):
            status = 'MISSING'
        elif key == ('000', 'column', 'bookings', 'show_id'):
            status = 'OK' if row and row[4] == 'bigint' and row[5] == '-' else 'CONFLICT'
        elif key == ('012', 'column', 'ticket_admissions', 'show_id'):
            status = 'OK' if row and row[4] == 'bigint' and row[5] == '-' else 'CONFLICT'
        elif key == ('000', 'fk', 'bookings', 'fk_core_bookings_show'):
            status = 'OK' if row and row[4] == 'shows' and row[5] == 'id' \
                and row[6] == 'CASCADE' and row[7] == '-' else 'CONFLICT'
        else:
            status = 'OK'
    elif scenario == 'final_bad':
        if (mig, tbl, name) in {
            ('017', 'bookings', 'show_id'),
            ('017', 'ticket_admissions', 'show_id'),
            ('017', 'bookings', 'fk_core_bookings_show'),
        }:
            status = 'CONFLICT'
        else:
            status = 'OK'
    else:
        status = 'OK'
    print('\t'.join([mig, kind, tbl, name, status, '']))
PY
chmod +x "$BIN/mysql"
export PATH="$BIN:$PATH"

export PROD_DB_URL="jdbc:mysql://mysql-35843000-srhcinepass.i.aivencloud.com:22727/defaultdb"
export PROD_DB_USER="recon_test_user"
export PROD_DB_PASSWORD="ReconTestPass!789"

PASSED=0; FAILED=0
pass() { printf 'PASS: %s\n' "$1"; PASSED=$((PASSED + 1)); }
fail() { printf 'FAIL: %s\n' "$1"; FAILED=$((FAILED + 1)); }
expect_contains() { case "$1" in *"$2"*) pass "$3";; *) fail "$3 (missing '$2')";; esac; }

run_verify() {
  local scenario="$1" mode="$2" out="$3"
  local rc=0
  if FAKE_SCENARIO="$scenario" bash "$VERIFY" "$MANIFEST" "$TMP/report.tsv" "$TMP/repair.sql" "$mode" > "$out" 2>&1; then rc=0; else rc=$?; fi
  return "$rc"
}

run_verify_explicit_di() {
  local scenario="$1" mode="$2" diag="$3" out="$4"
  local rc=0
  if FAKE_SCENARIO="$scenario" bash "$VERIFY" "$MANIFEST" "$TMP/report.tsv" "$TMP/repair.sql" "$mode" "$diag" > "$out" 2>&1; then rc=0; else rc=$?; fi
  return "$rc"
}

echo '===== 1. Full schema: all FULLY VERIFIED ====='
if run_verify full report "$TMP/out"; then pass 'full schema report exits 0'; else fail 'full schema report failed'; fi
if grep -q 'FULLY VERIFIED' "$TMP/report.tsv" && [ "$(grep -c 'FULLY VERIFIED' "$TMP/report.tsv")" -eq 22 ]; then
  pass 'all 22 manifest migrations FULLY VERIFIED'
else
  fail 'expected 22 FULLY VERIFIED rows'
fi
if [ "$(grep -c '^-- ' "$TMP/repair.sql")" -le 5 ]; then pass 'no repair DDL generated for complete schema'; else fail 'repair SQL not empty'; fi

echo '===== 2. Missing 010/011/012/016: PARTIALLY PRESENT ====='
if run_verify missing_1012 gate-repair "$TMP/out"; then
  pass 'gate-repair permits genuinely missing additive objects'
else
  fail 'gate-repair rejected missing objects'
fi
for n in 010 011 012 016; do
  if grep -qE "^$n.*(PARTIALLY PRESENT|MISSING)" "$TMP/report.tsv"; then pass "migration $n classified as unapplied/partial"; else fail "migration $n classification wrong"; fi
done
if grep -q 'booking_cancellation_units' "$TMP/repair.sql" && grep -q 'ticket_admissions' "$TMP/repair.sql"; then
  pass 'repair SQL contains only missing objects'
else
  fail 'repair SQL missing expected DDL'
fi
if grep -q 'ALTER TABLE users' "$TMP/repair.sql"; then fail 'repair SQL includes existing objects'; else pass 'repair SQL excludes existing objects'; fi
run_verify missing_1012 gate-complete "$TMP/out" && fail 'gate-complete accepted partial schema' || pass 'gate-complete rejects partial schema'

echo '===== 3. Conflict blocks repair gate ====='
run_verify conflict gate-repair "$TMP/out" && fail 'gate-repair accepted CONFLICT' || pass 'gate-repair rejects CONFLICT'
if grep -q '010.*CONFLICT' "$TMP/report.tsv"; then pass 'conflict reported for migration 010'; else fail 'conflict not classified'; fi

echo '===== 4. Conditional index blocked by duplicates ====='
run_verify cond_block gate-repair "$TMP/out" && fail 'gate-repair accepted CONDITIONALLY BLOCKED' || pass 'gate-repair rejects CONDITIONALLY BLOCKED'
for n in 003 004 014; do
  if grep -q "^$n.*CONDITIONALLY BLOCKED" "$TMP/report.tsv"; then pass "migration $n CONDITIONALLY BLOCKED"; else fail "migration $n not conditionally blocked"; fi
done
if grep -q 'uk_reward_redemptions_booking' "$TMP/repair.sql"; then fail 'blocked conditional index emitted into repair SQL'; else pass 'blocked conditional index excluded from repair SQL'; fi

echo '===== 5. Empty schema ====='
if run_verify empty gate-repair "$TMP/out"; then
  pass 'gate-repair permits all-missing additive schema'
else
  fail 'gate-repair rejected empty schema'
fi
if [ "$(grep -c 'MISSING' "$TMP/report.tsv")" -eq 22 ]; then pass 'all migrations classified MISSING'; else fail 'empty classification wrong'; fi

echo '===== 5b. Migration 022 discovery and moderation-history detection ====='
run_verify full report "$TMP/out"
if grep -qE '^022'$'\t''FULLY VERIFIED' "$TMP/report.tsv"; then
  pass 'migration 022 is verified from the manifest'
else
  fail 'migration 022 missing from the object report'
fi
run_verify missing_022 gate-repair "$TMP/out" && pass 'gate-repair permits a pending 022 repair' || fail 'gate-repair rejected pending 022'
if run_verify missing_022 gate-complete "$TMP/out"; then
  fail 'gate-complete accepted a missing moderation-history table'
else
  pass 'gate-complete rejects a missing moderation-history table'
fi
if grep -q '022 (MISSING)' "$TMP/out"; then
  pass 'gate-complete names migration 022 in its error'
else
  fail 'gate-complete does not name migration 022'
fi
if grep -q 'CREATE TABLE IF NOT EXISTS movie_review_moderation_history' "$MIGDIR/022_repair_review_moderation_history.sql" \
   && ! grep -qiE '^[[:space:]]*(DROP|TRUNCATE|DELETE|UPDATE)\b' "$MIGDIR/022_repair_review_moderation_history.sql"; then
  pass 'migration 022 is idempotent and forward-only'
else
  fail 'migration 022 is not a safe repair'
fi

echo '===== 5c. Wrong database identity is rejected ====='
if ( export PROD_DB_URL='jdbc:mysql://localhost:3306/defaultdb'; run_verify full report "$TMP/out" ); then
  fail 'wrong database host accepted'
else
  pass 'wrong database host rejected'
fi
if grep -qi 'unexpected database host' "$TMP/out"; then
  pass 'wrong database host reported precisely'
else
  fail 'wrong database host not reported'
fi

echo '===== 5d. Migration 023 discovery and seat-preference detection ====='
run_verify full report "$TMP/out"
if grep -qE '^023'$'\t''FULLY VERIFIED' "$TMP/report.tsv"; then
  pass 'migration 023 is verified from the manifest'
else
  fail 'migration 023 missing from the object report'
fi
run_verify missing_023 gate-repair "$TMP/out" && pass 'gate-repair permits a pending 023 repair' || fail 'gate-repair rejected pending 023'
if run_verify missing_023 gate-complete "$TMP/out"; then
  fail 'gate-complete accepted a missing user_seat_preferences table'
else
  pass 'gate-complete rejects a missing user_seat_preferences table'
fi
if grep -q '023 (MISSING)' "$TMP/out"; then
  pass 'gate-complete names migration 023 in its error'
else
  fail 'gate-complete does not name migration 023'
fi
if grep -q 'CREATE TABLE IF NOT EXISTS user_seat_preferences' "$MIGDIR/023_repair_user_seat_preferences.sql" \
   && ! grep -qiE '^[[:space:]]*(DROP|TRUNCATE|DELETE|UPDATE)\b' "$MIGDIR/023_repair_user_seat_preferences.sql"; then
  pass 'migration 023 is idempotent and forward-only'
else
  fail 'migration 023 is not a safe repair'
fi

echo '===== 6. Baseline gate requires complete, correct history ====='
run_baseline() {
  local scenario="$1" mode="$2" out="$3"
  local rc=0
  if FAKE_SCENARIO="$scenario" bash "$BASELINE" "$TMP/report.tsv" "$MIGDIR" "$mode" > "$out" 2>&1; then rc=0; else rc=$?; fi
  return "$rc"
}
run_verify full report "$TMP/out"
if run_baseline baseline_complete gate "$TMP/out"; then pass 'complete baseline passes gate'; else fail 'complete baseline gate failed'; fi
rm -f "$FAKE_STATE"
if run_baseline baseline_partial gate "$TMP/out"; then fail 'partial baseline passed gate'; else pass 'partial baseline rejected'; fi
rm -f "$FAKE_STATE"
if run_baseline baseline_badsum gate "$TMP/out"; then
  fail 'bad checksum passed gate'
else
  pass 'bad checksum rejected'
fi
if grep -q 'checksum mismatch' "$TMP/out"; then pass 'checksum mismatch reported precisely'; else fail 'checksum mismatch not reported'; fi

echo '===== 6b. Prefix gate permits a truthful pending migration ====='
run_verify pending_017 report "$TMP/out"
if grep -qE '^017.*MISSING' "$TMP/report.tsv"; then pass 'pending 017 classified MISSING'; else fail 'pending 017 classification wrong'; fi
rm -f "$FAKE_STATE"
if run_baseline baseline_prefix gate-prefix "$TMP/out"; then pass 'prefix gate accepts applied 000-016 with pending 017, 018 and 019'; else fail 'prefix gate rejected truthful pending baseline'; fi
if grep -q 'baseline gate passed: 17 rows' "$TMP/out"; then pass 'prefix gate counts 17 applied rows'; else fail 'prefix gate row count wrong'; fi
rm -f "$FAKE_STATE"
if run_baseline baseline_prefix gate "$TMP/out"; then fail 'complete gate accepted pending 017'; else pass 'complete gate rejects pending 017'; fi
rm -f "$FAKE_STATE"
# A fully verified migration without a history row must not be re-executed.
run_verify full report "$TMP/out"
if run_baseline baseline_prefix gate-prefix "$TMP/out"; then fail 'prefix gate accepted unrecorded fully verified 017'; else pass 'prefix gate rejects unrecorded fully verified 017'; fi
rm -f "$FAKE_STATE"
# A history row for a migration whose effects are still missing is inconsistent.
run_verify pending_017 report "$TMP/out"
if run_baseline baseline_complete gate-prefix "$TMP/out"; then fail 'prefix gate accepted history row without effects'; else pass 'prefix gate rejects history row without effects'; fi
rm -f "$FAKE_STATE"
# All 20 fully verified and recorded passes both gates.
run_verify full report "$TMP/out"
if run_baseline baseline_complete gate-prefix "$TMP/out"; then pass 'prefix gate accepts complete baseline'; else fail 'prefix gate rejected complete baseline'; fi
rm -f "$FAKE_STATE"

echo '===== 6c. Pre-017 shape passes the pre-apply gate ====='
run_verify pre_017 report "$TMP/out"
if grep -qE '^000.*FULLY VERIFIED' "$TMP/report.tsv" && grep -qE '^012.*FULLY VERIFIED' "$TMP/report.tsv"; then
  pass 'pre-017 shape-change objects are not conflicts'
else
  fail 'pre-017 shape-change objects were misclassified'
fi
if grep -qE '^017.*MISSING' "$TMP/report.tsv"; then
  pass 'pre-017 report still classifies 017 as pending'
else
  fail 'pre-017 report did not classify 017 as pending'
fi
if run_verify pre_017 gate-repair "$TMP/out"; then
  pass 'gate-repair accepts the pre-017 shape with 017 pending'
else
  fail 'gate-repair rejects production before 017 can run'
fi
run_verify pre_017 gate-complete "$TMP/out" && fail 'gate-complete accepted the pre-017 shape' || pass 'gate-complete still rejects the pre-017 shape'
# Post-017 the same report must be fully verified, with the final shape
# enforced by the explicit final-* rows rather than the historical rows.
run_verify full gate-complete "$TMP/out" && pass 'post-017 final shape passes gate-complete' || fail 'post-017 final shape failed gate-complete'
if [ "$(grep -c 'FULLY VERIFIED' "$TMP/report.tsv")" -eq 22 ]; then
  pass 'post-017 final shape is fully verified'
else
  fail 'post-017 final shape is not fully verified'
fi
run_verify final_bad gate-complete "$TMP/out" && fail 'gate-complete accepted a wrong final shape' || pass 'gate-complete enforces the final shape'

echo '===== 7. Baseline apply is truthful and refuses partial verification ====='
run_verify missing_1012 report "$TMP/out"
rm -f "$FAKE_STATE"
run_baseline baseline_complete apply "$TMP/out" && fail 'apply accepted partial verification' || pass 'apply refuses partial verification'
run_verify full report "$TMP/out"
rm -f "$FAKE_STATE"
run_baseline baseline_complete apply "$TMP/out" && pass 'apply succeeds with full verification' || fail 'apply failed'
if grep -q 'CURRENT_TIMESTAMP(6)' "$BASELINE"; then pass 'apply uses CURRENT_TIMESTAMP(6)'; else fail 'apply may fabricate timestamps'; fi
if grep -q 'sha256sum' "$BASELINE"; then pass 'apply uses actual file checksums'; else fail 'apply does not compute checksums'; fi

echo '===== 8. Manifest completeness ====='
total="$(grep -vc '^#' "$MANIFEST")"
if [ "$total" -ge 450 ]; then pass "manifest contains $total expected objects"; else fail "manifest too small: $total"; fi
for n in 000 001 002 003 004 005 006 007 008 009 010 011 012 013 014 015 016 017 018 019; do
  if grep -q "^$n"$'\t' "$MANIFEST"; then :; else fail "manifest missing migration $n"; fi
done
pass 'all 20 migrations represented in manifest'
if grep -q "^022"$'\t' "$MANIFEST"; then pass 'migration 022 represented in manifest'; else fail 'manifest missing migration 022'; fi
if grep -q "^023"$'\t' "$MANIFEST"; then pass 'migration 023 represented in manifest'; else fail 'manifest missing migration 023'; fi
for k in table column pk index unique fk; do
  if cut -f2 "$MANIFEST" | grep -qx "$k"; then pass "manifest includes $k objects"; else fail "manifest missing $k objects"; fi
done

echo '===== 9. Conflict diagnostics output ====='
DIAG="$TMP/report-conflicts.tsv"
run_verify eleven_conflicts report "$TMP/out"
if [ -f "$DIAG" ]; then pass 'diagnostics file generated'; else fail 'diagnostics file missing'; fi
rows=$(( $(wc -l < "$DIAG") - 1 ))
if [ "$rows" -eq 11 ]; then pass "all 11 conflicts reported ($rows)"; else fail "expected 11 conflict rows, got $rows"; fi
for n in 004 006 008 015; do
  if grep -q "^$n"$'\t' "$DIAG"; then pass "diagnostics include migration $n"; else fail "diagnostics missing migration $n"; fi
done
if grep -q 'mismatching_attributes' "$DIAG" && grep -q 'migration_sql_requires' "$DIAG"; then
  pass 'diagnostics include mismatch and migration-SQL-requirement fields'
else
  fail 'diagnostics missing required fields'
fi
if grep -q 'varchar(255)|YES|<NULL>' "$DIAG"; then
  pass 'actual INFORMATION_SCHEMA definition captured in diagnostics'
else
  fail 'actual definition not captured'
fi
if grep -q $'\ttype\t' "$DIAG" || grep -q $'\tdefault\t' "$DIAG"; then
  pass 'exact mismatching attributes reported'
else
  fail 'mismatch attributes not reported'
fi
if grep -q 'type' "$DIAG" && grep -q 'default' "$DIAG"; then
  pass 'migration SQL requirement flags present'
else
  fail 'requirement flags missing'
fi

echo '===== 10. Diagnostics availability and gate failure ====='
# No conflicts: a valid header-only TSV must still be produced.
rm -f "$TMP/report-conflicts.tsv"
if run_verify full report "$TMP/out"; then pass 'no-conflict verification exits 0'; else fail 'no-conflict verification failed'; fi
if [ -f "$TMP/report-conflicts.tsv" ]; then
  pass 'diagnostics TSV exists with no conflicts'
  if [ "$(wc -l < "$TMP/report-conflicts.tsv")" -eq 1 ]; then pass 'empty-conflicts TSV has header only'; else fail 'empty-conflicts TSV not header-only'; fi
  if head -n 1 "$TMP/report-conflicts.tsv" | grep -qF 'migration	object_type	table	object	expected	actual	mismatching_attributes	migration_sql_requires'; then
    pass 'eight-column header preserved'
  else
    fail 'eight-column header missing'
  fi
else
  fail 'diagnostics TSV missing with no conflicts'
fi

# Conflicts: gate-repair must fail, but diagnostics must remain available.
rm -f "$TMP/report-conflicts.tsv"
if run_verify eleven_conflicts gate-repair "$TMP/out"; then
  fail 'gate-repair passed despite conflicts'
else
  pass 'gate-repair exits non-zero when conflicts exist'
fi
if [ -f "$TMP/report-conflicts.tsv" ]; then
  pass 'diagnostics TSV survives failing gate-repair'
  rows=$(( $(wc -l < "$TMP/report-conflicts.tsv") - 1 ))
  if [ "$rows" -eq 11 ]; then pass "diagnostics contain 11 conflict rows ($rows)"; else fail "expected 11 rows, got $rows"; fi
else
  fail 'diagnostics TSV lost on gate failure'
fi

# Simulate the artifact publish validation on the failing run.
DIAG="$TMP/report-conflicts.tsv"
if head -n 1 "$DIAG" | grep -qF 'migration	object_type	table	object	expected	actual	mismatching_attributes	migration_sql_requires'; then pass 'publish validation: header'; else fail 'publish validation: bad header'; fi
line=0; malformed=0
while IFS=$'\t' read -r mig otype tbl obj expected actual mm req; do
  line=$((line + 1)); [ "$line" -eq 1 ] && continue
  [ -z "$mig" ] && continue
  if [ -z "$otype" ] || [ -z "$tbl" ] || [ -z "$obj" ] || [ -z "$expected" ] || [ -z "$actual" ] || [ -z "$mm" ] || [ -z "$req" ]; then malformed=1; fi
done < "$DIAG"
if [ "$malformed" -eq 0 ]; then pass 'publish validation: all rows have eight fields'; else fail 'publish validation: malformed row'; fi
if grep -q $'\tCONFLICT\t' "$TMP/report.tsv" && [ "$((line - 1))" -eq 0 ]; then fail 'publish validation: conflicts without rows'; else pass 'publish validation: conflicts have diagnostic rows'; fi

# Explicit diagnostics path through a mounted output directory.
mkdir -p "$TMP/mount-out"
MOUNT_DIAG="$TMP/mount-out/object-report-conflicts.tsv"
if run_verify_explicit_di eleven_conflicts report "$MOUNT_DIAG" "$TMP/out"; then pass 'explicit diagnostics path accepted'; else fail 'explicit diagnostics path failed'; fi
if [ -f "$MOUNT_DIAG" ] && [ "$(($(wc -l < "$MOUNT_DIAG") - 1))" -eq 11 ]; then pass 'diagnostics available through mounted output directory'; else fail 'mounted diagnostics missing or empty'; fi

# SQL must be ONLY_FULL_GROUP_BY compliant.
if grep -qF 'CONCAT(MAX(k.REFERENCED_TABLE_NAME)' "$VERIFY" && ! grep -qF "CONCAT(k.REFERENCED_TABLE_NAME,'|'" "$VERIFY"; then
  pass 'FK diagnostics SQL aggregates referenced table'
else
  fail 'FK diagnostics SQL not ONLY_FULL_GROUP_BY compliant'
fi

# The manifest stores the REFERENCED column for FK rows. Comparing that value
# against the local COLUMN_NAME falsely flags every correct FK (e.g.
# location_id -> locations.id) as a conflict and makes a truthful baseline
# impossible. The fix must still verify the local columns, taken from the
# authoritative repair DDL, so no validation is dropped.
if grep -qF 'GROUP_CONCAT(k2.REFERENCED_COLUMN_NAME' "$VERIFY" \
   && grep -qF 'GROUP_CONCAT(k2.COLUMN_NAME' "$VERIFY"; then
  pass 'FK verification compares both referenced and local columns'
else
  fail 'FK verification does not compare both referenced and local columns'
fi
if grep -qF 'fk_local_cols' "$VERIFY" \
   && grep -qE 'FOREIGN\[\[:space:\]\]\+KEY' "$VERIFY"; then
  pass 'FK local columns are derived from the repair DDL'
else
  fail 'FK local columns are not derived from the repair DDL'
fi
if grep -qF 'GROUP_CONCAT(k.REFERENCED_COLUMN_NAME' "$VERIFY" \
   && grep -qF 'GROUP_CONCAT(k.COLUMN_NAME' "$VERIFY"; then
  pass 'FK diagnostics report referenced and local columns'
else
  fail 'FK diagnostics do not report referenced and local columns'
fi

echo '===== 11. Authoritative 21-row production diagnostics fixture ====='
FIXTURE="$FAKE_FIXTURE"
if [ -f "$FIXTURE" ]; then pass '21-row fixture present'; else fail '21-row fixture missing'; fi
fixture_rows=$(( $(wc -l < "$FIXTURE") - 1 ))
if [ "$fixture_rows" -eq 21 ]; then pass "fixture has 21 conflicts ($fixture_rows)"; else fail "fixture rows=$fixture_rows"; fi
unique_objects="$(tail -n +2 "$FIXTURE" | cut -f3,4 | sort -u | wc -l)"
if [ "$unique_objects" -eq 18 ]; then pass "duplicate suppression: 18 unique objects from 21 rows"; else fail "unique objects=$unique_objects"; fi
for dup in 'movie.status' 'movie.source' 'shows.status'; do
  n="$(tail -n +2 "$FIXTURE" | awk -F '\t' -v d="$dup" '$3"."$4==d {c++} END{print c+0}')"
  if [ "$n" -eq 2 ]; then pass "duplicate report group $dup counted twice"; else fail "duplicate group $dup count=$n"; fi
done

# All 21 reported conflicts are detected by the verifier.
rm -f "$TMP/report-conflicts.tsv"
if run_verify fixture_conflicts gate-repair "$TMP/out"; then
  fail 'gate-repair passed with 21 production conflicts'
else
  pass 'gate-repair rejects all 21 production conflicts'
fi
rows=$(( $(wc -l < "$TMP/report-conflicts.tsv") - 1 ))
if [ "$rows" -eq 21 ]; then pass "diagnostics contain 21 conflict rows ($rows)"; else fail "diagnostic rows=$rows"; fi
for n in 000 001 003 004 006 008 015; do
  if grep -q "^$n"$'\t' "$TMP/report-conflicts.tsv"; then pass "fixture diagnostics include migration $n"; else fail "fixture diagnostics missing migration $n"; fi
done
if grep -q "type=enum(ARCHIVED,CANCELLED,COMPLETED,EXPIRED,SCHEDULED)" "$TMP/report-conflicts.tsv"; then
  pass 'expected ENUM value set recorded in diagnostics'
else
  fail 'expected ENUM value set missing from diagnostics'
fi

# Missing ARCHIVED remains a hard conflict; default-only differences do not.
rm -f "$TMP/report-conflicts.tsv"
if run_verify one_missing_archived gate-repair "$TMP/out"; then
  fail 'gate-repair accepted shows.status missing ARCHIVED'
else
  pass 'gate-repair rejects missing ARCHIVED enum value'
fi
if grep -q '000.*CONFLICT' "$TMP/report.tsv" && grep -q '003.*CONFLICT' "$TMP/report.tsv"; then
  pass 'both duplicate reports of shows.status flagged'
else
  fail 'shows.status reports not flagged'
fi
if grep -q 'type' "$TMP/report-conflicts.tsv"; then
  pass 'missing ARCHIVED mismatch is type, not default'
else
  fail 'missing ARCHIVED mismatch not reported'
fi

# Manifest expectations: default-only requirements removed, strict nullability
# kept except where a later migration explicitly changes the shape.
for spec in '000|users|role' '000|seats|booked' '006|movie_interactions|view_count' '008|support_tickets|source' '015|support_tickets|version'; do
  mig="${spec%%|*}"; rest="${spec#*|}"; tbl="${rest%%|*}"; obj="${rest#*|}"
  if awk -F '\t' -v m="$mig" -v t="$tbl" -v o="$obj" '$1==m && $2=="column" && $3==t && $4==o && $7=="-" {found=1} END{exit !found}' "$MANIFEST"; then
    pass "default-only requirement removed: $spec"
  else
    fail "default expectation remains: $spec"
  fi
done
for spec in '000|seats|show_id' '000|booking_seats|seat_number' '015|support_tickets|version'; do
  mig="${spec%%|*}"; rest="${spec#*|}"; tbl="${rest%%|*}"; obj="${rest#*|}"
  if awk -F '\t' -v m="$mig" -v t="$tbl" -v o="$obj" '$1==m && $2=="column" && $3==t && $4==o && $6=="NO" && $7=="-" {found=1} END{exit !found}' "$MANIFEST"; then
    pass "stricter nullability preserved: $spec"
  else
    fail "nullability expectation wrong: $spec"
  fi
done
# Shape changes must be deferred on the historical row and enforced by 017,
# otherwise the pre-apply gate would reject production before 017 can run.
for spec in '000|bookings|show_id' '012|ticket_admissions|show_id'; do
  mig="${spec%%|*}"; rest="${spec#*|}"; tbl="${rest%%|*}"; obj="${rest#*|}"
  if awk -F '\t' -v m="$mig" -v t="$tbl" -v o="$obj" '$1==m && $2=="column" && $3==t && $4==o && $6=="-" {found=1} END{exit !found}' "$MANIFEST"; then
    pass "pre-017 nullability deferred: $mig $tbl.$obj"
  else
    fail "pre-017 nullability not deferred: $mig $tbl.$obj"
  fi
  if awk -F '\t' -v t="$tbl" -v o="$obj" '$1=="017" && $2=="final-column" && $3==t && $4==o && $6=="YES" {found=1} END{exit !found}' "$MANIFEST"; then
    pass "017 enforces final nullability: $tbl.$obj"
  else
    fail "017 does not enforce final nullability: $tbl.$obj"
  fi
done
if awk -F '\t' '$1=="000" && $2=="fk" && $3=="bookings" && $4=="fk_core_bookings_show" && $8=="-" {found=1} END{exit !found}' "$MANIFEST"; then
  pass 'pre-017 FK delete rule is deferred'
else
  fail 'pre-017 FK delete rule is over-constrained'
fi
if grep -qF $'017\tfinal-fk\tbookings\tfk_core_bookings_show\tshows\tid\tCASCADE\tSET NULL\t-' "$MANIFEST"; then
  pass '017 enforces ON DELETE SET NULL'
else
  fail '017 does not enforce the final FK rule'
fi
if grep -qF $'000\tcolumn\tshows\tstatus\tenum\tYES\t-\tARCHIVED,CANCELLED,COMPLETED,EXPIRED,SCHEDULED' "$MANIFEST"; then
  pass 'shows.status expects exact ENUM value set including ARCHIVED'
else
  fail 'shows.status ENUM expectation missing ARCHIVED'
fi
if grep -qF 'JSON_CONTAINS' "$VERIFY" && grep -qF 'JSON_LENGTH' "$VERIFY"; then
  pass 'verifier validates ENUM value sets'
else
  fail 'verifier lacks ENUM value-set validation'
fi

echo '===== 12. Manifest integrity and repair-DDL consistency ====='
manifest_checks="$(python3 - "$MANIFEST" <<'PY'
import re, sys

path = sys.argv[1]
rows = []
with open(path, encoding='utf-8') as fh:
    for ln, line in enumerate(fh, 1):
        line = line.rstrip('\r\n')
        if not line or line.startswith('#'):
            continue
        rows.append((ln, line.split('\t')))

def emit(ok, msg, detail=''):
    print(('PASS: ' if ok else 'FAIL: ') + msg + ((' (' + detail + ')') if detail and not ok else ''))

def brief(items):
    return '; '.join(str(x) for x in items[:3])

bad = [(ln, len(r)) for ln, r in rows if len(r) != 10]
emit(not bad, 'every manifest row has exactly 10 tab-separated fields', brief(bad))

name_re = re.compile(r'^[a-z][a-z0-9_]*$')
bad = [(ln, r[3]) for ln, r in rows if not name_re.match(r[3])]
emit(not bad, 'every manifest object name is a lowercase SQL identifier', brief(bad))

bad = [(ln, r[2], r[3]) for ln, r in rows if '--' in r[9] or '/*' in r[9] or '*/' in r[9]]
emit(not bad, 'no manifest DDL embeds SQL comments', brief(bad))

bad = []
for ln, r in rows:
    if r[1] in ('column', 'final-column') and r[4] == 'enum':
        m = re.search(r'\bENUM\s*\(([^)]*)\)', r[9], re.I)
        if not m:
            bad.append((ln, r[2], r[3], 'no ENUM'))
            continue
        ddl_vals = [v.strip().strip("'\"") for v in m.group(1).split(',') if v.strip()]
        exp = [v.strip() for v in r[7].replace(' ', '').split(',') if v.strip()]
        if len(ddl_vals) != len(exp) or set(ddl_vals) != set(exp):
            bad.append((ln, r[2], r[3], 'ddl=%s expected=%s' % (ddl_vals, exp)))
emit(not bad, 'every ENUM column repair DDL declares the exact expected value set', brief(bad))

bad = [(ln, r[2], r[3]) for ln, r in rows
       if r[1] in ('column', 'final-column') and r[4] == 'bit(1)' and not re.search(r'\bBIT\b', r[9], re.I)]
emit(not bad, 'every BIT(1) column repair DDL uses BIT', brief(bad))

valid_rules = {'CASCADE', 'RESTRICT', 'SET NULL', 'NO ACTION'}
bad = []
for ln, r in rows:
    if r[1] not in ('fk', 'final-fk'):
        continue
    # "-" defers a rule to a later migration (for example 017 re-creates
    # fk_core_bookings_show). A concrete rule must still match the repair DDL.
    if r[6] != '-' and r[6] not in valid_rules:
        bad.append((ln, r[2], r[3], 'on_update=%s' % r[6]))
        continue
    if r[7] != '-' and r[7] not in valid_rules:
        bad.append((ln, r[2], r[3], 'on_delete=%s' % r[7]))
        continue
    if r[6] != '-' and not re.search(r'ON\s+UPDATE\s+' + re.escape(r[6]) + r'\b', r[9], re.I):
        bad.append((ln, r[2], r[3], 'ddl on_update mismatch'))
    if r[7] != '-' and not re.search(r'ON\s+DELETE\s+' + re.escape(r[7]) + r'\b', r[9], re.I):
        bad.append((ln, r[2], r[3], 'ddl on_delete mismatch'))
emit(not bad, 'every FK uses a valid MySQL rule and matches its repair DDL', brief(bad))

cols = {(r[2], r[3]) for ln, r in rows if r[1] == 'column'}
for col in ('verification_token', 'ticket_reference', 'version'):
    emit(('tickets', col) in cols, 'tickets.%s is present in the manifest' % col)
emit(('tickets', 'Base64URL') not in cols, 'bogus tickets.Base64URL parse artifact is absent')

tddl = next((r[9] for ln, r in rows if r[1] == 'table' and r[2] == 'tickets'), '')
for col in ('verification_token', 'ticket_reference', 'version'):
    emit(bool(re.search(r'\b' + col + r'\b', tddl, re.I)),
         'tickets table repair DDL includes %s' % col)

bad = []
for ln, r in rows:
    if r[1] != 'table':
        continue
    table = r[2]
    for ln2, c in rows:
        if c[1] not in ('column', 'final-column') or c[2] != table:
            continue
        if c[4] == 'enum':
            m = re.search(r'\b' + re.escape(c[3]) + r'\s+ENUM\s*\(([^)]*)\)', r[9], re.I)
            if not m:
                bad.append((ln, table, c[3], 'table ddl lacks ENUM'))
                continue
            ddl_vals = [v.strip().strip("'\"") for v in m.group(1).split(',') if v.strip()]
            exp = [v.strip() for v in c[7].replace(' ', '').split(',') if v.strip()]
            if len(ddl_vals) != len(exp) or set(ddl_vals) != set(exp):
                bad.append((ln, table, c[3], 'table enum values differ'))
        elif c[4] == 'bit(1)' and not re.search(r'\b' + re.escape(c[3]) + r'\s+BIT\b', r[9], re.I):
            bad.append((ln, table, c[3], 'table ddl lacks BIT'))
emit(not bad, 'table repair DDL matches its enum/bit column expectations', brief(bad))

seen = {}
dups = []
for ln, r in rows:
    key = (r[0], r[1], r[2], r[3])
    if key in seen:
        dups.append((key, seen[key], ln))
    else:
        seen[key] = ln
emit(not dups, 'no duplicate manifest object keys within a migration', brief(dups))
PY
)"
if [ -n "$manifest_checks" ]; then
  while IFS= read -r line; do
    case "$line" in
      PASS:*) pass "${line#PASS: }" ;;
      FAIL:*) fail "${line#FAIL: }" ;;
    esac
  done <<< "$manifest_checks"
else
  fail 'manifest integrity checks produced no output'
fi

echo '===== 13. Manifest default semantics ====='
SQLDUMP="$TMP/generated-sql.dump"
rm -f "$SQLDUMP"
FAKE_SQL_DUMP="$SQLDUMP" FAKE_SCENARIO=full bash "$VERIFY" "$MANIFEST" "$TMP/report.tsv" "$TMP/repair.sql" gate-complete > "$TMP/out" 2>&1 || true
default_checks="$(python3 - "$SQLDUMP" <<'PY'
import sys

path = sys.argv[1]
try:
    sql = open(path, encoding='utf-8', errors='replace').read()
except OSError:
    sql = ''
stmts = sql.split(';')

def find(mig, tbl, col):
    for s in stmts:
        if ("'%s'" % mig) in s and ("'%s'" % tbl) in s and ("'%s'" % col) in s \
                and 'INFORMATION_SCHEMA.COLUMNS' in s:
            return s
    return ''

def find_key(mig, kind, tbl, name):
    key = "'%s','%s','%s','%s'" % (mig, kind, tbl, name)
    for s in stmts:
        if key in s:
            return s
    return ''

def emit(ok, msg):
    print(('PASS: ' if ok else 'FAIL: ') + msg)

neg = find('000', 'users', 'role')
pos = find('000', 'bookings', 'cancellation_status')
emit(bool(neg), 'generated verification SQL found for users.role')
emit(bool(neg) and 'COLUMN_DEFAULT' not in neg,
     'manifest default "-" imposes no default requirement')
emit(bool(pos) and 'COLUMN_DEFAULT' in pos,
     'an explicit manifest default is still enforced')

old_col = find_key('000', 'column', 'bookings', 'show_id')
new_col = find_key('017', 'final-column', 'bookings', 'show_id')
old_fk = find_key('000', 'fk', 'bookings', 'fk_core_bookings_show')
new_fk = find_key('017', 'final-fk', 'bookings', 'fk_core_bookings_show')
emit(bool(old_col) and 'IS_NULLABLE' not in old_col,
     'pre-017 nullability is not over-constrained')
emit(bool(new_col) and "IS_NULLABLE)='YES'" in new_col,
     '017 requires the final nullable column')
emit(bool(old_fk) and 'DELETE_RULE' not in old_fk,
     'pre-017 FK delete rule is not over-constrained')
emit(bool(new_fk) and "DELETE_RULE)='SET NULL'" in new_fk,
     '017 requires ON DELETE SET NULL')
PY
)"
if [ -n "$default_checks" ]; then
  while IFS= read -r line; do
    case "$line" in
      PASS:*) pass "${line#PASS: }" ;;
      FAIL:*) fail "${line#FAIL: }" ;;
    esac
  done <<< "$default_checks"
else
  fail 'default semantics checks produced no output'
fi

printf '\nTOTAL: %d passed, %d failed\n' "$PASSED" "$FAILED"
if [ "$FAILED" -gt 0 ]; then exit 1; fi
