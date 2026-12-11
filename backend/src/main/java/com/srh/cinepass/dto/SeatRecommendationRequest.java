package com.srh.cinepass.dto;

import java.util.List;

/**
 * Request body for seat recommendations.
 *
 * <p>All preferences are optional. Missing values use sensible defaults so
 * users can skip preferences and receive automatic recommendations.</p>
 */
public class SeatRecommendationRequest {

    private Integer numberOfSeats;
    private String experienceType;           // BEST_OVERVIEW, BEST_VIEWING_ANGLE, BEST_BUDGET, BEST_COMFORT, BEST_FOR_GROUPS, BEST_AVAILABLE
    private Double maxBudget;
    private String preferredSeatCategory;    // STANDARD, PREMIUM (if metadata available)
    private Boolean accessibilityNeeded;
    private Boolean allowAdjacent;
    private Boolean allowSameRow;
    private Boolean allowNearby;
    private String preferredViewingArea;     // CENTER, AISLE, FRONT, BACK

    public SeatRecommendationRequest() {
    }

    public Integer getNumberOfSeats() {
        return numberOfSeats;
    }

    public void setNumberOfSeats(Integer numberOfSeats) {
        this.numberOfSeats = numberOfSeats;
    }

    public String getExperienceType() {
        return experienceType;
    }

    public void setExperienceType(String experienceType) {
        this.experienceType = experienceType;
    }

    public Double getMaxBudget() {
        return maxBudget;
    }

    public void setMaxBudget(Double maxBudget) {
        this.maxBudget = maxBudget;
    }

    public String getPreferredSeatCategory() {
        return preferredSeatCategory;
    }

    public void setPreferredSeatCategory(String preferredSeatCategory) {
        this.preferredSeatCategory = preferredSeatCategory;
    }

    public Boolean getAccessibilityNeeded() {
        return accessibilityNeeded;
    }

    public void setAccessibilityNeeded(Boolean accessibilityNeeded) {
        this.accessibilityNeeded = accessibilityNeeded;
    }

    public Boolean getAllowAdjacent() {
        return allowAdjacent;
    }

    public void setAllowAdjacent(Boolean allowAdjacent) {
        this.allowAdjacent = allowAdjacent;
    }

    public Boolean getAllowSameRow() {
        return allowSameRow;
    }

    public void setAllowSameRow(Boolean allowSameRow) {
        this.allowSameRow = allowSameRow;
    }

    public Boolean getAllowNearby() {
        return allowNearby;
    }

    public void setAllowNearby(Boolean allowNearby) {
        this.allowNearby = allowNearby;
    }

    public String getPreferredViewingArea() {
        return preferredViewingArea;
    }

    public void setPreferredViewingArea(String preferredViewingArea) {
        this.preferredViewingArea = preferredViewingArea;
    }
}
