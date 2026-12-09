# PHASE 46 — AUTOMATION_RUN SCHEMA REPAIR REPORT

**Date:** 2026-12-09
**Repository:** `C:\Users\siddu\Downloads\SRH-Cinepass`
**Branch:** `main` (HEAD `95c78cd`, `fix(auth): handle public OTP requests and Docker MySQL client`)
**Scope:** reconcile the `AutomationRun` entity with the migration inventory after the
Render startup failure `missing column [movies_deleted] in table [automation_run]`.

> **Verification labels used in this report**
>
> - **[Verified — repo]** checked directly against current files, `git diff`, `git status`
>   and `git log` in this working tree.
> - **[Verified — test evidence]** produced by the test run recorded in
>   `backend/target/surefire-reports` and the shell-test logs from this work.
> - **[Execution record]** asserted from the recorded commands executed during this work.
>   Absence of an action cannot be proven from repository state alone; it is stated as a
>   record of what was run.
> - **[Not verified]** production state, deployment logs or external systems. No production
>   access was used, so these remain open hypotheses, not findings.

---

## 1. Original Render error

The backend startup failed with:

```
Schema validation: missing column [movies_deleted] in table [automation_run]
```

The application runs with:

```properties
spring.jpa.hibernate.ddl-auto=${HIBERNATE_DDL_AUTO:validate}
```

**[Verified — repo]** `backend/src/main/resources/application.properties` still contains the
`validate` default. Hibernate therefore fails closed when the live `automation_run` table is
missing a column the entity maps. That behaviour is intentional and was not changed.

The error names `movies_deleted`, one of six permanent-retention audit counters. It is not a
generic migration failure; it means the running schema is older than the entity.

---

## 2. Root cause

The entity and the SQL migration inventory agree with each other
(see section 3), so the failure is a schema/history inconsistency in the target
database, not a missing entity definition. Two states produce exactly this error:

1. **Migration 017 was never applied.**
   The database is still at 016, or the pending suffix 017-019 has not run, so
   `automation_run` lacks all six retention counters. The backend was started before the
   manual migration job completed, or on a deploy path that did not run the current
   pre-deploy gate.

2. **Migration 017 is recorded in `schema_migrations` without its effects.**
   A partial application or a baseline reconciliation inserted the
   `017_permanent_retention_snapshots.sql` row even though one or more of the six columns
   are absent. `run-migrations.sh` treats a recorded filename as applied, so it would skip
   017 on every later run unless the columns are re-ensured.

**[Not verified]** Which of these is true in production. No production connection was made
and `schema_migrations` / `information_schema` were not read. This report does **not** assert
any production schema finding. Both states are consistent with the observed error; the
read-only inventory in section 13 distinguishes them.

The read-only object gate (`verify-schema-objects.sh`) does check `automation_run` columns
**[Verified — repo]**, so a deploy that actually executed the current gate on the affected
schema would have been blocked. That points at state 1 or at a bypassed/older deploy path
rather than at a gate that silently ignored the column.

---

## 3. Entity-to-migration comparison

**[Verified — repo]** `AutomationRun` (`backend/src/main/java/com/srh/cinepass/entity/AutomationRun.java`)
maps 22 columns: one `@Id id` plus 21 `@Column` fields. The 16 base columns are created by
migration 004; the six retention counters were added by migration 017 in retention commit
`a4a88de` (`feat: implement permanent movie and show retention with booking history
preservation`). The new repair migration 019 re-ensures the same six columns.

