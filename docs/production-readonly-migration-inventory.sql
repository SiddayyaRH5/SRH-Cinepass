-- ============================================================
-- SRH CinePass — Phase 38A Production Read-Only Migration Inventory
--
-- Target (non-secret metadata only):
--   Aiven service: mysql-35843000
--   Database:     defaultdb
--   Host:         mysql-35843000-srhcinepass.i.aivencloud.com
--   Port:         22727
--   MySQL:        8.4.8
--   TLS:          REQUIRED
--
-- SAFETY: SELECT and SHOW only.
--   * No SET, no DDL, no DML (INSERT/UPDATE/DELETE).
--   * No stored procedures, no PREPARE/EXECUTE.
--   * No credentials printed or logged.
-- Run in MySQL Workbench against the authorized read-only account.
--
-- Expected repository SHA-256 (compare against stored checksums):
--   000 9fd5bfcb43a9cd1c9094f207fb2204115cdc6017387180c677ffc789950cce74
--   001 153131ff5f4e76cea21ff58ae3e7581b001d7c68d94a1e4177cb834d3111041a
--   002 b9399b53b4524d30e5920860a798b597a843ac185efada9ad830377361e49ece
--   003 e41de76b6257091d0b38010d6ac10ee111071d6d1117a0671bbb33b3f378e992
--   004 67d1efc7bf13d1dbf660180e895dacccf7865fcbe1c39aad79f065b962ed4cf2
--   005 35cd858dbfdfd2517dcc6b868865ad71dc0c30840a4d6420c5562d903514821c
--   006 14bab535d01d8cc2204f669999c464cf2962b824622e4b4b47afff56f82a2e52
--   007 8636af5ca2c51054daefdb7ac6efa61b1c0359df9e4d222e5e194ed7d0ccc8a2
--   008 e59f155afb10174b0c37440ab3054425c4665bfaa533093fc8476a2441f97c60
--   009 868898ede03b3e7e2920eca81e8ed1b2912a9b7d81d79c068f260891fa67f771
--   010 dd27a50e5654853e9010d50130dc0b5a46cbaf08497ca2d1ba63c0d402eed849
--   011 f8206837d63180736a04f27387e92dc7bbdf0b6e4f7926455e4cefff55450738
--   012 5f377be1ead22970f706da3073e93f5eb5483051f97b351759a3fb145351fb02
--   013 4fde148a5e2122f75622ef948665d85fe042351347bceff5c6a60178e7559fba
--   014 88d4f0dd5fc96647975f694836d428d6fb350f0edcf9e1e7c557db48f6ac2b1c
--   015 522483cfee8475178a22778d00fbf1699c03392270814ad77333165edb43a184
--   016 3ea343fae0709287ff755e3ecd0d7948af72b11966d265f5e9a7b9e946042d6f
--   017 7f030d6b95cfb9caef550f0d4d5d29c0cf8ed1ec8ae25c2294bb48dc8d7cbf37
--   018 c8885d82c0dea6b2d5cf2a4a08d34298a27161e44157198ca72659b3204cdc74
--   019 d55f823436450de236dbadcd2dcdd2c7ee21367047852fe213a9a2df7af2d382
-- ============================================================

-- ============================================================
-- SECTION 0: DATABASE IDENTITY AND TLS
-- ============================================================

SELECT
    DATABASE() AS current_database,
    @@hostname AS server_host,
    @@port AS server_port,
    VERSION() AS mysql_version,
    CURRENT_USER() AS current_user;

SHOW STATUS LIKE 'Ssl_version';
SHOW STATUS LIKE 'Ssl_cipher';
SHOW VARIABLES LIKE 'require_secure_transport';
SHOW VARIABLES LIKE 'tls_version';

-- ============================================================
-- SECTION 1: MIGRATION HISTORY
-- ============================================================

SELECT TABLE_NAME
FROM INFORMATION_SCHEMA.TABLES
WHERE TABLE_SCHEMA = DATABASE()
  AND TABLE_NAME = 'schema_migrations';

