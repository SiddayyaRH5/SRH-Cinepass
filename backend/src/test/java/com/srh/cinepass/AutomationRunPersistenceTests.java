package com.srh.cinepass;

import com.srh.cinepass.entity.AutomationRun;
import com.srh.cinepass.support.TicketTestSupport;

import org.junit.jupiter.api.Test;

import java.time.LocalDateTime;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Persistence behaviour of the retention audit counters on AutomationRun.
 *
 * <p>The entity adds six nullable Integer counters on top of the historical
 * SCHEDULED/MANUAL columns. Existing automation rows predate those counters and
 * must remain readable with NULL values; backfill runs must round-trip every
 * counter.</p>
 */
class AutomationRunPersistenceTests extends TicketTestSupport {

    private static final LocalDateTime STARTED_AT =
            LocalDateTime.of(2026, 12, 1, 2, 0);

    @Test
    void existingAutomationRowsKeepNullRetentionCounters() {
        AutomationRun legacy = new AutomationRun();
        legacy.setTriggerType(AutomationRun.TRIGGER_SCHEDULED);
        legacy.setStartedAt(STARTED_AT);
        legacy.setOutcome(AutomationRun.OUTCOME_SUCCESS);

        AutomationRun saved = automationRunRepository.saveAndFlush(legacy);
        AutomationRun stored = automationRunRepository.findById(saved.getId()).orElseThrow();

        assertThat(stored.getShowsSnapshotted()).isNull();
        assertThat(stored.getShowsDeleted()).isNull();
        assertThat(stored.getShowsRetentionSkipped()).isNull();
        assertThat(stored.getMoviesSnapshotted()).isNull();
        assertThat(stored.getMoviesDeleted()).isNull();
        assertThat(stored.getMoviesRetentionSkipped()).isNull();
    }

    @Test
    void retentionCountersRoundTripAndAreQueryableByTrigger() {
        AutomationRun backfill = new AutomationRun();
        backfill.setTriggerType(AutomationRun.TRIGGER_BACKFILL);
        backfill.setStartedAt(STARTED_AT);
        backfill.setFinishedAt(STARTED_AT.plusMinutes(5));
        backfill.setOutcome(AutomationRun.OUTCOME_PARTIAL);
        backfill.setShowsSnapshotted(3);
        backfill.setShowsDeleted(1);
        backfill.setShowsRetentionSkipped(2);
        backfill.setMoviesSnapshotted(5);
        backfill.setMoviesDeleted(4);
        backfill.setMoviesRetentionSkipped(6);
        backfill.setMessage("retention backfill audit");

        AutomationRun saved = automationRunRepository.saveAndFlush(backfill);
        AutomationRun stored = automationRunRepository.findById(saved.getId()).orElseThrow();

        assertThat(stored.getTriggerType()).isEqualTo(AutomationRun.TRIGGER_BACKFILL);
        assertThat(stored.getOutcome()).isEqualTo(AutomationRun.OUTCOME_PARTIAL);
        assertThat(stored.getShowsSnapshotted()).isEqualTo(3);
        assertThat(stored.getShowsDeleted()).isEqualTo(1);
        assertThat(stored.getShowsRetentionSkipped()).isEqualTo(2);
        assertThat(stored.getMoviesSnapshotted()).isEqualTo(5);
        assertThat(stored.getMoviesDeleted()).isEqualTo(4);
        assertThat(stored.getMoviesRetentionSkipped()).isEqualTo(6);

        List<AutomationRun> runs = automationRunRepository
                .findByTriggerTypeOrderByStartedAtDesc(AutomationRun.TRIGGER_BACKFILL);

        assertThat(runs).hasSize(1);
        assertThat(runs.get(0).getId()).isEqualTo(saved.getId());
        assertThat(runs.get(0).getMoviesDeleted()).isEqualTo(4);
    }
}
