package com.srh.cinepass.service;

import org.springframework.data.domain.Page;

import com.srh.cinepass.entity.AutomationRun;
import com.srh.cinepass.entity.Booking;
import com.srh.cinepass.entity.Movie;
import com.srh.cinepass.entity.MovieStatus;
import com.srh.cinepass.entity.RetainedMovieSnapshot;
import com.srh.cinepass.entity.RetainedShowSnapshot;
import com.srh.cinepass.entity.Show;
import com.srh.cinepass.entity.ShowStatus;
import com.srh.cinepass.entity.Ticket;
import com.srh.cinepass.repository.AutomationRunRepository;
import com.srh.cinepass.repository.BookingRepository;
import com.srh.cinepass.repository.MovieRepository;
import com.srh.cinepass.repository.RetainedMovieSnapshotRepository;
import com.srh.cinepass.repository.RetainedShowSnapshotRepository;
import com.srh.cinepass.repository.SeatRepository;
import com.srh.cinepass.repository.ShowRepository;
import com.srh.cinepass.repository.TicketRepository;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/**
 * Staged, no-delete snapshot backfill for the permanent retention rollout.
 *
 * <p>The backfill is independent from the destructive cleanup job. It walks the
 * retention candidates (expired shows that are old enough, retired movies that
 * are old enough and have no live show) and writes the immutable history that
 * the permanent removal will later depend on. It never deletes, archives,
 * detaches or fabricates anything: an existing snapshot is preserved, retries
 * are safe and every write travels in the caller's transaction.</p>
 *
 * <p>Execution is disabled by default and must be enabled by an operator before
 * the admin API can run it. The permanent deletion flags stay off until the
 * staged sequence (backfill, preview, verification, activation) is complete.</p>
 */
@Service
public class RetentionBackfillService {

    private static final Logger log =
            LoggerFactory.getLogger(RetentionBackfillService.class);

    /** Every show status the permanent retention job may eventually remove. */
    private static final List<ShowStatus> ELIGIBLE_STATUSES = List.of(
            ShowStatus.SCHEDULED,
            ShowStatus.EXPIRED,
            ShowStatus.COMPLETED,
            ShowStatus.CANCELLED,
            ShowStatus.ARCHIVED);

    public static final String BACKFILL_TRIGGER = "BACKFILL";

    private final ShowRepository showRepository;
    private final MovieRepository movieRepository;
    private final BookingRepository bookingRepository;
    private final SeatRepository seatRepository;
    private final TicketRepository ticketRepository;
    private final ShowRetentionWriter showRetentionWriter;
    private final MovieRetentionWriter movieRetentionWriter;
    private final ShowEndTimeCalculator endTimeCalculator;
    private final RetainedShowSnapshotRepository showSnapshotRepository;
    private final RetainedMovieSnapshotRepository movieSnapshotRepository;
    private final ShowRetentionLeaseService leaseService;
    private final AutomationRunRepository automationRunRepository;
    private final Clock clock;

    private final boolean enabled;
    private final int retentionDays;
    private final int movieRetentionDays;
    private final int batchSize;
    private final int maxBatches;

    public RetentionBackfillService(
            ShowRepository showRepository,
            MovieRepository movieRepository,
            BookingRepository bookingRepository,
            SeatRepository seatRepository,
            TicketRepository ticketRepository,
            ShowRetentionWriter showRetentionWriter,
            MovieRetentionWriter movieRetentionWriter,
            ShowEndTimeCalculator endTimeCalculator,
            RetainedShowSnapshotRepository showSnapshotRepository,
            RetainedMovieSnapshotRepository movieSnapshotRepository,
            ShowRetentionLeaseService leaseService,
            AutomationRunRepository automationRunRepository,
            Clock clock,
            @Value("${app.retention.backfill.enabled:false}") boolean enabled,
            @Value("${app.shows.retention.days:7}") int retentionDays,
            @Value("${app.movies.retention.days:30}") int movieRetentionDays,
            @Value("${app.shows.retention.batch-size:100}") int batchSize,
            @Value("${app.shows.retention.max-batches:100}") int maxBatches) {

        this.showRepository = showRepository;
        this.movieRepository = movieRepository;
        this.bookingRepository = bookingRepository;
        this.seatRepository = seatRepository;
        this.ticketRepository = ticketRepository;
        this.showRetentionWriter = showRetentionWriter;
        this.movieRetentionWriter = movieRetentionWriter;
        this.endTimeCalculator = endTimeCalculator;
        this.showSnapshotRepository = showSnapshotRepository;
        this.movieSnapshotRepository = movieSnapshotRepository;
        this.leaseService = leaseService;
        this.automationRunRepository = automationRunRepository;
        this.clock = clock;
        this.enabled = enabled;
        this.retentionDays = Math.max(1, retentionDays);
        this.movieRetentionDays = Math.max(1, movieRetentionDays);
        this.batchSize = Math.max(1, Math.min(batchSize, 1000));
        this.maxBatches = Math.max(1, Math.min(maxBatches, 10000));
    }

