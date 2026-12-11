package com.srh.cinepass.dto;

import java.util.List;

/**
 * Request body for saving user seat preferences.
 */
public class UserSeatPreferenceRequest {

    private String preferredViewingArea;
    private String preferredSeatCategory;
    private Double budgetPreference;
    private Boolean groupSeatingPreference;
    private Boolean accessibilityNeeded;

    public UserSeatPreferenceRequest() {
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
}
