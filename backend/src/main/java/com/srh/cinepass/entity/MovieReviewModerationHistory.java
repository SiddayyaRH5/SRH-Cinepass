package com.srh.cinepass.entity;

import com.srh.cinepass.util.BusinessTime;
import jakarta.persistence.*;

import java.time.LocalDateTime;

@Entity
@Table(
        name = "movie_review_moderation_history",
        indexes = @Index(name = "idx_movie_review_moderation_review", columnList = "review_id,created_at"))
public class MovieReviewModerationHistory {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "review_id", nullable = false)
    private MovieReview review;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "actor_user_id", nullable = false)
    private User actor;

    @Column(name = "previous_status", nullable = false, length = 20)
    private String previousStatus;

    @Column(name = "new_status", nullable = false, length = 20)
    private String newStatus;

    @Column(length = 500)
    private String reason;

    @Column(name = "created_at", nullable = false, updatable = false)
    private LocalDateTime createdAt;

    @PrePersist
    void onCreate() {
        if (createdAt == null) createdAt = BusinessTime.now();
    }

    public Long getId() { return id; }
    public MovieReview getReview() { return review; }
    public void setReview(MovieReview review) { this.review = review; }
    public User getActor() { return actor; }
    public void setActor(User actor) { this.actor = actor; }
    public String getPreviousStatus() { return previousStatus; }
    public void setPreviousStatus(String previousStatus) { this.previousStatus = previousStatus; }
    public String getNewStatus() { return newStatus; }
    public void setNewStatus(String newStatus) { this.newStatus = newStatus; }
    public String getReason() { return reason; }
    public void setReason(String reason) { this.reason = reason; }
    public LocalDateTime getCreatedAt() { return createdAt; }
}
