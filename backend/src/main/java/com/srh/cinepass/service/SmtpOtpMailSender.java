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
        name = "app.otp.enabled",
        havingValue = "true",
        matchIfMissing = false)
@ConditionalOnProperty(
        name = "app.otp.provider",
        havingValue = "smtp",
        matchIfMissing = false)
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

            // Traverse the complete exception cause chain to find the nested
            // mail server exception that carries SMTP response codes. Never log
            // credentials, OTP values, recipient addresses, or exception full
            // messages that may contain sensitive personal information.
            int smtpCode = 0;
            String failureType = "delivery-failed";

            Throwable current = exception;
            while (current != null) {
                // Check if this level of the cause chain is a mail-related
                // exception by class name patterns from Spring/Jakarta Mail.
                String clz = current.getClass().getSimpleName().toLowerCase();

                if (clz.contains("messagingexception")
                        || clz.contains("mailnescapeexception")
                        || clz.contains("mailsendfailedexception")
                        || clz.contains("mailauthenticationexception")
                        || clz.contains("mailconnectexception")
                        || clz.contains("mailtimoutexception")
                        || clz.contains("mailspsiexception")) {

                    // Attempt to extract SMTP response code from the exception
                    // message, which follows the pattern: "535 5.7.8 Authentication
                    // failed" or similar. Never log the full message for security.
                    String msg = current.getMessage();
                    if (msg != null) {
                        // Extract SMTP response code (3-digit number) from the
                        // beginning of the exception message.
                        java.util.regex.Pattern p =
                                java.util.regex.Pattern.compile("^\\s*(\\d{1,3})");
                        java.util.regex.Matcher m = p.matcher(msg);
                        if (m.find()) {
                            try {
                                smtpCode = Integer.parseInt(m.group(1));
                            } catch (NumberFormatException nfe) {
                                // Ignore, keep smtpCode = 0
                            }
                        }
                    }

                    // Classify based on the extracted SMTP response code.
                    if (smtpCode == 535) {
                        failureType = "auth-failure";
                    } else if (smtpCode == 550) {
                        failureType = "recipient-rejected";
                    } else if (smtpCode == 554) {
                        failureType = "transmission-failed";
                    } else if (smtpCode >= 500) {
                        failureType = "smtp-permanent";
                    } else if (smtpCode >= 400) {
                        failureType = "smtp-transient";
                    } else if (smtpCode >= 300) {
                        failureType = "smtp-positive-intermediate";
                    } else {
                        failureType = "smtp-response";
                    }
                }

                // If not a recognized mail exception, also check the original
                // exception class name for basic classification.
                if (smtpCode == 0) {
                    String ec = current.getClass().getSimpleName().toLowerCase();
                    if (ec.contains("auth")) {
                        failureType = "auth-failure";
                        break;
                    } else if (ec.contains("sendfailed")
                            || ec.contains("sendfailedexception")) {
                        failureType = "send-failed";
                        break;
                    } else if (ec.contains("connect")) {
                        failureType = "connect-error";
                        break;
                    } else if (ec.contains("timeout")) {
                        failureType = "timeout";
                        break;
                    } else if (ec.contains("tls")
                            || ec.contains("ss")) {
                        failureType = "tls-failure";
                        break;
                    }
                }

                current = current.getCause();
            }

            // If no SMTP code was found and no class-name classification
            // matched, use the original exception's class name for logging.
            if (smtpCode == 0) {
                String ec = exception.getClass().getSimpleName().toLowerCase();
                if (ec.contains("auth")) {
                    failureType = "auth-failure";
                } else if (ec.contains("sendfailed")
                        || ec.contains("sendfailedexception")) {
                    failureType = "send-failed";
                } else if (ec.contains("connect")) {
                    failureType = "connect-error";
                } else if (ec.contains("timeout")) {
                    failureType = "timeout";
                } else if (ec.contains("tls")
                        || ec.contains("ss")) {
                    failureType = "tls-failure";
                }
            }

            // Log sanitized diagnostic information — never log credentials,
            // OTP values, recipient addresses, or exception full messages that
            // may contain sensitive personal information. Include the SMTP
            // response code if available, otherwise use the failure type.
            if (smtpCode > 0) {
                log.warn("OTP mail delivery failed for purpose {}: {} [smtp-{}]",
                        message.purpose(), failureType,
                        String.valueOf(smtpCode));
            } else {
                log.warn("OTP mail delivery failed for purpose {}: {}",
                        message.purpose(), failureType);
            }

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
