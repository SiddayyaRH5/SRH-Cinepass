package com.srh.cinepass.dto;

import java.time.LocalDateTime;

/**
 * Sanitised admin view. Deliberately omits idempotency keys, raw provider
 * payloads, authorization material and the full original payment identifier.
 */
public record AdminRefundView(
        Long id,
        Long bookingId,
        String bookingReference,
        Long cancellationId,
        String status,
        String currency,
        long eligibleAmountPaise,
        long deductionAmountPaise,
        long refundAmountPaise,
        String providerRefundReference,
        String safeFailureReason,
        int attemptCount,
        LocalDateTime requestedAt,
        LocalDateTime processedAt,
        LocalDateTime updatedAt) {
}
