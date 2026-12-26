package com.srh.cinepass.service;

import com.github.benmanes.caffeine.cache.Cache;
import com.github.benmanes.caffeine.cache.Caffeine;
import com.srh.cinepass.dto.TmdbCastMember;
import com.srh.cinepass.dto.TmdbMovieCandidate;
import com.srh.cinepass.dto.TmdbMovieDetails;
import com.srh.cinepass.entity.Movie;
import com.srh.cinepass.repository.MovieRepository;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import com.srh.cinepass.config.ResilienceConfig;
import io.github.resilience4j.circuitbreaker.CircuitBreaker;
import io.github.resilience4j.circuitbreaker.CircuitBreakerRegistry;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.ResponseEntity;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.stereotype.Service;
import org.springframework.web.client.RestTemplate;

import tools.jackson.databind.JsonNode;

import java.time.Duration;
import java.time.LocalDate;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.stream.StreamSupport;

/**
 * The single TMDB client of the application.
 *
 * <p>TMDB is the only external movie metadata and release discovery provider.
 * The access token is read from a backend-only environment variable and is
 * never written to a log line, a response body or the frontend bundle.</p>
 *
 * <p>Endpoints used (see the official TMDB API reference):</p>
 * <ul>
 *   <li>{@code GET /3/movie/now_playing?region=IN} - movies in Indian theatres.</li>
 *   <li>{@code GET /3/movie/upcoming?region=IN} - movies releasing soon in India.</li>
 *   <li>{@code GET /3/movie/{id}?append_to_response=release_dates} - full metadata
 *       plus the per-country release dates.</li>
 *   <li>{@code GET /3/search/movie?query=} - the existing admin search.</li>
 * </ul>
 *
 * <p>The regional lists are only candidates. A movie is promoted into the
 * catalogue exclusively through its confirmed <em>Indian theatrical</em>
 * release date, which is read from the {@code release_dates} block and only
 * accepts the theatrical release types 2 (limited) and 3 (theatrical).
 * Premiere (1), Digital (4), Physical (5) and TV (6) dates are never used,
 * and a worldwide date is never treated as the Indian theatrical date.</p>
 *
 * <p>Every call is bounded by connect and read timeouts and the results are
 * cached for a short period, so a daily job never hammers the API.</p>
 */
@Service
public class TmdbService {

    private static final Logger log =
            LoggerFactory.getLogger(TmdbService.class);

    private static final String IMAGE_BASE_POSTER = "https://image.tmdb.org/t/p/w500";
    private static final String IMAGE_BASE_BACKDROP = "https://image.tmdb.org/t/p/w1280";

    /**
     * TMDB release types that represent a commercial theatrical release.
     * Everything else is ignored for Indian theatrical decisions.
     */
    public static final Set<Integer> THEATRICAL_RELEASE_TYPES = Set.of(2, 3);

    /** TMDB release type for a theatrical (limited) release. */
    private static final int TYPE_THEATRICAL_LIMITED = 2;

    /** TMDB release type for a plain theatrical release. */
    private static final int TYPE_THEATRICAL = 3;

    private final MovieRepository movieRepository;
    private final RestTemplate restTemplate;

    private final String tmdbAccessToken;
    private final String baseUrl;
    private final String region;
    private final String language;
    private final int discoveryMaxPages;

    private final Cache<String, DiscoveryResult> discoveryCache;
    private final Cache<Long, TmdbMovieDetails> detailsCache;
    private final Cache<Long, List<TmdbCastMember>> creditsCache;
    private final Cache<Long, String> videosCache;
    private CircuitBreaker circuitBreaker;

    @Autowired(required = false)
    public void setCircuitBreakerRegistry(CircuitBreakerRegistry registry) {
        if (registry != null) {
            this.circuitBreaker = registry.circuitBreaker(ResilienceConfig.BREAKER_TMDB);
        }
    }

