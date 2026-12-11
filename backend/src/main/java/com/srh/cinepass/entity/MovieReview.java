package com.srh.cinepass.entity;

import com.srh.cinepass.util.BusinessTime;
import jakarta.persistence.*;

import java.time.LocalDateTime;

@Entity
@Table(
        name = "movie_reviews",
        uniqueConstraints = @UniqueConstraint(
                name = "uk_movie_review_user_movie",
                columnNames = {"user_id", "movie_id"}),
        indexes = {
                @Index(name = "idx_movie_review_public", columnList = "movie_id,status,created_at"),
                @Index(name = "idx_movie_review_user", columnList = "user_id,created_at"),
                @Index(name = "idx_movie_review_booking", columnList = "booking_id")
        })
public class MovieReview {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "movie_id", nullable = false)
    private Long movieId;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "user_id", nullable = false)
    private User user;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "booking_id")
    private Booking booking;

    @Column(name = "overall_rating", nullable = false)
    private Integer overallRating;

    @Column(name = "story_rating")
    private Integer storyRating;

    @Column(name = "acting_rating")
    private Integer actingRating;

    @Column(name = "direction_rating")
    private Integer directionRating;

    @Column(name = "visuals_rating")
    private Integer visualsRating;

    @Column(name = "music_rating")
    private Integer musicRating;

    @Column(name = "review_text", length = 2000)
    private String reviewText;

    @Column(nullable = false)
    private boolean spoiler;

    @Column(nullable = false, length = 20)
    private String status = "PENDING";

    @Column(name = "verified_attendance", nullable = false)
    private boolean verifiedAttendance;

    @Column(name = "created_at", nullable = false, updatable = false)
    private LocalDateTime createdAt;

    @Column(name = "updated_at", nullable = false)
    private LocalDateTime updatedAt;

    @PrePersist
    void onCreate() {
        LocalDateTime now = BusinessTime.now();
        if (createdAt == null) createdAt = now;
        if (updatedAt == null) updatedAt = now;
    }

    @PreUpdate
    void onUpdate() {
        updatedAt = BusinessTime.now();
    }

    public Long getId() { return id; }
    public Long getMovieId() { return movieId; }
    public void setMovieId(Long movieId) { this.movieId = movieId; }
    public User getUser() { return user; }
    public void setUser(User user) { this.user = user; }
    public Booking getBooking() { return booking; }
    public void setBooking(Booking booking) { this.booking = booking; }
    public Integer getOverallRating() { return overallRating; }
    public void setOverallRating(Integer overallRating) { this.overallRating = overallRating; }
    public Integer getStoryRating() { return storyRating; }
    public void setStoryRating(Integer storyRating) { this.storyRating = storyRating; }
    public Integer getActingRating() { return actingRating; }
    public void setActingRating(Integer actingRating) { this.actingRating = actingRating; }
    public Integer getDirectionRating() { return directionRating; }
    public void setDirectionRating(Integer directionRating) { this.directionRating = directionRating; }
    public Integer getVisualsRating() { return visualsRating; }
    public void setVisualsRating(Integer visualsRating) { this.visualsRating = visualsRating; }
    public Integer getMusicRating() { return musicRating; }
    public void setMusicRating(Integer musicRating) { this.musicRating = musicRating; }
    public String getReviewText() { return reviewText; }
    public void setReviewText(String reviewText) { this.reviewText = reviewText; }
    public boolean isSpoiler() { return spoiler; }
    public void setSpoiler(boolean spoiler) { this.spoiler = spoiler; }
    public String getStatus() { return status; }
    public void setStatus(String status) { this.status = status; }
    public boolean isVerifiedAttendance() { return verifiedAttendance; }
    public void setVerifiedAttendance(boolean verifiedAttendance) { this.verifiedAttendance = verifiedAttendance; }
    public LocalDateTime getCreatedAt() { return createdAt; }
    public LocalDateTime getUpdatedAt() { return updatedAt; }
}
