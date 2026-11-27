package com.srh.cinepass.dto;

import java.time.LocalDateTime;

public record SupportTicketView(
        Long ticketId,
        String ticketReference,
        String source,
        Long userId,
        String customerName,
        Long bookingId,
        Long assignedToUserId,
        String category,
        String subject,
        String description,
        String priority,
        String status,
        LocalDateTime createdAt,
        LocalDateTime updatedAt,
        LocalDateTime resolvedAt,
        LocalDateTime closedAt) {

    public static SupportTicketView from(com.srh.cinepass.entity.SupportTicket ticket, String customerName) {
        return new SupportTicketView(
                ticket.getId(),
                ticket.getTicketReference(),
                ticket.getSource(),
                ticket.getUserId(),
                customerName,
                ticket.getBookingId(),
                ticket.getAssignedToUserId(),
                ticket.getCategory() == null ? null : ticket.getCategory().name(),
                ticket.getSubject(),
                ticket.getDescription(),
                ticket.getPriority() == null ? null : ticket.getPriority().name(),
                ticket.getStatus() == null ? null : ticket.getStatus().name(),
                ticket.getCreatedAt(),
                ticket.getUpdatedAt(),
                ticket.getResolvedAt(),
                ticket.getClosedAt());
    }
}
