package com.srh.cinepass.service;

import com.github.benmanes.caffeine.cache.Cache;
import com.github.benmanes.caffeine.cache.Caffeine;
import com.srh.cinepass.dto.GenreOption;
import com.srh.cinepass.dto.InteractionRequest;
import com.srh.cinepass.dto.InteractionStateView;
import com.srh.cinepass.dto.PreferenceRequest;
import com.srh.cinepass.dto.PreferenceView;
import com.srh.cinepass.dto.RecommendationHomeView;
import com.srh.cinepass.dto.RecommendationItem;
import com.srh.cinepass.dto.RecommendationOptionsView;
import com.srh.cinepass.dto.RecommendationSection;
import com.srh.cinepass.entity.InteractionType;
import com.srh.cinepass.entity.Movie;
import com.srh.cinepass.entity.MovieInteraction;
import com.srh.cinepass.entity.MovieStatus;
import com.srh.cinepass.entity.UserPreference;
import com.srh.cinepass.repository.BookingRepository;
import com.srh.cinepass.repository.MovieInteractionRepository;
import com.srh.cinepass.repository.MovieRepository;
import com.srh.cinepass.repository.UserPreferenceRepository;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

/**
 * Explainable, content-based movie recommendations.
 *
 * <p>The engine is deliberately local and deterministic. It combines the
 * existing TMDB metadata (genres, language, cast, rating, release date) with
 * the customer's own signals (views, likes, dislikes, watchlist and confirmed
 * bookings) and a small amount of global engagement. No paid AI service is
 * involved, and the scoring weights are visible in this class so the result
 * can be explained to the customer.</p>
 *
 * <p>All personal data is keyed by the authenticated user id. The short
 * Caffeine cache is keyed by user id as well, so one customer's personalised
 * row can never be served to another customer.</p>
 */
@Service
public class RecommendationService {

    private static final Logger log =
            LoggerFactory.getLogger(RecommendationService.class);

    private static final int DEFAULT_LIMIT = 12;
    private static final int MAX_LIMIT = 30;

    private static final int MAX_PREFERRED_GENRES = 10;
    private static final int MAX_PREFERRED_LANGUAGES = 5;

    /**
     * Fulfilled bookings and bookings parked for payment review are taste
     * signals. PENDING reservations are deliberately excluded because they
     * may be abandoned checkout attempts.
     */
    private static final List<String> BOOKING_STATUSES =
            List.of("CONFIRMED", "PAYMENT_REVIEW");

    private static final List<InteractionType> RECENT_SIGNAL_TYPES =
            List.of(InteractionType.LIKE, InteractionType.WATCHLIST, InteractionType.VIEW);

    private final MovieRepository movieRepository;
    private final MovieInteractionRepository interactionRepository;
    private final UserPreferenceRepository preferenceRepository;
    private final BookingRepository bookingRepository;
    private final ObjectMapper objectMapper;
    private final Clock clock;

    /**
     * Personalised home payloads. The key always contains the user id, so a
     * cache hit can only ever return that user's own recommendations.
     */
    private final Cache<String, RecommendationHomeView> homeCache;

    public RecommendationService(
            MovieRepository movieRepository,
            MovieInteractionRepository interactionRepository,
            UserPreferenceRepository preferenceRepository,
            BookingRepository bookingRepository,
            ObjectMapper objectMapper,
            Clock clock) {

        this.movieRepository = movieRepository;
        this.interactionRepository = interactionRepository;
        this.preferenceRepository = preferenceRepository;
        this.bookingRepository = bookingRepository;
        this.objectMapper = objectMapper;
        this.clock = clock;

        this.homeCache = Caffeine.newBuilder()
                .maximumSize(500)
                .expireAfterWrite(Duration.ofMinutes(2))
                .build();
    }

    // ============================================================
    // Homepage
    // ============================================================

    /**
     * Returns every homepage row in one payload. Anonymous callers receive
     * the public rows (trending and hidden gems) and the catalogue options;
     * signed-in callers additionally receive personalised rows.
     */
    @Transactional(readOnly = true)
    public RecommendationHomeView home(Long userId, int requestedLimit) {

        int limit = clampLimit(requestedLimit);

        String cacheKey = (userId == null ? "anon" : "user:" + userId)
                + ":limit:" + limit;

        RecommendationHomeView cached = homeCache.getIfPresent(cacheKey);

        if (cached != null) {
            return cached;
        }

        RecommendationHomeView view = buildHome(userId, limit);

        homeCache.put(cacheKey, view);

        return view;
    }

    /**
     * The personalised "Recommended For You" row. Falls back to trending
     * when the customer has no usable signal yet.
     */
    @Transactional(readOnly = true)
    public List<RecommendationItem> forYou(Long userId, int requestedLimit) {

        if (userId == null) {
            return trending(requestedLimit);
        }

        RecommendationHomeView view = home(userId, requestedLimit);

        for (RecommendationSection section : view.sections()) {
            if ("for-you".equals(section.key()) && !section.items().isEmpty()) {
                return section.items();
            }
        }

        // Never fall back to the global trending row here: it is not
        // filtered by this customer's dislikes. The home payload's trending
        // section is already customer-filtered, so reuse it instead.
        for (RecommendationSection section : view.sections()) {
            if ("trending".equals(section.key())) {
                return section.items();
            }
        }

        return List.of();
    }

    @Transactional(readOnly = true)
    public List<RecommendationItem> trending(int requestedLimit) {

        int limit = clampLimit(requestedLimit);
        CatalogueContext catalogue = loadCatalogue();

        List<Scored> ranked = rank(catalogue.movies().stream()
                .map(movie -> scoreTrending(movie, catalogue))
                .toList());

        return take(ranked, new HashSet<>(), limit, false);
    }

    /**
     * Content-based similarity for a movie detail page. Archived and
     * posterless targets are not part of the active catalogue and therefore
     * produce an empty result.
     */
    @Transactional(readOnly = true)
    public List<RecommendationItem> similar(Long movieId, int requestedLimit) {
        return similar(movieId, null, requestedLimit);
    }

