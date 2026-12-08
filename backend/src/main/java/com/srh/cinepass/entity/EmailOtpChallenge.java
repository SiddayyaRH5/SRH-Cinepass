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

/**
 * A MySQL-backed OTP challenge.
 *
 * <p>Security properties:</p>
 * <ul>
 *   <li>The plaintext OTP is never stored. Only an HMAC-SHA-256 digest is
 *       persisted, keyed by a server-side secret and bound to the challenge,
 *       email and purpose.</li>
 *   <li>One row exists per normalized email. A resend replaces the
 *       previous hash, so the older code immediately stops working, and the
 *       hourly quota is shared by every OTP purpose for that address.</li>
 *   <li>Attempts, expiry, resend cooldown, hourly send count and consumption
 *       are all enforced from this row under a pessimistic database lock.</li>
 *   <li>Registration password material is already BCrypt-hashed before it is
 *       written here. The plaintext password is never stored.</li>
 * </ul>
 */
@Entity
@Table(
        name = "email_otp_challenges",
        uniqueConstraints = {
                @UniqueConstraint(
                        name = "uk_email_otp_challenge_id",
                        columnNames = "challenge_id"),
                @UniqueConstraint(
                        name = "uk_email_otp_email",
                        columnNames = "email")
        },
        indexes = {
                @Index(
                        name = "idx_email_otp_expires",
                        columnList = "expires_at")
        })
public class EmailOtpChallenge {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "challenge_id", nullable = false, length = 36)
    private String challengeId;

    @Column(name = "email", nullable = false, length = 255)
    private String email;

    @Enumerated(EnumType.STRING)
    @Column(name = "purpose", nullable = false, length = 20)
    private OtpPurpose purpose;

    @Column(name = "otp_hash", nullable = false, length = 64)
    private String otpHash;

    @Enumerated(EnumType.STRING)
    @Column(name = "status", nullable = false, length = 20)
    private OtpChallengeStatus status = OtpChallengeStatus.ACTIVE;

    @Column(name = "attempts", nullable = false)
    private int attempts;

    @Column(name = "registration_name", length = 255)
    private String registrationName;

    @Column(name = "registration_role", length = 20)
    private String registrationRole;

    @Column(name = "registration_password_hash", length = 100)
    private String registrationPasswordHash;

    @Column(name = "expires_at", nullable = false)
    private LocalDateTime expiresAt;

    @Column(name = "created_at", nullable = false)
    private LocalDateTime createdAt;

    @Column(name = "last_sent_at", nullable = false)
    private LocalDateTime lastSentAt;

    @Column(name = "window_started_at", nullable = false)
    private LocalDateTime windowStartedAt;

    @Column(name = "send_count", nullable = false)
    private int sendCount;

    @Column(name = "consumed_at")
    private LocalDateTime consumedAt;

    public EmailOtpChallenge() {
    }

    public Long getId() {
        return id;
    }

    public void setId(Long id) {
        this.id = id;
    }

    public String getChallengeId() {
        return challengeId;
    }

    public void setChallengeId(String challengeId) {
        this.challengeId = challengeId;
    }

    public String getEmail() {
        return email;
    }

    public void setEmail(String email) {
        this.email = email;
    }

    public OtpPurpose getPurpose() {
        return purpose;
    }

    public void setPurpose(OtpPurpose purpose) {
        this.purpose = purpose;
    }

    public String getOtpHash() {
        return otpHash;
    }

    public void setOtpHash(String otpHash) {
        this.otpHash = otpHash;
    }

    public OtpChallengeStatus getStatus() {
        return status;
    }

    public void setStatus(OtpChallengeStatus status) {
        this.status = status;
    }

    public int getAttempts() {
        return attempts;
    }

    public void setAttempts(int attempts) {
        this.attempts = attempts;
    }

    public String getRegistrationName() {
        return registrationName;
    }

    public void setRegistrationName(String registrationName) {
        this.registrationName = registrationName;
    }

    public String getRegistrationRole() {
        return registrationRole;
    }

    public void setRegistrationRole(String registrationRole) {
        this.registrationRole = registrationRole;
    }

    public String getRegistrationPasswordHash() {
        return registrationPasswordHash;
    }

    public void setRegistrationPasswordHash(String registrationPasswordHash) {
        this.registrationPasswordHash = registrationPasswordHash;
    }

    public LocalDateTime getExpiresAt() {
        return expiresAt;
    }

    public void setExpiresAt(LocalDateTime expiresAt) {
        this.expiresAt = expiresAt;
    }

    public LocalDateTime getCreatedAt() {
        return createdAt;
    }

    public void setCreatedAt(LocalDateTime createdAt) {
        this.createdAt = createdAt;
    }

    public LocalDateTime getLastSentAt() {
        return lastSentAt;
    }

    public void setLastSentAt(LocalDateTime lastSentAt) {
        this.lastSentAt = lastSentAt;
    }

    public LocalDateTime getWindowStartedAt() {
        return windowStartedAt;
    }

    public void setWindowStartedAt(LocalDateTime windowStartedAt) {
        this.windowStartedAt = windowStartedAt;
    }

    public int getSendCount() {
        return sendCount;
    }

    public void setSendCount(int sendCount) {
        this.sendCount = sendCount;
    }

    public LocalDateTime getConsumedAt() {
        return consumedAt;
    }

    public void setConsumedAt(LocalDateTime consumedAt) {
        this.consumedAt = consumedAt;
    }
}
