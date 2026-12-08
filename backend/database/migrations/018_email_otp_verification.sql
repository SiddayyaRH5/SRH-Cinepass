-- ============================================================
-- SRH CinePass - email OTP verification
--
-- Additive and idempotent. This migration adds the MySQL-backed
-- storage for the two email OTP flows:
--   * registration confirmation before an account is created
--   * forgotten-password recovery
--
-- Only a cryptographic hash of the six-digit code is stored. The
-- plaintext code never reaches the database. Registration stores the
-- already-BCrypt-hashed password, never the plaintext password.
--
-- There is one challenge row per email address. The purpose column records
-- which flow currently owns the row, so the five-sends-per-email-per-hour
-- quota is shared across registration and password recovery instead of
-- being doubled by having two independent rows.
--
-- users.token_version lets a password reset invalidate every JWT that
-- was issued before the reset. Existing rows receive 0, and existing
-- tokens without the claim are treated as version 0, so sessions that
-- were valid before this migration remain valid until a reset.
--
-- No row is deleted, no column is dropped and no foreign key check is
-- disabled by this migration.
-- ============================================================

SET @dbname = DATABASE();
SET @tablename = 'users';

SET @columnname = 'token_version';
SET @prepared_statement = (SELECT IF(
    (SELECT COUNT(*) FROM INFORMATION_SCHEMA.COLUMNS
     WHERE TABLE_SCHEMA = @dbname AND TABLE_NAME = @tablename
       AND COLUMN_NAME = @columnname) > 0,
    'SELECT 1',
    'ALTER TABLE users ADD COLUMN token_version BIGINT NOT NULL DEFAULT 0'
));
PREPARE add_token_version FROM @prepared_statement;
EXECUTE add_token_version;
DEALLOCATE PREPARE add_token_version;

CREATE TABLE IF NOT EXISTS email_otp_challenges (
    id BIGINT NOT NULL AUTO_INCREMENT,
    challenge_id VARCHAR(36) NOT NULL,
    email VARCHAR(255) NOT NULL,
    purpose VARCHAR(20) NOT NULL,
    otp_hash VARCHAR(64) NOT NULL,
    status VARCHAR(20) NOT NULL DEFAULT 'ACTIVE',
    attempts INT NOT NULL DEFAULT 0,
    registration_name VARCHAR(255) NULL,
    registration_role VARCHAR(20) NULL,
    registration_password_hash VARCHAR(100) NULL,
    expires_at DATETIME(6) NOT NULL,
    created_at DATETIME(6) NOT NULL,
    last_sent_at DATETIME(6) NOT NULL,
    window_started_at DATETIME(6) NOT NULL,
    send_count INT NOT NULL DEFAULT 0,
    consumed_at DATETIME(6) NULL,
    PRIMARY KEY (id),
    UNIQUE KEY uk_email_otp_challenge_id (challenge_id),
    UNIQUE KEY uk_email_otp_email (email),
    KEY idx_email_otp_expires (expires_at)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;
