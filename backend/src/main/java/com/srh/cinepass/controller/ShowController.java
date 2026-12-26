package com.srh.cinepass.controller;

import com.srh.cinepass.entity.Seat;
import com.srh.cinepass.entity.Show;
import com.srh.cinepass.entity.User;
import com.srh.cinepass.exception.TicketAccessDeniedException;
import com.srh.cinepass.service.ShowService;

import org.springframework.cache.annotation.CacheEvict;
import org.springframework.cache.annotation.Cacheable;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;

import java.time.LocalDate;
import java.util.List;

@RestController
@RequestMapping("/api/shows")
public class ShowController {

    private final ShowService showService;

    public ShowController(ShowService showService) {
        this.showService = showService;
    }

    // ============================================================
    // GET ALL SHOWS
    // PUBLIC
    // ============================================================

    @GetMapping
    @Cacheable(
            value = "showtimes",
            key = "#upcomingOnly ? 'upcoming:' + T(com.srh.cinepass.util.BusinessTime).today() : 'all'",
            unless = "#result == null || #result.isEmpty()")
    public List<Show> getAllShows(
            @RequestParam(defaultValue = "false") boolean upcomingOnly) {
        return upcomingOnly
                ? showService.getUpcomingShows()
                : showService.getAllShows();
    }

    // ============================================================
    // GET SHOW BY ID
    // PUBLIC
    // ============================================================

    @GetMapping("/{id}")
    public ResponseEntity<Show> getShowById(
            @PathVariable Long id) {

        try {
            return ResponseEntity.ok(
                    showService.getShowById(id)
            );

        } catch (RuntimeException e) {

            return ResponseEntity
                    .notFound()
                    .build();
        }
    }

    // ============================================================
    // ADD SHOW
    // ADMIN + APPROVED THEATRE OWNER
    // ============================================================

    @PostMapping
    @CacheEvict(value = "showtimes", allEntries = true)
    public ResponseEntity<?> addShow(
            @RequestBody Show show,
            Authentication authentication) {

        try {

            User user =
                    (User) authentication.getPrincipal();

            boolean isAdmin =
                    "ADMIN".equalsIgnoreCase(
                            user.getRole()
                    );

            Show savedShow =
                    showService.addShow(
                            show,
                            user.getId(),
                            isAdmin
                    );

            return ResponseEntity.ok(savedShow);

        } catch (RuntimeException e) {
            return handleShowMutationError(e);
        }
    }

    // ============================================================
    // UPDATE SHOW
    // ADMIN + APPROVED THEATRE OWNER
    // ============================================================

    @PutMapping("/{id}")
    @CacheEvict(value = "showtimes", allEntries = true)
    public ResponseEntity<?> updateShow(
            @PathVariable Long id,
            @RequestBody Show showDetails,
            Authentication authentication) {

        try {

            User user =
                    (User) authentication.getPrincipal();

            boolean isAdmin =
                    "ADMIN".equalsIgnoreCase(
                            user.getRole()
                    );

            if (showDetails.getMovie() == null ||
                    showDetails.getMovie().getId() == null) {

                throw new RuntimeException(
                        "Movie is required"
                );
            }

            Long movieId =
                    showDetails
                            .getMovie()
                            .getId();

            Long theatreId = null;

            if (showDetails.getTheatre() != null &&
                    showDetails.getTheatre().getId() != null) {

                theatreId =
                        showDetails
                                .getTheatre()
                                .getId();
            }

            Show updatedShow =
                    showService.updateShow(
                            id,
                            movieId,
                            theatreId,
                            showDetails,
                            user.getId(),
                            isAdmin
                    );

            return ResponseEntity.ok(updatedShow);

        } catch (RuntimeException e) {
            return handleShowMutationError(e);
        }
    }

    // ============================================================
    // DELETE SHOW
    // ADMIN + APPROVED THEATRE OWNER
    // ============================================================

