package com.srh.cinepass.cache;

import com.srh.cinepass.config.CacheProperties;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.data.redis.connection.RedisConnection;
import org.springframework.data.redis.core.Cursor;
import org.springframework.data.redis.core.ScanOptions;
import org.springframework.data.redis.core.StringRedisTemplate;
import tools.jackson.databind.JavaType;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;

/**
 * Safe JSON-based L2 Redis backend using {@link StringRedisTemplate} and Jackson 3.
 *
 * <p>Security properties:</p>
 * <ul>
 *   <li>No Java native serialization or deserialization is ever used.</li>
 *   <li>Every cached value is wrapped in a versioned JSON envelope whose type
 *       metadata is checked against a strict class allowlist before deserializing.</li>
 *   <li>Namespace clears use cursor-based {@code SCAN} rather than blocking {@code KEYS *}.</li>
 *   <li>A {@link RedisCircuitBreaker} isolates Redis outages so booking flows never stall.</li>
 * </ul>
 */
public class JsonRedisCacheBackend implements RedisCacheBackend {

    private static final Logger log = LoggerFactory.getLogger(JsonRedisCacheBackend.class);
    private static final int ENVELOPE_VERSION = 1;
    private static final String NULL_MARKER = "NULL";
    private static final int SCAN_COUNT = 200;

    private static final List<String> ALLOWED_PACKAGE_PREFIXES = List.of(
            "com.srh.cinepass.entity.",
            "com.srh.cinepass.dto.",
            "java.lang.",
            "java.util.",
            "java.time.",
            "java.math."
    );

    private final StringRedisTemplate redisTemplate;
    private final ObjectMapper objectMapper;
    private final CacheProperties properties;
    private final RedisCircuitBreaker circuitBreaker;
    private final CacheMetrics metrics;

    public JsonRedisCacheBackend(
            StringRedisTemplate redisTemplate,
            ObjectMapper objectMapper,
            CacheProperties properties,
            RedisCircuitBreaker circuitBreaker,
            CacheMetrics metrics) {
        this.redisTemplate = redisTemplate;
        this.objectMapper = objectMapper;
        this.properties = properties;
        this.circuitBreaker = circuitBreaker;
        this.metrics = metrics;
    }

    @Override
    public Optional<Object> get(String cacheName, String key) {
        if (!circuitBreaker.allowRequest()) {
            return Optional.empty();
        }
        String redisKey = buildKey(cacheName, key);
        long start = System.nanoTime();
        try {
            String raw = redisTemplate.opsForValue().get(redisKey);
            metrics.recordRedisLatency("get", System.nanoTime() - start);
            circuitBreaker.recordSuccess();
            if (raw == null || raw.isBlank()) {
                return Optional.empty();
            }
            return deserialize(cacheName, redisKey, raw);
        } catch (Exception ex) {
            metrics.recordRedisLatency("get", System.nanoTime() - start);
            metrics.recordError(cacheName, "l2");
            circuitBreaker.recordFailure();
            log.warn("Redis GET failed for cache '{}' (breaker={}): {}",
                    cacheName, circuitBreaker.getState(), ex.getMessage());
            return Optional.empty();
        }
    }

    @Override
    public void put(String cacheName, String key, Object value, Duration ttl) {
        if (!circuitBreaker.allowRequest()) {
            return;
        }
        String redisKey = buildKey(cacheName, key);
        Duration effectiveTtl = (ttl == null || ttl.isZero() || ttl.isNegative())
                ? properties.specFor(cacheName).getRedisTtl()
                : ttl;
        long start = System.nanoTime();
        try {
            String json = serialize(value);
            if (json == null) {
                return;
            }
            redisTemplate.opsForValue().set(redisKey, json, effectiveTtl);
            metrics.recordRedisLatency("set", System.nanoTime() - start);
            circuitBreaker.recordSuccess();
        } catch (Exception ex) {
            metrics.recordRedisLatency("set", System.nanoTime() - start);
            metrics.recordError(cacheName, "l2");
            circuitBreaker.recordFailure();
            log.warn("Redis SET failed for cache '{}' (breaker={}): {}",
                    cacheName, circuitBreaker.getState(), ex.getMessage());
        }
    }

