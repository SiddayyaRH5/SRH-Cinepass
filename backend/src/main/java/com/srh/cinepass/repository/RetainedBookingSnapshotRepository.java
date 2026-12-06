package com.srh.cinepass.repository;

import com.srh.cinepass.entity.RetainedBookingSnapshot;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Optional;

public interface RetainedBookingSnapshotRepository
        extends JpaRepository<RetainedBookingSnapshot, Long> {

    Optional<RetainedBookingSnapshot> findByBookingId(Long bookingId);

    boolean existsByBookingId(Long bookingId);
}
