-- ============================================================
-- SRH CinePass Phase - permanent retention snapshots
--
-- Forward-only and additive. This migration introduces the immutable
-- historical copies that let an expired show or an eligible movie be
-- permanently removed from the live catalogue without losing the
-- customer-facing booking, ticket, payment or admission history.
--
-- It never truncates or drops a table, never disables foreign key
-- checks, and never deletes a row. Historical financial and identity
-- tables (users, bookings, tickets, payments, refunds, rewards,
-- admissions) are never touched: only the live show/movie catalogue
-- rows are ever removed, and only after a snapshot exists.
--
-- No card number, CVV, password, token or payment secret is stored in
-- any snapshot. The ticket verification token is deliberately absent.
-- ============================================================

SET @dbname = DATABASE();

-- ------------------------------------------------------------
-- retained_movie_snapshots
--
-- One immutable copy per permanently retired movie. movie_id is a
-- historical reference, not a foreign key, so this row can outlive
-- the live movie table row forever.
-- ------------------------------------------------------------
CREATE TABLE IF NOT EXISTS retained_movie_snapshots (
    id BIGINT NOT NULL AUTO_INCREMENT,
    movie_id BIGINT NOT NULL,
    tmdb_id BIGINT NULL,
    title VARCHAR(500) NULL,
    description TEXT NULL,
    poster_url VARCHAR(1000) NULL,
    backdrop_url VARCHAR(1000) NULL,
    release_date DATE NULL,
    india_theatrical_release_date DATE NULL,
    rating DOUBLE NULL,
    duration INT NULL,
    language VARCHAR(100) NULL,
    genre VARCHAR(255) NULL,
    trailer_key VARCHAR(50) NULL,
    cast_json TEXT NULL,
    archived_at DATETIME(6) NULL,
    snapshot_created_at DATETIME(6) NOT NULL,
    PRIMARY KEY (id),
    UNIQUE KEY uk_retained_movie_snapshots_movie (movie_id),
    KEY idx_retained_movie_snapshots_tmdb (tmdb_id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

-- ------------------------------------------------------------
-- retained_show_snapshots
--
-- One immutable copy per permanently retired show. It carries the
-- movie title/poster/original release details and the theatre, date,
-- time, end time and generated seats, so a customer booking remains
-- readable after the live show is gone.
-- ------------------------------------------------------------
CREATE TABLE IF NOT EXISTS retained_show_snapshots (
    id BIGINT NOT NULL AUTO_INCREMENT,
    show_id BIGINT NOT NULL,
    movie_id BIGINT NULL,
    movie_tmdb_id BIGINT NULL,
    movie_title VARCHAR(500) NULL,
    movie_poster_url VARCHAR(1000) NULL,
    movie_backdrop_url VARCHAR(1000) NULL,
    movie_release_date DATE NULL,
    movie_language VARCHAR(100) NULL,
    movie_genre VARCHAR(255) NULL,
    movie_duration INT NULL,
    theatre_id BIGINT NULL,
    theatre_name VARCHAR(255) NULL,
    theatre_city VARCHAR(255) NULL,
    theatre_state VARCHAR(255) NULL,
    show_time DATETIME(6) NOT NULL,
    show_end_time DATETIME(6) NULL,
    ticket_price DOUBLE NULL,
    show_status VARCHAR(20) NULL,
    seat_labels TEXT NULL,
    booking_count INT NULL,
    snapshot_created_at DATETIME(6) NOT NULL,
    PRIMARY KEY (id),
    UNIQUE KEY uk_retained_show_snapshots_show (show_id),
    KEY idx_retained_show_snapshots_movie (movie_id),
    KEY idx_retained_show_snapshots_time (show_time)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

-- ------------------------------------------------------------
-- retained_booking_snapshots
--
-- One immutable copy per booking whose show is permanently removed.
-- The live booking row is never deleted. Only provider references
-- (order / payment ids) are stored; no card data or secret is copied.
-- ------------------------------------------------------------
CREATE TABLE IF NOT EXISTS retained_booking_snapshots (
    id BIGINT NOT NULL AUTO_INCREMENT,
    booking_id BIGINT NOT NULL,
    show_snapshot_id BIGINT NULL,
    user_id VARCHAR(100) NULL,
    user_email VARCHAR(255) NULL,
    status VARCHAR(40) NULL,
    booking_date DATETIME(6) NULL,
    total_amount DOUBLE NULL,
    currency VARCHAR(10) NULL,
    number_of_seats INT NULL,
    seat_numbers TEXT NULL,
    payment_status VARCHAR(40) NULL,
    razorpay_order_id VARCHAR(100) NULL,
    razorpay_payment_id VARCHAR(100) NULL,
    captured_amount_paise BIGINT NULL,
    cancellation_status VARCHAR(20) NULL,
    snapshot_created_at DATETIME(6) NOT NULL,
    PRIMARY KEY (id),
    UNIQUE KEY uk_retained_booking_snapshots_booking (booking_id),
    KEY idx_retained_booking_snapshots_show (show_snapshot_id),
    CONSTRAINT fk_retained_booking_snapshot_show FOREIGN KEY (show_snapshot_id)
        REFERENCES retained_show_snapshots (id) ON UPDATE CASCADE ON DELETE RESTRICT
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

-- ------------------------------------------------------------
-- retained_ticket_snapshots
--
-- One immutable copy per ticket whose show is permanently removed.
-- The bearer verification token is intentionally NOT copied.
-- ------------------------------------------------------------
CREATE TABLE IF NOT EXISTS retained_ticket_snapshots (
    id BIGINT NOT NULL AUTO_INCREMENT,
    ticket_id BIGINT NOT NULL,
    booking_id BIGINT NOT NULL,
    booking_snapshot_id BIGINT NULL,
    ticket_reference VARCHAR(32) NULL,
    status VARCHAR(20) NULL,
    ticket_created_at DATETIME(6) NULL,
    verified_at DATETIME(6) NULL,
    cancelled_at DATETIME(6) NULL,
    allocated_amount_paise BIGINT NULL,
    cancellation_id BIGINT NULL,
    seat_number VARCHAR(20) NULL,
    snapshot_created_at DATETIME(6) NOT NULL,
    PRIMARY KEY (id),
    UNIQUE KEY uk_retained_ticket_snapshots_ticket (ticket_id),
    KEY idx_retained_ticket_snapshots_booking (booking_id),
    CONSTRAINT fk_retained_ticket_snapshot_booking FOREIGN KEY (booking_snapshot_id)
        REFERENCES retained_booking_snapshots (id) ON UPDATE CASCADE ON DELETE RESTRICT
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

-- ------------------------------------------------------------
-- retired_movies
--
-- Permanent tombstone keyed by the TMDB identifier. The automatic
-- catalogue sync checks this before inserting, so a retired movie
-- can never be recreated from the discovery feed.
-- ------------------------------------------------------------
CREATE TABLE IF NOT EXISTS retired_movies (
    tmdb_id BIGINT NOT NULL,
    movie_title VARCHAR(500) NULL,
    release_date DATE NULL,
    retired_at DATETIME(6) NOT NULL,
    PRIMARY KEY (tmdb_id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

-- ------------------------------------------------------------
-- bookings.show_id must become nullable and must stop blocking a
-- permanent show removal. The immutable snapshot link is added
-- before the live reference is ever cleared.
-- ------------------------------------------------------------
SET @fkname = 'fk_core_bookings_show';
SET @prepared_statement = (
    SELECT IF(
        (SELECT COUNT(*) FROM INFORMATION_SCHEMA.TABLE_CONSTRAINTS
         WHERE CONSTRAINT_SCHEMA = @dbname
           AND TABLE_NAME = 'bookings'
           AND CONSTRAINT_NAME = @fkname
           AND CONSTRAINT_TYPE = 'FOREIGN KEY') > 0,
        CONCAT('ALTER TABLE bookings DROP FOREIGN KEY ', @fkname),
        'SELECT 1'
    )
);
PREPARE alter_bookings FROM @prepared_statement;
EXECUTE alter_bookings;
DEALLOCATE PREPARE alter_bookings;

ALTER TABLE bookings MODIFY COLUMN show_id BIGINT NULL;

SET @columnname = 'show_snapshot_id';
SET @prepared_statement = (
    SELECT IF(
        (SELECT COUNT(*) FROM INFORMATION_SCHEMA.COLUMNS
         WHERE TABLE_SCHEMA = @dbname
           AND TABLE_NAME = 'bookings'
           AND COLUMN_NAME = @columnname) > 0,
        'SELECT 1',
        'ALTER TABLE bookings ADD COLUMN show_snapshot_id BIGINT NULL'
    )
);
PREPARE alter_bookings FROM @prepared_statement;
EXECUTE alter_bookings;
DEALLOCATE PREPARE alter_bookings;

SET @indexname = 'idx_bookings_show_snapshot';
SET @prepared_statement = (
    SELECT IF(
        (SELECT COUNT(*) FROM INFORMATION_SCHEMA.STATISTICS
         WHERE TABLE_SCHEMA = @dbname
           AND TABLE_NAME = 'bookings'
           AND INDEX_NAME = @indexname) > 0,
        'SELECT 1',
        'CREATE INDEX idx_bookings_show_snapshot ON bookings (show_snapshot_id)'
    )
);
PREPARE alter_bookings FROM @prepared_statement;
EXECUTE alter_bookings;
DEALLOCATE PREPARE alter_bookings;

SET @fkname = 'fk_core_bookings_show';
SET @prepared_statement = (
    SELECT IF(
        (SELECT COUNT(*) FROM INFORMATION_SCHEMA.TABLE_CONSTRAINTS
         WHERE CONSTRAINT_SCHEMA = @dbname
           AND TABLE_NAME = 'bookings'
           AND CONSTRAINT_NAME = @fkname
           AND CONSTRAINT_TYPE = 'FOREIGN KEY') > 0,
        'SELECT 1',
        'ALTER TABLE bookings ADD CONSTRAINT fk_core_bookings_show FOREIGN KEY (show_id) REFERENCES shows (id) ON UPDATE CASCADE ON DELETE SET NULL'
    )
);
PREPARE alter_bookings FROM @prepared_statement;
EXECUTE alter_bookings;
DEALLOCATE PREPARE alter_bookings;

SET @fkname = 'fk_bookings_show_snapshot';
SET @prepared_statement = (
    SELECT IF(
        (SELECT COUNT(*) FROM INFORMATION_SCHEMA.TABLE_CONSTRAINTS
         WHERE CONSTRAINT_SCHEMA = @dbname
           AND TABLE_NAME = 'bookings'
           AND CONSTRAINT_NAME = @fkname
           AND CONSTRAINT_TYPE = 'FOREIGN KEY') > 0,
        'SELECT 1',
        'ALTER TABLE bookings ADD CONSTRAINT fk_bookings_show_snapshot FOREIGN KEY (show_snapshot_id) REFERENCES retained_show_snapshots (id) ON UPDATE CASCADE ON DELETE RESTRICT'
    )
);
PREPARE alter_bookings FROM @prepared_statement;
EXECUTE alter_bookings;
DEALLOCATE PREPARE alter_bookings;

-- ------------------------------------------------------------
-- ticket_admissions.show_id has no foreign key, but it must become
-- nullable so admission history can keep pointing at the snapshot
-- instead of a deleted live show.
-- ------------------------------------------------------------
ALTER TABLE ticket_admissions MODIFY COLUMN show_id BIGINT NULL;

SET @columnname = 'show_snapshot_id';
SET @prepared_statement = (
    SELECT IF(
        (SELECT COUNT(*) FROM INFORMATION_SCHEMA.COLUMNS
         WHERE TABLE_SCHEMA = @dbname
           AND TABLE_NAME = 'ticket_admissions'
           AND COLUMN_NAME = @columnname) > 0,
        'SELECT 1',
        'ALTER TABLE ticket_admissions ADD COLUMN show_snapshot_id BIGINT NULL'
    )
);
PREPARE alter_admissions FROM @prepared_statement;
EXECUTE alter_admissions;
DEALLOCATE PREPARE alter_admissions;

SET @indexname = 'idx_ticket_admission_show_snapshot';
SET @prepared_statement = (
    SELECT IF(
        (SELECT COUNT(*) FROM INFORMATION_SCHEMA.STATISTICS
         WHERE TABLE_SCHEMA = @dbname
           AND TABLE_NAME = 'ticket_admissions'
           AND INDEX_NAME = @indexname) > 0,
        'SELECT 1',
        'CREATE INDEX idx_ticket_admission_show_snapshot ON ticket_admissions (show_snapshot_id)'
    )
);
PREPARE alter_admissions FROM @prepared_statement;
EXECUTE alter_admissions;
DEALLOCATE PREPARE alter_admissions;

SET @fkname = 'fk_ticket_admission_show_snapshot';
SET @prepared_statement = (
    SELECT IF(
        (SELECT COUNT(*) FROM INFORMATION_SCHEMA.TABLE_CONSTRAINTS
         WHERE CONSTRAINT_SCHEMA = @dbname
           AND TABLE_NAME = 'ticket_admissions'
           AND CONSTRAINT_NAME = @fkname
           AND CONSTRAINT_TYPE = 'FOREIGN KEY') > 0,
        'SELECT 1',
        'ALTER TABLE ticket_admissions ADD CONSTRAINT fk_ticket_admission_show_snapshot FOREIGN KEY (show_snapshot_id) REFERENCES retained_show_snapshots (id) ON UPDATE CASCADE ON DELETE RESTRICT'
    )
);
PREPARE alter_admissions FROM @prepared_statement;
EXECUTE alter_admissions;
DEALLOCATE PREPARE alter_admissions;

-- ------------------------------------------------------------
-- Automation audit counters for the permanent retention phases.
-- ------------------------------------------------------------
SET @columnname = 'shows_snapshotted';
SET @prepared_statement = (
    SELECT IF(
        (SELECT COUNT(*) FROM INFORMATION_SCHEMA.COLUMNS
         WHERE TABLE_SCHEMA = @dbname
           AND TABLE_NAME = 'automation_run'
           AND COLUMN_NAME = @columnname) > 0,
        'SELECT 1',
        'ALTER TABLE automation_run ADD COLUMN shows_snapshotted INT NULL'
    )
);
PREPARE alter_run FROM @prepared_statement;
EXECUTE alter_run;
DEALLOCATE PREPARE alter_run;

SET @columnname = 'shows_deleted';
SET @prepared_statement = (
    SELECT IF(
        (SELECT COUNT(*) FROM INFORMATION_SCHEMA.COLUMNS
         WHERE TABLE_SCHEMA = @dbname
           AND TABLE_NAME = 'automation_run'
           AND COLUMN_NAME = @columnname) > 0,
        'SELECT 1',
        'ALTER TABLE automation_run ADD COLUMN shows_deleted INT NULL'
    )
);
PREPARE alter_run FROM @prepared_statement;
EXECUTE alter_run;
DEALLOCATE PREPARE alter_run;

SET @columnname = 'shows_retention_skipped';
SET @prepared_statement = (
    SELECT IF(
        (SELECT COUNT(*) FROM INFORMATION_SCHEMA.COLUMNS
         WHERE TABLE_SCHEMA = @dbname
           AND TABLE_NAME = 'automation_run'
           AND COLUMN_NAME = @columnname) > 0,
        'SELECT 1',
        'ALTER TABLE automation_run ADD COLUMN shows_retention_skipped INT NULL'
    )
);
PREPARE alter_run FROM @prepared_statement;
EXECUTE alter_run;
DEALLOCATE PREPARE alter_run;

SET @columnname = 'movies_snapshotted';
SET @prepared_statement = (
    SELECT IF(
        (SELECT COUNT(*) FROM INFORMATION_SCHEMA.COLUMNS
         WHERE TABLE_SCHEMA = @dbname
           AND TABLE_NAME = 'automation_run'
           AND COLUMN_NAME = @columnname) > 0,
        'SELECT 1',
        'ALTER TABLE automation_run ADD COLUMN movies_snapshotted INT NULL'
    )
);
PREPARE alter_run FROM @prepared_statement;
EXECUTE alter_run;
DEALLOCATE PREPARE alter_run;

SET @columnname = 'movies_deleted';
SET @prepared_statement = (
    SELECT IF(
        (SELECT COUNT(*) FROM INFORMATION_SCHEMA.COLUMNS
         WHERE TABLE_SCHEMA = @dbname
           AND TABLE_NAME = 'automation_run'
           AND COLUMN_NAME = @columnname) > 0,
        'SELECT 1',
        'ALTER TABLE automation_run ADD COLUMN movies_deleted INT NULL'
    )
);
PREPARE alter_run FROM @prepared_statement;
EXECUTE alter_run;
DEALLOCATE PREPARE alter_run;

SET @columnname = 'movies_retention_skipped';
SET @prepared_statement = (
    SELECT IF(
        (SELECT COUNT(*) FROM INFORMATION_SCHEMA.COLUMNS
         WHERE TABLE_SCHEMA = @dbname
           AND TABLE_NAME = 'automation_run'
           AND COLUMN_NAME = @columnname) > 0,
        'SELECT 1',
        'ALTER TABLE automation_run ADD COLUMN movies_retention_skipped INT NULL'
    )
);
PREPARE alter_run FROM @prepared_statement;
EXECUTE alter_run;
DEALLOCATE PREPARE alter_run;
