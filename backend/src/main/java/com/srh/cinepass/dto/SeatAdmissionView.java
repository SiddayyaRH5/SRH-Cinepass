package com.srh.cinepass.dto;

import java.time.LocalDateTime;

/** Customer/staff-safe view of one seat's admission state. */
public record SeatAdmissionView(
        String seatNumber,
        String status,
        LocalDateTime admittedAt) {
}
