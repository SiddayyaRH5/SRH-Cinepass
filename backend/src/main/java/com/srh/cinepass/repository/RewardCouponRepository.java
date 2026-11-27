package com.srh.cinepass.repository;

import com.srh.cinepass.entity.RewardCoupon;

import jakarta.persistence.LockModeType;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.Optional;

public interface RewardCouponRepository extends JpaRepository<RewardCoupon, Long> {
    Optional<RewardCoupon> findByCode(String code);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT c FROM RewardCoupon c WHERE c.code = :code")
    Optional<RewardCoupon> findByCodeForUpdate(@Param("code") String code);
}
