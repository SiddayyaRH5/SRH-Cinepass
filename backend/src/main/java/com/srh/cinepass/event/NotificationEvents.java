package com.srh.cinepass.event;

/**
 * Business events that produce customer notifications.
 *
 * <p>They are published inside the booking transaction and handled only after
 * it commits, so a notification can never describe work that was rolled back.
 */
public final class NotificationEvents {

    private NotificationEvents() {
    }

    public record BookingConfirmed(Long bookingId, String userId, String paymentId) {
    }

    public record BookingCancelled(Long bookingId, String userId) {
    }
}
