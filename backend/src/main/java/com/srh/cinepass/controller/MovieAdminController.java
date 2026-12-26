package com.srh.cinepass.controller;

import com.srh.cinepass.dto.AutomationConfigStatus;
import com.srh.cinepass.dto.AutomationRunView;
import com.srh.cinepass.dto.MovieAdminView;
import com.srh.cinepass.dto.MovieSyncStatusView;
import com.srh.cinepass.entity.AutomationRun;
import com.srh.cinepass.repository.AutomationRunRepository;
import com.srh.cinepass.service.DailyAutomationService;
import com.srh.cinepass.service.MovieAdminService;
import com.srh.cinepass.service.MoviePermanentRetentionService;

import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.cache.annotation.CacheEvict;
import org.springframework.web.bind.annotation.RestController;

import java.time.LocalDate;
import java.util.List;
import java.util.Map;

/**
 * Administrator API for the automated movie catalogue.
 *
 * <p>Every endpoint below sits under {@code /api/admin/**}, which the
 * security configuration already restricts to the ADMIN role. Nothing here
 * weakens authentication or authorisation, and no endpoint is public.</p>
 */
@RestController
@RequestMapping("/api/admin")
public class MovieAdminController {

    private final MovieAdminService movieAdminService;
    private final DailyAutomationService dailyAutomationService;
    private final MoviePermanentRetentionService permanentRetentionService;
    private final AutomationRunRepository automationRunRepository;

    private final boolean schedulerEnabled;
    private final boolean cleanupEnabled;
    private final boolean tmdbSyncEnabled;
    private final boolean retirementEnabled;
    private final boolean ticketBackfillEnabled;
    private final int horizonDays;
    private final int retirementDays;
    private final String schedulerCron;

    public MovieAdminController(
            MovieAdminService movieAdminService,
            DailyAutomationService dailyAutomationService,
            MoviePermanentRetentionService permanentRetentionService,
            AutomationRunRepository automationRunRepository,
            @Value("${app.shows.scheduler.enabled:true}") boolean schedulerEnabled,
            @Value("${app.shows.cleanup.enabled:true}") boolean cleanupEnabled,
            @Value("${app.movies.sync.enabled:true}") boolean tmdbSyncEnabled,
            @Value("${app.movies.lifecycle.retirement-enabled:true}") boolean retirementEnabled,
            @Value("${app.tickets.backfill-on-startup:true}") boolean ticketBackfillEnabled,
            @Value("${app.shows.scheduler.horizon-days:7}") int horizonDays,
            @Value("${app.movies.lifecycle.retirement-days:30}") int retirementDays,
            @Value("${app.shows.scheduler.cron:0 0 2 * * *}") String schedulerCron) {

        this.movieAdminService = movieAdminService;
        this.dailyAutomationService = dailyAutomationService;
        this.permanentRetentionService = permanentRetentionService;
        this.automationRunRepository = automationRunRepository;
        this.schedulerEnabled = schedulerEnabled;
        this.cleanupEnabled = cleanupEnabled;
        this.tmdbSyncEnabled = tmdbSyncEnabled;
        this.retirementEnabled = retirementEnabled;
        this.ticketBackfillEnabled = ticketBackfillEnabled;
        this.horizonDays = horizonDays;
        this.retirementDays = retirementDays;
        this.schedulerCron = schedulerCron;
    }

    // ============================================================
    // Catalogue inspection
    // ============================================================

    /** Every movie, including the retired ones. */
    @GetMapping("/movies")
    public List<MovieAdminView> listMovies() {
        return movieAdminService.listAllMovies();
    }

    /** Only the movies that the automatic TMDB synchronisation manages. */
    @GetMapping("/movies/imported")
    public List<MovieAdminView> listImportedMovies() {
        return movieAdminService.listImportedMovies();
    }

    /** Synchronisation status, including duplicate and missing TMDB ids. */
    @GetMapping("/movies/sync-status")
    public MovieSyncStatusView syncStatus() {
        return movieAdminService.syncStatus();
    }

    /**
     * Safe, non-secret view of the automation configuration. Only boolean
     * flags, numeric knobs and the timezone are returned.
     */
    @GetMapping("/automation/config")
    public AutomationConfigStatus automationConfig() {
        return new AutomationConfigStatus(
                schedulerEnabled,
                cleanupEnabled,
                tmdbSyncEnabled,
                retirementEnabled,
                ticketBackfillEnabled,
                horizonDays,
                retirementDays,
                schedulerCron,
                "Asia/Kolkata");
    }

    // ============================================================
    // Catalogue control
    // ============================================================

    /** Includes or excludes a movie from automatic show generation. */
    @PostMapping("/movies/{id}/exclude")
    @CacheEvict(value = {"movies", "movie-details"}, allEntries = true)
    public ResponseEntity<?> exclude(
            @PathVariable Long id,
            @RequestBody(required = false) ExcludeRequest request) {

        boolean excluded = request == null || request.excluded() == null
                ? true
                : request.excluded();

        try {
            return ResponseEntity.ok(
                    movieAdminService.setExcluded(id, excluded, request == null ? null : request.reason()));
        } catch (IllegalArgumentException ex) {
            return badRequest(ex);
        }
    }

