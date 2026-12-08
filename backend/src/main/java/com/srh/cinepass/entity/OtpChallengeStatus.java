package com.srh.cinepass.entity;

/**
 * Lifecycle of a single email OTP challenge.
 *
 * <p>Only ACTIVE challenges are usable. A challenge is consumed exactly once
 * inside a database transaction, and a failed challenge is never reactivated
 * except by an explicit new send that replaces its hash.</p>
 */
public enum OtpChallengeStatus {
    ACTIVE,
    CONSUMED,
    LOCKED,
    EXPIRED,
    SEND_FAILED
}
