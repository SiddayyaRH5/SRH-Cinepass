package com.srh.cinepass.dto;

public record RewardPreviewView(
        double bookingAmount,
        int pointsRequested,
        int pointsAccepted,
        double pointsDiscount,
        double couponDiscount,
        double totalDiscount,
        double payableAmount,
        boolean valid,
        String message) {
}