    public TmdbService(
            MovieRepository movieRepository,
            @Value("${tmdb.access.token:}") String tmdbAccessToken,
            @Value("${app.tmdb.base-url:https://api.themoviedb.org/3}") String baseUrl,
            @Value("${app.tmdb.region:IN}") String region,
            @Value("${app.tmdb.language:en-IN}") String language,
            @Value("${app.tmdb.connect-timeout-ms:5000}") int connectTimeoutMs,
            @Value("${app.tmdb.read-timeout-ms:10000}") int readTimeoutMs,
            @Value("${app.tmdb.discovery-max-pages:3}") int discoveryMaxPages,
            @Value("${app.tmdb.cache.discovery-ttl-minutes:30}") long discoveryTtlMinutes,
            @Value("${app.tmdb.cache.details-ttl-minutes:360}") long detailsTtlMinutes) {

        this.movieRepository = movieRepository;
        this.tmdbAccessToken = tmdbAccessToken;
        this.baseUrl = baseUrl.endsWith("/")
                ? baseUrl.substring(0, baseUrl.length() - 1)
                : baseUrl;
        this.region = region;
        this.language = language;
        this.discoveryMaxPages = Math.max(1, discoveryMaxPages);

        SimpleClientHttpRequestFactory factory = new SimpleClientHttpRequestFactory();
        factory.setConnectTimeout(Duration.ofMillis(Math.max(500, connectTimeoutMs)));
        factory.setReadTimeout(Duration.ofMillis(Math.max(500, readTimeoutMs)));
        this.restTemplate = new RestTemplate(factory);

        this.discoveryCache = Caffeine.newBuilder()
                .maximumSize(20)
                .expireAfterWrite(Duration.ofMinutes(Math.max(1, discoveryTtlMinutes)))
                .build();

        this.detailsCache = Caffeine.newBuilder()
                .maximumSize(2000)
                .expireAfterWrite(Duration.ofMinutes(Math.max(1, detailsTtlMinutes)))
                .build();

        this.creditsCache = Caffeine.newBuilder()
                .maximumSize(2000)
                .expireAfterWrite(Duration.ofMinutes(Math.max(1, detailsTtlMinutes)))
                .build();

        this.videosCache = Caffeine.newBuilder()
                .maximumSize(2000)
                .expireAfterWrite(Duration.ofMinutes(Math.max(1, detailsTtlMinutes)))
                .build();
    }

    /** Clears in-memory TMDB response caches before an explicit refresh. */
    public void clearResponseCaches() {
        discoveryCache.invalidateAll();
        detailsCache.invalidateAll();
        creditsCache.invalidateAll();
        videosCache.invalidateAll();
    }

    // ============================================================
    // Existing API (unchanged public contract)
    // ============================================================

    public int syncAllMoviePosters() {
        List<Movie> movies = movieRepository.findAll();
        int updatedCount = 0;

        for (Movie movie : movies) {
            if (movie.getPosterUrl() == null || movie.getPosterUrl().isBlank() ||
                movie.getBackdropUrl() == null || movie.getBackdropUrl().isBlank()) {
                boolean updated = fetchAndUpdateMovieMetadata(movie);
                if (updated) {
                    updatedCount++;
                }
            }
        }
        return updatedCount;
    }

    public boolean fetchAndUpdateMovieMetadata(Movie movie) {
    if (!hasCredentials() || movie == null || movie.getTmdbId() == null) {
        return false;
    }

    try {
        JsonNode details = getMovieDetails(movie.getTmdbId());

        if (details == null || details.isNull()) {
            return false;
        }

        String posterUrl = getPosterUrl(details);
        if (posterUrl == null || posterUrl.isBlank()) {
            return false;
        }

        movie.setPosterUrl(posterUrl);

        String backdropUrl = getBackdropUrl(details);
        if (backdropUrl != null && !backdropUrl.isBlank()) {
            movie.setBackdropUrl(backdropUrl);
        }

        movieRepository.save(movie);
        return true;
    } catch (Exception e) {
        log.warn("Poster update failed for movie {}: {}", movie.getId(), e.getMessage());
        return false;
    }
}

