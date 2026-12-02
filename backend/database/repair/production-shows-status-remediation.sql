-- ============================================================
-- PROPOSED ONLY - DO NOT EXECUTE WITHOUT EXPLICIT APPROVAL
-- SRH CinePass - add the missing ShowStatus.ARCHIVED value.
--
-- Evidence: ShowStatus.java declares ARCHIVED; ExpiredShowCleanupBatch
-- writes ShowStatus.ARCHIVED. Production 'shows.status' is currently
-- ENUM('CANCELLED','COMPLETED','EXPIRED','SCHEDULED') (run #13 TSV).
--
-- Effect: adds one ENUM value. Nullability stays NULL. No row is
-- inserted, updated or deleted. The guard refuses to change anything
-- unless the column is exactly the known nullable four-value ENUM, and
-- reports a clear status when the value is already present or when the
-- observed definition differs from the assumption.
-- ============================================================

SET @dbname = DATABASE();

SET @current_type = (
    SELECT COLUMN_TYPE
    FROM INFORMATION_SCHEMA.COLUMNS
    WHERE TABLE_SCHEMA = @dbname
      AND TABLE_NAME = 'shows'
      AND COLUMN_NAME = 'status'
);

SET @current_nullable = (
    SELECT IS_NULLABLE
    FROM INFORMATION_SCHEMA.COLUMNS
    WHERE TABLE_SCHEMA = @dbname
      AND TABLE_NAME = 'shows'
      AND COLUMN_NAME = 'status'
);

SET @has_archived = LOCATE("'ARCHIVED'", IFNULL(@current_type, '')) > 0;

SET @statement = IF(
    @current_type = "enum('CANCELLED','COMPLETED','EXPIRED','SCHEDULED')"
        AND @current_nullable = 'YES',
    "ALTER TABLE shows MODIFY COLUMN status ENUM('CANCELLED','COMPLETED','EXPIRED','SCHEDULED','ARCHIVED') NULL",
    IF(
        @has_archived,
        "SELECT 'ARCHIVED already present; no change' AS remediation_status",
        "SELECT 'GUARD REFUSED: unexpected shows.status definition; no change' AS remediation_status"
    )
);

PREPARE add_archived_status FROM @statement;
EXECUTE add_archived_status;
DEALLOCATE PREPARE add_archived_status;

-- End of proposed remediation.
