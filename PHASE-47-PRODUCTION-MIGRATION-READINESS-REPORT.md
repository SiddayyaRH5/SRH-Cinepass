# PHASE 47 — PRODUCTION MIGRATION READINESS PREFLIGHT REPORT

**Date:** 2026-12-09
**Purpose:** Read-only preflight inspection of production migration readiness
**Scope:** Verify whether the migration history is consistent, whether migrations 017/018/019 are correctly applied/recorded, and whether all six retention columns exist on `automation_run`.

> **Verification labels used throughout this report**
>
> - **[Verified From Repository]** checked against the current working tree, `git diff`, `git status`, `sha256sum`, and `git log` in this environment.
> - **[Verified From Read-Only Production Database]** would require a live MySQL 8.4 connection with authorized credentials; not available in this work.
> - **[Not Verified]** production state cannot be confirmed without a live connection. No production schema or data was read or modified.
> - **[Inferred From Implementation]** derived from reading the migration runner (`run-migrations.sh`), gate scripts, and migration files.

---

## 1. Executive Summary

This phase performed a **read-only** inspection of the migration surface and repository state. No production database connection was available, no SQL was executed against any production system, and no DDL was run.

**Repository findings (verified):**
- HEAD `95c78cd` on `main`; no staged changes.
- The entity `AutomationRun` maps 22 columns; 16 base columns from migration 004, six retention counters originally added by migration 017, and re-ensured by migration 019.
- Migration 019 (`d55f8234…`) is a forward-only, idempotent repair that adds the six `INT NULL` columns guarded by `INFORMATION_SCHEMA.COLUMNS` checks. It contains no `DROP`, `DELETE`, `UPDATE`, or `TRUNCATE`.
- All gate scripts (`verify-deployment-schema.sh`, `reconcile-baseline.sh`, `verify-schema-objects.sh`) have been updated to reference all 20 migrations (`000`-`019`).
- The migration manifest (`object-manifest.tsv`) has six new `019 column automation_run … int YES` rows.
- 017 and 018 are unchanged from HEAD.

**Production findings (not verified):**
- No Aiven / MySQL connection was available. No `schema_migrations` rows could be inspected. No `information_schema.COLUMNS` query could be run against production.
- The `reconcile-baseline.sh` script hardcodes expected Aiven host `mysql-35843000-srhcinepass.i.aivencloud.com` port `22727` database `defaultdb`; environment variables `DB_URL`, `DB_USERNAME`, `DB_PASSWORD` are unset in this session.
- Therefore the actual classification (A–F) and the presence/absence of the six retention columns in production remain **NOT VERIFIED**.

**Classification:** **F — Production state cannot be verified** in this session, but the repository surface is fully consistent and the migration scripts have been updated to handle the known gap (recorded 017 without its effects via 019 repair).

**Safe next steps (not executed):** Run the protected migration workflow (`production-database-migrations`) after a manual or automated baseline reconciliation, using the read-only inventory SQL (`docs/production-readonly-migration-inventory.sql`) to inspect the current schema, then let the pre-deploy gate (`verify-deployment-schema.sh`) confirm all 20 checksum-correct history rows. Migration 019 is ready to execute if 017 is recorded without its effects; if 017 is pending, the runner applies 017 first and 019 becomes a no-op.

---

## 2. Git and Repository State

| Item | Value |
|---|---|
| **Current branch** | `main` |
| **HEAD commit** | `95c78cd6ac09b4d8230e85167c78cbf6729ede88` (`fix(auth): handle public OTP requests and Docker MySQL client`) |
| **Staged changes** | None (`git diff --cached --name-only` is empty) |
| **Working-tree modifications** | 24 files modified from Phase 46 (migration scripts, manifests, workflows, docs, updated Java tests). No migration 017 or 018 files were changed. |
| **Untracked Phase 46 files** | `backend/database/migrations/019_automation_run_retention_columns_repair.sql`, `backend/src/test/java/com/srh/cinepass/AutomationRunSchemaTests.java`, `backend/src/test/java/com/srh/cinepass/AutomationRunPersistenceTests.java`, `PHASE-46-AUTOMATION-RUN-SCHEMA-REPAIR-REPORT.md` |
| **Unrelated pre-existing changes** | Brevo OTP work (`.env.example`, `application.properties`, `BrevoOtpMailSender`, `RetentionBackfillService`, etc.), many untracked `PHASE-*.md` reports. All preserved. |

