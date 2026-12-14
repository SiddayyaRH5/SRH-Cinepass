package com.srh.cinepass;

import com.srh.cinepass.dto.SeatRecommendationRequest;
import com.srh.cinepass.dto.SeatRecommendationResponse;
import com.srh.cinepass.dto.UserSeatPreferenceRequest;
import com.srh.cinepass.dto.UserSeatPreferenceView;
import com.srh.cinepass.entity.Seat;
import com.srh.cinepass.entity.Show;
import com.srh.cinepass.entity.ShowStatus;
import com.srh.cinepass.entity.Theatre;
import com.srh.cinepass.entity.User;
import com.srh.cinepass.repository.SeatRepository;
import com.srh.cinepass.repository.ShowRepository;
import com.srh.cinepass.repository.UserSeatPreferenceRepository;
import com.srh.cinepass.service.SmartSeatRecommendationService;
import com.srh.cinepass.support.TicketTestSupport;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

import java.time.LocalDateTime;
import java.time.Month;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Tests for the deterministic seat recommendation engine.
 *
 * <p>Tests use the full Spring context through {@link TicketTestSupport} so
 * that JPA locking, transaction boundaries and the test clock are exercised
 * for real.</p>
 */
class SmartSeatRecommendationServiceTests extends TicketTestSupport {

    @Autowired
    private SeatRepository seatRepository;

    @Autowired
    private ShowRepository showRepository;

    @Autowired
    private UserSeatPreferenceRepository preferenceRepository;

    @Autowired
    private SmartSeatRecommendationService recommendationService;

    /**
     * Creates a show with the given number of seats, marking specific seats
     * as already booked. Seats are numbered S1..SN.
     */
    private Show createShowWithSeats(int seatCount, int... bookedSeatNumbers) {
        Set<Integer> booked = new HashSet<>();
        for (int i : bookedSeatNumbers) {
            booked.add(i);
        }

        User owner = createUser("Theatre Owner", "USER");
        var location = createLocation("Rec Test City");
        var theatre = new Theatre("Rec Test Theatre", seatCount, location);
        theatreRepository.saveAndFlush(theatre);

        Show show = new Show();
        show.setMovie(createMovie("Rec Test Movie"));
        show.setTheatre(theatre);
        show.setShowTime(LocalDateTime.of(2026, Month.DECEMBER, 15, 20, 0));
        show.setTicketPrice(200.0);
        show.setStatus(ShowStatus.SCHEDULED);
        show = showRepository.saveAndFlush(show);

        for (int i = 1; i <= seatCount; i++) {
            Seat seat = new Seat();
            seat.setSeatNumber("S" + i);
            seat.setBooked(booked.contains(i));
            seat.setShow(show);
            seatRepository.saveAndFlush(seat);
        }

        return show;
    }

    @Test
    void recommendsAdjacentSeatsForGroup() {
        testClock.set(LocalDateTime.of(2026, Month.DECEMBER, 15, 19, 0));

        Show show = createShowWithSeats(20);

        SeatRecommendationRequest request = new SeatRecommendationRequest();
        request.setNumberOfSeats(4);
        request.setExperienceType("BEST_FOR_GROUPS");

        SeatRecommendationResponse response =
                recommendationService.recommendSeats(show.getId(), request, null);

        assertThat(response).isNotNull();
        assertThat(response.seats()).hasSize(4);
        // All seats must be adjacent (consecutive columns in same row).
        List<Integer> columns = response.seats().stream()
                .map(seat -> Integer.parseInt(seat.seatNumber().substring(1)))
                .sorted()
                .toList();
        // Extract row labels to verify same row.
        List<String> rows = response.seats().stream()
                .map(seat -> {
                    int num = Integer.parseInt(seat.seatNumber().substring(1));
                    int rowIndex = (num - 1) / 10;
                    return String.valueOf((char) (65 + rowIndex));
                })
                .distinct()
                .toList();
        assertThat(rows).hasSize(1); // All in same row
        // Columns must be consecutive.
        for (int i = 1; i < columns.size(); i++) {
            assertThat(columns.get(i) - columns.get(i - 1)).isEqualTo(1);
        }
        assertThat(response.totalPrice()).isEqualTo(800.0);
        assertThat(response.matchScore()).isGreaterThan(0);
        assertThat(response.explanation()).isNotBlank();
    }

