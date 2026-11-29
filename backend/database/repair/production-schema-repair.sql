-- ============================================================
-- SRH CinePass — Targeted Production Schema Repair
--
-- SCOPE: create ONLY the objects introduced by migrations
--   010_cancellations_and_refunds.sql
--   011_refund_integrity.sql
--   012_seat_admissions.sql
--   016_show_retention_index.sql
-- that are missing in production, using the EXACT original definitions.
--
-- This is NOT a full migration run. It does not create schema_migrations
-- or insert migration history. Baseline reconciliation is a separate,
-- manual, evidence-based step.
--
-- SAFETY:
--   * Additive only. No DROP, TRUNCATE, DELETE or UPDATE.
--   * Every DDL statement is guarded (IF NOT EXISTS / INFORMATION_SCHEMA
--     checks) so re-running is safe and idempotent.
--   * Foreign-key creation FAILS if prerequisite parent tables/columns are
--     missing — that failure is intentional and must not be bypassed.
--   * Does NOT modify Hibernate settings, Render/Vercel, or env vars.
--   * Does NOT create or modify schema_migrations.
--
-- PRE-FLIGHT (read-only) and POST-VERIFICATION (read-only) sections are
-- included. The workflow/operator must review pre-flight output before
-- running the DDL section.
--
-- Run ONLY after:
--   1. Verified backup (timestamp, service, retention, recoverability).
--   2. Verified database identity (DATABASE(), @@hostname, VERSION(), user).
--   3. Reviewed pre-flight output and confirmed no conflicts, duplicates,
--      orphans, or partial state.
-- ============================================================

SET @dbname = DATABASE();

-- ============================================================
-- PRE-FLIGHT: DATABASE IDENTITY (read-only)
-- ============================================================

SELECT DATABASE() AS current_database,
       @@hostname AS server_host,
       VERSION() AS mysql_version,
       CURRENT_USER() AS `current_user`;

-- ============================================================
-- PRE-FLIGHT: PREREQUISITE PARENT TABLES (must exist with PKs)
-- ============================================================

SELECT t.TABLE_NAME, t.ENGINE,
       (SELECT COUNT(*) FROM INFORMATION_SCHEMA.TABLE_CONSTRAINTS tc
        WHERE tc.TABLE_SCHEMA = DATABASE() AND tc.TABLE_NAME = t.TABLE_NAME
          AND tc.CONSTRAINT_TYPE = 'PRIMARY KEY') AS pk_count
FROM INFORMATION_SCHEMA.TABLES t
WHERE t.TABLE_SCHEMA = DATABASE()
  AND t.TABLE_NAME IN ('users','bookings','tickets','shows')
ORDER BY t.TABLE_NAME;

-- ============================================================
-- PRE-FLIGHT: EXISTING RECOVERY-SCOPE OBJECTS (audit before changes)
-- ============================================================

SELECT TABLE_NAME, ENGINE, TABLE_COLLATION
FROM INFORMATION_SCHEMA.TABLES
WHERE TABLE_SCHEMA = DATABASE()
  AND TABLE_NAME IN ('booking_cancellation_units','booking_cancellations','booking_refunds',
                     'ticket_admissions','razorpay_unmatched_refund_events')
ORDER BY TABLE_NAME;

-- ============================================================
-- PRE-FLIGHT: CONFLICT CHECK — existing objects with wrong definitions
-- (These queries return rows only when a conflict exists.)
-- ============================================================

-- booking_cancellation_units: wrong column types
SELECT 'booking_cancellation_units.booking_id wrong type' AS conflict
FROM INFORMATION_SCHEMA.COLUMNS
WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'booking_cancellation_units'
  AND COLUMN_NAME = 'booking_id' AND DATA_TYPE <> 'bigint'
UNION ALL
SELECT 'booking_cancellation_units.seat_number wrong type'
FROM INFORMATION_SCHEMA.COLUMNS
WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'booking_cancellation_units'
  AND COLUMN_NAME = 'seat_number' AND DATA_TYPE <> 'varchar'
