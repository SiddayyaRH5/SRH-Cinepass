package com.srh.cinepass.repository;

import com.srh.cinepass.entity.MovieReviewVote;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.Optional;

public interface MovieReviewVoteRepository extends JpaRepository<MovieReviewVote, Long> {
    Optional<MovieReviewVote> findByReviewIdAndUserId(Long reviewId, Long userId);
    List<MovieReviewVote> findAllByUserIdAndReviewIdIn(Long userId, List<Long> reviewIds);

    @Query("""
            SELECT v.review.id, COUNT(v)
            FROM MovieReviewVote v
            WHERE v.review.id IN :reviewIds
            GROUP BY v.review.id
            """)
    List<Object[]> countByReviewIds(@Param("reviewIds") List<Long> reviewIds);
}
