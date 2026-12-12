-- Forward-only repair for the audience review schema.
--
-- Production recorded 020_audience_reviews as applied, but Hibernate startup
-- validation reported:
--   Schema validation: missing table [movie_review_moderation_history]
--
-- 020 is immutable and is never edited here. This migration re-asserts its
-- idempotent table definitions so a partially missing review schema is
-- completed without touching existing rows, then guarantees the supporting
-- index and foreign keys of the moderation history table.
--
-- Safe to re-run: every statement is CREATE TABLE IF NOT EXISTS or guarded by
-- an INFORMATION_SCHEMA check. No DROP, TRUNCATE, DELETE or UPDATE.

CREATE TABLE IF NOT EXISTS movie_reviews (
    id BIGINT NOT NULL AUTO_INCREMENT,
    movie_id BIGINT NOT NULL,
    user_id BIGINT NOT NULL,
    booking_id BIGINT NULL,
    overall_rating INT NOT NULL,
    story_rating INT NULL,
    acting_rating INT NULL,
    direction_rating INT NULL,
    visuals_rating INT NULL,
    music_rating INT NULL,
    review_text VARCHAR(2000) NULL,
    spoiler BOOLEAN NOT NULL DEFAULT FALSE,
    status VARCHAR(20) NOT NULL DEFAULT 'PENDING',
    verified_attendance BOOLEAN NOT NULL DEFAULT FALSE,
    created_at DATETIME(6) NOT NULL,
    updated_at DATETIME(6) NOT NULL,
    PRIMARY KEY (id),
    UNIQUE KEY uk_movie_review_user_movie (user_id, movie_id),
    KEY idx_movie_review_public (movie_id, status, created_at),
    KEY idx_movie_review_user (user_id, created_at),
    KEY idx_movie_review_booking (booking_id),
    CONSTRAINT chk_movie_review_rating CHECK (overall_rating BETWEEN 1 AND 5),
    CONSTRAINT chk_movie_review_story CHECK (story_rating IS NULL OR story_rating BETWEEN 1 AND 5),
    CONSTRAINT chk_movie_review_acting CHECK (acting_rating IS NULL OR acting_rating BETWEEN 1 AND 5),
    CONSTRAINT chk_movie_review_direction CHECK (direction_rating IS NULL OR direction_rating BETWEEN 1 AND 5),
    CONSTRAINT chk_movie_review_visuals CHECK (visuals_rating IS NULL OR visuals_rating BETWEEN 1 AND 5),
    CONSTRAINT chk_movie_review_music CHECK (music_rating IS NULL OR music_rating BETWEEN 1 AND 5),
    CONSTRAINT fk_movie_review_user FOREIGN KEY (user_id)
        REFERENCES users (id) ON UPDATE CASCADE ON DELETE RESTRICT,
    CONSTRAINT fk_movie_review_booking FOREIGN KEY (booking_id)
        REFERENCES bookings (id) ON UPDATE CASCADE ON DELETE RESTRICT
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

CREATE TABLE IF NOT EXISTS movie_review_votes (
    id BIGINT NOT NULL AUTO_INCREMENT,
    review_id BIGINT NOT NULL,
    user_id BIGINT NOT NULL,
    created_at DATETIME(6) NOT NULL,
    PRIMARY KEY (id),
    UNIQUE KEY uk_movie_review_vote_user (review_id, user_id),
    KEY idx_movie_review_vote_user (user_id),
    CONSTRAINT fk_movie_review_vote_review FOREIGN KEY (review_id)
        REFERENCES movie_reviews (id) ON UPDATE CASCADE ON DELETE CASCADE,
    CONSTRAINT fk_movie_review_vote_user FOREIGN KEY (user_id)
        REFERENCES users (id) ON UPDATE CASCADE ON DELETE RESTRICT
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

CREATE TABLE IF NOT EXISTS movie_review_reports (
    id BIGINT NOT NULL AUTO_INCREMENT,
    review_id BIGINT NOT NULL,
    user_id BIGINT NOT NULL,
    reason VARCHAR(40) NOT NULL,
    details VARCHAR(500) NULL,
    status VARCHAR(20) NOT NULL DEFAULT 'OPEN',
    created_at DATETIME(6) NOT NULL,
    resolved_at DATETIME(6) NULL,
    resolved_by_user_id BIGINT NULL,
    PRIMARY KEY (id),
    UNIQUE KEY uk_movie_review_report_user (review_id, user_id),
    KEY idx_movie_review_report_queue (status, created_at),
    CONSTRAINT fk_movie_review_report_review FOREIGN KEY (review_id)
        REFERENCES movie_reviews (id) ON UPDATE CASCADE ON DELETE CASCADE,
    CONSTRAINT fk_movie_review_report_user FOREIGN KEY (user_id)
        REFERENCES users (id) ON UPDATE CASCADE ON DELETE RESTRICT,
    CONSTRAINT fk_movie_review_report_resolver FOREIGN KEY (resolved_by_user_id)
        REFERENCES users (id) ON UPDATE CASCADE ON DELETE RESTRICT
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

CREATE TABLE IF NOT EXISTS movie_review_moderation_history (
    id BIGINT NOT NULL AUTO_INCREMENT,
    review_id BIGINT NOT NULL,
    actor_user_id BIGINT NOT NULL,
    previous_status VARCHAR(20) NOT NULL,
    new_status VARCHAR(20) NOT NULL,
    reason VARCHAR(500) NULL,
    created_at DATETIME(6) NOT NULL,
    PRIMARY KEY (id),
    KEY idx_movie_review_moderation_review (review_id, created_at),
    CONSTRAINT fk_movie_review_moderation_review FOREIGN KEY (review_id)
        REFERENCES movie_reviews (id) ON UPDATE CASCADE ON DELETE CASCADE,
    CONSTRAINT fk_movie_review_moderation_actor FOREIGN KEY (actor_user_id)
        REFERENCES users (id) ON UPDATE CASCADE ON DELETE RESTRICT
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

-- Supporting index (only when absent).
SET @has_index = (
    SELECT COUNT(*) FROM information_schema.statistics
    WHERE table_schema = DATABASE()
      AND table_name = 'movie_review_moderation_history'
      AND index_name = 'idx_movie_review_moderation_review');
SET @stmt = IF(@has_index = 0,
    'ALTER TABLE movie_review_moderation_history ADD INDEX idx_movie_review_moderation_review (review_id, created_at)',
    'SELECT 1');
PREPARE repair_stmt FROM @stmt;
EXECUTE repair_stmt;
DEALLOCATE PREPARE repair_stmt;

-- Review foreign key (only when absent).
SET @has_review_fk = (
    SELECT COUNT(*) FROM information_schema.table_constraints
    WHERE constraint_schema = DATABASE()
      AND table_name = 'movie_review_moderation_history'
      AND constraint_name = 'fk_movie_review_moderation_review');
SET @stmt = IF(@has_review_fk = 0,
    'ALTER TABLE movie_review_moderation_history ADD CONSTRAINT fk_movie_review_moderation_review FOREIGN KEY (review_id) REFERENCES movie_reviews (id) ON UPDATE CASCADE ON DELETE CASCADE',
    'SELECT 1');
PREPARE repair_stmt FROM @stmt;
EXECUTE repair_stmt;
DEALLOCATE PREPARE repair_stmt;

-- Actor foreign key (only when absent).
SET @has_actor_fk = (
    SELECT COUNT(*) FROM information_schema.table_constraints
    WHERE constraint_schema = DATABASE()
      AND table_name = 'movie_review_moderation_history'
      AND constraint_name = 'fk_movie_review_moderation_actor');
SET @stmt = IF(@has_actor_fk = 0,
    'ALTER TABLE movie_review_moderation_history ADD CONSTRAINT fk_movie_review_moderation_actor FOREIGN KEY (actor_user_id) REFERENCES users (id) ON UPDATE CASCADE ON DELETE RESTRICT',
    'SELECT 1');
PREPARE repair_stmt FROM @stmt;
EXECUTE repair_stmt;
DEALLOCATE PREPARE repair_stmt;
