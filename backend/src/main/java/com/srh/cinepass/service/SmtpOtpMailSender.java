package com.srh.cinepass.service;

import com.srh.cinepass.entity.OtpPurpose;
import com.srh.cinepass.exception.OtpException;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.mail.SimpleMailMessage;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.stereotype.Service;

@Service
@ConditionalOnProperty(
        name = "app.otp.mail.enabled",
        havingValue = "true",
        matchIfMissing = true)
public class SmtpOtpMailSender implements OtpMailSender {

    private static final Logger log =
            LoggerFactory.getLogger(SmtpOtpMailSender.class);

    private final ObjectProvider<JavaMailSender> mailSenderProvider;
    private final String configuredFrom;
    private final String configuredUsername;

    public SmtpOtpMailSender(
            ObjectProvider<JavaMailSender> mailSenderProvider,
            @Value("${app.mail.from:}") String configuredFrom,
            @Value("${spring.mail.username:}") String configuredUsername) {

        this.mailSenderProvider = mailSenderProvider;
        this.configuredFrom = configuredFrom;
        this.configuredUsername = configuredUsername;
    }

    @Override
    public void send(OtpMailMessage message) {

        JavaMailSender mailSender = mailSenderProvider.getIfAvailable();

        if (mailSender == null) {
            throw OtpException.serviceUnavailable(
                    "Email delivery is not configured");
        }

        String from = firstNonBlank(configuredFrom, configuredUsername);

        if (from == null) {
            throw OtpException.serviceUnavailable(
                    "Email delivery is not configured");
        }

        SimpleMailMessage mail = new SimpleMailMessage();
        mail.setFrom(from);
        mail.setTo(message.toEmail());
        mail.setSubject(subject(message.purpose()));
        mail.setText(body(message));

        try {

            mailSender.send(mail);

        } catch (RuntimeException exception) {

            /*
             * Never include the OTP, credentials or recipient address in the
             * log line. The exception type is enough to diagnose transport
             * failures during a rollout.
             */
            log.warn("OTP mail delivery failed for purpose {}: {}",
                    message.purpose(), exception.getClass().getSimpleName());

            throw OtpException.serviceUnavailable(
                    "Verification email could not be sent");
        }
    }

    private static String subject(OtpPurpose purpose) {
        return purpose == OtpPurpose.PASSWORD_RESET
                ? "SRH CinePass password reset code"
                : "SRH CinePass verification code";
    }

    private static String body(OtpMailMessage message) {

        long minutes = Math.max(1, message.ttl().toMinutes());

        String action = message.purpose() == OtpPurpose.PASSWORD_RESET
                ? "reset your SRH CinePass password"
                : "confirm your SRH CinePass registration";

        return "Your SRH CinePass verification code is: "
                + message.code()
                + "\n\nUse it to " + action + ".\n"
                + "The code expires in " + minutes + " minute"
                + (minutes == 1 ? "" : "s") + ".\n\n"
                + "If you did not request this, you can ignore this email. "
                + "Never share this code with anyone.";
    }

    private static String firstNonBlank(String... values) {
        for (String value : values) {
            if (value != null && !value.isBlank()) {
                return value.trim();
            }
        }
        return null;
    }
}
