package com.srh.cinepass.controller;

import com.srh.cinepass.dto.MovieReviewDtos.*;
import com.srh.cinepass.entity.User;
import com.srh.cinepass.exception.RateLimitExceededException;
import com.srh.cinepass.service.MovieReviewService;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.bind.annotation.RestControllerAdvice;

import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/api/reviews")
public class MovieReviewController {

    private final MovieReviewService reviewService;

    public MovieReviewController(MovieReviewService reviewService) {
        this.reviewService = reviewService;
    }

    @GetMapping("/movies/{movieId}/summary")
    public ReviewSummary summary(@PathVariable Long movieId) {
        return reviewService.summary(movieId);
    }

    @GetMapping("/movies/{movieId}")
    public ReviewPage reviews(
            @PathVariable Long movieId,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "10") int size,
            @AuthenticationPrincipal User viewer) {
        return reviewService.publicReviews(movieId, page, size, viewer);
    }

    @GetMapping("/movies/{movieId}/mine")
    public ResponseEntity<ReviewView> myReview(
            @PathVariable Long movieId,
            @AuthenticationPrincipal User user) {
        ReviewView review = reviewService.myReview(movieId, user);
        return review == null
                ? ResponseEntity.noContent().build()
                : ResponseEntity.ok(review);
    }

    @GetMapping("/eligibility/movies/{movieId}")
    public List<ReviewEligibility> eligibility(
            @PathVariable Long movieId,
            @AuthenticationPrincipal User user) {
        return reviewService.eligibility(movieId, user);
    }

    @GetMapping("/mine")
    public ReviewPage mine(
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "10") int size,
            @AuthenticationPrincipal User user) {
        return reviewService.myReviews(user, page, size);
    }

    @PostMapping("/movies/{movieId}")
    public ResponseEntity<ReviewView> create(
            @PathVariable Long movieId,
            @Valid @RequestBody ReviewRequest request,
            @AuthenticationPrincipal User user) {
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(reviewService.create(movieId, request, user));
    }

    @PutMapping("/{reviewId}")
    public ReviewView update(
            @PathVariable Long reviewId,
            @Valid @RequestBody ReviewRequest request,
            @AuthenticationPrincipal User user) {
        return reviewService.update(reviewId, request, user);
    }

    @DeleteMapping("/{reviewId}")
    public ResponseEntity<Void> remove(
            @PathVariable Long reviewId,
            @AuthenticationPrincipal User user) {
        reviewService.remove(reviewId, user);
        return ResponseEntity.noContent().build();
    }

    @PostMapping("/{reviewId}/helpful")
    public Map<String, Boolean> toggleHelpful(
            @PathVariable Long reviewId,
            @AuthenticationPrincipal User user) {
        return Map.of("helpful", reviewService.toggleHelpful(reviewId, user));
    }

    @PostMapping("/{reviewId}/reports")
    public ResponseEntity<Void> report(
            @PathVariable Long reviewId,
            @Valid @RequestBody ReportRequest request,
            @AuthenticationPrincipal User user) {
        reviewService.report(reviewId, request, user);
        return ResponseEntity.status(HttpStatus.CREATED).build();
    }

    @RestControllerAdvice(assignableTypes = MovieReviewController.class)
    public static class Handler {

        @ExceptionHandler(RateLimitExceededException.class)
        public ResponseEntity<Map<String, String>> rateLimited(RateLimitExceededException exception) {
            return ResponseEntity.status(HttpStatus.TOO_MANY_REQUESTS)
                    .body(Map.of("message", "Too many review actions. Please try again shortly."));
        }
    }
}
