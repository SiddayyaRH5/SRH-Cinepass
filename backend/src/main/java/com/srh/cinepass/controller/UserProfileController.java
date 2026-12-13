package com.srh.cinepass.controller;

import com.srh.cinepass.dto.UserProfileDtos.AccountDeletionRequest;
import com.srh.cinepass.dto.UserProfileDtos.PasswordChangeRequest;
import com.srh.cinepass.dto.UserProfileDtos.ProfileUpdateRequest;
import com.srh.cinepass.dto.UserProfileDtos.ProfileView;
import com.srh.cinepass.entity.User;
import com.srh.cinepass.exception.RateLimitExceededException;
import com.srh.cinepass.service.ActionRateLimiter;
import com.srh.cinepass.service.UserProfileService;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;

import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;

import java.util.Map;

/**
 * Self-service endpoints for the signed-in customer's own account.
 *
 * <p>There is deliberately no target user id in any path or body: the account
 * always comes from the authenticated principal.</p>
 */
@RestController
@RequestMapping("/api/users/me")
public class UserProfileController {

    private final UserProfileService profileService;
    private final ActionRateLimiter rateLimiter;

    public UserProfileController(
            UserProfileService profileService,
            ActionRateLimiter rateLimiter) {
        this.profileService = profileService;
        this.rateLimiter = rateLimiter;
    }

    @GetMapping
    public ProfileView profile(Authentication authentication) {
        return profileService.profile(principal(authentication));
    }

    @PutMapping
    public ProfileView update(
            @Valid @RequestBody ProfileUpdateRequest request,
            Authentication authentication) {
        return profileService.updateProfile(principal(authentication), request);
    }

    @PostMapping("/password")
    public ResponseEntity<Map<String, String>> changePassword(
            @Valid @RequestBody PasswordChangeRequest request,
            Authentication authentication,
            HttpServletRequest httpRequest) {
        User user = principal(authentication);
        rateLimiter.checkLogin("profile-password|" + user.getId() + "|" + remoteAddress(httpRequest));
        profileService.changePassword(user, request);
        return ResponseEntity.ok(Map.of(
                "message", "Password changed. Sign in again with your new password."));
    }

    @DeleteMapping
    public ResponseEntity<Map<String, String>> deleteAccount(
            @Valid @RequestBody AccountDeletionRequest request,
            Authentication authentication,
            HttpServletRequest httpRequest) {
        User user = principal(authentication);
        rateLimiter.checkLogin("profile-delete|" + user.getId() + "|" + remoteAddress(httpRequest));
        profileService.deleteAccount(user, request);
        return ResponseEntity.ok(Map.of(
                "message", "Your account has been closed and your session has ended."));
    }

    private User principal(Authentication authentication) {
        if (authentication == null || !(authentication.getPrincipal() instanceof User user)) {
            throw new org.springframework.web.server.ResponseStatusException(
                    org.springframework.http.HttpStatus.UNAUTHORIZED, "Authentication is required.");
        }
        return user;
    }

    private String remoteAddress(HttpServletRequest request) {
        String forwarded = request.getHeader("X-Forwarded-For");
        if (forwarded != null && !forwarded.isBlank()) {
            return forwarded.split(",")[0].trim();
        }
        return request.getRemoteAddr() == null ? "unknown" : request.getRemoteAddr();
    }

    @ExceptionHandler(RateLimitExceededException.class)
    public ResponseEntity<Map<String, String>> rateLimited(RateLimitExceededException exception) {
        return ResponseEntity.status(429)
                .body(Map.of("message", "Too many attempts. Please try again shortly."));
    }
}