SELECT filename, checksum, applied_at
FROM schema_migrations
ORDER BY filename;

SELECT '000_core_schema.sql' AS filename,
       (SELECT COUNT(*) FROM schema_migrations WHERE filename = '000_core_schema.sql') AS recorded,
       (SELECT checksum FROM schema_migrations WHERE filename = '000_core_schema.sql' LIMIT 1) AS stored_checksum
UNION ALL SELECT '001_create_tickets.sql', (SELECT COUNT(*) FROM schema_migrations WHERE filename = '001_create_tickets.sql'), (SELECT checksum FROM schema_migrations WHERE filename = '001_create_tickets.sql' LIMIT 1)
UNION ALL SELECT '002_payment_recovery_and_webhook_events.sql', (SELECT COUNT(*) FROM schema_migrations WHERE filename = '002_payment_recovery_and_webhook_events.sql'), (SELECT checksum FROM schema_migrations WHERE filename = '002_payment_recovery_and_webhook_events.sql' LIMIT 1)
UNION ALL SELECT '003_show_generation_and_lifecycle.sql', (SELECT COUNT(*) FROM schema_migrations WHERE filename = '003_show_generation_and_lifecycle.sql'), (SELECT checksum FROM schema_migrations WHERE filename = '003_show_generation_and_lifecycle.sql' LIMIT 1)
UNION ALL SELECT '004_movie_lifecycle_and_automation.sql', (SELECT COUNT(*) FROM schema_migrations WHERE filename = '004_movie_lifecycle_and_automation.sql'), (SELECT checksum FROM schema_migrations WHERE filename = '004_movie_lifecycle_and_automation.sql' LIMIT 1)
UNION ALL SELECT '005_movie_cast_and_trailer.sql', (SELECT COUNT(*) FROM schema_migrations WHERE filename = '005_movie_cast_and_trailer.sql'), (SELECT checksum FROM schema_migrations WHERE filename = '005_movie_cast_and_trailer.sql' LIMIT 1)
UNION ALL SELECT '006_recommendations.sql', (SELECT COUNT(*) FROM schema_migrations WHERE filename = '006_recommendations.sql'), (SELECT checksum FROM schema_migrations WHERE filename = '006_recommendations.sql' LIMIT 1)
UNION ALL SELECT '007_rewards_and_loyalty.sql', (SELECT COUNT(*) FROM schema_migrations WHERE filename = '007_rewards_and_loyalty.sql'), (SELECT checksum FROM schema_migrations WHERE filename = '007_rewards_and_loyalty.sql' LIMIT 1)
UNION ALL SELECT '008_support_tickets.sql', (SELECT COUNT(*) FROM schema_migrations WHERE filename = '008_support_tickets.sql'), (SELECT checksum FROM schema_migrations WHERE filename = '008_support_tickets.sql' LIMIT 1)
UNION ALL SELECT '009_ai_conversations.sql', (SELECT COUNT(*) FROM schema_migrations WHERE filename = '009_ai_conversations.sql'), (SELECT checksum FROM schema_migrations WHERE filename = '009_ai_conversations.sql' LIMIT 1)
UNION ALL SELECT '010_cancellations_and_refunds.sql', (SELECT COUNT(*) FROM schema_migrations WHERE filename = '010_cancellations_and_refunds.sql'), (SELECT checksum FROM schema_migrations WHERE filename = '010_cancellations_and_refunds.sql' LIMIT 1)
UNION ALL SELECT '011_refund_integrity.sql', (SELECT COUNT(*) FROM schema_migrations WHERE filename = '011_refund_integrity.sql'), (SELECT checksum FROM schema_migrations WHERE filename = '011_refund_integrity.sql' LIMIT 1)
UNION ALL SELECT '012_seat_admissions.sql', (SELECT COUNT(*) FROM schema_migrations WHERE filename = '012_seat_admissions.sql'), (SELECT checksum FROM schema_migrations WHERE filename = '012_seat_admissions.sql' LIMIT 1)
UNION ALL SELECT '013_reward_ledger_index.sql', (SELECT COUNT(*) FROM schema_migrations WHERE filename = '013_reward_ledger_index.sql'), (SELECT checksum FROM schema_migrations WHERE filename = '013_reward_ledger_index.sql' LIMIT 1)
UNION ALL SELECT '014_reward_redemption_booking_unique.sql', (SELECT COUNT(*) FROM schema_migrations WHERE filename = '014_reward_redemption_booking_unique.sql'), (SELECT checksum FROM schema_migrations WHERE filename = '014_reward_redemption_booking_unique.sql' LIMIT 1)
UNION ALL SELECT '015_support_ticket_version.sql', (SELECT COUNT(*) FROM schema_migrations WHERE filename = '015_support_ticket_version.sql'), (SELECT checksum FROM schema_migrations WHERE filename = '015_support_ticket_version.sql' LIMIT 1)
UNION ALL SELECT '016_show_retention_index.sql', (SELECT COUNT(*) FROM schema_migrations WHERE filename = '016_show_retention_index.sql'), (SELECT checksum FROM schema_migrations WHERE filename = '016_show_retention_index.sql' LIMIT 1)
UNION ALL SELECT '017_permanent_retention_snapshots.sql', (SELECT COUNT(*) FROM schema_migrations WHERE filename = '017_permanent_retention_snapshots.sql'), (SELECT checksum FROM schema_migrations WHERE filename = '017_permanent_retention_snapshots.sql' LIMIT 1)
UNION ALL SELECT '018_email_otp_verification.sql', (SELECT COUNT(*) FROM schema_migrations WHERE filename = '018_email_otp_verification.sql'), (SELECT checksum FROM schema_migrations WHERE filename = '018_email_otp_verification.sql' LIMIT 1)
UNION ALL SELECT '019_automation_run_retention_columns_repair.sql', (SELECT COUNT(*) FROM schema_migrations WHERE filename = '019_automation_run_retention_columns_repair.sql'), (SELECT checksum FROM schema_migrations WHERE filename = '019_automation_run_retention_columns_repair.sql' LIMIT 1);

