package com.srh.cinepass.repository;

import com.srh.cinepass.entity.MovieReview;
import jakarta.persistence.LockModeType;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.Optional;

public interface MovieReviewRepository extends JpaRepository<MovieReview, Long> {
    Page<MovieReview> findAllByMovieIdAndStatus(Long movieId, String status, Pageable pageable);
    Page<MovieReview> findAllByUserId(Long userId, Pageable pageable);
    Page<MovieReview> findAllByStatus(String status, Pageable pageable);
    Optional<MovieReview> findByUserIdAndMovieId(Long userId, Long movieId);
    boolean existsByMovieIdAndUserId(Long movieId, Long userId);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT r FROM MovieReview r WHERE r.id = :reviewId")
    Optional<MovieReview> findByIdForUpdate(@Param("reviewId") Long reviewId);

    @Query("""
            SELECT COUNT(r) AS reviewCount,
                   AVG(r.overallRating) AS averageRating,
                   AVG(r.storyRating) AS storyRating,
                   AVG(r.actingRating) AS actingRating,
                   AVG(r.directionRating) AS directionRating,
                   AVG(r.visualsRating) AS visualsRating,
                   AVG(r.musicRating) AS musicRating
            FROM MovieReview r
            WHERE r.movieId = :movieId AND r.status = 'PUBLISHED'
            """)
    MovieReviewSummaryProjection summarizePublished(@Param("movieId") Long movieId);

    @Query("""
            SELECT COUNT(r) AS reviewCount,
                   AVG(r.overallRating) AS averageRating,
                   AVG(r.storyRating) AS storyRating,
                   AVG(r.actingRating) AS actingRating,
                   AVG(r.directionRating) AS directionRating,
                   AVG(r.visualsRating) AS visualsRating,
                   AVG(r.musicRating) AS musicRating
            FROM MovieReview r
            WHERE r.movieId = :movieId AND r.status = 'PUBLISHED' AND r.verifiedAttendance = false
            """)
    MovieReviewSummaryProjection summarizePublishedGeneral(@Param("movieId") Long movieId);

    @Query("""
            SELECT COUNT(r) AS reviewCount,
                   AVG(r.overallRating) AS averageRating,
                   AVG(r.storyRating) AS storyRating,
                   AVG(r.actingRating) AS actingRating,
                   AVG(r.directionRating) AS directionRating,
                   AVG(r.visualsRating) AS visualsRating,
                   AVG(r.musicRating) AS musicRating
            FROM MovieReview r
            WHERE r.movieId = :movieId AND r.status = 'PUBLISHED' AND r.verifiedAttendance = true
            """)
    MovieReviewSummaryProjection summarizePublishedVerified(@Param("movieId") Long movieId);
}
