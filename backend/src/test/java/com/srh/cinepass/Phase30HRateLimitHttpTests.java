package com.srh.cinepass;

import com.srh.cinepass.entity.Movie;
import com.srh.cinepass.entity.User;
import com.srh.cinepass.service.ActionRateLimiter;
import com.srh.cinepass.support.TicketTestSupport;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders;
import org.springframework.test.web.servlet.result.MockMvcResultMatchers;

import static org.assertj.core.api.Assertions.assertThat;

/** HTTP-level 429 enforcement with small test limits. */
@TestPropertySource(properties = {
        "app.rate-limit.login-per-minute=2",
        "app.rate-limit.cancellation-per-minute=2",
        "app.rate-limit.review-per-minute=2",
        "app.rate-limit.window-seconds=60"
})
class Phase30HRateLimitHttpTests extends TicketTestSupport {

    @Autowired private ActionRateLimiter limiter;

    @Test
    void loginEndpointReturns429WithoutLeakingDetails() throws Exception {
        String body = "{\"email\":\"nobody@example.test\",\"password\":\"wrong\"}";
        for (int i = 0; i < 2; i++) {
            mockMvc.perform(MockMvcRequestBuilders.post("/api/auth/login")
                            .contentType(MediaType.APPLICATION_JSON).content(body))
                    .andExpect(MockMvcResultMatchers.status().isUnauthorized());
        }
        mockMvc.perform(MockMvcRequestBuilders.post("/api/auth/login")
                        .contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(MockMvcResultMatchers.status().isTooManyRequests())
                .andExpect(MockMvcResultMatchers.jsonPath("$.message")
                        .value("Too many attempts. Please try again shortly."));
    }

    @Test
    void cancellationEndpointIsLimitedPerUser() throws Exception {
        User customer = createUser("Rate Customer", "USER");
        String body = "{\"ticketIds\":[999999]}";

        for (int i = 0; i < 2; i++) {
            mockMvc.perform(MockMvcRequestBuilders.post("/api/bookings/999999/cancel")
                            .header("Authorization", bearer(customer))
                            .header("Idempotency-Key", "rate-key-" + i)
                            .contentType(MediaType.APPLICATION_JSON).content(body))
                    .andExpect(MockMvcResultMatchers.status().isBadRequest());
        }
        mockMvc.perform(MockMvcRequestBuilders.post("/api/bookings/999999/cancel")
                        .header("Authorization", bearer(customer))
                        .header("Idempotency-Key", "rate-key-3")
                        .contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(MockMvcResultMatchers.status().isTooManyRequests());
        assertThat(limiter).isNotNull();
    }

    @Test
    void reviewActionsReturn429WithoutLimitingPublicReads() throws Exception {
        User customer = createUser("Review Rate Customer", "USER");
        Movie firstMovie = createMovie("First Rate Movie");
        Movie secondMovie = createMovie("Second Rate Movie");
        Movie thirdMovie = createMovie("Third Rate Movie");
        String body = """
                {"overallRating":4,"reviewText":"Good film.","spoiler":false,"verifiedAttendance":false}
                """;

        for (Movie movie : new Movie[] { firstMovie, secondMovie }) {
            mockMvc.perform(MockMvcRequestBuilders.post(
                            "/api/reviews/movies/{movieId}", movie.getId())
                            .header("Authorization", bearer(customer))
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(body))
                    .andExpect(MockMvcResultMatchers.status().isCreated());
        }

        mockMvc.perform(MockMvcRequestBuilders.post(
                        "/api/reviews/movies/{movieId}", thirdMovie.getId())
                        .header("Authorization", bearer(customer))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body))
                .andExpect(MockMvcResultMatchers.status().isTooManyRequests())
                .andExpect(MockMvcResultMatchers.jsonPath("$.message")
                        .value("Too many review actions. Please try again shortly."));

        mockMvc.perform(MockMvcRequestBuilders.get(
                        "/api/reviews/movies/{movieId}/summary", thirdMovie.getId()))
                .andExpect(MockMvcResultMatchers.status().isOk());

        mockMvc.perform(MockMvcRequestBuilders.get(
                        "/api/reviews/movies/{movieId}", thirdMovie.getId()))
                .andExpect(MockMvcResultMatchers.status().isOk());
    }
}
