package com.srh.cinepass.controller;

import com.srh.cinepass.dto.MovieVibeDtos.*;
import java.util.List;
import com.srh.cinepass.entity.User;
import com.srh.cinepass.service.MovieVibeService;
import jakarta.validation.Valid;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/vibes/movies")
public class MovieVibeController {
    private final MovieVibeService vibeService;
    public MovieVibeController(MovieVibeService vibeService) { this.vibeService = vibeService; }

    @GetMapping("/{movieId}")
    public VibeSummary summary(@PathVariable Long movieId, @AuthenticationPrincipal User viewer) {
        return vibeService.summary(movieId, viewer);
    }

    @GetMapping("/mine")
    public List<MyVibeReview> myReviews(@AuthenticationPrincipal User user) {
        return vibeService.myReviews(user);
    }

    @PostMapping("/{movieId}")
    public VibeSummary vote(@PathVariable Long movieId, @Valid @RequestBody VibeVoteRequest request,
            @AuthenticationPrincipal User user) {
        return vibeService.vote(movieId, request, user);
    }
}