| Entity field | Column | SQL shape | Defined by |
|---|---|---|---|
| `id` | `id` | `BIGINT AUTO_INCREMENT` PK | 004 |
| `triggerType` | `trigger_type` | `VARCHAR(20) NOT NULL` | 004 |
| `startedAt` | `started_at` | `DATETIME(6) NOT NULL` | 004 |
| `finishedAt` | `finished_at` | `DATETIME(6) NULL` | 004 |
| `outcome` | `outcome` | `VARCHAR(20) NOT NULL` | 004 |
| `pagesProcessed` | `pages_processed` | `INT NULL` | 004 |
| `moviesDiscovered` | `movies_discovered` | `INT NULL` | 004 |
| `moviesInserted` | `movies_inserted` | `INT NULL` | 004 |
| `moviesUpdated` | `movies_updated` | `INT NULL` | 004 |
| `moviesSkipped` | `movies_skipped` | `INT NULL` | 004 |
| `moviesArchived` | `movies_archived` | `INT NULL` | 004 |
| `moviesProtected` | `movies_protected` | `INT NULL` | 004 |
| `showsCreated` | `shows_created` | `INT NULL` | 004 |
| `showsSkipped` | `shows_skipped` | `INT NULL` | 004 |
| `showsFailed` | `shows_failed` | `INT NULL` | 004 |
| `message` | `message` | `VARCHAR(1000) NULL` | 004 |
| `showsSnapshotted` | `shows_snapshotted` | `INT NULL` | 017, re-ensured by 019 |
| `showsDeleted` | `shows_deleted` | `INT NULL` | 017, re-ensured by 019 |
| `showsRetentionSkipped` | `shows_retention_skipped` | `INT NULL` | 017, re-ensured by 019 |
| `moviesSnapshotted` | `movies_snapshotted` | `INT NULL` | 017, re-ensured by 019 |
| `moviesDeleted` | `movies_deleted` | `INT NULL` | 017, re-ensured by 019 |
| `moviesRetentionSkipped` | `movies_retention_skipped` | `INT NULL` | 017, re-ensured by 019 |

`004_movie_lifecycle_and_automation.sql` creates `automation_run` with exactly those 16
columns (table + primary key, `ENGINE=InnoDB DEFAULT CHARSET=utf8mb4`).
`017_permanent_retention_snapshots.sql` contains six guarded `ALTER TABLE automation_run
ADD COLUMN <counter> INT NULL` blocks **[Verified — repo]**.

No other `AutomationRun` column is absent from the migration inventory.

The working-tree diff of `AutomationRun.java` is limited to the pre-existing
`TRIGGER_BACKFILL` constant; the six retention `@Column` mappings are already in HEAD
`95c78cd` **[Verified — repo]**.

---

## 4. Repair migration 019

New file **[Verified — repo]**:

`backend/database/migrations/019_automation_run_retention_columns_repair.sql`

- **SHA-256:** `d55f823436450de236dbadcd2dcdd2c7ee21367047852fe213a9a2df7af2d382`
- 128 lines, six independent blocks, one per counter.
- Forward-only and additive. Sets `@dbname = DATABASE()`, then for each column:
  1. `SET @columnname = '<counter>';`
  2. builds a prepared statement with `SELECT IF((SELECT COUNT(*) FROM
     INFORMATION_SCHEMA.COLUMNS WHERE TABLE_SCHEMA = @dbname AND TABLE_NAME =
     'automation_run' AND COLUMN_NAME = @columnname) > 0, 'SELECT 1',
     'ALTER TABLE automation_run ADD COLUMN <counter> INT NULL')`;
  3. `PREPARE` / `EXECUTE` / `DEALLOCATE PREPARE`.
- Columns covered: `shows_snapshotted`, `shows_deleted`, `shows_retention_skipped`,
  `movies_snapshotted`, `movies_deleted`, `movies_retention_skipped`.
- Existing rows are preserved. `INT NULL` is the safe default: historical automation rows
  read back as `NULL`, matching the entity's nullable `Integer` fields and the manifest's
  `int / YES / no default` shape.
- No `DROP`, `DELETE`, `UPDATE`, `TRUNCATE`, rename, data backfill or
  `FOREIGN_KEY_CHECKS` change.
- Does not use `ADD COLUMN IF NOT EXISTS`; it uses the same `INFORMATION_SCHEMA` +
  `PREPARE` pattern as migration 017, which is MySQL 8.4 compatible.
- Ordering: applies after 018 by filename. If 017 is pending, the runner applies 017 first
  and 019 becomes a no-op. If 017 is recorded but ineffective, 019 repairs the six columns
  without editing 017.

---

## 5. Migration manifest, inventory, reconciliation scripts and gates

All of the following are **[Verified — repo]** against the working tree.

