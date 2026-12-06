package com.srh.cinepass.service;

import com.srh.cinepass.entity.Show;
import com.srh.cinepass.entity.ShowStatus;
import com.srh.cinepass.repository.ShowRepository;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;

import java.time.Clock;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/**
 * Permanent retention job for old shows.
 *
 * <p>A show is eligible only once its <strong>actual end</strong> (start time
 * plus the movie runtime) is at least {@code app.shows.retention.days}
 * (default 7) old. Upcoming, running and recently finished shows are never
 * touched.</p>
 *
 * <p>Before an eligible show is removed, an immutable snapshot of the show,
 * every booking and every ticket is written, all bookings are detached from
 * the live show, and any admission is re-pointed at the snapshot. Only then is
 * the catalogue row (and its generated seats) deleted. Bookings, tickets,
 * payments, refunds, reward rows and admission history are never deleted.</p>
 *
 * <p>Work is bounded, batched and serialised across instances with a database
 * lease. The job is disabled by default and must be explicitly enabled by an
 * operator after the snapshot backfill and dry-run have been reviewed.</p>
 */
@Service
public class ExpiredShowCleanupService {

    private static final Logger log =
            LoggerFactory.getLogger(ExpiredShowCleanupService.class);

    /*
     * ARCHIVED is included so shows archived by the previous retention
     * implementation are upgraded to a snapshot and then permanently removed.
     */
    private static final List<ShowStatus> ELIGIBLE_STATUSES = List.of(
            ShowStatus.SCHEDULED,
            ShowStatus.EXPIRED,
            ShowStatus.COMPLETED,
            ShowStatus.CANCELLED,
            ShowStatus.ARCHIVED);

    private final ShowRepository showRepository;
    private final ExpiredShowCleanupBatch batchProcessor;
    private final ShowRetentionLeaseService leaseService;
    private final ShowEndTimeCalculator endTimeCalculator;
    private final Clock clock;

    private final boolean enabled;
    private final int retentionDays;
    private final int batchSize;
    private final int maxBatches;

    public ExpiredShowCleanupService(
            ShowRepository showRepository,
            ExpiredShowCleanupBatch batchProcessor,
            ShowRetentionLeaseService leaseService,
            ShowEndTimeCalculator endTimeCalculator,
            Clock clock,
            @Value("${app.shows.retention.enabled:false}") boolean enabled,
            @Value("${app.shows.retention.days:7}") int retentionDays,
            @Value("${app.shows.retention.batch-size:100}") int batchSize,
            @Value("${app.shows.retention.max-batches:100}") int maxBatches) {

        this.showRepository = showRepository;
        this.batchProcessor = batchProcessor;
        this.leaseService = leaseService;
        this.endTimeCalculator = endTimeCalculator;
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
            int snapshotted,
            int deleted,
            int archived,
            int skipped,
            int batches,
            String reason) {
    }

    /**
     * Read-only preview used during a staged rollout. It never writes, never
     * takes the lease and works even while the destructive job is disabled.
     */
    public record PreviewReport(
            boolean enabled,
            int retentionDays,
            LocalDateTime evaluatedAt,
            LocalDateTime threshold,
            int sampled,
            int eligible,
            int skipped,
            List<String> reasons) {
    }

    /**
     * Runs one permanent-retention pass. Never throws for an individual show;
     * a failed batch is rolled back and reported.
     */
    public CleanupReport runCleanup() {
        if (!enabled) {
            return new CleanupReport(false, false, 0, 0, 0, 0, 0, 0, "disabled");
        }

        String owner = "show-retention-" + UUID.randomUUID();
        leaseService.ensureLeaseRow();

        if (!leaseService.tryAcquire(owner)) {
            return new CleanupReport(
                    true, false, 0, 0, 0, 0, 0, 0, "lease-not-acquired");
        }

        int evaluated = 0;
        int snapshotted = 0;
        int deleted = 0;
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
                snapshotted += result.snapshotted();
                deleted += result.deleted();
                skipped += result.skipped();
                batches++;

                if (ids.size() < batchSize) {
                    break;
                }
            }

            log.info("Show retention finished: evaluated={}, snapshotted={}, deleted={}, skipped={}, batches={}",
                    evaluated, snapshotted, deleted, skipped, batches);

            return new CleanupReport(
                    true, true, evaluated, snapshotted, deleted, 0, skipped,
                    batches, batches >= maxBatches ? "batch-limit-reached" : "completed");
        } catch (RuntimeException ex) {
            log.error("Show retention failed; remaining candidates were left untouched", ex);
            return new CleanupReport(
                    true, true, evaluated, snapshotted, deleted, 0, skipped,
                    batches, "failed");
        } finally {
            leaseService.release(owner);
        }
    }

    /**
     * Bounded, read-only dry run. A negative or zero {@code limit} uses the
     * configured batch size.
     */
    public PreviewReport preview(int limit) {
        LocalDateTime now = LocalDateTime.now(clock);
        LocalDateTime threshold = now.minusDays(retentionDays);
        int bounded = limit <= 0 ? batchSize : Math.min(limit, 1000);

        List<Long> ids = showRepository.findRetentionCandidateIds(
                threshold, ELIGIBLE_STATUSES, PageRequest.of(0, bounded));

        List<String> reasons = new ArrayList<>();
        int eligible = 0;
        int skipped = 0;

        for (Long id : ids) {
            Show show = showRepository.findById(id).orElse(null);
            if (show == null) {
                skipped++;
                continue;
            }

            LocalDateTime end = endTimeCalculator.endTime(show);
            if (end == null) {
                skipped++;
                reasons.add("show " + id + ": no start/duration, left untouched");
            } else if (end.isAfter(threshold)) {
                skipped++;
                reasons.add("show " + id + ": ends after the retention cut-off");
            } else {
                eligible++;
                reasons.add("show " + id + ": eligible, ended " + end);
            }
        }

        return new PreviewReport(
                enabled,
                retentionDays,
                now,
                threshold,
                ids.size(),
                eligible,
                skipped,
                reasons);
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
