package com.srh.cinepass.service;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.script.DefaultRedisScript;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

import java.time.Duration;
import java.util.List;
import java.util.Objects;
import java.util.UUID;
import java.util.concurrent.ThreadLocalRandom;

/**
 * Cross-instance distributed pessimistic seat-lock coordinator.
 *
 * <p>Acts as Layer 1 in front of the authoritative Layer 2 database
 * {@code SELECT ... FOR UPDATE} row locks and atomic conditional updates:
 * <ul>
 *   <li>When Redis is enabled ({@code REDIS_ENABLED=true}), acquires all
 *       requested seat keys atomically inside a single Lua script using a
 *       unique fencing token and bounded lease TTL (all-or-nothing, zero
 *       partial locks, zero distributed deadlocks).</li>
 *   <li>Releases locks via a token-checked Lua script <em>after</em> the
 *       enclosing database transaction commits or rolls back, preventing
 *       premature unlock windows and accidental release of another owner's
 *       expired lease.</li>
 *   <li>If Redis is disabled or temporarily unreachable, degrades gracefully
 *       to {@link Mode#DB_ONLY} so bookings remain available under the
 *       database's authoritative pessimistic row locks.</li>
 * </ul>
 * </p>
 */
@Service
public class DistributedSeatLockService {

    private static final Logger log = LoggerFactory.getLogger(DistributedSeatLockService.class);

    static final String KEY_PREFIX = "cinepass:seat-lock:show:";

    /**
     * Atomically locks all seat keys or none.
     * KEYS: sorted seat lock keys
     * ARGV[1]: unique fencing token
     * ARGV[2]: lease TTL in milliseconds
     * Returns 1 if all keys were acquired, 0 if any key is already held.
     */
    static final DefaultRedisScript<Long> ACQUIRE_ALL_SCRIPT = new DefaultRedisScript<>(
            "for i = 1, #KEYS do "
                    + "  if redis.call('EXISTS', KEYS[i]) == 1 then "
                    + "    return 0 "
                    + "  end "
                    + "end "
                    + "for i = 1, #KEYS do "
                    + "  redis.call('SET', KEYS[i], ARGV[1], 'PX', ARGV[2]) "
                    + "end "
                    + "return 1",
            Long.class);

    /**
     * Releases only the keys still owned by the caller's fencing token.
     * KEYS: seat lock keys
     * ARGV[1]: fencing token
     * Returns count of released keys.
     */
    static final DefaultRedisScript<Long> RELEASE_IF_OWNER_SCRIPT = new DefaultRedisScript<>(
            "local released = 0 "
                    + "for i = 1, #KEYS do "
                    + "  if redis.call('GET', KEYS[i]) == ARGV[1] then "
                    + "    redis.call('DEL', KEYS[i]) "
                    + "    released = released + 1 "
                    + "  end "
                    + "end "
                    + "return released",
            Long.class);

    private final long leaseMillis;
    private final long acquireTimeoutMillis;
    private final long retryIntervalMillis;

    private StringRedisTemplate redisTemplate;
    private boolean redisLockEnabled;

    @Autowired
    public DistributedSeatLockService(
            @Value("${app.booking.lock.lease-seconds:15}") long leaseSeconds,
            @Value("${app.booking.lock.acquire-timeout-ms:250}") long acquireTimeoutMillis,
            @Value("${app.booking.lock.retry-interval-ms:25}") long retryIntervalMillis) {

        this.leaseMillis = Duration.ofSeconds(Math.max(1, leaseSeconds)).toMillis();
        this.acquireTimeoutMillis = Math.max(0, acquireTimeoutMillis);
        this.retryIntervalMillis = Math.max(5, retryIntervalMillis);
        this.redisLockEnabled = true;
    }

    @Autowired(required = false)
    public void setRedisTemplateProvider(
            ObjectProvider<StringRedisTemplate> redisTemplateProvider,
            @Value("${app.booking.lock.redis-enabled:true}") boolean redisLockEnabled) {
        this.redisLockEnabled = redisLockEnabled;
        this.redisTemplate = redisTemplateProvider == null ? null : redisTemplateProvider.getIfAvailable();
    }

    /** Direct setter used by unit tests to inject a mock/fake Redis template. */
    void setRedisTemplate(StringRedisTemplate redisTemplate) {
        this.redisTemplate = redisTemplate;
        this.redisLockEnabled = redisTemplate != null;
    }

    public boolean isRedisLockingActive() {
        return redisLockEnabled && redisTemplate != null;
    }

    /**
     * Attempts to lock all requested seats atomically with bounded retries.
     * On contention under Redis, returns a handle with {@code acquired() == false}
     * so callers can fail fast before piling up on database row locks.
     */
    public SeatLockHandle tryAcquire(Long showId, List<Long> seatIds) {
        return tryAcquireWithBudget(showId, seatIds, acquireTimeoutMillis);
    }