-- ============================================================
-- SECTION 2: TABLE INVENTORY
-- ============================================================

SELECT TABLE_NAME, ENGINE, TABLE_COLLATION, TABLE_ROWS AS approx_rows
FROM INFORMATION_SCHEMA.TABLES
WHERE TABLE_SCHEMA = DATABASE()
  AND TABLE_TYPE = 'BASE TABLE'
ORDER BY TABLE_NAME;

-- ============================================================
-- SECTION 3: PREREQUISITE TABLES (migration 000)
-- ============================================================

SELECT t.TABLE_NAME, t.ENGINE,
       (SELECT COUNT(*) FROM INFORMATION_SCHEMA.TABLE_CONSTRAINTS tc
        WHERE tc.TABLE_SCHEMA = DATABASE() AND tc.TABLE_NAME = t.TABLE_NAME
          AND tc.CONSTRAINT_TYPE = 'PRIMARY KEY') AS pk_count
FROM INFORMATION_SCHEMA.TABLES t
WHERE t.TABLE_SCHEMA = DATABASE()
  AND t.TABLE_NAME IN ('users','bookings','tickets','shows','seats','movie','locations','theatres','booking_seats','theatre_verifications')
ORDER BY t.TABLE_NAME;

-- ============================================================
-- SECTION 4: RECOVERY-SCOPE TABLES (010 / 011 / 012)
-- ============================================================

SELECT TABLE_NAME, ENGINE, TABLE_COLLATION, TABLE_ROWS AS approx_rows
FROM INFORMATION_SCHEMA.TABLES
WHERE TABLE_SCHEMA = DATABASE()
  AND TABLE_NAME IN ('booking_cancellation_units','booking_cancellations','booking_refunds',
                     'ticket_admissions','razorpay_unmatched_refund_events')
