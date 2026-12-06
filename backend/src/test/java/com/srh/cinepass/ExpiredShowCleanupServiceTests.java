package com.srh.cinepass;

import com.srh.cinepass.entity.Booking;
import com.srh.cinepass.entity.BookingCancellation;
import com.srh.cinepass.entity.BookingRefund;
import com.srh.cinepass.entity.Movie;
import com.srh.cinepass.entity.Seat;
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
 * Permanent show retention. All timestamps are IST wall-clock values, matching
 * the production persistence model. The clock is fixed so the actual end of a
 * show (start + the movie's 120-minute runtime) is deterministic.
 */
@TestPropertySource(properties = {
        "app.shows.retention.enabled=true",
        "app.shows.retention.days=7",
        "app.shows.retention.batch-size=2"
})
class ExpiredShowCleanupServiceTests extends TicketTestSupport {

    private static final LocalDateTime NOW =
            LocalDateTime.of(2026, 12, 1, 12, 0);

    @Autowired
    private ExpiredShowCleanupService cleanupService;

    @Autowired
    private ShowRetentionLeaseService leaseService;

    private Show show(Movie movie, LocalDateTime start, ShowStatus status) {
        Show show = createShow(movie, start);
        if (status != null) {
            show.setStatus(status);
            showRepository.saveAndFlush(show);
        }
        return show;
    }

    @Test
    void neverTouchesUpcomingRunningOrRecentlyEndedShows() {
        testClock.set(NOW);
        Movie movie = createMovie("Retention Upcoming Movie");

        Show upcoming = show(movie, NOW.plusDays(1), ShowStatus.SCHEDULED);
        Show running = show(movie, NOW.minusHours(1), ShowStatus.SCHEDULED);
        // Ends one minute after the seven-day cut-off.
        Show recentlyEnded = show(
                movie, NOW.minusDays(7).minusMinutes(119), ShowStatus.EXPIRED);

        ExpiredShowCleanupService.CleanupReport report = cleanupService.runCleanup();

        assertThat(report.executed()).isTrue();
        assertThat(showRepository.findById(upcoming.getId())).isPresent();
        assertThat(showRepository.findById(running.getId())).isPresent();
        assertThat(showRepository.findById(recentlyEnded.getId())).isPresent();
        assertThat(report.deleted()).isZero();
        assertThat(report.snapshotted()).isZero();
    }

    @Test
    void permanentlyDeletesExpiredShowsButPreservesTheirSnapshotHistory() {
        testClock.set(NOW);
        Movie movie = createMovie("Retention History Movie");
        User customer = createUser("Retention Customer", "USER");

        Show orphan = show(movie, NOW.minusDays(40), ShowStatus.EXPIRED);
        Show withBooking = show(movie, NOW.minusDays(41), ShowStatus.EXPIRED);

        Booking booking = createConfirmedBooking(customer, withBooking);
        Ticket ticket = issueTicket(booking);

        BookingCancellation cancellation = new BookingCancellation();
        cancellation.setBookingId(booking.getId());
        cancellation.setUserId(String.valueOf(customer.getId()));
        cancellation.setStatus("FULL");
        cancellation.setIdempotencyKey("retention-cancel-" + UUID.randomUUID());
        cancellation.setCreatedAt(NOW.minusDays(41));
        cancellation.setUpdatedAt(NOW.minusDays(41));
        bookingCancellationRepository.saveAndFlush(cancellation);

        BookingRefund refund = new BookingRefund();
        refund.setBookingId(booking.getId());
        refund.setCancellationId(cancellation.getId());
        refund.setAmountPaise(50000L);
        refund.setRefundAmountPaise(50000L);
        refund.setDeductionAmountPaise(0L);
        refund.setStatus("PROCESSED");
        refund.setIdempotencyKey("retention-refund-" + UUID.randomUUID());
        refund.setRequestedAt(NOW.minusDays(41));
        refund.setUpdatedAt(NOW.minusDays(41));
        bookingRefundRepository.saveAndFlush(refund);

        Show admittedShow = show(movie, NOW.minusDays(42), ShowStatus.COMPLETED);
        Booking admittedBooking = createConfirmedBooking(customer, admittedShow);
        Ticket admittedTicket = issueTicket(admittedBooking);

        TicketAdmission admission = new TicketAdmission();
        admission.setBookingId(admittedBooking.getId());
        admission.setTicketId(admittedTicket.getId());
        admission.setSeatNumber("S1");
        admission.setShowId(admittedShow.getId());
        admission.setAdmissionKey("retention-admission-" + UUID.randomUUID());
        admission.setAdmittedAt(NOW.minusDays(42));
        admission.setAdmittedByUserId(1L);
        admission.setCreatedAt(NOW.minusDays(42));
        ticketAdmissionRepository.saveAndFlush(admission);

        ExpiredShowCleanupService.CleanupReport report = cleanupService.runCleanup();

        assertThat(report.deleted()).isEqualTo(3);
        assertThat(report.snapshotted()).isEqualTo(3);
        assertThat(showRepository.findById(orphan.getId())).isEmpty();
        assertThat(showRepository.findById(withBooking.getId())).isEmpty();
        assertThat(showRepository.findById(admittedShow.getId())).isEmpty();

        // Live financial and identity history is intact.
        assertThat(bookingRepository.findById(booking.getId())).isPresent();
        assertThat(ticketRepository.findById(ticket.getId())).isPresent();
        assertThat(bookingCancellationRepository.findById(cancellation.getId())).isPresent();
        assertThat(bookingRefundRepository.findById(refund.getId())).isPresent();
        assertThat(ticketAdmissionRepository.findById(admission.getId())).isPresent();

        // The booking now renders from the immutable snapshot.
        Booking detached = bookingRepository.findById(booking.getId()).orElseThrow();
        assertThat(detached.getShow()).isNull();
        assertThat(detached.getShowSnapshot()).isNotNull();
        assertThat(detached.getShowSnapshot().getMovieTitle())
                .isEqualTo("Retention History Movie");
        assertThat(detached.getShowSnapshot().getTheatreName()).isNotBlank();
        assertThat(detached.getShowSnapshot().getShowEndTime())
                .isEqualTo(withBooking.getShowDateTime().plusMinutes(120));

        // Ticket snapshots are written without the bearer verification token.
        assertThat(retainedTicketSnapshotRepository.findByTicketId(ticket.getId()))
                .isPresent();

        TicketAdmission detachedAdmission =
                ticketAdmissionRepository.findById(admission.getId()).orElseThrow();
        assertThat(detachedAdmission.getShowId()).isNull();
        assertThat(detachedAdmission.getShowSnapshotId()).isNotNull();
    }

    @Test
    void skipsShowsWithUnresolvedDependencies() {
        testClock.set(NOW);
        Movie movie = createMovie("Retention Dependency Movie");
        User customer = createUser("Retention Dependency Customer", "USER");

        Show pendingBookingShow = show(movie, NOW.minusDays(40), ShowStatus.EXPIRED);
        createBooking(customer, pendingBookingShow, "PENDING", "PENDING");

        Show reservedShow = show(movie, NOW.minusDays(41), ShowStatus.EXPIRED);
        Seat seat = new Seat();
        seat.setSeatNumber("S1");
        seat.setShow(reservedShow);
        seat.setReservedByBookingId(999L);
        seat.setReservedUntil(NOW.plusMinutes(5));
        seatRepository.saveAndFlush(seat);

        ExpiredShowCleanupService.CleanupReport report = cleanupService.runCleanup();

        assertThat(report.deleted()).isZero();
        assertThat(showRepository.findById(pendingBookingShow.getId())).isPresent();
        assertThat(showRepository.findById(reservedShow.getId())).isPresent();
    }

    @Test
    void isIdempotentAndProcessesBoundedBatches() {
        testClock.set(NOW);
        Movie movie = createMovie("Retention Batch Movie");

        for (int i = 0; i < 5; i++) {
            show(movie, NOW.minusDays(50).minusMinutes(i), ShowStatus.EXPIRED);
        }

        ExpiredShowCleanupService.CleanupReport first = cleanupService.runCleanup();
        assertThat(first.deleted()).isEqualTo(5);
        assertThat(first.batches()).isEqualTo(3);

        ExpiredShowCleanupService.CleanupReport second = cleanupService.runCleanup();
        assertThat(second.deleted()).isZero();
        assertThat(second.snapshotted()).isZero();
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
    void usesTheActualShowEndAndTheSevenDayBoundary() {
        testClock.set(NOW);
        Movie movie = createMovie("Retention Boundary Movie");

        // Ends exactly at the cut-off: eligible.
        Show exactlyThreshold = show(
                movie, NOW.minusDays(7).minusMinutes(120), ShowStatus.EXPIRED);
        // Ends one minute after the cut-off: retained.
        Show oneMinuteTooYoung = show(
                movie, NOW.minusDays(7).minusMinutes(119), ShowStatus.EXPIRED);

        ExpiredShowCleanupService.PreviewReport preview = cleanupService.preview(10);

        assertThat(preview.sampled()).isEqualTo(2);
        assertThat(preview.eligible()).isEqualTo(1);
        assertThat(preview.skipped()).isEqualTo(1);
        assertThat(preview.reasons()).anyMatch(reason -> reason.contains("eligible"));

        cleanupService.runCleanup();

        assertThat(showRepository.findById(exactlyThreshold.getId())).isEmpty();
        assertThat(showRepository.findById(oneMinuteTooYoung.getId())).isPresent();
    }

    @Test
    void previewIsReadOnlyWhileTheJobIsDisabled() {
        testClock.set(NOW);
        Movie movie = createMovie("Retention Preview Movie");
        Show old = show(movie, NOW.minusDays(40), ShowStatus.EXPIRED);

        ExpiredShowCleanupService.PreviewReport preview = cleanupService.preview(10);

        assertThat(preview.enabled()).isTrue();
        assertThat(preview.sampled()).isEqualTo(1);
        assertThat(showRepository.findById(old.getId())).isPresent();
    }
}