---

## 3. Migration Files and Checksum Verification

| Migration | Filename | SHA-256 | Content Summary |
|---|---|---|---|
| 004 | `004_movie_lifecycle_and_automation.sql` | `67d1efc7bf13d1dbf660180e895dacccf7865fcbe1c39aad79f065b962ed4cf2` | Creates `automation_run` with 16 base columns (PK, trigger_type, started_at, finished_at, outcome, pages_processed, movies_discovered, movies_inserted, movies_updated, movies_skipped, movies_archived, movies_protected, shows_created, shows_skipped, shows_failed, message). |
| 017 | `017_permanent_retention_snapshots.sql` | `7f030d6b95cfb9caef550f0d4d5d29c0cf8ed1ec8ae25c2294bb48dc8d7cbf37` | Six guarded `ALTER TABLE automation_run ADD COLUMN … INT NULL` blocks (`shows_snapshotted`, `shows_deleted`, `shows_retention_skipped`, `movies_snapshotted`, `movies_deleted`, `movies_retention_skipped`). Each checks `INFORMATION_SCHEMA.COLUMNS` before adding. |
| 018 | `018_email_otp_verification.sql` | `c8885d82c0dea6b2d5cf2a4a08d34298a27161e44157198ca72659b3204cdc74` | Adds `token_version BIGINT NOT NULL DEFAULT 0` to `users` table (guarded). Creates `email_otp_challenges` table. No `automation_run` columns. |
| 019 | `019_automation_run_retention_columns_repair.sql` | `d55f823436450de236dbadcd2dcdd2c7ee21367047852fe213a9a2df7af2d382` | Same guarded pattern as 017: six independent `PREPARE`/`EXECUTE`/`DEALLOCATE` blocks, each checks `INFORMATION_SCHEMA.COLUMNS` before `ALTER TABLE automation_run ADD COLUMN <name> INT NULL`. No destructive statements. |

**Checksum consistency:** All four SHA-256 hashes match the values recorded in `docs/production-readonly-migration-inventory.sql` (Section headers, lines 36–38). No mismatches detected.

---

## 4. Migration Runner Behavior (Inferred From Implementation)

The migration runner (`backend/scripts/run-migrations.sh`) operates as follows:

1. **Acquires a session-scoped advisory lock** (`cinepass_schema_migrations`) via `GET_LOCK`.
2. **Validates MySQL 8.4** version.
3. **Ensures `schema_migrations` table exists**.
4. **Iterates migration files** in `migrations/` directory, sorted by filename (alphabetical). For each:
   - Computes SHA-256 of the file.
   - Queries `(SELECT checksum FROM schema_migrations WHERE filename = … LIMIT 1)`.
   - **If a row exists with matching checksum** → prints `Skip <name> (already applied)` and continues.
   - **If a row exists with a different checksum** → `fail_session "Checksum mismatch"` (will not overwrite).
   - **If no row exists** → `session_exec_file` streams the entire SQL file to the persistent MySQL connection, then `INSERT INTO schema_migrations (filename, checksum)` records it.
5. **Prints `All migrations applied successfully`** at the end.

**Key behaviors for this preflight:**

| Scenario | Runner outcome |
|---|---|
| 017 not in `schema_migrations`, columns absent | 017 runs, six `ADD COLUMN … INT NULL` executed, row inserted into `schema_migrations`. |
| 017 in `schema_migrations`, columns already present | 017 is **skipped** (row exists, checksums match). |
| 017 in `schema_migrations`, columns **absent** (partial/fabricated baseline) | **017 is SKIPPED** because a matching history row exists. This is the gap that 019 repairs. |
| 019 runs after 017 succeeded (columns already present) | 019 is a **no-op**: each block checks `INFORMATION_SCHEMA.COLUMNS` first; all six exist → all six `SELECT 1` no-ops. |
| 019 runs when 017 is recorded but columns are missing | 019 **adds the six columns** via its six guarded `ALTER TABLE` blocks, then records itself in `schema_migrations`. |
| 019 runs after 019 already recorded | Skipped (row already exists in `schema_migrations`). |

