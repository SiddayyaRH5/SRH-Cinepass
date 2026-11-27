package com.srh.cinepass.dto;

import java.time.Instant;
import java.util.List;

/**
 * The complete homepage recommendation payload. One request returns every
 * row, so the homepage never fires five independent personalised requests.
 */
public record RecommendationHomeView(
        boolean personalized,
        boolean hasHistory,
        boolean hasPreferences,
        List<RecommendationSection> sections,
        PreferenceView preferences,
        Instant generatedAt) {
}