    @DeleteMapping("/{id}")
    @CacheEvict(value = "showtimes", allEntries = true)
    public ResponseEntity<?> deleteShow(
            @PathVariable Long id,
            Authentication authentication) {

        try {

            User user =
                    (User) authentication.getPrincipal();

            boolean isAdmin =
                    "ADMIN".equalsIgnoreCase(
                            user.getRole()
                    );

            showService.deleteShow(
                    id,
                    user.getId(),
                    isAdmin
            );

            return ResponseEntity
                    .noContent()
                    .build();

        } catch (RuntimeException e) {
            return handleShowMutationError(e);
        }
    }

    // ============================================================
    // GET SHOWS BY MOVIE
    // PUBLIC
    // ============================================================

    @GetMapping("/movie/{movieId}")
    @Cacheable(value = "showtimes", key = "'movie:' + #movieId", unless = "#result == null || #result.isEmpty()")
    public List<Show> getShowsByMovie(
            @PathVariable Long movieId) {

        return showService.getShowsByMovie(movieId);
    }

    // ============================================================
    // GET SHOWS BY THEATRE
    // PUBLIC
    // ============================================================

    @GetMapping("/theatre/{theatreId}")
    @Cacheable(value = "showtimes", key = "'theatre:' + #theatreId", unless = "#result == null || #result.isEmpty()")
    public List<Show> getShowsByTheatre(
            @PathVariable Long theatreId) {

        return showService.getShowsByTheatre(
                theatreId
        );
    }

    // ============================================================
    // GET SHOWS BY DATE
    // PUBLIC
    // ============================================================

    @GetMapping("/date/{date}")
    @Cacheable(value = "showtimes", key = "'date:' + #date", unless = "#result == null || #result.isEmpty()")
    public List<Show> getShowsByDate(
            @PathVariable LocalDate date) {

        return showService.getShowsByDate(date);
    }

    // ============================================================
    // GET SHOWS BY MOVIE + DATE
    // PUBLIC
    // ============================================================

    @GetMapping("/movie/{movieId}/date/{date}")
    @Cacheable(value = "showtimes", key = "'movie-date:' + #movieId + ':' + #date", unless = "#result == null || #result.isEmpty()")
    public List<Show> getShowsByMovieAndDate(
            @PathVariable Long movieId,
            @PathVariable LocalDate date) {

        return showService.getShowsByMovieAndDate(
                movieId,
                date
        );
    }

    // ============================================================
    // GET SHOWS BY THEATRE + DATE
    // PUBLIC
    // ============================================================

    @GetMapping("/theatre/{theatreId}/date/{date}")
    @Cacheable(value = "showtimes", key = "'theatre-date:' + #theatreId + ':' + #date", unless = "#result == null || #result.isEmpty()")
    public List<Show> getShowsByTheatreAndDate(
            @PathVariable Long theatreId,
            @PathVariable LocalDate date) {

        return showService.getShowsByTheatreAndDate(
                theatreId,
                date
        );
    }

    // ============================================================
    // GET SEATS FOR SHOW
    // PUBLIC
    // ============================================================
    // NOTE: Seat availability is intentionally NOT cached — seat
    // availability must always reflect live transactional state.
    // ============================================================

    @GetMapping("/{showId}/seats")
    public List<Seat> getSeatsByShow(
            @PathVariable Long showId) {

        return showService.getSeatsByShow(showId);
    }

    private ResponseEntity<?> handleShowMutationError(RuntimeException e) {
        if (e instanceof TicketAccessDeniedException) {
            return ResponseEntity.status(HttpStatus.FORBIDDEN)
                    .body("Access denied");
        }
        String message = e.getMessage();
        if (message == null || message.isBlank()) {
            return ResponseEntity.badRequest().body("The request could not be completed");
        }
        String lower = message.toLowerCase();
        if (lower.contains("not found")) {
            return ResponseEntity.status(HttpStatus.NOT_FOUND).body(message);
        }
        if (lower.contains("not authorized") || lower.contains("permission") || lower.contains("only ")) {
            return ResponseEntity.status(HttpStatus.FORBIDDEN).body(message);
        }
        if (lower.contains("sql")
                || lower.contains("jdbc")
                || lower.contains("hibernate")
                || lower.contains("constraint")
                || lower.contains("table ")
                || lower.contains("could not execute")
                || lower.contains("nullpointer")) {
            return ResponseEntity.badRequest().body("The request could not be completed");
        }
        return ResponseEntity.badRequest().body(message);
    }
}