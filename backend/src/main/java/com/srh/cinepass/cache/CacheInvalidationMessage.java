package com.srh.cinepass.cache;

/**
 * Pub/Sub payload broadcast across backend instances when a cache entry or
 * namespace is invalidated after a successful database commit.
 *
 * @param cacheName        target logical cache name (e.g. "movies", "theatres")
 * @param key              stringified cache key, or {@code null} when {@code clearAll} is true
 * @param clearAll         when true, all entries in {@code cacheName} are invalidated locally
 * @param originInstanceId sender identifier so the origin ignores its own echo
 * @param timestampEpochMs epoch timestamp in milliseconds for observability
 */
public record CacheInvalidationMessage(
        String cacheName,
        String key,
        boolean clearAll,
        String originInstanceId,
        long timestampEpochMs
) {}
