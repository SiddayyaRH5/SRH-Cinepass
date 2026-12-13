package com.srh.cinepass.service;

import com.srh.cinepass.dto.AuthShowcaseMovie;
import com.srh.cinepass.dto.AuthShowcaseView;
import com.srh.cinepass.entity.Movie;
import com.srh.cinepass.entity.MovieStatus;
import com.srh.cinepass.repository.MovieRepository;
import com.srh.cinepass.repository.RetiredMovieRepository;
import com.srh.cinepass.service.TmdbService.ShowcaseCandidate;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import java.time.Clock;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * Builds the authenticated-page (login / signup) movie showcase.
 *
 * <p>The showcase is deliberately independent of the request path: TMDB is
 * never called while a customer loads the login or signup page. A scheduled
 * refresh downloads the trending pool into memory, ranks it once, and every
 * request is then served from that immutable snapshot.</p>
 *
 * <h2>Ranking inputs (all supplied by TMDB)</h2>
 * <ul>
 *   <li>daily trending membership and rank,</li>
 *   <li>regional popularity ({@code region=IN}),</li>
 *   <li>now-playing / upcoming status in India,</li>
 *   <li>Indian original language,</li>
 *   <li>vote average, vote count and release recency.</li>
 * </ul>
 *
 * <p>The score is an internal ordering device only. It is never exposed and
 * is never presented to a customer as a "hype" metric.</p>
 *
 * <h2>Failure behaviour</h2>
 * <p>A failed or empty TMDB refresh never destroys a usable snapshot. When no
 * snapshot exists yet, the local catalogue is used instead, so the auth pages
 * keep their imagery even without a TMDB credential.</p>
 */
@Service
public class AuthShowcaseService {

    private static final Logger log =
            LoggerFactory.getLogger(AuthShowcaseService.class);

    private static final int MAX_OVERVIEW_LENGTH = 190;

    private final TmdbService tmdbService;
    private final MovieRepository movieRepository;
    private final RetiredMovieRepository retiredMovieRepository;
    private final Clock clock;

    private final int maxItems;
    private final int maxCandidates;

    /**
     * The last successful TMDB pool. Kept so the weekly selection pass can
     * re-rank without touching the network.
     */
    private volatile List<ShowcaseCandidate> pool = List.of();

    /** The last successful selection served to the authentication pages. */
    private volatile Snapshot snapshot;

    public AuthShowcaseService(
            TmdbService tmdbService,
            MovieRepository movieRepository,
            RetiredMovieRepository retiredMovieRepository,
            Clock clock,
            @Value("${app.movies.featured.max-items:6}") int maxItems,
            @Value("${app.movies.featured.max-candidates:30}") int maxCandidates) {

        this.tmdbService = tmdbService;
        this.movieRepository = movieRepository;
        this.retiredMovieRepository = retiredMovieRepository;
        this.clock = clock;
        this.maxItems = Math.max(1, maxItems);
        this.maxCandidates = Math.max(this.maxItems, maxCandidates);
    }

    /**
     * Daily refresh: reads the TMDB pool, ranks it and replaces the snapshot.
     *
     * <p>Returns {@code false} when the refresh produced nothing usable. In
     * that case the previous snapshot is retained untouched.</p>
     */
    public synchronized boolean refreshTrending() {

        TmdbService.ShowcasePool result = tmdbService.fetchShowcaseCandidates();

        if (result.isEmpty()) {
            log.warn(
                    "Auth showcase refresh produced no candidates; retaining the previous selection");
            return false;
        }

        List<ShowcaseCandidate> candidates =
                new ArrayList<>(result.candidates());

        candidates.sort(
                Comparator.comparingDouble(
                                (ShowcaseCandidate candidate) -> priority(candidate))
                        .reversed()
                        .thenComparing(ShowcaseCandidate::title, String.CASE_INSENSITIVE_ORDER));

        if (candidates.size() > maxCandidates) {
            candidates = new ArrayList<>(candidates.subList(0, maxCandidates));
        }

        List<AuthShowcaseMovie> selection = select(candidates);

        if (selection.isEmpty()) {
            log.warn(
                    "Auth showcase refresh produced no usable selection; retaining the previous selection");
            return false;
        }

        this.pool = List.copyOf(candidates);
        this.snapshot = new Snapshot(selection);

        log.info("Auth showcase refreshed with {} featured movie(s)", selection.size());

        return true;
    }

