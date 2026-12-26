package com.srh.cinepass.service;

import com.github.benmanes.caffeine.cache.Cache;
import com.github.benmanes.caffeine.cache.Caffeine;
import com.srh.cinepass.exception.RateLimitExceededException;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.script.DefaultRedisScript;
import org.springframework.stereotype.Component;

import java.time.Duration;
import java.util.List;

/**
 * Fixed-window abuse limiter for login, signup, OTP, cancellation, and reviews.
 *
 * <p>When Redis is enabled ({@code REDIS_ENABLED=true}), limits are enforced
 * atomically across every backend instance via a shared Lua counter script so
 * horizontal scaling preserves global limits. When Redis is disabled or
 * temporarily unreachable, it falls back seamlessly to an instance-local
 * Caffeine window so user-facing auth remains available.</p>
 */
@Component
public class ActionRateLimiter {

    private static final Logger log = LoggerFactory.getLogger(ActionRateLimiter.class);

    private static final DefaultRedisScript<Long> INCREMENT_WINDOW_SCRIPT =
            new DefaultRedisScript<>(
                    "local current = redis.call('INCR', KEYS[1]) "
                            + "if current == 1 then redis.call('PEXPIRE', KEYS[1], ARGV[1]) end "
                            + "return current",
                    Long.class
            );

    private final int loginLimit;
    private final int signupLimit;
    private final int otpLimit;
    private final int cancellationLimit;
    private final int reviewLimit;
    private final Duration window;
    private final Cache<String, Window> windows;

    private StringRedisTemplate redisTemplate;
    private boolean redisRateLimitEnabled = true;

    @Autowired
    public ActionRateLimiter(
            @Value("${app.rate-limit.login-per-minute:10}") int loginLimit,
            @Value("${app.rate-limit.signup-per-minute:5}") int signupLimit,
            @Value("${app.rate-limit.otp-per-minute:5}") int otpLimit,
            @Value("${app.rate-limit.cancellation-per-minute:20}") int cancellationLimit,
            @Value("${app.rate-limit.review-per-minute:10}") int reviewLimit,
            @Value("${app.rate-limit.window-seconds:60}") long windowSeconds) {

        this.loginLimit = Math.max(1, loginLimit);
        this.signupLimit = Math.max(1, signupLimit);
        this.otpLimit = Math.max(1, otpLimit);
        this.cancellationLimit = Math.max(1, cancellationLimit);
        this.reviewLimit = Math.max(1, reviewLimit);
        this.window = Duration.ofSeconds(Math.max(1, windowSeconds));
        this.windows = Caffeine.newBuilder()
                .maximumSize(50_000)
                .expireAfterWrite(this.window)
                .build();
    }

    public ActionRateLimiter(
            int loginLimit,
            int signupLimit,
            int cancellationLimit,
            int reviewLimit,
            long windowSeconds) {
        this(loginLimit, signupLimit, 5, cancellationLimit, reviewLimit, windowSeconds);
    }

    public ActionRateLimiter(
            int loginLimit,
            int signupLimit,
            int cancellationLimit,
            long windowSeconds) {
        this(loginLimit, signupLimit, 5, cancellationLimit, 10, windowSeconds);
    }

    @Autowired(required = false)
    public void setRedisTemplateProvider(
            ObjectProvider<StringRedisTemplate> redisTemplateProvider,
            @Value("${app.rate-limit.redis-enabled:true}") boolean redisRateLimitEnabled) {
        this.redisRateLimitEnabled = redisRateLimitEnabled;
        this.redisTemplate = redisTemplateProvider == null ? null : redisTemplateProvider.getIfAvailable();
    }

    /** Direct setter used by unit tests to simulate shared Redis state. */
    void setRedisTemplate(StringRedisTemplate redisTemplate) {
        this.redisTemplate = redisTemplate;
        this.redisRateLimitEnabled = redisTemplate != null;
    }

    public boolean isUsingSharedRedis() {
        return redisRateLimitEnabled && redisTemplate != null;
    }

    public void checkLogin(String identity) {
        check("login:" + identity, loginLimit);
    }

    public void checkSignup(String identity) {
        check("signup:" + identity, signupLimit);
    }

    public void checkOtp(String identity) {
        check("otp:" + identity, otpLimit);
    }

    public void checkCancellation(Long userId) {
        if (userId != null) {
            check("cancel:" + userId, cancellationLimit);
        }
    }

    public void checkReview(Long userId) {
        if (userId != null) {
            check("review:" + userId, reviewLimit);
        }
    }

    private void check(String key, int limit) {
        if (isUsingSharedRedis()) {
            try {
                Long count = redisTemplate.execute(
                        INCREMENT_WINDOW_SCRIPT,
                        List.of("cinepass:rl:" + key),
                        String.valueOf(window.toMillis()));
                if (count != null) {
                    if (count > limit) {
                        throw new RateLimitExceededException();
                    }
                    return;
                }
            } catch (RateLimitExceededException ex) {
                throw ex;
            } catch (Exception ex) {
                log.warn("Shared Redis rate limiter unavailable, falling back to local Caffeine window: {}",
                        ex.getClass().getSimpleName());
            }
        }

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
