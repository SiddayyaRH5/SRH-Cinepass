package com.srh.cinepass.dto;

import java.time.LocalDateTime;

public record AiChatResponse(
        Long conversationId,
        String reply,
        LocalDateTime createdAt) {
}
