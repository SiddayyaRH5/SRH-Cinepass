package com.srh.cinepass.scheduler;

import com.srh.cinepass.entity.Booking;
import com.srh.cinepass.entity.User;
import com.srh.cinepass.repository.BookingRepository;
import com.srh.cinepass.repository.UserRepository;
import com.srh.cinepass.service.NotificationContent;
import com.srh.cinepass.service.NotificationService;
import com.srh.cinepass.service.NotificationService.Command;

import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.LocalDateTime;
import java.util.List;

/**
 * Upcoming-show reminders (24 h and 2 h before showtime).
 *
 * <p>Safety in a multi-instance deployment does not rely on the scheduler:
 * each reminder carries a unique dedupe key ({@code SHOW_REMINDER:<booking>:<window>})
 * enforced by a database unique index, so duplicates are rejected even when two
 * Render instances run the job at the same time or the job is retried after a
 * restart. Cancelled bookings are excluded by the query.</p>
 */
@Component
public class NotificationReminderScheduler {

    private static final int[] WINDOWS_HOURS = { 24, 2 };
    private static final int WINDOW_TOLERANCE_MINUTES = 15;

    private final BookingRepository bookingRepository;
    private final UserRepository userRepository;
    private final NotificationService notifications;
    private final Clock clock;

    public NotificationReminderScheduler(
            BookingRepository bookingRepository,
            UserRepository userRepository,
            NotificationService notifications,
            Clock clock) {
        this.bookingRepository = bookingRepository;
        this.userRepository = userRepository;
        this.notifications = notifications;
        this.clock = clock;
    }

    @Scheduled(fixedDelayString = "${app.notifications.reminder-interval-ms:900000}")
    @Transactional(readOnly = true)
    public void remindUpcomingShows() {
        LocalDateTime now = LocalDateTime.now(clock);

        for (int hours : WINDOWS_HOURS) {
            LocalDateTime target = now.plusHours(hours);
            List<Booking> due = bookingRepository.findConfirmedBookingsStartingBetween(
                    target.minusMinutes(WINDOW_TOLERANCE_MINUTES),
                    target.plusMinutes(WINDOW_TOLERANCE_MINUTES));

            for (Booking booking : due) {
                User user = resolveUser(booking.getUserId());
                if (user == null) continue;

                String movie = NotificationContent.movieTitle(booking);
                String time = NotificationContent.showTimeText(booking);
                String theatre = NotificationContent.theatreName(booking);

                notifications.notify(user, new Command(
                        "SHOW_REMINDER",
                        NotificationService.CATEGORY_REMINDERS,
                        hours + "-hour Show Reminder",
                        "Your show for " + movie
                                + (theatre == null ? "" : " at " + theatre)
                                + (time == null ? "" : " starts at " + time)
                                + ". Booking #" + booking.getId() + ".",
                        "/My-Bookings",
                        "BOOKING",
                        String.valueOf(booking.getId()),
                        null,
                        "SHOW_REMINDER:" + booking.getId() + ":" + hours,
                        null));
            }
        }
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