    /**
     * Per-customer similarity. A signed-in customer never sees a movie they
     * disliked in the "You May Also Like" row; anonymous callers keep the
     * public content-based result.
     */
    @Transactional(readOnly = true)
    public List<RecommendationItem> similar(
            Long movieId,
            Long userId,
            int requestedLimit) {

        if (movieId == null || movieId <= 0) {
            return List.of();
        }

        int limit = clampLimit(requestedLimit);
        CatalogueContext catalogue = loadCatalogue();
        Movie target = catalogue.byId().get(movieId);

        if (target == null) {
            return List.of();
        }

        UserProfile profile = loadUserProfile(userId, catalogue);

        List<Scored> ranked = rank(catalogue.movies().stream()
                .filter(movie -> !movie.getId().equals(movieId))
                .filter(movie -> !profile.dislikedIds().contains(movie.getId()))
                .map(movie -> {
                    double similarity = similarity(movie, target, catalogue);
                    if (similarity <= 0.02) {
                        return null;
                    }
                    List<String> matched = matchedGenres(movie, target);
                    String reason = "Similar to " + target.getTitle();
                    return new Scored(movie, similarity * 100.0 + safeRating(movie),
                            reason, "SIMILAR", matched, similarity);
                })
                .filter(java.util.Objects::nonNull)
                .toList());

        return take(ranked, new HashSet<>(), limit, false);
    }

    // ============================================================
    // Preferences and catalogue options
    // ============================================================

    @Transactional(readOnly = true)
    public RecommendationOptionsView options() {
        return buildOptions(loadCatalogue());
    }

    @Transactional(readOnly = true)
    public PreferenceView preferences(Long userId) {

        CatalogueContext catalogue = loadCatalogue();
        RecommendationOptionsView options = buildOptions(catalogue);

        if (userId == null) {
            return new PreferenceView(List.of(), List.of(), options);
        }

        UserPreference stored = preferenceRepository.findByUserId(userId).orElse(null);

        return new PreferenceView(
                splitCsv(stored == null ? null : stored.getPreferredGenres()),
                splitCsv(stored == null ? null : stored.getPreferredLanguages()),
                options);
    }

    @Transactional
    public PreferenceView savePreferences(Long userId, PreferenceRequest request) {

        if (userId == null) {
            throw new IllegalArgumentException("Authentication is required");
        }

        CatalogueContext catalogue = loadCatalogue();
        RecommendationOptionsView options = buildOptions(catalogue);

        List<String> genres = canonicalize(
                request == null ? null : request.getGenres(),
                options.genres().stream().map(GenreOption::name).toList(),
                MAX_PREFERRED_GENRES,
                "genre");

        List<String> languages = canonicalize(
                request == null ? null : request.getLanguages(),
                options.languages(),
                MAX_PREFERRED_LANGUAGES,
                "language");

        if (genres.isEmpty() && languages.isEmpty()) {
            preferenceRepository.deleteByUserId(userId);
        } else {
            UserPreference preference = preferenceRepository.findByUserId(userId)
                    .orElseGet(() -> {
                        UserPreference created = new UserPreference();
                        created.setUserId(userId);
                        created.setCreatedAt(LocalDateTime.now(clock));
                        return created;
                    });

            preference.setPreferredGenres(joinCsv(genres));
            preference.setPreferredLanguages(joinCsv(languages));
            preference.setUpdatedAt(LocalDateTime.now(clock));
            preferenceRepository.save(preference);
        }

        invalidateUser(userId);

        return new PreferenceView(genres, languages, options);
    }

    // ============================================================
    // Interactions and watchlist
    // ============================================================

    @Transactional
    public InteractionStateView recordInteraction(Long userId, InteractionRequest request) {

        if (userId == null) {
            throw new IllegalArgumentException("Authentication is required");
        }

        if (request == null || request.getMovieId() == null || request.getMovieId() <= 0) {
            throw new IllegalArgumentException("A valid movie id is required");
        }

        Movie movie = movieRepository.findById(request.getMovieId())
                .orElseThrow(() -> new IllegalArgumentException("Movie not found"));

        if (!isCatalogueEligible(movie)) {
            throw new IllegalArgumentException("This movie is not available in the active catalogue");
        }

        InteractionType type = InteractionType.parse(request.getType());
        boolean active = request.getActive() == null || request.getActive();
        LocalDateTime now = LocalDateTime.now(clock);

        if (type == InteractionType.VIEW) {

            MovieInteraction interaction = interactionRepository
                    .findByUserIdAndMovieIdAndInteractionType(userId, movie.getId(), type)
                    .orElseGet(() -> newInteraction(userId, movie.getId(), type, now));

            interaction.setViewCount(interaction.getViewCount() + 1);
            interaction.setUpdatedAt(now);
            interactionRepository.save(interaction);

        } else if (active) {

            // A customer cannot like and dislike the same movie at once.
            if (type == InteractionType.LIKE) {
                interactionRepository.deleteByUserIdAndMovieIdAndInteractionType(
                        userId, movie.getId(), InteractionType.DISLIKE);
            } else if (type == InteractionType.DISLIKE) {
                interactionRepository.deleteByUserIdAndMovieIdAndInteractionType(
                        userId, movie.getId(), InteractionType.LIKE);
            }

            MovieInteraction interaction = interactionRepository
                    .findByUserIdAndMovieIdAndInteractionType(userId, movie.getId(), type)
                    .orElseGet(() -> newInteraction(userId, movie.getId(), type, now));

            interaction.setUpdatedAt(now);
            interactionRepository.save(interaction);

        } else {

            interactionRepository.deleteByUserIdAndMovieIdAndInteractionType(
                    userId, movie.getId(), type);
        }

        invalidateUser(userId);

        return interactionState(userId, movie.getId());
    }

