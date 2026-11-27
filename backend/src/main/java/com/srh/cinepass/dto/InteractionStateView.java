package com.srh.cinepass.dto;

/**
 * The current signed-in customer's relationship with one movie.
 */
public record InteractionStateView(
        Long movieId,
        boolean liked,
        boolean disliked,
        boolean inWatchlist,
        int viewCount) {
}
