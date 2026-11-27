package com.srh.cinepass.dto;

import java.util.List;

/**
 * Values a customer can choose from when personalising recommendations.
 */
public record RecommendationOptionsView(
        List<GenreOption> genres,
        List<String> languages) {
}
