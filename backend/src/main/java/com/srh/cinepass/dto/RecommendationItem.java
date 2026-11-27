package com.srh.cinepass.dto;

import com.srh.cinepass.entity.Movie;

import java.time.LocalDate;
import java.util.List;

/**
 * A single recommendation with the explanation that produced it.
 *
 * <p>Only catalogue-safe fields are exposed. Administrator metadata and
 * lifecycle internals never leave the backend through this view.</p>
 */
public record RecommendationItem(
        Long id,
        String title,
        String posterUrl,
        String backdropUrl,
        LocalDate releaseDate,
        Double rating,
        Integer duration,
        String language,
        String genre,
        String reason,
        String reasonType,
        double score,
        List<String> matchedGenres) {

    public static RecommendationItem from(
            Movie movie,
            String reason,
            String reasonType,
            double score,
            List<String> matchedGenres) {

        return new RecommendationItem(
                movie.getId(),
                movie.getTitle(),
                movie.getPosterUrl(),
                movie.getBackdropUrl(),
                movie.getReleaseDate(),
                movie.getRating(),
                movie.getDuration(),
                movie.getLanguage(),
                movie.getGenre(),
                reason,
                reasonType,
                Math.round(score * 100.0) / 100.0,
                matchedGenres == null ? List.of() : List.copyOf(matchedGenres));
    }
}
