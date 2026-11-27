package com.srh.cinepass.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Index;
import jakarta.persistence.Table;
import jakarta.persistence.UniqueConstraint;

import java.time.LocalDateTime;

/**
 * One customer's relationship with one movie.
 *
 * <p>There is at most one row per {@code (user, movie, type)} combination.
 * That unique constraint is the idempotency key: repeating a like, a
 * watchlist add or a view can never create a duplicate row.</p>
 *
 * <p>The user and movie are stored as identifiers rather than JPA
 * associations on purpose. A recommendation is a lightweight preference
 * record, and deleting a movie must never cascade into a customer's history
 * (movies with history are archived, not deleted, but the identifier model
 * keeps this table independent either way).</p>
 */
@Entity
@Table(
        name = "movie_interactions",
        uniqueConstraints = @UniqueConstraint(
                name = "uk_movie_interactions_user_movie_type",
                columnNames = {"user_id", "movie_id", "interaction_type"}),
        indexes = {
                @Index(name = "idx_movie_interactions_user", columnList = "user_id"),
                @Index(name = "idx_movie_interactions_movie", columnList = "movie_id"),
                @Index(name = "idx_movie_interactions_type", columnList = "interaction_type"),
                @Index(name = "idx_movie_interactions_user_type", columnList = "user_id, interaction_type"),
                @Index(name = "idx_movie_interactions_movie_type", columnList = "movie_id, interaction_type"),
                @Index(name = "idx_movie_interactions_type_updated", columnList = "interaction_type, updated_at")
        })
public class MovieInteraction {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "user_id", nullable = false)
    private Long userId;

    @Column(name = "movie_id", nullable = false)
    private Long movieId;

    @Enumerated(EnumType.STRING)
    @Column(name = "interaction_type", nullable = false, length = 20)
    private InteractionType interactionType;

    @Column(name = "view_count", nullable = false)
    private int viewCount;

    @Column(name = "created_at", nullable = false)
    private LocalDateTime createdAt;

    @Column(name = "updated_at", nullable = false)
    private LocalDateTime updatedAt;

    public MovieInteraction() {
    }

    public Long getId() {
        return id;
    }

    public void setId(Long id) {
        this.id = id;
    }

    public Long getUserId() {
        return userId;
    }

    public void setUserId(Long userId) {
        this.userId = userId;
    }

    public Long getMovieId() {
        return movieId;
    }

    public void setMovieId(Long movieId) {
        this.movieId = movieId;
    }

    public InteractionType getInteractionType() {
        return interactionType;
    }

    public void setInteractionType(InteractionType interactionType) {
        this.interactionType = interactionType;
    }

    public int getViewCount() {
        return viewCount;
    }

    public void setViewCount(int viewCount) {
        this.viewCount = viewCount;
    }

    public LocalDateTime getCreatedAt() {
        return createdAt;
    }

    public void setCreatedAt(LocalDateTime createdAt) {
        this.createdAt = createdAt;
    }

    public LocalDateTime getUpdatedAt() {
        return updatedAt;
    }

    public void setUpdatedAt(LocalDateTime updatedAt) {
        this.updatedAt = updatedAt;
    }
}
