package com.srh.cinepass;

import com.srh.cinepass.entity.Movie;
import com.srh.cinepass.entity.MovieStatus;
import com.srh.cinepass.entity.RetainedMovieSnapshot;
import com.srh.cinepass.service.MoviePermanentRetentionService;
import com.srh.cinepass.support.TicketTestSupport;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.context.TestPropertySource;

import java.time.LocalDate;
import java.time.LocalDateTime;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Permanent movie retention. A retired movie is removed only after its Indian
 * theatrical release date is at least the configured number of days old and no
 * live show still references it.
 */
@TestPropertySource(properties = {
        "app.movies.retention.enabled=true",
        "app.movies.retention.days=30"
})
class MoviePermanentRetentionServiceTests extends TicketTestSupport {

    private static final LocalDate TODAY = LocalDate.of(2026, 11, 15);

    @Autowired
    private MoviePermanentRetentionService retentionService;

    @BeforeEach
    void setUp() {
        testClock.set(LocalDateTime.of(2026, 11, 15, 2, 0));
    }

    private Movie archivedTmdbMovie(String title, Long tmdbId, LocalDate releaseDate) {
        Movie movie = createTmdbMovie(title, tmdbId, releaseDate);
        movie.setStatus(MovieStatus.ARCHIVED);
        movie.setArchivedAt(LocalDateTime.of(2026, 11, 15, 1, 0));
        return movieRepository.saveAndFlush(movie);
    }

    @Test
    void permanentlyRemovesAnEligibleRetiredMovieWithItsSnapshotAndTombstone() {
        Movie movie = archivedTmdbMovie("Retention Ready", 7001L, TODAY.minusDays(45));

        MoviePermanentRetentionService.RetentionReport report = retentionService.evaluate();

        assertThat(report.deleted()).isEqualTo(1);
        assertThat(report.snapshotted()).isEqualTo(1);
        assertThat(movieRepository.findById(movie.getId())).isEmpty();

        RetainedMovieSnapshot snapshot = retainedMovieSnapshotRepository
                .findByMovieId(movie.getId()).orElseThrow();
        assertThat(snapshot.getTitle()).isEqualTo("Retention Ready");
        assertThat(snapshot.getTmdbId()).isEqualTo(7001L);
        assertThat(snapshot.getIndiaTheatricalReleaseDate())
                .isEqualTo(TODAY.minusDays(45));

        assertThat(retiredMovieRepository.existsById(7001L)).isTrue();
    }

    @Test
    void keepsAMovieAtTwentyNineDaysAndRemovesItAtExactlyThirty() {
        Movie tooYoung = archivedTmdbMovie("Too Young", 7002L, TODAY.minusDays(29));
        Movie boundary = archivedTmdbMovie("Boundary", 7003L, TODAY.minusDays(30));

        retentionService.evaluate();

        assertThat(movieRepository.findById(tooYoung.getId())).isPresent();
        assertThat(movieRepository.findById(boundary.getId())).isEmpty();
    }

    @Test
    void neverRemovesAMovieThatStillHasALiveShow() {
        Movie movie = archivedTmdbMovie("Still Showing", 7004L, TODAY.minusDays(45));
        createShow(movie, LocalDateTime.of(2026, 11, 14, 10, 0));

        MoviePermanentRetentionService.RetentionReport report = retentionService.evaluate();

        assertThat(report.deleted()).isZero();
        assertThat(movieRepository.findById(movie.getId())).isPresent();
        assertThat(retainedMovieSnapshotRepository.findByMovieId(movie.getId())).isEmpty();
        assertThat(retiredMovieRepository.existsById(7004L)).isFalse();
    }

    @Test
    void neverRemovesAnActiveMovie() {
        Movie movie = createTmdbMovie("Active Movie", 7005L, TODAY.minusDays(45));

        MoviePermanentRetentionService.RetentionReport report = retentionService.evaluate();

        assertThat(report.deleted()).isZero();
        assertThat(movieRepository.findById(movie.getId())).isPresent();
    }

    @Test
    void manualMoviesGetASnapshotButNoTmdbTombstone() {
        Movie movie = createMovie("Manual Retired Movie");
        movie.setStatus(MovieStatus.ARCHIVED);
        movie.setReleaseDate(TODAY.minusDays(45));
        movieRepository.saveAndFlush(movie);

        retentionService.evaluate();

        assertThat(movieRepository.findById(movie.getId())).isEmpty();
        assertThat(retainedMovieSnapshotRepository.findByMovieId(movie.getId())).isPresent();
    }

    @Test
    void previewIsReadOnlyAndReportsEligibility() {
        Movie eligible = archivedTmdbMovie("Preview Eligible", 7006L, TODAY.minusDays(45));
        Movie blocked = archivedTmdbMovie("Preview Blocked", 7007L, TODAY.minusDays(45));
        createShow(blocked, LocalDateTime.of(2026, 11, 14, 10, 0));

        MoviePermanentRetentionService.PreviewReport preview = retentionService.preview(10);

        assertThat(preview.eligible()).isEqualTo(1);
        assertThat(preview.blockedByLiveShows()).isEqualTo(1);
        assertThat(movieRepository.findById(eligible.getId())).isPresent();
        assertThat(movieRepository.findById(blocked.getId())).isPresent();
    }

    @Test
    void isSafeToRunTwice() {
        archivedTmdbMovie("Repeated", 7008L, TODAY.minusDays(45));

        retentionService.evaluate();
        MoviePermanentRetentionService.RetentionReport second = retentionService.evaluate();

        assertThat(second.deleted()).isZero();
        assertThat(retiredMovieRepository.count()).isEqualTo(1);
        assertThat(retainedMovieSnapshotRepository.count()).isEqualTo(1);
    }
}
