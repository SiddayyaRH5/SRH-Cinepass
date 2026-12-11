package com.srh.cinepass.repository;

public interface MovieReviewSummaryProjection {
    Long getReviewCount();
    Double getAverageRating();
    Double getStoryRating();
    Double getActingRating();
    Double getDirectionRating();
    Double getVisualsRating();
    Double getMusicRating();
    Long getVerifiedReviewCount();
    Long getGeneralReviewCount();
    Double getVerifiedAverageRating();
    Double getGeneralAverageRating();
}