### 5.1 Object manifest

`backend/database/migration-validation/object-manifest.tsv`

- Six new rows were appended, for example:

  ```
  019	column	automation_run	shows_snapshotted	int	YES	-	-	-	ALTER TABLE automation_run ADD COLUMN shows_snapshotted INT NULL;
  ```

  (same shape for `shows_deleted`, `shows_retention_skipped`, `movies_snapshotted`,
  `movies_deleted`, `movies_retention_skipped`).
- File now has 640 lines: one header plus **639 object rows**. The 019 rows use the same
  `int / YES` shape as the 017 and 004 `automation_run` column rows.

### 5.2 Reconciliation and verification scripts

- `backend/scripts/reconcile-baseline.sh`
  - `MIGRATIONS=(000 … 018 019)` — 20 entries.
  - `apply` refuses unless **all 20** migrations are FULLY VERIFIED.
- `backend/scripts/verify-deployment-schema.sh`
  - Pre-deploy gate message: `verifying all 20 baseline checksums (read-only)`.
  - Requires all **20** `schema_migrations` rows to match repository checksums.
- `backend/scripts/verify-schema-objects.sh`
  - Per-migration report loop: `for mig in 000 … 018 019`.
  - `gate-complete` therefore evaluates the 019 columns, so a missing repair column cannot
    be silently omitted.

### 5.3 Read-only inventory SQL

`docs/production-readonly-migration-inventory.sql` now contains:

- repository checksums for 017/018/019 in the header comment;
- `UNION ALL` history rows for `017_permanent_retention_snapshots.sql`,
  `018_email_otp_verification.sql` and
  `019_automation_run_retention_columns_repair.sql` (recorded count + stored checksum);
- **Section 19** — a read-only query that lists the six `automation_run` retention columns
  from `INFORMATION_SCHEMA.COLUMNS`, followed by a query that returns any of the six that are
  missing.

Repository checksums recorded there **[Verified — SHA-256]**:

| Migration | SHA-256 |
|---|---|
| 017 | `7f030d6b95cfb9caef550f0d4d5d29c0cf8ed1ec8ae25c2294bb48dc8d7cbf37` |
| 018 | `c8885d82c0dea6b2d5cf2a4a08d34298a27161e44157198ca72659b3204cdc74` |
| 019 | `d55f823436450de236dbadcd2dcdd2c7ee21367047852fe213a9a2df7af2d382` |

---

## 6. Workflow and documentation updates

**[Verified — repo]** changed lines:

- `.github/workflows/production-database-migrations.yml`
  - repository migration files `000-019`;
  - pending suffix example `019`;
  - non-circular gate wording: all 20 verified before 019 can be applied;
  - post-apply requirement: all 20 checksum-correct rows;
  - completion message: `Migration job finished and all 20 migrations verified.`
- `.github/workflows/production-schema-repair.yml`
  - baseline comments updated from 19 to 20 fully verified migrations.
- `docs/production-database-migrations.md`
  - run-flow line now says it reuses migrations `000-019` unchanged;
  - pending suffix example 019;
  - gates require all 20 migrations.
- `backend/database/migration-validation/README.md`
  - all-20 counts, `000-019` apply range, 20 `schema_migrations` rows.
- `docs/production-readonly-migration-inventory.sql`
  - described in section 5.3.

---

## 7. Tests added and updated

All test files are **[Verified — repo]**.

### 7.1 New Java tests

`backend/src/test/java/com/srh/cinepass/AutomationRunSchemaTests.java` — 5 tests:

1. entity maps `automation_run`;
2. every `@Column` on `AutomationRun` appears in at least one migration file;
3. the six retention fields stay nullable `Integer` and appear in both 019 and the manifest
   with `int / YES`;
4. 019 is additive/idempotent and contains no destructive statement;
5. production JPA mode remains `validate`.

`backend/src/test/java/com/srh/cinepass/AutomationRunPersistenceTests.java` — 2 tests:

1. pre-existing automation rows keep `NULL` retention counters;
2. a backfill run round-trips all six counters and is queryable by trigger type.

### 7.2 Updated Java tests

