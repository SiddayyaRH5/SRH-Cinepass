package com.srh.cinepass;

import com.srh.cinepass.entity.Booking;
import com.srh.cinepass.entity.BookingCancellation;
import com.srh.cinepass.entity.BookingRefund;
import com.srh.cinepass.entity.Movie;
import com.srh.cinepass.entity.Show;
import com.srh.cinepass.entity.ShowStatus;
import com.srh.cinepass.entity.Ticket;
import com.srh.cinepass.entity.TicketAdmission;
import com.srh.cinepass.entity.User;
import com.srh.cinepass.service.ExpiredShowCleanupService;
import com.srh.cinepass.service.ShowRetentionLeaseService;
import com.srh.cinepass.support.TicketTestSupport;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.context.TestPropertySource;

import java.time.LocalDateTime;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Retention cleanup integration tests. All timestamps are IST wall-clock
 * values, matching the production persistence model.
 */
@TestPropertySource(properties = {
        "app.shows.retention.enabled=true",
        "app.shows.lifecycle.retention-days=30",
        "app.shows.retention.batch-size=2"
})
class ExpiredShowCleanupServiceTests extends TicketTestSupport {

    private static final LocalDateTime NOW =
            LocalDateTime.of(2026, 12, 1, 12, 0);

    @Autowired
    private ExpiredShowCleanupService cleanupService;

    @Autowired
    private ShowRetentionLeaseService leaseService;

    private Show oldShow(Movie movie, LocalDateTime time, ShowStatus status) {
        Show show = createShow(movie, time);
        if (status != null) {
            show.setStatus(status);
            showRepository.saveAndFlush(show);
        }
        return show;
    }

    @Test
    void neverTouchesUpcomingActiveOrRecentShows() {
        testClock.set(NOW);
        Movie movie = createMovie("Retention Upcoming Movie");

        Show upcoming = oldShow(movie, NOW.plusDays(1), ShowStatus.SCHEDULED);
        Show active = oldShow(movie, NOW.minusHours(1), ShowStatus.SCHEDULED);
        Show recent = oldShow(movie, NOW.minusDays(30).plusMinutes(1), ShowStatus.EXPIRED);

        ExpiredShowCleanupService.CleanupReport report = cleanupService.runCleanup();

        assertThat(report.executed()).isTrue();
        assertThat(showRepository.findById(upcoming.getId())).isPresent();
        assertThat(showRepository.findById(active.getId())).isPresent();
        assertThat(showRepository.findById(recent.getId())).isPresent();
        assertThat(report.deleted()).isZero();
        assertThat(report.archived()).isZero();
    }

