package com.srh.cinepass.dto;

import java.time.LocalDateTime;
import java.util.List;

public record RefundView(
        Long cancellationId,
        Long bookingId,
        String status,
        String currency,
        long eligibleAmountPaise,
        long deductionAmountPaise,
        long refundAmountPaise,
        String razorpayRefundId,
        String refundStatus,
        String failureReason,
        LocalDateTime requestedAt,
        LocalDateTime processedAt,
        List<TicketRefundView> tickets) {
}
