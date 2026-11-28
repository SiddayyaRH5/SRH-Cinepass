-- ============================================================
-- SRH CinePass Phase - show retention query support
--
-- Additive and idempotent. The retention job scans shows by an upper bound
-- on show_time and filters on status. This covering index supports that
-- bounded range scan without affecting show creation or availability queries.
-- ============================================================

SET @dbname = DATABASE();
SET @tablename = 'shows';
SET @indexname = 'idx_shows_show_time_status';

SET @prepared_statement = (SELECT IF(
    (SELECT COUNT(*) FROM INFORMATION_SCHEMA.STATISTICS
     WHERE TABLE_SCHEMA = @dbname AND TABLE_NAME = @tablename
       AND INDEX_NAME = @indexname) > 0,
    'SELECT 1',
    'CREATE INDEX idx_shows_show_time_status ON shows (show_time, status)'
));
PREPARE add_retention_index FROM @prepared_statement;
EXECUTE add_retention_index;
DEALLOCATE PREPARE add_retention_index;
