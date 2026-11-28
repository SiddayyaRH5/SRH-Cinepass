-- ============================================================
-- SRH CinePass Phase 30F — one reward redemption per booking
--
-- The application assumes a single redemption row per booking
-- (findByBookingId returns Optional, reservePoints rejects a second
-- row). This migration adds the matching database constraint when
-- the existing data allows it. It NEVER deletes or merges rows:
-- if duplicates exist, the constraint is skipped and must be
-- resolved manually before the invariant can be enforced.
-- ============================================================

SET @dbname = DATABASE();
SET @tablename = 'reward_redemptions';
SET @indexname = 'uk_reward_redemptions_booking';

SET @index_exists = (SELECT COUNT(*) FROM INFORMATION_SCHEMA.STATISTICS
    WHERE TABLE_SCHEMA = @dbname
      AND TABLE_NAME = @tablename
      AND INDEX_NAME = @indexname);

SET @duplicate_bookings = (SELECT COUNT(*) FROM (
    SELECT booking_id
    FROM reward_redemptions
    WHERE booking_id IS NOT NULL
    GROUP BY booking_id
    HAVING COUNT(*) > 1
) duplicates);

SET @prepared_statement = (SELECT IF(
    @index_exists > 0 OR @duplicate_bookings > 0,
    'SELECT 1',
    'ALTER TABLE reward_redemptions ADD CONSTRAINT uk_reward_redemptions_booking UNIQUE (booking_id)'
));
PREPARE add_unique FROM @prepared_statement;
EXECUTE add_unique;
DEALLOCATE PREPARE add_unique;