ORDER BY TABLE_NAME;

SELECT TABLE_NAME, ORDINAL_POSITION, COLUMN_NAME, COLUMN_TYPE, IS_NULLABLE,
       COLUMN_DEFAULT, EXTRA
FROM INFORMATION_SCHEMA.COLUMNS
WHERE TABLE_SCHEMA = DATABASE()
  AND TABLE_NAME IN ('booking_cancellation_units','booking_cancellations','booking_refunds',
                     'ticket_admissions','razorpay_unmatched_refund_events')
ORDER BY TABLE_NAME, ORDINAL_POSITION;

-- ============================================================
-- SECTION 5: COLUMNS ADDED TO bookings / tickets BY 010
-- ============================================================

SELECT TABLE_NAME, COLUMN_NAME, COLUMN_TYPE, IS_NULLABLE, COLUMN_DEFAULT, EXTRA
FROM INFORMATION_SCHEMA.COLUMNS
WHERE TABLE_SCHEMA = DATABASE()
  AND TABLE_NAME IN ('bookings','tickets')
  AND COLUMN_NAME IN ('captured_amount_paise','cancellation_status',
                      'allocated_amount_paise','cancellation_id','seat_number')
ORDER BY TABLE_NAME, COLUMN_NAME;

-- ============================================================
-- SECTION 6: COLUMNS ADDED BY 011
-- ============================================================

SELECT TABLE_NAME, COLUMN_NAME, COLUMN_TYPE, IS_NULLABLE, COLUMN_DEFAULT, EXTRA
FROM INFORMATION_SCHEMA.COLUMNS
WHERE TABLE_SCHEMA = DATABASE()
  AND TABLE_NAME = 'booking_cancellation_units'
  AND COLUMN_NAME IN ('refundable_amount_paise','version')
ORDER BY COLUMN_NAME;

SELECT TABLE_NAME, COLUMN_NAME, COLUMN_TYPE, IS_NULLABLE, COLUMN_DEFAULT, EXTRA
FROM INFORMATION_SCHEMA.COLUMNS
WHERE TABLE_SCHEMA = DATABASE()
  AND TABLE_NAME = 'booking_refunds'
  AND COLUMN_NAME IN ('allocation_key','attempt_count','last_attempt_at')
ORDER BY COLUMN_NAME;

-- ============================================================
-- SECTION 7: INDEXES AND CONSTRAINTS FOR RECOVERY-SCOPE TABLES
-- ============================================================

SELECT TABLE_NAME, INDEX_NAME, NON_UNIQUE, SEQ_IN_INDEX, COLUMN_NAME
FROM INFORMATION_SCHEMA.STATISTICS
WHERE TABLE_SCHEMA = DATABASE()
  AND TABLE_NAME IN ('booking_cancellation_units','booking_cancellations','booking_refunds',
                     'ticket_admissions','razorpay_unmatched_refund_events')
ORDER BY TABLE_NAME, INDEX_NAME, SEQ_IN_INDEX;

SELECT tc.TABLE_NAME, tc.CONSTRAINT_NAME, tc.CONSTRAINT_TYPE,
       kcu.COLUMN_NAME, kcu.REFERENCED_TABLE_NAME, kcu.REFERENCED_COLUMN_NAME
FROM INFORMATION_SCHEMA.TABLE_CONSTRAINTS tc
LEFT JOIN INFORMATION_SCHEMA.KEY_COLUMN_USAGE kcu
  ON tc.CONSTRAINT_SCHEMA = kcu.CONSTRAINT_SCHEMA
 AND tc.TABLE_NAME = kcu.TABLE_NAME
 AND tc.CONSTRAINT_NAME = kcu.CONSTRAINT_NAME
WHERE tc.TABLE_SCHEMA = DATABASE()
  AND tc.TABLE_NAME IN ('booking_cancellation_units','booking_cancellations','booking_refunds',
                        'ticket_admissions','razorpay_unmatched_refund_events')
