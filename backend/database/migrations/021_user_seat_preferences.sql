-- One optional, non-sensitive preference row per CinePass customer.
-- Matches UserSeatPreference and the existing users.id BIGINT identity key.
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
