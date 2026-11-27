package com.srh.cinepass.service;

import com.srh.cinepass.repository.AiConversationRepository;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.LocalDateTime;
import java.util.List;

/**
 * Removes old AI conversations according to the configured retention window.
 * This is a data-retention control; it never touches support tickets.
 */
@Service
public class AiRetentionService {

    private static final Logger log = LoggerFactory.getLogger(AiRetentionService.class);

    private final AiConversationRepository conversationRepository;
    private final Clock clock;
    private final int retentionDays;

    public AiRetentionService(
            AiConversationRepository conversationRepository,
            Clock clock,
            @Value("${app.ai.retention-days:30}") int retentionDays) {

        this.conversationRepository = conversationRepository;
        this.clock = clock;
        this.retentionDays = Math.max(1, retentionDays);
    }

    @Transactional
    public int deleteExpiredConversations() {
        LocalDateTime cutoff = LocalDateTime.now(clock).minusDays(retentionDays);
        List<com.srh.cinepass.entity.AiConversation> expired =
                conversationRepository.findAllByUpdatedAtBefore(cutoff);
        conversationRepository.deleteAll(expired);
        log.info("AI conversation retention cleanup: removed={}", expired.size());
        return expired.size();
    }
}
