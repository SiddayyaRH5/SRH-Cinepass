-- ============================================================
-- PROPOSED ONLY — DO NOT EXECUTE WITHOUT EXPLICIT APPROVAL
-- SRH CinePass — add the missing ShowStatus.ARCHIVED value.
--
-- Evidence: ShowStatus.java declares ARCHIVED; ExpiredShowCleanupBatch
-- writes ShowStatus.ARCHIVED. Production 'shows.status' is currently
-- ENUM('CANCELLED','COMPLETED','EXPIRED','SCHEDULED') (run #13 TSV).
--
-- Effect: adds one ENUM value. Nullability stays NULL. No row is
-- inserted, updated or deleted. Guarded so a re-run is a no-op.
-- ============================================================

SET @dbname = DATABASE();

SET @current_type = (
    SELECT COLUMN_TYPE
    FROM INFORMATION_SCHEMA.COLUMNS
    WHERE TABLE_SCHEMA = @dbname
      AND TABLE_NAME = 'shows'
      AND COLUMN_NAME = 'status'
);

SET @statement = IF(
    @current_type = "enum('CANCELLED','COMPLETED','EXPIRED','SCHEDULED')",
    "ALTER TABLE shows MODIFY COLUMN status ENUM('CANCELLED','COMPLETED','EXPIRED','SCHEDULED','ARCHIVED') NULL",
    'SELECT 1'
);

PREPARE add_archived_status FROM @statement;
EXECUTE add_archived_status;
DEALLOCATE PREPARE add_archived_status;

-- End of proposed remediation.
