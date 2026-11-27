package com.srh.cinepass.dto;

import java.time.LocalDateTime;

public record AiChatMessageView(
        String role,
        String content,
        LocalDateTime createdAt) {
}
