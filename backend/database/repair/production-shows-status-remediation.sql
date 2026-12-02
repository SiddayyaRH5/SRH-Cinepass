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
--
-- Quote safety: every SQL string literal here is single-quoted. Double
-- quotes are deliberately avoided because a server running with
-- ANSI_QUOTES treats "..." as an identifier, which turned the previous
-- LOCATE("'ARCHIVED'", ...) into "Unknown column ''ARCHIVED''" (1054).
-- The quotes around the generated ENUM values are built with CHAR(39),
-- so the prepared statement is identical under any sql_mode.
-- ============================================================

SET @dbname = DATABASE();
SET @q = CHAR(39);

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

SET @expected_type = CONCAT(
    'enum(', @q, 'CANCELLED', @q, ',',
              @q, 'COMPLETED', @q, ',',
              @q, 'EXPIRED', @q, ',',
              @q, 'SCHEDULED', @q, ')'
);

SET @has_archived = LOCATE(
    CONCAT(@q, 'ARCHIVED', @q),
    IFNULL(@current_type, '')
) > 0;

SET @statement = IF(
    @current_type = @expected_type
        AND @current_nullable = 'YES',
    CONCAT(
        'ALTER TABLE shows MODIFY COLUMN status ENUM(',
        @q, 'CANCELLED', @q, ',',
        @q, 'COMPLETED', @q, ',',
        @q, 'EXPIRED', @q, ',',
        @q, 'SCHEDULED', @q, ',',
        @q, 'ARCHIVED', @q,
        ') NULL'
    ),
    IF(
        @has_archived,
        CONCAT('SELECT ', @q, 'ARCHIVED already present; no change', @q,
               ' AS remediation_status'),
        CONCAT('SELECT ', @q, 'GUARD REFUSED: unexpected shows.status definition; no change', @q,
               ' AS remediation_status')
    )
);

PREPARE add_archived_status FROM @statement;
EXECUTE add_archived_status;
DEALLOCATE PREPARE add_archived_status;

-- End of proposed remediation.
