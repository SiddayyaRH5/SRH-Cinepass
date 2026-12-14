package com.srh.cinepass.repository;

import com.srh.cinepass.entity.MovieVibeVote;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import java.util.Optional;

public interface MovieVibeVoteRepository extends JpaRepository<MovieVibeVote, Long> {
    long countByMovieIdAndVerdict(Long movieId, String verdict);
    Optional<MovieVibeVote> findByMovieIdAndUserId(Long movieId, Long userId);
    java.util.List<MovieVibeVote> findAllByUserIdOrderByUpdatedAtDesc(Long userId);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT v FROM MovieVibeVote v WHERE v.movieId = :movieId AND v.user.id = :userId")
    Optional<MovieVibeVote> findByMovieAndUserForUpdate(
            @Param("movieId") Long movieId, @Param("userId") Long userId);
}