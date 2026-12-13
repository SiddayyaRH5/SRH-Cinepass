-- Social provider identities for Google / Apple sign-in.
-- Forward-only and idempotent. No DROP, TRUNCATE, DELETE or UPDATE.

CREATE TABLE IF NOT EXISTS user_social_identities (
    id BIGINT NOT NULL AUTO_INCREMENT,
    user_id BIGINT NOT NULL,
    provider VARCHAR(20) NOT NULL,
    provider_subject VARCHAR(191) NOT NULL,
    provider_email VARCHAR(320) NULL,
    email_verified BOOLEAN NOT NULL DEFAULT FALSE,
    created_at DATETIME(6) NOT NULL,
    updated_at DATETIME(6) NOT NULL,
    PRIMARY KEY (id),
    CONSTRAINT uk_user_social_provider_subject UNIQUE (provider, provider_subject),
    CONSTRAINT uk_user_social_user_provider UNIQUE (user_id, provider),
    CONSTRAINT fk_user_social_identity_user FOREIGN KEY (user_id) REFERENCES users (id)
        ON UPDATE CASCADE ON DELETE CASCADE
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

SET @has_idx = (SELECT COUNT(*) FROM information_schema.statistics
  WHERE table_schema=DATABASE() AND table_name='user_social_identities' AND index_name='idx_user_social_identity_user');
SET @stmt = IF(@has_idx=0, 'CREATE INDEX idx_user_social_identity_user ON user_social_identities (user_id)', 'SELECT 1');
PREPARE repair_stmt FROM @stmt; EXECUTE repair_stmt; DEALLOCATE PREPARE repair_stmt;

SET @has_idx = (SELECT COUNT(*) FROM information_schema.statistics
  WHERE table_schema=DATABASE() AND table_name='user_social_identities' AND index_name='idx_user_social_identity_provider_email');
SET @stmt = IF(@has_idx=0, 'CREATE INDEX idx_user_social_identity_provider_email ON user_social_identities (provider_email)', 'SELECT 1');
PREPARE repair_stmt FROM @stmt; EXECUTE repair_stmt; DEALLOCATE PREPARE repair_stmt;