    public JsonNode searchMovies(String query) {
        try {
            String url = baseUrl + "/search/movie?query="
                    + java.net.URLEncoder.encode(query, java.nio.charset.StandardCharsets.UTF_8);
            return getJson(url);
        } catch (Exception e) {
            return null;
        }
    }

    public JsonNode getMovieDetails(Long tmdbId) {
        try {
            return getJson(baseUrl + "/movie/" + tmdbId);
        } catch (Exception e) {
            return null;
        }
    }

    public String getPosterUrl(JsonNode node) {
        if (node == null) {
            return null;
        }

        return posterUrlFor(text(node, "poster_path"));
    }

    public String getBackdropUrl(JsonNode node) {
        if (node == null) {
            return null;
        }

        return backdropUrlFor(text(node, "backdrop_path"));
    }

    /**
     * Resolves a TMDB relative poster path to the high-resolution CDN URL.
     *
     * @return {@code null} when the path is absent
     */
    public static String posterUrlFor(String path) {
        return isBlank(path) || "null".equals(path)
                ? null
                : IMAGE_BASE_POSTER + path;
    }

    /**
     * Resolves a TMDB relative backdrop path to the high-resolution CDN URL.
     *
     * @return {@code null} when the path is absent
     */
    public static String backdropUrlFor(String path) {
        return isBlank(path) || "null".equals(path)
                ? null
                : IMAGE_BASE_BACKDROP + path;
    }

    private static boolean isBlank(String value) {
        return value == null || value.isBlank();
    }

    // ============================================================
    // Discovery (used by the automatic catalogue sync)
    // ============================================================

    /**
     * Result of one discovery sweep.
     *
     * @param candidates      the movies found in the regional lists
     * @param pagesProcessed  how many TMDB pages were actually read
     * @param errors          short, credential-free failure descriptions
     */
    public record DiscoveryResult(
            List<TmdbMovieCandidate> candidates,
            int pagesProcessed,
            List<String> errors) {

        public boolean isEmpty() {
            return candidates == null || candidates.isEmpty();
        }
    }

    /**
     * One authenticated-page showcase candidate with every TMDB signal that
     * the backend is allowed to rank on. Selection happens in
     * {@code AuthShowcaseService}; this record only carries evidence.
     *
     * @param trendingRank position in the daily trending list, {@code -1}
     *                     when the movie is not trending
     */
    public record ShowcaseCandidate(
            long tmdbId,
            String title,
            String overview,
            String posterPath,
            String backdropPath,
            String originalLanguage,
            LocalDate releaseDate,
            double rating,
            int voteCount,
            double popularity,
            List<String> genres,
            boolean trending,
            int trendingRank,
            boolean nowPlaying,
            boolean upcoming,
            boolean indianOrigin) {
    }

    /**
     * The merged showcase pool and the non-fatal failures that occurred while
     * reading it. An empty candidate list means the refresh must be treated
     * as unsuccessful.
     */
    public record ShowcasePool(
            List<ShowcaseCandidate> candidates,
            List<String> errors) {

        public boolean isEmpty() {
            return candidates == null || candidates.isEmpty();
        }
    }

    /** TMDB's standard movie genre identifiers. They are stable API data. */
    private static final Map<Integer, String> GENRE_NAMES = Map.ofEntries(
            Map.entry(28, "Action"),
            Map.entry(12, "Adventure"),
            Map.entry(16, "Animation"),
            Map.entry(35, "Comedy"),
            Map.entry(80, "Crime"),
            Map.entry(99, "Documentary"),
            Map.entry(18, "Drama"),
            Map.entry(10751, "Family"),
            Map.entry(14, "Fantasy"),
            Map.entry(36, "History"),
            Map.entry(27, "Horror"),
            Map.entry(10402, "Music"),
            Map.entry(9648, "Mystery"),
            Map.entry(10749, "Romance"),
            Map.entry(878, "Science Fiction"),
            Map.entry(10770, "TV Movie"),
            Map.entry(53, "Thriller"),
            Map.entry(10752, "War"),
            Map.entry(37, "Western"));