    @Override
    public void evict(String cacheName, String key) {
        if (!circuitBreaker.allowRequest()) {
            return;
        }
        String redisKey = buildKey(cacheName, key);
        long start = System.nanoTime();
        try {
            redisTemplate.delete(redisKey);
            metrics.recordRedisLatency("del", System.nanoTime() - start);
            circuitBreaker.recordSuccess();
        } catch (Exception ex) {
            metrics.recordRedisLatency("del", System.nanoTime() - start);
            metrics.recordError(cacheName, "l2");
            circuitBreaker.recordFailure();
            log.warn("Redis DEL failed for cache '{}' (breaker={}): {}",
                    cacheName, circuitBreaker.getState(), ex.getMessage());
        }
    }

    @Override
    public void clear(String cacheName) {
        if (!circuitBreaker.allowRequest()) {
            return;
        }
        String pattern = buildPrefix(cacheName) + "*";
        long start = System.nanoTime();
        try {
            Set<String> keysToDelete = new HashSet<>();
            redisTemplate.execute((RedisConnection connection) -> {
                ScanOptions options = ScanOptions.scanOptions()
                        .match(pattern)
                        .count(SCAN_COUNT)
                        .build();
                try (Cursor<byte[]> cursor = connection.keyCommands().scan(options)) {
                    while (cursor.hasNext()) {
                        keysToDelete.add(new String(cursor.next(), StandardCharsets.UTF_8));
                    }
                }
                return null;
            });
            if (!keysToDelete.isEmpty()) {
                redisTemplate.delete(keysToDelete);
            }
            metrics.recordRedisLatency("clear", System.nanoTime() - start);
            circuitBreaker.recordSuccess();
        } catch (Exception ex) {
            metrics.recordRedisLatency("clear", System.nanoTime() - start);
            metrics.recordError(cacheName, "l2");
            circuitBreaker.recordFailure();
            log.warn("Redis CLEAR failed for cache '{}' (breaker={}): {}",
                    cacheName, circuitBreaker.getState(), ex.getMessage());
        }
    }

    @Override
    public void publishInvalidation(CacheInvalidationMessage message) {
        if (!circuitBreaker.allowRequest() || message == null) {
            return;
        }
        long start = System.nanoTime();
        try {
            String payload = objectMapper.writeValueAsString(message);
            redisTemplate.convertAndSend(properties.getRedis().getInvalidationChannel(), payload);
            metrics.recordRedisLatency("publish", System.nanoTime() - start);
            circuitBreaker.recordSuccess();
        } catch (Exception ex) {
            metrics.recordRedisLatency("publish", System.nanoTime() - start);
            metrics.recordError(message.cacheName(), "l2_pubsub");
            circuitBreaker.recordFailure();
            log.warn("Redis Pub/Sub invalidation publish failed for cache '{}': {}",
                    message.cacheName(), ex.getMessage());
        }
    }

    @Override
    public boolean isAvailable() {
        return circuitBreaker.getState() != RedisCircuitBreaker.State.OPEN;
    }

    @Override
    public boolean ping() {
        long start = System.nanoTime();
        try {
            String pong = redisTemplate.execute((RedisConnection conn) -> conn.ping());
            metrics.recordRedisLatency("ping", System.nanoTime() - start);
            boolean ok = "PONG".equalsIgnoreCase(pong);
            if (ok) {
                circuitBreaker.recordSuccess();
            } else {
                circuitBreaker.recordFailure();
            }
            return ok;
        } catch (Exception ex) {
            metrics.recordRedisLatency("ping", System.nanoTime() - start);
            circuitBreaker.recordFailure();
            return false;
        }
    }

