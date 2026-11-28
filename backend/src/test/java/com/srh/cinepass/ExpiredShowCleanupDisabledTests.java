package com.srh.cinepass;

import com.srh.cinepass.entity.Show;
import com.srh.cinepass.entity.ShowStatus;
import com.srh.cinepass.service.ExpiredShowCleanupService;
import com.srh.cinepass.support.TicketTestSupport;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.context.TestPropertySource;

import java.time.LocalDateTime;

import static org.assertj.core.api.Assertions.assertThat;

/** The retention job must be completely inert unless explicitly enabled. */
@TestPropertySource(properties = {
        "app.shows.retention.enabled=false"
})
class ExpiredShowCleanupDisabledTests extends TicketTestSupport {

    @Autowired
    private ExpiredShowCleanupService cleanupService;

    @Test
    void disabledConfigurationDoesNotTouchShows() {
        LocalDateTime now = LocalDateTime.of(2026, 12, 1, 12, 0);
        testClock.set(now);

        Show saved = createShow(
                createMovie("Disabled Retention Movie"),
                now.minusDays(90));
        saved.setStatus(ShowStatus.EXPIRED);
        showRepository.saveAndFlush(saved);

        ExpiredShowCleanupService.CleanupReport report = cleanupService.runCleanup();

        assertThat(report.enabled()).isFalse();
        assertThat(report.executed()).isFalse();
        assertThat(report.reason()).isEqualTo("disabled");
        assertThat(showRepository.findById(saved.getId())).isPresent();
    }
}
