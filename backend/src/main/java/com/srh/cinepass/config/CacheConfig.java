package com.srh.cinepass.config;

import com.srh.cinepass.cache.CacheInvalidationService;
import com.srh.cinepass.cache.CacheMetrics;
import com.srh.cinepass.cache.HybridCacheManager;
import com.srh.cinepass.cache.RedisCacheBackend;
import com.srh.cinepass.cache.RedisCircuitBreaker;
import io.micrometer.core.instrument.MeterRegistry;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.cache.annotation.EnableCaching;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Primary;

/**
 * Centralized hybrid cache configuration (L1 Caffeine + optional L2 Redis).
 *
 * <p>Exposes exactly one {@link org.springframework.cache.CacheManager} bean
 * ({@link HybridCacheManager}) so Spring caching annotations ({@code @Cacheable},
 * {@code @CacheEvict}) transparently benefit from instance-local L1 speed,
 * optional shared L2 Redis distribution, transaction-aware {@code afterCommit()}
 * invalidation, and Pub/Sub cross-instance synchronization.</p>
 *
 * <p>Approved public catalogue caches only:</p>
 * <ul>
 *   <li><b>movies</b> — public movie catalogue (L2 4m / L1 2m write, 1m access, 500 max).</li>
 *   <li><b>movie-details</b> — individual movie details (L2 7m / L1 3m write, 2m access, 1000 max).</li>
 *   <li><b>genres</b> — recommendation genre/language options (L2 45m / L1 15m write, 10m access, 100 max).</li>
 *   <li><b>theatres</b> — public theatre listings (L2 7m / L1 3m write, 2m access, 300 max).</li>
 *   <li><b>showtimes</b> — show schedules by movie/theatre/date (L2 45s / L1 20s write, 15s access, 800 max).</li>
 *   <li><b>reviews</b> — aggregate published review summaries (L2 2m / L1 45s write, 30s access, 1000 max).</li>
 * </ul>
 *
 * <p>Never cache live seat availability, seat locks, booking state, payment
 * verification, Razorpay webhooks, refunds, tickets, or authorization decisions.</p>
 */
@Configuration
@EnableCaching
@EnableConfigurationProperties(CacheProperties.class)
public class CacheConfig {

    @Bean
    public CacheMetrics cacheMetrics(ObjectProvider<MeterRegistry> meterRegistryProvider) {
        return new CacheMetrics(meterRegistryProvider);
    }

    @Bean
    public RedisCircuitBreaker redisCircuitBreaker(CacheProperties properties) {
        CacheProperties.Redis redis = properties.getRedis();
        return new RedisCircuitBreaker(
                redis.getCircuitBreakerFailureThreshold(),
                redis.getCircuitBreakerOpenDuration());
    }

    @Bean
    public CacheInvalidationService cacheInvalidationService(
            ObjectProvider<RedisCacheBackend> redisBackendProvider,
            CacheMetrics cacheMetrics) {
        return new CacheInvalidationService(redisBackendProvider.getIfAvailable(), cacheMetrics);
    }

    @Bean
    @Primary
    public HybridCacheManager cacheManager(
            CacheProperties properties,
            ObjectProvider<RedisCacheBackend> redisBackendProvider,
            CacheInvalidationService cacheInvalidationService,
            CacheMetrics cacheMetrics) {
        return new HybridCacheManager(
                properties,
                redisBackendProvider.getIfAvailable(),
                cacheInvalidationService,
                cacheMetrics);
    }
}