    /**
     * One backfill pass. Writes snapshots only; never deletes a live
     * show/movie row and never detaches a booking. Re-runs are safe because
     * snapshots are keyed by their original identifiers and writes are
     * create-or-fetch.
     */
    @Transactional
    public BackfillReport runBackfill() {

        LocalDateTime startedAt = LocalDateTime.now(clock);
        LocalDateTime now = startedAt;

        if (!enabled) {
            return BackfillReport.inactive(startedAt, startedAt);
        }

        String owner = "retention-backfill-" + UUID.randomUUID();
        leaseService.ensureLeaseRow();

        if (!leaseService.tryAcquire(owner)) {
            LocalDateTime skippedAt = LocalDateTime.now(clock);
            return new BackfillReport(
                    false,
                    "SKIPPED",
                    startedAt,
                    skippedAt,
                    0, 0, 0, 0, 0, 0, 0, 0, 0,
                    List.of("lease-not-acquired"));
        }

        int showsEvaluated = 0;
        int showsSnapshotted = 0;
        int showsExisting = 0;
        int showsSkipped = 0;
        int moviesEvaluated = 0;
        int moviesSnapshotted = 0;
        int moviesSkipped = 0;
        int bookingsSnapshotted = 0;
        int ticketsSnapshotted = 0;
        List<String> reasons = new ArrayList<>();

        LocalDateTime finishedAt = now;
        String status = "SUCCESS";
        int batches = 0;

        try {
            LocalDateTime threshold = now.minusDays(retentionDays);

            while (batches < maxBatches) {
                List<Long> ids = showRepository.findRetentionCandidateIds(
                        threshold, ELIGIBLE_STATUSES, PageRequest.of(0, batchSize));

                if (ids.isEmpty()) {
                    break;
                }

                for (Long showId : ids) {
                    showsEvaluated++;

                    Show show = showRepository.findById(showId).orElse(null);
                    if (show == null) {
                        showsSkipped++;
                        continue;
                    }

                    LocalDateTime endTime = endTimeCalculator.endTime(show);

                    if (endTime == null || endTime.isAfter(threshold)) {
                        showsSkipped++;
                        reasons.add("show " + showId + ": ends after the retention cut-off");
                        continue;
                    }

                    if (seatRepository.countActiveReservationsByShowId(showId, now) > 0) {
                        showsSkipped++;
                        reasons.add("show " + showId + ": active seat reservation");
                        continue;
                    }

                    if (bookingRepository.countUnresolvedForShow(showId) > 0) {
                        showsSkipped++;
                        reasons.add("show " + showId + ": unresolved booking or payment");
                        continue;
                    }

                    boolean existed = showSnapshotRepository.existsByShowId(showId);
                    RetainedShowSnapshot snapshot = showRetentionWriter.ensureSnapshot(showId, now);

                    if (snapshot == null) {
                        showsSkipped++;
                        continue;
                    }

                    if (existed) {
                        showsExisting++;
                        continue;
                    }

                    showsSnapshotted++;
                    List<Booking> bookings = bookingRepository.findByShowId(showId);
                    bookingsSnapshotted += bookings.size();

                    for (Booking booking : bookings) {
                        for (Ticket ticket : ticketRepository.findAllByBookingId(booking.getId())) {
                            ticketsSnapshotted++;
                        }
                    }
                }

                batches++;
                if (ids.size() < batchSize) {
                    break;
                }
            }

            finishedAt = LocalDateTime.now(clock);

            LocalDate today = finishedAt.toLocalDate();
            int movieOffset = 0;

            while (true) {
                Page<Movie> moviesPage = movieRepository.findByStatusOrderByIdAsc(
                        MovieStatus.ARCHIVED, PageRequest.of(movieOffset, batchSize));

                List<Movie> movies = moviesPage.getContent();
                boolean lastPage = !moviesPage.hasNext();

                for (Movie movie : movies) {
                    moviesEvaluated++;

                    LocalDate referenceDate = movie.getIndiaTheatricalReleaseDate() != null
                            ? movie.getIndiaTheatricalReleaseDate()
                            : movie.getReleaseDate();

                    if (referenceDate == null
                            || java.time.temporal.ChronoUnit.DAYS.between(referenceDate, today)
                            < movieRetentionDays) {
                        moviesSkipped++;
                        continue;
                    }

                    if (showRepository.existsByMovieId(movie.getId())) {
                        moviesSkipped++;
                        reasons.add("movie " + movie.getId() + ": live shows still exist");
                        continue;
                    }

                    boolean existed = movieSnapshotRepository.existsByMovieId(movie.getId());
                    RetainedMovieSnapshot snapshot = movieRetentionWriter.ensureSnapshot(
                            movie.getId(), finishedAt);

                    if (snapshot == null) {
                        moviesSkipped++;
                        continue;
                    }

                    if (existed) {
                        moviesSkipped++;
                        continue;
                    }

                    moviesSnapshotted++;
                }

                if (lastPage) {
                    break;
                }

                movieOffset += batchSize;
            }

            finishedAt = LocalDateTime.now(clock);

            if (reasons.isEmpty() && showsSkipped == 0 && moviesSkipped == 0) {
                status = "SUCCESS";
            } else {
                status = "PARTIAL";
            }

            AutomationRun run = recordBackfillRun(
                    startedAt,
                    finishedAt,
                    status,
                    summarise(status, reasons, showsSkipped, moviesSkipped),
                    showsSnapshotted,
                    showsSkipped,
                    moviesSnapshotted,
                    moviesSkipped);

            log.info(
                    "Retention snapshot backfill finished: shows evaluated={}, snapshotted={}, existing={}, skipped={}; movies evaluated={}, snapshotted={}, skipped={}",
                    showsEvaluated, showsSnapshotted, showsExisting, showsSkipped,
                    moviesEvaluated, moviesSnapshotted, moviesSkipped);

            return new BackfillReport(
                    true,
                    status,
                    startedAt,
                    finishedAt,
                    showsEvaluated,
                    showsSnapshotted,
                    showsExisting,
                    showsSkipped,
                    moviesEvaluated,
                    moviesSnapshotted,
                    moviesSkipped,
                    bookingsSnapshotted,
                    ticketsSnapshotted,
                    reasons);

        } catch (RuntimeException ex) {
            log.error("Retention snapshot backfill failed", ex);
            return new BackfillReport(
                    true,
                    "FAILED",
                    startedAt,
                    LocalDateTime.now(clock),
                    0, 0, 0, 0, 0, 0, 0, 0, 0,
                    List.of("backfill failed: " + safeMessage(ex)));
        } finally {
            leaseService.release(owner);
        }
    }

