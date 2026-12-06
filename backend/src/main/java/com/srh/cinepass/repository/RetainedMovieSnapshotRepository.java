package com.srh.cinepass.repository;

import com.srh.cinepass.entity.RetainedMovieSnapshot;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Optional;

public interface RetainedMovieSnapshotRepository
        extends JpaRepository<RetainedMovieSnapshot, Long> {

    Optional<RetainedMovieSnapshot> findByMovieId(Long movieId);

    boolean existsByMovieId(Long movieId);
}
