package com.srh.cinepass.controller;

import com.srh.cinepass.dto.MovieReviewDtos.*;
import com.srh.cinepass.entity.User;
import com.srh.cinepass.service.MovieReviewService;
import jakarta.validation.Valid;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

import java.util.List;

@RestController
@RequestMapping("/api/admin/reviews")
public class AdminMovieReviewController {

    private final MovieReviewService reviewService;

    public AdminMovieReviewController(MovieReviewService reviewService) {
        this.reviewService = reviewService;
    }

    @GetMapping
    public ReviewPage queue(
            @RequestParam(defaultValue = "PENDING") String status,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "25") int size) {
        return reviewService.moderationQueue(status, page, size);
    }

    @PatchMapping("/{reviewId}")
    public ReviewView moderate(
            @PathVariable Long reviewId,
            @Valid @RequestBody ModerationRequest request,
            @AuthenticationPrincipal User admin) {
        return reviewService.moderate(reviewId, request, admin);
    }

    @GetMapping("/reports")
    public ReviewReportPage reports(
            @RequestParam(defaultValue = "OPEN") String status,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "25") int size) {
        return reviewService.reports(status, page, size);
    }

    @PatchMapping("/reports/{reportId}")
    public void resolveReport(
            @PathVariable Long reportId,
            @Valid @RequestBody ReportModerationRequest request,
            @AuthenticationPrincipal User admin) {
        reviewService.resolveReport(reportId, request, admin);
    }
}
