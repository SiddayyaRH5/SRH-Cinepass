package com.srh.cinepass;

import com.srh.cinepass.dto.AuthShowcaseMovie;
import com.srh.cinepass.dto.AuthShowcaseView;
import com.srh.cinepass.entity.Movie;
import com.srh.cinepass.entity.MovieStatus;
import com.srh.cinepass.repository.MovieRepository;
import com.srh.cinepass.repository.RetiredMovieRepository;
import com.srh.cinepass.scheduler.AuthShowcaseScheduler;
import com.srh.cinepass.service.AuthShowcaseService;
import com.srh.cinepass.service.TmdbService;
import com.srh.cinepass.support.TmdbStubServer;

import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import org.springframework.scheduling.annotation.Scheduled;

import java.io.IOException;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * Behaviour of the login/signup showcase against a local TMDB stub.
 *
 * <p>The real TMDB API is never contacted. The tests cover the daily pool
 * refresh, ranking and de-duplication, the weekly re-selection, the retained
 * last-good list on failure, the local catalogue fallback and the scheduler
 * contract.</p>
 */
class AuthShowcaseServiceTests {

    private static final Clock CLOCK =
            Clock.fixed(Instant.parse("2026-12-13T09:00:00Z"), ZoneOffset.UTC);

    private static final LocalDate TODAY = LocalDate.of(2026, 12, 13);

    private static final String TRENDING = "/3/trending/movie/day";
    private static final String POPULAR = "/3/movie/popular";
    private static final String NOW_PLAYING = "/3/movie/now_playing";
    private static final String UPCOMING = "/3/movie/upcoming";
    private static final String DISCOVER = "/3/discover/movie";

    private static TmdbStubServer server;

    private MovieRepository movieRepository;
    private RetiredMovieRepository retiredMovieRepository;

    @BeforeAll
    static void startStubServer() throws IOException {
        server = new TmdbStubServer();
    }

    @AfterAll
    static void stopStubServer() {
        server.close();
    }

    @BeforeEach
    void setUp() {
        movieRepository = mock(MovieRepository.class);
        retiredMovieRepository = mock(RetiredMovieRepository.class);

        when(movieRepository.findByTmdbId(any())).thenReturn(Optional.empty());
        when(movieRepository.findActiveMovies(any())).thenReturn(List.of());
        when(retiredMovieRepository.existsById(any())).thenReturn(false);

        givenEmptyLists();
    }

    // ---------------------------------------------------------------
    // Daily refresh, ranking and de-duplication
    // ---------------------------------------------------------------

    @Test
    void dailyRefreshRanksOnTmdbSignalsAndCollapsesDuplicates() {

        // 1001 is the strongest: trending #1, Indian, now playing, recent.
        server.respond(TRENDING, list(
                movie(1001, "Trending Indian Hit", "/p1001.jpg", "/b1001.jpg",
                        "hi", "2026-12-01", 8.8, 4200, 240.0, 28),
                movie(1002, "Trending Runner Up", "/p1002.jpg", "/b1002.jpg",
                        "en", "2026-06-01", 6.4, 800, 90.0, 18)));

        // 1001 appears in the regional list as well and must not duplicate.
        server.respond(POPULAR, list(
                movie(1001, "Trending Indian Hit", "/p1001.jpg", "/b1001.jpg",
                        "hi", "2026-12-01", 8.8, 4200, 240.0, 28),
                movie(1003, "Popular Drama", "/p1003.jpg", "/b1003.jpg",
                        "ta", "2026-05-10", 7.9, 2600, 180.0, 18)));

        server.respond(NOW_PLAYING, list(
                movie(1001, "Trending Indian Hit", "/p1001.jpg", "/b1001.jpg",
                        "hi", "2026-12-01", 8.8, 4200, 240.0, 28)));

        server.respond(UPCOMING, list(
                movie(1004, "Soon Releasing", "/p1004.jpg", "/b1004.jpg",
                        "te", "2027-01-20", 7.0, 150, 60.0, 12)));

        server.respond(DISCOVER, list(
                movie(1005, "Indian Discovery", "/p1005.jpg", "/b1005.jpg",
                        "ml", "2026-09-01", 7.4, 900, 120.0, 18)));

        AuthShowcaseService service = serviceWithToken("test-token", 5, 30);

        assertThat(service.refreshTrending()).isTrue();

        AuthShowcaseView view = service.getShowcase();

        assertThat(view.movies()).hasSize(5);

        // De-duplicated by TMDB id, so 1001 appears exactly once even though
        // it was returned by three lists. The upcoming title (1004) and the
        // Indian discovery title (1005) both make the cut.
        assertThat(view.movies())
                .extracting(AuthShowcaseMovie::title)
                .containsExactlyInAnyOrder(
                        "Trending Indian Hit",
                        "Trending Runner Up",
                        "Popular Drama",
                        "Soon Releasing",
                        "Indian Discovery");

        // The strongest trending, Indian, now-playing title leads the list.
        assertThat(view.movies().get(0).title()).isEqualTo("Trending Indian Hit");
        assertThat(view.movies().get(0).genres()).contains("Action");
        assertThat(view.movies().get(0).backdropUrl()).endsWith("/b1001.jpg");
        assertThat(view.movies().get(0).posterUrl()).endsWith("/p1001.jpg");
    }

