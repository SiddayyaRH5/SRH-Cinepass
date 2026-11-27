package com.srh.cinepass.dto;

import java.time.LocalDateTime;

public record ReferralEntryView(
        Long refereeUserId,
        String status,
        int rewardPoints,
        LocalDateTime createdAt,
        LocalDateTime qualifiedAt) {
}
