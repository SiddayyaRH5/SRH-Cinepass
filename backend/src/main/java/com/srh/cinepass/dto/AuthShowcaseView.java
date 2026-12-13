package com.srh.cinepass.dto;

import java.util.List;

/**
 * The complete authentication-page showcase payload.
 *
 * <p>Only the presentation fields documented on {@link AuthShowcaseMovie} are
 * exposed. Whether the list came from TMDB or from the local catalogue is an
 * operational detail and stays in the backend logs.</p>
 *
 * @param movies the selected featured movies, already ranked and de-duplicated
 */
public record AuthShowcaseView(List<AuthShowcaseMovie> movies) {
}