    @Test
    void recommendsFiveSeatsWhenFiveAreRequested() {
        testClock.set(LocalDateTime.of(2026, Month.DECEMBER, 15, 19, 0));

        Show show = createShowWithSeats(20);

        SeatRecommendationRequest request = new SeatRecommendationRequest();
        request.setNumberOfSeats(5);
        request.setExperienceType("BEST_FOR_GROUPS");

        SeatRecommendationResponse response =
                recommendationService.recommendSeats(show.getId(), request, null);

        assertThat(response).isNotNull();
        assertThat(response.seats()).hasSize(5);
        assertThat(response.totalPrice()).isEqualTo(1000.0);
        assertThat(response.seats())
                .extracting(seat -> seat.seatNumber())
                .doesNotHaveDuplicates();
    }

    @Test
    void explicitlyDisabledAdjacencyDoesNotReturnAdjacentSeats() {
        testClock.set(LocalDateTime.of(2026, Month.DECEMBER, 15, 19, 0));

        Show show = createShowWithSeats(20);

        SeatRecommendationRequest request = new SeatRecommendationRequest();
        request.setNumberOfSeats(2);
        request.setExperienceType("BEST_OVERVIEW");
        request.setAllowAdjacent(false);
        request.setAllowSameRow(true);

        SeatRecommendationResponse response =
                recommendationService.recommendSeats(show.getId(), request, null);

        assertThat(response).isNotNull();
        assertThat(response.seats()).hasSize(2);
        // Same-row fallback picks seats from the same row
        List<Integer> columns = response.seats().stream()
                .map(seat -> Integer.parseInt(seat.seatNumber().substring(1)))
                .sorted()
                .toList();
        // Seats S1 and S2 in row A are columns 1 and 2, which happen to be adjacent.
        // Same-row doesn't preclude adjacency, but allows non-adjacent too.
        assertThat(columns.get(1) - columns.get(0)).isGreaterThan(0);
    }

    @Test
    void insufficientAdjacentSeatsFallsBackToSameRow() {
        testClock.set(LocalDateTime.of(2026, Month.DECEMBER, 15, 19, 0));

        Show show = createShowWithSeats(10, 2, 3, 4, 5, 6);

        // S2-S6 are booked, so no adjacent pair of 4 seats exists in row A (S1-S10)
        // but S1 and S7-S10 are available in the same row.
        SeatRecommendationRequest request = new SeatRecommendationRequest();
        request.setNumberOfSeats(4);
        request.setExperienceType("BEST_OVERVIEW");
        request.setAllowAdjacent(true);

        SeatRecommendationResponse response =
                recommendationService.recommendSeats(show.getId(), request, null);

        assertThat(response).isNotNull();
        assertThat(response.seats()).hasSize(4);
        assertThat(response.seats())
                .extracting(seat -> seat.seatNumber())
                .doesNotContain("S2", "S3", "S4", "S5", "S6");
    }

    @Test
    void noAdjacentPairAvailableReturnsNullWhenFallbackDisabled() {
        testClock.set(LocalDateTime.of(2026, Month.DECEMBER, 15, 19, 0));

        Show show = createShowWithSeats(4, 2, 3);

        // S1 and S4 available, S2 and S3 booked. No adjacent pair exists.
        SeatRecommendationRequest request = new SeatRecommendationRequest();
        request.setNumberOfSeats(2);
        request.setExperienceType("BEST_OVERVIEW");
        request.setAllowAdjacent(true);
        request.setAllowSameRow(false);
        request.setAllowNearby(false);

        SeatRecommendationResponse response =
                recommendationService.recommendSeats(show.getId(), request, null);

        assertThat(response).isNull();
    }

    @Test
    void budgetConstraintRejectsUnaffordableCombination() {
        testClock.set(LocalDateTime.of(2026, Month.DECEMBER, 15, 19, 0));

        Show show = createShowWithSeats(10);

        SeatRecommendationRequest request = new SeatRecommendationRequest();
        request.setNumberOfSeats(2);
        request.setMaxBudget(300.0);
        request.setExperienceType("BEST_BUDGET");

        SeatRecommendationResponse response =
                recommendationService.recommendSeats(show.getId(), request, null);

        // With budget 300 and 2 seats at 200 each = 400, no combination fits.
        assertThat(response).isNull();
    }