    /** Languages used for Indian regional relevance. */
    private static final Set<String> INDIAN_LANGUAGES = Set.of(
            "hi", "ta", "te", "ml", "kn", "bn", "mr", "pa", "gu", "ur", "or", "as");

    /**
     * Reads the Indian "now playing" and "upcoming" lists.
     *
     * <p>Both lists are regional, so they only contain movies that TMDB
     * associates with India. A movie is nevertheless only a candidate here:
     * its Indian theatrical release date is confirmed separately.</p>
     */
    public DiscoveryResult fetchDiscoveryCandidates() {
        return fetchDiscoveryCandidates(false);
    }

    /**
     * Fetches discovery candidates, optionally bypassing the cache.
     *
     * <p>Manual synchronisation should always fetch fresh data to ensure
     * newly released movies (such as O.M) are discovered and stale entries
     * are not served from a cached result.</p>
     */
    public DiscoveryResult fetchDiscoveryCandidates(boolean bypassCache) {

        List<String> errors = new ArrayList<>();

        if (!hasCredentials()) {
            log.warn("TMDB discovery skipped: no access token is configured");
            errors.add("tmdb access token is not configured");
            return new DiscoveryResult(List.of(), 0, errors);
        }

        String cacheKey = region + "|" + language + "|" + discoveryMaxPages;

        if (!bypassCache) {
            DiscoveryResult cached = discoveryCache.getIfPresent(cacheKey);

            if (cached != null) {
                log.debug("TMDB discovery served from cache ({} candidates)", cached.candidates().size());
                return cached;
            }
        } else {
            discoveryCache.invalidate(cacheKey);
        }

        Map<Long, TmdbMovieCandidate> merged = new LinkedHashMap<>();
        int pagesProcessed = 0;

        for (String listUrl : List.of(
                baseUrl + "/movie/now_playing",
                baseUrl + "/movie/upcoming")) {

            for (int page = 1; page <= discoveryMaxPages; page++) {

                String url = listUrl
                        + "?region=" + region
                        + "&language=" + language
                        + "&page=" + page;

                JsonNode body = getJson(url);

                if (body == null || body.isNull()) {
                    errors.add("unreadable page for " + listUrl + " page " + page);
                    break;
                }

                pagesProcessed++;

                JsonNode results = body.path("results");

                if (!results.isArray() || results.isEmpty()) {
                    break;
                }

                for (JsonNode node : results) {
                    TmdbMovieCandidate candidate = parseCandidate(node);
                    if (candidate != null) {
                        merged.putIfAbsent(candidate.tmdbId(), candidate);
                    }
                }

                int totalPages = body.path("total_pages").asInt(1);

                if (page >= totalPages) {
                    break;
                }
            }
        }

        List<TmdbMovieCandidate> candidates = List.copyOf(merged.values());

        DiscoveryResult result = new DiscoveryResult(candidates, pagesProcessed, errors);

        if (!candidates.isEmpty()) {
            discoveryCache.put(cacheKey, result);
        }

        log.info(
                "TMDB discovery finished: {} candidate(s) from {} page(s) for region {}",
                candidates.size(),
                pagesProcessed,
                region);

        return result;
    }

    // ============================================================
    // Authentication-page showcase pool
    // ============================================================

