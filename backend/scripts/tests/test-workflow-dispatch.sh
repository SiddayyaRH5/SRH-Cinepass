#!/usr/bin/env bash
# Regression tests for workflow_dispatch job selection in
# .github/workflows/production-schema-repair.yml.
#
# Proves from the committed YAML that:
#   mode=readonly-validation   -> preflight skipped, ONLY readonly-validation runs
#   mode=preflight             -> ONLY preflight runs
#   mode=remediate-shows-status-> ONLY the guarded remediation job runs
#   mode=repair                -> preflight + repair (repair still needs preflight)
#
# It also pins the read-only job to the single allowlisted check invocation,
# pins the remediation job to the approved guarded SQL, and preserves the
# repair confirmation and baseline gates.
set -euo pipefail

ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")/../../.." && pwd)"
WF="$ROOT/.github/workflows/production-schema-repair.yml"
[ -f "$WF" ] || { echo "workflow not found: $WF" >&2; exit 1; }

PASSED=0
FAILED=0
pass() { printf 'PASS: %s\n' "$1"; PASSED=$((PASSED + 1)); }
fail() { printf 'FAIL: %s\n' "$1"; FAILED=$((FAILED + 1)); }

# Print the YAML block belonging to a top-level job key (2-space indent).
job_block() {
  awk -v job="$1" '
    /^  [A-Za-z0-9_-]+:[[:space:]]*$/ {
      name = $0
      sub(/^  /, "", name)
      sub(/:.*/, "", name)
      if (name == job) { inblock = 1; next }
      if (inblock) { exit }
    }
    inblock { print }
  ' "$WF"
}

job_if() {
  # Capture the block first. Piping job_block directly into an awk that exits
  # early lets the writer receive SIGPIPE, which `set -o pipefail` turns into
  # a flaky exit 141 before any assertion runs.
  local block
  block="$(job_block "$1")"
  awk '
    /^    if:[[:space:]]*/ {
      sub(/^    if:[[:space:]]*/, "", $0)
      print
      exit
    }
  ' <<< "$block"
}

normalize_expr() {
  printf '%s' "$1" | sed \
    -e 's/^\${{[[:space:]]*//' \
    -e 's/[[:space:]]*}}$//' \
    -e 's/^[[:space:]]*//' \
    -e 's/[[:space:]]*$//'
}

# Evaluate the simple mode conditions used by this workflow.
# Supports two-operand || and && in addition to == / !=.
eval_condition() {
  local expr mode="$2" value left right
  expr="$(normalize_expr "$1")"
  case "$expr" in
    *" || "*)
      left="${expr%% || *}"
      right="${expr#* || }"
      eval_condition "$left" "$mode" || eval_condition "$right" "$mode"
      return
      ;;
    *" && "*)
      left="${expr%% && *}"
      right="${expr#* && }"
      eval_condition "$left" "$mode" && eval_condition "$right" "$mode"
      return
      ;;
  esac
  case "$expr" in
    "github.event.inputs.mode == '"*"'")
      value="${expr#*== \'}"
      value="${value%\'}"
      [ "$mode" = "$value" ]
      ;;
    "github.event.inputs.mode != '"*"'")
      value="${expr#*!= \'}"
      value="${value%\'}"
      [ "$mode" != "$value" ]
      ;;
    *)
      echo "UNSUPPORTED_EXPRESSION: $expr" >&2
      return 2
      ;;
  esac
}

echo "===== 1. workflow_dispatch mode options ====="
MODES=()
while IFS= read -r m; do
  MODES+=("$m")
done < <(awk '/^          - / { sub(/^          - /, "", $0); print }' "$WF")
if [ "${#MODES[@]}" -eq 5 ]; then
  pass "exactly five mode options (found ${#MODES[@]})"
else
  fail "expected five mode options, found ${#MODES[@]}"
