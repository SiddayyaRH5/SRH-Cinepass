package com.srh.cinepass.repository;

import com.srh.cinepass.entity.RewardRedemption;

import jakarta.persistence.LockModeType;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.Optional;

public interface RewardRedemptionRepository extends JpaRepository<RewardRedemption, Long> {
    Optional<RewardRedemption> findByIdempotencyKey(String idempotencyKey);

    List<RewardRedemption> findByCouponCodeAndUserId(String couponCode, Long userId);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT r FROM RewardRedemption r WHERE r.id = :id")
    Optional<RewardRedemption> findByIdForUpdate(@Param("id") Long id);

    List<RewardRedemption> findByUserIdOrderByCreatedAtDesc(Long userId);
    Optional<RewardRedemption> findByBookingId(Long bookingId);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT r FROM RewardRedemption r WHERE r.bookingId = :bookingId")
    Optional<RewardRedemption> findByBookingIdForUpdate(@Param("bookingId") Long bookingId);
    List<RewardRedemption> findByStatusAndExpiresAtBefore(String status, java.time.LocalDateTime before);
}