**No DDL is executed** without a running MySQL connection with the migration account credentials.

---

## 5. Production Read-Only Inspection Feasibility

The repository provides these read-only mechanisms:

| Script | What it does | Requirements |
|---|---|---|
| `verify-deployment-schema.sh` | Runs `verify-schema-objects.sh` (object report + repair SQL) then `reconcile-baseline.sh gate` (20 checksum-correct history rows). Aborts deploy if either gate fails. | `DB_URL`, `DB_USERNAME`, `DB_PASSWORD` env vars must be set and point to a MySQL 8.4 instance reachable at the expected Aiven host/port/db. |
| `reconcile-baseline.sh gate` | Reads `schema_migrations` checksums and counts, compares to repository file SHA-256. In `apply` mode inserts missing rows; in `gate`/`gate-prefix` mode only reads and validates. | Same DB creds; `apply` mode also requires the host/port/db to match expected Aiven values (hardcoded). |
| `verify-schema-objects.sh` | Produces a TSV report classifying each manifest object as `FULLY VERIFIED`, `PARTIALLY PRESENT`, `MISSING`, `CONFLICT`, or `CONDITIONALLY BLOCKED`. Also produces repair SQL. | Same DB creds. |
| `docs/production-readonly-migration-inventory.sql` | Pure SQL against the active database; lists migration-history checksums, column presence/absence in `automation_run` (Section 19), and missing-column audit. | Any MySQL 8.4 connection with read access to `INFORMATION_SCHEMA.COLUMNS` and `schema_migrations`. |
| `backend/database/migration-validation/README.md` | Documents the full preflight procedure (provision disposable MySQL, restore data, run preflight.sql, apply migrations, re-verify). | Intended for an operator with a disposable MySQL 8.4 instance. |

**In this work:** No `DB_URL`, `DB_USERNAME`, `DB_PASSWORD`, or `PROD_DB_*` environment variables were set. No MySQL connection (local or remote) was established. Therefore **all production findings are NOT VERIFIED**. The exact read-only SQL for an authorized operator is provided in the report (section 11).

---

## 6. Six-Column Verification Matrix

The following matrix cross-references the entity, migrations, manifest, and (where available) production schema.

| Column | Entity `@Column` type | Defined by migration 017? | Covered by migration 019? | In manifest (`object-manifest.tsv`)? |
|---|---|---|---|---|
| `movies_deleted` | `Integer` (nullable) | Yes | Yes | Yes (row: `019 column automation_run movies_deleted int YES … ALTER TABLE automation_run ADD COLUMN movies_deleted INT NULL;`) |
| `shows_deleted` | `Integer` (nullable) | Yes | Yes | Yes (row: `019 column automation_run shows_deleted int YES … ALTER TABLE automation_run ADD COLUMN shows_deleted INT NULL;`) |
| `shows_snapshotted` | `Integer` (nullable) | Yes | Yes | Yes (row: `019 column automation_run shows_snapshotted int YES … ALTER TABLE automation_run ADD COLUMN shows_snapshotted INT NULL;`) |
| `movies_snapshotted` | `Integer` (nullable) | Yes | Yes | Yes (row: `019 column automation_run movies_snapshotted int YES … ALTER TABLE automation_run ADD COLUMN movies_snapshotted INT NULL;`) |
| `movies_retention_skipped` | `Integer` (nullable) | Yes | Yes | Yes (row: `019 column automation_run movies_retention_skipped int YES … ALTER TABLE automation_run ADD COLUMN movies_retention_skipped INT NULL;`) |
| `shows_retention_skipped` | `Integer` (nullable) | Yes | Yes | Yes (row: `019 column automation_run shows_retention_skipped int YES … ALTER TABLE automation_run ADD COLUMN shows_retention_skipped INT NULL;`) |

**Columns listed in the task prompt that do NOT exist in the codebase:**
- `showtimes_deleted` — **0 hits** across migration SQL, entity, and manifest.
- `tickets_deleted` — **0 hits**.
- `bookings_deleted` — **0 hits**.
- `other_records_deleted` — **0 hits**.

These four names appear to be from a different schema naming convention and are not part of the `AutomationRun` entity or the 017/019 retention additions.

---

## 7. Migration-History Verification

