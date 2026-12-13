package com.srh.cinepass.scheduler;

import com.srh.cinepass.service.AuthShowcaseService;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/**
 * Scheduled refresh of the authentication-page movie showcase.
 *
 * <p>Two independent jobs, both property-controlled:</p>
 * <ul>
 *   <li><strong>daily</strong> ({@code app.movies.featured.refresh-interval},
 *       default {@code 24h}) re-reads the TMDB trending pool;</li>
 *   <li><strong>weekly</strong> ({@code app.movies.featured.selection-interval},
 *       default {@code 7d}) re-ranks the cached pool and re-selects the
 *       featured movies.</li>
 * </ul>
 *
 * <p>Login and signup never trigger either job. A failed refresh is swallowed
 * by {@link AuthShowcaseService}, which keeps the last successful list.</p>
 */
@Component
public class AuthShowcaseScheduler {

    private static final Logger log =
            LoggerFactory.getLogger(AuthShowcaseScheduler.class);

    private final AuthShowcaseService showcaseService;
    private final boolean enabled;

    public AuthShowcaseScheduler(
            AuthShowcaseService showcaseService,
            @Value("${app.movies.featured.enabled:true}") boolean enabled) {
        this.showcaseService = showcaseService;
        this.enabled = enabled;
    }

    /**
     * Daily refresh of the trending pool. The interval is configurable through
     * {@code app.movies.featured.refresh-interval}.
     */
    @Scheduled(
            fixedDelayString = "${app.movies.featured.refresh-interval:24h}",
            initialDelayString = "${app.movies.featured.initial-delay:2m}")
    public void refreshTrendingPool() {

        if (!enabled) {
            return;
        }

        try {
            showcaseService.refreshTrending();
        } catch (RuntimeException ex) {
            log.warn("Scheduled auth showcase refresh failed: {}", ex.getMessage());
        }
    }

    /**
     * Weekly re-selection from the cached pool. The interval is configurable
     * through {@code app.movies.featured.selection-interval}.
     */
    @Scheduled(
            fixedDelayString = "${app.movies.featured.selection-interval:7d}",
            initialDelayString = "${app.movies.featured.selection-initial-delay:5m}")
    public void refreshFeaturedSelection() {

        if (!enabled) {
            return;
        }

        try {
            showcaseService.refreshSelection();
        } catch (RuntimeException ex) {
            log.warn("Scheduled auth showcase selection failed: {}", ex.getMessage());
        }
    }
}