    @Test
    void refreshPrefersTheBackdropAndFallsBackToThePoster() {

        server.respond(TRENDING, list(
                movie(2001, "Backdrop Movie", "/p2001.jpg", "/b2001.jpg",
                        "hi", "2026-12-02", 8.0, 500, 80.0, 28),
                movie(2002, "Poster Only Movie", "/p2002.jpg", "",
                        "ta", "2026-12-03", 8.1, 600, 70.0, 18)));

        AuthShowcaseService service = serviceWithToken("test-token", 4, 30);

        assertThat(service.refreshTrending()).isTrue();

        var movies = service.getShowcase().movies();

        var backdropMovie = movies.stream()
                .filter(m -> "Backdrop Movie".equals(m.title()))
                .findFirst()
                .orElseThrow();

        var posterOnly = movies.stream()
                .filter(m -> "Poster Only Movie".equals(m.title()))
                .findFirst()
                .orElseThrow();

        assertThat(backdropMovie.backdropUrl()).isNotNull();
        assertThat(posterOnly.backdropUrl()).isNull();
        assertThat(posterOnly.posterUrl()).endsWith("/p2002.jpg");
    }

    @Test
    void duplicateTitlesFromDifferentIdsAreOnlyShownOnce() {

        server.respond(TRENDING, list(
                movie(3001, "Same Movie", "/p3001.jpg", "/b3001.jpg",
                        "hi", "2026-11-01", 8.0, 500, 90.0, 28),
                movie(3002, "Same Movie", "/p3002.jpg", "/b3002.jpg",
                        "hi", "2026-11-01", 8.0, 500, 90.0, 28)));

        AuthShowcaseService service = serviceWithToken("test-token", 6, 30);

        assertThat(service.refreshTrending()).isTrue();

        assertThat(service.getShowcase().movies())
                .extracting(m -> m.title())
                .containsExactly("Same Movie");
    }

    @Test
    void refreshRespectsTheConfiguredMaximum() {

        server.respond(TRENDING, list(
                movie(8001, "Maximum One", "/p8001.jpg", "/b8001.jpg",
                        "hi", "2026-12-01", 8.0, 900, 120.0, 28),
                movie(8002, "Maximum Two", "/p8002.jpg", "/b8002.jpg",
                        "ta", "2026-12-02", 7.8, 700, 100.0, 18),
                movie(8003, "Maximum Three", "/p8003.jpg", "/b8003.jpg",
                        "te", "2026-12-03", 7.6, 500, 80.0, 12)));

        AuthShowcaseService service = serviceWithToken("test-token", 2, 30);

        assertThat(service.refreshTrending()).isTrue();
        assertThat(service.getShowcase().movies()).hasSize(2);
    }

    @Test
    void aLaterDailyRefreshReplacesThePreviousSelection() {

        server.respond(TRENDING, list(
                movie(9001, "Yesterday Feature", "/p9001.jpg", "/b9001.jpg",
                        "hi", "2026-12-01", 8.0, 900, 120.0, 28)));

        AuthShowcaseService service = serviceWithToken("test-token", 6, 30);

        assertThat(service.refreshTrending()).isTrue();
        assertThat(service.getShowcase().movies())
                .extracting(AuthShowcaseMovie::title)
                .containsExactly("Yesterday Feature");

        server.respond(TRENDING, list(
                movie(9002, "Today Feature", "/p9002.jpg", "/b9002.jpg",
                        "ta", "2026-12-13", 8.4, 1100, 150.0, 18)));

        assertThat(service.refreshTrending()).isTrue();
        assertThat(service.getShowcase().movies())
                .extracting(AuthShowcaseMovie::title)
                .containsExactly("Today Feature");
    }

