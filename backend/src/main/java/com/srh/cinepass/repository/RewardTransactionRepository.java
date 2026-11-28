package com.srh.cinepass.repository;

import com.srh.cinepass.entity.RewardTransaction;

import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

public interface RewardTransactionRepository extends JpaRepository<RewardTransaction, Long> {
    Optional<RewardTransaction> findByIdempotencyKey(String idempotencyKey);
    List<RewardTransaction> findByUserIdOrderByCreatedAtDesc(Long userId, Pageable pageable);
    boolean existsByReferenceTypeAndReferenceId(String referenceType, String referenceId);

    List<RewardTransaction> findByReferenceTypeAndReferenceId(String referenceType, String referenceId);
}