    /**
     * Weekly selection refresh: re-ranks the current pool. When no pool is
     * cached yet it performs a full trending refresh first.
     */
    public synchronized boolean refreshSelection() {

        List<ShowcaseCandidate> currentPool = this.pool;

        if (currentPool.isEmpty()) {
            return refreshTrending();
        }

        List<AuthShowcaseMovie> selection = select(currentPool);

        if (selection.isEmpty()) {
            return false;
        }

        this.snapshot = new Snapshot(selection);

        log.info("Auth showcase selection refreshed with {} featured movie(s)", selection.size());

        return true;
    }

    /**
     * The payload served by the public endpoint. Never performs a TMDB call.
     */
    public AuthShowcaseView getShowcase() {

        Snapshot current = this.snapshot;

        if (current != null && !current.movies().isEmpty()) {
            return new AuthShowcaseView(current.movies());
        }

        return new AuthShowcaseView(catalogueFallback());
    }

    /**
     * Transparent selection priority built only from real TMDB signals.
     *
     * <p>Weights are fixed constants so the ordering is explainable and
     * reproducible in tests.</p>
     */
    double priority(ShowcaseCandidate candidate) {
        return priorityAt(candidate, LocalDate.now(clock));
    }

    static double priorityAt(ShowcaseCandidate candidate, LocalDate today) {

        double score = 0.0;

        if (candidate.trending() && candidate.trendingRank() >= 0) {
            score += Math.max(0.0, 45.0 - candidate.trendingRank() * 1.5);
        }

        score += Math.min(Math.max(candidate.popularity(), 0.0), 300.0) * 0.20;
        score += Math.min(Math.max(candidate.voteCount(), 0), 5000) * 0.006;
        score += Math.min(Math.max(candidate.rating(), 0.0), 10.0) * 3.5;

        if (candidate.indianOrigin()) {
            score += 14.0;
        }
        if (candidate.nowPlaying()) {
            score += 8.0;
        }
        if (candidate.upcoming() && candidate.popularity() >= 25.0) {
            score += 6.0;
        }

        LocalDate release = candidate.releaseDate();

        if (release != null && today != null) {
            long days = ChronoUnit.DAYS.between(release, today);
            if (days >= 0 && days <= 45) {
                score += 12.0;
            } else if (days > 45 && days <= 120) {
                score += 6.0;
            } else if (days < 0 && days >= -60) {
                score += 8.0;
            }
        }

        return score;
    }

    private List<AuthShowcaseMovie> select(List<ShowcaseCandidate> candidates) {

        Set<Long> refused = new HashSet<>();
        Set<String> seenTitles = new HashSet<>();
        List<AuthShowcaseMovie> selected = new ArrayList<>();

        List<ShowcaseCandidate> ordered = new ArrayList<>(candidates);
        ordered.sort(
                Comparator.comparingDouble(
                                (ShowcaseCandidate candidate) -> priority(candidate))
                        .reversed()
                        .thenComparing(ShowcaseCandidate::title, String.CASE_INSENSITIVE_ORDER));

        for (ShowcaseCandidate candidate : ordered) {

            if (selected.size() >= maxItems) {
                break;
            }

            if (refused.contains(candidate.tmdbId())) {
                continue;
            }

            // A permanently retired movie must never reappear.
            if (retiredMovieRepository.existsById(candidate.tmdbId())) {
                refused.add(candidate.tmdbId());
                continue;
            }

            // Prevent the same movie from appearing twice under two ids.
            String titleKey = candidate.title().trim().toLowerCase(Locale.ROOT)
                    + "|" + (candidate.releaseDate() == null
                            ? ""
                            : candidate.releaseDate().getYear());

            if (!seenTitles.add(titleKey)) {
                continue;
            }

            Movie movie = movieRepository.findByTmdbId(candidate.tmdbId()).orElse(null);

            if (movie != null && movie.getStatus() == MovieStatus.ARCHIVED) {
                refused.add(candidate.tmdbId());
                continue;
            }

            selected.add(toView(candidate, movie));
        }

        return List.copyOf(selected);
    }

