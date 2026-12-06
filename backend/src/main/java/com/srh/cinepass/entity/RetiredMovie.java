package com.srh.cinepass.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import java.time.LocalDate;
import java.time.LocalDateTime;

/**
 * Permanent tombstone for a TMDB movie that has been retired. The automatic
 * catalogue sync checks this table before inserting, so a deleted movie can
 * never be recreated from the discovery feed.
 *
 * <p>Only TMDB-managed movies need a tombstone because the TMDB identifier is
 * the sync idempotency key. A manually created movie has no TMDB id and cannot
 * be recreated by the sync.</p>
 */
@Entity
@Table(name = "retired_movies")
public class RetiredMovie {

    @Id
    @Column(name = "tmdb_id", nullable = false)
    private Long tmdbId;

    @Column(name = "movie_title", length = 500)
    private String movieTitle;

    @Column(name = "release_date")
    private LocalDate releaseDate;

    @Column(name = "retired_at", nullable = false)
    private LocalDateTime retiredAt;

    public RetiredMovie() {
    }

    public RetiredMovie(Long tmdbId, String movieTitle, LocalDate releaseDate, LocalDateTime retiredAt) {
        this.tmdbId = tmdbId;
        this.movieTitle = movieTitle;
        this.releaseDate = releaseDate;
        this.retiredAt = retiredAt;
    }

    public Long getTmdbId() { return tmdbId; }
    public void setTmdbId(Long tmdbId) { this.tmdbId = tmdbId; }

    public String getMovieTitle() { return movieTitle; }
    public void setMovieTitle(String movieTitle) { this.movieTitle = movieTitle; }

    public LocalDate getReleaseDate() { return releaseDate; }
    public void setReleaseDate(LocalDate releaseDate) { this.releaseDate = releaseDate; }

    public LocalDateTime getRetiredAt() { return retiredAt; }
    public void setRetiredAt(LocalDateTime retiredAt) { this.retiredAt = retiredAt; }
}
