package com.srh.cinepass.dto;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

import java.time.LocalDateTime;
import java.util.List;

public final class MovieReviewDtos {

    private MovieReviewDtos() {
    }

    public record ReviewRequest(
            @NotNull @Min(1) @Max(5) Integer overallRating,
            @Min(1) @Max(5) Integer storyRating,
            @Min(1) @Max(5) Integer actingRating,
            @Min(1) @Max(5) Integer directionRating,
            @Min(1) @Max(5) Integer visualsRating,
            @Min(1) @Max(5) Integer musicRating,
            @Size(max = 2000) String reviewText,
            boolean spoiler,
            Long bookingId,
            boolean verifiedAttendance) {
    }

    public record ReviewView(
            Long id,
            Long movieId,
            Long bookingId,
            String authorName,
            Integer overallRating,
            Integer storyRating,
            Integer actingRating,
            Integer directionRating,
            Integer visualsRating,
            Integer musicRating,
            String reviewText,
            boolean spoiler,
            boolean verifiedAttendance,
            String status,
            long helpfulCount,
            boolean helpfulByCurrentUser,
            boolean ownReview,
            LocalDateTime createdAt,
            LocalDateTime updatedAt) {
    }

    public record ReviewPage(
            List<ReviewView> reviews,
            int page,
            int size,
            long totalElements,
            int totalPages) {
    }

    public record ReviewReportPage(
            List<ReviewReportView> reports,
            int page,
            int size,
            long totalElements,
            int totalPages) {
    }

    public record ReviewSummary(
            long reviewCount,
            double averageRating,
            Double storyRating,
            Double actingRating,
            Double directionRating,
            Double visualsRating,
            Double musicRating,
            long verifiedReviewCount,
            long generalReviewCount,
            Double verifiedAverageRating,
            Double generalAverageRating) {
    }

    public record ReviewEligibility(
            Long bookingId,
            String movieTitle,
            String theatreName,
            LocalDateTime showTime,
            LocalDateTime showEndTime) {
    }

    public record ReportRequest(
            @NotBlank
            @Pattern(regexp = "SPAM|HARASSMENT|HATE_SPEECH|SPOILER|INAPPROPRIATE|OTHER")
            String reason,
            @Size(max = 500) String details) {
    }

    public record ModerationRequest(
            @NotBlank
            @Pattern(regexp = "PUBLISHED|HIDDEN|REJECTED")
            String status,
            @Size(max = 500) String reason) {
    }

    public record ReportModerationRequest(
            @NotBlank
            @Pattern(regexp = "REVIEWED|DISMISSED")
            String status) {
    }

    public record ReviewReportView(
            Long id,
            Long reviewId,
            Long movieId,
            String reviewText,
            String reporterName,
            String reason,
            String details,
            String status,
            LocalDateTime createdAt) {
    }
}