    @Transactional(readOnly = true)
    public InteractionStateView interactionState(Long userId, Long movieId) {

        if (userId == null || movieId == null) {
            return new InteractionStateView(movieId, false, false, false, 0);
        }

        boolean liked = interactionRepository.existsByUserIdAndMovieIdAndInteractionType(
                userId, movieId, InteractionType.LIKE);

        boolean disliked = interactionRepository.existsByUserIdAndMovieIdAndInteractionType(
                userId, movieId, InteractionType.DISLIKE);

        boolean inWatchlist = interactionRepository.existsByUserIdAndMovieIdAndInteractionType(
                userId, movieId, InteractionType.WATCHLIST);

        int viewCount = interactionRepository
                .findByUserIdAndMovieIdAndInteractionType(userId, movieId, InteractionType.VIEW)
                .map(MovieInteraction::getViewCount)
                .orElse(0);

        return new InteractionStateView(movieId, liked, disliked, inWatchlist, viewCount);
    }

    @Transactional(readOnly = true)
    public List<RecommendationItem> watchlist(Long userId, int requestedLimit) {

        if (userId == null) {
            return List.of();
        }

        int limit = clampLimit(requestedLimit);

        List<MovieInteraction> entries = interactionRepository
                .findByUserIdAndInteractionTypeOrderByUpdatedAtDesc(
                        userId, InteractionType.WATCHLIST);

        if (entries.isEmpty()) {
            return List.of();
        }

        List<Long> movieIds = entries.stream()
                .map(MovieInteraction::getMovieId)
                .distinct()
                .toList();

        Map<Long, Movie> movies = new HashMap<>();
        movieRepository.findAllById(movieIds)
                .forEach(movie -> movies.put(movie.getId(), movie));

        List<RecommendationItem> items = new ArrayList<>();

        for (Long movieId : movieIds) {

            if (items.size() >= limit) {
                break;
            }

            Movie movie = movies.get(movieId);

            if (movie == null || !isCatalogueEligible(movie)) {
                continue;
            }

            items.add(RecommendationItem.from(
                    movie,
                    "In your watchlist",
                    "WATCHLIST",
                    0.0,
                    List.of()));
        }

        return items;
    }

    // ============================================================
    // Home construction
    // ============================================================

    private RecommendationHomeView buildHome(Long userId, int limit) {

        CatalogueContext catalogue = loadCatalogue();
        UserProfile profile = loadUserProfile(userId, catalogue);
        PreferenceView preferenceView = preferencesForProfile(userId, profile, catalogue);

        // Cross-row de-duplication is always attempted. The small-catalogue
        // fallback below keeps a row populated when the catalogue is too small
        // to give every section a disjoint set.
        boolean deduplicate = true;
        Set<Long> used = new HashSet<>();

        // 1. Recommended For You. Anonymous visitors get public rows only;
        // personalised rows stay empty until they sign in.
        List<Scored> forYouRanked = userId == null
                ? List.of()
                : rank(forYouCandidates(profile, catalogue)
                        .stream()
                        .map(movie -> scoreForYou(movie, profile, catalogue))
                        .toList());

        List<RecommendationItem> forYou = take(forYouRanked, used, limit, deduplicate);

        // 2. Because You Watched
        Movie lastWatched = profile.lastWatched();
        List<Scored> becauseRanked = (userId == null || lastWatched == null)
                ? List.of()
                : rank(similarCandidates(lastWatched, profile, catalogue).stream()
                        .map(movie -> scoreBecauseWatched(movie, lastWatched, catalogue))
                        // "Because you watched X" is only a truthful
                        // explanation when the candidate actually shares
                        // genre, cast or language metadata with X.
                        .filter(scored -> scored.similarity() > 0.02)
                        .toList());

        List<RecommendationItem> becauseYouWatched =
                takeWithSmallCatalogueFallback(becauseRanked, used, limit, deduplicate);

        // 3. Based On Your Favourite Genres
        List<String> topGenres = topGenres(profile);
        List<Scored> genreRanked = (userId == null || topGenres.isEmpty())
                ? List.of()
                : rank(genreCandidates(profile, catalogue, topGenres).stream()
                        .map(movie -> scoreFavouriteGenre(movie, profile, topGenres, catalogue))
                        .toList());

        List<RecommendationItem> favouriteGenres =
                takeWithSmallCatalogueFallback(genreRanked, used, limit, deduplicate);

        // 4. Trending For You
        List<Scored> trendingRanked = rank(catalogue.movies().stream()
                .filter(movie -> !profile.dislikedIds().contains(movie.getId()))
                .map(movie -> scoreTrending(movie, catalogue))
                .toList());

        List<RecommendationItem> trending =
                takeWithSmallCatalogueFallback(trendingRanked, used, limit, deduplicate);

        // 5. Hidden Gems
        List<Scored> hiddenRanked = rank(hiddenGemCandidates(profile, catalogue).stream()
                .map(movie -> scoreHiddenGem(movie, catalogue))
                .toList());

        List<RecommendationItem> hiddenGems =
                takeWithSmallCatalogueFallback(hiddenRanked, used, limit, deduplicate);

        List<RecommendationSection> sections = List.of(
                new RecommendationSection(
                        "for-you",
                        "Recommended For You",
                        profile.hasHistory()
                                ? "Built from your views, likes, watchlist and bookings."
                                : "A strong starting point while we learn your taste.",
                        forYou),
                new RecommendationSection(
                        "because-you-watched",
                        "Because You Watched",
                        lastWatched == null
                                ? "Watch a movie to unlock this row."
                                : "More movies in the spirit of " + lastWatched.getTitle() + ".",
                        becauseYouWatched),
                new RecommendationSection(
                        "favourite-genres",
                        "Based On Your Favourite Genres",
                        topGenres.isEmpty()
                                ? "Choose a few genres to personalise this row."
                                : "Because you enjoy " + joinForDisplay(topGenres) + ".",
                        favouriteGenres),
                new RecommendationSection(
                        "trending",
                        "Trending For You",
                        "What SRH CinePass viewers are engaging with right now.",
                        trending),
                new RecommendationSection(
                        "hidden-gems",
                        "Hidden Gems",
                        "Highly rated movies that deserve a bigger screen.",
                        hiddenGems));

        return new RecommendationHomeView(
                userId != null,
                profile.hasHistory(),
                profile.hasPreferences(),
                sections,
                preferenceView,
                Instant.now(clock));
    }

