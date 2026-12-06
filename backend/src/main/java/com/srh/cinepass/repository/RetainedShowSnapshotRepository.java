package com.srh.cinepass.repository;

import com.srh.cinepass.entity.RetainedShowSnapshot;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Optional;

public interface RetainedShowSnapshotRepository
        extends JpaRepository<RetainedShowSnapshot, Long> {

    Optional<RetainedShowSnapshot> findByShowId(Long showId);

    boolean existsByShowId(Long showId);

    long countBySnapshotCreatedAtGreaterThanEqual(java.time.LocalDateTime from);
}
