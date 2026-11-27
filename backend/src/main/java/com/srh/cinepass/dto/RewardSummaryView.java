package com.srh.cinepass.dto;

import java.util.List;

public record RewardSummaryView(
        long userId,
        int availablePoints,
        int reservedPoints,
        int lifetimePoints,
        int redeemedPoints,
        String tier,
        String nextTier,
        int pointsToNextTier,
        int pointsPerRupee,
        int pointsEarnRatePer100,
        String referralCode,
        List<RewardCouponView> coupons) {
}
