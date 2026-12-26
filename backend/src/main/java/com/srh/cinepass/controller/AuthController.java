package com.srh.cinepass.controller;

import com.srh.cinepass.dto.LoginRequest;
import com.srh.cinepass.dto.LoginResponse;
import com.srh.cinepass.entity.User;
import com.srh.cinepass.exception.RateLimitExceededException;
import com.srh.cinepass.filter.JwtAuthenticationFilter;
import com.srh.cinepass.service.ActionRateLimiter;
import com.srh.cinepass.service.AuthService;

import jakarta.servlet.http.HttpServletRequest;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpHeaders;
import org.springframework.http.ResponseCookie;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;

import org.springframework.web.bind.annotation.*;

import java.time.Duration;
import java.util.Map;

@RestController
@RequestMapping("/api/auth")
public class AuthController {

    private static final Duration SESSION_COOKIE_MAX_AGE = Duration.ofHours(24);

    private final AuthService authService;
    private final ActionRateLimiter rateLimiter;

    @Value("${app.auth.cookie.enabled:true}")
    private boolean cookieEnabled = true;

    @Value("${app.auth.cookie.secure:true}")
    private boolean cookieSecure = true;

    @Value("${app.auth.cookie.same-site:None}")
    private String cookieSameSite = "None";

    public AuthController(AuthService authService, ActionRateLimiter rateLimiter) {
        this.authService = authService;
        this.rateLimiter = rateLimiter;
    }

    // ============================
    // NORMAL LOGIN
    // ============================

    @PostMapping("/login")
    public ResponseEntity<?> login(
            @RequestBody LoginRequest request,
            HttpServletRequest httpRequest) {

        if (request == null) {
            return ResponseEntity
                    .badRequest()
                    .body(Map.of("message", "Email and password are required"));
        }

        String identity = (request.getEmail() == null ? "" : request.getEmail().trim().toLowerCase())
                + "|" + remoteAddress(httpRequest);
        rateLimiter.checkLogin(identity);

        try {
            LoginResponse response = authService.login(request);

            ResponseEntity.BodyBuilder builder = ResponseEntity.ok();
            if (cookieEnabled && response.getToken() != null && !response.getToken().isBlank()) {
                builder.header(
                        HttpHeaders.SET_COOKIE,
                        buildSessionCookieHeader(
                                response.getToken(),
                                cookieSecure,
                                cookieSameSite,
                                SESSION_COOKIE_MAX_AGE));
            }
            return builder.body(response);

        } catch (Exception e) {
            return ResponseEntity
                    .status(401)
                    .body(Map.of("message", "Invalid email or password"));
        }
    }

    // ============================
    // LOGOUT (clears HttpOnly session cookie)
    // ============================

    @PostMapping("/logout")
    public ResponseEntity<?> logout() {
        return ResponseEntity.ok()
                .header(
                        HttpHeaders.SET_COOKIE,
                        buildSessionCookieHeader("", cookieSecure, cookieSameSite, Duration.ZERO))
                .body(Map.of("message", "Signed out"));
    }

    // ============================
    // CURRENT LOGGED-IN USER
    // ============================

    @GetMapping("/me")
    public ResponseEntity<?> getCurrentUser(
            Authentication authentication) {

        if (authentication == null ||
                !authentication.isAuthenticated()) {

            return ResponseEntity
                    .status(401)
                    .body(Map.of("message", "Authentication required"));
        }

        User user =
                (User) authentication.getPrincipal();

        return ResponseEntity.ok(
                new LoginResponse(
                        null,
                        user.getId(),
                        user.getName(),
                        user.getEmail(),
                        user.getRole()
                )
        );
    }

    public static String buildSessionCookieHeader(
            String value,
            boolean secure,
            String sameSite,
            Duration maxAge) {

        String normalizedSameSite =
                (sameSite == null || sameSite.isBlank()) ? "Lax" : sameSite.trim();

        ResponseCookie cookie = ResponseCookie
                .from(JwtAuthenticationFilter.SESSION_COOKIE_NAME, value == null ? "" : value)
                .httpOnly(true)
                .secure(secure)
                .path("/")
                .sameSite(normalizedSameSite)
                .maxAge(maxAge == null ? Duration.ZERO : maxAge)
                .build();

        String header = cookie.toString();
        // Partitioned (CHIPS) allows SameSite=None cookies in sandboxed/embedded contexts.
        if (secure && "None".equalsIgnoreCase(normalizedSameSite) && !header.contains("Partitioned")) {
            header = header + "; Partitioned";
        }
        return header;
    }

    private String remoteAddress(HttpServletRequest request) {
        String forwarded = request.getHeader("X-Forwarded-For");
        if (forwarded != null && !forwarded.isBlank()) {
            return forwarded.split(",")[0].trim();
        }
        return request.getRemoteAddr() == null ? "unknown" : request.getRemoteAddr();
    }

    @ExceptionHandler(RateLimitExceededException.class)
    public ResponseEntity<?> rateLimited(RateLimitExceededException exception) {
        return ResponseEntity.status(429)
                .body(Map.of("message", "Too many attempts. Please try again shortly."));
    }
}