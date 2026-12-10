package com.srh.cinepass;

import com.srh.cinepass.entity.AutomationRun;
import com.srh.cinepass.entity.Booking;
import com.srh.cinepass.entity.Movie;
import com.srh.cinepass.entity.MovieStatus;
import com.srh.cinepass.entity.RetainedMovieSnapshot;
import com.srh.cinepass.entity.RetainedShowSnapshot;
import com.srh.cinepass.entity.RetainedTicketSnapshot;
import com.srh.cinepass.entity.Show;
import com.srh.cinepass.entity.ShowStatus;
import com.srh.cinepass.entity.Ticket;
import com.srh.cinepass.entity.User;
import com.srh.cinepass.service.RetentionBackfillService;
import com.srh.cinepass.support.TicketTestSupport;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.context.TestPropertySource;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Staged permanent-retention snapshot backfill. The backfill writes
 * immutable history only; it never deletes a live show/movie row and never
 * detaches a booking.
 */
@TestPropertySource(properties = {
        "app.retention.backfill.enabled=true",
        "app.shows.retention.enabled=true",
        "app.shows.retention.days=7",
        "app.shows.retention.batch-size=2",
        "app.movies.retention.days=30"
})
class RetentionBackfillServiceTests extends TicketTestSupport {

    private static final LocalDateTime NOW =
            LocalDateTime.of(2026, 12, 1, 12, 0);

    @Autowired
    private RetentionBackfillService backfillService;

    private Show show(Movie movie, LocalDateTime start, ShowStatus status) {
        Show show = createShow(movie, start);
        if (status != null) {
            show.setStatus(status);
            showRepository.saveAndFlush(show);
        }
        return show;
    }

    @Test
    void backfillSnapshotsEligibleShowsWithoutDeletingOrDetachingThem() {
        testClock.set(NOW);
        Movie movie = createMovie("Backfill History Movie");
        User customer = createUser("Backfill Customer", "USER");

        Show old = show(movie, NOW.minusDays(40), ShowStatus.EXPIRED);
        Booking booking = createConfirmedBooking(customer, old);
        Ticket ticket = issueTicket(booking);

        RetentionBackfillService.BackfillReport report = backfillService.runBackfill();

        assertThat(report.executed()).isTrue();
        assertThat(report.status()).isEqualTo("SUCCESS");
        assertThat(report.showsEvaluated()).isEqualTo(1);
        assertThat(report.showsSnapshotted()).isEqualTo(1);
        assertThat(report.bookingsSnapshotted()).isEqualTo(1);
        assertThat(report.ticketsSnapshotted()).isEqualTo(1);

        // The backfill never deletes the live show.
        assertThat(showRepository.findById(old.getId())).isPresent();

        // The backfill does not detach the booking from the live show; the
        // snapshot link is attached later, atomically, by the cleanup job.
        Booking stored = bookingRepository.findById(booking.getId()).orElseThrow();
        assertThat(stored.getShow()).isNotNull();
        assertThat(stored.getShow().getId()).isEqualTo(old.getId());
        assertThat(stored.getShowSnapshot()).isNull();

        RetainedShowSnapshot snapshot = retainedShowSnapshotRepository
                .findByShowId(old.getId()).orElseThrow();
        assertThat(snapshot.getMovieTitle()).isEqualTo("Backfill History Movie");
        assertThat(snapshot.getShowEndTime())
                .isEqualTo(old.getShowDateTime().plusMinutes(120));

        assertThat(retainedBookingSnapshotRepository.findByBookingId(booking.getId()))
                .isPresent();

        RetainedTicketSnapshot ticketSnapshot = retainedTicketSnapshotRepository
                .findByTicketId(ticket.getId()).orElseThrow();
        assertThat(ticketSnapshot.getTicketReference()).isNotBlank();
        assertThat(ticketSnapshot.getStatus()).isEqualTo("BOOKED");
        assertThat(ticketSnapshot.getBookingSnapshotId())
                .isEqualTo(retainedBookingSnapshotRepository.findByBookingId(booking.getId())
                        .orElseThrow()
                        .getId());
    }

    @Test
    void backfillIsIdempotentAndPreservesExistingSnapshots() {
        testClock.set(NOW);
        Movie movie = createMovie("Backfill Repeat Movie");
        Show old = show(movie, NOW.minusDays(40), ShowStatus.EXPIRED);

        RetentionBackfillService.BackfillReport first = backfillService.runBackfill();
        RetentionBackfillService.BackfillReport second = backfillService.runBackfill();

        assertThat(first.showsSnapshotted()).isEqualTo(1);
        assertThat(second.showsSnapshotted()).isZero();
        assertThat(second.showsExisting()).isEqualTo(1);
        assertThat(second.status()).isEqualTo("SUCCESS");
        assertThat(showRepository.findById(old.getId())).isPresent();
    }

    @Test
    void backfillSkipsShowsThatAreNotYetEligible() {
        testClock.set(NOW);
        Movie movie = createMovie("Backfill Future Movie");
        Show upcoming = show(movie, NOW.plusDays(5), ShowStatus.SCHEDULED);

        RetentionBackfillService.BackfillReport report = backfillService.runBackfill();

        assertThat(report.showsEvaluated()).isZero();
        assertThat(report.showsSnapshotted()).isZero();
        assertThat(retainedShowSnapshotRepository.findByShowId(upcoming.getId())).isEmpty();
    }