    /**
     * Reads every TMDB list that contributes to the authentication-page
     * showcase and merges them by TMDB identifier.
     *
     * <p>Signals collected, all from TMDB itself:</p>
     * <ul>
     *   <li>the daily trending list and each movie's rank in it,</li>
     *   <li>Indian regional popularity ({@code region=IN}),</li>
     *   <li>what is currently playing in Indian theatres,</li>
     *   <li>what is releasing soon in India,</li>
     *   <li>Indian-origin popular titles from discovery,</li>
     *   <li>vote average, vote count, popularity and release date.</li>
     * </ul>
     *
     * <p>TMDB's trending endpoint is global; Indian relevance is supplied by
     * the regional lists and by the original language. No synthetic metric is
     * invented here.</p>
     *
     * <p>A single failed list does not invalidate the whole pool. The caller
     * decides whether the merged result is usable.</p>
     */
    public ShowcasePool fetchShowcaseCandidates() {

        List<String> errors = new ArrayList<>();

        if (!hasCredentials()) {
            log.warn("TMDB showcase skipped: no access token is configured");
            errors.add("tmdb access token is not configured");
            return new ShowcasePool(List.of(), errors);
        }

        Map<Long, ShowcaseCandidate> merged = new LinkedHashMap<>();

        readShowcaseList(
                baseUrl + "/trending/movie/day?language=" + language,
                merged,
                errors,
                true,
                false,
                false);

        readShowcaseList(
                baseUrl + "/movie/popular?region=" + region + "&language=" + language,
                merged,
                errors,
                false,
                false,
                false);

        readShowcaseList(
                baseUrl + "/movie/now_playing?region=" + region + "&language=" + language,
                merged,
                errors,
                false,
                true,
                false);

        readShowcaseList(
                baseUrl + "/movie/upcoming?region=" + region + "&language=" + language,
                merged,
                errors,
                false,
                false,
                true);

        readShowcaseList(
                baseUrl + "/discover/movie?region=" + region
                        + "&with_origin_country=IN&sort_by=popularity.desc"
                        + "&vote_count.gte=20&language=" + language,
                merged,
                errors,
                false,
                false,
                false);

        List<ShowcaseCandidate> candidates = List.copyOf(merged.values());

        log.info(
                "TMDB showcase pool finished: {} candidate(s), {} error(s)",
                candidates.size(),
                errors.size());

        return new ShowcasePool(candidates, errors);
    }

    private void readShowcaseList(
            String url,
            Map<Long, ShowcaseCandidate> merged,
            List<String> errors,
            boolean trending,
            boolean nowPlaying,
            boolean upcoming) {

        JsonNode body = getJson(url);

        if (body == null || body.isNull()) {
            errors.add("unreadable showcase list " + url);
            return;
        }

        JsonNode results = body.path("results");

        if (!results.isArray() || results.isEmpty()) {
            return;
        }

        int rank = 0;

        for (JsonNode node : results) {
            ShowcaseCandidate candidate =
                    parseShowcaseCandidate(node, trending, rank, nowPlaying, upcoming);

            if (candidate != null) {
                mergeShowcaseCandidate(merged, candidate);
            }

            rank++;
        }
    }

    private ShowcaseCandidate parseShowcaseCandidate(
            JsonNode node,
            boolean trending,
            int trendingRank,
            boolean nowPlaying,
            boolean upcoming) {

        long id = node.path("id").asLong(0);
        String title = text(node, "title");

        if (id <= 0 || title.isBlank()) {
            return null;
        }

        String posterPath = text(node, "poster_path");
        String backdropPath = text(node, "backdrop_path");

        if (posterPath.isBlank() && backdropPath.isBlank()) {
            return null;
        }

        String languageCode = text(node, "original_language");

        return new ShowcaseCandidate(
                id,
                title,
                text(node, "overview"),
                posterPath,
                backdropPath,
                languageCode,
                parseReleaseDate(text(node, "release_date")),
                node.path("vote_average").asDouble(0.0),
                node.path("vote_count").asInt(0),
                node.path("popularity").asDouble(0.0),
                parseGenreIds(node.path("genre_ids")),
                trending,
                trending ? trendingRank : -1,
                nowPlaying,
                upcoming,
                INDIAN_LANGUAGES.contains(languageCode));
    }

    private static void mergeShowcaseCandidate(
            Map<Long, ShowcaseCandidate> merged,
            ShowcaseCandidate incoming) {

        merged.merge(incoming.tmdbId(), incoming, (current, next) ->
                new ShowcaseCandidate(
                        current.tmdbId(),
                        prefer(current.title(), next.title()),
                        prefer(current.overview(), next.overview()),
                        prefer(next.posterPath(), current.posterPath()),
                        prefer(next.backdropPath(), current.backdropPath()),
                        prefer(current.originalLanguage(), next.originalLanguage()),
                        next.releaseDate() != null ? next.releaseDate() : current.releaseDate(),
                        Math.max(current.rating(), next.rating()),
                        Math.max(current.voteCount(), next.voteCount()),
                        Math.max(current.popularity(), next.popularity()),
                        !current.genres().isEmpty() ? current.genres() : next.genres(),
                        current.trending() || next.trending(),
                        current.trending() ? current.trendingRank() : next.trendingRank(),
                        current.nowPlaying() || next.nowPlaying(),
                        current.upcoming() || next.upcoming(),
                        current.indianOrigin() || next.indianOrigin()));
    }