    /**
     * Bounded, strictly read-only dry run. No snapshot is written and no row is
     * deleted while the backfill is being previewed.
     */
    public BackfillPreview preview(int limit) {

        LocalDateTime now = LocalDateTime.now(clock);
        LocalDateTime threshold = now.minusDays(retentionDays);
        int bounded = limit <= 0 ? batchSize : Math.min(limit, 1000);

        List<Long> ids = showRepository.findRetentionCandidateIds(
                threshold, ELIGIBLE_STATUSES, PageRequest.of(0, bounded));

        List<String> reasons = new ArrayList<>();
        int eligible = 0;
        int skipped = 0;
        int existing = 0;

        for (Long id : ids) {
            Show show = showRepository.findById(id).orElse(null);

            if (show == null) {
                skipped++;
                continue;
            }

            LocalDateTime end = endTimeCalculator.endTime(show);

            if (end == null || end.isAfter(threshold)) {
                skipped++;
                reasons.add("show " + id + ": ends after the retention cut-off");
                continue;
            }

            if (seatRepository.countActiveReservationsByShowId(id, now) > 0) {
                skipped++;
                reasons.add("show " + id + ": active seat reservation");
                continue;
            }

            if (bookingRepository.countUnresolvedForShow(id) > 0) {
                skipped++;
                reasons.add("show " + id + ": unresolved booking or payment");
                continue;
            }

            if (showSnapshotRepository.existsByShowId(id)) {
                existing++;
                continue;
            }

            eligible++;
            reasons.add("show " + id + ": eligible for snapshot backfill, ended " + end);
        }

        return new BackfillPreview(
                enabled,
                retentionDays,
                movieRetentionDays,
                now,
                ids.size(),
                eligible,
                existing,
                skipped,
                reasons);
    }

