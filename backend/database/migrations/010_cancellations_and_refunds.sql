-- ============================================================
-- SRH CinePass ticket cancellation + Razorpay refunds
--
-- Additive and idempotent. No existing row is modified or deleted.
-- Aiven MySQL 8 / InnoDB compatible. Manual application is required;
-- Hibernate ddl-auto=update does not execute this file.
-- ============================================================

SET @dbname = DATABASE();

-- bookings: captured amount and logical cancellation state.
SET @tablename = 'bookings';

SET @columnname = 'captured_amount_paise';
SET @prepared_statement = (SELECT IF(
    (SELECT COUNT(*) FROM INFORMATION_SCHEMA.COLUMNS
     WHERE TABLE_SCHEMA = @dbname AND TABLE_NAME = @tablename
       AND COLUMN_NAME = @columnname) > 0,
    'SELECT 1',
    'ALTER TABLE bookings ADD COLUMN captured_amount_paise BIGINT NULL'
));
PREPARE alter_bookings FROM @prepared_statement; EXECUTE alter_bookings; DEALLOCATE PREPARE alter_bookings;

SET @columnname = 'cancellation_status';
SET @prepared_statement = (SELECT IF(
    (SELECT COUNT(*) FROM INFORMATION_SCHEMA.COLUMNS
     WHERE TABLE_SCHEMA = @dbname AND TABLE_NAME = @tablename
       AND COLUMN_NAME = @columnname) > 0,
    'SELECT 1',
    "ALTER TABLE bookings ADD COLUMN cancellation_status VARCHAR(20) NOT NULL DEFAULT 'NONE'"
));
PREPARE alter_bookings FROM @prepared_statement; EXECUTE alter_bookings; DEALLOCATE PREPARE alter_bookings;

-- tickets: persisted original payment allocation and cancellation state.
SET @tablename = 'tickets';

SET @columnname = 'allocated_amount_paise';
SET @prepared_statement = (SELECT IF(
    (SELECT COUNT(*) FROM INFORMATION_SCHEMA.COLUMNS
     WHERE TABLE_SCHEMA = @dbname AND TABLE_NAME = @tablename
       AND COLUMN_NAME = @columnname) > 0,
    'SELECT 1',
    'ALTER TABLE tickets ADD COLUMN allocated_amount_paise BIGINT NULL'
));
PREPARE alter_tickets FROM @prepared_statement; EXECUTE alter_tickets; DEALLOCATE PREPARE alter_tickets;

SET @columnname = 'cancellation_id';
SET @prepared_statement = (SELECT IF(
    (SELECT COUNT(*) FROM INFORMATION_SCHEMA.COLUMNS
     WHERE TABLE_SCHEMA = @dbname AND TABLE_NAME = @tablename
       AND COLUMN_NAME = @columnname) > 0,
    'SELECT 1',
    'ALTER TABLE tickets ADD COLUMN cancellation_id BIGINT NULL'
));
PREPARE alter_tickets FROM @prepared_statement; EXECUTE alter_tickets; DEALLOCATE PREPARE alter_tickets;

SET @columnname = 'seat_number';
SET @prepared_statement = (SELECT IF(
    (SELECT COUNT(*) FROM INFORMATION_SCHEMA.COLUMNS
     WHERE TABLE_SCHEMA = @dbname AND TABLE_NAME = @tablename
       AND COLUMN_NAME = @columnname) > 0,
    'SELECT 1',
    'ALTER TABLE tickets ADD COLUMN seat_number VARCHAR(20) NULL'
));
PREPARE alter_tickets FROM @prepared_statement; EXECUTE alter_tickets; DEALLOCATE PREPARE alter_tickets;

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
