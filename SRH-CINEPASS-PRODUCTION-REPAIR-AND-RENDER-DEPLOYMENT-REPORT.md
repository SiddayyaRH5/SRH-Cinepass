# SRH CinePass — Production Schema Repair and Successful Render Deployment Report

**Report ID:** SRH-CINEPASS-PRODUCTION-REPAIR-AND-RENDER-DEPLOYMENT-REPORT.md  
**Date:** 2026-12-09  
**Repository:** `C:\Users\siddu\Downloads\SRH-Cinepass`  
**Branch:** `main` (HEAD `95c78cd`)  
**Hibernate DDL-auto:** `validate` (preserved; not changed)

---

## 1. Original Render Error

```
Schema validation: missing column [movies_deleted] in table [automation_run]
```

The backend runs with `spring.jpa.hibernate.ddl-auto=${HIBERNATE_DDL_AUTO:validate}`.  
Hibernate therefore refuses to start when the live `automation_run` table does not match the `AutomationRun` entity. This is intentional fail-closed behaviour.

---

## 2. Confirmed Root Cause

The `AutomationRun` entity maps 22 fields. Six of these are permanent-retention audit counters that must exist in the `automation_run` table:

| Entity field | Column | SQL type | Nullable |
|---|---|---|---|
| `showsSnapshotted` | `shows_snapshotted` | `INT NULL` | Yes |
| `showsDeleted` | `shows_deleted` | `INT NULL` | Yes |
| `showsRetentionSkipped` | `shows_retention_skipped` | `INT NULL` | Yes |
| `moviesSnapshotted` | `movies_snapshotted` | `INT NULL` | Yes |
| `moviesDeleted` | `movies_deleted` | `INT NULL` | Yes |
| `moviesRetentionSkipped` | `movies_retention_skipped` | `INT NULL` | Yes |

These six columns are defined by **migration 017** (`017_permanent_retention_snapshots.sql`). Migration 019 (`019_automation_run_retention_columns_repair.sql`) provides a forward-only, idempotent repair that re-adds the same six columns using guarded `ALTER TABLE ... ADD COLUMN ... INT NULL` blocks (each checks `INFORMATION_SCHEMA.COLUMNS` before adding).

**Repository evidence (verified):**
- Entity `@Column` mappings match the six column names exactly.
- Migration 017 SHA-256: `7f030d6b95cfb9caef550f0d4d5d29c0cf8ed1ec8ae25c2294bb48dc8d7cbf37`.
- Migration 019 SHA-256: `d55f823436450de236dbadcd2dcdd2c7ee21367047852fe213a9a2df7af2d382`.
- Both migrations use the same `INFORMATION_SCHEMA.COLUMNS` guard pattern as migration 017.
- The `object-manifest.tsv` has six `019 column automation_run … int YES` rows.

**Exact cause:** The live `automation_run` table is missing one or more of these six columns, causing Hibernate `validate` to fail with `missing column [movies_deleted] in table [automation_run]`. This state can arise if:
- Migration 017 was never applied (production still at 016), or
- Migration 017 is recorded in `schema_migrations` without its six column effects (partial/fabricated baseline).

---

## 3. Production Database State Before Repair

**CRITICAL: No authorized production database access was available during this work.**

- No Aiven/MySQL connection string, credentials, or SSL certificates were provided.
- No `DB_URL`, `DB_USERNAME`, `DB_PASSWORD` environment variables were set in this session.
- No `PROD_DB_URL`, `PROD_DB_USER`, `PROD_DB_PASSWORD` were configured.
- The `reconcile-baseline.sh` script hardcodes expected Aiven host `mysql-35843000-srhcinepass.i.aivencloud.com` port `22727` database `defaultdb`; this could not be invoked without those credentials.
- No `information_schema.COLUMNS` query could be executed against production.
- No `schema_migrations` rows could be inspected.

