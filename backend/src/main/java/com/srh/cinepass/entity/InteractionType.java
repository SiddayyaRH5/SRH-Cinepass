package com.srh.cinepass.entity;

import java.util.Locale;

/**
 * The kinds of feedback a customer can give a movie.
 *
 * <p>{@link #LIKE} and {@link #DISLIKE} are mutually exclusive.
 * {@link #WATCHLIST} is independent. {@link #VIEW} is recorded automatically
 * when a signed-in customer opens a movie detail page.</p>
 */
public enum InteractionType {

    LIKE,
    DISLIKE,
    WATCHLIST,
    VIEW;

    /**
     * Parses a client supplied value without leaking an enum-specific error
     * message to the API response.
     */
    public static InteractionType parse(String value) {

        if (value == null || value.isBlank()) {
            throw new IllegalArgumentException("Interaction type is required");
        }

        try {
            return InteractionType.valueOf(value.trim().toUpperCase(Locale.ROOT));
        } catch (IllegalArgumentException ex) {
            throw new IllegalArgumentException(
                    "Interaction type must be one of LIKE, DISLIKE, WATCHLIST or VIEW");
        }
    }
}
