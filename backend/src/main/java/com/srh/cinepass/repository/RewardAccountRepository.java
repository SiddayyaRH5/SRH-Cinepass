package com.srh.cinepass.repository;

import com.srh.cinepass.entity.RewardAccount;

import jakarta.persistence.LockModeType;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.Optional;

public interface RewardAccountRepository extends JpaRepository<RewardAccount, Long> {
    Optional<RewardAccount> findByUserId(Long userId);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT a FROM RewardAccount a WHERE a.userId = :userId")
    Optional<RewardAccount> findByUserIdForUpdate(@Param("userId") Long userId);

    Optional<RewardAccount> findByReferralCode(String referralCode);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT a FROM RewardAccount a WHERE a.id = :id")
    Optional<RewardAccount> findByIdForUpdate(@Param("id") Long id);
}
