package com.srh.cinepass.scheduler;

import com.srh.cinepass.service.RewardReservationCleanupService;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

@Component
public class RewardScheduler {

    private static final Logger log =
            LoggerFactory.getLogger(RewardScheduler.class);

    private final RewardReservationCleanupService cleanupService;
    private final boolean enabled;

    public RewardScheduler(
            RewardReservationCleanupService cleanupService,
            @Value("${app.rewards.cleanup.enabled:true}") boolean enabled) {

        this.cleanupService = cleanupService;
        this.enabled = enabled;
    }

    @Scheduled(
            cron = "${app.rewards.cleanup.cron:*/5 * * * * *}",
            zone = "Asia/Kolkata")
    public void releaseExpiredRewardReservations() {

        if (!enabled) {
            return;
        }

        try {
            cleanupService.releaseExpiredReservations();
        } catch (RuntimeException ex) {
            log.error("Scheduled reward reservation cleanup failed", ex);
        }
    }
}
