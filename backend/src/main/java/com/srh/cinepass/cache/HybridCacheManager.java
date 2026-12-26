package com.srh.cinepass.cache;

import com.github.benmanes.caffeine.cache.Caffeine;
import com.srh.cinepass.config.CacheProperties;
import org.springframework.cache.Cache;
import org.springframework.cache.CacheManager;
import org.springframework.cache.caffeine.CaffeineCache;
import org.springframework.cache.support.NoOpCache;

import java.util.Collection;
import java.util.Collections;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Single unified {@link CacheManager} managing two-tier {@link HybridCache}
 * instances (L1 Caffeine + optional L2 Redis) for approved public catalogue
 * caches. Transactional booking, seat, payment, and security data must never
 * be routed through this manager.
 */
public class HybridCacheManager implements CacheManager {

    private final CacheProperties properties;
    private final RedisCacheBackend redisBackend;
    private final CacheInvalidationService invalidationService;
    private final CacheMetrics metrics;
    private final Map<String, HybridCache> caches = new ConcurrentHashMap<>();

    public HybridCacheManager(
            CacheProperties properties,
            RedisCacheBackend redisBackend,
            CacheInvalidationService invalidationService,
            CacheMetrics metrics) {
        this.properties = properties;
        this.redisBackend = redisBackend;
        this.invalidationService = invalidationService;
        this.metrics = metrics;

        if (this.invalidationService != null) {
            this.invalidationService.registerLocalCallbacks(
                    this::evictLocalOnly,
                    this::clearLocalOnly
            );
        }

        // Pre-create known public caches so stats gauges and names are registered at startup.
        properties.getSpecs().keySet().forEach(this::getOrCreateHybridCache);
    }

    @Override
    public Cache getCache(String name) {
        if (!properties.isEnabled()) {
            return new NoOpCache(name);
        }
        return getOrCreateHybridCache(name);
    }

    @Override
    public Collection<String> getCacheNames() {
        return Collections.unmodifiableSet(caches.keySet());
    }

    public Map<String, HybridCache> getHybridCaches() {
        return Collections.unmodifiableMap(caches);
    }

    public void evictLocalOnly(String cacheName, String key) {
        HybridCache cache = caches.get(cacheName);
        if (cache != null) {
            cache.evictLocalOnly(key);
        }
    }

    public void clearLocalOnly(String cacheName) {
        HybridCache cache = caches.get(cacheName);
        if (cache != null) {
            cache.clearLocalOnly();
        }
    }

    private HybridCache getOrCreateHybridCache(String name) {
        return caches.computeIfAbsent(name, cacheName -> {
            CacheProperties.CacheSpec spec = properties.specFor(cacheName);
            Caffeine<Object, Object> builder = Caffeine.newBuilder()
                    .maximumSize(Math.max(10L, spec.getL1MaxSize()))
                    .expireAfterWrite(spec.getL1WriteTtl())
                    .expireAfterAccess(spec.getL1AccessTtl())
                    .recordStats();
            CaffeineCache l1 = new CaffeineCache(cacheName, builder.build(), false);
            return new HybridCache(
                    cacheName,
                    l1,
                    redisBackend,
                    spec.getRedisTtl(),
                    invalidationService,
                    metrics
            );
        });
    }
}
