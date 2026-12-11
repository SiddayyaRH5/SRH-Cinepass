package com.srh.cinepass.dto;

/**
 * View for user seat preferences.
 */
public record UserSeatPreferenceView(
        String preferredViewingArea,
        String preferredSeatCategory,
        Double budgetPreference,
        Boolean groupSeatingPreference,
        Boolean accessibilityNeeded
) {}