UNION ALL
SELECT 'booking_cancellation_units.allocated_amount_paise wrong type'
FROM INFORMATION_SCHEMA.COLUMNS
WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'booking_cancellation_units'
  AND COLUMN_NAME = 'allocated_amount_paise' AND DATA_TYPE <> 'bigint'
UNION ALL
SELECT 'booking_cancellation_units.status wrong type'
FROM INFORMATION_SCHEMA.COLUMNS
WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'booking_cancellation_units'
  AND COLUMN_NAME = 'status' AND DATA_TYPE <> 'varchar';

-- booking_refunds: wrong column types for 011 additions
SELECT 'booking_refunds.allocation_key wrong type' AS conflict
FROM INFORMATION_SCHEMA.COLUMNS
WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'booking_refunds'
  AND COLUMN_NAME = 'allocation_key' AND DATA_TYPE <> 'varchar'
UNION ALL
SELECT 'booking_refunds.attempt_count wrong type'
FROM INFORMATION_SCHEMA.COLUMNS
WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'booking_refunds'
  AND COLUMN_NAME = 'attempt_count' AND DATA_TYPE <> 'int'
UNION ALL
SELECT 'booking_refunds.last_attempt_at wrong type'
FROM INFORMATION_SCHEMA.COLUMNS
WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'booking_refunds'
  AND COLUMN_NAME = 'last_attempt_at' AND DATA_TYPE <> 'datetime';

-- ticket_admissions: wrong column types
SELECT 'ticket_admissions.booking_id wrong type' AS conflict
FROM INFORMATION_SCHEMA.COLUMNS
WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'ticket_admissions'
  AND COLUMN_NAME = 'booking_id' AND DATA_TYPE <> 'bigint'
UNION ALL
SELECT 'ticket_admissions.ticket_id wrong type'
FROM INFORMATION_SCHEMA.COLUMNS
WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'ticket_admissions'
  AND COLUMN_NAME = 'ticket_id' AND DATA_TYPE <> 'bigint'
UNION ALL
SELECT 'ticket_admissions.seat_number wrong type'
FROM INFORMATION_SCHEMA.COLUMNS
WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'ticket_admissions'
  AND COLUMN_NAME = 'seat_number' AND DATA_TYPE <> 'varchar';

-- ============================================================
-- PRE-FLIGHT: DUPLICATE GROUPS (blocks conditional unique indexes)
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

-- (booking_refunds and ticket_admissions duplicate checks are in post-verification,
--  after the tables are guaranteed to exist.)

-- ============================================================
-- PRE-FLIGHT: PARTIAL-STATE CHECKS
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
-- DDL SECTION (guarded — safe to re-run)
-- Only run after pre-flight review confirms no conflicts, duplicates,
-- orphans, or partial state.
-- ============================================================

-- 010: bookings columns
SET @tablename = 'bookings';
SET @columnname = 'captured_amount_paise';
SET @prepared_statement = (SELECT IF(
    (SELECT COUNT(*) FROM INFORMATION_SCHEMA.COLUMNS
     WHERE TABLE_SCHEMA = @dbname AND TABLE_NAME = @tablename AND COLUMN_NAME = @columnname) > 0,
    'SELECT 1',
    'ALTER TABLE bookings ADD COLUMN captured_amount_paise BIGINT NULL'
));
PREPARE alter_bookings FROM @prepared_statement; EXECUTE alter_bookings; DEALLOCATE PREPARE alter_bookings;

SET @columnname = 'cancellation_status';
SET @prepared_statement = (SELECT IF(
    (SELECT COUNT(*) FROM INFORMATION_SCHEMA.COLUMNS
     WHERE TABLE_SCHEMA = @dbname AND TABLE_NAME = @tablename AND COLUMN_NAME = @columnname) > 0,
    'SELECT 1',
    "ALTER TABLE bookings ADD COLUMN cancellation_status VARCHAR(20) NOT NULL DEFAULT 'NONE'"
));
PREPARE alter_bookings FROM @prepared_statement; EXECUTE alter_bookings; DEALLOCATE PREPARE alter_bookings;