fi
if [ "${MODES[0]:-}" = "preflight" ] && [ "${MODES[1]:-}" = "readonly-validation" ] \
   && [ "${MODES[2]:-}" = "remediate-shows-status" ] && [ "${MODES[3]:-}" = "repair" ] \
   && [ "${MODES[4]:-}" = "baseline" ]; then
  pass "mode options are preflight, readonly-validation, remediate-shows-status, repair, baseline"
else
  fail "unexpected mode options: ${MODES[*]:-}"
fi
if grep -qE '^        default: preflight$' "$WF"; then
  pass "default mode remains preflight"
else
  fail "default mode is not preflight"
fi

echo "===== 2. job conditions are mutually exclusive ====="
PF_IF="$(job_if preflight)"
RO_IF="$(job_if readonly-validation)"
RM_IF="$(job_if remediate-shows-status)"
RP_IF="$(job_if repair)"
BL_IF="$(job_if baseline)"

if [ "$(normalize_expr "$PF_IF")" = "github.event.inputs.mode == 'preflight' || github.event.inputs.mode == 'repair'" ]; then
  pass "preflight runs only for preflight or repair mode"
else
  fail "preflight condition changed: $PF_IF"
fi
if [ "$(normalize_expr "$RO_IF")" = "github.event.inputs.mode == 'readonly-validation'" ]; then
  pass "readonly-validation runs only for its own mode"
else
  fail "readonly-validation condition changed: $RO_IF"
fi
if [ "$(normalize_expr "$RM_IF")" = "github.event.inputs.mode == 'remediate-shows-status'" ]; then
  pass "remediate-shows-status runs only for its own mode"
else
  fail "remediate-shows-status condition changed: $RM_IF"
fi
if [ "$(normalize_expr "$RP_IF")" = "github.event.inputs.mode == 'repair'" ]; then
  pass "repair still runs only for repair mode"
else
  fail "repair condition changed: $RP_IF"
fi
if [ "$(normalize_expr "$BL_IF")" = "github.event.inputs.mode == 'baseline'" ]; then
  pass "baseline runs only for baseline mode"
else
  fail "baseline condition changed: $BL_IF"
fi

# Evaluate the extracted conditions; repair additionally needs preflight.
assert_selection() {
  local mode="$1"
  shift
  local expected=("$@")
  local all=(preflight readonly-validation remediate-shows-status repair baseline)
  local actual=()
  local job cond
  for job in "${all[@]}"; do
    case "$job" in
      preflight) cond="$PF_IF" ;;
      readonly-validation) cond="$RO_IF" ;;
      remediate-shows-status) cond="$RM_IF" ;;
      repair) cond="$RP_IF" ;;
      baseline) cond="$BL_IF" ;;
    esac
    if eval_condition "$cond" "$mode"; then
      if [ "$job" = "repair" ]; then
        case " ${actual[*]} " in
          *" preflight "*) ;;
          *) continue ;;
        esac
      fi
      actual+=("$job")
    fi
  done
  if [ "${actual[*]}" = "${expected[*]}" ]; then
    pass "mode=$mode runs: ${expected[*]}"
  else
    fail "mode=$mode expected '${expected[*]}' but got '${actual[*]}'"
  fi
}

assert_selection "readonly-validation" "readonly-validation"
assert_selection "preflight" "preflight"
assert_selection "remediate-shows-status" "remediate-shows-status"
assert_selection "repair" "preflight" "repair"
assert_selection "baseline" "baseline"

echo "===== 3. readonly-validation cannot run repair or migrations ====="
RO_BLOCK="$(job_block readonly-validation)"
if [ -n "$RO_BLOCK" ]; then pass "readonly-validation job exists"; else fail "readonly-validation job missing"; fi
if grep -qE '^    environment: production-database$' <<< "$RO_BLOCK"; then
  pass "readonly-validation uses the protected production-database environment"
else
  fail "readonly-validation is not bound to production-database"
fi
if [ "$(grep -cF 'production-db-checks.sh conflict-checks' <<< "$RO_BLOCK")" -eq 1 ]; then
  pass "readonly-validation invokes conflict-checks exactly once"
