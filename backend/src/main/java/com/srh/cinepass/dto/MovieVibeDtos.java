package com.srh.cinepass.dto;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import java.util.List;

public final class MovieVibeDtos {
    private MovieVibeDtos() {}
    public record VibeVoteRequest(
            @NotNull Long bookingId,
            @NotNull @Pattern(regexp = "SKIP|TIMEPASS|GO_FOR_IT|PERFECTION") String verdict) {}
    public record VibeBreakdown(String verdict, long votes, double percentage) {}
    public record VibeSummary(Long movieId, long totalVotes, List<VibeBreakdown> breakdown, String myVerdict) {}
}