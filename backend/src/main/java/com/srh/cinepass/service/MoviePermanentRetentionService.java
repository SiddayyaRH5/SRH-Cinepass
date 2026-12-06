package com.srh.cinepass.service;

import com.srh.cinepass.entity.Movie;
import com.srh.cinepass.entity.MovieStatus;
import com.srh.cinepass.repository.MovieRepository;
import com.srh.cinepass.repository.ShowRepository;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import java.time.Clock;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.List;

/**
 * Permanent retention for retired movies.
 *
 * <p>A movie is permanently removed once it is retired ({@code ARCHIVED}),
 * at least {@code app.movies.retention.days} (default 30) calendar days past
 * its Indian theatrical release date, and no live show still references it.
 * The live row is snapshotted first and a permanent TMDB tombstone is written,
 * so the customer history survives and the catalogue sync can never recreate
 * the movie.</p>
 *
 * <p>This phase is disabled by default. It must only be enabled after the
 * read-only preview has been reviewed and the show snapshots have been
 * backfilled in a staged rollout.</p>
 */
@Service
public class MoviePermanentRetentionService {

    private static final Logger log =
            LoggerFactory.getLogger(MoviePermanentRetentionService.class);

    public record RetentionReport(
            int evaluated,
            int snapshotted,
            int deleted,
            int skipped,
            List<String> reasons) {
    }

    public record PreviewReport(
            boolean enabled,
            int retentionDays,
            LocalDateTime evaluatedAt,
            int evaluated,
            int eligible,
            int blockedByLiveShows,
            List<String> details) {
    }

    private final MovieRepository movieRepository;
    private final ShowRepository showRepository;
    private final MovieRetentionWriter writer;
    private final Clock clock;

    private final boolean enabled;
    private final int retentionDays;

    public MoviePermanentRetentionService(
            MovieRepository movieRepository,
            ShowRepository showRepository,
            MovieRetentionWriter writer,
            Clock clock,
            @Value("${app.movies.retention.enabled:false}") boolean enabled,
            @Value("${app.movies.retention.days:30}") int retentionDays) {

        this.movieRepository = movieRepository;
        this.showRepository = showRepository;
        this.writer = writer;
        this.clock = clock;
        this.enabled = enabled;
        this.retentionDays = Math.max(1, retentionDays);
    }

    /** Runs one permanent-retention pass. Never throws for one movie. */
    public RetentionReport evaluate() {

        if (!enabled) {
            return new RetentionReport(0, 0, 0, 0, List.of());
        }

        LocalDateTime now = LocalDateTime.now(clock);
        LocalDate today = now.toLocalDate();

        List<Movie> movies = movieRepository.findByStatusOrderByIdAsc(MovieStatus.ARCHIVED);

        int snapshotted = 0;
        int deleted = 0;
        int skipped = 0;
        List<String> reasons = new ArrayList<>();

        for (Movie movie : movies) {
            try {
                LocalDate referenceDate = referenceDate(movie);

                if (referenceDate == null
                        || ChronoUnit.DAYS.between(referenceDate, today) < retentionDays) {
                    skipped++;
                    continue;
                }

                if (showRepository.existsByMovieId(movie.getId())) {
                    skipped++;
                    reasons.add(movie.getId() + ": live shows still exist");
                    continue;
                }

                if (writer.snapshotAndDelete(movie.getId(), now)) {
                    snapshotted++;
                    deleted++;
                } else {
                    skipped++;
                }
            } catch (RuntimeException ex) {
                skipped++;
                reasons.add("movie " + movie.getId() + ": " + safeMessage(ex));
                log.warn("Failed to permanently retain movie {}: {}",
                        movie.getId(), safeMessage(ex));
            }
        }

        log.info("Movie permanent retention finished: evaluated={}, deleted={}, skipped={}",
                movies.size(), deleted, skipped);

        return new RetentionReport(movies.size(), snapshotted, deleted, skipped, reasons);
    }

    /** Bounded, read-only dry run for a staged rollout. Never writes. */
    public PreviewReport preview(int limit) {

        LocalDateTime now = LocalDateTime.now(clock);
        LocalDate today = now.toLocalDate();
        int bounded = limit <= 0 ? 100 : Math.min(limit, 1000);

        List<Movie> movies = movieRepository.findByStatusOrderByIdAsc(MovieStatus.ARCHIVED);
        List<String> details = new ArrayList<>();

        int evaluated = 0;
        int eligible = 0;
        int blocked = 0;

        for (Movie movie : movies) {
            if (evaluated >= bounded) {
                break;
            }
            evaluated++;

            LocalDate referenceDate = referenceDate(movie);

            if (referenceDate == null
                    || ChronoUnit.DAYS.between(referenceDate, today) < retentionDays) {
                details.add(movie.getId() + ": not old enough");
                continue;
            }

            if (showRepository.existsByMovieId(movie.getId())) {
                blocked++;
                details.add(movie.getId() + ": live shows still exist");
                continue;
            }

            eligible++;
            details.add(movie.getId() + ": eligible for permanent removal");
        }

        return new PreviewReport(
                enabled, retentionDays, now, evaluated, eligible, blocked, details);
    }

    private LocalDate referenceDate(Movie movie) {
        return movie.getIndiaTheatricalReleaseDate() != null
                ? movie.getIndiaTheatricalReleaseDate()
                : movie.getReleaseDate();
    }

    private static String safeMessage(RuntimeException ex) {
        String message = ex.getMessage();
        return message == null || message.isBlank()
                ? ex.getClass().getSimpleName() : message;
    }

    public boolean isEnabled() {
        return enabled;
    }

    public int getRetentionDays() {
        return retentionDays;
    }
}
