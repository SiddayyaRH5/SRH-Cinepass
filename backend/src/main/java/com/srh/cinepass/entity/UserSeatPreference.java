package com.srh.cinepass.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import jakarta.persistence.UniqueConstraint;

import java.time.LocalDateTime;

/**
 * Explicit seat-viewing preferences supplied by a customer.
 *
 * <p>Stored per authenticated user. Used to pre-fill the seat suggester
 * preference panel. Accessibility preference is stored as a simple boolean
 * only; no medical or sensitive accessibility details are ever recorded.</p>
 */
@Entity
@Table(
        name = "user_seat_preferences",
        uniqueConstraints = @UniqueConstraint(
                name = "uk_user_seat_preferences_user",
                columnNames = "user_id"))
public class UserSeatPreference {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "user_id", nullable = false)
    private Long userId;

    @Column(name = "preferred_viewing_area", length = 50)
    private String preferredViewingArea;

    @Column(name = "preferred_seat_category", length = 50)
    private String preferredSeatCategory;

    @Column(name = "budget_preference")
    private Double budgetPreference;

    @Column(name = "group_seating_preference", nullable = false)
    private Boolean groupSeatingPreference = false;

    @Column(name = "accessibility_needed", nullable = false)
    private Boolean accessibilityNeeded = false;

    @Column(name = "created_at", nullable = false)
    private LocalDateTime createdAt;

    @Column(name = "updated_at", nullable = false)
    private LocalDateTime updatedAt;

    public UserSeatPreference() {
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

    public String getPreferredViewingArea() {
        return preferredViewingArea;
    }

    public void setPreferredViewingArea(String preferredViewingArea) {
        this.preferredViewingArea = preferredViewingArea;
    }

    public String getPreferredSeatCategory() {
        return preferredSeatCategory;
    }

    public void setPreferredSeatCategory(String preferredSeatCategory) {
        this.preferredSeatCategory = preferredSeatCategory;
    }

    public Double getBudgetPreference() {
        return budgetPreference;
    }

    public void setBudgetPreference(Double budgetPreference) {
        this.budgetPreference = budgetPreference;
    }

    public Boolean getGroupSeatingPreference() {
        return groupSeatingPreference;
    }

    public void setGroupSeatingPreference(Boolean groupSeatingPreference) {
        this.groupSeatingPreference = groupSeatingPreference;
    }

    public Boolean getAccessibilityNeeded() {
        return accessibilityNeeded;
    }

    public void setAccessibilityNeeded(Boolean accessibilityNeeded) {
        this.accessibilityNeeded = accessibilityNeeded;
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
