package com.srh.cinepass.dto;

import jakarta.validation.constraints.NotNull;

public class SupportAssignRequest {

    @NotNull(message = "Agent user id is required")
    private Long userId;

    public Long getUserId() { return userId; }
    public void setUserId(Long userId) { this.userId = userId; }
}
