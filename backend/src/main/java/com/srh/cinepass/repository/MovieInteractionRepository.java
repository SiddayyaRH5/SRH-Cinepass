package com.srh.cinepass.repository;

import com.srh.cinepass.entity.InteractionType;
import com.srh.cinepass.entity.MovieInteraction;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.Optional;

public interface MovieInteractionRepository
        extends JpaRepository<MovieInteraction, Long> {

    List<MovieInteraction> findByUserIdOrderByUpdatedAtDesc(Long userId);

    List<MovieInteraction> findByUserIdAndInteractionTypeOrderByUpdatedAtDesc(
            Long userId,
            InteractionType interactionType);

    List<MovieInteraction> findByInteractionType(InteractionType interactionType);

    Optional<MovieInteraction> findByUserIdAndMovieIdAndInteractionType(
            Long userId,
            Long movieId,
            InteractionType interactionType);

    boolean existsByUserIdAndMovieIdAndInteractionType(
            Long userId,
            Long movieId,
            InteractionType interactionType);

    @Transactional
    @Modifying
    long deleteByUserIdAndMovieIdAndInteractionType(
            Long userId,
            Long movieId,
            InteractionType interactionType);

    /**
     * Global engagement grouped by movie and interaction type. One query
     * keeps the recommendation engine free of per-movie N+1 lookups.
     */
    @Query("""
            SELECT i.movieId, i.interactionType, COUNT(i)
            FROM MovieInteraction i
            GROUP BY i.movieId, i.interactionType
            """)
    List<Object[]> countAllGrouped();

    /**
     * Recent engagement used by the trending section. The cutoff is supplied
     * by the service so the business clock stays authoritative.
     */
    @Query("""
            SELECT i.movieId, COUNT(i)
            FROM MovieInteraction i
            WHERE i.interactionType IN :types
              AND i.updatedAt >= :since
            GROUP BY i.movieId
            """)
    List<Object[]> countRecentGrouped(
            @Param("types") List<InteractionType> types,
            @Param("since") java.time.LocalDateTime since);
}
