package com.srh.cinepass;

import com.srh.cinepass.entity.InteractionType;
import com.srh.cinepass.entity.Movie;
import com.srh.cinepass.entity.MovieInteraction;
import com.srh.cinepass.entity.MovieStatus;
import com.srh.cinepass.entity.User;
import com.srh.cinepass.support.TicketTestSupport;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.ResultActions;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.hasItem;
import static org.hamcrest.Matchers.not;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * End-to-end behaviour of the recommendation API: personalisation, isolation,
 * validation, exclusion rules and the interaction/watchlist workflow.
 */
class RecommendationApiTests extends TicketTestSupport {

    private static final String CAST_A =
            "[{\"name\":\"Actor One\",\"character\":\"Lead\",\"profilePath\":\"/one.jpg\"}]";

    private static final String CAST_B =
            "[{\"name\":\"Actor Two\",\"character\":\"Lead\",\"profilePath\":\"/two.jpg\"}]";

    @BeforeEach
    void setUp() {
        testClock.set(LocalDateTime.of(2026, 11, 20, 17, 0));
    }

    @Test
    void aNewCustomerGetsUsefulFallbackRows() throws Exception {

        createCatalogMovie("Action Starter", "Action", "Telugu", 7.4, CAST_A);
        createCatalogMovie("Comedy Starter", "Comedy", "Hindi", 8.1, CAST_B);

        User customer = createUser("New Customer", "USER");

        mockMvc.perform(get("/api/recommendations/home")
                        .header("Authorization", bearer(customer)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.personalized").value(true))
                .andExpect(jsonPath("$.hasHistory").value(false))
                .andExpect(jsonPath("$.sections.length()").value(5))
                .andExpect(jsonPath("$.sections[0].key").value("for-you"))
                .andExpect(jsonPath("$.sections[0].items.length()").value(2))
                .andExpect(jsonPath("$.sections[3].key").value("trending"))
                .andExpect(jsonPath("$.sections[3].items.length()").value(2));
    }

    @Test
    void explicitGenrePreferencesRankMatchingMoviesFirst() throws Exception {

        createCatalogMovie("Action Pick", "Action", "Telugu", 7.0, CAST_A);
        createCatalogMovie("Comedy Pick", "Comedy", "Hindi", 9.0, CAST_B);

        User customer = createUser("Genre Customer", "USER");

        mockMvc.perform(put("/api/recommendations/preferences")
                        .header("Authorization", bearer(customer))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"genres":["Action"],"languages":["Telugu"]}
                                """))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.genres[0]").value("Action"))
                .andExpect(jsonPath("$.languages[0]").value("Telugu"));

        mockMvc.perform(get("/api/recommendations/home")
                        .header("Authorization", bearer(customer)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.hasPreferences").value(true))
                .andExpect(jsonPath("$.sections[0].items[0].title").value("Action Pick"))
                .andExpect(jsonPath("$.sections[0].items[0].reason").value(
                        "Matches your favourite genre: Action"))
                .andExpect(jsonPath("$.sections[2].key").value("favourite-genres"))
                .andExpect(jsonPath("$.sections[2].items[0].title").value("Action Pick"));
    }

    @Test
    void likingAMovieRaisesSimilarMoviesAndExplainsWhy() throws Exception {

        Movie liked = createCatalogMovie("Liked Action", "Action", "Telugu", 7.2, CAST_A);
        createCatalogMovie("Other Action", "Action", "Telugu", 7.0, CAST_B);
        createCatalogMovie("Comedy Movie", "Comedy", "Hindi", 9.0, CAST_B);

        User customer = createUser("Liking Customer", "USER");

        postInteraction(customer, liked.getId(), "LIKE", true)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.liked").value(true));

        mockMvc.perform(get("/api/recommendations/home")
                        .header("Authorization", bearer(customer)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.hasHistory").value(true))
                .andExpect(jsonPath("$.sections[0].items[0].title").value("Other Action"))
                .andExpect(jsonPath("$.sections[0].items[0].reason").value(
                        "Matches your favourite genre: Action"))
                .andExpect(jsonPath("$.sections[0].items[*].title",
                        not(hasItem("Liked Action"))));
    }

    @Test
    void similarMoviesUseGenreCastAndLanguage() throws Exception {

        Movie target = createCatalogMovie(
                "Target Movie", "Action, Sci-Fi", "Telugu", 8.0, CAST_A);
        createCatalogMovie("Close Match", "Action, Sci-Fi", "Telugu", 7.5, CAST_A);
        createCatalogMovie("Different Movie", "Comedy", "Hindi", 9.5, CAST_B);

        mockMvc.perform(get("/api/recommendations/similar/" + target.getId()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(1))
                .andExpect(jsonPath("$[0].title").value("Close Match"))
                .andExpect(jsonPath("$[0].reason").value("Similar to Target Movie"))
                .andExpect(jsonPath("$[0].reasonType").value("SIMILAR"));
    }

    @Test
    void archivedAndPosterlessMoviesAreNeverRecommended() throws Exception {

        createCatalogMovie("Visible Movie", "Action", "Telugu", 8.0, CAST_A);

        Movie archived = createCatalogMovie(
                "Archived Movie", "Action", "Telugu", 9.0, CAST_A);
        archived.setStatus(MovieStatus.ARCHIVED);
        movieRepository.saveAndFlush(archived);

        Movie posterless = createCatalogMovie(
                "Posterless Movie", "Action", "Telugu", 9.5, CAST_A);
        posterless.setPosterUrl(null);
        movieRepository.saveAndFlush(posterless);

        User customer = createUser("Exclusion Customer", "USER");

        mockMvc.perform(get("/api/recommendations/home")
                        .header("Authorization", bearer(customer)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.sections[*].items[*].title",
                        not(hasItem("Archived Movie"))))
                .andExpect(jsonPath("$.sections[*].items[*].title",
                        not(hasItem("Posterless Movie"))));

        mockMvc.perform(get("/api/recommendations/similar/" + archived.getId()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(0));
    }

    @Test
    void likeIsIdempotentAndDislikeReplacesIt() throws Exception {

        Movie movie = createCatalogMovie("Reaction Movie", "Action", "Telugu", 8.0, CAST_A);
        User customer = createUser("Reaction Customer", "USER");

        postInteraction(customer, movie.getId(), "LIKE", true)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.liked").value(true));

        postInteraction(customer, movie.getId(), "LIKE", true)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.liked").value(true));

        List<MovieInteraction> likes = movieInteractionRepository
                .findByUserIdAndInteractionTypeOrderByUpdatedAtDesc(
                        customer.getId(), InteractionType.LIKE);

        assertThat(likes).hasSize(1);

        postInteraction(customer, movie.getId(), "DISLIKE", true)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.liked").value(false))
                .andExpect(jsonPath("$.disliked").value(true));

        assertThat(movieInteractionRepository
                .findByUserIdAndInteractionTypeOrderByUpdatedAtDesc(
                        customer.getId(), InteractionType.LIKE))
                .isEmpty();
    }

    @Test
    void watchlistCanBeAddedListedAndRemoved() throws Exception {

        Movie movie = createCatalogMovie("Watchlist Movie", "Action", "Telugu", 8.0, CAST_A);
        User customer = createUser("Watchlist Customer", "USER");

        postInteraction(customer, movie.getId(), "WATCHLIST", true)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.inWatchlist").value(true));

        mockMvc.perform(get("/api/recommendations/watchlist")
                        .header("Authorization", bearer(customer)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(1))
                .andExpect(jsonPath("$[0].title").value("Watchlist Movie"))
                .andExpect(jsonPath("$[0].reasonType").value("WATCHLIST"));

        postInteraction(customer, movie.getId(), "WATCHLIST", false)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.inWatchlist").value(false));

        mockMvc.perform(get("/api/recommendations/watchlist")
                        .header("Authorization", bearer(customer)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(0));
    }

    @Test
    void repeatedViewsIncrementOneRow() throws Exception {

        Movie movie = createCatalogMovie("Viewed Movie", "Action", "Telugu", 8.0, CAST_A);
        User customer = createUser("Viewing Customer", "USER");

        postInteraction(customer, movie.getId(), "VIEW", true)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.viewCount").value(1));

        postInteraction(customer, movie.getId(), "VIEW", true)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.viewCount").value(2));

        List<MovieInteraction> views = movieInteractionRepository
                .findByUserIdAndInteractionTypeOrderByUpdatedAtDesc(
                        customer.getId(), InteractionType.VIEW);

        assertThat(views).hasSize(1);
        assertThat(views.get(0).getViewCount()).isEqualTo(2);
    }

    @Test
    void interactionsAndPreferencesAreIsolatedBetweenCustomers() throws Exception {

        Movie movie = createCatalogMovie("Shared Movie", "Action", "Telugu", 8.0, CAST_A);

        User first = createUser("First Customer", "USER");
        User second = createUser("Second Customer", "USER");

        postInteraction(first, movie.getId(), "LIKE", true)
                .andExpect(status().isOk());

        mockMvc.perform(put("/api/recommendations/preferences")
                        .header("Authorization", bearer(first))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"genres":["Action"],"languages":["Telugu"]}
                                """))
                .andExpect(status().isOk());

        mockMvc.perform(get("/api/recommendations/interactions/" + movie.getId())
                        .header("Authorization", bearer(second)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.liked").value(false))
                .andExpect(jsonPath("$.disliked").value(false))
                .andExpect(jsonPath("$.inWatchlist").value(false));

        mockMvc.perform(get("/api/recommendations/preferences")
                        .header("Authorization", bearer(second)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.genres.length()").value(0))
                .andExpect(jsonPath("$.languages.length()").value(0));

        // The first customer's like removes the movie from their own row but
        // not from the second customer's row.
        mockMvc.perform(get("/api/recommendations/home")
                        .header("Authorization", bearer(first)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.sections[0].items[*].title",
                        not(hasItem("Shared Movie"))));

        mockMvc.perform(get("/api/recommendations/home")
                        .header("Authorization", bearer(second)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.sections[0].items[0].title").value("Shared Movie"));
    }

    @Test
    void interactionChangeInvalidatesTheCachedHomePayload() throws Exception {

        Movie action = createCatalogMovie(
                "Cached Action", "Action", "Telugu", 8.0, CAST_A);
        createCatalogMovie("Cached Comedy", "Comedy", "Hindi", 7.0, CAST_B);

        User customer = createUser("Cache Interaction Customer", "USER");

        mockMvc.perform(get("/api/recommendations/home")
                        .header("Authorization", bearer(customer)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.sections[0].items[*].title",
                        hasItem("Cached Action")));

        postInteraction(customer, action.getId(), "LIKE", true)
                .andExpect(status().isOk());

        mockMvc.perform(get("/api/recommendations/home")
                        .header("Authorization", bearer(customer)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.sections[0].items[*].title",
                        not(hasItem("Cached Action"))));
    }

    @Test
    void preferenceChangeInvalidatesTheCachedHomePayload() throws Exception {

        createCatalogMovie("Preference Action", "Action", "Telugu", 8.0, CAST_A);
        createCatalogMovie("Preference Comedy", "Comedy", "Hindi", 7.0, CAST_B);

        User customer = createUser("Cache Preference Customer", "USER");

        mockMvc.perform(get("/api/recommendations/home")
                        .header("Authorization", bearer(customer)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.hasPreferences").value(false));

        mockMvc.perform(put("/api/recommendations/preferences")
                        .header("Authorization", bearer(customer))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"genres":["Action"],"languages":["Telugu"]}
                                """))
                .andExpect(status().isOk());

        mockMvc.perform(get("/api/recommendations/home")
                        .header("Authorization", bearer(customer)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.hasPreferences").value(true))
                .andExpect(jsonPath("$.sections[2].items[0].title")
                        .value("Preference Action"));
    }

    @Test
    void confirmedBookingHistoryUnlocksBecauseYouWatched() throws Exception {

        Movie bookedMovie = createCatalogMovie(
                "Booked Action", "Action", "Telugu", 8.2, CAST_A);
        createCatalogMovie("Similar Action", "Action", "Telugu", 7.4, CAST_B);

        User customer = createUser("Booking Customer", "USER");
        var show = createShow(bookedMovie, LocalDateTime.now(testClock).plusDays(1));
        createConfirmedBooking(customer, show);

        mockMvc.perform(get("/api/recommendations/home")
                        .header("Authorization", bearer(customer)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.hasHistory").value(true))
                .andExpect(jsonPath("$.sections[1].key").value("because-you-watched"))
                .andExpect(jsonPath("$.sections[1].items[0].title").value("Similar Action"))
                .andExpect(jsonPath("$.sections[1].items[0].reason").value(
                        "Because you watched Booked Action"));
    }

    @Test
    void becauseYouWatchedDoesNotFabricateUnrelatedMovies() throws Exception {

        Movie watched = createCatalogMovie(
                "Watched Drama", "Drama", "English", 8.0, CAST_A);
        createCatalogMovie(
                "Unrelated Comedy", "Comedy", "Hindi", 7.0, CAST_B);

        User customer = createUser("No Similarity Customer", "USER");

        postInteraction(customer, watched.getId(), "VIEW", true)
                .andExpect(status().isOk());

        mockMvc.perform(get("/api/recommendations/home")
                        .header("Authorization", bearer(customer)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.sections[1].key").value("because-you-watched"))
                .andExpect(jsonPath("$.sections[1].items.length()").value(0));
    }

    @Test
    void forYouFallbackNeverReturnsADislikedMovie() throws Exception {

        Movie disliked = createCatalogMovie(
                "Only Disliked", "Action", "Telugu", 8.0, CAST_A);
        User customer = createUser("Dislike Only Customer", "USER");

        postInteraction(customer, disliked.getId(), "DISLIKE", true)
                .andExpect(status().isOk());

        mockMvc.perform(get("/api/recommendations/for-you")
                        .header("Authorization", bearer(customer)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[*].title",
                        not(hasItem("Only Disliked"))));
    }

    @Test
    void bookingHistoryDoesNotFabricateAnExplanationForAnUnrelatedMovie() throws Exception {

        Movie booked = createCatalogMovie(
                "Booked Action", "Action", "Telugu", 8.2, CAST_A);
        createCatalogMovie(
                "Unrelated Comedy", "Comedy", "Hindi", 7.0, CAST_B);

        User customer = createUser("Booking Explanation Customer", "USER");
        var show = createShow(booked, LocalDateTime.now(testClock).plusDays(1));
        createConfirmedBooking(customer, show);

        mockMvc.perform(get("/api/recommendations/home")
                        .header("Authorization", bearer(customer)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.sections[0].items[*].reason",
                        not(hasItem("Recommended based on your booking history"))))
                .andExpect(jsonPath("$.sections[0].items[*].reasonType",
                        not(hasItem("BOOKING"))));
    }

    @Test
    void invalidInteractionRequestsAreRejected() throws Exception {

        Movie archived = createCatalogMovie("Archived Target", "Action", "Telugu", 8.0, CAST_A);
        archived.setStatus(MovieStatus.ARCHIVED);
        movieRepository.saveAndFlush(archived);

        User customer = createUser("Validation Customer", "USER");

        mockMvc.perform(post("/api/recommendations/interactions")
                        .header("Authorization", bearer(customer))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"type":"LIKE"}
                                """))
                .andExpect(status().isBadRequest());

        mockMvc.perform(post("/api/recommendations/interactions")
                        .header("Authorization", bearer(customer))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"movieId":1,"type":"SUPERLIKE"}
                                """))
                .andExpect(status().isBadRequest());

        postInteraction(customer, archived.getId(), "LIKE", true)
                .andExpect(status().isBadRequest());
    }

    @Test
    void privateRecommendationEndpointsRequireAuthentication() throws Exception {

        mockMvc.perform(get("/api/recommendations/preferences"))
                .andExpect(status().isUnauthorized());

        mockMvc.perform(get("/api/recommendations/watchlist"))
                .andExpect(status().isUnauthorized());

        mockMvc.perform(post("/api/recommendations/interactions")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"movieId":1,"type":"LIKE"}
                                """))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void limitsAreClampedPerSection() throws Exception {

        createCatalogMovie("One", "Action", "Telugu", 8.0, CAST_A);
        createCatalogMovie("Two", "Comedy", "Hindi", 7.5, CAST_B);
        createCatalogMovie("Three", "Drama", "English", 7.2, CAST_A);

        User customer = createUser("Limit Customer", "USER");

        mockMvc.perform(get("/api/recommendations/home?limit=1")
                        .header("Authorization", bearer(customer)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.sections[0].items.length()").value(1))
                .andExpect(jsonPath("$.sections[3].items.length()").value(1));
    }

    @Test
    void emptyCatalogueReturnsEmptySections() throws Exception {

        User customer = createUser("Empty Customer", "USER");

        mockMvc.perform(get("/api/recommendations/home")
                        .header("Authorization", bearer(customer)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.sections.length()").value(5))
                .andExpect(jsonPath("$.sections[*].items.length()",
                        org.hamcrest.Matchers.everyItem(org.hamcrest.Matchers.is(0))));
    }

    @Test
    void preferencesRejectUnknownGenresAndCanBeCleared() throws Exception {

        createCatalogMovie("Action Movie", "Action", "Telugu", 8.0, CAST_A);
        User customer = createUser("Preference Customer", "USER");

        mockMvc.perform(put("/api/recommendations/preferences")
                        .header("Authorization", bearer(customer))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"genres":["Not A Real Genre"]}
                                """))
                .andExpect(status().isBadRequest());

        mockMvc.perform(put("/api/recommendations/preferences")
                        .header("Authorization", bearer(customer))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"genres":[],"languages":[]}
                                """))
                .andExpect(status().isOk());

        mockMvc.perform(get("/api/recommendations/preferences")
                        .header("Authorization", bearer(customer)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.genres.length()").value(0))
                .andExpect(jsonPath("$.languages.length()").value(0));
    }

    @Test
    void publicRowsAreAvailableWithoutSignInButPrivateRowsAreNot() throws Exception {

        createCatalogMovie("Public Movie", "Action", "Telugu", 8.0, CAST_A);

        mockMvc.perform(get("/api/recommendations/home"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.personalized").value(false))
                .andExpect(jsonPath("$.sections[0].items.length()").value(0))
                .andExpect(jsonPath("$.sections[3].items.length()").value(1));

        mockMvc.perform(get("/api/recommendations/trending"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].title").value("Public Movie"));

        mockMvc.perform(get("/api/recommendations/genres"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.genres[0].name").value("Action"));
    }

    @Test
    void dislikingAMovieRemovesItFromPersonalisedRowsAndSimilarMovies() throws Exception {

        Movie disliked = createCatalogMovie(
                "Disliked Action", "Action", "Telugu", 8.0, CAST_A);
        Movie target = createCatalogMovie(
                "Other Action", "Action", "Telugu", 7.5, CAST_B);
        createCatalogMovie("Comedy Movie", "Comedy", "Hindi", 7.0, CAST_B);

        User customer = createUser("Disliking Customer", "USER");

        postInteraction(customer, disliked.getId(), "DISLIKE", true)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.disliked").value(true));

        mockMvc.perform(get("/api/recommendations/home")
                        .header("Authorization", bearer(customer)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.sections[*].items[*].title",
                        not(hasItem("Disliked Action"))));

        mockMvc.perform(get("/api/recommendations/similar/" + target.getId())
                        .header("Authorization", bearer(customer)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[*].title",
                        not(hasItem("Disliked Action"))));
    }

    @Test
    void watchlistMoviesAreNotRepeatedInRecommendedForYou() throws Exception {

        Movie saved = createCatalogMovie(
                "Saved Movie", "Action", "Telugu", 8.0, CAST_A);
        createCatalogMovie("Other Movie", "Comedy", "Hindi", 7.0, CAST_B);

        User customer = createUser("Saving Customer", "USER");

        postInteraction(customer, saved.getId(), "WATCHLIST", true)
                .andExpect(status().isOk());

        mockMvc.perform(get("/api/recommendations/home")
                        .header("Authorization", bearer(customer)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.sections[0].items[*].title",
                        not(hasItem("Saved Movie"))));

        mockMvc.perform(get("/api/recommendations/watchlist")
                        .header("Authorization", bearer(customer)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].title").value("Saved Movie"));
    }

    @Test
    void preferenceSelectionsAreLimitedAndValidated() throws Exception {

        String[] genres = {
                "Action", "Comedy", "Drama", "Horror", "Thriller", "Romance",
                "Sci-Fi", "Fantasy", "Animation", "Crime", "Adventure"
        };

        createCatalogMovie(
                "Many Genres",
                String.join(",", genres),
                "Telugu",
                8.0,
                CAST_A);

        User customer = createUser("Limit Preference Customer", "USER");

        String tooMany = "{\"genres\":[\""
                + String.join("\",\"", genres)
                + "\"]}";

        mockMvc.perform(put("/api/recommendations/preferences")
                        .header("Authorization", bearer(customer))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(tooMany))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value(
                        "Select at most 10 genres"));
    }

    private Movie createCatalogMovie(
            String title,
            String genre,
            String language,
            double rating,
            String castJson) {

        Movie movie = createMovie(title);
        movie.setGenre(genre);
        movie.setLanguage(language);
        movie.setRating(rating);
        movie.setCastJson(castJson);
        movie.setReleaseDate(LocalDate.now(testClock).minusDays(5));
        return movieRepository.saveAndFlush(movie);
    }

    private ResultActions postInteraction(
            User user,
            Long movieId,
            String type,
            boolean active) throws Exception {

        String body = "{\"movieId\":" + movieId
                + ",\"type\":\"" + type
                + "\",\"active\":" + active + "}";

        return mockMvc.perform(post("/api/recommendations/interactions")
                .header("Authorization", bearer(user))
                .contentType(MediaType.APPLICATION_JSON)
                .content(body));
    }
}