else
  fail "readonly-validation conflict-checks invocation count is not 1"
fi
if grep -qE '^    needs:' <<< "$RO_BLOCK"; then
  fail "readonly-validation unexpectedly declares a dependency"
else
  pass "readonly-validation has no job dependency"
fi
for forbidden in \
  'run-migrations.sh' \
  'verify-schema-objects.sh' \
  'reconcile-baseline.sh' \
  'missing-objects.sql' \
  'production-schema-repair.sql' \
  'production-shows-status-remediation.sql' \
  'verify_identity_and_tls' \
  'object-manifest.tsv'; do
  if grep -qF "$forbidden" <<< "$RO_BLOCK"; then
    fail "readonly-validation references forbidden '$forbidden'"
  else
    pass "readonly-validation does not reference $forbidden"
  fi
done

echo "===== 4. preflight and repair gates preserved ====="
PF_BLOCK="$(job_block preflight)"
if grep -qF 'Object-level schema verification (read-only)' <<< "$PF_BLOCK"; then
  pass "preflight still runs object-level verification"
else
  fail "preflight object verification step missing"
fi
if grep -qF 'gate-repair' <<< "$PF_BLOCK"; then
  pass "preflight still uses the gate-repair gate"
else
  fail "preflight gate-repair missing"
fi
if grep -qF 'object-report-conflicts.tsv' <<< "$PF_BLOCK"; then
  pass "preflight still publishes conflict diagnostics"
else
  fail "preflight conflict diagnostics missing"
fi

RP_BLOCK="$(job_block repair)"
if grep -qE '^    needs: preflight$' <<< "$RP_BLOCK"; then
  pass "repair still depends on preflight"
else
  fail "repair no longer depends on preflight"
fi
if grep -qF 'github.event.inputs.confirm' <<< "$RP_BLOCK" && grep -qF '!= "REPAIR"' <<< "$RP_BLOCK"; then
  pass "repair confirmation gate preserved"
else
  fail "repair confirmation gate missing"
fi
if grep -qF 'baseline_reconciled' <<< "$RP_BLOCK" && grep -qF '!= "false"' <<< "$RP_BLOCK"; then
  pass "repair baseline gate preserved"
else
  fail "repair baseline gate missing"
fi
if grep -qF 'Execute targeted repair (guarded DDL)' <<< "$RP_BLOCK"; then
  pass "guarded repair execution step preserved"
else
  fail "guarded repair execution step missing"
fi

echo "===== 5. remediation job is gated, narrow and additive ====="
RM_BLOCK="$(job_block remediate-shows-status)"
if [ -n "$RM_BLOCK" ]; then pass 'remediate-shows-status job exists'; else fail 'remediate-shows-status job missing'; fi
if grep -qE '^    environment: production-database$' <<< "$RM_BLOCK"; then
  pass 'remediation uses the protected production-database environment'
else
  fail 'remediation is not bound to production-database'
fi
if grep -qE '^    needs:' <<< "$RM_BLOCK"; then
  fail 'remediation unexpectedly declares a dependency'
else
  pass 'remediation has no job dependency'
fi
if grep -qF 'apply-shows-status-remediation.sh' <<< "$RM_BLOCK"; then
  pass 'remediation invokes the guarded apply script'
else
  fail 'remediation apply script missing'
fi
if [ "$(grep -cF 'production-shows-status-remediation.sql' <<< "$RM_BLOCK")" -eq 1 ]; then
  pass 'remediation references the approved SQL exactly once'
else
  fail 'remediation approved-SQL reference count is not 1'
fi
if grep -qF 'github.event.inputs.confirm' <<< "$RM_BLOCK" && grep -qF "REPAIR" <<< "$RM_BLOCK"; then
  pass 'remediation confirmation gate preserved'
else
  fail 'remediation confirmation gate missing'