    private PreferenceView preferencesForProfile(
            Long userId,
            UserProfile profile,
            CatalogueContext catalogue) {

        RecommendationOptionsView options = buildOptions(catalogue);

        if (userId == null) {
            return new PreferenceView(List.of(), List.of(), options);
        }

        return new PreferenceView(
                profile.preferredGenres(),
                profile.preferredLanguages(),
                options);
    }

    private List<Movie> forYouCandidates(UserProfile profile, CatalogueContext catalogue) {

        boolean excludeSeen = profile.hasHistory() || profile.hasPreferences();

        return catalogue.movies().stream()
                .filter(movie -> !profile.dislikedIds().contains(movie.getId()))
                .filter(movie -> !excludeSeen || !profile.seenIds().contains(movie.getId()))
                .toList();
    }

    private List<Movie> similarCandidates(
            Movie target,
            UserProfile profile,
            CatalogueContext catalogue) {

        List<Movie> unseen = catalogue.movies().stream()
                .filter(movie -> !movie.getId().equals(target.getId()))
                .filter(movie -> !profile.dislikedIds().contains(movie.getId()))
                .filter(movie -> !profile.seenIds().contains(movie.getId()))
                .toList();

        if (!unseen.isEmpty()) {
            return unseen;
        }

        return catalogue.movies().stream()
                .filter(movie -> !movie.getId().equals(target.getId()))
                .filter(movie -> !profile.dislikedIds().contains(movie.getId()))
                .toList();
    }

    private List<Movie> genreCandidates(
            UserProfile profile,
            CatalogueContext catalogue,
            List<String> topGenres) {

        Set<String> genreKeys = topGenres.stream()
                .map(value -> value.toLowerCase(Locale.ROOT))
                .collect(java.util.stream.Collectors.toSet());

        return catalogue.movies().stream()
                .filter(movie -> !profile.dislikedIds().contains(movie.getId()))
                .filter(movie -> !profile.seenIds().contains(movie.getId()))
                .filter(movie -> genreKeys(movie).stream().anyMatch(genreKeys::contains))
                .toList();
    }

    private List<Movie> hiddenGemCandidates(UserProfile profile, CatalogueContext catalogue) {

        List<Movie> unseen = catalogue.movies().stream()
                .filter(movie -> !profile.dislikedIds().contains(movie.getId()))
                .filter(movie -> !profile.seenIds().contains(movie.getId()))
                .filter(movie -> safeRating(movie) >= 7.0)
                .filter(movie -> popularity(movie, catalogue) <= 6.0)
                .toList();

        if (!unseen.isEmpty()) {
            return unseen;
        }

        // Small catalogues or a very engaged catalogue may not contain a
        // low-engagement movie. Relax the engagement ceiling before giving up.
        return catalogue.movies().stream()
                .filter(movie -> !profile.dislikedIds().contains(movie.getId()))
                .filter(movie -> !profile.seenIds().contains(movie.getId()))
                .filter(movie -> safeRating(movie) >= 7.0)
                .filter(movie -> popularity(movie, catalogue) <= 20.0)
                .toList();
    }

    // ============================================================
    // Scoring
    // ============================================================

    private Scored scoreForYou(
            Movie movie,
            UserProfile profile,
            CatalogueContext catalogue) {

        Set<String> genres = genreKeys(movie);
        Engagement engagement = engagement(movie, catalogue);

        double genreAffinity = genres.stream()
                .mapToDouble(genre -> profile.genreAffinity().getOrDefault(genre, 0.0))
                .sum();

        double languageAffinity = profile.languageAffinity()
                .getOrDefault(languageKey(movie), 0.0);

        double castAffinity = castNames(movie, catalogue).stream()
                .mapToDouble(name -> profile.castAffinity()
                        .getOrDefault(name.toLowerCase(Locale.ROOT), 0.0))
                .sum();

        double rating = safeRating(movie);
        double recency = recencyBonus(movie);
        double similarity = profile.lastWatched() == null
                ? 0.0
                : similarity(movie, profile.lastWatched(), catalogue);

        double penalty = genres.stream()
                .filter(profile.dislikedGenres()::contains)
                .count() * 12.0;

        double score = Math.min(30.0, genreAffinity * 3.0)
                + Math.min(14.0, languageAffinity * 2.0)
                + Math.min(15.0, castAffinity * 2.0)
                + rating
                + Math.min(12.0, Math.log1p(engagement.popularity()) * 2.2)
                + recency
                + similarity * 18.0
                - penalty;

        if (!profile.hasHistory() && !profile.hasPreferences()) {
            score = rating * 2.0
                    + Math.min(20.0, Math.log1p(engagement.popularity()) * 2.5)
                    + recency;
        }

        List<String> matched = matchedGenres(movie, profile.genreAffinity());
        String reason = reasonForYou(
                movie, profile, engagement, similarity, matched, catalogue);

        return new Scored(movie, score, reason, reasonType(reason), matched, similarity);
    }

    private Scored scoreBecauseWatched(
            Movie movie,
            Movie watched,
            CatalogueContext catalogue) {

        double similarity = similarity(movie, watched, catalogue);
        List<String> matched = matchedGenres(movie, watched);

        return new Scored(
                movie,
                similarity * 100.0 + safeRating(movie),
                "Because you watched " + watched.getTitle(),
                "WATCHED",
                matched,
                similarity);
    }

