package com.srh.cinepass.service;

import com.srh.cinepass.exception.RateLimitExceededException;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import com.github.benmanes.caffeine.cache.Cache;
import com.github.benmanes.caffeine.cache.Caffeine;

import java.time.Duration;

/**
 * In-process fixed-window limiter scoped to the authenticated customer.
 * Mirrors the existing ticket-verification limiter pattern; a multi-instance
 * deployment should replace it with a shared limiter (for example Redis).
 */
@Component
public class AiChatRateLimiter {

    private final int maxRequestsPerMinute;
    private final Cache<Long, Window> windows;

    public AiChatRateLimiter(
            @Value("${app.ai.rate-limit-per-minute:20}") int maxRequestsPerMinute) {

        this.maxRequestsPerMinute = Math.max(1, maxRequestsPerMinute);
        this.windows = Caffeine.newBuilder()
                .maximumSize(10_000)
                .expireAfterWrite(Duration.ofMinutes(1))
                .build();
    }

    public void check(Long userId) {
        if (userId == null) {
            return;
        }

        Window window = windows.get(userId, key -> new Window());
        synchronized (window) {
            if (window.count >= maxRequestsPerMinute) {
                throw new RateLimitExceededException();
            }
            window.count++;
        }
    }

    private static final class Window {
        private int count;
    }
}
