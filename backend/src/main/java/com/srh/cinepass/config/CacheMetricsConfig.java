package com.srh.cinepass.config;

import com.github.benmanes.caffeine.cache.Cache;
import com.srh.cinepass.cache.HybridCache;
import com.srh.cinepass.cache.HybridCacheManager;
import com.srh.cinepass.cache.RedisCircuitBreaker;
import io.micrometer.core.instrument.Gauge;
import io.micrometer.core.instrument.MeterRegistry;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.context.annotation.Configuration;

import jakarta.annotation.PostConstruct;

/**
 * Registers bounded-cardinality Micrometer gauges for L1 Caffeine statistics
 * and the L2 Redis circuit breaker state.
 *
 * <p>No cache keys, payloads, or user identifiers are ever emitted as tags.</p>
 */
@Configuration
public class CacheMetricsConfig {

    private final HybridCacheManager cacheManager;
    private final RedisCircuitBreaker circuitBreaker;
    private final MeterRegistry meterRegistry;

    public CacheMetricsConfig(
            HybridCacheManager cacheManager,
            RedisCircuitBreaker circuitBreaker,
            ObjectProvider<MeterRegistry> meterRegistryProvider) {
        this.cacheManager = cacheManager;
        this.circuitBreaker = circuitBreaker;
        this.meterRegistry = meterRegistryProvider.getIfAvailable();
    }

    @PostConstruct
    public void registerGauges() {
        if (meterRegistry == null) {
            return;
        }

        Gauge.builder("cinepass.cache.redis.circuit_breaker.state", circuitBreaker,
                        cb -> switch (cb.getState()) {
                            case CLOSED -> 0.0;
                            case HALF_OPEN -> 1.0;
                            case OPEN -> 2.0;
                        })
                .description("Redis L2 circuit breaker state (0=CLOSED, 1=HALF_OPEN, 2=OPEN)")
                .register(meterRegistry);

        Gauge.builder("cinepass.cache.redis.circuit_breaker.failures", circuitBreaker,
                        cb -> (double) cb.getConsecutiveFailures())
                .description("Consecutive Redis L2 operation failures")
                .register(meterRegistry);

        cacheManager.getHybridCaches().forEach((name, hybridCache) -> registerCacheGauges(name, hybridCache));
    }

    private void registerCacheGauges(String cacheName, HybridCache hybridCache) {
        Cache<Object, Object> nativeCache = hybridCache.getL1Cache().getNativeCache();

        Gauge.builder("cinepass.cache.l1.size", nativeCache, c -> (double) c.estimatedSize())
                .tag("cache", cacheName)
                .description("Estimated number of entries in L1 Caffeine cache")
                .register(meterRegistry);

        Gauge.builder("cinepass.cache.l1.hit_rate", nativeCache, c -> c.stats().hitRate())
                .tag("cache", cacheName)
                .description("Cumulative hit rate of L1 Caffeine cache")
                .register(meterRegistry);

        Gauge.builder("cinepass.cache.l1.evictions", nativeCache, c -> (double) c.stats().evictionCount())
                .tag("cache", cacheName)
                .description("Total evictions from L1 Caffeine cache")
                .register(meterRegistry);
    }
}
