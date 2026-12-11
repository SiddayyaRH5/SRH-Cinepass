package com.srh.cinepass.controller;

import com.srh.cinepass.dto.SeatRecommendationRequest;
import com.srh.cinepass.dto.SeatRecommendationResponse;
import com.srh.cinepass.dto.UserSeatPreferenceRequest;
import com.srh.cinepass.dto.UserSeatPreferenceView;
import com.srh.cinepass.entity.User;
import com.srh.cinepass.service.SmartSeatRecommendationService;

import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

import java.util.List;

/**
 * Smart seat recommendation API.
 *
 * <p>Recommendations are advisory only. They never reserve, lock, or book
 * seats. Actual booking flows through the existing booking flow with its
 * full locking and concurrency controls.</p>
 *
 * <p>User identity always comes from the verified JWT principal. No endpoint
 * accepts a user id from the client.</p>
 */
@RestController
@RequestMapping("/api/seats")
public class SmartSeatRecommendationController {

    private final SmartSeatRecommendationService recommendationService;

    public SmartSeatRecommendationController(
            SmartSeatRecommendationService recommendationService) {

        this.recommendationService = recommendationService;
    }

    /**
     * Get seat recommendations for a show.
     *
     * <p>Preferences can be supplied as query parameters or in the request
     * body. All preferences are optional.</p>
     */
    @GetMapping("/{showId}/recommendations")
    public ResponseEntity<SeatRecommendationResponse> getRecommendations(
            @PathVariable Long showId,
            @RequestParam(required = false) Integer numberOfSeats,
            @RequestParam(required = false) String experienceType,
            @RequestParam(required = false) Double maxBudget,
            @RequestParam(required = false) String preferredSeatCategory,
            @RequestParam(required = false) Boolean accessibilityNeeded,
            @RequestParam(required = false) Boolean allowAdjacent,
            @RequestParam(required = false) Boolean allowSameRow,
            @RequestParam(required = false) Boolean allowNearby,
            @RequestParam(required = false) String preferredViewingArea,
            @AuthenticationPrincipal User user) {

        SeatRecommendationRequest request = buildRequest(
                numberOfSeats, experienceType, maxBudget, preferredSeatCategory,
                accessibilityNeeded, allowAdjacent, allowSameRow, allowNearby,
                preferredViewingArea);

        SeatRecommendationResponse response = recommendationService.recommendSeats(
                showId, request, user == null ? null : user.getId());

        if (response == null) {
            return ResponseEntity.status(HttpStatus.NOT_FOUND)
                    .body(buildEmptyResponse("No seats available for this show"));
        }

        return ResponseEntity.ok(response);
    }

    /**
     * Get the authenticated user's saved seat preferences.
     */
    @GetMapping("/preferences")
    public ResponseEntity<UserSeatPreferenceView> getPreferences(
            @AuthenticationPrincipal User user) {

        if (user == null) {
            throw new ResponseStatusException(
                    HttpStatus.UNAUTHORIZED, "Authentication is required");
        }

        UserSeatPreferenceView preferences =
                recommendationService.getPreferences(user.getId());

        return ResponseEntity.ok(preferences);
    }

    /**
     * Save or update the authenticated user's seat preferences.
     */
    @PutMapping("/preferences")
    public ResponseEntity<UserSeatPreferenceView> savePreferences(
            @AuthenticationPrincipal User user,
            @RequestBody UserSeatPreferenceRequest request) {

        if (user == null) {
            throw new ResponseStatusException(
                    HttpStatus.UNAUTHORIZED, "Authentication is required");
        }

        UserSeatPreferenceView preferences =
                recommendationService.savePreferences(user.getId(), request);

        return ResponseEntity.ok(preferences);
    }

    private SeatRecommendationRequest buildRequest(
            Integer numberOfSeats,
            String experienceType,
            Double maxBudget,
            String preferredSeatCategory,
            Boolean accessibilityNeeded,
            Boolean allowAdjacent,
            Boolean allowSameRow,
            Boolean allowNearby,
            String preferredViewingArea) {

        SeatRecommendationRequest request = new SeatRecommendationRequest();
        request.setNumberOfSeats(numberOfSeats);
        request.setExperienceType(experienceType);
        request.setMaxBudget(maxBudget);
        request.setPreferredSeatCategory(preferredSeatCategory);
        request.setAccessibilityNeeded(accessibilityNeeded);
        request.setAllowAdjacent(allowAdjacent);
        request.setAllowSameRow(allowSameRow);
        request.setAllowNearby(allowNearby);
        request.setPreferredViewingArea(preferredViewingArea);
        return request;
    }

    private SeatRecommendationResponse buildEmptyResponse(String message) {
        return new SeatRecommendationResponse(
                "BEST_AVAILABLE",
                0.0,
                List.of(),
                0.0,
                "INR",
                message,
                List.of(),
                List.of("No seats available for this show"),
                "0:0"
        );
    }
}