ORDER BY tc.TABLE_NAME, tc.CONSTRAINT_TYPE, tc.CONSTRAINT_NAME, kcu.ORDINAL_POSITION;

SELECT kcu.TABLE_NAME AS dependent_table, kcu.CONSTRAINT_NAME,
       kcu.COLUMN_NAME, kcu.REFERENCED_TABLE_NAME, kcu.REFERENCED_COLUMN_NAME
FROM INFORMATION_SCHEMA.KEY_COLUMN_USAGE kcu
WHERE kcu.TABLE_SCHEMA = DATABASE()
  AND kcu.REFERENCED_TABLE_NAME IN ('booking_cancellation_units','booking_cancellations',
                                    'booking_refunds','ticket_admissions',
                                    'razorpay_unmatched_refund_events')
ORDER BY kcu.REFERENCED_TABLE_NAME, kcu.TABLE_NAME;

-- ============================================================
-- SECTION 8: 003 SHOW INDEXES
-- ============================================================

SELECT INDEX_NAME, COLUMN_NAME, NON_UNIQUE, SEQ_IN_INDEX
FROM INFORMATION_SCHEMA.STATISTICS
WHERE TABLE_SCHEMA = DATABASE()
  AND TABLE_NAME = 'shows'
  AND INDEX_NAME IN ('idx_shows_show_time','idx_shows_theatre_show_time',
                     'uk_shows_movie_theatre_time','idx_shows_show_time_status')
ORDER BY INDEX_NAME, SEQ_IN_INDEX;

-- ============================================================
-- SECTION 9: 016 SHOW RETENTION INDEX
-- ============================================================

SELECT INDEX_NAME, COLUMN_NAME, NON_UNIQUE, SEQ_IN_INDEX
FROM INFORMATION_SCHEMA.STATISTICS
WHERE TABLE_SCHEMA = DATABASE()
  AND TABLE_NAME = 'shows'
  AND INDEX_NAME = 'idx_shows_show_time_status';

-- ============================================================
-- SECTION 10: 013 REWARD LEDGER INDEX
-- ============================================================

SELECT INDEX_NAME, COLUMN_NAME, NON_UNIQUE, SEQ_IN_INDEX
FROM INFORMATION_SCHEMA.STATISTICS
WHERE TABLE_SCHEMA = DATABASE()
  AND TABLE_NAME = 'reward_transactions'
  AND INDEX_NAME = 'idx_reward_transactions_ref';

-- ============================================================
-- SECTION 11: 014 REWARD REDEMPTION UNIQUE
-- ============================================================

SELECT INDEX_NAME, COLUMN_NAME, NON_UNIQUE, SEQ_IN_INDEX
FROM INFORMATION_SCHEMA.STATISTICS
WHERE TABLE_SCHEMA = DATABASE()
  AND TABLE_NAME = 'reward_redemptions'
  AND INDEX_NAME = 'uk_reward_redemptions_booking';

-- ============================================================
-- SECTION 12: 015 SUPPORT TICKETS VERSION
-- ============================================================

SELECT COLUMN_NAME, COLUMN_TYPE, IS_NULLABLE, COLUMN_DEFAULT, EXTRA
FROM INFORMATION_SCHEMA.COLUMNS
WHERE TABLE_SCHEMA = DATABASE()
  AND TABLE_NAME = 'support_tickets'
  AND COLUMN_NAME = 'version';

-- ============================================================
-- SECTION 13: OTHER MIGRATION OBJECTS (002, 004, 006, 007, 008, 009)
-- ============================================================

SELECT TABLE_NAME, ENGINE, TABLE_COLLATION
FROM INFORMATION_SCHEMA.TABLES
WHERE TABLE_SCHEMA = DATABASE()
  AND TABLE_NAME IN ('razorpay_webhook_events','automation_run','show_generation_lease',
                     'movie_interactions','user_preferences','reward_accounts',
                     'reward_transactions','reward_coupons','reward_redemptions',
                     'referrals','support_tickets','support_notifications',
                     'support_messages','ai_conversations','ai_chat_messages')
