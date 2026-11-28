package com.srh.cinepass.service;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/** Bounded, opt-in recovery sweep for ambiguous refund dispatches. */
@Component
@ConditionalOnProperty(name = "app.refunds.recovery.enabled", havingValue = "true")
public class RefundRecoveryScheduler {

    private static final Logger log = LoggerFactory.getLogger(RefundRecoveryScheduler.class);

    private final RefundDispatchService refundDispatchService;

    public RefundRecoveryScheduler(RefundDispatchService refundDispatchService) {
        this.refundDispatchService = refundDispatchService;
    }

    @Scheduled(fixedDelayString = "${app.refunds.recovery.interval-ms:300000}", initialDelayString = "${app.refunds.recovery.initial-delay-ms:60000}")
    public void recover() {
        try {
            int recovered = refundDispatchService.recoverStale();
            if (recovered > 0) {
                log.info("Refund recovery reconciled {} stale refund(s)", recovered);
            }
        } catch (RuntimeException failure) {
            log.warn("Refund recovery sweep failed: {}", RefundStateService.sanitize(failure.getMessage()));
        }
    }
}
