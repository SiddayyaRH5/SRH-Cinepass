package com.srh.cinepass;

import com.srh.cinepass.entity.Booking;
import com.srh.cinepass.entity.Movie;
import com.srh.cinepass.entity.Show;
import com.srh.cinepass.entity.User;
import com.srh.cinepass.event.NotificationEvents.BookingConfirmed;
import com.srh.cinepass.repository.NotificationPreferenceRepository;
import com.srh.cinepass.repository.UserNotificationRepository;
import com.srh.cinepass.scheduler.NotificationReminderScheduler;
import com.srh.cinepass.service.BookingService;
import com.srh.cinepass.service.NotificationService;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.http.MediaType;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import java.time.LocalDateTime;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Security and behaviour of the customer notification centre: authentication,
 * ownership, CRUD, pagination, preferences, event idempotency and reminders.
 */
@TestPropertySource(properties = "app.rate-limit.login-per-minute=1000")
class NotificationApiTests extends com.srh.cinepass.support.TicketTestSupport {

    private static final String BASE = "/api/notifications";
    private static final LocalDateTime NOW = LocalDateTime.of(2026, 12, 1, 18, 0);

    @Autowired private NotificationService notificationService;
    @Autowired private NotificationReminderScheduler reminderScheduler;
    @Autowired private UserNotificationRepository notificationRepository;
    @Autowired private NotificationPreferenceRepository preferenceRepository;
    @Autowired private ApplicationEventPublisher eventPublisher;
    @Autowired private PlatformTransactionManager transactionManager;
    @Autowired private BookingService bookingService;

    private boolean notify(User user, String category, String dedupeKey) {
        return notificationService.notify(user, new NotificationService.Command(
                "TEST_EVENT", category, "Test title", "Test message",
                "/My-Bookings", "BOOKING", "1", null, dedupeKey, null));
    }

    @Test
    void anonymousRequestsAreRejected() throws Exception {
        mockMvc.perform(MockMvcRequestBuilders.get(BASE)).andExpect(status().isUnauthorized());
        mockMvc.perform(MockMvcRequestBuilders.get(BASE + "/unread-count")).andExpect(status().isUnauthorized());
        mockMvc.perform(MockMvcRequestBuilders.get(BASE + "/preferences")).andExpect(status().isUnauthorized());
        mockMvc.perform(MockMvcRequestBuilders.patch(BASE + "/1/read")).andExpect(status().isUnauthorized());
        mockMvc.perform(MockMvcRequestBuilders.delete(BASE + "/1")).andExpect(status().isUnauthorized());
        mockMvc.perform(MockMvcRequestBuilders.delete(BASE)).andExpect(status().isUnauthorized());
    }