    private static String prefer(String first, String second) {
        return isBlank(first) ? second : first;
    }

    private static List<String> parseGenreIds(JsonNode genreIds) {

        if (genreIds == null || !genreIds.isArray()) {
            return List.of();
        }

        List<String> names = new ArrayList<>();

        for (JsonNode idNode : genreIds) {
            String name = GENRE_NAMES.get(idNode.asInt(0));
            if (name != null && !names.contains(name)) {
                names.add(name);
            }
        }

        return List.copyOf(names);
    }

    // ============================================================
    // Movie details including the Indian theatrical release date
    // ============================================================

    /**
     * Reads the full metadata of one movie together with its release dates.
     *
     * @return the details, or {@link Optional#empty()} when TMDB has no usable
     *         record for this identifier
     */
    public Optional<TmdbMovieDetails> fetchMovieDetails(Long tmdbId) {

        if (tmdbId == null || tmdbId <= 0 || !hasCredentials()) {
            return Optional.empty();
        }

        TmdbMovieDetails cached = detailsCache.getIfPresent(tmdbId);

        if (cached != null) {
            return Optional.of(cached);
        }

        String url = baseUrl + "/movie/" + tmdbId
                + "?append_to_response=release_dates"
                + "&language=" + language;

        JsonNode node = getJson(url);

        if (node == null || node.isNull()) {
            log.warn("TMDB details unavailable for movie {}", tmdbId);
            return Optional.empty();
        }

        long returnedId = node.path("id").asLong(0);

        if (returnedId != tmdbId) {
            throw new IllegalStateException(
                    "TMDB ID verification failed for movie " + tmdbId);
        }

        String title = text(node, "title");

        if (title.isBlank()) {
            return Optional.empty();
        }

        Double rating = node.path("vote_average").isNumber()
                ? node.path("vote_average").asDouble()
                : null;

        Integer runtime = node.path("runtime").isNumber()
                && node.path("runtime").asInt() > 0
                ? node.path("runtime").asInt()
                : null;

        TmdbMovieDetails details = new TmdbMovieDetails(
                tmdbId,
                title,
                text(node, "overview"),
                getPosterUrl(node),
                getBackdropUrl(node),
                text(node, "original_language"),
                parseGenres(node.path("genres")),
                rating,
                runtime,
                extractIndiaTheatricalReleaseDate(node.path("release_dates"))
                        .orElse(null),
                null,
                List.of());

        detailsCache.put(tmdbId, details);

        return Optional.of(details);
    }

    /**
     * Extracts the Indian theatrical release date from a TMDB
     * {@code release_dates} block.
     *
     * <p>Rules, applied strictly:</p>
     * <ol>
     *   <li>Only the {@code IN} country block is considered.</li>
     *   <li>Only the theatrical release types 2 and 3 are considered. Digital,
     *       physical, TV and premiere dates are ignored.</li>
     *   <li>A type 3 date wins. If only type 2 dates exist, the earliest type 2
     *       date is used.</li>
     * </ol>
     *
     * @return the Indian theatrical release date, or empty when TMDB has none
     */
    public static Optional<LocalDate> extractIndiaTheatricalReleaseDate(JsonNode releaseDates) {

        if (releaseDates == null || releaseDates.isNull()) {
            return Optional.empty();
        }

        JsonNode countries = releaseDates.path("results");

        if (!countries.isArray()) {
            return Optional.empty();
        }

        LocalDate theatrical = null;
        LocalDate limited = null;

        for (JsonNode country : countries) {

            if (!"IN".equalsIgnoreCase(country.path("iso_3166_1").asText(""))) {
                continue;
            }

            JsonNode entries = country.path("release_dates");

            if (!entries.isArray()) {
                continue;
            }

            for (JsonNode entry : entries) {

                int type = entry.path("type").asInt(0);

                if (!THEATRICAL_RELEASE_TYPES.contains(type)) {
                    continue;
                }

                LocalDate date = parseReleaseDate(entry.path("release_date").asText(""));

                if (date == null) {
                    continue;
                }

                if (type == TYPE_THEATRICAL) {
                    if (theatrical == null || date.isBefore(theatrical)) {
                        theatrical = date;
                    }
                } else if (type == TYPE_THEATRICAL_LIMITED) {
                    if (limited == null || date.isBefore(limited)) {
                        limited = date;
                    }
                }
            }
        }

        return Optional.ofNullable(theatrical != null ? theatrical : limited);
    }

