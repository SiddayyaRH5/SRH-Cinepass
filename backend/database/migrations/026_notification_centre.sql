-- Notification centre: in-app notifications and per-user preferences.
--
-- Forward-only and idempotent. Notifications reference the owning user and are
-- removed with the account. dedupe_key makes event-driven creation idempotent
-- (webhook retries, scheduler restarts, concurrent instances).
-- No DROP, TRUNCATE, DELETE or UPDATE.

CREATE TABLE IF NOT EXISTS user_notifications (
    id BIGINT NOT NULL AUTO_INCREMENT,
    user_id BIGINT NOT NULL,
    title VARCHAR(150) NOT NULL,
    message VARCHAR(500) NOT NULL,
    notification_type VARCHAR(40) NOT NULL,
    category VARCHAR(30) NOT NULL,
    reference_type VARCHAR(30) NULL,
    reference_id VARCHAR(64) NULL,
    action_url VARCHAR(255) NULL,
    is_read BOOLEAN NOT NULL DEFAULT FALSE,
    read_at DATETIME(6) NULL,
    created_at DATETIME(6) NOT NULL,
    expires_at DATETIME(6) NULL,
    dedupe_key VARCHAR(120) NULL,
    metadata VARCHAR(500) NULL,
    PRIMARY KEY (id),
    UNIQUE KEY uk_user_notification_dedupe (dedupe_key),
    KEY idx_user_notification_user_created (user_id, created_at),
    KEY idx_user_notification_user_read (user_id, is_read),
    KEY idx_user_notification_category (user_id, category, created_at),
    CONSTRAINT fk_user_notification_user FOREIGN KEY (user_id)
        REFERENCES users (id) ON UPDATE CASCADE ON DELETE CASCADE
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

CREATE TABLE IF NOT EXISTS notification_preferences (
    id BIGINT NOT NULL AUTO_INCREMENT,
    user_id BIGINT NOT NULL,
    booking_notifications_enabled BOOLEAN NOT NULL DEFAULT TRUE,
    payment_notifications_enabled BOOLEAN NOT NULL DEFAULT TRUE,
    show_reminders_enabled BOOLEAN NOT NULL DEFAULT TRUE,
    watchlist_notifications_enabled BOOLEAN NOT NULL DEFAULT TRUE,
    reward_notifications_enabled BOOLEAN NOT NULL DEFAULT TRUE,
    promotional_notifications_enabled BOOLEAN NOT NULL DEFAULT FALSE,
    email_notifications_enabled BOOLEAN NOT NULL DEFAULT TRUE,
    updated_at DATETIME(6) NOT NULL,
    PRIMARY KEY (id),
    UNIQUE KEY uk_notification_pref_user (user_id),
    CONSTRAINT fk_notification_pref_user FOREIGN KEY (user_id)
        REFERENCES users (id) ON UPDATE CASCADE ON DELETE CASCADE
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

-- The reminder scheduler ranges over shows.show_time; the existing indexes are
-- keyed by movie/theatre, so add a dedicated range index when absent.
SET @has_idx = (SELECT COUNT(*) FROM information_schema.statistics
  WHERE table_schema=DATABASE() AND table_name='shows' AND index_name='idx_shows_show_time');
SET @stmt = IF(@has_idx=0, 'ALTER TABLE shows ADD INDEX idx_shows_show_time (show_time)', 'SELECT 1');
PREPARE repair_stmt FROM @stmt; EXECUTE repair_stmt; DEALLOCATE PREPARE repair_stmt;
