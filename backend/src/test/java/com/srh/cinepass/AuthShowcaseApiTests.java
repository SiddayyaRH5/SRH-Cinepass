package com.srh.cinepass;

import com.srh.cinepass.dto.AuthShowcaseMovie;
import com.srh.cinepass.dto.AuthShowcaseView;
import com.srh.cinepass.service.AuthShowcaseService;
import com.srh.cinepass.support.TicketTestSupport;

import org.junit.jupiter.api.Test;

import org.springframework.test.context.bean.override.mockito.MockitoBean;

import java.time.LocalDate;
import java.util.List;

import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Contract of the public authentication-page showcase endpoint.
 *
 * <p>The endpoint must be reachable without a token, must expose only the
 * documented presentation fields and must serve an empty list rather than an
 * error when no movie is featured. The selection logic itself is covered by
 * {@link AuthShowcaseServiceTests}.</p>
 */
class AuthShowcaseApiTests extends TicketTestSupport {

    @MockitoBean
    private AuthShowcaseService showcaseService;

    @Test
    void featuredShowcaseIsPublicAndExposesOnlySafeFields() throws Exception {

        when(showcaseService.getShowcase()).thenReturn(
                new AuthShowcaseView(List.of(
                        new AuthShowcaseMovie(
                                42L,
                                "Public Showcase Movie",
                                "https://image.tmdb.org/t/p/w1280/backdrop.jpg",
                                "https://image.tmdb.org/t/p/w500/poster.jpg",
                                List.of("Action", "Thriller"),
                                LocalDate.of(2026, 11, 20),
                                8.1,
                                "A masked vigilante returns to a neon-lit city "
                                        + "to settle an old score."))));

        mockMvc.perform(get("/api/showcase/featured"))
                .andExpect(status().isOk())
                .andExpect(header().string("Cache-Control",
                        org.hamcrest.Matchers.containsString("public")))
                .andExpect(jsonPath("$.movies.length()").value(1))
                .andExpect(jsonPath("$.movies[0].id").value(42))
                .andExpect(jsonPath("$.movies[0].title").value("Public Showcase Movie"))
                .andExpect(jsonPath("$.movies[0].backdropUrl")
                        .value("https://image.tmdb.org/t/p/w1280/backdrop.jpg"))
                .andExpect(jsonPath("$.movies[0].posterUrl")
                        .value("https://image.tmdb.org/t/p/w500/poster.jpg"))
                .andExpect(jsonPath("$.movies[0].genres[0]").value("Action"))
                .andExpect(jsonPath("$.movies[0].genres[1]").value("Thriller"))
                .andExpect(jsonPath("$.movies[0].releaseDate").value("2026-11-20"))
                .andExpect(jsonPath("$.movies[0].rating").value(8.1))
                .andExpect(jsonPath("$.movies[0].overview").isNotEmpty())
                // Internal signals and credentials must never leak.
                .andExpect(jsonPath("$.movies[0].tmdbId").doesNotExist())
                .andExpect(jsonPath("$.movies[0].popularity").doesNotExist())
                .andExpect(jsonPath("$.movies[0].voteCount").doesNotExist())
                .andExpect(jsonPath("$.movies[0].score").doesNotExist())
                .andExpect(jsonPath("$.source").doesNotExist())
                .andExpect(jsonPath("$.accessToken").doesNotExist());
    }

    @Test
    void aMovieWithoutABackdropIsStillServed() throws Exception {

        when(showcaseService.getShowcase()).thenReturn(
                new AuthShowcaseView(List.of(
                        new AuthShowcaseMovie(
                                43L,
                                "Poster Only",
                                null,
                                "https://image.tmdb.org/t/p/w500/only-poster.jpg",
                                List.of("Drama"),
                                LocalDate.of(2026, 10, 1),
                                7.2,
                                "A quiet drama."))));

        mockMvc.perform(get("/api/showcase/featured"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.movies.length()").value(1))
                .andExpect(jsonPath("$.movies[0].title").value("Poster Only"))
                .andExpect(jsonPath("$.movies[0].backdropUrl").doesNotExist())
                .andExpect(jsonPath("$.movies[0].posterUrl")
                        .value("https://image.tmdb.org/t/p/w500/only-poster.jpg"));
    }

    @Test
    void anEmptyShowcaseReturnsAnEmptyListNotAnError() throws Exception {

        when(showcaseService.getShowcase())
                .thenReturn(new AuthShowcaseView(List.of()));

        mockMvc.perform(get("/api/showcase/featured"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.movies.length()").value(0));
    }
}