    /** Protects a movie from the automatic retirement job. */
    @PostMapping("/movies/{id}/protect")
    @CacheEvict(value = {"movies", "movie-details"}, allEntries = true)
    public ResponseEntity<?> protect(
            @PathVariable Long id,
            @RequestBody(required = false) ProtectRequest request) {

        boolean protectedMovie = request == null || request.protectedMovie() == null
                ? true
                : request.protectedMovie();

        try {
            return ResponseEntity.ok(
                    movieAdminService.setProtected(id, protectedMovie));
        } catch (IllegalArgumentException ex) {
            return badRequest(ex);
        }
    }

    /** Extends the active period of a movie. */
    @PostMapping("/movies/{id}/extend")
    @CacheEvict(value = {"movies", "movie-details"}, allEntries = true)
    public ResponseEntity<?> extend(
            @PathVariable Long id,
            @RequestBody ExtendRequest request) {

        if (request == null || request.activeUntil() == null) {
            return ResponseEntity.badRequest()
                    .body(Map.of("message", "activeUntil is required (YYYY-MM-DD)"));
        }

        LocalDate activeUntil;

        try {
            activeUntil = LocalDate.parse(request.activeUntil());
        } catch (RuntimeException ex) {
            return ResponseEntity.badRequest()
                    .body(Map.of("message", "activeUntil must be a valid date (YYYY-MM-DD)"));
        }

        try {
            return ResponseEntity.ok(
                    movieAdminService.extendActivePeriod(id, activeUntil));
        } catch (IllegalArgumentException ex) {
            return badRequest(ex);
        }
    }

    /** Brings an archived movie back into the active catalogue. */
    @PostMapping("/movies/{id}/reactivate")
    @CacheEvict(value = {"movies", "movie-details", "showtimes"}, allEntries = true)
    public ResponseEntity<?> reactivate(@PathVariable Long id) {

        try {
            return ResponseEntity.ok(movieAdminService.reactivate(id));
        } catch (IllegalArgumentException ex) {
            return badRequest(ex);
        }
    }

    /** Retires a movie manually. The row and its history are preserved. */
    @PostMapping("/movies/{id}/archive")
    @CacheEvict(value = {"movies", "movie-details", "showtimes"}, allEntries = true)
    public ResponseEntity<?> archive(@PathVariable Long id) {

        try {
            return ResponseEntity.ok(movieAdminService.archive(id));
        } catch (IllegalArgumentException ex) {
            return badRequest(ex);
        }
    }

    /** Read-only status of the permanent movie-retention phase. */
    @GetMapping("/movies/retention")
    public ResponseEntity<?> movieRetentionStatus() {
        return ResponseEntity.ok(Map.of(
                "enabled", permanentRetentionService.isEnabled(),
                "retentionDays", permanentRetentionService.getRetentionDays()));
    }

    /** Read-only dry run of the permanent movie-retention phase. */
    @GetMapping("/movies/retention/preview")
    public ResponseEntity<?> movieRetentionPreview(
            @RequestParam(name = "limit", defaultValue = "100") int limit) {
        return ResponseEntity.ok(permanentRetentionService.preview(limit));
    }

    // ============================================================
    // Automation runs
    // ============================================================

    /** The most recent daily automation runs. */
    @GetMapping("/automation/runs")
    public List<AutomationRunView> listRuns() {
        return automationRunRepository.findTop50ByOrderByStartedAtDesc().stream()
                .map(AutomationRunView::from)
                .toList();
    }

    /** Triggers the daily automation immediately. */
    @PostMapping("/automation/run")
    @CacheEvict(value = {"movies", "movie-details", "theatres", "showtimes"}, allEntries = true)
    public AutomationRunView runAutomation() {
        AutomationRun run = dailyAutomationService.runDailyAutomation(
                AutomationRun.TRIGGER_MANUAL);

        return AutomationRunView.from(run);
    }

    private static ResponseEntity<?> badRequest(IllegalArgumentException ex) {
        return ResponseEntity.status(HttpStatus.BAD_REQUEST)
                .body(Map.of("message", ex.getMessage()));
    }

    // ============================================================
    // Request bodies
    // ============================================================

    /**
     * @param excluded  whether the scheduler must skip the movie
     * @param reason    optional note describing why
     */
    public record ExcludeRequest(Boolean excluded, String reason) {
    }

    /**
     * @param protectedMovie whether automatic retirement must skip the movie
     */
    public record ProtectRequest(Boolean protectedMovie) {
    }

    /**
     * @param activeUntil the last date the movie stays active, YYYY-MM-DD
     */
    public record ExtendRequest(String activeUntil) {
    }
}
