package com.srh.cinepass.dto;

import java.util.List;

/**
 * One labelled row on the homepage.
 */
public record RecommendationSection(
        String key,
        String title,
        String subtitle,
        List<RecommendationItem> items) {
}
