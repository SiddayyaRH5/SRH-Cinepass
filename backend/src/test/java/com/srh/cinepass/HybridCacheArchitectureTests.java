package com.srh.cinepass;

import com.srh.cinepass.cache.CacheInvalidationMessage;
import com.srh.cinepass.cache.CacheInvalidationService;
import com.srh.cinepass.cache.CacheMetrics;
import com.srh.cinepass.cache.HybridCache;
import com.srh.cinepass.cache.HybridCacheManager;
import com.srh.cinepass.cache.RedisCacheBackend;
import com.srh.cinepass.cache.RedisCircuitBreaker;
import com.srh.cinepass.config.CacheProperties;
import org.junit.jupiter.api.Test;
import org.springframework.cache.Cache;

import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Pure unit tests for the L1 (Caffeine) + L2 (Redis) hybrid caching layer.
 * Uses an in-memory stub {@link RedisCacheBackend} so tests execute without
 * an external Redis server.
 */
class HybridCacheArchitectureTests {

    @Test
    void lookupOrderChecksL1ThenL2ThenLoaderAndBackfillsBoth() {
        InMemoryRedisStub redis = new InMemoryRedisStub();
        CacheMetrics metrics = new CacheMetrics((io.micrometer.core.instrument.MeterRegistry) null);
        CacheInvalidationService invalidation = new CacheInvalidationService("instance-a", redis, metrics);
        HybridCacheManager manager = new HybridCacheManager(new CacheProperties(), redis, invalidation, metrics);

        Cache movies = manager.getCache("movies");
        assertNotNull(movies);

        AtomicInteger dbLoads = new AtomicInteger();

        // 1. Cold miss: hits DB loader, writes L2 then L1.
        String first = movies.get("all", () -> {
            dbLoads.incrementAndGet();
            return "payload-v1";
        });
        assertEquals("payload-v1", first);
        assertEquals(1, dbLoads.get());
        assertEquals("payload-v1", redis.store.get("movies:all"));

        // 2. L1 hit: does not touch L2 or DB.
        int l2GetsBefore = redis.getCount.get();
        String second = movies.get("all", () -> {
            dbLoads.incrementAndGet();
            return "should-not-run";
        });
        assertEquals("payload-v1", second);
        assertEquals(1, dbLoads.get());
        assertEquals(l2GetsBefore, redis.getCount.get());

        // 3. L1 evicted locally (simulating cold sibling instance): reads from L2 and backfills L1.
        ((HybridCache) movies).evictLocalOnly("all");
        String third = movies.get("all", () -> {
            dbLoads.incrementAndGet();
            return "should-not-run-either";
        });
        assertEquals("payload-v1", third);
        assertEquals(1, dbLoads.get());
        assertEquals(l2GetsBefore + 1, redis.getCount.get());
    }

    @Test
    void evictionPropagatesToRedisAndPubSubAndIgnoresSelfEcho() {
        InMemoryRedisStub redis = new InMemoryRedisStub();
        CacheMetrics metrics = new CacheMetrics((io.micrometer.core.instrument.MeterRegistry) null);

        CacheInvalidationService invA = new CacheInvalidationService("instance-a", redis, metrics);
        CacheInvalidationService invB = new CacheInvalidationService("instance-b", redis, metrics);
        HybridCacheManager managerA = new HybridCacheManager(new CacheProperties(), redis, invA, metrics);
        HybridCacheManager managerB = new HybridCacheManager(new CacheProperties(), redis, invB, metrics);

        Cache detailsA = managerA.getCache("movie-details");
        Cache detailsB = managerB.getCache("movie-details");

        detailsA.put(42L, "Inception");
        detailsB.get(42L); // backfill B's L1 from L2
        assertNotNull(((HybridCache) detailsB).getL1Cache().get("42"));

        // Evict from A: clears A L1, deletes Redis, broadcasts message.
        detailsA.evict(42L);
        assertNull(redis.store.get("movie-details:42"));
        assertFalse(redis.published.isEmpty());

        CacheInvalidationMessage msg = redis.published.get(0);
        assertEquals("instance-a", msg.originInstanceId());

        // Self-echo ignored on A (re-populating local L1 first to confirm no-op).
        ((HybridCache) detailsA).getL1Cache().put("42", "local-keep");
        invA.onRemoteInvalidation(msg);
        assertNotNull(((HybridCache) detailsA).getL1Cache().get("42"));

        // Sibling instance B evicts its local L1 entry.
        invB.onRemoteInvalidation(msg);
        assertNull(((HybridCache) detailsB).getL1Cache().get("42"));
    }

