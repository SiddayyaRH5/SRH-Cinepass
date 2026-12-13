package com.srh.cinepass.dto;

import java.time.LocalDateTime;
import java.util.List;

/** Payloads for the customer notification centre. */
public final class NotificationDtos {

    private NotificationDtos() {
    }

    public record NotificationView(
            Long id,
            String title,
            String message,
            String notificationType,
            String category,
            String referenceType,
            String referenceId,
            String actionUrl,
            boolean read,
            LocalDateTime readAt,
            LocalDateTime createdAt,
            String metadata) {
    }

    public record NotificationPage(
            List<NotificationView> notifications,
            int page,
            int size,
            long totalElements,
            int totalPages,
            long unreadCount) {
    }

    public record UnreadCount(long unreadCount) {
    }

    public record PreferencesView(
            boolean bookingNotificationsEnabled,
            boolean paymentNotificationsEnabled,
            boolean showRemindersEnabled,
            boolean watchlistNotificationsEnabled,
            boolean rewardNotificationsEnabled,
            boolean promotionalNotificationsEnabled,
            boolean emailNotificationsEnabled) {
    }

    /** Omitted fields keep their stored value; nothing is reset implicitly. */
    public record PreferencesUpdate(
            Boolean bookingNotificationsEnabled,
            Boolean paymentNotificationsEnabled,
            Boolean showRemindersEnabled,
            Boolean watchlistNotificationsEnabled,
            Boolean rewardNotificationsEnabled,
            Boolean promotionalNotificationsEnabled,
            Boolean emailNotificationsEnabled) {
    }
}
