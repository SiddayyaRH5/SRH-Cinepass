package com.srh.cinepass.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Index;
import jakarta.persistence.Table;
import jakarta.persistence.UniqueConstraint;

import java.time.LocalDateTime;

@Entity
@Table(
        name = "reward_accounts",
        uniqueConstraints = @UniqueConstraint(
                name = "uk_reward_accounts_user",
                columnNames = "user_id"),
        indexes = @Index(name = "idx_reward_accounts_user", columnList = "user_id"))
public class RewardAccount {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "user_id", nullable = false, unique = true)
    private Long userId;

    @Column(name = "available_points", nullable = false)
    private int availablePoints;

    @Column(name = "reserved_points", nullable = false)
    private int reservedPoints;

    @Column(name = "lifetime_points", nullable = false)
    private int lifetimePoints;

    @Column(name = "redeemed_points", nullable = false)
    private int redeemedPoints;

    @Enumerated(EnumType.STRING)
    @Column(name = "tier", nullable = false, length = 20)
    private RewardTier tier = RewardTier.BRONZE;

    @Column(name = "referral_code", length = 20, unique = true)
    private String referralCode;

    @Column(name = "created_at", nullable = false)
    private LocalDateTime createdAt;

    @Column(name = "updated_at", nullable = false)
    private LocalDateTime updatedAt;

    public RewardAccount() {
    }

    public Long getId() { return id; }
    public void setId(Long id) { this.id = id; }

    public Long getUserId() { return userId; }
    public void setUserId(Long userId) { this.userId = userId; }

    public int getAvailablePoints() { return availablePoints; }
    public void setAvailablePoints(int availablePoints) { this.availablePoints = availablePoints; }

    public int getReservedPoints() { return reservedPoints; }
    public void setReservedPoints(int reservedPoints) { this.reservedPoints = reservedPoints; }

    public int getLifetimePoints() { return lifetimePoints; }
    public void setLifetimePoints(int lifetimePoints) { this.lifetimePoints = lifetimePoints; }

    public int getRedeemedPoints() { return redeemedPoints; }
    public void setRedeemedPoints(int redeemedPoints) { this.redeemedPoints = redeemedPoints; }

    public RewardTier getTier() { return tier; }
    public void setTier(RewardTier tier) { this.tier = tier; }

    public String getReferralCode() { return referralCode; }
    public void setReferralCode(String referralCode) { this.referralCode = referralCode; }

    public LocalDateTime getCreatedAt() { return createdAt; }
    public void setCreatedAt(LocalDateTime createdAt) { this.createdAt = createdAt; }

    public LocalDateTime getUpdatedAt() { return updatedAt; }
    public void setUpdatedAt(LocalDateTime updatedAt) { this.updatedAt = updatedAt; }
}
