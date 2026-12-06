package com.srh.cinepass.service;

import com.srh.cinepass.entity.Movie;
import com.srh.cinepass.entity.Show;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.time.LocalDateTime;

/**
 * Derives the real end of a show from its start and the movie duration.
 *
 * <p>The schema has no end-time column. A missing or nonsensical duration uses
 * a conservative fallback so a short or corrupt runtime can never make a show
 * look expired too early.</p>
 */
@Component
public class ShowEndTimeCalculator {

    private final int fallbackDurationMinutes;

    public ShowEndTimeCalculator(
            @Value("${app.shows.retention.default-duration-minutes:150}")
            int fallbackDurationMinutes) {

        this.fallbackDurationMinutes = Math.max(1, fallbackDurationMinutes);
    }

    public LocalDateTime endTime(Show show) {
        if (show == null || show.getShowDateTime() == null) {
            return null;
        }

        return show.getShowDateTime().plusMinutes(durationMinutes(show.getMovie()));
    }

    public int durationMinutes(Movie movie) {
        if (movie == null || movie.getDuration() == null || movie.getDuration() <= 0) {
            return fallbackDurationMinutes;
        }
        return movie.getDuration();
    }

    public int getFallbackDurationMinutes() {
        return fallbackDurationMinutes;
    }
}
