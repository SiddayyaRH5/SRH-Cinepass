package com.srh.cinepass.service;

import com.srh.cinepass.entity.OtpPurpose;

import java.time.Duration;

/**
 * The only data an email sender needs. The plaintext code exists only in
 * memory while the message is handed to SMTP; it is never logged or stored.
 */
public record OtpMailMessage(
        String toEmail,
        String code,
        OtpPurpose purpose,
        Duration ttl,
        String correlationId) {

    public OtpMailMessage(
            String toEmail,
            String code,
            OtpPurpose purpose,
            Duration ttl) {
        this(toEmail, code, purpose, ttl, null);
    }

    @Override
    public String toString() {
        return "OtpMailMessage[toEmail=" + toEmail
                + ", purpose=" + purpose
                + ", ttl=" + ttl + "]";
    }
}