    private Scored scoreFavouriteGenre(
            Movie movie,
            UserProfile profile,
            List<String> topGenres,
            CatalogueContext catalogue) {

        Set<String> keys = topGenres.stream()
                .map(value -> value.toLowerCase(Locale.ROOT))
                .collect(java.util.stream.Collectors.toSet());

        List<String> matched = genreNames(movie).stream()
                .filter(genre -> keys.contains(genre.toLowerCase(Locale.ROOT)))
                .toList();

        double affinity = matched.stream()
                .mapToDouble(genre -> profile.genreAffinity()
                        .getOrDefault(genre.toLowerCase(Locale.ROOT), 0.0))
                .sum();

        Engagement engagement = engagement(movie, catalogue);

        double score = affinity * 4.0
                + safeRating(movie)
                + Math.min(10.0, Math.log1p(engagement.popularity()) * 1.8);

        String reason = matched.isEmpty()
                ? "Based on your favourite genres"
                : "Matches your favourite genre: " + matched.get(0);

        return new Scored(movie, score, reason, "GENRE", matched, 0.0);
    }

    private Scored scoreTrending(Movie movie, CatalogueContext catalogue) {

        Engagement engagement = engagement(movie, catalogue);

        double score = Math.log1p(engagement.popularity()) * 3.0
                + safeRating(movie) * 1.2
                + recencyBonus(movie) * 1.5
                + Math.log1p(engagement.recent()) * 2.0;

        String reason = engagement.recent() > 0
                ? "Trending across SRH CinePass right now"
                : engagement.popularity() > 0
                        ? "Popular with SRH CinePass viewers"
                        : safeRating(movie) >= 7.5
                                ? "Highly rated in the SRH CinePass catalogue"
                                : "Available in the SRH CinePass catalogue";

        return new Scored(movie, score, reason, "TRENDING", List.of(), 0.0);
    }

    private Scored scoreHiddenGem(Movie movie, CatalogueContext catalogue) {

        Engagement engagement = engagement(movie, catalogue);

        double score = safeRating(movie) * 3.0
                + Math.max(0.0, 10.0 - Math.min(10.0, engagement.popularity()))
                + recencyBonus(movie) * 0.5;

        return new Scored(
                movie,
                score,
                "Highly rated and under the radar",
                "HIDDEN_GEM",
                List.of(),
                0.0);
    }

    private String reasonForYou(
            Movie movie,
            UserProfile profile,
            Engagement engagement,
            double similarity,
            List<String> matchedGenres,
            CatalogueContext catalogue) {

        if (profile.lastWatched() != null && similarity >= 0.35) {
            return "Because you watched " + profile.lastWatched().getTitle();
        }

        if (!matchedGenres.isEmpty()) {
            return "Matches your favourite genre: " + matchedGenres.get(0);
        }

        String matchedCast = castNames(movie, catalogue).stream()
                .filter(name -> profile.castAffinity()
                        .getOrDefault(name.toLowerCase(Locale.ROOT), 0.0) > 0)
                .findFirst()
                .orElse(null);

        if (matchedCast != null) {
            return "Features " + matchedCast + ", from movies in your history";
        }

        if (engagement.popularity() >= 8.0) {
            return "Popular among SRH CinePass viewers";
        }

        if (safeRating(movie) >= 7.5) {
            return "Highly rated in the SRH CinePass catalogue";
        }

        return "Available in the SRH CinePass catalogue";
    }

    private static String reasonType(String reason) {

        if (reason.startsWith("Because you watched")) {
            return "WATCHED";
        }
        if (reason.startsWith("Matches your favourite genre")) {
            return "GENRE";
        }
        if (reason.startsWith("Features ")) {
            return "CAST";
        }
        if (reason.startsWith("Popular")) {
            return "POPULAR";
        }
        if (reason.startsWith("Highly rated")) {
            return "RATING";
        }
        return "DISCOVERY";
    }

    // ============================================================
    // Similarity helpers
    // ============================================================

    private double similarity(Movie first, Movie second, CatalogueContext catalogue) {

        double genreSimilarity = jaccard(genreKeys(first), genreKeys(second));
        double castSimilarity = jaccard(
                castKeys(first, catalogue),
                castKeys(second, catalogue));

        double languageSimilarity = languageKey(first).equals(languageKey(second)) ? 1.0 : 0.0;

        return genreSimilarity * 0.60
                + castSimilarity * 0.25
                + languageSimilarity * 0.15;
    }

    private static double jaccard(Set<String> first, Set<String> second) {

        if (first.isEmpty() || second.isEmpty()) {
            return 0.0;
        }

        Set<String> intersection = new HashSet<>(first);
        intersection.retainAll(second);

        Set<String> union = new HashSet<>(first);
        union.addAll(second);

        return union.isEmpty() ? 0.0 : (double) intersection.size() / union.size();
    }

    private List<String> matchedGenres(Movie movie, Movie other) {

        Set<String> otherGenres = genreKeys(other);

        return genreNames(movie).stream()
                .filter(genre -> otherGenres.contains(genre.toLowerCase(Locale.ROOT)))
                .toList();
    }

    private List<String> matchedGenres(Movie movie, Map<String, Double> affinity) {

        return genreNames(movie).stream()
                .filter(genre -> affinity.getOrDefault(
                        genre.toLowerCase(Locale.ROOT), 0.0) > 0)
                .sorted(Comparator.comparingDouble(
                        (String genre) -> affinity.getOrDefault(
                                genre.toLowerCase(Locale.ROOT), 0.0)).reversed())
                .limit(2)
                .toList();
    }

    // ============================================================
    // User profile
    // ============================================================

