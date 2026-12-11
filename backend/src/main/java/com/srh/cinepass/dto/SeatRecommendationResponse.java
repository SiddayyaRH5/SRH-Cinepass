package com.srh.cinepass.dto;

import java.util.List;

/**
 * Response for seat recommendations.
 *
 * <p>Match scores are preference-match scores (0-100), not objectively
 * measured viewing quality. Recommendations are advisory and do not reserve
 * seats.</p>
 */
public record SeatRecommendationResponse(
        String recommendationType,
        double matchScore,
        List<RecommendedSeat> seats,
        double totalPrice,
        String currency,
        String explanation,
        List<String> matchingPreferences,
        List<String> limitations,
        String availabilityVersion
) {}
