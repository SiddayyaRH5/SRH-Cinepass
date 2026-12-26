package com.srh.cinepass.service;

import com.srh.cinepass.entity.Movie;
import com.srh.cinepass.entity.MovieStatus;
import com.srh.cinepass.entity.Theatre;
import com.srh.cinepass.repository.MovieRepository;
import com.srh.cinepass.repository.ShowRepository;
import com.srh.cinepass.repository.TheatreRepository;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class ShowGenerationServiceDiagnosticsTests {

    private static final ZoneId IST = ZoneId.of("Asia/Kolkata");
    private static final Clock FIXED_CLOCK =
            Clock.fixed(Instant.parse("2026-12-26T00:00:00Z"), IST);

    @Mock
    private ShowService showService;
    @Mock
    private ShowGenerationLeaseService leaseService;
    @Mock
    private MovieRepository movieRepository;
    @Mock
    private TheatreRepository theatreRepository;
    @Mock
    private ShowRepository showRepository;

    @Test
    void returnsNoEligibleDataWhenMoviesOrTheatresAreEmpty() {
        ShowGenerationService service = new ShowGenerationService(
                showService, leaseService, movieRepository, theatreRepository,
                showRepository, FIXED_CLOCK, 7, 30, 30, 4, 180, 30,
                "10:00,13:30,17:00,20:30");

        when(movieRepository.findEligibleForShows(any(LocalDate.class))).thenReturn(List.of());
        when(theatreRepository.findEligibleForShows()).thenReturn(List.of());

        ShowGenerationService.GenerationReport report =
                service.generateUpcomingShowsWithLeaseHeld();

        assertTrue(report.executed());
        assertEquals(0, report.created());
        assertEquals("no-eligible-data", report.reason());
        verifyNoInteractions(showService);
    }

    @Test
    void returnsNoSchedulableMoviesWhenAllEligibleMoviesArePastRetirement() {
        ShowGenerationService service = new ShowGenerationService(
                showService, leaseService, movieRepository, theatreRepository,
                showRepository, FIXED_CLOCK, 7, 30, 30, 4, 180, 30,
                "10:00,13:30,17:00,20:30");

        Movie expiredMovie = new Movie();
        expiredMovie.setId(1L);
        expiredMovie.setTitle("Old Release");
        expiredMovie.setStatus(MovieStatus.ACTIVE);
        expiredMovie.setReleaseDate(LocalDate.of(2026, 10, 1));
        expiredMovie.setIndiaTheatricalReleaseDate(LocalDate.of(2026, 10, 1));

        Theatre theatre = new Theatre();
        theatre.setId(1L);
        theatre.setName("Main Cinema");
        theatre.setTotalSeats(100);

        when(movieRepository.findEligibleForShows(any(LocalDate.class)))
                .thenReturn(List.of(expiredMovie));
        when(theatreRepository.findEligibleForShows())
                .thenReturn(List.of(theatre));

        ShowGenerationService.GenerationReport report =
                service.generateUpcomingShowsWithLeaseHeld();

        assertTrue(report.executed());
        assertEquals(0, report.created());
        assertEquals("no-schedulable-movies", report.reason());
        verifyNoInteractions(showService);
    }
}
