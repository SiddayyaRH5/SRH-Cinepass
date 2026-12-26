package com.srh.cinepass.config;

import org.springframework.boot.context.properties.ConfigurationProperties;

import java.time.Duration;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Strongly typed configuration for SRH CinePass hybrid L1 (Caffeine) + L2 (Redis) caching.
 *
 * <p>All Redis connection parameters are injected via environment variables
 * ({@code REDIS_HOST}, {@code REDIS_PORT}, {@code REDIS_PASSWORD},
 * {@code REDIS_SSL_ENABLED}, {@code REDIS_TIMEOUT}, {@code REDIS_DATABASE}).
 * No credentials are ever hardcoded.</p>
 */
@ConfigurationProperties(prefix = "app.cache")
public class CacheProperties {

    /** Master switch for caching. When false, reads bypass cache directly to the DB. */
    private boolean enabled = true;

    private Redis redis = new Redis();

    /** Per-cache TTL and capacity tuning. */
    private Map<String, CacheSpec> specs = defaultSpecs();

    private static Map<String, CacheSpec> defaultSpecs() {
        Map<String, CacheSpec> map = new LinkedHashMap<>();
        map.put("movies", new CacheSpec(Duration.ofMinutes(4), Duration.ofMinutes(2), Duration.ofMinutes(1), 500));
        map.put("movie-details", new CacheSpec(Duration.ofMinutes(7), Duration.ofMinutes(3), Duration.ofMinutes(2), 1000));
        map.put("genres", new CacheSpec(Duration.ofMinutes(45), Duration.ofMinutes(15), Duration.ofMinutes(10), 100));
        map.put("theatres", new CacheSpec(Duration.ofMinutes(7), Duration.ofMinutes(3), Duration.ofMinutes(2), 300));
        map.put("showtimes", new CacheSpec(Duration.ofSeconds(45), Duration.ofSeconds(20), Duration.ofSeconds(15), 800));
        map.put("reviews", new CacheSpec(Duration.ofMinutes(2), Duration.ofSeconds(45), Duration.ofSeconds(30), 1000));
        return map;
    }

    public CacheSpec specFor(String cacheName) {
        return specs.getOrDefault(
                cacheName,
                new CacheSpec(Duration.ofMinutes(3), Duration.ofMinutes(1), Duration.ofSeconds(45), 300));
    }

    public boolean isEnabled() {
        return enabled;
    }

    public void setEnabled(boolean enabled) {
        this.enabled = enabled;
    }

    public Redis getRedis() {
        return redis;
    }

    public void setRedis(Redis redis) {
        this.redis = redis;
    }

    public Map<String, CacheSpec> getSpecs() {
        return specs;
    }

    public void setSpecs(Map<String, CacheSpec> specs) {
        this.specs = specs;
    }

    public static class CacheSpec {
        private Duration redisTtl;
        private Duration l1WriteTtl;
        private Duration l1AccessTtl;
        private long l1MaxSize;

        public CacheSpec() {
            this(Duration.ofMinutes(3), Duration.ofMinutes(1), Duration.ofSeconds(45), 300);
        }

        public CacheSpec(Duration redisTtl, Duration l1WriteTtl, Duration l1AccessTtl, long l1MaxSize) {
            this.redisTtl = redisTtl;
            this.l1WriteTtl = l1WriteTtl;
            this.l1AccessTtl = l1AccessTtl;
            this.l1MaxSize = l1MaxSize;
        }

        public Duration getRedisTtl() {
            return redisTtl;
        }

        public void setRedisTtl(Duration redisTtl) {
            this.redisTtl = redisTtl;
        }

        public Duration getL1WriteTtl() {
            return l1WriteTtl;
        }

        public void setL1WriteTtl(Duration l1WriteTtl) {
            this.l1WriteTtl = l1WriteTtl;
        }

        public Duration getL1AccessTtl() {
            return l1AccessTtl;
        }

        public void setL1AccessTtl(Duration l1AccessTtl) {
            this.l1AccessTtl = l1AccessTtl;
        }

        public long getL1MaxSize() {
            return l1MaxSize;
        }

        public void setL1MaxSize(long l1MaxSize) {
            this.l1MaxSize = l1MaxSize;
        }
    }

    public static class Redis {
        /** Disabled by default so local dev runs cleanly with Caffeine alone. */
        private boolean enabled = false;
        private String host = "localhost";
        private int port = 6379;
        private String password = "";
        private boolean sslEnabled = false;
        private int database = 0;
        private Duration connectTimeout = Duration.ofSeconds(2);
        private Duration commandTimeout = Duration.ofMillis(1500);
        private String keyPrefix = "cinepass:cache:";
        private String invalidationChannel = "cinepass:cache:invalidation";
        private int circuitBreakerFailureThreshold = 3;
        private Duration circuitBreakerOpenDuration = Duration.ofSeconds(30);

        public boolean isEnabled() {
            return enabled;
        }

        public void setEnabled(boolean enabled) {
            this.enabled = enabled;
        }

        public String getHost() {
            return host;
        }

        public void setHost(String host) {
            this.host = host;
        }

        public int getPort() {
            return port;
        }

        public void setPort(int port) {
            this.port = port;
        }

        public String getPassword() {
            return password;
        }

        public void setPassword(String password) {
            this.password = password;
        }

        public boolean isSslEnabled() {
            return sslEnabled;
        }

        public void setSslEnabled(boolean sslEnabled) {
            this.sslEnabled = sslEnabled;
        }

        public int getDatabase() {
            return database;
        }

        public void setDatabase(int database) {
            this.database = database;
        }

        public Duration getConnectTimeout() {
            return connectTimeout;
        }

        public void setConnectTimeout(Duration connectTimeout) {
            this.connectTimeout = connectTimeout;
        }

        public Duration getCommandTimeout() {
            return commandTimeout;
        }

        public void setCommandTimeout(Duration commandTimeout) {
            this.commandTimeout = commandTimeout;
        }

        public String getKeyPrefix() {
            return keyPrefix;
        }

        public void setKeyPrefix(String keyPrefix) {
            this.keyPrefix = keyPrefix;
        }

        public String getInvalidationChannel() {
            return invalidationChannel;
        }

        public void setInvalidationChannel(String invalidationChannel) {
            this.invalidationChannel = invalidationChannel;
        }

        public int getCircuitBreakerFailureThreshold() {
            return circuitBreakerFailureThreshold;
        }

        public void setCircuitBreakerFailureThreshold(int circuitBreakerFailureThreshold) {
            this.circuitBreakerFailureThreshold = circuitBreakerFailureThreshold;
        }

        public Duration getCircuitBreakerOpenDuration() {
            return circuitBreakerOpenDuration;
        }

        public void setCircuitBreakerOpenDuration(Duration circuitBreakerOpenDuration) {
            this.circuitBreakerOpenDuration = circuitBreakerOpenDuration;
        }
    }
}