    // ---------------------------------------------------------------
    // Failure handling
    // ---------------------------------------------------------------

    @Test
    void aFailedRefreshRetainsTheLastSuccessfulList() {

        server.respond(TRENDING, list(
                movie(4001, "Cached Movie", "/p4001.jpg", "/b4001.jpg",
                        "hi", "2026-12-01", 8.5, 1500, 120.0, 28)));

        AuthShowcaseService service = serviceWithToken("test-token", 6, 30);

        assertThat(service.refreshTrending()).isTrue();
        assertThat(service.getShowcase().movies()).hasSize(1);

        // Every list now fails, as during a TMDB outage or rate limit.
        List.of(TRENDING, POPULAR, NOW_PLAYING, UPCOMING, DISCOVER)
                .forEach(path -> server.respondWithStatus(path, 429, "{}"));

        assertThat(service.refreshTrending()).isFalse();

        AuthShowcaseView view = service.getShowcase();

        assertThat(view.movies()).hasSize(1);
        assertThat(view.movies().get(0).title()).isEqualTo("Cached Movie");
    }

    @Test
    void anEmptyPoolFallsBackToTheLocalCatalogue() {

        Movie movie = new Movie();
        movie.setId(77L);
        movie.setTitle("Catalogue Movie");
        movie.setPosterUrl("https://image.tmdb.org/t/p/w500/local.jpg");
        movie.setGenre("Drama|Romance");
        movie.setRating(8.2);
        movie.setReleaseDate(LocalDate.of(2026, 10, 1));

        when(movieRepository.findActiveMovies(MovieStatus.ACTIVE))
                .thenReturn(List.of(movie));

        // No credential means the TMDB pool is always empty.
        TmdbService tmdb = new TmdbService(
                movieRepository, "", server.baseUrl(), "IN", "en-IN",
                1000, 2000, 3, 30, 360);

        AuthShowcaseService service = new AuthShowcaseService(
                tmdb, movieRepository, retiredMovieRepository, CLOCK, 6, 30);

        assertThat(service.refreshTrending()).isFalse();

        AuthShowcaseView view = service.getShowcase();

        assertThat(view.movies()).hasSize(1);
        assertThat(view.movies().get(0).title()).isEqualTo("Catalogue Movie");
        assertThat(view.movies().get(0).genres()).containsExactly("Drama", "Romance");
    }

    @Test
    void aPermanentlyRetiredTmdbMovieIsNeverShown() {

        when(retiredMovieRepository.existsById(5001L)).thenReturn(true);

        server.respond(TRENDING, list(
                movie(5001, "Retired Movie", "/p5001.jpg", "/b5001.jpg",
                        "hi", "2026-11-01", 9.0, 9000, 300.0, 28),
                movie(5002, "Live Movie", "/p5002.jpg", "/b5002.jpg",
                        "ta", "2026-11-02", 7.0, 400, 60.0, 18)));

        AuthShowcaseService service = serviceWithToken("test-token", 6, 30);

        assertThat(service.refreshTrending()).isTrue();

        assertThat(service.getShowcase().movies())
                .extracting(AuthShowcaseMovie::title)
                .containsExactly("Live Movie");
    }

    // ---------------------------------------------------------------
    // Weekly selection
    // ---------------------------------------------------------------

    @Test
    void weeklySelectionRefreshesThePoolWhenNoneIsCached() {

        server.respond(TRENDING, list(
                movie(6001, "Weekly Movie", "/p6001.jpg", "/b6001.jpg",
                        "hi", "2026-11-20", 7.8, 900, 100.0, 28)));

        AuthShowcaseService service = serviceWithToken("test-token", 6, 30);

        assertThat(service.refreshSelection()).isTrue();

        AuthShowcaseView view = service.getShowcase();

        assertThat(view.movies()).hasSize(1);
        assertThat(view.movies().get(0).title()).isEqualTo("Weekly Movie");
        // The weekly pass had to read the daily pool to have something to rank.
        assertThat(server.requests()).anyMatch(path -> path.startsWith(TRENDING));
    }

