package com.srh.cinepass.scheduler;

import com.srh.cinepass.entity.AutomationRun;
import com.srh.cinepass.service.DailyAutomationService;
import com.srh.cinepass.service.ExpiredShowCleanupService;
import com.srh.cinepass.service.ShowCleanupService;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.cache.Cache;
import org.springframework.cache.CacheManager;
import org.springframework.context.event.EventListener;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/**
 * Thin scheduled entry points. All business logic lives in the services so the
 * jobs can also be triggered manually or from tests.
 *
 * <p>Cron expressions are evaluated in Asia/Kolkata regardless of the JVM
 * timezone. The daily job runs every day at 2:00 AM IST and drives the whole
 * automation: TMDB catalogue synchronisation, movie lifecycle evaluation and
 * the rolling show generation, all under a single distributed lease. The
 * cleanup job is deliberately separate and keeps its existing schedule and
 * behaviour.</p>
 */
@Component
public class ShowScheduler {

    private static final Logger log =
            LoggerFactory.getLogger(ShowScheduler.class);

    private final DailyAutomationService automationService;
    private final ShowCleanupService cleanupService;
    private final ExpiredShowCleanupService retentionCleanupService;
    private final CacheManager cacheManager;

    private final boolean generationEnabled;
    private final boolean startupGenerationEnabled;
    private final boolean cleanupEnabled;
    private final boolean retentionEnabled;

    public ShowScheduler(
            DailyAutomationService automationService,
            ShowCleanupService cleanupService,
            ExpiredShowCleanupService retentionCleanupService,
            ObjectProvider<CacheManager> cacheManagerProvider,
            @Value("${app.shows.scheduler.enabled:true}") boolean generationEnabled,
            @Value("${app.shows.scheduler.run-on-startup:false}") boolean startupGenerationEnabled,
            @Value("${app.shows.cleanup.enabled:true}") boolean cleanupEnabled,
            @Value("${app.shows.retention.enabled:false}") boolean retentionEnabled) {

        this.automationService = automationService;
        this.cleanupService = cleanupService;
        this.retentionCleanupService = retentionCleanupService;
        this.cacheManager = cacheManagerProvider != null ? cacheManagerProvider.getIfAvailable() : null;
        this.generationEnabled = generationEnabled;
        this.startupGenerationEnabled = startupGenerationEnabled;
        this.cleanupEnabled = cleanupEnabled;
        this.retentionEnabled = retentionEnabled;
    }

    /**
     * Catch up the rolling show window after a deployment/restart. The daily
     * cron alone can miss a run when the service is down at 02:00 IST; running
     * the same idempotent automation after the application is ready prevents
     * the catalogue from remaining without upcoming shows until the next day.
     * The shared database lease prevents two instances from generating twice.
     */
    @EventListener(ApplicationReadyEvent.class)
    public void generateShowsAfterStartup() {
        if (!generationEnabled || !startupGenerationEnabled) {
            log.info(
                    "Startup show automation skipped (generationEnabled={}, startupGenerationEnabled={})",
                    generationEnabled,
                    startupGenerationEnabled);
            return;
        }

        try {
            automationService.runDailyAutomation(AutomationRun.TRIGGER_SCHEDULED);
            evictCaches("movies", "movie-details", "theatres", "showtimes");
        } catch (RuntimeException ex) {
            log.error("Startup daily automation failed", ex);
        }
    }

    /**
     * The daily automation. It runs every calendar day at 2:00 AM IST and
     * processes the rolling show window (today plus the next six dates).
     */
    @Scheduled(
            cron = "${app.shows.scheduler.cron:0 0 2 * * *}",
            zone = "Asia/Kolkata")
    public void generateDailyShows() {

        if (!generationEnabled) {
            log.info("Scheduled daily automation skipped (generationEnabled=false)");
            return;
        }

        try {
            automationService.runDailyAutomation(AutomationRun.TRIGGER_SCHEDULED);
            evictCaches("movies", "movie-details", "theatres", "showtimes");
        } catch (RuntimeException ex) {
            // Never let a scheduler failure kill the scheduling thread.
            log.error("Scheduled daily automation failed", ex);
        }
    }

    /**
     * Expires shows that started more than the configured grace period ago.
     * Evicts the showtimes cache only when at least one row changed so cached
     * endpoints stop serving expired shows immediately.
     */
    @Scheduled(
            cron = "${app.shows.cleanup.cron:0 */10 * * * *}",
            zone = "Asia/Kolkata")
    public void expireFinishedShows() {

        if (!cleanupEnabled) {
            return;
        }

        try {
            int expiredCount = cleanupService.expireFinishedShows();
            if (expiredCount > 0) {
                evictCaches("showtimes");
            }
        } catch (RuntimeException ex) {
            log.error("Scheduled show cleanup failed", ex);
        }
    }

    /**
     * Permanent retention pass for shows older than the configured window.
     * Disabled by default and scheduled every Monday at 03:00 IST, away from
     * the 02:00 generation job and the 10-minute status-expiry job.
     */
    @Scheduled(
            cron = "${app.shows.retention.cron:0 0 3 * * MON}",
            zone = "Asia/Kolkata")
    public void cleanupOldShows() {

        if (!retentionEnabled) {
            return;
        }

        try {
            retentionCleanupService.runCleanup();
            evictCaches("showtimes");
        } catch (RuntimeException ex) {
            log.error("Scheduled show retention failed", ex);
        }
    }

    private void evictCaches(String... cacheNames) {
        if (cacheManager == null) {
            return;
        }
        for (String name : cacheNames) {
            Cache cache = cacheManager.getCache(name);
            if (cache != null) {
                cache.clear();
            }
        }
    }
}
