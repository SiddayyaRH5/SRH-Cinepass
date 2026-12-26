package com.srh.cinepass.controller;

import com.srh.cinepass.dto.InteractionRequest;
import com.srh.cinepass.dto.InteractionStateView;
import com.srh.cinepass.dto.PreferenceRequest;
import com.srh.cinepass.dto.PreferenceView;
import com.srh.cinepass.dto.RecommendationHomeView;
import com.srh.cinepass.dto.RecommendationItem;
import com.srh.cinepass.dto.RecommendationOptionsView;
import com.srh.cinepass.entity.User;
import com.srh.cinepass.service.RecommendationService;

import jakarta.validation.Valid;

import org.springframework.cache.annotation.Cacheable;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

import java.util.List;

/**
 * Customer recommendation API.
 *
 * <p>The user identity always comes from the verified JWT principal. No
 * endpoint accepts a user id, so a customer can never read or change another
 * customer's preferences or interaction history.</p>
 */
@RestController
@RequestMapping("/api/recommendations")
public class RecommendationController {

    private final RecommendationService recommendationService;

    public RecommendationController(RecommendationService recommendationService) {
        this.recommendationService = recommendationService;
    }

    /**
     * The complete homepage payload. Anonymous callers receive public rows
     * and catalogue options so the homepage still works before sign-in.
     */
    @GetMapping("/home")
    public RecommendationHomeView home(
            @AuthenticationPrincipal User user,
            @RequestParam(defaultValue = "12") int limit) {

        return recommendationService.home(
                user == null ? null : user.getId(),
                limit);
    }

    @GetMapping("/for-you")
    public List<RecommendationItem> forYou(
            @AuthenticationPrincipal User user,
            @RequestParam(defaultValue = "12") int limit) {

        return recommendationService.forYou(requireUser(user).getId(), limit);
    }

    @GetMapping("/similar/{movieId}")
    public List<RecommendationItem> similar(
            @AuthenticationPrincipal User user,
            @PathVariable Long movieId,
            @RequestParam(defaultValue = "12") int limit) {

        return recommendationService.similar(
                movieId,
                user == null ? null : user.getId(),
                limit);
    }

    @GetMapping("/trending")
    public List<RecommendationItem> trending(
            @RequestParam(defaultValue = "12") int limit) {

        return recommendationService.trending(limit);
    }

    @GetMapping("/genres")
    @Cacheable(value = "genres", key = "'options'", unless = "#result == null")
    public RecommendationOptionsView genres() {
        return recommendationService.options();
    }

    @GetMapping("/preferences")
    public PreferenceView preferences(@AuthenticationPrincipal User user) {
        return recommendationService.preferences(requireUser(user).getId());
    }

    @PutMapping("/preferences")
    public PreferenceView updatePreferences(
            @AuthenticationPrincipal User user,
            @RequestBody PreferenceRequest request) {

        return recommendationService.savePreferences(
                requireUser(user).getId(),
                request);
    }

    @PostMapping("/interactions")
    public InteractionStateView recordInteraction(
            @AuthenticationPrincipal User user,
            @Valid @RequestBody InteractionRequest request) {

        return recommendationService.recordInteraction(
                requireUser(user).getId(),
                request);
    }

    @GetMapping("/interactions/{movieId}")
    public InteractionStateView interactionState(
            @AuthenticationPrincipal User user,
            @PathVariable Long movieId) {

        return recommendationService.interactionState(
                requireUser(user).getId(),
                movieId);
    }

    @GetMapping("/watchlist")
    public List<RecommendationItem> watchlist(
            @AuthenticationPrincipal User user,
            @RequestParam(defaultValue = "30") int limit) {

        return recommendationService.watchlist(
                requireUser(user).getId(),
                limit);
    }

    private static User requireUser(User user) {

        if (user == null) {
            throw new ResponseStatusException(
                    HttpStatus.UNAUTHORIZED,
                    "Authentication is required");
        }

        return user;
    }
}
