-- ============================================================
-- SRH CinePass explainable movie recommendations
--
-- Additive and idempotent. It creates two new tables and never
-- alters, drops or truncates an existing table. No movie, show,
-- booking, ticket, seat, payment or user row is modified.
--
-- The application also uses Hibernate's additive schema update
-- (spring.jpa.hibernate.ddl-auto=update). This file exists for
-- review, for fresh managed databases, and for environments
-- where DDL is applied manually before deployment.
--
-- Aiven MySQL 8 / InnoDB compatible:
--   * both tables have an explicit primary key;
--   * no foreign keys are declared, so archiving or deleting a
--     movie can never cascade into a customer's history;
--   * the longest indexed column is VARCHAR(20);
--   * all timestamps use DATETIME(6), matching the existing
--     tables and the Hibernate MySQL dialect.
-- ============================================================

-- ------------------------------------------------------------
-- movie_interactions
--
-- One row per (user, movie, interaction type). The unique key is
-- the idempotency guarantee: repeating a like, a watchlist add or
-- a view can never create a duplicate row. A VIEW increments
-- view_count instead.
--
-- user_id and movie_id are intentionally plain BIGINT values, not
-- foreign keys. Recommendation history must survive movie
-- archival and any future user cleanup.
-- ------------------------------------------------------------

CREATE TABLE IF NOT EXISTS movie_interactions (
    id BIGINT NOT NULL AUTO_INCREMENT,

    user_id BIGINT NOT NULL,
    movie_id BIGINT NOT NULL,

    interaction_type VARCHAR(20) NOT NULL,
    view_count INT NOT NULL DEFAULT 0,

    created_at DATETIME(6) NOT NULL,
    updated_at DATETIME(6) NOT NULL,

    PRIMARY KEY (id),

    CONSTRAINT uk_movie_interactions_user_movie_type
        UNIQUE (user_id, movie_id, interaction_type),

    INDEX idx_movie_interactions_user (user_id),
    INDEX idx_movie_interactions_movie (movie_id),
    INDEX idx_movie_interactions_type (interaction_type),
    INDEX idx_movie_interactions_user_type (user_id, interaction_type),
    INDEX idx_movie_interactions_movie_type (movie_id, interaction_type),
    INDEX idx_movie_interactions_type_updated (interaction_type, updated_at)
) ENGINE=InnoDB
  DEFAULT CHARSET=utf8mb4
  COLLATE=utf8mb4_unicode_ci;

-- ------------------------------------------------------------
-- user_preferences
--
-- Explicit genres and languages chosen during onboarding. The
-- list is deliberately small (10 genres, 5 languages), so a CSV
-- column is sufficient and avoids a join table. The unique key on
-- user_id also serves the findByUserId lookup, so no second index
-- is required.
-- ------------------------------------------------------------

CREATE TABLE IF NOT EXISTS user_preferences (
    id BIGINT NOT NULL AUTO_INCREMENT,

    user_id BIGINT NOT NULL,

    preferred_genres VARCHAR(1000) NULL,
    preferred_languages VARCHAR(500) NULL,

    created_at DATETIME(6) NOT NULL,
    updated_at DATETIME(6) NOT NULL,

    PRIMARY KEY (id),

    CONSTRAINT uk_user_preferences_user
        UNIQUE (user_id)
) ENGINE=InnoDB
  DEFAULT CHARSET=utf8mb4
  COLLATE=utf8mb4_unicode_ci;
