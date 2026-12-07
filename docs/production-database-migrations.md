# Production database migrations (GitHub Actions)

This workflow provides a free, controlled, non-local execution path for the SRH
CinePass production migrations, as an alternative to the paid Render Shell/Blueprint
flow. It reuses `backend/scripts/run-migrations.sh` and migrations 000-017 unchanged.

## Workflow

`.github/workflows/production-database-migrations.yml`

- Trigger: `workflow_dispatch` only (manual). Never runs on push or schedule.
- Concurrency group `production-database-migrations` (no concurrent runs).
- Two jobs:
  - `preflight` (read-only): identity check, `preflight.sql`, duplicate-blocker check.
  - `migrate` (only when `mode=execute`): validates the applied baseline prefix,
    runs the existing migration runner, then verifies every migration and history
    row after the run.
- Both jobs use the protected GitHub Environment `production-database`, which
  requires manual approval before secrets are exposed.

## Baseline gate ordering

The `migrate` job must be able to apply a new migration before that migration's
objects exist. It therefore uses two different gates:

1. **Before applying** — `verify-schema-objects.sh gate-repair` rejects conflicts
   and conditionally blocked indexes. `reconcile-baseline.sh gate-prefix` requires
   the applied migrations to be a contiguous, checksum-correct prefix of the
   repository files. A pending suffix (for example 017) is allowed to be absent
   or partially present. A migration whose effects are already fully present but
   whose history row is missing is refused so it is reconciled instead of being
   re-executed.
2. **After applying** — `verify-schema-objects.sh gate-complete` and
   `reconcile-baseline.sh gate` require all 18 migrations to be fully verified
   and recorded with the exact repository checksums. A partial application fails
   the job and must not reach a backend deploy.

## Required GitHub configuration

1. Create environment `production-database` in repo Settings -> Environments.
2. Add required reviewers (manual approval gate) to that environment.
3. Add repository secrets (Settings -> Secrets and variables -> Actions):
   - `PROD_DB_URL`  (e.g. `jdbc:mysql://host:port/defaultdb`)
   - `PROD_DB_USER`
   - `PROD_DB_PASSWORD`
   These must target the same database as the Render web service (non-secret
   metadata must match: host, port, database name).

## Usage

- Preflight only: Actions -> "Production Database Migrations" -> Run workflow ->
  mode=preflight. Review logs/artifacts.
- Execute: mode=execute, confirm=EXECUTE, baseline_reconciled=true. Requires
  environment approval. The job fails unless the pre-apply prefix gate and the
  post-apply complete gate both pass.

A successful preflight does NOT automatically trigger migrations.

## Migration 011 compliance

`011_refund_integrity.sql` prohibits execution against Aiven/production from a
local session. A GitHub-hosted runner is a controlled, ephemeral, non-local cloud
environment (analogous to the approved Render migration job), so this workflow is
permitted to apply 011 through the protected environment with manual approval.
If this interpretation is disputed, run mode=preflight only.

## Safety

- `ddl-auto=validate` unchanged; no Hibernate bypass.
- No DROP/TRUNCATE/DELETE; additive migrations only.
- No automatic Render/Vercel deploy, env change, retention-cleanup enablement,
  or Razorpay operation.
- `SHOW_RETENTION_CLEANUP_ENABLED` stays false.
- Secrets are never printed; connection URLs are not echoed. GitHub masks secret
  values in logs.