    private UserProfile loadUserProfile(Long userId, CatalogueContext catalogue) {

        if (userId == null) {
            return UserProfile.empty();
        }

        List<MovieInteraction> interactions = interactionRepository
                .findByUserIdOrderByUpdatedAtDesc(userId);

        List<Long> bookedOrdered = bookingRepository
                .findEngagedMovieIdsByUserIdOrderByBookingDateDesc(
                        String.valueOf(userId), BOOKING_STATUSES);

        Set<Long> bookedIds = new LinkedHashSet<>(bookedOrdered);

        Set<Long> allMovieIds = new HashSet<>();
        interactions.forEach(interaction -> allMovieIds.add(interaction.getMovieId()));
        allMovieIds.addAll(bookedIds);

        Map<Long, Movie> profileMovies = new HashMap<>();
        if (!allMovieIds.isEmpty()) {
            movieRepository.findAllById(allMovieIds)
                    .forEach(movie -> profileMovies.put(movie.getId(), movie));
        }

        UserPreference stored = preferenceRepository.findByUserId(userId).orElse(null);

        List<String> preferredGenres = splitCsv(
                stored == null ? null : stored.getPreferredGenres());
        List<String> preferredLanguages = splitCsv(
                stored == null ? null : stored.getPreferredLanguages());

        Set<Long> likedIds = new HashSet<>();
        Set<Long> dislikedIds = new HashSet<>();
        Set<Long> watchlistIds = new HashSet<>();
        Set<Long> viewedIds = new HashSet<>();
        Set<Long> seenIds = new HashSet<>();

        Map<String, Double> genreAffinity = new HashMap<>();
        Map<String, Double> languageAffinity = new HashMap<>();
        Map<String, Double> castAffinity = new HashMap<>();
        Set<String> dislikedGenres = new HashSet<>();

        preferredGenres.forEach(genre ->
                genreAffinity.merge(genre.toLowerCase(Locale.ROOT), 6.0, Double::sum));

        preferredLanguages.forEach(language ->
                languageAffinity.merge(language.toLowerCase(Locale.ROOT), 5.0, Double::sum));

        Movie lastWatched = null;

        for (MovieInteraction interaction : interactions) {

            Movie movie = profileMovies.get(interaction.getMovieId());

            if (movie == null) {
                continue;
            }

            seenIds.add(movie.getId());

            switch (interaction.getInteractionType()) {
                case LIKE -> {
                    likedIds.add(movie.getId());
                    addSignals(movie, 3.0, 2.0, 2.0, genreAffinity, languageAffinity, castAffinity);
                }
                case DISLIKE -> {
                    dislikedIds.add(movie.getId());
                    dislikedGenres.addAll(genreKeys(movie));
                }
                case WATCHLIST -> {
                    watchlistIds.add(movie.getId());
                    addSignals(movie, 2.0, 1.0, 1.0, genreAffinity, languageAffinity, castAffinity);
                }
                case VIEW -> {
                    viewedIds.add(movie.getId());
                    addSignals(movie, 1.0, 0.5, 0.5, genreAffinity, languageAffinity, castAffinity);

                    if (lastWatched == null) {
                        lastWatched = movie;
                    }
                }
            }
        }

        for (Long bookedId : bookedIds) {

            Movie movie = profileMovies.get(bookedId);

            if (movie == null) {
                continue;
            }

            seenIds.add(movie.getId());
            addSignals(movie, 4.0, 3.0, 2.0, genreAffinity, languageAffinity, castAffinity);

            if (lastWatched == null) {
                lastWatched = movie;
            }
        }

        boolean hasHistory = !interactions.isEmpty() || !bookedIds.isEmpty();
        boolean hasPreferences = !preferredGenres.isEmpty() || !preferredLanguages.isEmpty();

        return new UserProfile(
                likedIds,
                dislikedIds,
                watchlistIds,
                viewedIds,
                bookedIds,
                seenIds,
                genreAffinity,
                languageAffinity,
                castAffinity,
                dislikedGenres,
                preferredGenres,
                preferredLanguages,
                lastWatched,
                hasHistory,
                hasPreferences);
    }

    private void addSignals(
            Movie movie,
            double genreWeight,
            double languageWeight,
            double castWeight,
            Map<String, Double> genreAffinity,
            Map<String, Double> languageAffinity,
            Map<String, Double> castAffinity) {

        genreKeys(movie).forEach(genre ->
                genreAffinity.merge(genre, genreWeight, Double::sum));

        String language = languageKey(movie);
        if (!language.isBlank()) {
            languageAffinity.merge(language, languageWeight, Double::sum);
        }

        castNames(movie, null).forEach(name ->
                castAffinity.merge(name.toLowerCase(Locale.ROOT), castWeight, Double::sum));
    }

    private List<String> topGenres(UserProfile profile) {

        if (!profile.preferredGenres().isEmpty()) {
            return profile.preferredGenres();
        }

        return profile.genreAffinity().entrySet().stream()
                .filter(entry -> entry.getValue() > 0)
                .sorted(Map.Entry.<String, Double>comparingByValue().reversed())
                .limit(3)
                .map(Map.Entry::getKey)
                .toList();
    }

    // ============================================================
    // Catalogue and options
    // ============================================================

    private CatalogueContext loadCatalogue() {

        List<Movie> movies = movieRepository.findActiveMovies(MovieStatus.ACTIVE)
                .stream()
                .filter(this::isCatalogueEligible)
                .toList();

        Map<Long, Movie> byId = new LinkedHashMap<>();
        movies.forEach(movie -> byId.put(movie.getId(), movie));

        Map<Long, Engagement> engagement = new HashMap<>();

        for (Object[] row : interactionRepository.countAllGrouped()) {

            Long movieId = number(row[0]);

            if (movieId == null) {
                continue;
            }

            InteractionType type = row[1] instanceof InteractionType value
                    ? value
                    : InteractionType.parse(String.valueOf(row[1]));

            long count = number(row[2]) == null ? 0 : number(row[2]);
            Engagement current = engagement.computeIfAbsent(movieId, key -> new Engagement());

            switch (type) {
                case LIKE -> current.likes += count;
                case DISLIKE -> current.dislikes += count;
                case WATCHLIST -> current.watchlist += count;
                case VIEW -> current.views += count;
            }
        }

        for (Object[] row : bookingRepository.countBookingsByMovie(BOOKING_STATUSES)) {

            Long movieId = number(row[0]);

            if (movieId != null) {
                engagement.computeIfAbsent(movieId, key -> new Engagement()).bookings +=
                        number(row[1]) == null ? 0 : number(row[1]);
            }
        }

        LocalDateTime recentCutoff = LocalDateTime.now(clock).minusDays(14);

        for (Object[] row : interactionRepository.countRecentGrouped(
                RECENT_SIGNAL_TYPES, recentCutoff)) {

            Long movieId = number(row[0]);

            if (movieId != null) {
                engagement.computeIfAbsent(movieId, key -> new Engagement()).recent +=
                        number(row[1]) == null ? 0 : number(row[1]);
            }
        }

        Map<Long, List<String>> castNames = new HashMap<>();
        movies.forEach(movie -> castNames.put(movie.getId(), parseCastNames(movie)));

        return new CatalogueContext(movies, byId, engagement, castNames);
    }