- `Phase30FMigrationInventoryTests` — 019 is the last ordered migration and is
  additive/idempotent (dedicated test added).
- `Phase33AInfrastructureTests` — exact migration list ends at 019 and 019 carries all six
  `ADD COLUMN` statements.

### 7.3 Updated shell tests

- `backend/scripts/tests/test-schema-reconciliation.sh` — expects 20 migrations, treats
  017/018/019 as the pending prefix, and checks 019 in the manifest.
- `backend/scripts/tests/test-workflow-dispatch.sh` — labels updated to 20.

---

## 8. Test results

### 8.1 Full backend suite

**[Verified — test evidence]**

- 52 test classes, **394 tests, 0 failures, 0 errors, 7 skipped**.
- Aggregated from `backend/target/surefire-reports/*.txt`; newest report timestamp
  `2026-12-09 16:23:03`.
- The foreground `mvn -q test` run printed `SUITE_EXIT=0`. The earlier background run was
  cut off before Maven printed its summary, which is why the suite was re-run; the
  aggregated 52 reports from that run also showed no failures.
- The migration-runner runtime tests require bash. They were executed with
  `CINEPASS_BASH` pointing at Git Bash; without it they are skipped. This is a host
  configuration requirement, not a schema problem.

### 8.2 Targeted classes

**[Verified — test evidence]** from the same surefire reports:

| Test class | Tests | Result |
|---|---|---|
| `AutomationRunSchemaTests` | 5 | 0 failures / 0 errors |
| `AutomationRunPersistenceTests` | 2 | 0 failures / 0 errors |
| `Phase30FMigrationInventoryTests` | 5 | 0 failures / 0 errors |
| `Phase33AInfrastructureTests` | 5 | 0 failures / 0 errors |
| `RetentionBackfillServiceTests` | 9 | 0 failures / 0 errors |
| **Targeted total** | **26** | **0 failed** |
| `Phase33AMigrationRunnerRuntimeTests` (with Git Bash) | 4 | 0 failures / 0 errors |

### 8.3 Shell suites

**[Verified — test evidence]** re-run for this report; each log ends with its TOTAL line:

| Suite | Result |
|---|---|
| `backend/scripts/tests/test-schema-reconciliation.sh` | **133 passed, 0 failed** |
| `backend/scripts/tests/test-workflow-dispatch.sh` | **72 passed, 0 failed** |
| `backend/scripts/tests/test-production-db-checks.sh` | **88 passed, 0 failed** |

The production-db-checks suite uses a fake `mysql` client and fixture outputs; it does not
contact a real database.

### 8.4 What the tests do and do not prove

- They prove the entity, migrations, manifest and gates agree, and that retention counters
  round-trip in H2.
- They do **not** execute the MySQL migrations. Test configuration uses H2 with
  `ddl-auto=create-drop`, so migration SQL is validated statically, not by applying it to
  MySQL.
- Migration 019 was not applied to any database (section 11), so its live DDL behaviour is
  **[Not verified]** until an operator runs it on a disposable MySQL 8.4 instance or the
  protected migration job.

---

## 9. `git diff --check`

**[Verified — repo]** `git diff --check` reports whitespace findings confined to one file:

- File flagged: `backend/src/main/resources/application.properties`
- 227 flagged lines, all `trailing whitespace`.
- No Phase 46 file is flagged.
- The new untracked files (`019_…sql`, the two new test classes) were scanned separately for
  trailing spaces/tabs: **none found**.
- `git diff --check` for the Phase 46 paths (`backend/database/migration-validation`,
  `backend/scripts`, the two docs, `.github/workflows`, the two updated Java tests) produced
  no findings.
- Git also prints benign `LF will be replaced by CRLF` notices on several files; these are
  line-ending normalization warnings, not content errors.

`application.properties` is part of the unrelated, pre-existing Brevo/OTP working-tree work.
Phase 46 did not touch it. Its trailing-whitespace findings therefore pre-date this phase
and were deliberately left alone rather than "fixed" and mixed into this change.

---

## 10. Migrations 017 and 018 were not modified

**[Verified — repo]**

