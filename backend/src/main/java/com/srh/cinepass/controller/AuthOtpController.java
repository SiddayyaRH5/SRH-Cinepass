package com.srh.cinepass.controller;

import com.srh.cinepass.dto.ApiMessageResponse;
import com.srh.cinepass.dto.EmailRequest;
import com.srh.cinepass.dto.LoginResponse;
import com.srh.cinepass.dto.PasswordResetVerifyRequest;
import com.srh.cinepass.dto.RegistrationOtpResponse;
import com.srh.cinepass.dto.SignupRequest;
import com.srh.cinepass.dto.VerifyOtpRequest;
import com.srh.cinepass.exception.OtpException;
import com.srh.cinepass.exception.RateLimitExceededException;
import com.srh.cinepass.service.ActionRateLimiter;
import com.srh.cinepass.service.EmailOtpService;

import jakarta.servlet.http.HttpServletRequest;

import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.Locale;
import java.util.Map;
import java.util.UUID;

/**
 * Public registration-OTP and forgotten-password endpoints.
 *
 * <p>None of these routes issue a session before the email code is verified.
 * Normal login stays in {@link AuthController} and never touches email.</p>
 */
@RestController
@RequestMapping("/api/auth")
public class AuthOtpController {

    static final String GENERIC_RESET_MESSAGE =
            "If an account exists for that email, a verification code has been sent.";

    static final String GENERIC_RESEND_MESSAGE =
            "If a pending verification exists, a new code has been sent.";

    private final EmailOtpService emailOtpService;
    private final ActionRateLimiter rateLimiter;

    @org.springframework.beans.factory.annotation.Value("${app.auth.cookie.enabled:true}")
    private boolean cookieEnabled = true;

    @org.springframework.beans.factory.annotation.Value("${app.auth.cookie.secure:true}")
    private boolean cookieSecure = true;

    @org.springframework.beans.factory.annotation.Value("${app.auth.cookie.same-site:None}")
    private String cookieSameSite = "None";

    public AuthOtpController(
            EmailOtpService emailOtpService,
            ActionRateLimiter rateLimiter) {

        this.emailOtpService = emailOtpService;
        this.rateLimiter = rateLimiter;
    }

    // ============================
    // REGISTRATION
    // ============================

    @PostMapping("/signup")
    public ResponseEntity<RegistrationOtpResponse> signup(
            @RequestBody SignupRequest request,
            HttpServletRequest httpRequest) {

        rateLimiter.checkSignup(remoteAddress(httpRequest));

        String correlationId = UUID.randomUUID().toString();
        return ResponseEntity.ok(
                emailOtpService.startRegistration(request, correlationId));
    }

    @PostMapping("/signup/verify")
    public ResponseEntity<LoginResponse> verifySignup(
            @RequestBody VerifyOtpRequest request,
            HttpServletRequest httpRequest) {

        rateLimiter.checkOtp(
                verificationIdentity(request.getEmail(), httpRequest));

        LoginResponse response = emailOtpService.verifyRegistration(request);
        ResponseEntity.BodyBuilder builder = ResponseEntity.ok();
        if (cookieEnabled && response.getToken() != null && !response.getToken().isBlank()) {
            builder.header(
                    org.springframework.http.HttpHeaders.SET_COOKIE,
                    AuthController.buildSessionCookieHeader(
                            response.getToken(),
                            cookieSecure,
                            cookieSameSite,
                            java.time.Duration.ofHours(24)));
        }
        return builder.body(response);
    }

    @PostMapping("/signup/resend")
    public ResponseEntity<ApiMessageResponse> resendSignup(
            @RequestBody EmailRequest request,
            HttpServletRequest httpRequest) {

        rateLimiter.checkOtp(verificationIdentity(request.getEmail(), httpRequest));

        String correlationId = UUID.randomUUID().toString();
        emailOtpService.resendRegistration(request.getEmail(), correlationId);

        return ResponseEntity.ok(
                new ApiMessageResponse(GENERIC_RESEND_MESSAGE));
    }

    // ============================
    // FORGOT PASSWORD
    // ============================

    @PostMapping("/password-reset/request")
    public ResponseEntity<ApiMessageResponse> requestPasswordReset(
            @RequestBody EmailRequest request,
            HttpServletRequest httpRequest) {

        rateLimiter.checkOtp(verificationIdentity(request.getEmail(), httpRequest));

        String correlationId = UUID.randomUUID().toString();
        emailOtpService.requestPasswordReset(request.getEmail(), correlationId);

        return ResponseEntity.ok(
                new ApiMessageResponse(GENERIC_RESET_MESSAGE));
    }

    @PostMapping("/password-reset/verify")
    public ResponseEntity<ApiMessageResponse> resetPassword(
            @RequestBody PasswordResetVerifyRequest request,
            HttpServletRequest httpRequest) {

        rateLimiter.checkOtp(
                verificationIdentity(request.getEmail(), httpRequest));

        emailOtpService.resetPassword(request);

        return ResponseEntity.ok(new ApiMessageResponse(
                "Password updated. Please sign in with your new password."));
    }

    @ExceptionHandler(OtpException.class)
    public ResponseEntity<Map<String, String>> otpFailure(OtpException exception) {
        return ResponseEntity
                .status(exception.getStatus())
                .body(Map.of("message", exception.getMessage()));
    }

    @ExceptionHandler(RateLimitExceededException.class)
    public ResponseEntity<Map<String, String>> rateLimited(
            RateLimitExceededException exception) {

        return ResponseEntity
                .status(429)
                .body(Map.of("message",
                        "Too many attempts. Please try again shortly."));
    }

    private String verificationIdentity(
            String email,
            HttpServletRequest request) {

        String normalized = email == null
                ? ""
                : email.trim().toLowerCase(Locale.ROOT);

        return normalized + "|otp|" + remoteAddress(request);
    }

    private String remoteAddress(HttpServletRequest request) {

        String forwarded = request.getHeader("X-Forwarded-For");

        if (forwarded != null && !forwarded.isBlank()) {
            return forwarded.split(",")[0].trim();
        }

        return request.getRemoteAddr() == null
                ? "unknown"
                : request.getRemoteAddr();
    }
}