    private RecommendationOptionsView buildOptions(CatalogueContext catalogue) {

        Map<String, String> genreNames = new LinkedHashMap<>();
        Map<String, Long> genreCounts = new HashMap<>();
        Map<String, String> languageNames = new LinkedHashMap<>();
        Map<String, Long> languageCounts = new HashMap<>();

        for (Movie movie : catalogue.movies()) {

            for (String genre : genreNames(movie)) {
                String key = genre.toLowerCase(Locale.ROOT);
                genreNames.putIfAbsent(key, genre);
                genreCounts.merge(key, 1L, Long::sum);
            }

            String language = movie.getLanguage();

            if (language != null && !language.isBlank()) {
                String trimmed = language.trim();
                String key = trimmed.toLowerCase(Locale.ROOT);
                languageNames.putIfAbsent(key, trimmed);
                languageCounts.merge(key, 1L, Long::sum);
            }
        }

        List<GenreOption> genres = genreCounts.entrySet().stream()
                .sorted(Map.Entry.<String, Long>comparingByValue().reversed()
                        .thenComparing(entry -> genreNames.get(entry.getKey())))
                .map(entry -> new GenreOption(
                        genreNames.get(entry.getKey()),
                        entry.getValue()))
                .toList();

        List<String> languages = languageCounts.entrySet().stream()
                .sorted(Map.Entry.<String, Long>comparingByValue().reversed()
                        .thenComparing(entry -> languageNames.get(entry.getKey())))
                .map(entry -> languageNames.get(entry.getKey()))
                .toList();

        return new RecommendationOptionsView(genres, languages);
    }

    private List<String> canonicalize(
            List<String> requested,
            List<String> available,
            int maximum,
            String label) {

        if (requested == null || requested.isEmpty()) {
            return List.of();
        }

        Map<String, String> byKey = new LinkedHashMap<>();
        available.forEach(value -> byKey.put(value.toLowerCase(Locale.ROOT), value));

        LinkedHashSet<String> canonical = new LinkedHashSet<>();

        for (String value : requested) {

            if (value == null || value.isBlank()) {
                continue;
            }

            String match = byKey.get(value.trim().toLowerCase(Locale.ROOT));

            if (match == null) {
                throw new IllegalArgumentException(
                        "Unknown " + label + ": " + value.trim());
            }

            canonical.add(match);
        }

        if (canonical.size() > maximum) {
            throw new IllegalArgumentException(
                    "Select at most " + maximum + " " + label + "s");
        }

        return List.copyOf(canonical);
    }

    private boolean isCatalogueEligible(Movie movie) {

        if (movie == null || movie.isArchived()) {
            return false;
        }

        if (movie.getTitle() == null || movie.getTitle().isBlank()) {
            return false;
        }

        return isValidPosterUrl(movie.getPosterUrl());
    }

    /**
     * A catalogue poster must be a usable absolute or root-relative URL.
     * Placeholder strings such as "null" or "N/A" are rejected so the
     * frontend never makes a pointless image request.
     */
    static boolean isValidPosterUrl(String posterUrl) {

        if (posterUrl == null) {
            return false;
        }

        String value = posterUrl.trim();

        if (value.isEmpty()
                || "null".equalsIgnoreCase(value)
                || "undefined".equalsIgnoreCase(value)
                || "n/a".equalsIgnoreCase(value)) {
            return false;
        }

        return value.startsWith("http://")
                || value.startsWith("https://")
                || value.startsWith("/");
    }

    private List<String> castNames(Movie movie, CatalogueContext catalogue) {

        if (catalogue != null) {
            List<String> cached = catalogue.castNames().get(movie.getId());

            if (cached != null) {
                return cached;
            }
        }

        return parseCastNames(movie);
    }

    private List<String> parseCastNames(Movie movie) {

        String json = movie.getCastJson();

        if (json == null || json.isBlank()) {
            return List.of();
        }

        try {
            JsonNode root = objectMapper.readTree(json);

            if (root == null || !root.isArray()) {
                return List.of();
            }

            List<String> names = new ArrayList<>();

            for (int index = 0; index < root.size(); index++) {
                String name = root.path(index).path("name").asText("").trim();

                if (!name.isBlank()) {
                    names.add(name);
                }
            }

            return List.copyOf(names);

        } catch (Exception ex) {
            log.debug("Ignoring unreadable cast metadata for movie {}", movie.getId());
            return List.of();
        }
    }

    private Set<String> castKeys(Movie movie, CatalogueContext catalogue) {

        return castNames(movie, catalogue).stream()
                .map(name -> name.toLowerCase(Locale.ROOT))
                .collect(java.util.stream.Collectors.toSet());
    }

    private static Set<String> genreKeys(Movie movie) {

        return genreNames(movie).stream()
                .map(genre -> genre.toLowerCase(Locale.ROOT))
                .collect(java.util.stream.Collectors.toSet());
    }

    private static List<String> genreNames(Movie movie) {

        return splitCsv(movie == null ? null : movie.getGenre());
    }

    private static String languageKey(Movie movie) {

        return movie == null || movie.getLanguage() == null
                ? ""
                : movie.getLanguage().trim().toLowerCase(Locale.ROOT);
    }

    private static double safeRating(Movie movie) {

        if (movie == null || movie.getRating() == null || movie.getRating() <= 0) {
            return 0.0;
        }

        return Math.min(10.0, movie.getRating());
    }