- `git status --short -- backend/database/migrations/017_permanent_retention_snapshots.sql
  backend/database/migrations/018_email_otp_verification.sql` returns nothing.
- `git diff --stat` for both paths is empty (0 lines each).
- The files are unchanged from HEAD and their content matches the checksums in section 5.3.
- Migration 019 is the only new migration file; it is untracked.

---

## 11. Migration 019 was not executed

**[Execution record]** No migration runner, `mysql` client, JDBC migration, SQL console or
database connection was invoked against any environment during this work. Consequently:

- 019 was **not applied** to production, staging, local MySQL or H2.
- No `schema_migrations` row was inserted anywhere.
- No DDL/DML was executed.

**[Not verified by repository state]** Repository contents cannot prove that no external
process ran 019; this is asserted from the execution record above. There is no local database
artifact that would indicate it ran.

---

## 12. No production connection, DDL, deployment, commit or push

**[Verified — repo]**

- `git rev-parse HEAD` = `95c78cd`; the working tree is still on `main` at the same commit.
- `git diff --cached --name-only` is empty — nothing is staged.
- No commit was created; `PHASE-46-…md` and the new tests/migration remain untracked.

**[Execution record]** During this work:

- no Aiven or other production database connection was opened;
- no `ALTER`/DDL/DML or migration was executed;
- no Render/Vercel deployment, restart, environment-variable change or workflow dispatch
  was performed;
- no `git add`, `commit`, `push`, `reset`, `stash` or `clean` was run.

The unrelated working-tree changes (retention services, Brevo OTP, client automation page)
and all untracked phase reports/files were preserved untouched.

---

## 13. Safe production reconciliation instructions (operator)

These steps were **not** executed here. They are written to avoid guessing at production
state and to avoid fabricating migration history.

### Step 0 — establish identity and a backup

1. Confirm the migration job's `MIGRATION_DB_URL` / user targets the **same** database as the
   web service `DB_URL`. Compare host/port/database metadata only; never print secrets.
2. Confirm the Aiven backup / point-in-time recovery window before any DDL.

### Step 1 — read-only discovery (no writes)

Run `docs/production-readonly-migration-inventory.sql` with the authorized read-only account
and record:

- Section 1: count and stored checksum for `016_show_retention_index.sql`,
  `017_permanent_retention_snapshots.sql`, `018_email_otp_verification.sql`,
  `019_automation_run_retention_columns_repair.sql`.
- Section 19: the six `automation_run` retention columns and the missing-column list.

Interpretation:

| Observed | Meaning | Next action |
|---|---|---|
| 017 absent, six columns absent | State 1: pending suffix | Proceed to Step 2 |
| 017 present, six columns absent | State 2: recorded but ineffective | Proceed to Step 2; 019 is the repair |
| 017 present, six columns present | Schema already has the effects | 019 will be a no-op; verify checksums and deploy |
| 017 present, checksum mismatch | History conflict | Stop; do not "fix" by rewriting files or inserting rows |

### Step 2 — apply pending migrations in order

Run the manual migration job (`render-migration.yaml`) or the protected
`production-database-migrations` workflow:

- The runner applies pending migrations in filename order. If 017 is pending it runs first,
  then 018, then 019 (which is a no-op when 017 succeeded).
- If 017 is recorded but ineffective, the runner skips 017 and 019 adds the six columns.
- Expected log ending: `All migrations applied successfully`.
- Expected post-state: exactly one checksum-correct `schema_migrations` row for each of
  `000`-`019` (20 rows).

Do **not**:

- edit 017 or 018 or their recorded checksums;
- manually insert a `schema_migrations` row for a migration whose objects are not present;
- run the repair workflow's `baseline`/`apply` modes before object-level verification is
  FULLY VERIFIED.

**Known gate edge case:** if 017 is recorded but partial while 018 is fully present,
`reconcile-baseline.sh gate-prefix` can reject the report because the "applied prefix" is not
fully verified while a later migration is. This is a reporting inconsistency, not a reason
to delete history. In that case, let 019 repair the columns via the migration job, then
re-verify object-level completeness and only afterwards reconcile the baseline truthfully.

### Step 3 — verify the gate

