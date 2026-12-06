package com.srh.cinepass.repository;

import com.srh.cinepass.entity.RetiredMovie;

import org.springframework.data.jpa.repository.JpaRepository;

public interface RetiredMovieRepository extends JpaRepository<RetiredMovie, Long> {
}
