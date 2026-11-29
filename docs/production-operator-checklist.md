# Production Operator Checklist — SRH CinePass

Consolidated manual checklist. Complete in order. Do not skip steps.

## A. GitHub configuration (one-time)

- [ ] Create GitHub Environment `production-database` (Settings -> Environments).
- [ ] Add required reviewers (manual approval gate) to the environment.
- [ ] Add deployment branch restrictions (main only).
- [ ] Add repository secrets: `PROD_DB_URL`, `PROD_DB_USER`, `PROD_DB_PASSWORD`
      (targeting the same DB as the Render web service; non-secret metadata must
      match: host, port, database name).
- [ ] (Optional hardening) Pin `actions/checkout@v4` and `actions/upload-artifact`
      to immutable commit SHAs.

## B. Backup verification

- [ ] Complete `docs/production-backup-verification-checklist.md` (14 fields).
- [ ] Confirm backup completion status, timestamp + timezone, service/database
      ownership, identifier, retention/expiry, restore-test result.
- [ ] Backup gate: PASS only with evidence; otherwise BLOCKED.

## C. Database identity (read-only)

- [ ] Connect to Aiven `mysql-35843000` (host
      `mysql-35843000-srhcinepass.i.aivencloud.com`, port 22727), DB `defaultdb`,
      TLS required, read-only account.
- [ ] Run `SELECT DATABASE(), @@hostname, @@port, VERSION(), CURRENT_USER();`
      Expected: `defaultdb`, correct host, `22727`, `8.4.x`, read-only user.
- [ ] Verify TLS: `SHOW STATUS LIKE 'Ssl_version'` / `Ssl_cipher` non-empty.
- [ ] Verify Render web service and migration job target the same host/port/DB
      (non-secret metadata only).

## D. Read-only inventory

- [ ] Run `docs/production-readonly-migration-inventory.sql` in MySQL Workbench.
- [ ] Export each result set (Sections 0, 1, 2, 4-7, 8-12, 14-18) as CSV.
- [ ] Record errors (expected for missing tables; do not repair).
- [ ] Share non-secret results for reconciliation.

## E. Migration history reconciliation

- [ ] Confirm whether `schema_migrations` exists and its records.
- [ ] Compare stored checksums against repository SHA-256 (see inventory report).
- [ ] Reconcile: insert records ONLY for fully verified migrations (exact
      checksums, `CURRENT_TIMESTAMP(6)`). Never fabricate or backdate.
- [ ] Resolve partial states with guarded DDL before recording.
- [ ] Abort on checksum mismatch, duplicate filename, or ambiguous baseline.

## F. Duplicate and orphan blockers

- [ ] Run duplicate-group queries for 003 (`shows`), 004 (`movie`), 014
      (`reward_redemptions`), 011 (`booking_refunds`), 012 (`ticket_admissions`).
- [ ] Run orphan checks (all counts must be 0).
- [ ] Resolve any duplicates manually (never delete history-bearing rows; cancel/
      expire/archive instead). Requires explicit approval.

## G. Migration 011 authorization

- [ ] Written owner authorization received (method approved, conditional).
- [ ] Confirm all 10 conditions in `docs/migration-011-execution-authorization-request.md`
      are satisfied before execution.
- [ ] Local execution against production remains prohibited.

## H. Preflight (GitHub Actions)

- [ ] Actions -> "Production Database Migrations" -> Run workflow ->
      mode=preflight, baseline_reconciled=false.
- [ ] Approve the `production-database` environment protection prompt.
- [ ] Review logs: identity, preflight.sql results, duplicate-blocker check.
- [ ] Confirm no DDL/DML executed (preflight is read-only).

## I. Execution (only after all above pass + separate approval)

- [ ] Run workflow -> mode=execute, confirm=EXECUTE, baseline_reconciled=true.
- [ ] Approve environment protection prompt.
- [ ] Monitor: "All migrations applied successfully", lock released, no partial
      application.
- [ ] On failure: STOP, preserve logs, do not retry blindly.

## J. Post-migration verification

- [ ] All expected tables/columns/indexes/constraints/FKs present.
- [ ] `schema_migrations` records + checksums match repository.
- [ ] `support_tickets.version` = BIGINT NOT NULL DEFAULT 0.
- [ ] `idx_shows_show_time_status` present (if 016 required).
- [ ] No orphaned/invalid records; data counts preserved (pre/post).
- [ ] Hibernate `ddl-auto=validate` startup succeeds.
- [ ] `/api/health/ready` returns HTTP 200 READY.

## K. Render deployment (separate approval only)

- [ ] Deploy/restart Render web service.
- [ ] Verify booking creation, payment flow, ticket generation, cancellation,
      refund, QR verification.
- [ ] Do NOT deploy Vercel, change env vars, enable retention cleanup, or
      perform Razorpay operations.

## Stop conditions

Stop and report if: backup unverified, identity ambiguous, checksum mismatch,
duplicate filename, partial migration, duplicate blocker, missing prerequisite,
migration failure, health not READY, or any attempt to bypass 011.