package com.srh.cinepass.service;

import com.srh.cinepass.entity.ShowStatus;
import com.srh.cinepass.repository.ShowRepository;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;

import java.time.Clock;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/**
 * Retention job for old shows.
 *
 * <p>A show is eligible only after its scheduled start has passed by the full
 * configurable retention window. Eligible shows with no dependent records are
 * physically deleted (together with their generated seats). Shows with any
 * booking, admission or active seat reservation history are moved to
 * {@link ShowStatus#ARCHIVED} so the history survives but the default Admin
 * Shows listing stays clean.</p>
 *
 * <p>Upcoming and recently finished shows are never touched. Work is done in
 * bounded batches and serialised across instances with a database lease.</p>
 */
@Service
public class ExpiredShowCleanupService {

    private static final Logger log =
            LoggerFactory.getLogger(ExpiredShowCleanupService.class);

    private static final List<ShowStatus> ELIGIBLE_STATUSES = List.of(
            ShowStatus.SCHEDULED,
            ShowStatus.EXPIRED,
            ShowStatus.COMPLETED,
            ShowStatus.CANCELLED);

    private final ShowRepository showRepository;
    private final ExpiredShowCleanupBatch batchProcessor;
    private final ShowRetentionLeaseService leaseService;
    private final Clock clock;

    private final boolean enabled;
    private final int retentionDays;
    private final int batchSize;
    private final int maxBatches;

    public ExpiredShowCleanupService(
            ShowRepository showRepository,
            ExpiredShowCleanupBatch batchProcessor,
            ShowRetentionLeaseService leaseService,
            Clock clock,
            @Value("${app.shows.retention.enabled:false}") boolean enabled,
            @Value("${app.shows.lifecycle.retention-days:30}") int retentionDays,
            @Value("${app.shows.retention.batch-size:100}") int batchSize,
            @Value("${app.shows.retention.max-batches:100}") int maxBatches) {

        this.showRepository = showRepository;
        this.batchProcessor = batchProcessor;
        this.leaseService = leaseService;
        this.clock = clock;
        this.enabled = enabled;
        this.retentionDays = Math.max(1, retentionDays);
        this.batchSize = Math.max(1, Math.min(batchSize, 1000));
        this.maxBatches = Math.max(1, Math.min(maxBatches, 10000));
    }

    public record CleanupReport(
            boolean enabled,
            boolean executed,
            int evaluated,
            int deleted,
            int archived,
            int skipped,
            int batches,
            String reason) {
    }

    /**
     * Runs one retention pass. Never throws for an individual show; a failed
     * batch is rolled back by {@link ExpiredShowCleanupBatch} and reported.
     */
    public CleanupReport runCleanup() {
        if (!enabled) {
            return new CleanupReport(false, false, 0, 0, 0, 0, 0, "disabled");
        }

        String owner = "show-retention-" + UUID.randomUUID();
        leaseService.ensureLeaseRow();

        if (!leaseService.tryAcquire(owner)) {
            return new CleanupReport(
                    true, false, 0, 0, 0, 0, 0, "lease-not-acquired");
        }

        int evaluated = 0;
        int deleted = 0;
        int archived = 0;
        int skipped = 0;
        int batches = 0;

        try {
            LocalDateTime now = LocalDateTime.now(clock);
            LocalDateTime threshold = now.minusDays(retentionDays);

            while (batches < maxBatches) {
                List<Long> ids = showRepository.findRetentionCandidateIds(
                        threshold, ELIGIBLE_STATUSES,
                        PageRequest.of(0, batchSize));

                if (ids.isEmpty()) {
                    break;
                }

                ExpiredShowCleanupBatch.BatchResult result =
                        batchProcessor.process(ids, threshold, now);

                evaluated += ids.size();
                deleted += result.deleted();
                archived += result.archived();
                skipped += result.skipped();
                batches++;

                if (ids.size() < batchSize) {
                    break;
                }
            }

            log.info("Show retention finished: evaluated={}, deleted={}, archived={}, skipped={}, batches={}",
                    evaluated, deleted, archived, skipped, batches);

            return new CleanupReport(
                    true, true, evaluated, deleted, archived, skipped,
                    batches, batches >= maxBatches ? "batch-limit-reached" : "completed");
        } catch (RuntimeException ex) {
            log.error("Show retention failed; remaining candidates were left untouched", ex);
            return new CleanupReport(
                    true, true, evaluated, deleted, archived, skipped,
                    batches, "failed");
        } finally {
            leaseService.release(owner);
        }
    }

    public boolean isEnabled() {
        return enabled;
    }

    public int getRetentionDays() {
        return retentionDays;
    }

    public int getBatchSize() {
        return batchSize;
    }

    public Optional<LocalDateTime> getLastRunAt() {
        return leaseService.lastRunAt();
    }
}