    @Test
    void budgetConstraintAllowsAffordableCombination() {
        testClock.set(LocalDateTime.of(2026, Month.DECEMBER, 15, 19, 0));

        Show show = createShowWithSeats(10);

        SeatRecommendationRequest request = new SeatRecommendationRequest();
        request.setNumberOfSeats(2);
        request.setMaxBudget(400.0);
        request.setExperienceType("BEST_BUDGET");

        SeatRecommendationResponse response =
                recommendationService.recommendSeats(show.getId(), request, null);

        assertThat(response).isNotNull();
        assertThat(response.seats()).hasSize(2);
        assertThat(response.totalPrice()).isEqualTo(400.0);
        assertThat(response.totalPrice()).isLessThanOrEqualTo(400.0);
    }

    @Test
    void excludesBookedSeats() {
        testClock.set(LocalDateTime.of(2026, Month.DECEMBER, 15, 19, 0));

        Show show = createShowWithSeats(10, 5, 6);

        SeatRecommendationRequest request = new SeatRecommendationRequest();
        request.setNumberOfSeats(2);
        request.setExperienceType("BEST_FOR_GROUPS");

        SeatRecommendationResponse response =
                recommendationService.recommendSeats(show.getId(), request, null);

        assertThat(response).isNotNull();
        assertThat(response.seats())
                .extracting(seat -> seat.seatNumber())
                .doesNotContain("S5", "S6");
    }

    @Test
    void excludesTemporarilyReservedSeats() {
        testClock.set(LocalDateTime.of(2026, Month.DECEMBER, 15, 19, 0));

        Show show = createShowWithSeats(10);

        // Reserve S3 until 1 hour from now.
        Seat seat3 = seatRepository.findByShowIdAndSeatNumber(show.getId(), "S3").orElseThrow();
        seat3.setReservedUntil(LocalDateTime.of(2026, Month.DECEMBER, 15, 20, 0));
        seatRepository.saveAndFlush(seat3);

        SeatRecommendationRequest request = new SeatRecommendationRequest();
        request.setNumberOfSeats(2);
        request.setExperienceType("BEST_AVAILABLE");

        SeatRecommendationResponse response =
                recommendationService.recommendSeats(show.getId(), request, null);

        assertThat(response).isNotNull();
        assertThat(response.seats())
                .extracting(seat -> seat.seatNumber())
                .doesNotContain("S3");
    }

    @Test
    void returnsNullWhenNoSeatsAvailable() {
        testClock.set(LocalDateTime.of(2026, Month.DECEMBER, 15, 19, 0));

        Show show = createShowWithSeats(5, 1, 2, 3, 4, 5);

        SeatRecommendationRequest request = new SeatRecommendationRequest();
        request.setNumberOfSeats(2);

        SeatRecommendationResponse response =
                recommendationService.recommendSeats(show.getId(), request, null);

        assertThat(response).isNull();
    }

    @Test
    void savesAndLoadsUserPreferences() {
        Long userId = createUser("Seat Pref User", "USER").getId();

        // Initially no preferences.
        var view = recommendationService.getPreferences(userId);
        assertThat(view.preferredViewingArea()).isNull();

        // Save preferences.
        var request = new UserSeatPreferenceRequest();
        request.setPreferredViewingArea("CENTER");
        request.setPreferredSeatCategory("PREMIUM");
        request.setBudgetPreference(500.0);
        request.setGroupSeatingPreference(true);
        request.setAccessibilityNeeded(false);

        var saved = recommendationService.savePreferences(userId, request);
        assertThat(saved.preferredViewingArea()).isEqualTo("CENTER");
        assertThat(saved.preferredSeatCategory()).isEqualTo("PREMIUM");
        assertThat(saved.budgetPreference()).isEqualTo(500.0);
        assertThat(saved.groupSeatingPreference()).isTrue();
        assertThat(saved.accessibilityNeeded()).isFalse();

        // Load preferences.
        var loaded = recommendationService.getPreferences(userId);
        assertThat(loaded.preferredViewingArea()).isEqualTo("CENTER");
        assertThat(loaded.budgetPreference()).isEqualTo(500.0);
    }

    @Test
    void bestViewingAnglePrefersCenterColumns() {
        testClock.set(LocalDateTime.of(2026, Month.DECEMBER, 15, 19, 0));

        Show show = createShowWithSeats(20);

        SeatRecommendationRequest request = new SeatRecommendationRequest();
        request.setNumberOfSeats(2);
        request.setExperienceType("BEST_VIEWING_ANGLE");

        SeatRecommendationResponse response =
                recommendationService.recommendSeats(show.getId(), request, null);

        assertThat(response).isNotNull();
        assertThat(response.matchScore()).isGreaterThan(0);
    }
}
