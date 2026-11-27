-- ============================================================
-- SRH CinePass customer support tickets and messages
--
-- Additive and idempotent. Two new tables plus the nullable
-- ticket link on support_tickets for existing bookings. No
-- existing row is modified or deleted.
-- Aiven MySQL 8 / InnoDB compatible.
-- ============================================================

CREATE TABLE IF NOT EXISTS support_tickets (
    id BIGINT NOT NULL AUTO_INCREMENT,

    ticket_reference VARCHAR(32) NOT NULL,

    source VARCHAR(20) NOT NULL DEFAULT 'CUSTOMER',

    user_id BIGINT NOT NULL,

    assigned_to_user_id BIGINT NULL,

    booking_id BIGINT NULL,

    category VARCHAR(30) NOT NULL,
    subject VARCHAR(255) NOT NULL,
    description TEXT NOT NULL,

    priority VARCHAR(20) NOT NULL DEFAULT 'MEDIUM',
    status VARCHAR(20) NOT NULL DEFAULT 'OPEN',

    created_at DATETIME(6) NOT NULL,
    updated_at DATETIME(6) NOT NULL,
    resolved_at DATETIME(6) NULL,
    closed_at DATETIME(6) NULL,

    PRIMARY KEY (id),
    UNIQUE KEY uk_support_tickets_reference (ticket_reference),
    KEY idx_support_tickets_user (user_id),
    KEY idx_support_tickets_status (status),
    KEY idx_support_tickets_priority (priority),

    CONSTRAINT fk_support_tickets_user FOREIGN KEY (user_id)
        REFERENCES users (id) ON UPDATE CASCADE ON DELETE RESTRICT,
    CONSTRAINT fk_support_tickets_booking FOREIGN KEY (booking_id)
        REFERENCES bookings (id) ON UPDATE CASCADE ON DELETE SET NULL,
    CONSTRAINT fk_support_tickets_assigned FOREIGN KEY (assigned_to_user_id)
        REFERENCES users (id) ON UPDATE CASCADE ON DELETE SET NULL
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

CREATE TABLE IF NOT EXISTS support_notifications (
    id BIGINT NOT NULL AUTO_INCREMENT,
    user_id BIGINT NOT NULL,
    ticket_id BIGINT NOT NULL,
    notification_type VARCHAR(30) NOT NULL,
    message VARCHAR(500) NOT NULL,
    is_read TINYINT(1) NOT NULL DEFAULT 0,
    created_at DATETIME(6) NOT NULL,
    PRIMARY KEY (id),
    KEY idx_support_notifications_user (user_id),
    KEY idx_support_notifications_ticket (ticket_id),
    CONSTRAINT fk_support_notifications_user FOREIGN KEY (user_id)
        REFERENCES users (id) ON UPDATE CASCADE ON DELETE CASCADE,
    CONSTRAINT fk_support_notifications_ticket FOREIGN KEY (ticket_id)
        REFERENCES support_tickets (id) ON UPDATE CASCADE ON DELETE CASCADE
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

CREATE TABLE IF NOT EXISTS support_messages (
    id BIGINT NOT NULL AUTO_INCREMENT,

    ticket_id BIGINT NOT NULL,

    author_user_id BIGINT NOT NULL,

    author_role VARCHAR(20) NOT NULL,

    body TEXT NOT NULL,

    internal_note TINYINT(1) NOT NULL DEFAULT 0,

    created_at DATETIME(6) NOT NULL,

    updated_at DATETIME(6) NOT NULL,

    PRIMARY KEY (id),
    KEY idx_support_messages_ticket (ticket_id),

    CONSTRAINT fk_support_messages_ticket FOREIGN KEY (ticket_id)
        REFERENCES support_tickets (id) ON UPDATE CASCADE ON DELETE CASCADE,
    CONSTRAINT fk_support_messages_author FOREIGN KEY (author_user_id)
        REFERENCES users (id) ON UPDATE CASCADE ON DELETE RESTRICT
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;