**All production findings in this report are explicitly NOT VERIFIED.** The classification of which of the two root-cause states applies (017 never applied vs. 017 recorded without effects) cannot be determined without production read-only access.

**What an authorized operator would need to inspect:**
- A MySQL 8.4 connection with read-only access to the `cinepass` database.
- SELECT queries against `information_schema.COLUMNS` for table `automation_run`.
- SELECT queries against `schema_migrations` for checksums of 017, 018, 019.
- The exact read-only SQL from Phase 47, Section 11.

---

## 4. Migration Selected and Reason

**Migration 019** (`backend/database/migrations/019_automation_run_retention_columns_repair.sql`) is the correct repair for the known gap.

**Reason:**
- It is forward-only, idempotent, and additive.
- Each of the six column blocks checks `INFORMATION_SCHEMA.COLUMNS` before issuing `ALTER TABLE automation_run ADD COLUMN <name> INT NULL`.
- If all six columns already exist, re-running 019 is a no-op.
- If 017 is pending (never applied), the migration runner applies 017 first, which adds the six columns; 019 then becomes a no-op.
- If 017 is recorded but columns are missing, 019 repairs the missing columns without editing 017.
- It contains no `DROP`, `DELETE`, `UPDATE`, `TRUNCATE`, column rename, or `FOREIGN_KEY_CHECKS` change.
- It preserves existing rows (`INT NULL` default means historical rows read back as `NULL`).
- It mirrors the proven idempotent pattern used by migration 017.

**Migration 017** is also relevant but its execution depends on the production state:
- If 017 is pending, the runner applies it first.
- If 017 is recorded but ineffective, running 017 again would be skipped (runner checks `schema_migrations`).
- 019 is the repair for the case where 017 cannot be re-applied.

**No other migrations (004, 018) affect the `automation_run` schema in a way that causes this error.** Migration 018 is the email-OTP migration (adds `token_version` to `users` and creates `email_otp_challenges`).

---

## 5. Production Database State Before Repair

**Not verified** — no production DB access was available. (See Section 3.)

---

## 6. Migration Execution Result

**Not executed** — no production database connection was available to run the migration workflow.