    /**
     * Operator-facing status: feature flag, retention windows, batch knobs and
     * the latest backfill audit outcome with the number of candidates that still
     * lack an immutable snapshot.
     */
    public BackfillStatus status() {

        LocalDateTime now = LocalDateTime.now(clock);
        LocalDateTime threshold = now.minusDays(retentionDays);
        List<AutomationRun> runs = automationRunRepository
                .findByTriggerTypeOrderByStartedAtDesc(BACKFILL_TRIGGER);

        AutomationRun lastRun = runs.stream().findFirst().orElse(null);

        return new BackfillStatus(
                enabled,
                retentionDays,
                movieRetentionDays,
                batchSize,
                maxBatches,
                lastRun == null ? null : lastRun.getStartedAt(),
                lastRun == null ? null : lastRun.getOutcome(),
                showRepository.countRetentionCandidatesWithoutSnapshot(threshold, ELIGIBLE_STATUSES),
                movieRepository.countRetiredMoviesWithoutSnapshot(MovieStatus.ARCHIVED, now));
    }

    /**
     * Most recent backfill audit runs, newest first, so the admin dashboard can
     * show what the staged backfill actually did after a restart.
     */
    public List<AutomationRun> recentBackfillRuns() {
        return automationRunRepository.findByTriggerTypeOrderByStartedAtDesc(BACKFILL_TRIGGER);
    }

    public boolean isBackfillEnabled() {
        return enabled;
    }

    public int getRetentionDays() {
        return retentionDays;
    }

    public int getMovieRetentionDays() {
        return movieRetentionDays;
    }

    public int getBatchSize() {
        return batchSize;
    }

    public int getMaxBatches() {
        return maxBatches;
    }

    /**
     * Persists the outcome of a backfill execution into the append-only
     * automation audit trail. Backfill runs never delete anything; the counters
     * reuse the retention columns added by migration 017 so no new schema object
     * is required.
     */
    public AutomationRun recordBackfillRun(
            LocalDateTime startedAt,
            LocalDateTime finishedAt,
            String outcome,
            String message,
            int showsSnapshotted,
            int showsSkipped,
            int moviesSnapshotted,
            int moviesSkipped) {

        AutomationRun run = new AutomationRun();
        run.setTriggerType(BACKFILL_TRIGGER);
        run.setStartedAt(startedAt);
        run.setFinishedAt(finishedAt);
        run.setOutcome(outcome);
        run.setMessage(truncate(message));
        run.setShowsSnapshotted(showsSnapshotted);
        run.setShowsDeleted(0);
        run.setShowsRetentionSkipped(showsSkipped);
        run.setMoviesSnapshotted(moviesSnapshotted);
        run.setMoviesDeleted(0);
        run.setMoviesRetentionSkipped(moviesSkipped);

        try {
            return automationRunRepository.saveAndFlush(run);
        } catch (RuntimeException ex) {
            log.error("Failed to record the retention snapshot backfill run", ex);
            return run;
        }
    }

