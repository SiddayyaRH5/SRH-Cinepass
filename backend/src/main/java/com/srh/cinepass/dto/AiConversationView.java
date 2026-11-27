package com.srh.cinepass.dto;

import java.time.LocalDateTime;
import java.util.List;

public record AiConversationView(
        Long id,
        String title,
        LocalDateTime createdAt,
        LocalDateTime updatedAt,
        List<AiChatMessageView> messages) {
}
