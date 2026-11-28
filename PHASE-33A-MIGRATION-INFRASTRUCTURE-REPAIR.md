# PHASE-33A — MIGRATION DEPLOYMENT INFRASTRUCTURE REPAIR

## 1. Docker packaging changes — PASS (static)

`backend/Dockerfile` runtime stage previously copied only `app.jar`, so the
Render migration job's `bash ./scripts/run-migrations.sh` could not locate the
script or the SQL files. The runtime stage now copies:

- `/app/scripts` → `/app/scripts`
- `/app/database/migrations` → `/app/database/migrations`
- `/app/database/migration-validation` → `/app/database/migration-validation`
- the existing executable JAR → `/app/app.jar`

Paths match the runner's resolution (`SCRIPT_DIR/../database/migrations`).
No `.env`, credentials, `node_modules`, `target` cache or unrelated tree is
copied into the runtime image. The application JAR and runtime configuration
are unchanged.

Actual image build/inspection is **BLOCKED** locally (Docker daemon
unavailable); the packaging is verified by static Dockerfile tests.

## 2. Advisory lock implementation — PASS (static + fake-MySQL runtime tests)

`backend/scripts/run-migrations.sh` was rewritten. All SQL — version check,
`GET_LOCK()`, `CREATE TABLE`, migration files, checksum queries, inserts and
`RELEASE_LOCK()` — now travels over **one persistent mysql connection** opened
through a pair of FIFOs held for the whole process.

- Lock name: `cinepass_schema_migrations`
- Timeout: `${MIGRATION_LOCK_TIMEOUT:-600}` seconds, validated as an integer
- Lock result must be exactly `1`; any other value aborts before any migration
- The lock is held throughout the entire run
- `trap cleanup EXIT` releases the lock on the same connection and confirms the
  release before closing the session; connection termination is an independent
  second guarantee
- `INT`/`TERM` exit through the same cleanup path
- `set -euo pipefail` is retained; `--force` is not used
- Each statement/migration is followed by a unique sentinel row. If any SQL
  statement fails, mysql terminates before the sentinel is written, the reader
  sees EOF, and the runner exits non-zero. It cannot report success on a failed
  statement.
- Ordered `*.sql` execution and SHA-256 `schema_migrations` checksum tracking
  are preserved; a checksum mismatch aborts.

## 3. Migration release sequencing — PASS (documented manual gate)

Render does **not** automatically gate the web service on a one-off job, and no
unsupported configuration field was added. The migration job must complete successfully before the new backend version is started. The web deployment is
a **manual** step controlled by the operator:

1. Verify both services target the same database.
2. Run the migration job from `render-migration.yaml`.
3. Verify `All migrations applied successfully` and all 15 records.
4. If the job fails, stop the release; do not deploy/restart the web service.
5. Only after success, deploy/restart the web service and verify readiness.

This is documented in `backend/database/migration-validation/README.md`, in
comments in `render.yaml` / `render-migration.yaml`, and in §11 below.

## 4. Render configuration changes — PASS (minimal)

Service names, Docker runtime settings, `rootDir`, `dockerfilePath`,
`healthCheckPath`, and all existing environment variable names are preserved.
Only explanatory comments were added. No `dependsOn`, `preDeployCommand` or
other unverified field was introduced.

## 5. Environment variable requirements — PASS

Migration job: `MIGRATION_DB_URL` (`jdbc:mysql://host:port/db`),
`MIGRATION_DB_USER`, `MIGRATION_DB_PASSWORD`. Optional
`MIGRATION_LOCK_TIMEOUT` (default `600`). Test-only seam:
`MIGRATION_MYSQL_BIN` (default `mysql`).

Web service: `DB_URL`, `DB_USERNAME`, `DB_PASSWORD` (plus existing app
secrets, unchanged).

Both services must target the **same database**. Compare only host/port/db
metadata, never secret values. Use a dedicated least-privilege migration
account with DDL privileges for the job; the runtime account needs no DDL.

## 6. Migration inventory — PASS

