package com.srh.cinepass.repository;

import com.srh.cinepass.entity.Referral;

import jakarta.persistence.LockModeType;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.Optional;

public interface ReferralRepository extends JpaRepository<Referral, Long> {
    Optional<Referral> findByRefereeUserId(Long refereeUserId);
    List<Referral> findByReferrerUserIdOrderByCreatedAtDesc(Long referrerUserId);
    Optional<Referral> findByCodeAndRefereeUserId(String code, Long refereeUserId);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT r FROM Referral r WHERE r.id = :id")
    Optional<Referral> findByIdForUpdate(@Param("id") Long id);
}
