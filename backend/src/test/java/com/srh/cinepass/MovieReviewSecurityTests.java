package com.srh.cinepass;

import com.srh.cinepass.entity.Movie;
import com.srh.cinepass.entity.MovieSource;
import com.srh.cinepass.entity.MovieStatus;
import com.srh.cinepass.entity.User;
import com.srh.cinepass.support.TicketTestSupport;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class MovieReviewSecurityTests extends TicketTestSupport {

    @Test
    void publicReviewEndpointsAllowAnonymousReads() throws Exception {
        Movie movie = createMovie("Review Public Movie");

        mockMvc.perform(get("/api/reviews/movies/" + movie.getId() + "/summary"))
                .andExpect(status().isOk());

        mockMvc.perform(get("/api/reviews/movies/" + movie.getId())
                        .param("page", "0")
                        .param("size", "10"))
                .andExpect(status().isOk());
    }

    @Test
    void privateReviewEndpointsRequireAuthentication() throws Exception {
        Movie movie = createMovie("Review Private Movie");

        mockMvc.perform(get("/api/reviews/movies/" + movie.getId() + "/mine"))
                .andExpect(status().isUnauthorized());

        mockMvc.perform(get("/api/reviews/eligibility/movies/" + movie.getId()))
                .andExpect(status().isUnauthorized());

        mockMvc.perform(get("/api/reviews/mine"))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void privateReviewEndpointsAllowAuthenticatedUser() throws Exception {
        User user = createUser("Review User", "USER");
        Movie movie = createMovie("Review Auth Movie");

        mockMvc.perform(get("/api/reviews/movies/" + movie.getId() + "/mine")
                        .header("Authorization", bearer(user)))
                .andExpect(status().isNoContent());

        mockMvc.perform(get("/api/reviews/eligibility/movies/" + movie.getId())
                        .header("Authorization", bearer(user)))
                .andExpect(status().isOk());
    }

    @Test
    void invalidTokenDoesNotBreakPublicReviewRead() throws Exception {
        Movie movie = createMovie("Review Invalid Token Movie");

        mockMvc.perform(get("/api/reviews/movies/" + movie.getId() + "/summary")
                        .header("Authorization", "Bearer not-a-valid-token"))
                .andExpect(status().isOk());

        mockMvc.perform(get("/api/reviews/movies/" + movie.getId())
                        .header("Authorization", "Bearer not-a-valid-token"))
                .andExpect(status().isOk());
    }
}