    private AuthShowcaseMovie toView(ShowcaseCandidate candidate, Movie movie) {

        String backdrop = TmdbService.backdropUrlFor(candidate.backdropPath());

        if (backdrop == null && movie != null) {
            backdrop = blankToNull(movie.getBackdropUrl());
        }

        String poster = TmdbService.posterUrlFor(candidate.posterPath());

        if (poster == null && movie != null) {
            poster = blankToNull(movie.getPosterUrl());
        }

        List<String> genres = movie != null && !isBlank(movie.getGenre())
                ? splitGenres(movie.getGenre())
                : candidate.genres();

        LocalDate releaseDate = movie != null && movie.getReleaseDate() != null
                ? movie.getReleaseDate()
                : candidate.releaseDate();

        Double rating = movie != null && movie.getRating() != null
                ? movie.getRating()
                : (candidate.rating() > 0.0 ? candidate.rating() : null);

        String overview = !isBlank(candidate.overview())
                ? candidate.overview()
                : (movie != null ? movie.getDescription() : "");

        return new AuthShowcaseMovie(
                movie != null ? movie.getId() : null,
                isBlank(candidate.title()) && movie != null ? movie.getTitle() : candidate.title(),
                backdrop,
                poster,
                genres,
                releaseDate,
                rating,
                shorten(overview));
    }

    /**
     * Local catalogue fallback used before the first successful refresh, or
     * when the deployment has no TMDB credential.
     */
    private List<AuthShowcaseMovie> catalogueFallback() {

        List<Movie> movies = new ArrayList<>(
                movieRepository.findActiveMovies(MovieStatus.ACTIVE));

        movies.sort(
                Comparator.comparingDouble(
                                (Movie movie) -> movie.getRating() == null ? 0.0 : movie.getRating())
                        .reversed()
                        .thenComparing(
                                movie -> movie.getReleaseDate() == null
                                        ? LocalDate.MIN
                                        : movie.getReleaseDate(),
                                Comparator.reverseOrder()));

        List<AuthShowcaseMovie> fallback = new ArrayList<>();

        for (Movie movie : movies) {

            if (fallback.size() >= maxItems) {
                break;
            }

            String backdrop = blankToNull(movie.getBackdropUrl());
            String poster = blankToNull(movie.getPosterUrl());

            if (backdrop == null && poster == null) {
                continue;
            }

            fallback.add(new AuthShowcaseMovie(
                    movie.getId(),
                    movie.getTitle(),
                    backdrop,
                    poster,
                    splitGenres(movie.getGenre()),
                    movie.getReleaseDate(),
                    movie.getRating(),
                    shorten(movie.getDescription())));
        }

        return List.copyOf(fallback);
    }

    private static List<String> splitGenres(String genre) {
        if (isBlank(genre)) {
            return List.of();
        }

        Map<String, String> unique = new LinkedHashMap<>();

        for (String part : genre.split("[,|]")) {
            String name = part.trim();
            if (!name.isEmpty()) {
                unique.putIfAbsent(name.toLowerCase(Locale.ROOT), name);
            }
        }

        return List.copyOf(unique.values());
    }

    private static String shorten(String text) {
        if (isBlank(text)) {
            return "";
        }

        String value = text.trim();

        if (value.length() <= MAX_OVERVIEW_LENGTH) {
            return value;
        }

        int cut = value.lastIndexOf(' ', MAX_OVERVIEW_LENGTH);
        if (cut < MAX_OVERVIEW_LENGTH / 2) {
            cut = MAX_OVERVIEW_LENGTH;
        }

        return value.substring(0, cut).trim() + "…";
    }

    private static String blankToNull(String value) {
        return isBlank(value) ? null : value;
    }

    private static boolean isBlank(String value) {
        return value == null || value.isBlank();
    }

    private record Snapshot(List<AuthShowcaseMovie> movies) {
    }
}
