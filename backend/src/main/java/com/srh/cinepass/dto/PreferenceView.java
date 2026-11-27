package com.srh.cinepass.dto;

import java.util.List;

/**
 * The signed-in customer's explicit preferences plus the available options.
 */
public record PreferenceView(
        List<String> genres,
        List<String> languages,
        RecommendationOptionsView options) {
}
