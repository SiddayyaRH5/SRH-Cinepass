-- ============================================================
-- SRH CinePass Phase 46 - automation_run retention column repair
--
-- The permanent-retention audit counters below were first introduced
-- by migration 017. This migration is a forward-only, idempotent
-- repair for environments where 017 is recorded in schema_migrations
-- but its effects are not present (a partial/fabricated baseline), or
-- where a backend was started before 017 had been applied.
--
-- It is deliberately limited to the six nullable audit counters that
-- the AutomationRun entity maps. It never drops, renames, truncates
-- or deletes anything, and it never touches existing rows: each new
-- column is NULL-able with the safe NULL default that matches the
-- entity's Integer fields and the shape declared by migration 017.
--
-- Every block checks INFORMATION_SCHEMA.COLUMNS first, so re-running
-- the migration is a no-op and existing data is preserved.
-- ============================================================

SET @dbname = DATABASE();

-- ------------------------------------------------------------
-- shows_snapshotted
-- ------------------------------------------------------------
SET @columnname = 'shows_snapshotted';
SET @prepared_statement = (
    SELECT IF(
        (SELECT COUNT(*) FROM INFORMATION_SCHEMA.COLUMNS
         WHERE TABLE_SCHEMA = @dbname
           AND TABLE_NAME = 'automation_run'
           AND COLUMN_NAME = @columnname) > 0,
        'SELECT 1',
        'ALTER TABLE automation_run ADD COLUMN shows_snapshotted INT NULL'
    )
);
PREPARE repair_run FROM @prepared_statement;
EXECUTE repair_run;
DEALLOCATE PREPARE repair_run;

-- ------------------------------------------------------------
-- shows_deleted
-- ------------------------------------------------------------
SET @columnname = 'shows_deleted';
SET @prepared_statement = (
    SELECT IF(
        (SELECT COUNT(*) FROM INFORMATION_SCHEMA.COLUMNS
         WHERE TABLE_SCHEMA = @dbname
           AND TABLE_NAME = 'automation_run'
           AND COLUMN_NAME = @columnname) > 0,
        'SELECT 1',
        'ALTER TABLE automation_run ADD COLUMN shows_deleted INT NULL'
    )
);
PREPARE repair_run FROM @prepared_statement;
EXECUTE repair_run;
DEALLOCATE PREPARE repair_run;

-- ------------------------------------------------------------
-- shows_retention_skipped
-- ------------------------------------------------------------
SET @columnname = 'shows_retention_skipped';
SET @prepared_statement = (
    SELECT IF(
        (SELECT COUNT(*) FROM INFORMATION_SCHEMA.COLUMNS
         WHERE TABLE_SCHEMA = @dbname
           AND TABLE_NAME = 'automation_run'
           AND COLUMN_NAME = @columnname) > 0,
        'SELECT 1',
        'ALTER TABLE automation_run ADD COLUMN shows_retention_skipped INT NULL'
    )
);
PREPARE repair_run FROM @prepared_statement;
EXECUTE repair_run;
DEALLOCATE PREPARE repair_run;

-- ------------------------------------------------------------
-- movies_snapshotted
-- ------------------------------------------------------------
SET @columnname = 'movies_snapshotted';
SET @prepared_statement = (
    SELECT IF(
        (SELECT COUNT(*) FROM INFORMATION_SCHEMA.COLUMNS
         WHERE TABLE_SCHEMA = @dbname
           AND TABLE_NAME = 'automation_run'
           AND COLUMN_NAME = @columnname) > 0,
        'SELECT 1',
        'ALTER TABLE automation_run ADD COLUMN movies_snapshotted INT NULL'
    )
);
PREPARE repair_run FROM @prepared_statement;
EXECUTE repair_run;
DEALLOCATE PREPARE repair_run;

-- ------------------------------------------------------------
-- movies_deleted
-- ------------------------------------------------------------
SET @columnname = 'movies_deleted';
SET @prepared_statement = (
    SELECT IF(
        (SELECT COUNT(*) FROM INFORMATION_SCHEMA.COLUMNS
         WHERE TABLE_SCHEMA = @dbname
           AND TABLE_NAME = 'automation_run'
           AND COLUMN_NAME = @columnname) > 0,
        'SELECT 1',
        'ALTER TABLE automation_run ADD COLUMN movies_deleted INT NULL'
    )
);
PREPARE repair_run FROM @prepared_statement;
EXECUTE repair_run;
DEALLOCATE PREPARE repair_run;

-- ------------------------------------------------------------
-- movies_retention_skipped
-- ------------------------------------------------------------
SET @columnname = 'movies_retention_skipped';
SET @prepared_statement = (
    SELECT IF(
        (SELECT COUNT(*) FROM INFORMATION_SCHEMA.COLUMNS
         WHERE TABLE_SCHEMA = @dbname
           AND TABLE_NAME = 'automation_run'
           AND COLUMN_NAME = @columnname) > 0,
        'SELECT 1',
        'ALTER TABLE automation_run ADD COLUMN movies_retention_skipped INT NULL'
    )
);
PREPARE repair_run FROM @prepared_statement;
EXECUTE repair_run;
DEALLOCATE PREPARE repair_run;