    // ============================================================
    // Credits and videos (cast and trailer)
    // ============================================================

    /**
     * Reads the principal cast of a movie. Returns an empty list when TMDB
     * has no cast data or the request fails.
     */
    public List<TmdbCastMember> fetchCredits(Long tmdbId) {

        if (tmdbId == null || tmdbId <= 0 || !hasCredentials()) {
            return List.of();
        }

        List<TmdbCastMember> cached = creditsCache.getIfPresent(tmdbId);

        if (cached != null) {
            return cached;
        }

        JsonNode node = getJson(baseUrl + "/movie/" + tmdbId + "/credits");

        if (node == null || node.isNull()) {
            log.warn("TMDB credits unavailable for movie {}", tmdbId);
            return List.of();
        }

        List<TmdbCastMember> cast = parseCast(node.path("cast"));

        creditsCache.put(tmdbId, cast);

        return cast;
    }

    /**
     * Reads the YouTube trailer key for a movie. Returns {@code null} when
     * no suitable trailer is available or the request fails.
     */
    public String fetchTrailerKey(Long tmdbId) {

        if (tmdbId == null || tmdbId <= 0 || !hasCredentials()) {
            return null;
        }

        String cached = videosCache.getIfPresent(tmdbId);

        if (cached != null) {
            return cached.isEmpty() ? null : cached;
        }

        JsonNode node = getJson(baseUrl + "/movie/" + tmdbId + "/videos");

        if (node == null || node.isNull()) {
            log.warn("TMDB videos unavailable for movie {}", tmdbId);
            return null;
        }

        String key = extractTrailerKey(node.path("results"));

        videosCache.put(tmdbId, key == null ? "" : key);

        return key;
    }

    /**
     * Extracts the best YouTube trailer key from a TMDB videos result array.
     *
     * <p>Preference order:</p>
     * <ol>
     *   <li>Official YouTube trailer.</li>
     *   <li>Any YouTube trailer.</li>
     * </ol>
     *
     * @return the video key, or {@code null} when none is available
     */
    public static String extractTrailerKey(JsonNode results) {

        if (results == null || !results.isArray()) {
            return null;
        }

        String officialTrailer = null;
        String anyTrailer = null;

        for (JsonNode video : results) {

            String site = text(video, "site");
            String type = text(video, "type");
            String key = text(video, "key");

            if (!"YouTube".equalsIgnoreCase(site) || key.isEmpty()) {
                continue;
            }

            if (!"Trailer".equalsIgnoreCase(type)) {
                continue;
            }

            if (anyTrailer == null) {
                anyTrailer = key;
            }

            if (video.path("official").asBoolean(false) && officialTrailer == null) {
                officialTrailer = key;
            }
        }

        return officialTrailer != null ? officialTrailer : anyTrailer;
    }

    /**
     * @return {@code true} when a TMDB access token is configured
     */
    public boolean hasCredentials() {
        return tmdbAccessToken != null && !tmdbAccessToken.isBlank();
    }

    // ============================================================
    // Internals
    // ============================================================

