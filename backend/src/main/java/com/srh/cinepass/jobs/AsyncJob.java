package com.srh.cinepass.jobs;

import java.time.Instant;
import java.util.Map;

/**
 * Immutable metadata envelope describing an asynchronous background job.
 */
public record AsyncJob(
        String id,
        String type,
        Map<String, String> payload,
        int attempt,
        int maxAttempts,
        Instant createdAt,
        String lastError
) {}
