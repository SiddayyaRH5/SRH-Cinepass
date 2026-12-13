package com.srh.cinepass.controller;

import com.srh.cinepass.dto.AppleSocialLoginRequest;
import com.srh.cinepass.dto.GoogleSocialLoginRequest;
import com.srh.cinepass.dto.LoginResponse;
import com.srh.cinepass.exception.RateLimitExceededException;
import com.srh.cinepass.service.ActionRateLimiter;
import com.srh.cinepass.service.SocialAuthService;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.Map;

@RestController
@RequestMapping("/api/auth/oauth")
public class SocialAuthController {

    private final SocialAuthService socialAuthService;
    private final ActionRateLimiter rateLimiter;

    public SocialAuthController(SocialAuthService socialAuthService, ActionRateLimiter rateLimiter) {
        this.socialAuthService = socialAuthService;
        this.rateLimiter = rateLimiter;
    }

    @PostMapping("/google")
    public ResponseEntity<?> google(@RequestBody GoogleSocialLoginRequest request, HttpServletRequest httpRequest) {
        rateLimiter.checkLogin("oauth-google|" + remoteAddress(httpRequest));
        try {
            LoginResponse response = socialAuthService.loginWithGoogle(request);
            return ResponseEntity.ok(response);
        } catch (SocialAuthService.AccountLinkRequiredException e) {
            return ResponseEntity.status(409).body(Map.of(
                    "code", "ACCOUNT_LINK_REQUIRED",
                    "message", e.getMessage()
            ));
        } catch (IllegalStateException e) {
            return ResponseEntity.status(503).body(Map.of("message", e.getMessage()));
        } catch (IllegalArgumentException e) {
            return ResponseEntity.badRequest().body(Map.of("message", safeMessage(e.getMessage(), "Google authentication failed.")));
        } catch (Exception e) {
            return ResponseEntity.badRequest().body(Map.of("message", "Google authentication failed."));
        }
    }

    @PostMapping("/apple")
    public ResponseEntity<?> apple(@RequestBody AppleSocialLoginRequest request, HttpServletRequest httpRequest) {
        rateLimiter.checkLogin("oauth-apple|" + remoteAddress(httpRequest));
        try {
            LoginResponse response = socialAuthService.loginWithApple(request);
            return ResponseEntity.ok(response);
        } catch (SocialAuthService.AccountLinkRequiredException e) {
            return ResponseEntity.status(409).body(Map.of(
                    "code", "ACCOUNT_LINK_REQUIRED",
                    "message", e.getMessage()
            ));
        } catch (IllegalStateException e) {
            return ResponseEntity.status(503).body(Map.of("message", e.getMessage()));
        } catch (IllegalArgumentException e) {
            return ResponseEntity.badRequest().body(Map.of("message", safeMessage(e.getMessage(), "Apple authentication failed.")));
        } catch (Exception e) {
            return ResponseEntity.badRequest().body(Map.of("message", "Apple authentication failed."));
        }
    }

    @ExceptionHandler(RateLimitExceededException.class)
    public ResponseEntity<?> rateLimited(RateLimitExceededException exception) {
        return ResponseEntity.status(429)
                .body(Map.of("message", "Too many attempts. Please try again shortly."));
    }

    private String remoteAddress(HttpServletRequest request) {
        String forwarded = request.getHeader("X-Forwarded-For");
        if (forwarded != null && !forwarded.isBlank()) {
            return forwarded.split(",")[0].trim();
        }
        return request.getRemoteAddr() == null ? "unknown" : request.getRemoteAddr();
    }

    private String safeMessage(String message, String fallback) {
        if (message == null || message.isBlank()) return fallback;
        // Do not leak internal verification details.
        String m = message.trim();
        if (m.toLowerCase().contains("jwks") || m.toLowerCase().contains("fetch provider") || m.toLowerCase().contains("key")) {
            return fallback;
        }
        return m;
    }
}