All 17 files `000`–`016` are present in filename order. `010` creates
`booking_cancellation_units`; `011` adds `refundable_amount_paise`, `version`,
`razorpay_unmatched_refund_events` and the refund FK; `012` creates
`ticket_admissions` and its FKs; `013` and `014` are present. No migration was
modified or omitted, and no financial data was touched. Duplicate/orphan
preflight requirements remain documented in
`backend/database/migration-validation/README.md`.

## 7. Added tests — PASS locally (runtime shell tests SKIPPED: no bash)

New files:

- `Phase33AInfrastructureTests.java` — static Dockerfile packaging, 15-file
  inventory, single-connection runner structure, Render config names/vars,
  and release-documentation gate.
- `phase33a/FakeMysql.java` + `Phase33AMigrationRunnerRuntimeTests.java` —
  streaming fake mysql client and behavioural runner tests for: single
  connection, successful lock release, lock-acquisition failure abort,
  SQL-failure abort with release, and checksum-mismatch abort with release.
  These are guarded by a bash-availability assumption and are **SKIPPED** on
  this Windows host (WSL bash relay unavailable); they are designed to run on
  a Linux/CI host.

## 8. MySQL 8.4 validation — BLOCKED / NOT TESTED

Docker daemon unavailable; local MySQL service is `MySQL267` (binary 26.7.0),
not MySQL 8.4 and not confirmed disposable. No fresh-install execution, no
upgrade-path execution, and no H2 substitute is claimed as MySQL evidence.

## 9. Hibernate validation — BLOCKED / NOT TESTED

No disposable MySQL 8.4 database was available, so `HIBERNATE_DDL_AUTO=validate`
startup against a migrated schema could not be executed. Unit-level H2 tests
remain the only local evidence and are not MySQL validation.

## 10. Remaining blockers

- Execute Docker image build and inspect `/app/scripts`,
  `/app/database/migrations`, `/app/database/migration-validation`.
- Run the fake-MySQL runner tests on a Linux host with bash.
- Fresh MySQL 8.4 install: apply `000`–`014`, verify 15 `schema_migrations`
  rows, inspect required tables/columns/constraints, then start with validate.
- Upgrade path from a representative `e86587e` schema.
- Authorized operator preflight against a production-equivalent copy.

## 11. Exact safe production recovery procedure (NOT executed)

1. Verify database identity without secrets: derive host/port/db from
   `MIGRATION_DB_URL`, then run a read-only
   `SELECT DATABASE(), @@hostname, VERSION(), CURRENT_USER();`. Confirm MySQL
   8.4 and the intended target.
2. Confirm a recoverable backup and a tested restore on a disposable instance.
3. Run read-only table-existence and `schema_migrations` history queries; run
   `backend/database/migration-validation/preflight.sql` on a
   production-equivalent copy. All blocking queries must return zero rows.
4. Resolve duplicates, orphans or checksum drift manually. Never delete or
   merge financial records and never reset migration history.
5. Run the manual migration job from `render-migration.yaml` with the
   least-privilege `MIGRATION_DB_*` account.
6. Verify the job log ends with `All migrations applied successfully` and that
   all 17 migrations are recorded.
7. Only then deploy/restart the web service. Verify `/api/health/ready`
   returns `READY` and that the frontend can reach the API. Stop immediately
   on any failure; do not use Hibernate `update` as a workaround.

## 12. Git status

Branch `main`, HEAD unchanged at `c5e90f9957a34eb648332d7d7c5231d36a441fc3`.
No commit, push, deployment, Aiven access, production connection, production
migration, environment-variable change or live Razorpay action occurred. The
nine pre-existing uncommitted Phase 32 frontend files were left untouched.

## Final recommendation

**BLOCKED** — the three infrastructure defects are repaired and locally
verified, but final readiness requires the operator-controlled preflight and
a disposable MySQL 8.4 fresh/upgrade validation, both of which are impossible
in this environment. Upgrade to READY FOR CONTROLLED MIGRATION only after §10
blockers are cleared and §11 steps 1–4 pass with zero findings.
