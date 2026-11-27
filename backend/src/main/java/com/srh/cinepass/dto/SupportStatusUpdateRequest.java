package com.srh.cinepass.dto;

import com.srh.cinepass.entity.SupportStatus;

import jakarta.validation.constraints.NotNull;

public class SupportStatusUpdateRequest {

    @NotNull(message = "Status is required")
    private SupportStatus status;

    public SupportStatus getStatus() { return status; }
    public void setStatus(SupportStatus status) { this.status = status; }
}
