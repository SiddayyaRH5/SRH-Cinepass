package com.srh.cinepass.dto;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;

/**
 * Request body for {@code POST /api/recommendations/interactions}.
 *
 * <p>{@code active} defaults to {@code true}. A client sends
 * {@code active=false} to remove a like, dislike or watchlist entry. For a
 * {@code VIEW} the flag is ignored and the view counter is incremented.</p>
 */
public class InteractionRequest {

    @NotNull
    @Positive
    private Long movieId;

    @NotNull
    private String type;

    private Boolean active = Boolean.TRUE;

    public Long getMovieId() {
        return movieId;
    }

    public void setMovieId(Long movieId) {
        this.movieId = movieId;
    }

    public String getType() {
        return type;
    }

    public void setType(String type) {
        this.type = type;
    }

    public Boolean getActive() {
        return active;
    }

    public void setActive(Boolean active) {
        this.active = active;
    }
}