fi
if grep -qF 'baseline_reconciled' <<< "$RM_BLOCK" && grep -qF "false" <<< "$RM_BLOCK"; then
  pass 'remediation baseline gate preserved'
else
  fail 'remediation baseline gate missing'
fi
for check in repair-preflight conflicts duplicates orphans; do
  if grep -qF "production-db-checks.sh $check" <<< "$RM_BLOCK"; then
    pass "remediation runs $check before DDL"
  else
    fail "remediation missing $check precondition"
  fi
done
if grep -qF 'Assert shows.status no longer conflicts' <<< "$RM_BLOCK"; then
  pass 'remediation asserts the conflict is gone'
else
  fail 'remediation conflict assertion missing'
fi
for forbidden in 'run-migrations.sh' 'reconcile-baseline.sh' 'schema_migrations' 'gate-repair'; do
  if grep -qF "$forbidden" <<< "$RM_BLOCK"; then
    fail "remediation references forbidden '$forbidden'"
  else
    pass "remediation does not reference $forbidden"
  fi
done

if grep -qF 'test-shows-status-remediation-mysql.sh' <<< "$RM_BLOCK"; then
  pass 'remediation runs the disposable MySQL 8.4 integration test'
else
  fail 'remediation does not run the MySQL 8.4 integration test'
fi
if [ -f "$ROOT/backend/scripts/tests/test-shows-status-remediation-mysql.sh" ]; then
  pass 'MySQL 8.4 integration test file exists'
else
  fail 'MySQL 8.4 integration test file missing'
fi
REVERIFY_BLOCK="$(awk '
  /^      - name: Re-verify schema and publish diagnostics/ { f=1 }
  f { print }
  f && /^      - name:/ && !/Re-verify schema/ { exit }
' <<< "$RM_BLOCK")"
if grep -qF 'if: always()' <<< "$REVERIFY_BLOCK"; then
  pass 'diagnostics re-verify runs even when remediation fails'
else
  fail 'diagnostics re-verify is not gated with if: always()'
fi
if grep -qF 'Check remediation diagnostics artifact' <<< "$RM_BLOCK" \
   && grep -qF 'steps.diagnostics.outputs.present' <<< "$RM_BLOCK"; then
  pass 'artifact upload is guarded by a file-existence check'
else
  fail 'artifact upload can attempt a missing diagnostics file'
fi

echo "===== 6. baseline mode is explicitly authorized and truthful ====="
BL_BLOCK="$(job_block baseline)"
if [ -n "$BL_BLOCK" ]; then pass "baseline job exists"; else fail "baseline job missing"; fi
if grep -qE '^    environment: production-database$' <<< "$BL_BLOCK"; then
  pass "baseline uses the protected production-database environment"
else
  fail "baseline is not bound to production-database"
fi
if grep -qF '"BASELINE"' <<< "$BL_BLOCK"; then
  pass "baseline requires BASELINE confirmation"
else
  fail "baseline confirmation gate missing"
fi
if grep -qF 'baseline_reconciled' <<< "$BL_BLOCK"; then
  pass "baseline checks the reconciliation input gate"
else
  fail "baseline reconciliation input gate missing"
fi
if grep -qF 'gate-complete' <<< "$BL_BLOCK"; then
  pass "baseline requires all 17 migrations FULLY VERIFIED"
else
  fail "baseline does not require gate-complete"
fi
if grep -qF 'reconcile-baseline.sh' <<< "$BL_BLOCK" \
   && grep -qF 'app/backend/database/migrations apply' <<< "$BL_BLOCK"; then
  pass "baseline applies the truthful reconciliation"
else
  fail "baseline does not run reconcile-baseline.sh apply"
fi
if grep -qF 'run-migrations.sh' <<< "$BL_BLOCK"; then
  fail "baseline re-executes migrations"
else
  pass "baseline does not re-execute migration files"
fi

printf '\nTOTAL: %d passed, %d failed\n' "$PASSED" "$FAILED"
if [ "$FAILED" -gt 0 ]; then exit 1; fi