ORDER BY TABLE_NAME;

SELECT TABLE_NAME, COLUMN_NAME, COLUMN_TYPE, IS_NULLABLE, COLUMN_DEFAULT, EXTRA
FROM INFORMATION_SCHEMA.COLUMNS
WHERE TABLE_SCHEMA = DATABASE()
  AND TABLE_NAME = 'movie'
  AND COLUMN_NAME IN ('status','source','india_theatrical_release_date',
                      'exclude_from_auto_shows','exclusion_reason','admin_protected',
                      'active_until','retirement_hold_reason','archived_at',
                      'tmdb_synced_at','last_sync_error','trailer_key','cast_json')
ORDER BY COLUMN_NAME;

SELECT TABLE_NAME, COLUMN_NAME, COLUMN_TYPE, IS_NULLABLE, COLUMN_DEFAULT, EXTRA
FROM INFORMATION_SCHEMA.COLUMNS
WHERE TABLE_SCHEMA = DATABASE()
  AND TABLE_NAME = 'bookings'
  AND COLUMN_NAME IN ('payment_recovery_status','payment_recovery_reason',
                      'payment_recovery_at','reward_points_used','reward_discount_amount',
                      'reward_redemption_id','reward_coupon_code','captured_amount_paise',
                      'cancellation_status')
ORDER BY COLUMN_NAME;

-- ============================================================
-- SECTION 14: DUPLICATE GROUPS (migration 003, 004, 014)
-- ============================================================

SELECT 'shows uk_shows_movie_theatre_time' AS check_name,
       movie_id, theater_id, show_time, COUNT(*) AS copies
FROM shows
GROUP BY movie_id, theater_id, show_time
HAVING COUNT(*) > 1;

SELECT 'movie uk_movie_tmdb_id' AS check_name,
       tmdb_id, COUNT(*) AS copies
FROM movie
WHERE tmdb_id IS NOT NULL
GROUP BY tmdb_id
HAVING COUNT(*) > 1;

SELECT 'reward_redemptions uk_reward_redemptions_booking' AS check_name,
       booking_id, COUNT(*) AS copies
FROM reward_redemptions
WHERE booking_id IS NOT NULL
GROUP BY booking_id
HAVING COUNT(*) > 1;

-- ============================================================
-- SECTION 15: DUPLICATE GROUPS (migration 011 / 012)
-- ============================================================

SELECT 'booking_refunds uk_refund_allocation_key' AS check_name,
       allocation_key, COUNT(*) AS copies
FROM booking_refunds
WHERE allocation_key IS NOT NULL
GROUP BY allocation_key
HAVING COUNT(*) > 1;

SELECT 'ticket_admissions uk_ticket_admission_key' AS check_name,
       admission_key, COUNT(*) AS copies
FROM ticket_admissions
GROUP BY admission_key
HAVING COUNT(*) > 1;

SELECT 'ticket_admissions uk_ticket_admission_request' AS check_name,
       request_id, COUNT(*) AS copies
FROM ticket_admissions
WHERE request_id IS NOT NULL
GROUP BY request_id
HAVING COUNT(*) > 1;

SELECT 'ticket_admissions uk_ticket_admission_seat' AS check_name,
       booking_id, seat_number, COUNT(*) AS copies
FROM ticket_admissions
GROUP BY booking_id, seat_number
HAVING COUNT(*) > 1;

-- ============================================================
-- SECTION 16: ORPHAN CHECKS
-- ============================================================

