# Production database migrations (GitHub Actions)

This workflow provides a free, controlled, non-local execution path for the SRH
CinePass production migrations, as an alternative to the paid Render Shell/Blueprint
flow. It reuses `backend/scripts/run-migrations.sh` and migrations 000-016 unchanged.

## Workflow

`.github/workflows/production-database-migrations.yml`

- Trigger: `workflow_dispatch` only (manual). Never runs on push or schedule.
- Concurrency group `production-database-migrations` (no concurrent runs).
- Two jobs:
  - `preflight` (read-only): identity check, `preflight.sql`, duplicate-blocker check.
  - `migrate` (only when `mode=execute`): runs the existing migration runner.
- Both jobs use the protected GitHub Environment `production-database`, which
  requires manual approval before secrets are exposed.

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
- Execute: mode=execute, confirm=EXECUTE. Requires environment approval.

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