    private double recencyBonus(Movie movie) {

        LocalDate release = movie.getIndiaTheatricalReleaseDate() != null
                ? movie.getIndiaTheatricalReleaseDate()
                : movie.getReleaseDate();

        if (release == null) {
            return 0.0;
        }

        long days = ChronoUnit.DAYS.between(release, LocalDate.now(clock));

        if (days >= -30 && days <= 120) {
            return 5.0;
        }

        if (days > 120 && days <= 365) {
            return 2.0;
        }

        return 0.0;
    }

    private Engagement engagement(Movie movie, CatalogueContext catalogue) {

        return catalogue.engagement().getOrDefault(movie.getId(), Engagement.EMPTY);
    }

    private double popularity(Movie movie, CatalogueContext catalogue) {

        return engagement(movie, catalogue).popularity();
    }

    // ============================================================
    // Ranking and DTO assembly
    // ============================================================

    private static List<Scored> rank(Collection<Scored> scored) {

        Comparator<Scored> comparator = Comparator
                .comparingDouble(Scored::score)
                .reversed()
                .thenComparing(
                        (Scored value) -> safeRating(value.movie()),
                        Comparator.reverseOrder())
                .thenComparing(value -> value.movie().getId());

        return scored.stream().sorted(comparator).toList();
    }

    private static List<RecommendationItem> take(
            List<Scored> ranked,
            Set<Long> used,
            int limit,
            boolean deduplicate) {

        List<RecommendationItem> items = new ArrayList<>();

        for (Scored scored : ranked) {

            if (items.size() >= limit) {
                break;
            }

            Long movieId = scored.movie().getId();

            if (deduplicate) {
                if (!used.add(movieId)) {
                    continue;
                }
            }

            items.add(RecommendationItem.from(
                    scored.movie(),
                    scored.reason(),
                    scored.reasonType(),
                    scored.score(),
                    scored.matchedGenres()));
        }

        return List.copyOf(items);
    }

    /**
     * Cross-row de-duplication is the default, but a small catalogue must
     * not leave a row empty merely because the first row already used every
     * movie. In that case the row is filled with its own ranked movies and
     * the overlap is accepted. This is the "where practical" part of the
     * no-duplicate rule.
     */
    private static List<RecommendationItem> takeWithSmallCatalogueFallback(
            List<Scored> ranked,
            Set<Long> used,
            int limit,
            boolean deduplicate) {

        List<RecommendationItem> items = take(ranked, used, limit, deduplicate);

        if (items.isEmpty() && !ranked.isEmpty()) {
            items = take(ranked, new HashSet<>(), limit, false);
        }

        return items;
    }

    private void invalidateUser(Long userId) {

        if (userId == null) {
            return;
        }

        String prefix = "user:" + userId + ":";

        homeCache.asMap().keySet().removeIf(key -> key.startsWith(prefix));
    }

    private static int clampLimit(int requested) {

        if (requested <= 0) {
            return DEFAULT_LIMIT;
        }

        return Math.min(requested, MAX_LIMIT);
    }

    private static List<String> splitCsv(String value) {

        if (value == null || value.isBlank()) {
            return List.of();
        }

        return Arrays.stream(value.split(","))
                .map(String::trim)
                .filter(part -> !part.isBlank())
                .distinct()
                .toList();
    }

    private static String joinCsv(List<String> values) {

        if (values == null || values.isEmpty()) {
            return null;
        }

        return String.join(",", values);
    }

    private static String joinForDisplay(List<String> values) {

        if (values == null || values.isEmpty()) {
            return "";
        }

        if (values.size() == 1) {
            return values.get(0);
        }

        if (values.size() == 2) {
            return values.get(0) + " and " + values.get(1);
        }

        return String.join(", ", values.subList(0, values.size() - 1))
                + " and " + values.get(values.size() - 1);
    }

    private static Long number(Object value) {

        if (value == null) {
            return null;
        }

        if (value instanceof Number numeric) {
            return numeric.longValue();
        }

        try {
            return Long.parseLong(String.valueOf(value));
        } catch (NumberFormatException ex) {
            return null;
        }
    }

    private static MovieInteraction newInteraction(
            Long userId,
            Long movieId,
            InteractionType type,
            LocalDateTime now) {

        MovieInteraction interaction = new MovieInteraction();
        interaction.setUserId(userId);
        interaction.setMovieId(movieId);
        interaction.setInteractionType(type);
        interaction.setViewCount(0);
        interaction.setCreatedAt(now);
        interaction.setUpdatedAt(now);
        return interaction;
    }

    // ============================================================
    // Internal value types
    // ============================================================

    private record CatalogueContext(
            List<Movie> movies,
            Map<Long, Movie> byId,
            Map<Long, Engagement> engagement,
            Map<Long, List<String>> castNames) {
    }

    private record Scored(
            Movie movie,
            double score,
            String reason,
            String reasonType,
            List<String> matchedGenres,
            double similarity) {
    }

    private record UserProfile(
            Set<Long> likedIds,
            Set<Long> dislikedIds,
            Set<Long> watchlistIds,
            Set<Long> viewedIds,
            Set<Long> bookedIds,
            Set<Long> seenIds,
            Map<String, Double> genreAffinity,
            Map<String, Double> languageAffinity,
            Map<String, Double> castAffinity,
            Set<String> dislikedGenres,
            List<String> preferredGenres,
            List<String> preferredLanguages,
            Movie lastWatched,
            boolean hasHistory,
            boolean hasPreferences) {

        private static UserProfile empty() {
            return new UserProfile(
                    Set.of(), Set.of(), Set.of(), Set.of(), Set.of(), Set.of(),
                    Map.of(), Map.of(), Map.of(), Set.of(),
                    List.of(), List.of(), null, false, false);
        }
    }

    private static final class Engagement {

        private static final Engagement EMPTY = new Engagement();

        private long likes;
        private long dislikes;
        private long watchlist;
        private long views;
        private long bookings;
        private long recent;

        private double popularity() {
            return likes * 3.0
                    + watchlist * 2.0
                    + views
                    + bookings * 4.0
                    + recent * 2.0;
        }

        private long recent() {
            return recent;
        }
    }
}
