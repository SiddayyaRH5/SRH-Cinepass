package com.srh.cinepass.service;

import com.github.benmanes.caffeine.cache.Cache;
import com.github.benmanes.caffeine.cache.Caffeine;
import com.srh.cinepass.exception.RateLimitExceededException;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.time.Duration;

/**
 * In-process fixed-window limiter for login, registration and cancellation.
 *
 * <p>Limits are keyed by the affected identity (email/IP or customer ID), so
 * one customer never consumes another customer's allowance. This limiter is
 * instance-local: a multi-instance deployment must replace it with a shared
 * limiter (for example Redis) before relying on global limits.</p>
 */
@Component
public class ActionRateLimiter {

    private final int loginLimit;
    private final int signupLimit;
    private final int cancellationLimit;
    private final Duration window;
    private final Cache<String, Window> windows;

    public ActionRateLimiter(
            @Value("${app.rate-limit.login-per-minute:10}") int loginLimit,
            @Value("${app.rate-limit.signup-per-minute:5}") int signupLimit,
            @Value("${app.rate-limit.cancellation-per-minute:20}") int cancellationLimit,
            @Value("${app.rate-limit.window-seconds:60}") long windowSeconds) {

        this.loginLimit = Math.max(1, loginLimit);
        this.signupLimit = Math.max(1, signupLimit);
        this.cancellationLimit = Math.max(1, cancellationLimit);
        this.window = Duration.ofSeconds(Math.max(1, windowSeconds));
        this.windows = Caffeine.newBuilder()
                .maximumSize(50_000)
                .expireAfterWrite(this.window)
                .build();
    }

    public void checkLogin(String identity) {
        check("login:" + identity, loginLimit);
    }

    public void checkSignup(String identity) {
        check("signup:" + identity, signupLimit);
    }

    public void checkCancellation(Long userId) {
        if (userId != null) {
            check("cancel:" + userId, cancellationLimit);
        }
    }

    private void check(String key, int limit) {
        Window current = windows.get(key, ignored -> new Window());
        synchronized (current) {
            if (current.count >= limit) {
                throw new RateLimitExceededException();
            }
            current.count++;
        }
    }

    /** Used by unit tests to verify window recovery. */
    void reset() {
        windows.invalidateAll();
    }

    private static final class Window {
        private int count;
    }
}
