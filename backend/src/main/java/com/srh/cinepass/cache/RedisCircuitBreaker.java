package com.srh.cinepass.cache;

import java.time.Duration;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicLong;
import java.util.concurrent.atomic.AtomicReference;

/**
 * Lightweight lock-free circuit breaker protecting API threads from hanging
 * or repeatedly logging errors when Redis is temporarily unavailable.
 *
 * <p>State transitions: CLOSED -> OPEN (after N consecutive failures) ->
 * HALF_OPEN (after openDuration elapses) -> CLOSED (on first success).</p>
 */
public class RedisCircuitBreaker {

    public enum State {
        CLOSED,
        OPEN,
        HALF_OPEN
    }

    private final int failureThreshold;
    private final long openDurationMillis;
    private final AtomicInteger consecutiveFailures = new AtomicInteger(0);
    private final AtomicLong openedAtMillis = new AtomicLong(0L);
    private final AtomicReference<State> state = new AtomicReference<>(State.CLOSED);

    public RedisCircuitBreaker(int failureThreshold, Duration openDuration) {
        this.failureThreshold = Math.max(1, failureThreshold);
        this.openDurationMillis = Math.max(1000L, openDuration.toMillis());
    }

    public boolean allowRequest() {
        State current = state.get();
        if (current == State.CLOSED) {
            return true;
        }
        if (current == State.OPEN) {
            long elapsed = System.currentTimeMillis() - openedAtMillis.get();
            if (elapsed >= openDurationMillis) {
                return state.compareAndSet(State.OPEN, State.HALF_OPEN);
            }
            return false;
        }
        // HALF_OPEN: allow probe attempt.
        return true;
    }

    public void recordSuccess() {
        consecutiveFailures.set(0);
        state.set(State.CLOSED);
    }

    public void recordFailure() {
        int failures = consecutiveFailures.incrementAndGet();
        State current = state.get();
        if (current == State.HALF_OPEN || failures >= failureThreshold) {
            openedAtMillis.set(System.currentTimeMillis());
            state.set(State.OPEN);
        }
    }

    public State getState() {
        return state.get();
    }

    public int getConsecutiveFailures() {
        return consecutiveFailures.get();
    }
}
