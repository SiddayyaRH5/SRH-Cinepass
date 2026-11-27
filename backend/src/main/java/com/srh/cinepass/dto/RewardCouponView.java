package com.srh.cinepass.dto;

import java.time.LocalDateTime;

public record RewardCouponView(
        String code,
        String description,
        String discountType,
        double discountValue,
        Double minBookingAmount,
        Double maxDiscount,
        int pointsCost,
        LocalDateTime expiresAt,
        boolean active) {
}