-- 010: tickets columns
SET @tablename = 'tickets';
SET @columnname = 'allocated_amount_paise';
SET @prepared_statement = (SELECT IF(
    (SELECT COUNT(*) FROM INFORMATION_SCHEMA.COLUMNS
     WHERE TABLE_SCHEMA = @dbname AND TABLE_NAME = @tablename AND COLUMN_NAME = @columnname) > 0,
    'SELECT 1',
    'ALTER TABLE tickets ADD COLUMN allocated_amount_paise BIGINT NULL'
));
PREPARE alter_tickets FROM @prepared_statement; EXECUTE alter_tickets; DEALLOCATE PREPARE alter_tickets;

SET @columnname = 'cancellation_id';
SET @prepared_statement = (SELECT IF(
    (SELECT COUNT(*) FROM INFORMATION_SCHEMA.COLUMNS
     WHERE TABLE_SCHEMA = @dbname AND TABLE_NAME = @tablename AND COLUMN_NAME = @columnname) > 0,
    'SELECT 1',
    'ALTER TABLE tickets ADD COLUMN cancellation_id BIGINT NULL'
));
PREPARE alter_tickets FROM @prepared_statement; EXECUTE alter_tickets; DEALLOCATE PREPARE alter_tickets;

SET @columnname = 'seat_number';
SET @prepared_statement = (SELECT IF(
    (SELECT COUNT(*) FROM INFORMATION_SCHEMA.COLUMNS
     WHERE TABLE_SCHEMA = @dbname AND TABLE_NAME = @tablename AND COLUMN_NAME = @columnname) > 0,
    'SELECT 1',
    'ALTER TABLE tickets ADD COLUMN seat_number VARCHAR(20) NULL'
));
PREPARE alter_tickets FROM @prepared_statement; EXECUTE alter_tickets; DEALLOCATE PREPARE alter_tickets;

