-- ============================================================
-- SRH CinePass - widen pending-registration password hash storage
--
-- New registration hashes use Argon2id, whose encoded value is
-- longer than the original VARCHAR(100) column sized for BCrypt
-- (typically ~97-107 characters). Widen the nullable column so
-- signup can persist the pending password hash before the email
-- code is verified.
--
-- Idempotent: MODIFY COLUMN to the same wider definition is a
-- no-op on MySQL and preserves all existing rows.
-- ============================================================

ALTER TABLE email_otp_challenges
    MODIFY COLUMN registration_password_hash VARCHAR(255) NULL;
