package com.srh.cinepass.cache;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.cache.Cache;
import org.springframework.cache.caffeine.CaffeineCache;
import org.springframework.cache.support.SimpleValueWrapper;

import java.time.Duration;
import java.util.Optional;
import java.util.concurrent.Callable;

/**
 * Two-tier Spring {@link Cache} combining instance-local Caffeine (L1) with
 * shared Redis (L2).
 *
 * <p>Lookup order:</p>
 * <ol>
 *   <li>Check L1 Caffeine.</li>
 *   <li>On L1 miss, check L2 Redis (if configured and circuit breaker allows).</li>
 *   <li>On L2 hit, backfill L1 Caffeine and return.</li>
 *   <li>On L2 miss, invoke database loader, populate Redis, then Caffeine, and return.</li>
 * </ol>
 *
 * <p>Mutations ({@code evict}/{@code clear}) delegate to {@link CacheInvalidationService}
 * so invalidations happen strictly after DB commit and propagate across instances.</p>
 */
public class HybridCache implements Cache {

    private static final Logger log = LoggerFactory.getLogger(HybridCache.class);

    private final String name;
    private final CaffeineCache l1Cache;
    private final RedisCacheBackend l2Backend;
    private final Duration redisTtl;
    private final CacheInvalidationService invalidationService;
    private final CacheMetrics metrics;

    public HybridCache(
            String name,
            CaffeineCache l1Cache,
            RedisCacheBackend l2Backend,
            Duration redisTtl,
            CacheInvalidationService invalidationService,
            CacheMetrics metrics) {
        this.name = name;
        this.l1Cache = l1Cache;
        this.l2Backend = l2Backend;
        this.redisTtl = redisTtl;
        this.invalidationService = invalidationService;
        this.metrics = metrics;
    }

    @Override
    public String getName() {
        return name;
    }

    @Override
    public Object getNativeCache() {
        return l1Cache.getNativeCache();
    }

    public CaffeineCache getL1Cache() {
        return l1Cache;
    }

    @Override
    public ValueWrapper get(Object key) {
        String keyStr = normalizeKey(key);
        ValueWrapper l1Hit = l1Cache.get(keyStr);
        if (l1Hit != null) {
            metrics.recordHit(name, "l1");
            return l1Hit;
        }
        metrics.recordMiss(name, "l1");

        if (l2Backend != null) {
            Optional<Object> l2Hit = l2Backend.get(name, keyStr);
            if (l2Hit.isPresent()) {
                Object value = l2Hit.get();
                metrics.recordHit(name, "l2");
                l1Cache.put(keyStr, value);
                return new SimpleValueWrapper(value);
            }
            metrics.recordMiss(name, "l2");
        }
        return null;
    }

    @Override
    @SuppressWarnings("unchecked")
    public <T> T get(Object key, Class<T> type) {
        ValueWrapper wrapper = get(key);
        if (wrapper == null) {
            return null;
        }
        Object value = wrapper.get();
        if (value == null) {
            return null;
        }
        if (type != null && !type.isInstance(value)) {
            log.warn("Cache '{}' key '{}' type mismatch: expected {}, got {} (evicting entry)",
                    name, key, type.getName(), value.getClass().getName());
            evictLocalOnly(normalizeKey(key));
            return null;
        }
        return (T) value;
    }

    @Override
    @SuppressWarnings("unchecked")
    public <T> T get(Object key, Callable<T> valueLoader) {
        ValueWrapper existing = get(key);
        if (existing != null) {
            return (T) existing.get();
        }
        long start = System.nanoTime();
        try {
            T loaded = valueLoader.call();
            metrics.recordLoadDuration(name, Duration.ofNanos(System.nanoTime() - start));
            if (loaded != null) {
                put(key, loaded);
            }
            return loaded;
        } catch (Exception ex) {
            throw new ValueRetrievalException(key, valueLoader, ex);
        }
    }

    @Override
    public void put(Object key, Object value) {
        if (value == null) {
            return;
        }
        String keyStr = normalizeKey(key);
        // Populate shared L2 first, then local L1.
        if (l2Backend != null) {
            l2Backend.put(name, keyStr, value, redisTtl);
        }
        l1Cache.put(keyStr, value);
    }

    @Override
    public void evict(Object key) {
        String keyStr = normalizeKey(key);
        if (invalidationService != null) {
            invalidationService.evictKey(name, keyStr);
        } else {
            evictLocalOnly(keyStr);
            if (l2Backend != null) {
                l2Backend.evict(name, keyStr);
            }
        }
    }

    @Override
    public void clear() {
        if (invalidationService != null) {
            invalidationService.clearCache(name);
        } else {
            clearLocalOnly();
            if (l2Backend != null) {
                l2Backend.clear(name);
            }
        }
    }

    /** Local-only L1 eviction called directly after commit or from Pub/Sub sync. */
    public void evictLocalOnly(String keyStr) {
        l1Cache.evict(keyStr);
    }

    /** Local-only L1 clear called directly after commit or from Pub/Sub sync. */
    public void clearLocalOnly() {
        l1Cache.clear();
    }

    private static String normalizeKey(Object key) {
        return key == null ? "null" : String.valueOf(key);
    }
}
