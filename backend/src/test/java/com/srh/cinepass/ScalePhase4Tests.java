package com.srh.cinepass;

import com.razorpay.RazorpayException;
import com.srh.cinepass.config.ResilienceConfig;
import com.srh.cinepass.exception.RateLimitExceededException;
import com.srh.cinepass.jobs.BackgroundJobQueue;
import com.srh.cinepass.jobs.JobQueueProperties;
import com.srh.cinepass.service.ActionRateLimiter;
import com.srh.cinepass.service.RazorpayService;

import io.github.resilience4j.circuitbreaker.CircuitBreaker;
import org.junit.jupiter.api.Test;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.script.RedisScript;

import java.util.List;
import java.util.Map;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class ScalePhase4Tests {

    @Test
    @SuppressWarnings("unchecked")
    void actionRateLimiterUsesSharedRedisWhenAvailableAndFallsBackOnOutage() {
        StringRedisTemplate redis = mock(StringRedisTemplate.class);
        ActionRateLimiter limiter = new ActionRateLimiter(2, 2, 2, 20, 10, 60);
        try {
            var setter = ActionRateLimiter.class.getDeclaredMethod(
                    "setRedisTemplate", StringRedisTemplate.class);
            setter.setAccessible(true);
            setter.invoke(limiter, redis);
        } catch (ReflectiveOperationException e) {
            fail("Unable to inject test Redis template: " + e.getMessage());
        }
        assertTrue(limiter.isUsingSharedRedis());

        when(redis.execute(any(RedisScript.class), anyList(), any()))
                .thenReturn(1L, 2L, 3L);

        assertDoesNotThrow(() -> limiter.checkLogin("u@example.com|1.2.3.4"));
        assertDoesNotThrow(() -> limiter.checkLogin("u@example.com|1.2.3.4"));
        assertThrows(RateLimitExceededException.class,
                () -> limiter.checkLogin("u@example.com|1.2.3.4"));

        // Simulate Redis outage -> must fall back seamlessly to local Caffeine window.
        when(redis.execute(any(RedisScript.class), anyList(), any()))
                .thenThrow(new RuntimeException("Redis connection refused"));

        assertDoesNotThrow(() -> limiter.checkLogin("fallback@example.com|1.2.3.4"));
        assertDoesNotThrow(() -> limiter.checkLogin("fallback@example.com|1.2.3.4"));
        assertThrows(RateLimitExceededException.class,
                () -> limiter.checkLogin("fallback@example.com|1.2.3.4"));
    }

    @Test
    void resilienceConfigOpensCircuitAndRazorpayFastFails() {
        CircuitBreaker breaker = ResilienceConfig.createTestBreaker("razorpay-test", 2, 30);
        breaker.onError(10, TimeUnit.MILLISECONDS, new RuntimeException("timeout"));
        breaker.onError(10, TimeUnit.MILLISECONDS, new RuntimeException("timeout"));

        assertEquals(CircuitBreaker.State.OPEN, breaker.getState());
        assertFalse(breaker.tryAcquirePermission());

        RazorpayService razorpayService = new RazorpayService();
        // Inject via reflection/package access since tests live in com.srh.cinepass
        try {
            var method = RazorpayService.class.getDeclaredMethod("setCircuitBreaker", CircuitBreaker.class);
            method.setAccessible(true);
            method.invoke(razorpayService, breaker);
        } catch (ReflectiveOperationException e) {
            fail("Unable to inject test circuit breaker: " + e.getMessage());
        }

        assertThrows(RazorpayException.class,
                () -> razorpayService.createOrder(50000, "rcpt_open_breaker"));
    }

    @Test
    void backgroundJobQueueRetriesTransientFailureAndMovesExhaustedJobsToDlq() throws Exception {
        JobQueueProperties props = new JobQueueProperties();
        props.setWorkerThreads(2);
        props.setQueueCapacity(50);
        props.setMaxAttempts(3);
        props.setBaseBackoffMs(20L);
        props.setMaxBackoffMs(50L);
        props.setMaxDeadLetters(20);

        BackgroundJobQueue queue = new BackgroundJobQueue(props);
        try {
            // Transient job: fails once, succeeds on attempt 2.
            AtomicInteger transientCalls = new AtomicInteger();
            CountDownLatch transientDone = new CountDownLatch(1);
            queue.registerHandler("email", job -> {
                if (transientCalls.incrementAndGet() < 2) {
                    throw new RuntimeException("temporary smtp error");
                }
                transientDone.countDown();
            });
            queue.enqueue("email", Map.of("to", "test@example.com"));
            assertTrue(transientDone.await(3, TimeUnit.SECONDS), "Transient job should succeed on retry");
            assertEquals(2, transientCalls.get());

            // Permanent failure: exhausts 2 attempts and lands in DLQ, then replays.
            AtomicInteger failCalls = new AtomicInteger();
            queue.registerHandler("bad-job", job -> {
                failCalls.incrementAndGet();
                throw new RuntimeException("permanent failure");
            });
            String failedId = queue.enqueue("bad-job", Map.of("id", "42"), 2);

            long deadline = System.currentTimeMillis() + 3000;
            while (queue.getDeadLetters().isEmpty() && System.currentTimeMillis() < deadline) {
                Thread.sleep(25);
            }
            assertEquals(1, queue.getDeadLetters().size());
            assertEquals(failedId, queue.getDeadLetters().get(0).jobId());
            assertEquals(2, failCalls.get());

            // Switch handler to healthy and replay from DLQ.
            CountDownLatch replayDone = new CountDownLatch(1);
            queue.registerHandler("bad-job", job -> replayDone.countDown());
            assertTrue(queue.replayDeadLetter(failedId));
            assertTrue(replayDone.await(3, TimeUnit.SECONDS), "Replayed DLQ job should complete");
            assertTrue(queue.getDeadLetters().isEmpty());
        } finally {
            queue.destroy();
        }
    }
}
