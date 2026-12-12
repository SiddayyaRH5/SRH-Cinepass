-- Forward-only repair for the user seat preference schema.
--
-- Production recorded 021_user_seat_preferences as applied, but Hibernate
-- startup validation reported:
--   Schema validation: missing table [user_seat_preferences]
--
-- 021 is immutable and is never edited here. This migration re-asserts its
-- idempotent table definition so a partially missing preference schema is
-- completed without touching existing rows, then guarantees the supporting
-- unique key, index and foreign key.
--
-- Safe to re-run: every statement is CREATE TABLE IF NOT EXISTS or guarded by
-- an INFORMATION_SCHEMA check. No DROP, TRUNCATE, DELETE or UPDATE.

CREATE TABLE IF NOT EXISTS user_seat_preferences (
    id BIGINT NOT NULL AUTO_INCREMENT,
    user_id BIGINT NOT NULL,
    preferred_viewing_area VARCHAR(50) NULL,
    preferred_seat_category VARCHAR(50) NULL,
    budget_preference DOUBLE NULL,
    group_seating_preference BOOLEAN NOT NULL DEFAULT FALSE,
    accessibility_needed BOOLEAN NOT NULL DEFAULT FALSE,
    created_at DATETIME(6) NOT NULL,
    updated_at DATETIME(6) NOT NULL,
    PRIMARY KEY (id),
    UNIQUE KEY uk_user_seat_preferences_user (user_id),
    KEY idx_user_seat_preferences_user (user_id),
    CONSTRAINT fk_user_seat_preferences_user FOREIGN KEY (user_id)
        REFERENCES users (id) ON UPDATE CASCADE ON DELETE CASCADE
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

-- Unique key (only when absent).
SET @has_unique = (
    SELECT COUNT(*) FROM information_schema.statistics
    WHERE table_schema = DATABASE()
      AND table_name = 'user_seat_preferences'
      AND index_name = 'uk_user_seat_preferences_user');
SET @stmt = IF(@has_unique = 0,
    'ALTER TABLE user_seat_preferences ADD UNIQUE KEY uk_user_seat_preferences_user (user_id)',
    'SELECT 1');
PREPARE repair_stmt FROM @stmt;
EXECUTE repair_stmt;
DEALLOCATE PREPARE repair_stmt;

-- Lookup index (only when absent).
SET @has_index = (
    SELECT COUNT(*) FROM information_schema.statistics
    WHERE table_schema = DATABASE()
      AND table_name = 'user_seat_preferences'
      AND index_name = 'idx_user_seat_preferences_user');
SET @stmt = IF(@has_index = 0,
    'ALTER TABLE user_seat_preferences ADD INDEX idx_user_seat_preferences_user (user_id)',
    'SELECT 1');
PREPARE repair_stmt FROM @stmt;
EXECUTE repair_stmt;
DEALLOCATE PREPARE repair_stmt;

-- Owner foreign key (only when absent).
SET @has_fk = (
    SELECT COUNT(*) FROM information_schema.table_constraints
    WHERE constraint_schema = DATABASE()
      AND table_name = 'user_seat_preferences'
      AND constraint_name = 'fk_user_seat_preferences_user');
SET @stmt = IF(@has_fk = 0,
    'ALTER TABLE user_seat_preferences ADD CONSTRAINT fk_user_seat_preferences_user FOREIGN KEY (user_id) REFERENCES users (id) ON UPDATE CASCADE ON DELETE CASCADE',
    'SELECT 1');
PREPARE repair_stmt FROM @stmt;
EXECUTE repair_stmt;
DEALLOCATE PREPARE repair_stmt;