    /**
     * Single non-blocking attempt (used on payment confirmation so a captured
     * payment never fails due to Redis contention and always proceeds to the
     * authoritative database lock).
     */
    public SeatLockHandle tryAcquireOnce(Long showId, List<Long> seatIds) {
        return tryAcquireWithBudget(showId, seatIds, 0L);
    }

    private SeatLockHandle tryAcquireWithBudget(Long showId, List<Long> seatIds, long budgetMs) {
        if (showId == null || seatIds == null || seatIds.isEmpty()) {
            return SeatLockHandle.dbOnly();
        }
        if (!isRedisLockingActive()) {
            return SeatLockHandle.dbOnly();
        }

        List<String> keys = buildSortedKeys(showId, seatIds);
        if (keys.isEmpty()) {
            return SeatLockHandle.dbOnly();
        }

        String token = UUID.randomUUID().toString();
        String ttlArg = String.valueOf(leaseMillis);
        long deadlineNanos = System.nanoTime() + Duration.ofMillis(Math.max(0, budgetMs)).toNanos();

        while (true) {
            try {
                Long result = redisTemplate.execute(ACQUIRE_ALL_SCRIPT, keys, token, ttlArg);
                if (Long.valueOf(1L).equals(result)) {
                    return new SeatLockHandle(this, keys, token, true, Mode.REDIS);
                }
                if (result == null) {
                    // Unexpected empty response — fall back to DB pessimistic lock.
                    return SeatLockHandle.dbOnly();
                }
            } catch (Exception ex) {
                log.warn("Distributed Redis seat lock unavailable, falling back to DB FOR UPDATE lock: {}",
                        ex.getClass().getSimpleName());
                return SeatLockHandle.dbOnly();
            }

            if (System.nanoTime() >= deadlineNanos) {
                return SeatLockHandle.busy();
            }

            long sleepMs = retryIntervalMillis + ThreadLocalRandom.current().nextLong(0, Math.max(2, retryIntervalMillis));
            long remainingMs = Duration.ofNanos(Math.max(0L, deadlineNanos - System.nanoTime())).toMillis();
            if (remainingMs <= 0) {
                return SeatLockHandle.busy();
            }
            try {
                Thread.sleep(Math.min(sleepMs, remainingMs));
            } catch (InterruptedException interrupted) {
                Thread.currentThread().interrupt();
                return SeatLockHandle.busy();
            }
        }
    }

    /**
     * Releases the Redis lock strictly after the current Spring transaction
     * finishes (commit or rollback). When no transaction synchronization is
     * active, releases immediately.
     */
    public void releaseAfterTransaction(SeatLockHandle handle) {
        if (handle == null || handle.mode() != Mode.REDIS) {
            return;
        }
        if (TransactionSynchronizationManager.isSynchronizationActive()) {
            TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
                @Override
                public void afterCompletion(int status) {
                    handle.close();
                }
            });
            return;
        }
        handle.close();
    }

    private void release(List<String> keys, String token) {
        if (!isRedisLockingActive() || keys == null || keys.isEmpty() || token == null) {
            return;
        }
        try {
            redisTemplate.execute(RELEASE_IF_OWNER_SCRIPT, keys, token);
        } catch (Exception ex) {
            // Lease TTL guarantees eventual recovery even if Redis blips on unlock.
            log.warn("Distributed Redis seat lock release failed (will expire via TTL): {}",
                    ex.getClass().getSimpleName());
        }
    }

    static List<String> buildSortedKeys(Long showId, List<Long> seatIds) {
        return seatIds.stream()
                .filter(Objects::nonNull)
                .distinct()
                .sorted()
                .map(seatId -> KEY_PREFIX + showId + ":seat:" + seatId)
                .toList();
    }

    public enum Mode {
        REDIS,
        DB_ONLY,
        CONTENDED
    }

    public static final class SeatLockHandle implements AutoCloseable {

        private static final SeatLockHandle DB_ONLY =
                new SeatLockHandle(null, List.of(), null, true, Mode.DB_ONLY);
        private static final SeatLockHandle BUSY =
                new SeatLockHandle(null, List.of(), null, false, Mode.CONTENDED);

        private final DistributedSeatLockService owner;
        private final List<String> keys;
        private final String token;
        private final boolean acquired;
        private final Mode mode;
        private volatile boolean released;

        private SeatLockHandle(
                DistributedSeatLockService owner,
                List<String> keys,
                String token,
                boolean acquired,
                Mode mode) {
            this.owner = owner;
            this.keys = keys;
            this.token = token;
            this.acquired = acquired;
            this.mode = mode;
            this.released = mode != Mode.REDIS;
        }

        public static SeatLockHandle dbOnly() {
            return DB_ONLY;
        }

        public static SeatLockHandle busy() {
            return BUSY;
        }

        public boolean isAcquired() {
            return acquired;
        }

        public Mode mode() {
            return mode;
        }

        List<String> keys() {
            return keys;
        }

        @Override
        public void close() {
            if (released || owner == null || mode != Mode.REDIS) {
                return;
            }
            synchronized (this) {
                if (released) {
                    return;
                }
                released = true;
            }
            owner.release(keys, token);
        }
    }
}
