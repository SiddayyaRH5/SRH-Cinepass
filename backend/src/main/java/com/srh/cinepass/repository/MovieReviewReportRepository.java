package com.srh.cinepass.repository;

import com.srh.cinepass.entity.MovieReviewReport;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Optional;

public interface MovieReviewReportRepository extends JpaRepository<MovieReviewReport, Long> {
    Optional<MovieReviewReport> findByReviewIdAndUserId(Long reviewId, Long userId);
    Page<MovieReviewReport> findAllByStatus(String status, Pageable pageable);
}
