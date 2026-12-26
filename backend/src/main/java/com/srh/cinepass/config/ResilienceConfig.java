package com.srh.cinepass.config;

import io.github.resilience4j.circuitbreaker.CircuitBreaker;
import io.github.resilience4j.circuitbreaker.CircuitBreakerConfig;
import io.github.resilience4j.circuitbreaker.CircuitBreakerRegistry;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import java.time.Duration;

/**
 * Central Resilience4j circuit-breaker configuration for outbound external calls.
 *
 * <p>Protects request threads and prevents cascading outages when Razorpay,
 * Brevo, Gemini, or TMDB experience elevated failure rates or timeouts.</p>
 */
@Configuration
public class ResilienceConfig {

    public static final String BREAKER_RAZORPAY = "razorpay";
    public static final String BREAKER_BREVO = "brevo";
    public static final String BREAKER_GEMINI = "gemini";
    public static final String BREAKER_TMDB = "tmdb";

    @Bean
    public CircuitBreakerRegistry circuitBreakerRegistry(
            @Value("${app.resilience.failure-rate-threshold:50}") float failureRateThreshold,
            @Value("${app.resilience.wait-open-seconds:30}") long waitOpenSeconds,
            @Value("${app.resilience.sliding-window-size:10}") int slidingWindowSize,
            @Value("${app.resilience.minimum-calls:5}") int minimumCalls,
            @Value("${app.resilience.half-open-calls:3}") int halfOpenCalls) {

        CircuitBreakerConfig defaultConfig = CircuitBreakerConfig.custom()
                .failureRateThreshold(clampPercent(failureRateThreshold))
                .slidingWindowType(CircuitBreakerConfig.SlidingWindowType.COUNT_BASED)
                .slidingWindowSize(Math.max(4, slidingWindowSize))
                .minimumNumberOfCalls(Math.max(2, minimumCalls))
                .permittedNumberOfCallsInHalfOpenState(Math.max(1, halfOpenCalls))
                .waitDurationInOpenState(Duration.ofSeconds(Math.max(5, waitOpenSeconds)))
                .automaticTransitionFromOpenToHalfOpenEnabled(true)
                .ignoreExceptions(IllegalArgumentException.class, IllegalStateException.class)
                .build();

        CircuitBreakerRegistry registry = CircuitBreakerRegistry.of(defaultConfig);

        // Payment gateway: tighter open window so checkout recovers quickly.
        registry.circuitBreaker(BREAKER_RAZORPAY, defaultConfig);

        // Email provider: avoid tying up signup/reset threads during SMTP/API outages.
        registry.circuitBreaker(BREAKER_BREVO, defaultConfig);

        // AI assistant: slightly longer cool-down to protect quota and latency.
        registry.circuitBreaker(BREAKER_GEMINI, CircuitBreakerConfig.from(defaultConfig)
                .slidingWindowSize(Math.max(4, Math.min(8, slidingWindowSize)))
                .waitDurationInOpenState(Duration.ofSeconds(Math.max(15, waitOpenSeconds)))
                .build());

        // Movie catalogue sync: longer open window; local cache serves reads meanwhile.
        registry.circuitBreaker(BREAKER_TMDB, CircuitBreakerConfig.from(defaultConfig)
                .waitDurationInOpenState(Duration.ofSeconds(Math.max(30, waitOpenSeconds * 2)))
                .build());

        return registry;
    }

    private static float clampPercent(float value) {
        if (value <= 0f) return 50f;
        return Math.min(100f, value);
    }

    /** Convenience factory for unit tests without a Spring context. */
    public static CircuitBreaker createTestBreaker(String name, int minimumCalls, long waitOpenSeconds) {
        CircuitBreakerConfig cfg = CircuitBreakerConfig.custom()
                .failureRateThreshold(50f)
                .slidingWindowType(CircuitBreakerConfig.SlidingWindowType.COUNT_BASED)
                .slidingWindowSize(Math.max(2, minimumCalls))
                .minimumNumberOfCalls(Math.max(2, minimumCalls))
                .permittedNumberOfCallsInHalfOpenState(1)
                .waitDurationInOpenState(Duration.ofSeconds(Math.max(1, waitOpenSeconds)))
                .automaticTransitionFromOpenToHalfOpenEnabled(true)
                .ignoreExceptions(IllegalArgumentException.class, IllegalStateException.class)
                .build();
        return CircuitBreaker.of(name, cfg);
    }
}