SELECT 'booking_cancellation_units.booking_id' AS check_name, COUNT(*) AS orphan_count
FROM booking_cancellation_units cu
LEFT JOIN bookings b ON b.id = cu.booking_id
WHERE b.id IS NULL
UNION ALL
SELECT 'booking_cancellations.booking_id', COUNT(*)
FROM booking_cancellations c
LEFT JOIN bookings b ON b.id = c.booking_id
WHERE b.id IS NULL
UNION ALL
SELECT 'booking_refunds.booking_id', COUNT(*)
FROM booking_refunds r
LEFT JOIN bookings b ON b.id = r.booking_id
WHERE b.id IS NULL
UNION ALL
SELECT 'booking_refunds.cancellation_id', COUNT(*)
FROM booking_refunds r
LEFT JOIN booking_cancellations c ON c.id = r.cancellation_id
WHERE c.id IS NULL
UNION ALL
SELECT 'booking_refunds.cancellation_unit_id', COUNT(*)
FROM booking_refunds r
LEFT JOIN booking_cancellation_units u ON u.id = r.cancellation_unit_id
WHERE r.cancellation_unit_id IS NOT NULL AND u.id IS NULL
UNION ALL
SELECT 'ticket_admissions.booking_id', COUNT(*)
FROM ticket_admissions a
LEFT JOIN bookings b ON b.id = a.booking_id
WHERE b.id IS NULL
UNION ALL
SELECT 'ticket_admissions.ticket_id', COUNT(*)
FROM ticket_admissions a
LEFT JOIN tickets t ON t.id = a.ticket_id
WHERE t.id IS NULL
UNION ALL
SELECT 'ticket_admissions.cancellation_unit_id', COUNT(*)
FROM ticket_admissions a
LEFT JOIN booking_cancellation_units u ON u.id = a.cancellation_unit_id
WHERE a.cancellation_unit_id IS NOT NULL AND u.id IS NULL
UNION ALL
SELECT 'ticket_admissions.show_id', COUNT(*)
FROM ticket_admissions a
LEFT JOIN shows s ON s.id = a.show_id
WHERE s.id IS NULL
UNION ALL
SELECT 'ticket_admissions.admitted_by_user_id', COUNT(*)
FROM ticket_admissions a
LEFT JOIN users u ON u.id = a.admitted_by_user_id
WHERE u.id IS NULL;

-- ============================================================
-- SECTION 17: DATA COUNTS (READ-ONLY)
-- ============================================================

SELECT 'booking_cancellation_units' AS tbl, COUNT(*) AS row_count FROM booking_cancellation_units
UNION ALL SELECT 'booking_cancellations', COUNT(*) FROM booking_cancellations
UNION ALL SELECT 'booking_refunds', COUNT(*) FROM booking_refunds
UNION ALL SELECT 'ticket_admissions', COUNT(*) FROM ticket_admissions
UNION ALL SELECT 'razorpay_unmatched_refund_events', COUNT(*) FROM razorpay_unmatched_refund_events;

SELECT 'bookings' AS tbl, COUNT(*) AS row_count FROM bookings
UNION ALL SELECT 'tickets', COUNT(*) FROM tickets
UNION ALL SELECT 'shows', COUNT(*) FROM shows
UNION ALL SELECT 'users', COUNT(*) FROM users
UNION ALL SELECT 'reward_redemptions', COUNT(*) FROM reward_redemptions
UNION ALL SELECT 'support_tickets', COUNT(*) FROM support_tickets;

-- ============================================================
-- SECTION 18: PARTIAL-STATE CHECKS
-- ============================================================

SELECT 'booking_cancellation_units' AS tbl, 'refundable_amount_paise' AS missing_object
WHERE EXISTS (SELECT 1 FROM INFORMATION_SCHEMA.TABLES WHERE TABLE_SCHEMA=DATABASE() AND TABLE_NAME='booking_cancellation_units')
  AND NOT EXISTS (SELECT 1 FROM INFORMATION_SCHEMA.COLUMNS WHERE TABLE_SCHEMA=DATABASE() AND TABLE_NAME='booking_cancellation_units' AND COLUMN_NAME='refundable_amount_paise')