    private TmdbMovieCandidate parseCandidate(JsonNode node) {

        long id = node.path("id").asLong(0);

        if (id <= 0) {
            return null;
        }

        String title = text(node, "title");

        if (title.isBlank()) {
            return null;
        }

        String posterPath = text(node, "poster_path");

        // Reject candidates without a valid poster path. A movie without a
        // poster is not a valid catalogue entry.
        if (posterPath.isBlank()) {
            return null;
        }

        return new TmdbMovieCandidate(
                id,
                title,
                text(node, "overview"),
                posterPath,
                text(node, "backdrop_path"),
                text(node, "original_language"),
                node.path("vote_average").asDouble(0.0));
    }

    /**
     * Reads a string field. A missing field, a JSON {@code null} and the
     * literal string {@code "null"} (which TMDB sends for absent images) all
     * collapse to an empty string.
     */
    private static String text(JsonNode node, String field) {

        if (node == null) {
            return "";
        }

        JsonNode value = node.path(field);

        if (value == null || value.isNull()) {
            return "";
        }

        String result = value.asText("");

        if (result == null || result.isBlank() || "null".equals(result)) {
            return "";
        }

        return result;
    }

    private static String parseGenres(JsonNode genres) {

        if (genres == null || !genres.isArray() || genres.isEmpty()) {
            return "";
        }

        return StreamSupport.stream(genres.spliterator(), false)
                .map(genre -> genre.path("name").asText(""))
                .filter(name -> !name.isBlank())
                .reduce((a, b) -> a + ", " + b)
                .orElse("");
    }

    /**
     * Parses up to 15 principal cast members from a TMDB credits cast array.
     */
    private List<TmdbCastMember> parseCast(JsonNode castArray) {

        List<TmdbCastMember> result = new ArrayList<>();

        if (castArray == null || !castArray.isArray()) {
            return result;
        }

        int count = 0;

        for (JsonNode member : castArray) {

            if (count >= 15) {
                break;
            }

            String name = text(member, "name");

            if (name.isEmpty()) {
                continue;
            }

            String character = text(member, "character");
            String profilePath = text(member, "profile_path");

            result.add(new TmdbCastMember(name, character, profilePath));

            count++;
        }

        return result;
    }

    private static LocalDate parseReleaseDate(String raw) {

        if (raw == null || raw.isBlank()) {
            return null;
        }

        String value = raw.trim();

        // TMDB returns an ISO timestamp such as 2024-01-05T00:00:00.000Z.
        if (value.length() > 10) {
            value = value.substring(0, 10);
        }

        try {
            return LocalDate.parse(value);
        } catch (DateTimeParseException ex) {
            return null;
        }
    }

    /**
     * Performs a GET request with the bearer token attached. The token is
     * never logged and never leaves the backend.
     */
    private JsonNode getJson(String url) {

        if (circuitBreaker != null && !circuitBreaker.tryAcquirePermission()) {
            log.warn("TMDB circuit breaker open; skipping outbound request");
            return null;
        }

        HttpHeaders headers = new HttpHeaders();
        headers.set("Authorization", "Bearer " + tmdbAccessToken);
        headers.set("Accept", "application/json");

        HttpEntity<String> entity = new HttpEntity<>(headers);
        long start = circuitBreaker == null ? 0L : circuitBreaker.getCurrentTimestamp();

        try {
            ResponseEntity<JsonNode> response =
                    restTemplate.exchange(url, HttpMethod.GET, entity, JsonNode.class);

            if (circuitBreaker != null) {
                circuitBreaker.onResult(
                        circuitBreaker.getCurrentTimestamp() - start,
                        circuitBreaker.getTimestampUnit(),
                        response);
            }
            return response.getBody();

        } catch (Exception ex) {
            if (circuitBreaker != null) {
                circuitBreaker.onError(
                        circuitBreaker.getCurrentTimestamp() - start,
                        circuitBreaker.getTimestampUnit(),
                        ex);
            }
            // The message may contain the URL but never the token.
            log.warn("TMDB request failed: {}", ex.getMessage());
            return null;
        }
    }
}
