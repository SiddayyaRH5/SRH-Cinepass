package com.srh.cinepass.dto;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Positive;
import java.util.List;

public final class MovieVibeDtos {
    private MovieVibeDtos() {}
    public record VibeVoteRequest(
            @NotNull @Positive Long bookingId,
            @NotNull @Pattern(regexp = "SKIP|TIMEPASS|GO_FOR_IT|PERFECTION") String verdict,
            @NotBlank @Size(max = 2000) String reviewText) {}
    public record MyVibeReview(Long id, Long movieId, String verdict, String reviewText,
            java.time.LocalDateTime createdAt, java.time.LocalDateTime updatedAt) {}
    public record VibeBreakdown(String verdict, long votes, double percentage) {}
    public record VibeSummary(Long movieId, long totalVotes, List<VibeBreakdown> breakdown, String myVerdict) {}
}