-- 010: booking_cancellation_units (exact original DDL)
CREATE TABLE IF NOT EXISTS booking_cancellation_units (
    id BIGINT NOT NULL AUTO_INCREMENT,
    booking_id BIGINT NOT NULL,
    seat_number VARCHAR(20) NOT NULL,
    allocated_amount_paise BIGINT NOT NULL,
    status VARCHAR(20) NOT NULL DEFAULT 'ACTIVE',
    cancellation_id BIGINT NULL,
    created_at DATETIME(6) NOT NULL,
    updated_at DATETIME(6) NOT NULL,
    PRIMARY KEY (id),
    UNIQUE KEY uk_cancel_unit_booking_seat (booking_id, seat_number),
    KEY idx_cancel_unit_booking (booking_id),
    KEY idx_cancel_unit_status (status),
    CONSTRAINT fk_cancel_unit_booking FOREIGN KEY (booking_id)
        REFERENCES bookings (id) ON UPDATE CASCADE ON DELETE RESTRICT
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

-- 010: booking_cancellations (exact original DDL)
CREATE TABLE IF NOT EXISTS booking_cancellations (
    id BIGINT NOT NULL AUTO_INCREMENT,
    booking_id BIGINT NOT NULL,
    user_id VARCHAR(100) NOT NULL,
    reason VARCHAR(500) NULL,
    status VARCHAR(30) NOT NULL,
    idempotency_key VARCHAR(128) NOT NULL,
    cancelled_ticket_count INT NOT NULL DEFAULT 0,
    eligible_amount_paise BIGINT NOT NULL DEFAULT 0,
    refund_amount_paise BIGINT NOT NULL DEFAULT 0,
    deduction_amount_paise BIGINT NOT NULL DEFAULT 0,
    created_at DATETIME(6) NOT NULL,
    updated_at DATETIME(6) NOT NULL,
    PRIMARY KEY (id),
    UNIQUE KEY uk_cancellation_idempotency (idempotency_key),
    KEY idx_cancellation_booking (booking_id),
    KEY idx_cancellation_status (status),
    CONSTRAINT fk_cancellation_booking FOREIGN KEY (booking_id)
        REFERENCES bookings (id) ON UPDATE CASCADE ON DELETE RESTRICT
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

-- 010: booking_refunds (exact original DDL)
CREATE TABLE IF NOT EXISTS booking_refunds (
    id BIGINT NOT NULL AUTO_INCREMENT,
    booking_id BIGINT NOT NULL,
    cancellation_id BIGINT NOT NULL,
    ticket_id BIGINT NULL,
    cancellation_unit_id BIGINT NULL,
    amount_paise BIGINT NOT NULL,
    refund_amount_paise BIGINT NOT NULL,
    deduction_amount_paise BIGINT NOT NULL,
    currency VARCHAR(10) NOT NULL DEFAULT 'INR',
    status VARCHAR(30) NOT NULL,
    razorpay_refund_id VARCHAR(100) NULL,
    razorpay_payment_id VARCHAR(100) NULL,
    idempotency_key VARCHAR(128) NOT NULL,
    failure_reason VARCHAR(500) NULL,
    provider_response VARCHAR(1000) NULL,
    requested_at DATETIME(6) NOT NULL,
    processed_at DATETIME(6) NULL,
    updated_at DATETIME(6) NOT NULL,
    PRIMARY KEY (id),
    UNIQUE KEY uk_refund_idempotency (idempotency_key),
    UNIQUE KEY uk_refund_provider_id (razorpay_refund_id),
    KEY idx_refund_booking (booking_id),
    KEY idx_refund_cancellation (cancellation_id),
    KEY idx_refund_ticket (ticket_id),
    KEY idx_refund_status (status),
    CONSTRAINT fk_refund_booking FOREIGN KEY (booking_id)
        REFERENCES bookings (id) ON UPDATE CASCADE ON DELETE RESTRICT,
    CONSTRAINT fk_refund_cancellation FOREIGN KEY (cancellation_id)
        REFERENCES booking_cancellations (id) ON UPDATE CASCADE ON DELETE RESTRICT
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

-- 011: booking_cancellation_units columns
SET @tablename = 'booking_cancellation_units';
SET @columnname = 'refundable_amount_paise';
SET @prepared_statement = (SELECT IF(
    (SELECT COUNT(*) FROM INFORMATION_SCHEMA.COLUMNS
     WHERE TABLE_SCHEMA = @dbname AND TABLE_NAME = @tablename AND COLUMN_NAME = @columnname) > 0,
    'SELECT 1',
    'ALTER TABLE booking_cancellation_units ADD COLUMN refundable_amount_paise BIGINT NOT NULL DEFAULT 0'
));
PREPARE alter_units FROM @prepared_statement; EXECUTE alter_units; DEALLOCATE PREPARE alter_units;

SET @columnname = 'version';
SET @prepared_statement = (SELECT IF(
    (SELECT COUNT(*) FROM INFORMATION_SCHEMA.COLUMNS
     WHERE TABLE_SCHEMA = @dbname AND TABLE_NAME = @tablename AND COLUMN_NAME = @columnname) > 0,
    'SELECT 1',
    'ALTER TABLE booking_cancellation_units ADD COLUMN version BIGINT NOT NULL DEFAULT 0'
));
PREPARE alter_units FROM @prepared_statement; EXECUTE alter_units; DEALLOCATE PREPARE alter_units;

-- 011: booking_refunds columns
SET @tablename = 'booking_refunds';
SET @columnname = 'allocation_key';
SET @prepared_statement = (SELECT IF(
    (SELECT COUNT(*) FROM INFORMATION_SCHEMA.COLUMNS
     WHERE TABLE_SCHEMA = @dbname AND TABLE_NAME = @tablename AND COLUMN_NAME = @columnname) > 0,
    'SELECT 1',
    'ALTER TABLE booking_refunds ADD COLUMN allocation_key VARCHAR(128) NULL'
));
PREPARE alter_refunds FROM @prepared_statement; EXECUTE alter_refunds; DEALLOCATE PREPARE alter_refunds;

SET @columnname = 'attempt_count';
SET @prepared_statement = (SELECT IF(
    (SELECT COUNT(*) FROM INFORMATION_SCHEMA.COLUMNS
     WHERE TABLE_SCHEMA = @dbname AND TABLE_NAME = @tablename AND COLUMN_NAME = @columnname) > 0,
    'SELECT 1',
    'ALTER TABLE booking_refunds ADD COLUMN attempt_count INT NOT NULL DEFAULT 0'
));
PREPARE alter_refunds FROM @prepared_statement; EXECUTE alter_refunds; DEALLOCATE PREPARE alter_refunds;

SET @columnname = 'last_attempt_at';
SET @prepared_statement = (SELECT IF(
    (SELECT COUNT(*) FROM INFORMATION_SCHEMA.COLUMNS
     WHERE TABLE_SCHEMA = @dbname AND TABLE_NAME = @tablename AND COLUMN_NAME = @columnname) > 0,
    'SELECT 1',
    'ALTER TABLE booking_refunds ADD COLUMN last_attempt_at DATETIME(6) NULL'
));
PREPARE alter_refunds FROM @prepared_statement; EXECUTE alter_refunds; DEALLOCATE PREPARE alter_refunds;

-- 011: booking_refunds index and FK
SET @tablename = 'booking_refunds';
SET @indexname = 'uk_refund_allocation_key';
SET @prepared_statement = (SELECT IF(
    (SELECT COUNT(*) FROM INFORMATION_SCHEMA.STATISTICS
     WHERE TABLE_SCHEMA = @dbname AND TABLE_NAME = @tablename AND INDEX_NAME = @indexname) > 0,
    'SELECT 1',
    'ALTER TABLE booking_refunds ADD CONSTRAINT uk_refund_allocation_key UNIQUE (allocation_key)'
));
PREPARE add_index FROM @prepared_statement; EXECUTE add_index; DEALLOCATE PREPARE add_index;

SET @constraintname = 'fk_refund_cancellation_unit';
SET @prepared_statement = (SELECT IF(
    (SELECT COUNT(*) FROM INFORMATION_SCHEMA.TABLE_CONSTRAINTS
     WHERE TABLE_SCHEMA = @dbname AND TABLE_NAME = @tablename AND CONSTRAINT_NAME = @constraintname) > 0,
    'SELECT 1',
    'ALTER TABLE booking_refunds ADD CONSTRAINT fk_refund_cancellation_unit FOREIGN KEY (cancellation_unit_id) REFERENCES booking_cancellation_units (id) ON UPDATE CASCADE ON DELETE RESTRICT'
));
PREPARE add_fk FROM @prepared_statement; EXECUTE add_fk; DEALLOCATE PREPARE add_fk;

-- 011: razorpay_unmatched_refund_events (exact original DDL)
CREATE TABLE IF NOT EXISTS razorpay_unmatched_refund_events (
    id BIGINT NOT NULL AUTO_INCREMENT,
    event_id VARCHAR(120) NOT NULL,
    provider_refund_id VARCHAR(100) NOT NULL,
    payment_id VARCHAR(100) NULL,
    amount_paise BIGINT NULL,
    currency VARCHAR(10) NULL,
    event_status VARCHAR(30) NULL,
    payload VARCHAR(1000) NULL,
    resolved BOOLEAN NOT NULL DEFAULT FALSE,
    received_at DATETIME(6) NOT NULL,
    PRIMARY KEY (id),
    UNIQUE KEY uk_unmatched_refund_event_id (event_id),
    KEY idx_unmatched_refund_lookup (provider_refund_id, resolved)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

-- 012: ticket_admissions (exact original DDL)
CREATE TABLE IF NOT EXISTS ticket_admissions (
    id BIGINT NOT NULL AUTO_INCREMENT,
    booking_id BIGINT NOT NULL,
    ticket_id BIGINT NOT NULL,
    cancellation_unit_id BIGINT NULL,
    seat_number VARCHAR(20) NOT NULL,
    show_id BIGINT NOT NULL,
    admission_key VARCHAR(128) NOT NULL,
    request_id VARCHAR(128) NULL,
    admitted_at DATETIME(6) NOT NULL,
    admitted_by_user_id BIGINT NOT NULL,
    created_at DATETIME(6) NOT NULL,
    PRIMARY KEY (id),
    UNIQUE KEY uk_ticket_admission_key (admission_key),
    UNIQUE KEY uk_ticket_admission_request (request_id),
    UNIQUE KEY uk_ticket_admission_seat (booking_id, seat_number),
    KEY idx_ticket_admission_booking (booking_id),
    KEY idx_ticket_admission_ticket (ticket_id),
    KEY idx_ticket_admission_show (show_id),
    CONSTRAINT fk_ticket_admission_booking FOREIGN KEY (booking_id)
        REFERENCES bookings (id) ON UPDATE CASCADE ON DELETE RESTRICT,
    CONSTRAINT fk_ticket_admission_ticket FOREIGN KEY (ticket_id)
        REFERENCES tickets (id) ON UPDATE CASCADE ON DELETE RESTRICT,
    CONSTRAINT fk_ticket_admission_unit FOREIGN KEY (cancellation_unit_id)
        REFERENCES booking_cancellation_units (id) ON UPDATE CASCADE ON DELETE RESTRICT,
    CONSTRAINT fk_ticket_admission_staff FOREIGN KEY (admitted_by_user_id)
        REFERENCES users (id) ON UPDATE CASCADE ON DELETE RESTRICT
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

-- 016: idx_shows_show_time_status
SET @tablename = 'shows';
SET @indexname = 'idx_shows_show_time_status';
SET @prepared_statement = (SELECT IF(
    (SELECT COUNT(*) FROM INFORMATION_SCHEMA.STATISTICS
     WHERE TABLE_SCHEMA = @dbname AND TABLE_NAME = @tablename AND INDEX_NAME = @indexname) > 0,
    'SELECT 1',
    'CREATE INDEX idx_shows_show_time_status ON shows (show_time, status)'
));
PREPARE add_retention_index FROM @prepared_statement;
EXECUTE add_retention_index;
DEALLOCATE PREPARE add_retention_index;

-- ============================================================
-- POST-VERIFICATION (read-only)
-- ============================================================

SELECT TABLE_NAME
FROM INFORMATION_SCHEMA.TABLES
WHERE TABLE_SCHEMA = @dbname
  AND TABLE_NAME IN ('booking_cancellation_units','booking_cancellations','booking_refunds',
                     'ticket_admissions','razorpay_unmatched_refund_events')
ORDER BY TABLE_NAME;

SELECT TABLE_NAME, COLUMN_NAME
FROM INFORMATION_SCHEMA.COLUMNS
WHERE TABLE_SCHEMA = @dbname
  AND TABLE_NAME = 'booking_cancellation_units'
  AND COLUMN_NAME IN ('refundable_amount_paise','version')
ORDER BY COLUMN_NAME;

SELECT CONSTRAINT_NAME
FROM INFORMATION_SCHEMA.TABLE_CONSTRAINTS
WHERE TABLE_SCHEMA = @dbname
  AND TABLE_NAME = 'booking_refunds'
  AND CONSTRAINT_NAME IN ('uk_refund_allocation_key','fk_refund_cancellation_unit');

SELECT CONSTRAINT_NAME
FROM INFORMATION_SCHEMA.TABLE_CONSTRAINTS
WHERE TABLE_SCHEMA = @dbname
  AND TABLE_NAME = 'ticket_admissions'
  AND CONSTRAINT_NAME = 'fk_ticket_admission_unit';

SELECT INDEX_NAME
FROM INFORMATION_SCHEMA.STATISTICS
WHERE TABLE_SCHEMA = @dbname
  AND TABLE_NAME = 'shows'
  AND INDEX_NAME = 'idx_shows_show_time_status';

SELECT COLUMN_NAME, COLUMN_TYPE, IS_NULLABLE, COLUMN_DEFAULT
FROM INFORMATION_SCHEMA.COLUMNS
WHERE TABLE_SCHEMA = @dbname
  AND TABLE_NAME = 'bookings'
  AND COLUMN_NAME IN ('captured_amount_paise','cancellation_status');

SELECT COLUMN_NAME, COLUMN_TYPE, IS_NULLABLE, COLUMN_DEFAULT
FROM INFORMATION_SCHEMA.COLUMNS
WHERE TABLE_SCHEMA = @dbname
  AND TABLE_NAME = 'tickets'
  AND COLUMN_NAME IN ('allocated_amount_paise','cancellation_id','seat_number');

-- ============================================================
-- POST-VERIFICATION: DUPLICATE CHECKS (011 / 012)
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

SELECT 'ticket_admissions uk_ticket_admission_seat' AS check_name,
       booking_id, seat_number, COUNT(*) AS copies
FROM ticket_admissions
GROUP BY booking_id, seat_number
HAVING COUNT(*) > 1;

-- ============================================================
-- POST-VERIFICATION: ORPHAN CHECKS
-- ============================================================

SELECT 'booking_cancellation_units.booking_id orphan' AS check_name, COUNT(*) AS orphan_count
FROM booking_cancellation_units cu
LEFT JOIN bookings b ON b.id = cu.booking_id
WHERE b.id IS NULL
UNION ALL
SELECT 'booking_cancellations.booking_id orphan', COUNT(*)
FROM booking_cancellations c
LEFT JOIN bookings b ON b.id = c.booking_id
WHERE b.id IS NULL
UNION ALL
SELECT 'booking_refunds.booking_id orphan', COUNT(*)
FROM booking_refunds r
LEFT JOIN bookings b ON b.id = r.booking_id
WHERE b.id IS NULL
UNION ALL
SELECT 'booking_refunds.cancellation_id orphan', COUNT(*)
FROM booking_refunds r
LEFT JOIN booking_cancellations c ON c.id = r.cancellation_id
WHERE c.id IS NULL
UNION ALL
SELECT 'booking_refunds.cancellation_unit_id orphan', COUNT(*)
FROM booking_refunds r
LEFT JOIN booking_cancellation_units u ON u.id = r.cancellation_unit_id
WHERE r.cancellation_unit_id IS NOT NULL AND u.id IS NULL
UNION ALL
SELECT 'ticket_admissions.booking_id orphan', COUNT(*)
FROM ticket_admissions a
LEFT JOIN bookings b ON b.id = a.booking_id
WHERE b.id IS NULL
UNION ALL
SELECT 'ticket_admissions.ticket_id orphan', COUNT(*)
FROM ticket_admissions a
LEFT JOIN tickets t ON t.id = a.ticket_id
WHERE t.id IS NULL
UNION ALL
SELECT 'ticket_admissions.cancellation_unit_id orphan', COUNT(*)
FROM ticket_admissions a
LEFT JOIN booking_cancellation_units u ON u.id = a.cancellation_unit_id
WHERE a.cancellation_unit_id IS NOT NULL AND u.id IS NULL
UNION ALL
SELECT 'ticket_admissions.show_id orphan', COUNT(*)
FROM ticket_admissions a
LEFT JOIN shows s ON s.id = a.show_id
WHERE s.id IS NULL
UNION ALL
SELECT 'ticket_admissions.admitted_by_user_id orphan', COUNT(*)
FROM ticket_admissions a
LEFT JOIN users u ON u.id = a.admitted_by_user_id
WHERE u.id IS NULL;

-- ============================================================
-- END OF TARGETED REPAIR
-- ============================================================