package com.srh.cinepass.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Index;
import jakarta.persistence.Table;
import jakarta.persistence.UniqueConstraint;

import java.time.LocalDateTime;

@Entity
@Table(
        name = "referrals",
        uniqueConstraints = {
                @UniqueConstraint(name = "uk_referrals_referee", columnNames = "referee_user_id")
        },
        indexes = {
                @Index(name = "idx_referrals_referrer", columnList = "referrer_user_id"),
                @Index(name = "idx_referrals_code", columnList = "code")
        })
public class Referral {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "referrer_user_id", nullable = false)
    private Long referrerUserId;

    @Column(name = "referee_user_id", nullable = false, unique = true)
    private Long refereeUserId;

    @Column(name = "code", nullable = false, length = 20)
    private String code;

    @Column(name = "status", nullable = false, length = 20)
    private String status; // PENDING, QUALIFIED, REWARDED, REJECTED

    @Column(name = "qualifying_booking_id")
    private Long qualifyingBookingId;

    @Column(name = "reward_points", nullable = false)
    private int rewardPoints;

    @Column(name = "created_at", nullable = false)
    private LocalDateTime createdAt;

    @Column(name = "qualified_at")
    private LocalDateTime qualifiedAt;

    public Referral() {
    }

    public Long getId() { return id; }
    public void setId(Long id) { this.id = id; }

    public Long getReferrerUserId() { return referrerUserId; }
    public void setReferrerUserId(Long referrerUserId) { this.referrerUserId = referrerUserId; }

    public Long getRefereeUserId() { return refereeUserId; }
    public void setRefereeUserId(Long refereeUserId) { this.refereeUserId = refereeUserId; }

    public String getCode() { return code; }
    public void setCode(String code) { this.code = code; }

    public String getStatus() { return status; }
    public void setStatus(String status) { this.status = status; }

    public Long getQualifyingBookingId() { return qualifyingBookingId; }
    public void setQualifyingBookingId(Long qualifyingBookingId) { this.qualifyingBookingId = qualifyingBookingId; }

    public int getRewardPoints() { return rewardPoints; }
    public void setRewardPoints(int rewardPoints) { this.rewardPoints = rewardPoints; }

    public LocalDateTime getCreatedAt() { return createdAt; }
    public void setCreatedAt(LocalDateTime createdAt) { this.createdAt = createdAt; }

    public LocalDateTime getQualifiedAt() { return qualifiedAt; }
    public void setQualifiedAt(LocalDateTime qualifiedAt) { this.qualifiedAt = qualifiedAt; }
}
