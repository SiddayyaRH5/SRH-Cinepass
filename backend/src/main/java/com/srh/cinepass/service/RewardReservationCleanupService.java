package com.srh.cinepass.service;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

@Service
public class RewardReservationCleanupService {

    private static final Logger log =
            LoggerFactory.getLogger(RewardReservationCleanupService.class);

    private final RewardService rewardService;

    public RewardReservationCleanupService(RewardService rewardService) {
        this.rewardService = rewardService;
    }

    public void releaseExpiredReservations() {
        try {
            rewardService.releaseExpiredReservations();
            rewardService.releaseExpiredBookingRewards();
            log.info("Reward reservation cleanup completed");
        } catch (RuntimeException ex) {
            log.error("Reward reservation cleanup failed", ex);
        }
    }
}
