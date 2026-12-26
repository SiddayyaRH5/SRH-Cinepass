package com.srh.cinepass.jobs;

import java.time.Instant;
import java.util.Map;

/**
 * Represents a background job that exhausted all retry attempts and was moved
 * to the dead-letter queue for inspection or manual replay.
 */
public record DeadLetterEntry(
        String jobId,
        String type,
        Map<String, String> payload,
        int attempts,
        String errorMessage,
        Instant createdAt,
        Instant failedAt
) {}