- Re-run the read-only inventory: all six retention columns present; 20 history rows with
  matching checksums.
- Let the Render pre-deploy gate run:
  `backend/scripts/verify-deployment-schema.sh` (20 checksums) and the object gate
  `gate-complete` (includes the 019 columns).
- Both must pass before the backend starts.

### Step 4 — deploy and verify the application

1. Deploy/restart the backend with `HIBERNATE_DDL_AUTO=validate`.
2. Confirm the Render log no longer contains
   `missing column [movies_deleted] in table [automation_run]`.
3. Confirm `/health` and `/api/health/ready` respond.
4. Confirm `/api/admin/automation` and the retention backfill status endpoint read audit rows.
5. If any step fails, stop and investigate; do not switch `ddl-auto` to `update` and do not
   hand-edit production tables outside the migration process.

### Step 5 — record the outcome

Record the actual migration-job log ID, the 20 observed `schema_migrations` checksums, and
the `/health` result in the production change record. Mark any deviation from the expected
state explicitly.

---

## 14. Phase 46 file inventory

**[Verified — repo]**

New files:

- `backend/database/migrations/019_automation_run_retention_columns_repair.sql`
- `backend/src/test/java/com/srh/cinepass/AutomationRunSchemaTests.java`
- `backend/src/test/java/com/srh/cinepass/AutomationRunPersistenceTests.java`
- `PHASE-46-AUTOMATION-RUN-SCHEMA-REPAIR-REPORT.md` (this report)

Modified files:

- `backend/database/migration-validation/object-manifest.tsv`
- `backend/database/migration-validation/README.md`
- `backend/scripts/reconcile-baseline.sh`
- `backend/scripts/verify-deployment-schema.sh`
- `backend/scripts/verify-schema-objects.sh`
- `backend/scripts/tests/test-schema-reconciliation.sh`
- `backend/scripts/tests/test-workflow-dispatch.sh`
- `backend/src/test/java/com/srh/cinepass/Phase30FMigrationInventoryTests.java`
- `backend/src/test/java/com/srh/cinepass/Phase33AInfrastructureTests.java`
- `docs/production-database-migrations.md`
- `docs/production-readonly-migration-inventory.sql`
- `.github/workflows/production-database-migrations.yml`
- `.github/workflows/production-schema-repair.yml`

Unrelated working-tree changes preserved and **not** modified by Phase 46: retention entity/
repository/service changes (including the `TRIGGER_BACKFILL` constant), `MovieRepository`,
`ShowRepository`, `MovieRetentionWriter`, the client automation page and its test,
`application.properties`, `.env.example`, the Brevo OTP files, and all untracked phase
reports/logs.

---

## 15. Evidence appendix

Commands used to verify this report:

| Evidence | Command / source |
|---|---|
| Branch and HEAD | `git rev-parse --abbrev-ref HEAD`, `git rev-parse --short HEAD` |
| Staged state | `git diff --cached --name-only` (empty) |
| Working tree | `git status --short` |
| 017/018 unchanged | `git status --short -- <paths>`, `git diff --stat -- <paths>` (empty) |
| Entity mappings | `Select-String -Path …/AutomationRun.java -Pattern '@Column'` |
| 004/017 column shape | migration file reads |
| 019 integrity | `sha256sum`, file read, `AutomationRunSchemaTests`, `Phase33AInfrastructureTests` |
| Manifest | `object-manifest.tsv` row count (640 lines / 639 objects), `019` rows |
| Scripts and gates | `reconcile-baseline.sh`, `verify-deployment-schema.sh`, `verify-schema-objects.sh` |
| Inventory SQL | `docs/production-readonly-migration-inventory.sql` header/rows/Section 19 |
| Backend results | `backend/target/surefire-reports/*.txt` aggregated (52 classes, 394/0/0/7) |
| Shell results | fresh runs of the three suites, each ending in its TOTAL line (133/72/88) |
| Whitespace | `git diff --check`, plus a trailing-space scan of untracked Phase 46 files |

**Overall status:** local, additive repair prepared and tested. Nothing was applied to any
database and nothing was committed or pushed.
