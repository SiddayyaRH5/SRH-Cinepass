package com.srh.cinepass.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

/** Staff admission request: one scanned credential plus exactly one seat. */
public record TicketAdmissionRequest(
        @NotBlank(message = "Verification token is required")
        @Size(max = 256, message = "Verification token is invalid")
        String verificationToken,

        @NotBlank(message = "A seat must be selected")
        @Size(max = 20, message = "Seat identifier is invalid")
        String seatNumber,

        @Pattern(regexp = "[A-Za-z0-9_-]{0,128}", message = "Request reference is invalid")
        String requestId
) { }
