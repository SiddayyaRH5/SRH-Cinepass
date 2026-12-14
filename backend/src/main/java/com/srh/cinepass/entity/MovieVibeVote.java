package com.srh.cinepass.entity;

import com.srh.cinepass.util.BusinessTime;
import jakarta.persistence.*;
import java.time.LocalDateTime;

@Entity
@Table(name = "movie_vibe_votes",
        uniqueConstraints = @UniqueConstraint(name = "uk_movie_vibe_user_movie", columnNames = {"user_id", "movie_id"}),
        indexes = {
            @Index(name = "idx_movie_vibe_movie_verdict", columnList = "movie_id,verdict"),
            @Index(name = "idx_movie_vibe_booking", columnList = "booking_id")
        })
public class MovieVibeVote {
    @Id @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;
    @Column(name = "movie_id", nullable = false)
    private Long movieId;
    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "user_id", nullable = false)
    private User user;
    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "booking_id", nullable = false)
    private Booking booking;
    @Column(nullable = false, length = 20)
    private String verdict;
    @Column(name = "review_text", nullable = false, length = 2000)
    private String reviewText;
    @Column(name = "created_at", nullable = false, updatable = false)
    private LocalDateTime createdAt;
    @Column(name = "updated_at", nullable = false)
    private LocalDateTime updatedAt;

    @PrePersist void onCreate() {
        LocalDateTime now = BusinessTime.now();
        if (createdAt == null) createdAt = now;
        if (updatedAt == null) updatedAt = now;
    }
    @PreUpdate void onUpdate() { updatedAt = BusinessTime.now(); }
    public Long getId() { return id; }
    public Long getMovieId() { return movieId; }
    public void setMovieId(Long movieId) { this.movieId = movieId; }
    public User getUser() { return user; }
    public void setUser(User user) { this.user = user; }
    public Booking getBooking() { return booking; }
    public void setBooking(Booking booking) { this.booking = booking; }
    public String getReviewText() { return reviewText; }
    public void setReviewText(String reviewText) { this.reviewText = reviewText; }
    public String getVerdict() { return verdict; }
    public void setVerdict(String verdict) { this.verdict = verdict; }
    public LocalDateTime getCreatedAt() { return createdAt; }
    public LocalDateTime getUpdatedAt() { return updatedAt; }
}