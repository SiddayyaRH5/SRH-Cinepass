package com.srh.cinepass.dto;

public record CancellationTicketView(
        Long ticketId,
        String ticketReference,
        String seatNumber,
        String status,
        boolean eligible,
        String ineligibleReason,
        long allocatedAmountPaise,
        long refundAmountPaise,
        long deductionAmountPaise) {
}
