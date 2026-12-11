package com.srh.cinepass.entity;

import com.srh.cinepass.util.BusinessTime;
import jakarta.persistence.*;

import java.time.LocalDateTime;

@Entity
@Table(
        name = "movie_review_votes",
        uniqueConstraints = @UniqueConstraint(
                name = "uk_movie_review_vote_user",
                columnNames = {"review_id", "user_id"}),
        indexes = @Index(name = "idx_movie_review_vote_user", columnList = "user_id"))
public class MovieReviewVote {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "review_id", nullable = false)
    private MovieReview review;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "user_id", nullable = false)
    private User user;

    @Column(name = "created_at", nullable = false, updatable = false)
    private LocalDateTime createdAt;

    @PrePersist
    void onCreate() {
        if (createdAt == null) createdAt = BusinessTime.now();
    }

    public Long getId() { return id; }
    public MovieReview getReview() { return review; }
    public void setReview(MovieReview review) { this.review = review; }
    public User getUser() { return user; }
    public void setUser(User user) { this.user = user; }
    public LocalDateTime getCreatedAt() { return createdAt; }
}
