package com.srh.cinepass.dto;

import java.time.LocalDateTime;

public record RewardTransactionView(
        Long id,
        String type,
        int points,
        int balanceAfter,
        String reason,
        String referenceType,
        String referenceId,
        LocalDateTime createdAt) {
}