    @Test
    void aUserOnlySeesAndManagesOwnNotifications() throws Exception {
        User first = createUser("Notif Owner One", "USER");
        User second = createUser("Notif Owner Two", "USER");
        notify(first, NotificationService.CATEGORY_BOOKINGS, null);
        notify(second, NotificationService.CATEGORY_BOOKINGS, null);

        Long foreignId = notificationRepository.findAll().stream()
                .filter(n -> n.getUser().getId().equals(second.getId()))
                .findFirst().orElseThrow().getId();

        mockMvc.perform(MockMvcRequestBuilders.get(BASE)
                        .header("Authorization", bearer(first)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(1))
                .andExpect(jsonPath("$.notifications[0].id").isNumber());

        // Another user's notification is indistinguishable from a missing one.
        mockMvc.perform(MockMvcRequestBuilders.patch(BASE + "/" + foreignId + "/read")
                        .header("Authorization", bearer(first)))
                .andExpect(status().isNotFound());
        mockMvc.perform(MockMvcRequestBuilders.delete(BASE + "/" + foreignId)
                        .header("Authorization", bearer(first)))
                .andExpect(status().isNotFound());

        assertThat(notificationRepository.findById(foreignId)).isPresent();
        assertThat(notificationRepository.countByUserIdAndReadFalse(second.getId())).isEqualTo(1);
    }

    @Test
    void markReadMarkAllDeleteAndClear() throws Exception {
        User user = createUser("Notif Crud", "USER");
        notify(user, NotificationService.CATEGORY_BOOKINGS, null);
        notify(user, NotificationService.CATEGORY_PAYMENTS, null);
        Long firstId = notificationRepository.findAll().get(0).getId();

        mockMvc.perform(MockMvcRequestBuilders.get(BASE + "/unread-count")
                        .header("Authorization", bearer(user)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.unreadCount").value(2));

        mockMvc.perform(MockMvcRequestBuilders.patch(BASE + "/" + firstId + "/read")
                        .header("Authorization", bearer(user)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.read").value(true))
                .andExpect(jsonPath("$.readAt").isNotEmpty());

        mockMvc.perform(MockMvcRequestBuilders.patch(BASE + "/read-all")
                        .header("Authorization", bearer(user)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.updated").value(1));

        mockMvc.perform(MockMvcRequestBuilders.get(BASE + "/unread-count")
                        .header("Authorization", bearer(user)))
                .andExpect(jsonPath("$.unreadCount").value(0));

        mockMvc.perform(MockMvcRequestBuilders.delete(BASE + "/" + firstId)
                        .header("Authorization", bearer(user)))
                .andExpect(status().isNoContent());

        mockMvc.perform(MockMvcRequestBuilders.delete(BASE)
                        .header("Authorization", bearer(user)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.deleted").value(1));

        assertThat(notificationRepository.count()).isZero();
    }

    @Test
    void paginationAndCategoryFiltering() throws Exception {
        User user = createUser("Notif Paging", "USER");
        for (int i = 0; i < 3; i++) notify(user, NotificationService.CATEGORY_BOOKINGS, null);
        for (int i = 0; i < 2; i++) notify(user, NotificationService.CATEGORY_PAYMENTS, null);

        mockMvc.perform(MockMvcRequestBuilders.get(BASE + "?page=0&size=2")
                        .header("Authorization", bearer(user)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.size").value(2))
                .andExpect(jsonPath("$.totalElements").value(5))
                .andExpect(jsonPath("$.totalPages").value(3))
                .andExpect(jsonPath("$.notifications.length()").value(2));

        mockMvc.perform(MockMvcRequestBuilders.get(BASE + "?category=PAYMENTS")
                        .header("Authorization", bearer(user)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(2));

        mockMvc.perform(MockMvcRequestBuilders.get(BASE + "?unreadOnly=true")
                        .header("Authorization", bearer(user)))
                .andExpect(jsonPath("$.totalElements").value(5));

        mockMvc.perform(MockMvcRequestBuilders.get(BASE + "?category=NOT_A_CATEGORY")
                        .header("Authorization", bearer(user)))
                .andExpect(status().isBadRequest());
    }

    @Test
    void preferencesPersistAndGateOptionalCategories() throws Exception {
        User user = createUser("Notif Prefs", "USER");

        // Promotions are off by default, essential booking notices are not gated.
        assertThat(notify(user, NotificationService.CATEGORY_OFFERS, null)).isFalse();
        assertThat(notify(user, NotificationService.CATEGORY_BOOKINGS, null)).isTrue();

        mockMvc.perform(MockMvcRequestBuilders.put(BASE + "/preferences")
                        .header("Authorization", bearer(user))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"promotionalNotificationsEnabled": true,
                                 "showRemindersEnabled": false}
                                """))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.promotionalNotificationsEnabled").value(true))
                .andExpect(jsonPath("$.showRemindersEnabled").value(false))
                // Omitted fields keep their stored value.
                .andExpect(jsonPath("$.bookingNotificationsEnabled").value(true));

        mockMvc.perform(MockMvcRequestBuilders.get(BASE + "/preferences")
                        .header("Authorization", bearer(user)))
                .andExpect(jsonPath("$.promotionalNotificationsEnabled").value(true))
                .andExpect(jsonPath("$.showRemindersEnabled").value(false));

        assertThat(notify(user, NotificationService.CATEGORY_OFFERS, null)).isTrue();
        assertThat(notify(user, NotificationService.CATEGORY_REMINDERS, null)).isFalse();
        assertThat(preferenceRepository.findByUserId(user.getId())).isPresent();
    }

    @Test
    void bookingConfirmationAndPaymentNotificationsAreIdempotent() {
        User user = createUser("Notif Booking", "USER");
        Movie movie = createMovie("Notification Movie");
        Show show = createShow(movie, NOW.plusHours(30));
        Booking booking = createConfirmedBooking(user, show);

        TransactionTemplate template = new TransactionTemplate(transactionManager);
        template.executeWithoutResult(status -> eventPublisher.publishEvent(
                new BookingConfirmed(booking.getId(), String.valueOf(user.getId()), "pay_notif_1")));

        assertThat(notificationRepository.countByUserIdAndReadFalse(user.getId())).isEqualTo(2);
        assertThat(notificationRepository.findAll())
                .extracting(n -> n.getNotificationType())
                .containsExactlyInAnyOrder("BOOKING_CONFIRMED", "PAYMENT_SUCCESS");

        // A repeated verification/webhook retry must not duplicate the messages.
        template.executeWithoutResult(status -> eventPublisher.publishEvent(
                new BookingConfirmed(booking.getId(), String.valueOf(user.getId()), "pay_notif_1")));

        assertThat(notificationRepository.countByUserIdAndReadFalse(user.getId())).isEqualTo(2);
    }

    @Test
    void bookingCancellationCreatesOneNotification() {
        User user = createUser("Notif Cancel", "USER");
        Movie movie = createMovie("Cancel Movie");
        Show show = createShow(movie, NOW.plusHours(30));
        Booking pending = createBooking(user, show, "PENDING", "PENDING");

        bookingService.cancelPendingBooking(pending.getId());
        bookingService.cancelPendingBooking(pending.getId());

        assertThat(notificationRepository.findAll())
                .filteredOn(n -> "BOOKING_CANCELLED".equals(n.getNotificationType()))
                .hasSize(1);
    }

    @Test
    void reminderIsCreatedOncePerWindow() {
        testClock.set(NOW);
        User user = createUser("Notif Reminder", "USER");
        Movie movie = createMovie("Reminder Movie");
        Show show = createShow(movie, NOW.plusHours(24));
        createConfirmedBooking(user, show);

        reminderScheduler.remindUpcomingShows();
        reminderScheduler.remindUpcomingShows();

        assertThat(notificationRepository.findAll())
                .filteredOn(n -> "SHOW_REMINDER".equals(n.getNotificationType()))
                .hasSize(1);
    }
}
