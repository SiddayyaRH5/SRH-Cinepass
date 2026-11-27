package com.srh.cinepass.dto;

import java.util.List;

/**
 * Request body for {@code PUT /api/recommendations/preferences}.
 */
public class PreferenceRequest {

    private List<String> genres;

    private List<String> languages;

    public List<String> getGenres() {
        return genres;
    }

    public void setGenres(List<String> genres) {
        this.genres = genres;
    }

    public List<String> getLanguages() {
        return languages;
    }

    public void setLanguages(List<String> languages) {
        this.languages = languages;
    }
}
