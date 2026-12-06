package com.srh.cinepass.entity;

import com.fasterxml.jackson.annotation.JsonIgnore;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;

/**
 * Immutable copy of everything a customer needs to understand a show after the
 * live {@code shows} row has been permanently removed.
 *
 * <p>The original identifiers are stored as plain numbers on purpose. They are
 * historical references, not foreign keys: deleting a movie or a theatre must
 * never cascade into this table, and this table must never prevent a catalogue
 * cleanup.</p>
 */
@Entity
@Table(name = "retained_show_snapshots")
public class RetainedShowSnapshot {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "show_id", nullable = false, unique = true)
    private Long showId;

    @Column(name = "movie_id")
    private Long movieId;

    @Column(name = "movie_tmdb_id")
    private Long movieTmdbId;

    @Column(name = "movie_title", length = 500)
    private String movieTitle;

    @Column(name = "movie_poster_url", length = 1000)
    private String moviePosterUrl;

    @Column(name = "movie_backdrop_url", length = 1000)
    private String movieBackdropUrl;

    @Column(name = "movie_release_date")
    private LocalDate movieReleaseDate;

    @Column(name = "movie_language", length = 100)
    private String movieLanguage;

    @Column(name = "movie_genre", length = 255)
    private String movieGenre;

    @Column(name = "movie_duration")
    private Integer movieDuration;

    @Column(name = "theatre_id")
    private Long theatreId;

    @Column(name = "theatre_name", length = 255)
    private String theatreName;

    @Column(name = "theatre_city", length = 255)
    private String theatreCity;

    @Column(name = "theatre_state", length = 255)
    private String theatreState;

    @Column(name = "show_time", nullable = false)
    private LocalDateTime showTime;

    @Column(name = "show_end_time")
    private LocalDateTime showEndTime;

    @Column(name = "ticket_price")
    private Double ticketPrice;

    @Column(name = "show_status", length = 20)
    private String showStatus;

    /** Comma-separated generated seat labels. */
    @Column(name = "seat_labels", columnDefinition = "TEXT")
    private String seatLabels;

    @Column(name = "booking_count")
    private Integer bookingCount;

    @Column(name = "snapshot_created_at", nullable = false)
    private LocalDateTime snapshotCreatedAt;

    public RetainedShowSnapshot() {
    }

    public Long getId() { return id; }
    public void setId(Long id) { this.id = id; }

    public Long getShowId() { return showId; }
    public void setShowId(Long showId) { this.showId = showId; }

    public Long getMovieId() { return movieId; }
    public void setMovieId(Long movieId) { this.movieId = movieId; }

    public Long getMovieTmdbId() { return movieTmdbId; }
    public void setMovieTmdbId(Long movieTmdbId) { this.movieTmdbId = movieTmdbId; }

    public String getMovieTitle() { return movieTitle; }
    public void setMovieTitle(String movieTitle) { this.movieTitle = movieTitle; }

    public String getMoviePosterUrl() { return moviePosterUrl; }
    public void setMoviePosterUrl(String moviePosterUrl) { this.moviePosterUrl = moviePosterUrl; }

    public String getMovieBackdropUrl() { return movieBackdropUrl; }
    public void setMovieBackdropUrl(String movieBackdropUrl) { this.movieBackdropUrl = movieBackdropUrl; }

    public LocalDate getMovieReleaseDate() { return movieReleaseDate; }
    public void setMovieReleaseDate(LocalDate movieReleaseDate) { this.movieReleaseDate = movieReleaseDate; }

    public String getMovieLanguage() { return movieLanguage; }
    public void setMovieLanguage(String movieLanguage) { this.movieLanguage = movieLanguage; }

    public String getMovieGenre() { return movieGenre; }
    public void setMovieGenre(String movieGenre) { this.movieGenre = movieGenre; }

    public Integer getMovieDuration() { return movieDuration; }
    public void setMovieDuration(Integer movieDuration) { this.movieDuration = movieDuration; }

    public Long getTheatreId() { return theatreId; }
    public void setTheatreId(Long theatreId) { this.theatreId = theatreId; }

    public String getTheatreName() { return theatreName; }
    public void setTheatreName(String theatreName) { this.theatreName = theatreName; }

    public String getTheatreCity() { return theatreCity; }
    public void setTheatreCity(String theatreCity) { this.theatreCity = theatreCity; }

    public String getTheatreState() { return theatreState; }
    public void setTheatreState(String theatreState) { this.theatreState = theatreState; }

    @JsonIgnore
    public LocalDateTime getShowDateTime() { return showTime; }
    public void setShowDateTime(LocalDateTime showTime) { this.showTime = showTime; }

    /** JSON-friendly date, matching the live show contract. */
    public LocalDate getShowDate() {
        return showTime == null ? null : showTime.toLocalDate();
    }

    /** JSON-friendly time, matching the live show contract. */
    public LocalTime getShowTime() {
        return showTime == null ? null : showTime.toLocalTime();
    }

    public LocalDateTime getShowEndTime() { return showEndTime; }
    public void setShowEndTime(LocalDateTime showEndTime) { this.showEndTime = showEndTime; }

    public Double getTicketPrice() { return ticketPrice; }
    public void setTicketPrice(Double ticketPrice) { this.ticketPrice = ticketPrice; }

    public String getShowStatus() { return showStatus; }
    public void setShowStatus(String showStatus) { this.showStatus = showStatus; }

    public String getSeatLabels() { return seatLabels; }
    public void setSeatLabels(String seatLabels) { this.seatLabels = seatLabels; }

    public Integer getBookingCount() { return bookingCount; }
    public void setBookingCount(Integer bookingCount) { this.bookingCount = bookingCount; }

    public LocalDateTime getSnapshotCreatedAt() { return snapshotCreatedAt; }
    public void setSnapshotCreatedAt(LocalDateTime snapshotCreatedAt) { this.snapshotCreatedAt = snapshotCreatedAt; }

    /**
     * JSON shape compatible with the live {@code Show}: the customer UI reads
     * {@code show.movie} and {@code show.theatre}, so the snapshot exposes the
     * same nested structure while it is rendered from immutable columns.
     */
    public MovieView getMovie() {
        return new MovieView(
                movieId,
                movieTitle,
                moviePosterUrl,
                movieLanguage,
                movieGenre,
                movieDuration,
                movieReleaseDate);
    }

    public TheatreView getTheatre() {
        return new TheatreView(
                theatreId,
                theatreName,
                new LocationView(theatreCity, theatreState));
    }

    public record MovieView(
            Long id,
            String title,
            String posterUrl,
            String language,
            String genre,
            Integer duration,
            LocalDate releaseDate) {
    }

    public record TheatreView(
            Long id,
            String name,
            LocationView location) {
    }

    public record LocationView(
            String city,
            String state) {
    }
}
