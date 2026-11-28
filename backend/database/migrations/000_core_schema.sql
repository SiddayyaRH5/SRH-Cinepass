-- ============================================================
-- SRH CinePass Phase 30F — core schema baseline
--
-- This file MUST be applied BEFORE migration 001 on a fresh database.
-- It creates the tables that older migrations reference but never
-- created because production previously relied on Hibernate
-- ddl-auto=update to create them.
--
-- Additive and safe for existing installations: every CREATE uses
-- IF NOT EXISTS. Existing tables, rows, indexes and constraints are
-- never modified or dropped here.
-- ============================================================

-- ------------------------------------------------------------
-- Identity and catalogue foundations
-- ------------------------------------------------------------
CREATE TABLE IF NOT EXISTS users (
    id BIGINT NOT NULL AUTO_INCREMENT,
    name VARCHAR(255) NOT NULL,
    email VARCHAR(255) NOT NULL,
    password VARCHAR(255) NOT NULL,
    role VARCHAR(255) NOT NULL DEFAULT 'USER',
    PRIMARY KEY (id),
    UNIQUE KEY uk_users_email (email)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

CREATE TABLE IF NOT EXISTS locations (
    id BIGINT NOT NULL AUTO_INCREMENT,
    city VARCHAR(255) NOT NULL,
    state VARCHAR(255) NULL,
    country VARCHAR(255) NULL,
    PRIMARY KEY (id),
    UNIQUE KEY uk_locations_city (city)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

CREATE TABLE IF NOT EXISTS movie (
    id BIGINT NOT NULL AUTO_INCREMENT,
    tmdb_id BIGINT NULL,
    title VARCHAR(255) NULL,
    description VARCHAR(255) NULL,
    poster_url VARCHAR(255) NULL,
    backdrop_url VARCHAR(255) NULL,
    release_date DATE NULL,
    rating DOUBLE NULL,
    duration INT NULL,
    language VARCHAR(255) NULL,
    genre VARCHAR(255) NULL,
    status VARCHAR(20) NULL,
    source VARCHAR(20) NULL,
    india_theatrical_release_date DATE NULL,
    exclude_from_auto_shows BIT NULL,
    exclusion_reason VARCHAR(500) NULL,
    admin_protected BIT NULL,
    active_until DATE NULL,
    retirement_hold_reason VARCHAR(500) NULL,
    archived_at DATETIME(6) NULL,
    tmdb_synced_at DATETIME(6) NULL,
    last_sync_error VARCHAR(1000) NULL,
    trailer_key VARCHAR(50) NULL,
    cast_json TEXT NULL,
    PRIMARY KEY (id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

CREATE TABLE IF NOT EXISTS theatres (
    id BIGINT NOT NULL AUTO_INCREMENT,
    name VARCHAR(255) NOT NULL,
    total_seats INT NOT NULL,
    location_id BIGINT NOT NULL,
    owner_id BIGINT NULL,
    PRIMARY KEY (id),
    KEY idx_theatres_location (location_id),
    KEY idx_theatres_owner (owner_id),
    CONSTRAINT fk_core_theatres_location FOREIGN KEY (location_id)
        REFERENCES locations (id) ON UPDATE CASCADE ON DELETE RESTRICT,
    CONSTRAINT fk_core_theatres_owner FOREIGN KEY (owner_id)
        REFERENCES users (id) ON UPDATE CASCADE ON DELETE RESTRICT
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

CREATE TABLE IF NOT EXISTS shows (
    id BIGINT NOT NULL AUTO_INCREMENT,
    movie_id BIGINT NOT NULL,
    theater_id BIGINT NOT NULL,
    show_time DATETIME(6) NOT NULL,
    ticket_price DOUBLE NOT NULL,
    status VARCHAR(20) NULL,
    PRIMARY KEY (id),
    UNIQUE KEY uk_shows_movie_theatre_time (movie_id, theater_id, show_time),
    KEY idx_shows_theatre (theater_id),
    CONSTRAINT fk_core_shows_movie FOREIGN KEY (movie_id)
        REFERENCES movie (id) ON UPDATE CASCADE ON DELETE RESTRICT,
    CONSTRAINT fk_core_shows_theatre FOREIGN KEY (theater_id)
        REFERENCES theatres (id) ON UPDATE CASCADE ON DELETE RESTRICT
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

CREATE TABLE IF NOT EXISTS seats (
    id BIGINT NOT NULL AUTO_INCREMENT,
    seat_number VARCHAR(255) NULL,
    booked BIT NOT NULL DEFAULT 0,
    reserved_by_booking_id BIGINT NULL,
    reserved_until DATETIME(6) NULL,
    show_id BIGINT NULL,
    PRIMARY KEY (id),
    KEY idx_seats_show (show_id),
    KEY idx_seats_reservation (reserved_by_booking_id, reserved_until)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

-- ------------------------------------------------------------
-- Bookings and their element collection
-- Includes columns added by later migrations so guarded ALTERs skip.
-- ------------------------------------------------------------
CREATE TABLE IF NOT EXISTS bookings (
    id BIGINT NOT NULL AUTO_INCREMENT,
    user_id VARCHAR(255) NULL,
    user_email VARCHAR(255) NULL,
    show_id BIGINT NOT NULL,
    number_of_seats INT NULL,
    total_amount DOUBLE NULL,
    status VARCHAR(255) NULL,
    booking_date DATETIME(6) NULL,
    razorpay_order_id VARCHAR(100) NULL,
    razorpay_payment_id VARCHAR(100) NULL,
    payment_status VARCHAR(30) NULL,
    reservation_expires_at DATETIME(6) NULL,
    payment_recovery_status VARCHAR(30) NULL,
    payment_recovery_reason VARCHAR(500) NULL,
    payment_recovery_at DATETIME(6) NULL,
    reward_points_used INT NULL,
    reward_discount_amount DOUBLE NULL,
    reward_redemption_id BIGINT NULL,
    reward_coupon_code VARCHAR(40) NULL,
    captured_amount_paise BIGINT NULL,
    cancellation_status VARCHAR(20) NOT NULL DEFAULT 'NONE',
    PRIMARY KEY (id),
    UNIQUE KEY uk_bookings_razorpay_order (razorpay_order_id),
    KEY idx_bookings_user (user_id),
    KEY idx_bookings_show (show_id),
    CONSTRAINT fk_core_bookings_show FOREIGN KEY (show_id)
        REFERENCES shows (id) ON UPDATE CASCADE ON DELETE RESTRICT
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

CREATE TABLE IF NOT EXISTS booking_seats (
    booking_id BIGINT NOT NULL,
    seat_number VARCHAR(255) NULL,
    KEY idx_booking_seats_booking (booking_id),
    CONSTRAINT fk_core_booking_seats_booking FOREIGN KEY (booking_id)
        REFERENCES bookings (id) ON UPDATE CASCADE ON DELETE CASCADE
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

-- ------------------------------------------------------------
-- Theatre owner verification
-- ------------------------------------------------------------
CREATE TABLE IF NOT EXISTS theatre_verifications (
    id BIGINT NOT NULL AUTO_INCREMENT,
    user_id BIGINT NOT NULL,
    theatre_name VARCHAR(255) NOT NULL,
    owner_name VARCHAR(255) NOT NULL,
    gstin VARCHAR(15) NOT NULL,
    pan_number VARCHAR(10) NOT NULL,
    registration_number VARCHAR(255) NOT NULL,
    mobile_number VARCHAR(255) NOT NULL,
    address VARCHAR(500) NOT NULL,
    city VARCHAR(255) NOT NULL,
    state VARCHAR(255) NOT NULL,
    pincode VARCHAR(10) NOT NULL,
    number_of_screens INT NOT NULL,
    total_seats INT NOT NULL,
    theatre_type VARCHAR(255) NOT NULL,
    location_id BIGINT NOT NULL,
    gst_document_url VARCHAR(255) NULL,
    business_document_url VARCHAR(255) NULL,
    theatre_photo_url VARCHAR(255) NULL,
    status VARCHAR(20) NOT NULL DEFAULT 'PENDING',
    rejection_reason VARCHAR(1000) NULL,
    submitted_at DATETIME(6) NULL,
    reviewed_at DATETIME(6) NULL,
    PRIMARY KEY (id),
    UNIQUE KEY uk_theatre_verifications_user (user_id),
    KEY idx_theatre_verifications_status (status),
    CONSTRAINT fk_core_verifications_user FOREIGN KEY (user_id)
        REFERENCES users (id) ON UPDATE CASCADE ON DELETE RESTRICT
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;
