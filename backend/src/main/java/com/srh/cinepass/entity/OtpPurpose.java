package com.srh.cinepass.entity;

/**
 * The only two flows that may use an email OTP.
 *
 * <p>Normal login is deliberately absent: it must keep working with just the
 * registered email and password.</p>
 */
public enum OtpPurpose {
    REGISTRATION,
    PASSWORD_RESET
}
