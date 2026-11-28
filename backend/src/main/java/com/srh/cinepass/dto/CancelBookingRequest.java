package com.srh.cinepass.dto;

import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.Size;

import java.util.List;

public class CancelBookingRequest {

    @NotEmpty(message = "Select at least one ticket")
    private List<Long> ticketIds;

    @Size(max = 500, message = "Reason must not exceed 500 characters")
    private String reason;

    public List<Long> getTicketIds() { return ticketIds; }
    public void setTicketIds(List<Long> ticketIds) { this.ticketIds = ticketIds; }

    public String getReason() { return reason; }
    public void setReason(String reason) { this.reason = reason; }
}
