package com.srh.cinepass.repository;

import com.srh.cinepass.entity.RetainedTicketSnapshot;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Optional;

public interface RetainedTicketSnapshotRepository
        extends JpaRepository<RetainedTicketSnapshot, Long> {

    Optional<RetainedTicketSnapshot> findByTicketId(Long ticketId);

    boolean existsByTicketId(Long ticketId);
}
