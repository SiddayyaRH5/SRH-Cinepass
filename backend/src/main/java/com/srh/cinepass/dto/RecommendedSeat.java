package com.srh.cinepass.dto;

/**
 * Individual seat within a recommendation.
 */
public record RecommendedSeat(
        Long seatId,
        String seatNumber,
        String seatLabel,
        String rowLabel,
        Integer columnNumber,
        Double price,
        String category
) {}
