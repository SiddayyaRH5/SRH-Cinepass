-- ============================================================
-- SRH CinePass Phase 30E — reward ledger lookup index
--
-- Additive and idempotent. No existing row is modified.
-- Supports the cancellation accounting query that sums reversal /
-- restoration points by booking reference.
-- ============================================================

SET @dbname = DATABASE();
SET @tablename = 'reward_transactions';
SET @indexname = 'idx_reward_transactions_ref';

SET @prepared_statement = (SELECT IF(
    (SELECT COUNT(*) FROM INFORMATION_SCHEMA.STATISTICS
     WHERE TABLE_SCHEMA = @dbname
       AND TABLE_NAME = @tablename
       AND INDEX_NAME = @indexname) > 0,
    'SELECT 1',
    'ALTER TABLE reward_transactions ADD INDEX idx_reward_transactions_ref (reference_type, reference_id)'
));
PREPARE add_index FROM @prepared_statement;
EXECUTE add_index;
DEALLOCATE PREPARE add_index;
