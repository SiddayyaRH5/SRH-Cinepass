package com.srh.cinepass;

import com.srh.cinepass.dto.MovieVibeDtos.VibeSummary;
import com.srh.cinepass.entity.Movie;
import com.srh.cinepass.service.MovieVibeService;
import com.srh.cinepass.support.TicketTestSupport;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

class MovieVibeServiceTests extends TicketTestSupport {
    @Autowired private MovieVibeService vibeService;

    @Test
    void emptyMovieStartsWithFourZeroedVerdictsAndNoPersonalVote() {
        Movie movie = createMovie("CinePass Vibe Empty Movie");
        VibeSummary summary = vibeService.summary(movie.getId(), null);
        assertThat(summary.movieId()).isEqualTo(movie.getId());
        assertThat(summary.totalVotes()).isZero();
        assertThat(summary.myVerdict()).isNull();
        assertThat(summary.breakdown()).hasSize(4).allSatisfy(item -> {
            assertThat(item.votes()).isZero();
            assertThat(item.percentage()).isZero();
        });
    }

    @Test
    void audienceSummaryIsPublicButVotingRequiresAuthentication() throws Exception {
        Movie movie = createMovie("CinePass Vibe Security Movie");
        mockMvc.perform(get("/api/vibes/movies/" + movie.getId()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalVotes").value(0))
                .andExpect(jsonPath("$.breakdown.length()").value(4));

        mockMvc.perform(post("/api/vibes/movies/" + movie.getId())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"bookingId\":1,\"verdict\":\"GO_FOR_IT\"}"))
                .andExpect(status().isUnauthorized());
    }
}