    @Test
    void deletesOrphanedShowsAndArchivesShowsWithHistory() {
        testClock.set(NOW);
        Movie movie = createMovie("Retention History Movie");
        User customer = createUser("Retention Customer", "USER");

        Show orphan = oldShow(movie, NOW.minusDays(40), ShowStatus.EXPIRED);
        Show withBooking = oldShow(movie, NOW.minusDays(41), ShowStatus.EXPIRED);
        Show cancelledWithBooking = oldShow(movie, NOW.minusDays(42), ShowStatus.CANCELLED);
        Show withTicket = oldShow(movie, NOW.minusDays(43), ShowStatus.COMPLETED);
        Show withAdmission = oldShow(movie, NOW.minusDays(44), ShowStatus.EXPIRED);
        Show withRefund = oldShow(movie, NOW.minusDays(45), ShowStatus.EXPIRED);

        Booking booking = createConfirmedBooking(customer, withBooking);
        createBooking(customer, cancelledWithBooking, "CANCELLED", "REFUNDED");
        Ticket ticket = issueTicket(createConfirmedBooking(customer, withTicket));

        Booking admittedBooking = createConfirmedBooking(customer, withAdmission);
        Ticket admittedTicket = issueTicket(admittedBooking);
        TicketAdmission admission = new TicketAdmission();
        admission.setBookingId(admittedBooking.getId());
        admission.setTicketId(admittedTicket.getId());
        admission.setSeatNumber("S1");
        admission.setShowId(withAdmission.getId());
        admission.setAdmissionKey("retention-admission-" + UUID.randomUUID());
        admission.setAdmittedAt(NOW.minusDays(44));
        admission.setAdmittedByUserId(1L);
        admission.setCreatedAt(NOW.minusDays(44));
        ticketAdmissionRepository.saveAndFlush(admission);

        Booking refundBooking = createConfirmedBooking(customer, withRefund);
        refundBooking.setCapturedAmountPaise(50000L);
        bookingRepository.saveAndFlush(refundBooking);
        BookingCancellation cancellation = new BookingCancellation();
        cancellation.setBookingId(refundBooking.getId());
        cancellation.setUserId(String.valueOf(customer.getId()));
        cancellation.setStatus("FULL");
        cancellation.setIdempotencyKey("retention-cancel-" + UUID.randomUUID());
        cancellation.setCreatedAt(NOW.minusDays(45));
        cancellation.setUpdatedAt(NOW.minusDays(45));
        bookingCancellationRepository.saveAndFlush(cancellation);
        BookingRefund refund = new BookingRefund();
        refund.setBookingId(refundBooking.getId());
        refund.setCancellationId(cancellation.getId());
        refund.setAmountPaise(50000L);
        refund.setRefundAmountPaise(50000L);
        refund.setDeductionAmountPaise(0L);
        refund.setStatus("PROCESSED");
        refund.setIdempotencyKey("retention-refund-" + UUID.randomUUID());
        refund.setRequestedAt(NOW.minusDays(45));
        refund.setUpdatedAt(NOW.minusDays(45));
        bookingRefundRepository.saveAndFlush(refund);

        ExpiredShowCleanupService.CleanupReport report = cleanupService.runCleanup();

        assertThat(report.deleted()).isEqualTo(1);
        assertThat(report.archived()).isEqualTo(5);
        assertThat(showRepository.findById(orphan.getId())).isEmpty();
        for (Show retained : new Show[]{withBooking, cancelledWithBooking,
                withTicket, withAdmission, withRefund}) {
            assertThat(showRepository.findById(retained.getId()).orElseThrow().getStatus())
                    .isEqualTo(ShowStatus.ARCHIVED);
        }
        assertThat(bookingRepository.findById(booking.getId())).isPresent();
        assertThat(ticketRepository.findById(ticket.getId())).isPresent();
        assertThat(bookingRefundRepository.findById(refund.getId())).isPresent();
        assertThat(ticketAdmissionRepository.findById(admission.getId())).isPresent();
    }

    @Test
    void isIdempotentAndProcessesBoundedBatches() {
        testClock.set(NOW);
        Movie movie = createMovie("Retention Batch Movie");

        for (int i = 0; i < 5; i++) {
            oldShow(movie, NOW.minusDays(50).minusMinutes(i), ShowStatus.EXPIRED);
        }

        ExpiredShowCleanupService.CleanupReport first = cleanupService.runCleanup();
        assertThat(first.deleted()).isEqualTo(5);
        assertThat(first.batches()).isEqualTo(3);

        ExpiredShowCleanupService.CleanupReport second = cleanupService.runCleanup();
        assertThat(second.deleted()).isZero();
        assertThat(second.archived()).isZero();
    }

    @Test
    void doesNotRunWhenAnotherInstanceHoldsTheLease() {
        testClock.set(NOW);
        leaseService.ensureLeaseRow();
        assertThat(leaseService.tryAcquire("another-instance")).isTrue();

        ExpiredShowCleanupService.CleanupReport report = cleanupService.runCleanup();

        assertThat(report.executed()).isFalse();
        assertThat(report.reason()).isEqualTo("lease-not-acquired");
        leaseService.release("another-instance");
    }

    @Test
    void usesFullThirtyCompleteDaysInAsiaKolkata() {
        testClock.set(NOW);
        Movie movie = createMovie("Retention Boundary Movie");

        Show exactlyThreshold = oldShow(
                movie, NOW.minusDays(30), ShowStatus.EXPIRED);
        Show oneMinuteOlder = oldShow(
                movie, NOW.minusDays(30).minusMinutes(1), ShowStatus.EXPIRED);

        cleanupService.runCleanup();

        assertThat(showRepository.findById(exactlyThreshold.getId())).isPresent();
        assertThat(showRepository.findById(oneMinuteOlder.getId())).isEmpty();
    }
}
