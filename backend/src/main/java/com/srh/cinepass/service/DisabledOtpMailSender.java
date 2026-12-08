package com.srh.cinepass.service;

import com.srh.cinepass.exception.OtpException;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Service;

/**
 * Active only when {@code app.otp.mail.enabled=false}. The test profile uses
 * it so a misconfigured test can never reach a real SMTP server. It fails the
 * send instead of silently pretending the message was delivered.
 */
@Service
@ConditionalOnProperty(
        name = "app.otp.mail.enabled",
        havingValue = "false")
public class DisabledOtpMailSender implements OtpMailSender {

    private static final Logger log =
            LoggerFactory.getLogger(DisabledOtpMailSender.class);

    @Override
    public void send(OtpMailMessage message) {

        log.warn("OTP email delivery is disabled; no message was sent for purpose {}",
                message.purpose());

        throw OtpException.serviceUnavailable(
                "Email delivery is disabled");
    }
}
