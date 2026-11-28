package com.srh.cinepass.dto;

public record TicketRefundView(
        Long ticketId,
        String ticketReference,
        String status,
        long refundAmountPaise) {
}
