package com.srh.cinepass.service;

import com.srh.cinepass.entity.Booking;
import com.srh.cinepass.entity.User;
import com.srh.cinepass.event.NotificationEvents.BookingCancelled;
import com.srh.cinepass.event.NotificationEvents.BookingConfirmed;
import com.srh.cinepass.repository.BookingRepository;
import com.srh.cinepass.repository.UserRepository;
import com.srh.cinepass.service.NotificationService.Command;

import org.springframework.stereotype.Component;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;

/**
 * Turns committed booking events into in-app notifications.
 *
 * <p>{@code AFTER_COMMIT} guarantees the booking really persisted before the
 * customer is told about it. Creation is idempotent through dedupe keys, so a
 * duplicate payment verification or webhook retry cannot duplicate a message.</p>
 */
@Component
public class NotificationEventListener {

    private static final String MY_BOOKINGS = "/My-Bookings";

    private final NotificationService notifications;
    private final UserRepository userRepository;
    private final BookingRepository bookingRepository;

    public NotificationEventListener(
            NotificationService notifications,
            UserRepository userRepository,
            BookingRepository bookingRepository) {
        this.notifications = notifications;
        this.userRepository = userRepository;
        this.bookingRepository = bookingRepository;
    }

    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
    public void onBookingConfirmed(BookingConfirmed event) {
        User user = resolveUser(event.userId());
        Booking booking = bookingRepository.findById(event.bookingId()).orElse(null);
        if (user == null || booking == null) return;

        String movie = NotificationContent.movieTitle(booking);
        String details = NotificationContent.showDetails(booking);
        String reference = "Booking #" + booking.getId();

        notifications.notify(user, new Command(
                "BOOKING_CONFIRMED",
                NotificationService.CATEGORY_BOOKINGS,
                "Booking Confirmed!",
                "Your tickets for " + movie + " have been confirmed."
                        + (details.isBlank() ? "" : " " + details + ".")
                        + " " + reference + ".",
                MY_BOOKINGS,
                "BOOKING",
                String.valueOf(booking.getId()),
                null,
                "BOOKING_CONFIRMED:" + booking.getId(),
                null));

        String paymentIdentity = event.paymentId() == null || event.paymentId().isBlank()
                ? String.valueOf(booking.getId())
                : event.paymentId();

        notifications.notify(user, new Command(
                "PAYMENT_SUCCESS",
                NotificationService.CATEGORY_PAYMENTS,
                "Payment Successful",
                "Your payment for " + movie + " was successful. " + reference + ".",
                MY_BOOKINGS,
                "BOOKING",
                String.valueOf(booking.getId()),
                null,
                "PAYMENT_SUCCESS:" + paymentIdentity,
                null));
    }

    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
    public void onBookingCancelled(BookingCancelled event) {
        User user = resolveUser(event.userId());
        Booking booking = bookingRepository.findById(event.bookingId()).orElse(null);
        if (user == null || booking == null) return;

        notifications.notify(user, new Command(
                "BOOKING_CANCELLED",
                NotificationService.CATEGORY_BOOKINGS,
                "Booking Cancelled",
                "Your booking #" + booking.getId() + " for "
                        + NotificationContent.movieTitle(booking) + " was cancelled.",
                MY_BOOKINGS,
                "BOOKING",
                String.valueOf(booking.getId()),
                null,
                "BOOKING_CANCELLED:" + booking.getId(),
                null));
    }

    private User resolveUser(String rawId) {
        if (rawId == null) return null;
        try {
            return userRepository.findById(Long.valueOf(rawId)).orElse(null);
        } catch (NumberFormatException notNumeric) {
            return null;
        }
    }
}
