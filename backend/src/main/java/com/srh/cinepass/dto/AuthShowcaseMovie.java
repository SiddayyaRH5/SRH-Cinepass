package com.srh.cinepass.dto;

import java.time.LocalDate;
import java.util.List;

/**
 * One movie in the public authentication-page showcase.
 *
 * <p>This is the complete public contract: a catalogue identifier, a title,
 * the 16:9 backdrop, the 2:3 poster, genre names, the release date, the TMDB
 * rating and a short synopsis. The TMDB access token, internal ranking score,
 * vote counts, popularity and administrator metadata never leave the backend.
 * Image URLs are already resolved to the high-resolution TMDB CDN form, so the
 * frontend never needs a TMDB key or base URL.</p>
 *
 * @param id          catalogue identifier, or {@code null} when the movie has
 *                    not (yet) been written to the local catalogue
 * @param title       display title
 * @param backdropUrl 16:9 backdrop URL, or {@code null} when TMDB has none
 * @param posterUrl   2:3 poster URL, or {@code null} when TMDB has none
 * @param genres      human-readable genre names, never {@code null}
 * @param releaseDate release date, or {@code null} when unknown
 * @param rating      TMDB vote average, or {@code null} when unknown
 * @param overview    short synopsis, never {@code null}
 */
public record AuthShowcaseMovie(
        Long id,
        String title,
        String backdropUrl,
        String posterUrl,
        List<String> genres,
        LocalDate releaseDate,
        Double rating,
        String overview) {
}
