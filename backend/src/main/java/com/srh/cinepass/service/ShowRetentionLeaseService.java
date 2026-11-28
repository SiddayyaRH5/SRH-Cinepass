package com.srh.cinepass.service;

import com.srh.cinepass.entity.ShowGenerationLease;
import com.srh.cinepass.repository.ShowGenerationLeaseRepository;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.LocalDateTime;
import java.util.Optional;

/**
 * Cross-instance mutex for the show-retention job.
 *
 * <p>It reuses the existing {@code show_generation_lease} table with a
 * <em>different fixed row id</em>, so retention never competes with show
 * generation and no new schema object is required. The lease is claimed with
 * one conditional UPDATE; the database decides the winner.</p>
 */
@Service
public class ShowRetentionLeaseService {

    /** Row 1 belongs to show generation; row 2 belongs to retention. */
    public static final long RETENTION_LEASE_ID = 2L;

    private final ShowGenerationLeaseRepository leaseRepository;
    private final Clock clock;
    private final long leaseMinutes;

    public ShowRetentionLeaseService(
            ShowGenerationLeaseRepository leaseRepository,
            Clock clock,
            @Value("${app.shows.retention.lease-minutes:30}") long leaseMinutes) {

        this.leaseRepository = leaseRepository;
        this.clock = clock;
        this.leaseMinutes = Math.max(1, leaseMinutes);
    }

    public void ensureLeaseRow() {
        if (leaseRepository.existsById(RETENTION_LEASE_ID)) {
            return;
        }

        try {
            ShowGenerationLease lease = new ShowGenerationLease(
                    null, null, LocalDateTime.now(clock));
            lease.setId(RETENTION_LEASE_ID);
            leaseRepository.saveAndFlush(lease);
        } catch (DataIntegrityViolationException ignored) {
            // Another instance created the row first.
        }
    }

    @Transactional
    public boolean tryAcquire(String owner) {
        LocalDateTime now = LocalDateTime.now(clock);
        return leaseRepository.tryAcquire(
                RETENTION_LEASE_ID,
                owner,
                now.plusMinutes(leaseMinutes),
                now) == 1;
    }

    @Transactional
    public void release(String owner) {
        leaseRepository.release(
                RETENTION_LEASE_ID,
                owner,
                LocalDateTime.now(clock).minusSeconds(1));
    }

    public Optional<LocalDateTime> lastRunAt() {
        return leaseRepository.findById(RETENTION_LEASE_ID)
                .map(ShowGenerationLease::getUpdatedAt);
    }
}
