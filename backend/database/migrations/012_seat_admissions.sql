-- ============================================================
-- SRH CinePass Phase 30C — seat-aware admission
--
-- Additive only. Existing tickets and bookings are untouched.
-- Historical tickets have no cancellation units and use the
-- booking's original seat list as the backward-compatible path.
-- ============================================================

CREATE TABLE IF NOT EXISTS ticket_admissions (
    id BIGINT NOT NULL AUTO_INCREMENT,
    booking_id BIGINT NOT NULL,
    ticket_id BIGINT NOT NULL,
    cancellation_unit_id BIGINT NULL,
    seat_number VARCHAR(20) NOT NULL,
    show_id BIGINT NOT NULL,
    admission_key VARCHAR(128) NOT NULL,
    request_id VARCHAR(128) NULL,
    admitted_at DATETIME(6) NOT NULL,
    admitted_by_user_id BIGINT NOT NULL,
    created_at DATETIME(6) NOT NULL,
    PRIMARY KEY (id),
    UNIQUE KEY uk_ticket_admission_key (admission_key),
    UNIQUE KEY uk_ticket_admission_request (request_id),
    UNIQUE KEY uk_ticket_admission_seat (booking_id, seat_number),
    KEY idx_ticket_admission_booking (booking_id),
    KEY idx_ticket_admission_ticket (ticket_id),
    KEY idx_ticket_admission_show (show_id),
    CONSTRAINT fk_ticket_admission_booking FOREIGN KEY (booking_id)
        REFERENCES bookings (id) ON UPDATE CASCADE ON DELETE RESTRICT,
    CONSTRAINT fk_ticket_admission_ticket FOREIGN KEY (ticket_id)
        REFERENCES tickets (id) ON UPDATE CASCADE ON DELETE RESTRICT,
    CONSTRAINT fk_ticket_admission_unit FOREIGN KEY (cancellation_unit_id)
        REFERENCES booking_cancellation_units (id) ON UPDATE CASCADE ON DELETE RESTRICT,
    CONSTRAINT fk_ticket_admission_staff FOREIGN KEY (admitted_by_user_id)
        REFERENCES users (id) ON UPDATE CASCADE ON DELETE RESTRICT
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;
