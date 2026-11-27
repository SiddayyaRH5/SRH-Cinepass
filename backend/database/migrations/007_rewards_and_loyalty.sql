-- ============================================================
-- SRH CinePass rewards and loyalty
--
-- Additive and idempotent. New tables plus nullable reward
-- columns on bookings. No existing row is modified or deleted.
-- Aiven MySQL 8 / InnoDB compatible.
-- ============================================================

CREATE TABLE IF NOT EXISTS reward_accounts (
    id BIGINT NOT NULL AUTO_INCREMENT,
    user_id BIGINT NOT NULL,
    available_points INT NOT NULL DEFAULT 0,
    reserved_points INT NOT NULL DEFAULT 0,
    lifetime_points INT NOT NULL DEFAULT 0,
    redeemed_points INT NOT NULL DEFAULT 0,
    tier VARCHAR(20) NOT NULL DEFAULT 'BRONZE',
    referral_code VARCHAR(20) NULL,
    created_at DATETIME(6) NOT NULL,
    updated_at DATETIME(6) NOT NULL,
    PRIMARY KEY (id),
    UNIQUE KEY uk_reward_accounts_user (user_id),
    UNIQUE KEY uk_reward_accounts_referral_code (referral_code)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

CREATE TABLE IF NOT EXISTS reward_transactions (
    id BIGINT NOT NULL AUTO_INCREMENT,
    user_id BIGINT NOT NULL,
    type VARCHAR(30) NOT NULL,
    points INT NOT NULL,
    balance_after INT NOT NULL,
    reason VARCHAR(255) NULL,
    reference_type VARCHAR(30) NULL,
    reference_id VARCHAR(64) NULL,
    idempotency_key VARCHAR(128) NULL,
    created_at DATETIME(6) NOT NULL,
    PRIMARY KEY (id),
    UNIQUE KEY uk_reward_transactions_idempotency (idempotency_key),
    KEY idx_reward_transactions_user (user_id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

CREATE TABLE IF NOT EXISTS reward_coupons (
    id BIGINT NOT NULL AUTO_INCREMENT,
    code VARCHAR(40) NOT NULL,
    description VARCHAR(255) NULL,
    discount_type VARCHAR(20) NOT NULL,
    discount_value DOUBLE NOT NULL,
    min_booking_amount DOUBLE NULL,
    max_discount DOUBLE NULL,
    points_cost INT NOT NULL DEFAULT 0,
    expires_at DATETIME(6) NULL,
    max_redemptions INT NULL,
    current_redemptions INT NOT NULL DEFAULT 0,
    active TINYINT(1) NOT NULL DEFAULT 1,
    created_at DATETIME(6) NOT NULL,
    PRIMARY KEY (id),
    UNIQUE KEY uk_reward_coupons_code (code)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

CREATE TABLE IF NOT EXISTS reward_redemptions (
    id BIGINT NOT NULL AUTO_INCREMENT,
    user_id BIGINT NOT NULL,
    points_spent INT NOT NULL,
    discount_amount DOUBLE NOT NULL,
    status VARCHAR(20) NOT NULL,
    booking_id BIGINT NULL,
    coupon_code VARCHAR(40) NULL,
    idempotency_key VARCHAR(128) NULL,
    expires_at DATETIME(6) NULL,
    created_at DATETIME(6) NOT NULL,
    updated_at DATETIME(6) NOT NULL,
    PRIMARY KEY (id),
    UNIQUE KEY uk_reward_redemptions_idempotency (idempotency_key),
    KEY idx_reward_redemptions_user (user_id),
    KEY idx_reward_redemptions_booking (booking_id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

CREATE TABLE IF NOT EXISTS referrals (
    id BIGINT NOT NULL AUTO_INCREMENT,
    referrer_user_id BIGINT NOT NULL,
    referee_user_id BIGINT NOT NULL,
    code VARCHAR(20) NOT NULL,
    status VARCHAR(20) NOT NULL,
    qualifying_booking_id BIGINT NULL,
    reward_points INT NOT NULL DEFAULT 0,
    created_at DATETIME(6) NOT NULL,
    qualified_at DATETIME(6) NULL,
    PRIMARY KEY (id),
    UNIQUE KEY uk_referrals_referee (referee_user_id),
    KEY idx_referrals_referrer (referrer_user_id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

-- Additive reward columns on bookings (nullable for legacy rows).
SET @dbname = DATABASE();

SET @tablename = 'bookings';
SET @columnname = 'reward_points_used';
SET @prepared = (SELECT IF(
    (SELECT COUNT(*) FROM INFORMATION_SCHEMA.COLUMNS WHERE TABLE_SCHEMA=@dbname AND TABLE_NAME=@tablename AND COLUMN_NAME=@columnname) > 0,
    'SELECT 1',
    'ALTER TABLE bookings ADD COLUMN reward_points_used INT NULL'));
PREPARE stmt FROM @prepared; EXECUTE stmt; DEALLOCATE PREPARE stmt;

SET @columnname = 'reward_discount_amount';
SET @prepared = (SELECT IF(
    (SELECT COUNT(*) FROM INFORMATION_SCHEMA.COLUMNS WHERE TABLE_SCHEMA=@dbname AND TABLE_NAME=@tablename AND COLUMN_NAME=@columnname) > 0,
    'SELECT 1',
    'ALTER TABLE bookings ADD COLUMN reward_discount_amount DOUBLE NULL'));
PREPARE stmt FROM @prepared; EXECUTE stmt; DEALLOCATE PREPARE stmt;

SET @columnname = 'reward_redemption_id';
SET @prepared = (SELECT IF(
    (SELECT COUNT(*) FROM INFORMATION_SCHEMA.COLUMNS WHERE TABLE_SCHEMA=@dbname AND TABLE_NAME=@tablename AND COLUMN_NAME=@columnname) > 0,
    'SELECT 1',
    'ALTER TABLE bookings ADD COLUMN reward_redemption_id BIGINT NULL'));
PREPARE stmt FROM @prepared; EXECUTE stmt; DEALLOCATE PREPARE stmt;

SET @columnname = 'reward_coupon_code';
SET @prepared = (SELECT IF(
    (SELECT COUNT(*) FROM INFORMATION_SCHEMA.COLUMNS WHERE TABLE_SCHEMA=@dbname AND TABLE_NAME=@tablename AND COLUMN_NAME=@columnname) > 0,
    'SELECT 1',
    'ALTER TABLE bookings ADD COLUMN reward_coupon_code VARCHAR(40) NULL'));
PREPARE stmt FROM @prepared; EXECUTE stmt; DEALLOCATE PREPARE stmt;