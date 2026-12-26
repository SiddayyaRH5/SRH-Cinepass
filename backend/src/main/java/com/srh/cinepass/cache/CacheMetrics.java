package com.srh.cinepass.cache;

import io.micrometer.core.instrument.Counter;
import io.micrometer.core.instrument.MeterRegistry;
import io.micrometer.core.instrument.Timer;
import org.springframework.beans.factory.ObjectProvider;

import java.time.Duration;
import java.util.concurrent.TimeUnit;

/**
 * Micrometer-backed cache observability helper.
 *
 * <p>Gracefully degrades to no-op when no {@link MeterRegistry} is registered
 * (for example in isolated unit tests). Never attaches cache keys or values as
 * metric tags so cardinality remains bounded and no user data is exposed.</p>
 */
public class CacheMetrics {

    private final MeterRegistry registry;

    public CacheMetrics(ObjectProvider<MeterRegistry> registryProvider) {
        this.registry = registryProvider == null ? null : registryProvider.getIfAvailable();
    }

    public CacheMetrics(MeterRegistry registry) {
        this.registry = registry;
    }

    public void recordHit(String cacheName, String layer) {
        increment("cinepass.cache.hits", cacheName, layer);
    }

    public void recordMiss(String cacheName, String layer) {
        increment("cinepass.cache.misses", cacheName, layer);
    }

    public void recordError(String cacheName, String layer) {
        increment("cinepass.cache.errors", cacheName, layer);
    }

    public void recordInvalidation(String cacheName, String scope) {
        if (registry == null) return;
        Counter.builder("cinepass.cache.invalidations")
                .tag("cache", safe(cacheName))
                .tag("scope", safe(scope))
                .register(registry)
                .increment();
    }

    public void recordLoadDuration(String cacheName, Duration duration) {
        if (registry == null || duration == null) return;
        Timer.builder("cinepass.cache.load.duration")
                .tag("cache", safe(cacheName))
                .register(registry)
                .record(duration.toNanos(), TimeUnit.NANOSECONDS);
    }

    public void recordRedisLatency(String operation, long durationNanos) {
        if (registry == null) return;
        Timer.builder("cinepass.cache.redis.latency")
                .tag("operation", safe(operation))
                .register(registry)
                .record(durationNanos, TimeUnit.NANOSECONDS);
    }

    private void increment(String meterName, String cacheName, String layer) {
        if (registry == null) return;
        Counter.builder(meterName)
                .tag("cache", safe(cacheName))
                .tag("layer", safe(layer))
                .register(registry)
                .increment();
    }

    private static String safe(String value) {
        return (value == null || value.isBlank()) ? "unknown" : value;
    }
}