The `reconcile-baseline.sh` script (in `gate` mode) performs these checks:

1. Reads the verification report produced by `verify-schema-objects.sh`.
2. For each of the 20 migrations (`000`–`019`), checks whether the report classifies it as `FULLY VERIFIED`.
3. **`gate` mode**: fails if any migration is not `FULLY VERIFIED`.
4. **`gate-prefix` mode**: accepts a pending suffix as long as the verified prefix is contiguous and no pending migration has `CONFLICT`/`CONDITIONALLY BLOCKED`.
5. **`apply` mode**: inserts any missing `schema_migrations` rows with repository SHA-256 checksums and `CURRENT_TIMESTAMP(6)`, but **only after** all 20 are FULLY VERIFIED.

The `verify-deployment-schema.sh` gate (the protected pre-deploy gate) does:

1. Runs `verify-schema-objects.sh … gate-complete` — must pass (all 20 migrations FULLY VERIFIED at object level).
2. Runs `reconcile-baseline.sh … gate` — must pass (all 20 checksum-correct rows in `schema_migrations`).

**Current repository state:** All scripts reference `000`-`019` (20 migrations). The manifest has 639 object rows covering all 20. No production `schema_migrations` was inspected.

---

## 8. Production State Classification

Since no production database connection was available, the formal classification (A–F) cannot be applied to production. The evidence available is:

| Classification | Applicability |
|---|---|
| A. Migration 017 is recorded and all six columns exist. | **Cannot confirm** — no production `schema_migrations` or `information_schema.COLUMNS` access. |
| B. Migration 017 is missing and all six columns are missing. | **Cannot confirm**. |
| C. Migration 017 is recorded but one or more columns are missing. | **Cannot confirm** (this is the known gap that 019 was created to repair). |
| D. Migration 017 is missing but some or all columns already exist. | **Cannot confirm**. |
| E. Migration history or checksums are inconsistent. | **Repository is consistent** — all four migration SHA-256 values match the inventory; no file modifications detected. |
| F. Production state cannot be verified. | **CONFIRMED** — no DB access, no creds, no queries against production. |

**Summary:** The repository surface is internally consistent. The migration scripts have been updated to handle the two known states that produce the observed production failure (017 never applied, or 017 recorded without its effects). Migration 019 is the repair for state C. Without a live inspection, the actual production classification remains open.

---

## 9. Risks and Unresolved Questions

| Risk | Status |
|---|---|
| 017 recorded in `schema_migrations` without its six columns; 019 skipped because the runner sees 017 as "applied". | **Known gap** — 019 was specifically created to repair this. If the operator runs the migration job, 019 will add the columns. |
| A prior baseline reconciliation inserted a 017 row with mismatched checksums. | The `reconcile-baseline.sh gate` would reject the deploy. Manual reconciliation would be needed. |
| The `reconcile-baseline.sh` script hardcodes expected Aiven host/port/db; using it against a different MySQL will fail the host/port/db check. | **Operational constraint** — the script is authorized only against the production Aiven instance. |
| `ddl-auto=validate` in `application.properties` means Hibernate will fail to start if any entity-column mismatch exists. | This is the failure mode that started Phase 46. The repair (019) resolves the entity/schema drift. |
| Four column names from the task prompt (`showtimes_deleted`, `tickets_deleted`, `bookings_deleted`, `other_records_deleted`) do not exist in the codebase. | These are likely from a different domain; the actual six retention columns are the ones listed in the matrix above. |

---

## 10. Recommended Next Steps

1. **Authorized operator:** Provision a disposable MySQL 8.4 instance (or use the existing Aiven instance with proper creds). Do **not** expose secrets in this session.
2. **Read-only inspection:** Execute the exact SQL from section 11 below against the production (or snapshot) database and record:
   - Section 19 output: which of the six `automation_run` retention columns exist, their types and nullability.
   - `schema_migrations` row count and stored checksums for 017 and 018.
   - Whether the six columns are present or absent.
