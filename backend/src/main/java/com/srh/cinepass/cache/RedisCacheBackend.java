package com.srh.cinepass.cache;

import java.time.Duration;
import java.util.Optional;

/**
 * Abstraction for the shared L2 Redis cache layer. Decouples {@link HybridCache}
 * and {@link CacheInvalidationService} from the Redis client so local development
 * and unit tests run cleanly without a live Redis server.
 */
public interface RedisCacheBackend {

    Optional<Object> get(String cacheName, String key);

    void put(String cacheName, String key, Object value, Duration ttl);

    void evict(String cacheName, String key);

    void clear(String cacheName);

    void publishInvalidation(CacheInvalidationMessage message);

    boolean isAvailable();

    boolean ping();
}