    private String serialize(Object value) {
        if (value == null) {
            return objectMapper.writeValueAsString(new CacheEnvelope(ENVELOPE_VERSION, NULL_MARKER, null, null));
        }
        if (value instanceof List<?> list) {
            String elementType = null;
            for (Object item : list) {
                if (item != null) {
                    elementType = item.getClass().getName();
                    if (!isAllowedClassName(elementType)) {
                        log.debug("Skipping Redis caching for non-allowlisted list element type {}", elementType);
                        return null;
                    }
                    break;
                }
            }
            String data = objectMapper.writeValueAsString(list);
            return objectMapper.writeValueAsString(
                    new CacheEnvelope(ENVELOPE_VERSION, "LIST", elementType, data));
        }
        String className = value.getClass().getName();
        if (!isAllowedClassName(className)) {
            log.debug("Skipping Redis caching for non-allowlisted value type {}", className);
            return null;
        }
        String data = objectMapper.writeValueAsString(value);
        return objectMapper.writeValueAsString(
                new CacheEnvelope(ENVELOPE_VERSION, "VALUE", className, data));
    }

    private Optional<Object> deserialize(String cacheName, String redisKey, String raw) {
        try {
            JsonNode root = objectMapper.readTree(raw);
            if (root == null || root.path("version").asInt(0) != ENVELOPE_VERSION) {
                safeDeleteCorruptEntry(redisKey);
                return Optional.empty();
            }
            String kind = root.path("kind").asText("");
            if (NULL_MARKER.equals(kind)) {
                return Optional.empty();
            }
            String typeName = root.path("type").isNull() ? null : root.path("type").asText(null);
            String dataJson = root.path("data").asText(null);
            if (dataJson == null) {
                safeDeleteCorruptEntry(redisKey);
                return Optional.empty();
            }
            if ("LIST".equals(kind)) {
                if (typeName == null || typeName.isBlank()) {
                    return Optional.of(new ArrayList<>());
                }
                if (!isAllowedClassName(typeName)) {
                    log.warn("Rejected disallowed class '{}' in Redis cache '{}'", typeName, cacheName);
                    safeDeleteCorruptEntry(redisKey);
                    return Optional.empty();
                }
                Class<?> elementClass = Class.forName(typeName);
                JavaType listType = objectMapper.getTypeFactory()
                        .constructCollectionType(List.class, elementClass);
                return Optional.ofNullable(objectMapper.readValue(dataJson, listType));
            }
            if ("VALUE".equals(kind) && typeName != null) {
                if (!isAllowedClassName(typeName)) {
                    log.warn("Rejected disallowed class '{}' in Redis cache '{}'", typeName, cacheName);
                    safeDeleteCorruptEntry(redisKey);
                    return Optional.empty();
                }
                Class<?> valueClass = Class.forName(typeName);
                return Optional.ofNullable(objectMapper.readValue(dataJson, valueClass));
            }
            safeDeleteCorruptEntry(redisKey);
            return Optional.empty();
        } catch (Exception ex) {
            log.warn("Failed to deserialize Redis entry in cache '{}': {} (evicting entry)",
                    cacheName, ex.getMessage());
            metrics.recordError(cacheName, "l2_deserialize");
            safeDeleteCorruptEntry(redisKey);
            return Optional.empty();
        }
    }

    private void safeDeleteCorruptEntry(String redisKey) {
        try {
            redisTemplate.delete(redisKey);
        } catch (Exception ignored) {
            // Best-effort cleanup only.
        }
    }

    static boolean isAllowedClassName(String className) {
        if (className == null || className.isBlank()) return false;
        for (String prefix : ALLOWED_PACKAGE_PREFIXES) {
            if (className.startsWith(prefix)) {
                return true;
            }
        }
        return false;
    }

    private String buildPrefix(String cacheName) {
        String root = properties.getRedis().getKeyPrefix();
        if (root == null || root.isBlank()) {
            root = "cinepass:cache:";
        }
        if (!root.endsWith(":")) {
            root = root + ":";
        }
        return root + cacheName + ":";
    }

    private String buildKey(String cacheName, String key) {
        return buildPrefix(cacheName) + key;
    }

    private record CacheEnvelope(int version, String kind, String type, String data) {}
}