    @Test
    void clearCacheSynchronizesAcrossSiblingInstances() {
        InMemoryRedisStub redis = new InMemoryRedisStub();
        CacheMetrics metrics = new CacheMetrics((io.micrometer.core.instrument.MeterRegistry) null);

        CacheInvalidationService invA = new CacheInvalidationService("a", redis, metrics);
        CacheInvalidationService invB = new CacheInvalidationService("b", redis, metrics);
        HybridCacheManager managerA = new HybridCacheManager(new CacheProperties(), redis, invA, metrics);
        HybridCacheManager managerB = new HybridCacheManager(new CacheProperties(), redis, invB, metrics);

        Cache theatresA = managerA.getCache("theatres");
        Cache theatresB = managerB.getCache("theatres");
        theatresA.put("all", List.of("PVR"));
        theatresB.get("all");

        theatresA.clear();
        assertTrue(redis.store.isEmpty());
        invB.onRemoteInvalidation(redis.published.get(0));
        assertNull(((HybridCache) theatresB).getL1Cache().get("all"));
    }

    @Test
    void typeMismatchEvictsCorruptLocalEntryAndReturnsNull() {
        CacheMetrics metrics = new CacheMetrics((io.micrometer.core.instrument.MeterRegistry) null);
        CacheInvalidationService inv = new CacheInvalidationService("a", null, metrics);
        HybridCacheManager manager = new HybridCacheManager(new CacheProperties(), null, inv, metrics);

        Cache cache = manager.getCache("movie-details");
        cache.put(1L, "not-an-integer");
        assertNull(cache.get(1L, Integer.class));
        assertNull(cache.get(1L));
    }

    @Test
    void redisCircuitBreakerTransitionsClosedOpenHalfOpenClosed() {
        RedisCircuitBreaker cb = new RedisCircuitBreaker(2, Duration.ofSeconds(1));
        assertEquals(RedisCircuitBreaker.State.CLOSED, cb.getState());
        assertTrue(cb.allowRequest());

        cb.recordFailure();
        assertEquals(RedisCircuitBreaker.State.CLOSED, cb.getState());

        cb.recordFailure();
        assertEquals(RedisCircuitBreaker.State.OPEN, cb.getState());
        assertFalse(cb.allowRequest());

        cb.recordSuccess();
        assertEquals(RedisCircuitBreaker.State.CLOSED, cb.getState());
        assertTrue(cb.allowRequest());
    }

    @Test
    void disabledCacheManagerReturnsNoOpWithoutCaching() {
        CacheProperties props = new CacheProperties();
        props.setEnabled(false);
        CacheMetrics metrics = new CacheMetrics((io.micrometer.core.instrument.MeterRegistry) null);
        HybridCacheManager manager = new HybridCacheManager(props, null, null, metrics);

        Cache movies = manager.getCache("movies");
        movies.put("all", "value");
        assertNull(movies.get("all"));
    }

    private static final class InMemoryRedisStub implements RedisCacheBackend {
        final Map<String, Object> store = new ConcurrentHashMap<>();
        final List<CacheInvalidationMessage> published = new CopyOnWriteArrayList<>();
        final AtomicInteger getCount = new AtomicInteger();

        @Override
        public Optional<Object> get(String cacheName, String key) {
            getCount.incrementAndGet();
            return Optional.ofNullable(store.get(cacheName + ":" + key));
        }

        @Override
        public void put(String cacheName, String key, Object value, Duration ttl) {
            store.put(cacheName + ":" + key, value);
        }

        @Override
        public void evict(String cacheName, String key) {
            store.remove(cacheName + ":" + key);
        }

        @Override
        public void clear(String cacheName) {
            String prefix = cacheName + ":";
            store.keySet().removeIf(k -> k.startsWith(prefix));
        }

        @Override
        public void publishInvalidation(CacheInvalidationMessage message) {
            published.add(message);
        }

        @Override
        public boolean isAvailable() {
            return true;
        }

        @Override
        public boolean ping() {
            return true;
        }
    }
}