    private static String safeMessage(RuntimeException ex) {
        String message = ex.getMessage();
        return message == null || message.isBlank() ? ex.getClass().getSimpleName() : message;
    }

    private static String summarise(
            String status,
            List<String> reasons,
            int showsSkipped,
            int moviesSkipped) {

        if ("SUCCESS".equals(status)) {
            return "completed";
        }

        StringBuilder summary = new StringBuilder(status);

        if (!reasons.isEmpty()) {
            summary.append(": ").append(String.join("; ", reasons));
        }

        if (showsSkipped > 0 || moviesSkipped > 0) {
            summary.append(" (skipped=").append(showsSkipped + moviesSkipped).append(")");
        }

        return summary.toString();
    }

    private static String truncate(String value) {
        if (value == null) {
            return null;
        }
        return value.length() <= 1000 ? value : value.substring(0, 1000);
    }

    /**
     * Immutable result of one snapshot backfill execution.
     *
     * @param executed            whether the backfill actually ran
     * @param status               {@code SUCCESS}, {@code PARTIAL} or {@code FAILED}
     * @param startedAt            when the run started
     * @param finishedAt           when the run finished
     * @param showsEvaluated       number of historical shows examined
     * @param showsSnapshotted    number of show snapshots created
     * @param showsExisting        number of shows whose snapshot already existed
     * @param showsSkipped        number of shows that were not yet eligible
     * @param moviesEvaluated     number of retired movies examined
     * @param moviesSnapshotted   number of movie snapshots created
     * @param moviesSkipped       number of retired movies that were not yet eligible
     * @param bookingsSnapshotted number of booking snapshots ensured
     * @param ticketsSnapshotted  number of ticket snapshots ensured
     * @param reasons              human-readable, credential-free skip/failure notes
     */
    public record BackfillReport(
            boolean executed,
            String status,
            LocalDateTime startedAt,
            LocalDateTime finishedAt,
            int showsEvaluated,
            int showsSnapshotted,
            int showsExisting,
            int showsSkipped,
            int moviesEvaluated,
            int moviesSnapshotted,
            int moviesSkipped,
            int bookingsSnapshotted,
            int ticketsSnapshotted,
            List<String> reasons) {

        public static BackfillReport inactive(LocalDateTime startedAt, LocalDateTime finishedAt) {
            return new BackfillReport(
                    false, "SKIPPED", startedAt, finishedAt, 0, 0, 0, 0, 0, 0, 0, 0, 0, List.of("disabled"));
        }
    }

    /**
     * Immutable, read-only dry-run result of the snapshot backfill.
     *
     * @param enabled         whether the backfill feature is enabled
     * @param retentionDays  show retention window in days
     * @param movieRetentionDays  movie retention window in days
     * @param evaluatedAt     when the preview ran
     * @param sampled         number of candidates inspected
     * @param eligible        number of candidates that still need a snapshot
     * @param existing        number of candidates whose snapshot already exists
     * @param skipped         number of candidates that were not eligible
     * @param reasons         why a candidate was skipped or eligible
     */
    public record BackfillPreview(
            boolean enabled,
            int retentionDays,
            int movieRetentionDays,
            LocalDateTime evaluatedAt,
            int sampled,
            int eligible,
            int existing,
            int skipped,
            List<String> reasons) {
    }

    /**
     * Immutable operator-facing backfill status.
     *
     * @param enabled            whether the backfill may be executed
     * @param retentionDays      show retention window in days
     * @param movieRetentionDays movie retention window in days
     * @param batchSize          snapshot backfill batch size
     * @param maxBatches         maximum number of backfill batches per run
     * @param lastRunAt          when the latest backfill run started
     * @param lastOutcome        outcome of the latest backfill run
     * @param pendingShows       eligible shows that still lack a snapshot
     * @param pendingMovies      retired movies that are eligible but unsnapshotted
     */
    public record BackfillStatus(
            boolean enabled,
            int retentionDays,
            int movieRetentionDays,
            int batchSize,
            int maxBatches,
            LocalDateTime lastRunAt,
            String lastOutcome,
            long pendingShows,
            long pendingMovies) {
    }
}
