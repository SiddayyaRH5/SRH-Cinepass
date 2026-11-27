package com.srh.cinepass.scheduler;

import com.srh.cinepass.service.AiRetentionService;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

@Component
public class AiRetentionScheduler {

    private static final Logger log = LoggerFactory.getLogger(AiRetentionScheduler.class);

    private final AiRetentionService retentionService;
    private final boolean enabled;

    public AiRetentionScheduler(
            AiRetentionService retentionService,
            @Value("${app.ai.retention-cleanup.enabled:true}") boolean enabled) {
        this.retentionService = retentionService;
        this.enabled = enabled;
    }

    @Scheduled(cron = "${app.ai.retention-cleanup.cron:0 15 3 * * *}", zone = "Asia/Kolkata")
    public void cleanup() {
        if (!enabled) {
            return;
        }
        try {
            retentionService.deleteExpiredConversations();
        } catch (RuntimeException ex) {
            log.error("Scheduled AI conversation retention cleanup failed", ex);
        }
    }
}
