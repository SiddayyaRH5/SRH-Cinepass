package com.srh.cinepass.cache;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

import java.util.UUID;
import java.util.function.BiConsumer;
import java.util.function.Consumer;

/**
 * Coordinates transaction-aware L1 (Caffeine) + L2 (Redis) cache invalidation
 * and cross-instance synchronization via Redis Pub/Sub.
 *
 * <p>When invoked inside an active Spring database transaction, invalidation is
 * deferred until {@code afterCommit()} so a concurrent reader can never repopulate
 * Redis with uncommitted or rolled-back data. Each instance tags its Pub/Sub
 * broadcasts with {@code instanceId} and ignores its own echoes to prevent loops.</p>
 */
public class CacheInvalidationService {

    private static final Logger log = LoggerFactory.getLogger(CacheInvalidationService.class);

    private final String instanceId;
    private final RedisCacheBackend redisBackend;
    private final CacheMetrics metrics;

    private volatile BiConsumer<String, String> localEvictor = (_c, _k) -> {};
    private volatile Consumer<String> localClearer = _c -> {};

    public CacheInvalidationService(RedisCacheBackend redisBackend, CacheMetrics metrics) {
        this(UUID.randomUUID().toString(), redisBackend, metrics);
    }

    public CacheInvalidationService(String instanceId, RedisCacheBackend redisBackend, CacheMetrics metrics) {
        this.instanceId = instanceId;
        this.redisBackend = redisBackend;
        this.metrics = metrics;
    }

    public void registerLocalCallbacks(
            BiConsumer<String, String> localEvictor,
            Consumer<String> localClearer) {
        this.localEvictor = localEvictor;
        this.localClearer = localClearer;
    }

    public String getInstanceId() {
        return instanceId;
    }

    public void evictKey(String cacheName, Object rawKey) {
        String key = String.valueOf(rawKey);
        runAfterCommit(() -> {
            localEvictor.accept(cacheName, key);
            if (redisBackend != null) {
                redisBackend.evict(cacheName, key);
                redisBackend.publishInvalidation(new CacheInvalidationMessage(
                        cacheName, key, false, instanceId, System.currentTimeMillis()));
            }
            metrics.recordInvalidation(cacheName, "key");
        });
    }

    public void clearCache(String cacheName) {
        runAfterCommit(() -> {
            localClearer.accept(cacheName);
            if (redisBackend != null) {
                redisBackend.clear(cacheName);
                redisBackend.publishInvalidation(new CacheInvalidationMessage(
                        cacheName, null, true, instanceId, System.currentTimeMillis()));
            }
            metrics.recordInvalidation(cacheName, "all");
        });
    }

    /** Called by the Redis Pub/Sub listener on sibling instances. */
    public void onRemoteInvalidation(CacheInvalidationMessage message) {
        if (message == null || message.cacheName() == null || message.cacheName().isBlank()) {
            return;
        }
        if (instanceId.equals(message.originInstanceId())) {
            // Ignore our own broadcast echo.
            return;
        }
        if (message.clearAll()) {
            localClearer.accept(message.cacheName());
            metrics.recordInvalidation(message.cacheName(), "remote_all");
            log.debug("Applied remote CLEAR invalidation for cache '{}' from {}",
                    message.cacheName(), message.originInstanceId());
        } else if (message.key() != null) {
            localEvictor.accept(message.cacheName(), message.key());
            metrics.recordInvalidation(message.cacheName(), "remote_key");
            log.debug("Applied remote KEY invalidation for cache '{}' key '{}' from {}",
                    message.cacheName(), message.key(), message.originInstanceId());
        }
    }

    // Typed domain helpers for explicit invalidation calls.
    public void evictMovies() {
        clearCache("movies");
        clearCache("movie-details");
    }

    public void evictMovie(Long movieId) {
        clearCache("movies");
        if (movieId != null) {
            evictKey("movie-details", movieId);
        } else {
            clearCache("movie-details");
        }
    }

    public void evictTheatres() {
        clearCache("theatres");
    }

    public void evictShowtimes() {
        clearCache("showtimes");
    }

    public void evictGenres() {
        clearCache("genres");
    }

    public void evictReviews() {
        clearCache("reviews");
    }

    private void runAfterCommit(Runnable action) {
        if (TransactionSynchronizationManager.isSynchronizationActive()
                && TransactionSynchronizationManager.isActualTransactionActive()) {
            TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
                @Override
                public void afterCommit() {
                    action.run();
                }
            });
            return;
        }
        action.run();
    }
}