UNION ALL
SELECT 'booking_cancellation_units','version'
WHERE EXISTS (SELECT 1 FROM INFORMATION_SCHEMA.TABLES WHERE TABLE_SCHEMA=DATABASE() AND TABLE_NAME='booking_cancellation_units')
  AND NOT EXISTS (SELECT 1 FROM INFORMATION_SCHEMA.COLUMNS WHERE TABLE_SCHEMA=DATABASE() AND TABLE_NAME='booking_cancellation_units' AND COLUMN_NAME='version')
UNION ALL
SELECT 'booking_refunds','allocation_key'
WHERE EXISTS (SELECT 1 FROM INFORMATION_SCHEMA.TABLES WHERE TABLE_SCHEMA=DATABASE() AND TABLE_NAME='booking_refunds')
  AND NOT EXISTS (SELECT 1 FROM INFORMATION_SCHEMA.COLUMNS WHERE TABLE_SCHEMA=DATABASE() AND TABLE_NAME='booking_refunds' AND COLUMN_NAME='allocation_key')
UNION ALL
SELECT 'booking_refunds','attempt_count'
WHERE EXISTS (SELECT 1 FROM INFORMATION_SCHEMA.TABLES WHERE TABLE_SCHEMA=DATABASE() AND TABLE_NAME='booking_refunds')
  AND NOT EXISTS (SELECT 1 FROM INFORMATION_SCHEMA.COLUMNS WHERE TABLE_SCHEMA=DATABASE() AND TABLE_NAME='booking_refunds' AND COLUMN_NAME='attempt_count')
UNION ALL
SELECT 'booking_refunds','last_attempt_at'
WHERE EXISTS (SELECT 1 FROM INFORMATION_SCHEMA.TABLES WHERE TABLE_SCHEMA=DATABASE() AND TABLE_NAME='booking_refunds')
  AND NOT EXISTS (SELECT 1 FROM INFORMATION_SCHEMA.COLUMNS WHERE TABLE_SCHEMA=DATABASE() AND TABLE_NAME='booking_refunds' AND COLUMN_NAME='last_attempt_at')
UNION ALL
SELECT 'booking_refunds','uk_refund_allocation_key'
WHERE EXISTS (SELECT 1 FROM INFORMATION_SCHEMA.TABLES WHERE TABLE_SCHEMA=DATABASE() AND TABLE_NAME='booking_refunds')
  AND NOT EXISTS (SELECT 1 FROM INFORMATION_SCHEMA.TABLE_CONSTRAINTS WHERE TABLE_SCHEMA=DATABASE() AND TABLE_NAME='booking_refunds' AND CONSTRAINT_NAME='uk_refund_allocation_key')
UNION ALL
SELECT 'booking_refunds','fk_refund_cancellation_unit'
WHERE EXISTS (SELECT 1 FROM INFORMATION_SCHEMA.TABLES WHERE TABLE_SCHEMA=DATABASE() AND TABLE_NAME='booking_refunds')
  AND NOT EXISTS (SELECT 1 FROM INFORMATION_SCHEMA.TABLE_CONSTRAINTS WHERE TABLE_SCHEMA=DATABASE() AND TABLE_NAME='booking_refunds' AND CONSTRAINT_NAME='fk_refund_cancellation_unit');

-- ============================================================
-- SECTION 19: 017 / 019 AUTOMATION_RUN RETENTION COLUMNS
-- ============================================================

SELECT COLUMN_NAME, COLUMN_TYPE, IS_NULLABLE, COLUMN_DEFAULT, EXTRA
FROM INFORMATION_SCHEMA.COLUMNS
WHERE TABLE_SCHEMA = DATABASE()
  AND TABLE_NAME = 'automation_run'
  AND COLUMN_NAME IN ('shows_snapshotted','shows_deleted','shows_retention_skipped',
                      'movies_snapshotted','movies_deleted','movies_retention_skipped')
ORDER BY COLUMN_NAME;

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

-- ============================================================
-- END OF READ-ONLY INVENTORY
-- ============================================================