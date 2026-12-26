package com.srh.cinepass.dto;

import com.srh.cinepass.entity.Movie;

import java.util.List;

/**
 * Stable, Redis-JSON-safe paginated response for public movie catalogue listings.
 * Avoids caching Spring Data {@code PageImpl} directly in L2 Redis.
 */
public record MoviePageResponse(
        List<Movie> content,
        int page,
        int size,
        int maxPageSize,
        long totalElements,
        int totalPages
) {}