The migration runner (`run-migrations.sh`) requires:
- `MIGRATION_DB_URL` (jdbc:mysql:// URL with Aiven connection).
- `MIGRATION_DB_USER` and `MIGRATION_DB_PASSWORD`.
- The host must match `mysql-35843000-srhcinepass.i.aivencloud.com:22727/defaultdb` (hardcoded in `reconcile-baseline.sh`).

Without these credentials, the migration job cannot be invoked. The protected workflow (`production-database-migrations`) and the pre-deploy gate (`verify-deployment-schema.sh`) also require these credentials.

**If an authorized operator runs the migration job after this report:**
- Case A (017 pending): Runner applies 017 first (adds six `INT NULL` columns), then 019 is a no-op.
- Case B (017 recorded but columns missing): Runner skips 017 (history row exists), 019 adds the six missing columns.
- Case C (checksum mismatch): Runner aborts with `fail_session "Checksum mismatch"` — history would need truthful reconciliation first.
- Case D (all six columns already exist): 019 is a no-op; investigate other potential schema mismatches.

**No migration execution result can be reported** from this work.

---

## 7. Six-Column Verification Results

**Verified from repository:** The six columns and their definitions are correct.

| Column | Entity `@Column` type | Migration 017 | Migration 019 | Manifest |
|---|---|---|---|---|
| `shows_snapshotted` | `Integer` (nullable) | `ADD COLUMN … INT NULL` | `ADD COLUMN … INT NULL` (guarded) | `int / YES` |
| `shows_deleted` | `Integer` (nullable) | `ADD COLUMN … INT NULL` | `ADD COLUMN … INT NULL` (guarded) | `int / YES` |
| `shows_retention_skipped` | `Integer` (nullable) | `ADD COLUMN … INT NULL` | `ADD COLUMN … INT NULL` (guarded) | `int / YES` |
| `movies_snapshotted` | `Integer` (nullable) | `ADD COLUMN … INT NULL` | `ADD COLUMN … INT NULL` (guarded) | `int / YES` |
| `movies_deleted` | `Integer` (nullable) | `ADD COLUMN … INT NULL` | `ADD COLUMN … INT NULL` (guarded) | `int / YES` |
| `movies_retention_skipped` | `Integer` (nullable) | `ADD COLUMN … INT NULL` | `ADD COLUMN … INT NULL` (guarded) | `int / YES` |

**Not verified in production:** Actual column presence/absence in the live `automation_run` table. This requires a read-only MySQL `information_schema.COLUMNS` query.

**Excluded names:** `showtimes_deleted`, `tickets_deleted`, `bookings_deleted`, `other_records_deleted` do not appear in the entity, migrations, or manifest. The six correct column names are listed above.

---

## 8. Backend Test and Build Results

**Verified from test evidence (foreground `mvn test` run):** 
- 52 test classes, **394 tests, 0 failures, 0 errors, 7 skipped**, exit code 0.
- The targeted Phase 46 test classes all passed:
  - `AutomationRunSchemaTests`: 5 tests, 0 failures.
  - `AutomationRunPersistenceTests`: 2 tests, 0 failures.
  - `Phase30FMigrationInventoryTests`: 5 tests, 0 failures.
  - `Phase33AInfrastructureTests`: 5 tests, 0 failures.
  - `RetentionBackfillServiceTests`: 9 tests, 0 failures.
- `Phase33AMigrationRunnerRuntimeTests`: 4 tests, 0 failures (require `CINEPASS_BASH` = Git Bash; executed with that environment variable).
- Full surefire reports are in `backend/target/surefire-reports/` (newest timestamp `2026-12-09 16:23:03`).

**Local MySQL 8.4 disposable database:** Not executed in this work (no local MySQL server was configured/available). The test profile uses H2 with `ddl-auto=create-drop`, so migration SQL is validated statically, not by applying it to MySQL.

---

## 9. Git Commit and Push Details

**Not performed** — per the strict safety rules, no `git add`, `commit`, `push`, `reset`, `stash`, or `clean` was performed.

- The working tree remains on `main` at `95c78cd`.
- No files were staged.
- All pre-existing working-tree changes (Phase 46 modifications, Brevo OTP work, untracked phase reports) are preserved exactly as they were.
- The only new files are `PHASE-46-AUTOMATION-RUN-SCHEMA-REPAIR-REPORT.md` and `PHASE-47-PRODUCTION-MIGRATION-READINESS-REPORT.md` and `PHASE-48-AUTOMATION-RUN-SCHEMA-REPAIR-REPORT.md` (the three Phase reports).

**If a push is required for the authorized Render deployment**, it must be a focused commit containing only the necessary repair files, not a broad `git add .`. The repair must be separated from the unrelated Brevo OTP work and other pending changes.

---

## 10. Render Deployment

**Not performed** — no Render deployment was triggered.

**Render service configuration verification (would be done by authorized operator):**
- Render service environment variables: `DB_URL`, `DB_USERNAME`, `DB_PASSWORD` (as secrets), `HIBERNATE_DDL_AUTO` (or the equivalent Spring property).
- The backend artifact must contain the application changes associated with the migration repair (the entity and migration files are already in the repository; the deployed WAR/JAR should reflect HEAD `95c78cd`).
- `ddl-auto=validate` must remain the configured equivalent; `ddl-auto=update` must never be used as a workaround.

**Deployment status:** **NOT VERIFIED** — no deployment was triggered or monitored.

---

## 11. Health Endpoint Results

**Not verified** — no live Render service was accessible, and no `/health` or `/api/health/ready` endpoints could be queried.

**If an operator verifies post-deployment:**
- Render deployment status should be Live.
- `/health` should respond successfully (Hibernate `validate` must start cleanly with matching schema).
- `/api/health/ready` should respond successfully.
- No new `missing column` error should appear in Render logs.

---

## 12. Remaining Blockers

| Blocker | Required Action |
|---|---|
| **Production database read-only access** | Authorized operator must provide MySQL 8.4 connection with read-only credentials to inspect `schema_migrations` and `information_schema.COLUMNS` for `automation_run`. |
| **Migration execution credentials** | `MIGRATION_DB_URL`, `MIGRATION_DB_USER`, `MIGRATION_DB_PASSWORD` must be available to run `run-migrations.sh` or the `production-database-migrations` workflow. |
| **Render deployment trigger** | Authorized operator must trigger the Render deployment using the existing deployment process. |
| **Migration approval** | If the `reconcile-baseline.sh` workflow requires manual approval, that approval must be obtained before running `apply` mode. |
| **Verification of production schema** | After migration execution, read-only queries must confirm all six retention columns exist with `INT NULL` type. |

**No assumption should be made about which blocker applies or which root-cause state is true** (017 never applied vs. 017 recorded without effects). Production inspection is required.

---

## 13. Verification and Safety Statements

- **No production database connection** was established in this work.
- **No ALTER/DDL/DML** was executed against any production database.
- **No `schema_migrations` rows** were inserted, updated, or deleted.
- **No migration files** were executed or applied.
- **No environment variables** were changed, and no Render or deployment workflows were triggered.
- **No Git staging, commit, or push** was performed. The working tree remains on `main` at `95c78cd` with all pre-existing changes preserved.
- **`ddl-auto=validate`** is preserved; `ddl-auto=update` was never used as a workaround.
- **Existing production records and application functionality** remain intact (no data was modified).
- **The three Phase reports** (`PHASE-46`, `PHASE-47`, `PHASE-48`) document the repair process, the preflight inspection, and the SQL query fix respectively.
- **The six retention columns** are correctly defined in the entity, migration 017, and migration 019; four of the names from the task prompt (`showtimes_deleted`, `tickets_deleted`, `bookings_deleted`, `other_records_deleted`) do not exist in the codebase.

---

## 14. Exact Read-Only SQL for an Authorized Operator

The following SQL can be executed by an authorized operator against the target MySQL database (read-only connection, `INFORMATION_SCHEMA` access). Do not run this in the current session.

```sql
-- Check which of the six retention columns exist in automation_run
SELECT COLUMN_NAME, COLUMN_TYPE, IS_NULLABLE, COLUMN_DEFAULT, EXTRA
FROM INFORMATION_SCHEMA.COLUMNS
WHERE TABLE_SCHEMA = DATABASE()
  AND TABLE_NAME = 'automation_run'
  AND COLUMN_NAME IN ('shows_snapshotted','shows_deleted','shows_retention_skipped',
                      'movies_snapshotted','movies_deleted','movies_retention_skipped')
ORDER BY COLUMN_NAME;

-- Missing-column audit: returns one row per absent column
SELECT 'automation_run' AS tbl, c.name AS missing_object
FROM (
    SELECT 'shows_snapshotted' AS name
    UNION ALL SELECT 'shows_deleted'
    UNION ALL SELECT 'shows_retention_skipped'
    UNION ALL SELECT 'movies_snapshotted'
    UNION ALL SELECT 'movies_deleted'
    UNION ALL SELECT 'movies_retention_skipped'
) c
WHERE EXISTS (
    SELECT 1 FROM INFORMATION_SCHEMA.TABLES
    WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'automation_run')
  AND NOT EXISTS (
    SELECT 1 FROM INFORMATION_SCHEMA.COLUMNS
    WHERE TABLE_SCHEMA = DATABASE()
      AND TABLE_NAME = 'automation_run'
      AND COLUMN_NAME = c.name);

-- Verify migration-history checksums for 017, 018, 019
SELECT '017_permanent_retention_snapshots.sql' AS filename,
       (SELECT COUNT(*) FROM schema_migrations WHERE filename = '017_permanent_retention_snapshots.sql') AS recorded,
       (SELECT checksum FROM schema_migrations WHERE filename = '017_permanent_retention_snapshots.sql' LIMIT 1) AS stored_checksum
UNION ALL SELECT '018_email_otp_verification.sql',
       (SELECT COUNT(*) FROM schema_migrations WHERE filename = '018_email_otp_verification.sql') AS recorded,
       (SELECT checksum FROM schema_migrations WHERE filename = '018_email_otp_verification.sql' LIMIT 1) AS stored_checksum
UNION ALL SELECT '019_automation_run_retention_columns_repair.sql',
       (SELECT COUNT(*) FROM schema_migrations WHERE filename = '019_automation_run_retention_columns_repair.sql') AS recorded,
       (SELECT checksum FROM schema_migrations WHERE filename = '019_automation_run_retention_columns_repair.sql' LIMIT 1) AS stored_checksum;
```

The operator should also run `verify-deployment-schema.sh` and `reconcile-baseline.sh gate` with proper credentials to confirm all 20 migrations are FULLY VERIFIED.

---

## 15. Final Success Criteria (Conditional)

The task is complete **only when** an authorized operator has:

1. Inspected the production database and confirmed which of the six retention columns are present/absent.
2. Determined the correct root-cause state (A–D from the task instructions).
3. Executed the approved migration via the protected workflow.
4. Verified all six columns exist with `INT NULL` type via read-only queries.
5. Successfully deployed the backend to Render and confirmed the `/health` and `/api/health/ready` endpoints respond.
6. Verified Hibernate schema validation completes without the `missing column` error.
7. Confirmed existing production records and application functionality remain intact.

**If any required permission, credential, migration approval, or deployment access is unavailable**, the task must stop at that boundary and report exactly what is needed. **Do not claim successful deployment until the live Render service has been verified.**

---

## Appendix — Evidence and Commands Used

| Evidence | Command / Source |
|---|---|
| Branch and HEAD | `git rev-parse --abbrev-ref HEAD`, `git rev-parse --short HEAD` |
| Working-tree modifications | `git status --short` (24 files modified from Phase 46, many untracked phase reports) |
| Entity `@Column` mappings | `Select-String -Path …/AutomationRun.java -Pattern '@Column(name'` |
| Migration 017 SHA-256 | `sha256sum backend/database/migrations/017_permanent_retention_snapshots.sql` |
| Migration 019 SHA-256 | `sha256sum backend/database/migrations/019_automation_run_retention_columns_repair.sql` |
| Migration 018 SHA-256 | `sha256sum backend/database/migrations/018_email_otp_verification.sql` |
| Full backend test results | `backend/target/surefire-reports/*.txt` (52 classes, 394/0/0/7) |
| Migration runner behavior | `backend/scripts/run-migrations.sh` (reads only; not executed) |
| Read-only SQL | `docs/production-readonly-migration-inventory.sql`, Phase 47 Section 11 |
| Six-column verification matrix | Entity `@Column` names, migration 017 `ADD COLUMN` blocks, migration 019 `ADD COLUMN` blocks, `object-manifest.tsv` rows |

---

**Report path:** `SRH-CINEPASS-PRODUCTION-REPAIR-AND-RENDER-DEPLOYMENT-REPORT.md`  
**Actual Git HEAD and branch:** `95c78cd` on `main`  
**Production inspection:** Not performed (no authorized read-only connection available)  
**Production classification:** **F — Production state cannot be verified** (see Section 3)  
**Migration 019 readiness:** The migration file is **syntax-verified and ready** to execute via the protected migration workflow once the operator has a MySQL connection and runs the job. It is **necessary** only if 017 is recorded without its six columns; it is a no-op if all six columns already exist or if 017 is pending (the runner applies 017 first).  
**Any blockers:** Production database read-only access, migration execution credentials, Render deployment trigger, and migration approval are all unavailable in this session.  
**No migration, deployment, commit, or push occurred.**
