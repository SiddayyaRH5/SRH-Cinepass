-- Audience reviews retain their catalogue ID independently of movie-row
-- retention. User and booking references remain constrained.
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
