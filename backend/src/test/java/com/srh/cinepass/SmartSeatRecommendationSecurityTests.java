package com.srh.cinepass;

import com.srh.cinepass.entity.Seat;
import com.srh.cinepass.entity.Show;
import com.srh.cinepass.entity.User;
import com.srh.cinepass.repository.SeatRepository;
import com.srh.cinepass.support.TicketTestSupport;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;

import java.time.LocalDateTime;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;
import static org.hamcrest.Matchers.nullValue;

/** Ensures only the explicitly public seat route is available anonymously. */
class SmartSeatRecommendationSecurityTests extends TicketTestSupport {

    @Autowired
    private SeatRepository seatRepository;

    @Test
    void anonymousCallerMayReadAdvisoryRecommendationsButNotPreferences() throws Exception {
        Show show = createShow(createMovie("Seat Security Movie"),
                LocalDateTime.of(2026, 12, 20, 20, 0));
        Seat seat1 = new Seat();
        seat1.setShow(show);
        seat1.setSeatNumber("S1");
        seat1.setBooked(false);
        seatRepository.saveAndFlush(seat1);
        Seat seat2 = new Seat();
        seat2.setShow(show);
        seat2.setSeatNumber("S2");
        seat2.setBooked(false);
        seatRepository.saveAndFlush(seat2);

        mockMvc.perform(get("/api/seats/{showId}/recommendations", show.getId()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.seats").isArray())
                .andExpect(jsonPath("$.seats.length()").value(2));

        mockMvc.perform(get("/api/seats/preferences"))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void preferenceReadAndWriteAreScopedToAuthenticatedSubject() throws Exception {
        User firstUser = createUser("First Seat User", "USER");
        User secondUser = createUser("Second Seat User", "USER");

        mockMvc.perform(put("/api/seats/preferences")
                        .header("Authorization", bearer(firstUser))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"preferredViewingArea\":\"CENTER\",\"budgetPreference\":750}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.preferredViewingArea").value("CENTER"));

        mockMvc.perform(get("/api/seats/preferences")
                        .header("Authorization", bearer(secondUser)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.preferredViewingArea").value(nullValue()));
    }

    @Test
    void postRecommendationsIsNotExposed() throws Exception {
        Show show = createShow(createMovie("Seat Security POST Movie"),
                LocalDateTime.of(2026, 12, 20, 20, 0));
        Seat seat = new Seat();
        seat.setShow(show);
        seat.setSeatNumber("S1");
        seat.setBooked(false);
        seatRepository.saveAndFlush(seat);

        // POST /api/seats/{showId}/recommendations is not in any permitAll rule,
        // so denyAll() requires authentication (401) before method-not-allowed.
        mockMvc.perform(post("/api/seats/{showId}/recommendations", show.getId())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"numberOfSeats\":2}"))
                .andExpect(status().isUnauthorized());
    }
}
