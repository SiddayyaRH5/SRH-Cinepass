# Phase 40 — Next Operator Actions

## 1. GitHub Environment setup

1. GitHub repo -> Settings -> Environments -> New environment `production-database`.
2. Add required reviewers (at least one human approver).
3. Add deployment branch restrictions (limit to `main`).
4. Enable "Required reviewers" and "Wait timer" if desired.

## 2. GitHub Actions secrets

Add under Settings -> Secrets and variables -> Actions (repository or environment
secrets):

- `PROD_DB_URL` = `jdbc:mysql://mysql-35843000-srhcinepass.i.aivencloud.com:22727/defaultdb`
- `PROD_DB_USER` = dedicated least-privilege account (not `avnadmin` unless separately authorized)
- `PROD_DB_PASSWORD` = account password (never printed or logged)

Verify non-secret metadata (host, port, database) matches the Render web service
configuration. Do not paste secrets into chat or commit them.

## 3. Verify workflow availability

- Actions tab -> "Production Database Migrations" -> "Run workflow" button present.
- Confirm `workflow_dispatch` trigger, `mode` choice (preflight/execute),
  `confirm` text, `baseline_reconciled` boolean inputs.

## 4. Run read-only preflight only

- Actions -> Run workflow -> mode=preflight, baseline_reconciled=false.
- Approve the `production-database` environment protection prompt.
- Review logs: identity check, preflight.sql results, baseline state, duplicate-blocker check.
- Confirm no DDL/DML executed (preflight is read-only only).

## 5. Interpret preflight results

- Identity: DATABASE()=defaultdb, correct host/port, VERSION()=8.4.x, read-only user.
- TLS: Ssl_version/Ssl_cipher non-empty.
- schema_migrations: existence + record count + stored checksums.
- Duplicate-blocker check: must pass (no rows returned).
- Baseline state: record count (0 if table missing).
- Any failure or unexpected result = STOP and report.

## 6. Conditions before migration execution

All must be true before execute mode:

- Backup verification complete (completion, timestamp, service, identifier,
  retention, recoverability, restore test).
- Database identity and TLS verified.
- Render DB target matches (non-secret metadata).
- Production inventory collected and reconciled.
- `schema_migrations` baseline reconciled (records for fully verified migrations
  only, exact SHA-256, no fabrication).
- Duplicate/orphan blockers resolved.
- GitHub Environment protection and secrets verified.
- Migration 011 authorization conditions satisfied.
- `baseline_reconciled` input set to true.
- Separate explicit final execution approval granted.

## 7. Verify migration success

After the migrate job completes:

- Job output: "All migrations applied successfully", lock released, no partial
  application, no errors.
- `schema_migrations`: all appropriate records present, checksums match
  repository SHA-256, no unexpected records.
- All expected tables/columns/indexes/constraints/FKs present.
- `support_tickets.version` = BIGINT NOT NULL DEFAULT 0.
- `idx_shows_show_time_status` present (if 016 required).
- No orphaned/invalid records.
- Data counts (bookings, tickets, payments, refunds, rewards, support, admissions)
  unchanged vs pre-migration.
- Hibernate `ddl-auto=validate` startup succeeds.
- `/api/health/ready` returns HTTP 200 `{"database":"CONNECTED","status":"READY"}`.

## 8. Separately authorize Render deployment

- Only after migration success and health READY: approve Render web service
  deploy/restart.
- Verify booking creation, payment flow, ticket generation, cancellation, refund,
  QR verification.
- Do NOT deploy Vercel, change env vars, enable retention cleanup, or perform
  Razorpay operations.

## Stop conditions

Stop and report if: backup unverified, identity ambiguous, checksum mismatch,
duplicate filename, partial migration, duplicate blocker, missing prerequisite,
migration failure, health not READY, or any attempt to bypass migration 011.