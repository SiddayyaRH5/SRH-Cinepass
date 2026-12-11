package com.srh.cinepass.repository;

import com.srh.cinepass.entity.MovieReviewModerationHistory;
import org.springframework.data.jpa.repository.JpaRepository;

public interface MovieReviewModerationHistoryRepository
        extends JpaRepository<MovieReviewModerationHistory, Long> {
}