    @Test
    void weeklySelectionReRanksTheCachedPoolWithoutCallingTmdbAgain() {

        server.respond(TRENDING, list(
                movie(7001, "First Weekly", "/p7001.jpg", "/b7001.jpg",
                        "hi", "2026-11-20", 8.5, 1200, 140.0, 28)));

        AuthShowcaseService service = serviceWithToken("test-token", 6, 30);

        assertThat(service.refreshTrending()).isTrue();

        int requestsAfterDaily = server.requests().size();

        assertThat(service.refreshSelection()).isTrue();

        assertThat(server.requests()).hasSize(requestsAfterDaily);
        assertThat(service.getShowcase().movies()).hasSize(1);
    }

    // ---------------------------------------------------------------
    // Scheduler contract
    // ---------------------------------------------------------------

    @Test
    void theSchedulerInvokesBothRefreshJobs() {

        AuthShowcaseService service = mock(AuthShowcaseService.class);
        AuthShowcaseScheduler scheduler = new AuthShowcaseScheduler(service, true);

        scheduler.refreshTrendingPool();
        scheduler.refreshFeaturedSelection();

        verify(service).refreshTrending();
        verify(service).refreshSelection();
    }

    @Test
    void theSchedulerDoesNothingWhenDisabled() {

        AuthShowcaseService service = mock(AuthShowcaseService.class);
        AuthShowcaseScheduler scheduler = new AuthShowcaseScheduler(service, false);

        scheduler.refreshTrendingPool();
        scheduler.refreshFeaturedSelection();

        verify(service, never()).refreshTrending();
        verify(service, never()).refreshSelection();
    }

    @Test
    void theSchedulersAreBoundToTheDocumentedIntervals() throws Exception {

        Scheduled daily = AuthShowcaseScheduler.class
                .getMethod("refreshTrendingPool")
                .getAnnotation(Scheduled.class);

        Scheduled weekly = AuthShowcaseScheduler.class
                .getMethod("refreshFeaturedSelection")
                .getAnnotation(Scheduled.class);

        assertThat(daily.fixedDelayString())
                .isEqualTo("${app.movies.featured.refresh-interval:24h}");
        assertThat(weekly.fixedDelayString())
                .isEqualTo("${app.movies.featured.selection-interval:7d}");
    }

    // ---------------------------------------------------------------
    // Helpers
    // ---------------------------------------------------------------

    private AuthShowcaseService serviceWithToken(
            String token,
            int maxItems,
            int maxCandidates) {

        TmdbService tmdb = new TmdbService(
                movieRepository, token, server.baseUrl(), "IN", "en-IN",
                1000, 2000, 3, 30, 360);

        return new AuthShowcaseService(
                tmdb, movieRepository, retiredMovieRepository, CLOCK, maxItems, maxCandidates);
    }

    private static void givenEmptyLists() {
        String empty = "{\"page\":1,\"results\":[]}";
        List.of(TRENDING, POPULAR, NOW_PLAYING, UPCOMING, DISCOVER)
                .forEach(path -> server.respond(path, empty));
    }

    private static String list(String... movies) {
        return "{\"page\":1,\"results\":[" + String.join(",", movies) + "]}";
    }

    private static String movie(
            long id,
            String title,
            String posterPath,
            String backdropPath,
            String language,
            String releaseDate,
            double rating,
            int voteCount,
            double popularity,
            int... genreIds) {

        StringBuilder genres = new StringBuilder();

        for (int i = 0; i < genreIds.length; i++) {
            if (i > 0) {
                genres.append(',');
            }
            genres.append(genreIds[i]);
        }

        return "{"
                + "\"id\":" + id + ","
                + "\"title\":\"" + title + "\","
                + "\"overview\":\"A short synopsis for " + title + ".\","
                + "\"poster_path\":\"" + posterPath + "\","
                + "\"backdrop_path\":\"" + backdropPath + "\","
                + "\"original_language\":\"" + language + "\","
                + "\"release_date\":\"" + releaseDate + "\","
                + "\"vote_average\":" + rating + ","
                + "\"vote_count\":" + voteCount + ","
                + "\"popularity\":" + popularity + ","
                + "\"genre_ids\":[" + genres + "]"
                + "}";
    }
}
