package com.srh.cinepass.repository;

import com.srh.cinepass.entity.Referral;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

public interface ReferralRepository extends JpaRepository<Referral, Long> {
    Optional<Referral> findByRefereeUserId(Long refereeUserId);
    List<Referral> findByReferrerUserIdOrderByCreatedAtDesc(Long referrerUserId);
    Optional<Referral> findByCodeAndRefereeUserId(String code, Long refereeUserId);
}
