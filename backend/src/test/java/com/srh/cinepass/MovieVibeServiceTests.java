package com.srh.cinepass;

import com.srh.cinepass.dto.MovieVibeDtos.VibeSummary;
import com.srh.cinepass.entity.*;
import com.srh.cinepass.service.MovieVibeService;
import com.srh.cinepass.support.TicketTestSupport;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

import java.time.LocalDateTime;

class MovieVibeServiceTests extends TicketTestSupport {
    private static final LocalDateTime NOW = LocalDateTime.of(2026, 12, 1, 18, 0);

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

    @Test
    void invalidVerdictAndMissingBookingAreRejectedByRequestValidation() throws Exception {
        User customer = createUser("Vibe Invalid Request Customer", "USER");
        Movie movie = createMovie("CinePass Vibe Invalid Request Movie");

        mockMvc.perform(post("/api/vibes/movies/{movieId}", movie.getId())
                        .header("Authorization", bearer(customer))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"bookingId\":0,\"verdict\":\"NOT_A_VERDICT\"}"))
                .andExpect(status().isBadRequest());
    }

    @Test
    void verifiedViewerCanVoteAndChangeVerdictWithoutCreatingDuplicateVotes() throws Exception {
        testClock.set(NOW);
        User customer = createUser("Vibe Verified Customer", "USER");
        User staff = createUser("Vibe Admission Staff", "STAFF");
        Movie movie = createMovie("CinePass Vibe Verified Movie");
        Show show = createShow(movie, NOW.minusMinutes(90));
        Booking booking = createConfirmedBooking(customer, show);
        Ticket ticket = issueTicket(booking);
        saveAdmission(booking, ticket, show, staff, "S1");
        testClock.set(NOW.plusMinutes(31));

        mockMvc.perform(post("/api/vibes/movies/{movieId}", movie.getId())
                        .header("Authorization", bearer(customer))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"bookingId\":" + booking.getId() + ",\"verdict\":\"GO_FOR_IT\",\"reviewText\":\"Worth watching.\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalVotes").value(1))
                .andExpect(jsonPath("$.myVerdict").value("GO_FOR_IT"));

        mockMvc.perform(post("/api/vibes/movies/{movieId}", movie.getId())
                        .header("Authorization", bearer(customer))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"bookingId\":" + booking.getId() + ",\"verdict\":\"PERFECTION\",\"reviewText\":\"A memorable film.\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalVotes").value(1))
                .andExpect(jsonPath("$.myVerdict").value("PERFECTION"))
                .andExpect(jsonPath("$.breakdown[3].votes").value(1));
        
        mockMvc.perform(get("/api/vibes/movies/mine")
                        .header("Authorization", bearer(customer)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(1))
                .andExpect(jsonPath("$[0].verdict").value("PERFECTION"))
                .andExpect(jsonPath("$[0].reviewText").value("A memorable film."));
    }

    @Test
    void eligibleViewerCanSubmitVerdictWithoutReviewTextAndItIsNotListedAsAReview() throws Exception {
        testClock.set(NOW);
        User customer = createUser("Vibe Vote Only Customer", "USER");
        User staff = createUser("Vibe Vote Only Staff", "STAFF");
        Movie movie = createMovie("CinePass Vibe Vote Only Movie");
        Show show = createShow(movie, NOW.minusMinutes(90));
        Booking booking = createConfirmedBooking(customer, show);
        Ticket ticket = issueTicket(booking);
        saveAdmission(booking, ticket, show, staff, "S1");
        testClock.set(NOW.plusMinutes(31));

        mockMvc.perform(post("/api/vibes/movies/{movieId}", movie.getId())
                        .header("Authorization", bearer(customer))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\\"bookingId\\":" + booking.getId() + ",\\"verdict\\":\\"TIMEPASS\\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalVotes").value(1))
                .andExpect(jsonPath("$.myVerdict").value("TIMEPASS"));

        mockMvc.perform(get("/api/vibes/movies/mine")
                        .header("Authorization", bearer(customer)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(0));
    }

    @Test
    void anotherCustomersBookingCannotBeUsedToCastAVibeVote() throws Exception {
        testClock.set(NOW);
        User owner = createUser("Vibe Booking Owner", "USER");
        User stranger = createUser("Vibe Booking Stranger", "USER");
        User staff = createUser("Vibe Admission Staff Two", "STAFF");
        Movie movie = createMovie("CinePass Vibe Booking Ownership Movie");
        Show show = createShow(movie, NOW.minusMinutes(90));
        Booking booking = createConfirmedBooking(owner, show);
        Ticket ticket = issueTicket(booking);
        saveAdmission(booking, ticket, show, staff, "S1");
        testClock.set(NOW.plusMinutes(31));

        mockMvc.perform(post("/api/vibes/movies/{movieId}", movie.getId())
                        .header("Authorization", bearer(stranger))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"bookingId\":" + booking.getId() + ",\"verdict\":\"SKIP\",\"reviewText\":\"Not for me.\"}"))
                .andExpect(status().isForbidden());
    }

    private void saveAdmission(Booking booking, Ticket ticket, Show show, User staff, String seat) {
        TicketAdmission admission = new TicketAdmission();
        admission.setBookingId(booking.getId());
        admission.setTicketId(ticket.getId());
        admission.setSeatNumber(seat);
        admission.setShowId(show.getId());
        admission.setAdmissionKey("vibe-admission-" + booking.getId() + "-" + seat);
        admission.setAdmittedByUserId(staff.getId());
        ticketAdmissionRepository.saveAndFlush(admission);
    }
}