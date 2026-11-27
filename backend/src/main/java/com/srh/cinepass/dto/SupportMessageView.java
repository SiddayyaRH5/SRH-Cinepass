package com.srh.cinepass.dto;

import java.time.LocalDateTime;

public record SupportMessageView(
        Long messageId,
        Long ticketId,
        Long authorUserId,
        String authorRole,
        String body,
        boolean internalNote,
        LocalDateTime createdAt,
        LocalDateTime updatedAt) {

    public static SupportMessageView from(com.srh.cinepass.entity.SupportMessage message) {
        return new SupportMessageView(
                message.getId(),
                message.getTicket() == null ? null : message.getTicket().getId(),
                message.getAuthor() == null ? null : message.getAuthor().getId(),
                message.getAuthorRole(),
                message.getBody(),
                message.isInternalNote(),
                message.getCreatedAt(),
                message.getUpdatedAt());
    }
}
