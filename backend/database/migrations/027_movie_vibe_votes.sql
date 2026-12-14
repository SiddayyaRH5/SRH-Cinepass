-- CinePass Vibe: one verified audience verdict per customer and movie.
CREATE TABLE IF NOT EXISTS movie_vibe_votes (
    id BIGINT NOT NULL AUTO_INCREMENT,
    movie_id BIGINT NOT NULL,
    user_id BIGINT NOT NULL,
    booking_id BIGINT NOT NULL,
    verdict VARCHAR(20) NOT NULL,
    created_at DATETIME(6) NOT NULL,
    updated_at DATETIME(6) NOT NULL,
    PRIMARY KEY (id),
    UNIQUE KEY uk_movie_vibe_user_movie (user_id, movie_id),
    KEY idx_movie_vibe_movie_verdict (movie_id, verdict),
    KEY idx_movie_vibe_booking (booking_id),
    CONSTRAINT fk_movie_vibe_movie FOREIGN KEY (movie_id)
        REFERENCES movie (id) ON UPDATE CASCADE ON DELETE RESTRICT,
    CONSTRAINT fk_movie_vibe_user FOREIGN KEY (user_id)
        REFERENCES users (id) ON UPDATE CASCADE ON DELETE RESTRICT,
    CONSTRAINT fk_movie_vibe_booking FOREIGN KEY (booking_id)
        REFERENCES bookings (id) ON UPDATE CASCADE ON DELETE RESTRICT,
    CONSTRAINT chk_movie_vibe_verdict CHECK (verdict IN ('SKIP','TIMEPASS','GO_FOR_IT','PERFECTION'))
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;