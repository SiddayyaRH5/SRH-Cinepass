package com.srh.cinepass.controller;

import com.srh.cinepass.dto.GoogleSocialLoginRequest;
import com.srh.cinepass.dto.LoginResponse;
import com.srh.cinepass.exception.RateLimitExceededException;
import com.srh.cinepass.service.ActionRateLimiter;
import com.srh.cinepass.service.SocialAuthService;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpHeaders;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.time.Duration;
import java.util.Map;

@RestController
@RequestMapping("/api/auth/oauth")
public class SocialAuthController {

    private final SocialAuthService socialAuthService;
    private final ActionRateLimiter rateLimiter;

    @Value("${app.auth.cookie.enabled:true}")
    private boolean cookieEnabled = true;

    @Value("${app.auth.cookie.secure:true}")
    private boolean cookieSecure = true;

    @Value("${app.auth.cookie.same-site:None}")
    private String cookieSameSite = "None";

    public SocialAuthController(SocialAuthService socialAuthService, ActionRateLimiter rateLimiter) {
        this.socialAuthService = socialAuthService;
        this.rateLimiter = rateLimiter;
    }

    @PostMapping("/google")
    public ResponseEntity<?> google(@RequestBody GoogleSocialLoginRequest request, HttpServletRequest httpRequest) {
        rateLimiter.checkLogin("oauth-google|" + remoteAddress(httpRequest));
        try {
            LoginResponse response = socialAuthService.loginWithGoogle(request);
            ResponseEntity.BodyBuilder builder = ResponseEntity.ok();
            if (cookieEnabled && response.getToken() != null && !response.getToken().isBlank()) {
                builder.header(
                        HttpHeaders.SET_COOKIE,
                        AuthController.buildSessionCookieHeader(
                                response.getToken(),
                                cookieSecure,
                                cookieSameSite,
                                Duration.ofHours(24)));
            }
            return builder.body(response);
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
