package com.srh.cinepass.dto;

import com.srh.cinepass.entity.SupportNotification;

public record SupportNotificationView(
        Long id,
        Long ticketId,
        String notificationType,
        String message,
        boolean read,
        java.time.LocalDateTime createdAt) {

    public static SupportNotificationView from(SupportNotification notification) {
        return new SupportNotificationView(
                notification.getId(),
                notification.getTicketId(),
                notification.getNotificationType(),
                notification.getMessage(),
                notification.isRead(),
                notification.getCreatedAt());
    }
}
