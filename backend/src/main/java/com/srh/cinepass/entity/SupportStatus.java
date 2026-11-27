package com.srh.cinepass.entity;

/**
 * Lifecycle of a support ticket.
 *
 * <p>OPEN is the entry state. IN_PROGRESS, WAITING_FOR_CUSTOMER and
 * RESOLVED are agent-facing states; RESOLVED is the customer-facing
 * "solved" state and CLOSED is terminal. Customers may reopen a
 * RESOLVED ticket back to OPEN.</p>
 */
public enum SupportStatus {
    OPEN,
    IN_PROGRESS,
    WAITING_FOR_CUSTOMER,
    RESOLVED,
    CLOSED
}