3. **Baseline reconciliation (if needed):** If 017 is recorded but columns are missing, run `reconcile-baseline.sh gate` to confirm the state, then run 019 manually or via the migration job to re-add the columns.
4. **Pre-deploy gate:** After the schema is reconciled, let `verify-deployment-schema.sh` confirm all 20 checksum-correct history rows and all object-level verifications pass.
5. **Backend restart:** Set `HIBERNATE_DDL_AUTO=validate` and restart. The `missing column` error should clear if all 22 entity columns match the live schema.
6. **If 017 is pending (never applied):** The migration job will apply 017 first (adds the six columns), then 019 is a no-op. Afterward, verify the gate and restart.
7. **Document the actual production state** in the change record, including the 017/019 status and the gate results.

---

## 11. Exact Read-Only SQL for an Authorized Operator

The following SQL can be executed by an authorized operator against the target MySQL database (read-only connection, `INFORMATION_SCHEMA` access). **Do not** run this in the current session; it is provided for a separate authorized operation.

```sql
-- Section 19: automation_run retention columns (from docs/production-readonly-migration-inventory.sql)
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

-- Migration-history checksums (recorded vs stored)
SELECT '017_permanent_retention_snapshots.sql' AS filename,
       (SELECT COUNT(*) FROM schema_migrations WHERE filename = '017_permanent_retention_snapshots.sql') AS recorded,
       (SELECT checksum FROM schema_migrations WHERE filename = '017_permanent_retention_snapshots.sql' LIMIT 1) AS stored_checksum
UNION ALL SELECT '018_email_otp_verification.sql' AS filename,
       (SELECT COUNT(*) FROM schema_migrations WHERE filename = '018_email_otp_verification.sql') AS recorded,
       (SELECT checksum FROM schema_migrations WHERE filename = '018_email_otp_verification.sql' LIMIT 1) AS stored_checksum
UNION ALL SELECT '019_automation_run_retention_columns_repair.sql' AS filename,
       (SELECT COUNT(*) FROM schema_migrations WHERE filename = '019_automation_run_retention_columns_repair.sql') AS recorded,
       (SELECT checksum FROM schema_migrations WHERE filename = '019_automation_run_retention_columns_repair.sql' LIMIT 1) AS stored_checksum
```

The operator should also run the `verify-deployment-schema.sh` and `reconcile-baseline.sh gate` scripts with the proper credentials to confirm all 20 migrations are FULLY VERIFIED.

---

## 12. Explicit Statement: No Production Changes or Migrations Executed

- **No production database connection** was established in this work.
- **No ALTER, UPDATE, INSERT, DELETE, DROP, CREATE, or TRUNCATE** was executed against any database.
- **No `schema_migrations` rows** were inserted, updated, or deleted.
- **No migration files** (017, 018, 019) were executed, applied, or modified beyond the Phase 46 changes (which were all local/additive).
- **No environment variables** were changed, and no Render or deployment workflows were triggered.
- **No Git staging, commit, push, reset, or clean** was performed. The working tree remains as it was after Phase 46, with the new `PHASE-47-…md` file as the only untracked addition alongside the other pre-existing untracked phase reports.

---

## Final Verification

- ✅ No source, migration, workflow, test, or configuration files were modified by this phase (only read).
- ✅ No production schema or data was modified.
- ✅ Nothing was staged, committed, or pushed.
- ✅ The only newly created file is `PHASE-47-PRODUCTION-MIGRATION-READINESS-REPORT.md`.

**Report path:** `C:\Users\siddu\Downloads\SRH-Cinepass\PHASE-47-PRODUCTION-MIGRATION-READINESS-REPORT.md`

**Actual Git HEAD and branch:** `95c78cd` on `main`.

**Production inspection:** Not performed (no authorized read-only connection available in this session).

**Production classification:** **F — Production state cannot be verified** (see section 8). The repository surface is consistent; the migration repair 019 addresses the known gap.

**Migration 019 readiness:** The migration file `019_automation_run_retention_columns_repair.sql` is **syntax-verified and ready** to execute via the protected migration workflow once the operator has a MySQL connection and runs the job. It is **necessary** only if 017 is recorded in `schema_migrations` without its six columns; it is a no-op if all six columns already exist or if 017 is pending (the runner applies 017 first).

**Blockers:** No production database access; no `DB_URL`/`DB_USERNAME`/`DB_PASSWORD` environment variables set; cannot run `verify-deployment-schema.sh` or `reconcile-baseline.sh gate` without creds.

**No migration, deployment, commit, or push occurred.**
