-- ============================================================
-- SRH CinePass Phase 30B — refund integrity hardening
--
-- Additive and safe for existing records. No existing value is
-- updated or deleted. Hibernate ddl-auto=update does not execute
-- migrations; apply manually to a verified isolated database only.
-- Never run this file against Aiven/production from a local session.
-- ============================================================

SET @dbname = DATABASE();

-- ------------------------------------------------------------
-- Seat-level refund allocation and optimistic guard.
-- Existing units keep refundable_amount_paise = 0 and are routed
-- to manual review by the service (no unsafe guessed allocation).
-- ------------------------------------------------------------
SET @tablename = 'booking_cancellation_units';

SET @columnname = 'refundable_amount_paise';
SET @prepared_statement = (SELECT IF(
    (SELECT COUNT(*) FROM INFORMATION_SCHEMA.COLUMNS
     WHERE TABLE_SCHEMA = @dbname AND TABLE_NAME = @tablename
       AND COLUMN_NAME = @columnname) > 0,
    'SELECT 1',
    'ALTER TABLE booking_cancellation_units ADD COLUMN refundable_amount_paise BIGINT NOT NULL DEFAULT 0'
));
PREPARE alter_units FROM @prepared_statement; EXECUTE alter_units; DEALLOCATE PREPARE alter_units;

SET @columnname = 'version';
SET @prepared_statement = (SELECT IF(
    (SELECT COUNT(*) FROM INFORMATION_SCHEMA.COLUMNS
     WHERE TABLE_SCHEMA = @dbname AND TABLE_NAME = @tablename
       AND COLUMN_NAME = @columnname) > 0,
    'SELECT 1',
    'ALTER TABLE booking_cancellation_units ADD COLUMN version BIGINT NOT NULL DEFAULT 0'
));
PREPARE alter_units FROM @prepared_statement; EXECUTE alter_units; DEALLOCATE PREPARE alter_units;

-- ------------------------------------------------------------
-- One immutable financial allocation per seat, plus retry audit.
-- ------------------------------------------------------------
SET @tablename = 'booking_refunds';

SET @columnname = 'allocation_key';
SET @prepared_statement = (SELECT IF(
    (SELECT COUNT(*) FROM INFORMATION_SCHEMA.COLUMNS
     WHERE TABLE_SCHEMA = @dbname AND TABLE_NAME = @tablename
       AND COLUMN_NAME = @columnname) > 0,
    'SELECT 1',
    'ALTER TABLE booking_refunds ADD COLUMN allocation_key VARCHAR(128) NULL'
));
PREPARE alter_refunds FROM @prepared_statement; EXECUTE alter_refunds; DEALLOCATE PREPARE alter_refunds;

SET @columnname = 'attempt_count';
SET @prepared_statement = (SELECT IF(
    (SELECT COUNT(*) FROM INFORMATION_SCHEMA.COLUMNS
     WHERE TABLE_SCHEMA = @dbname AND TABLE_NAME = @tablename
       AND COLUMN_NAME = @columnname) > 0,
    'SELECT 1',
    'ALTER TABLE booking_refunds ADD COLUMN attempt_count INT NOT NULL DEFAULT 0'
));
PREPARE alter_refunds FROM @prepared_statement; EXECUTE alter_refunds; DEALLOCATE PREPARE alter_refunds;

SET @columnname = 'last_attempt_at';
SET @prepared_statement = (SELECT IF(
    (SELECT COUNT(*) FROM INFORMATION_SCHEMA.COLUMNS
     WHERE TABLE_SCHEMA = @dbname AND TABLE_NAME = @tablename
       AND COLUMN_NAME = @columnname) > 0,
    'SELECT 1',
    'ALTER TABLE booking_refunds ADD COLUMN last_attempt_at DATETIME(6) NULL'
));
PREPARE alter_refunds FROM @prepared_statement; EXECUTE alter_refunds; DEALLOCATE PREPARE alter_refunds;

SET @indexname = 'uk_refund_allocation_key';
SET @prepared_statement = (SELECT IF(
    (SELECT COUNT(*) FROM INFORMATION_SCHEMA.STATISTICS
     WHERE TABLE_SCHEMA = @dbname AND TABLE_NAME = @tablename
       AND INDEX_NAME = @indexname) > 0,
    'SELECT 1',
    'ALTER TABLE booking_refunds ADD CONSTRAINT uk_refund_allocation_key UNIQUE (allocation_key)'
));
PREPARE add_index FROM @prepared_statement; EXECUTE add_index; DEALLOCATE PREPARE add_index;

SET @constraintname = 'fk_refund_cancellation_unit';
SET @prepared_statement = (SELECT IF(
    (SELECT COUNT(*) FROM INFORMATION_SCHEMA.TABLE_CONSTRAINTS
     WHERE TABLE_SCHEMA = @dbname AND TABLE_NAME = @tablename
       AND CONSTRAINT_NAME = @constraintname) > 0,
    'SELECT 1',
    'ALTER TABLE booking_refunds ADD CONSTRAINT fk_refund_cancellation_unit FOREIGN KEY (cancellation_unit_id) REFERENCES booking_cancellation_units (id) ON UPDATE CASCADE ON DELETE RESTRICT'
));
PREPARE add_fk FROM @prepared_statement; EXECUTE add_fk; DEALLOCATE PREPARE add_fk;

-- ------------------------------------------------------------
-- Durable hold for signed refund webhooks that arrive before the
-- provider refund id is persisted. event_id is the dedupe key.
-- ------------------------------------------------------------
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