    @Test
    void backfillSkipsShowsWithUnresolvedDependencies() {
        testClock.set(NOW);
        Movie movie = createMovie("Backfill Pending Movie");
        User customer = createUser("Backfill Pending Customer", "USER");

        Show pendingShow = show(movie, NOW.minusDays(40), ShowStatus.EXPIRED);
        createBooking(customer, pendingShow, "PENDING", "PENDING");

        RetentionBackfillService.BackfillReport report = backfillService.runBackfill();

        assertThat(report.showsSnapshotted()).isZero();
        assertThat(showRepository.findById(pendingShow.getId())).isPresent();
    }

    @Test
    void backfillPreviewIsReadOnlyAndBounded() {
        testClock.set(NOW);
        Movie movie = createMovie("Backfill Preview Movie");
        Show old = show(movie, NOW.minusDays(40), ShowStatus.EXPIRED);

        RetentionBackfillService.BackfillPreview preview = backfillService.preview(10);

        assertThat(preview.enabled()).isTrue();
        assertThat(preview.retentionDays()).isEqualTo(7);
        assertThat(preview.movieRetentionDays()).isEqualTo(30);
        assertThat(preview.sampled()).isEqualTo(1);
        assertThat(preview.eligible()).isEqualTo(1);
        assertThat(showRepository.findById(old.getId())).isPresent();
    }

    @Test
    void backfillStatusReportsPendingCandidatesAndLastRun() {
        Movie withoutSnapshot = createTmdbMovie(
                "Pending Retired Movie", 7103L, LocalDate.of(2026, 9, 1));
        withoutSnapshot.setStatus(MovieStatus.ARCHIVED);
        withoutSnapshot.setArchivedAt(NOW.minusDays(60));
        movieRepository.saveAndFlush(withoutSnapshot);

        Movie withSnapshot = createTmdbMovie(
                "Snapshotted Retired Movie", 7104L, LocalDate.of(2026, 9, 1));
        withSnapshot.setStatus(MovieStatus.ARCHIVED);
        withSnapshot.setArchivedAt(NOW.minusDays(60));
        movieRepository.saveAndFlush(withSnapshot);
        RetainedMovieSnapshot snapshot = new RetainedMovieSnapshot();
        snapshot.setMovieId(withSnapshot.getId());
        snapshot.setTmdbId(withSnapshot.getTmdbId());
        snapshot.setSnapshotCreatedAt(NOW);
        retainedMovieSnapshotRepository.saveAndFlush(snapshot);

        RetentionBackfillService.BackfillStatus status = backfillService.status();

        assertThat(status.enabled()).isTrue();
        assertThat(status.retentionDays()).isEqualTo(7);
        assertThat(status.movieRetentionDays()).isEqualTo(30);
        assertThat(status.batchSize()).isEqualTo(2);
        assertThat(status.lastOutcome()).isNull();
        assertThat(status.pendingMovies()).isEqualTo(1);
    }

    @Test
    void backfillExecutionRecordsAnAuditRun() {
        testClock.set(NOW);
        Movie movie = createMovie("Backfill Audit Movie");
        Show old = show(movie, NOW.minusDays(40), ShowStatus.EXPIRED);

        RetentionBackfillService.BackfillReport report = backfillService.runBackfill();
        List<AutomationRun> runs = backfillService.recentBackfillRuns();

        assertThat(runs).hasSize(1);
        assertThat(runs.get(0).getTriggerType())
                .isEqualTo(RetentionBackfillService.BACKFILL_TRIGGER);
        assertThat(runs.get(0).getOutcome()).isEqualTo(report.status());
        assertThat(runs.get(0).getShowsSnapshotted()).isEqualTo(report.showsSnapshotted());
    }

    @Test
    void backfillSnapshotsRetiredMoviesWithoutDeletingThem() {
        testClock.set(NOW);
        Movie movie = createTmdbMovie(
                "Backfill Retired Movie", 7101L, LocalDate.of(2026, 11, 15).minusDays(60));
        movie.setStatus(MovieStatus.ARCHIVED);
        movie.setArchivedAt(NOW.minusDays(60));
        movieRepository.saveAndFlush(movie);

        RetentionBackfillService.BackfillReport report = backfillService.runBackfill();

        assertThat(report.moviesEvaluated()).isEqualTo(1);
        assertThat(report.moviesSnapshotted()).isEqualTo(1);
        assertThat(movieRepository.findById(movie.getId())).isPresent();

        RetainedMovieSnapshot snapshot = retainedMovieSnapshotRepository
                .findByMovieId(movie.getId()).orElseThrow();
        assertThat(snapshot.getTitle()).isEqualTo("Backfill Retired Movie");
        assertThat(snapshot.getTmdbId()).isEqualTo(7101L);
        assertThat(retiredMovieRepository.existsById(7101L)).isFalse();
    }

    @Test
    void backfillSkipsRetiredMoviesThatStillHaveLiveShows() {
        testClock.set(NOW);
        Movie movie = createTmdbMovie(
                "Backfill Blocked Movie", 7102L, LocalDate.of(2026, 11, 15).minusDays(60));
        movie.setStatus(MovieStatus.ARCHIVED);
        movie.setArchivedAt(NOW.minusDays(60));
        movieRepository.saveAndFlush(movie);

        Show live = createShow(movie, NOW.plusDays(5));
        live.setStatus(ShowStatus.SCHEDULED);
        showRepository.saveAndFlush(live);

        RetentionBackfillService.BackfillReport report = backfillService.runBackfill();

        assertThat(report.moviesSnapshotted()).isZero();
        assertThat(retainedMovieSnapshotRepository.findByMovieId(movie.getId())).isEmpty();
        assertThat(movieRepository.findById(movie.getId())).isPresent();
    }
}
