package com.srh.cinepass.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import java.time.LocalDate;
import java.time.LocalDateTime;

/**
 * Immutable copy of a permanently retired movie. The live {@code movie} row is
 * removed only after every show has already been snapshotted and removed, so a
 * customer's booking history never depends on this row.
 */
@Entity
@Table(name = "retained_movie_snapshots")
public class RetainedMovieSnapshot {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "movie_id", nullable = false, unique = true)
    private Long movieId;

    @Column(name = "tmdb_id")
    private Long tmdbId;

    @Column(name = "title", length = 500)
    private String title;

    @Column(name = "description", columnDefinition = "TEXT")
    private String description;

    @Column(name = "poster_url", length = 1000)
    private String posterUrl;

    @Column(name = "backdrop_url", length = 1000)
    private String backdropUrl;

    @Column(name = "release_date")
    private LocalDate releaseDate;

    @Column(name = "india_theatrical_release_date")
    private LocalDate indiaTheatricalReleaseDate;

    @Column(name = "rating")
    private Double rating;

    @Column(name = "duration")
    private Integer duration;

    @Column(name = "language", length = 100)
    private String language;

    @Column(name = "genre", length = 255)
    private String genre;

    @Column(name = "trailer_key", length = 50)
    private String trailerKey;

    @Column(name = "cast_json", columnDefinition = "TEXT")
    private String castJson;

    @Column(name = "archived_at")
    private LocalDateTime archivedAt;

    @Column(name = "snapshot_created_at", nullable = false)
    private LocalDateTime snapshotCreatedAt;

    public RetainedMovieSnapshot() {
    }

    public Long getId() { return id; }
    public void setId(Long id) { this.id = id; }

    public Long getMovieId() { return movieId; }
    public void setMovieId(Long movieId) { this.movieId = movieId; }

    public Long getTmdbId() { return tmdbId; }
    public void setTmdbId(Long tmdbId) { this.tmdbId = tmdbId; }

    public String getTitle() { return title; }
    public void setTitle(String title) { this.title = title; }

    public String getDescription() { return description; }
    public void setDescription(String description) { this.description = description; }

    public String getPosterUrl() { return posterUrl; }
    public void setPosterUrl(String posterUrl) { this.posterUrl = posterUrl; }

    public String getBackdropUrl() { return backdropUrl; }
    public void setBackdropUrl(String backdropUrl) { this.backdropUrl = backdropUrl; }

    public LocalDate getReleaseDate() { return releaseDate; }
    public void setReleaseDate(LocalDate releaseDate) { this.releaseDate = releaseDate; }

    public LocalDate getIndiaTheatricalReleaseDate() { return indiaTheatricalReleaseDate; }
    public void setIndiaTheatricalReleaseDate(LocalDate indiaTheatricalReleaseDate) {
        this.indiaTheatricalReleaseDate = indiaTheatricalReleaseDate;
    }

    public Double getRating() { return rating; }
    public void setRating(Double rating) { this.rating = rating; }

    public Integer getDuration() { return duration; }
    public void setDuration(Integer duration) { this.duration = duration; }

    public String getLanguage() { return language; }
    public void setLanguage(String language) { this.language = language; }

    public String getGenre() { return genre; }
    public void setGenre(String genre) { this.genre = genre; }

    public String getTrailerKey() { return trailerKey; }
    public void setTrailerKey(String trailerKey) { this.trailerKey = trailerKey; }

    public String getCastJson() { return castJson; }
    public void setCastJson(String castJson) { this.castJson = castJson; }

    public LocalDateTime getArchivedAt() { return archivedAt; }
    public void setArchivedAt(LocalDateTime archivedAt) { this.archivedAt = archivedAt; }

    public LocalDateTime getSnapshotCreatedAt() { return snapshotCreatedAt; }
    public void setSnapshotCreatedAt(LocalDateTime snapshotCreatedAt) {
        this.snapshotCreatedAt = snapshotCreatedAt;
    }
}
