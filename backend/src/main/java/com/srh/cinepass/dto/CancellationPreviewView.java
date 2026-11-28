package com.srh.cinepass.dto;

import java.util.List;

public record CancellationPreviewView(
        Long bookingId,
        String bookingReference,
        boolean eligible,
        String reason,
        String currency,
        long originalAmountPaise,
        String cancellationPolicy,
        List<CancellationTicketView> tickets,
        long selectedEligibleAmountPaise,
        long deductionAmountPaise,
        long refundAmountPaise,
        String refundDestination) {
}
