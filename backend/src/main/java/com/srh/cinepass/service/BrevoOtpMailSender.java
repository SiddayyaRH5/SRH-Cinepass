package com.srh.cinepass.service;

import com.srh.cinepass.entity.OtpPurpose;
import com.srh.cinepass.exception.OtpException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.*;
import org.springframework.stereotype.Service;
import org.springframework.web.client.RestClientException;
import org.springframework.web.client.RestTemplate;
import org.springframework.web.util.DefaultUriBuilderFactory;
import org.springframework.web.util.UriComponentsBuilder;
import org.springframework.core.ParameterizedTypeReference;

import java.time.Duration;
import java.util.*;
import java.util.Collections;

@Service
@ConditionalOnProperty(
        name = "app.otp.enabled",
        havingValue = "true",
        matchIfMissing = false)
public class BrevoOtpMailSender implements OtpMailSender {

    private static final Logger log = LoggerFactory.getLogger(BrevoOtpMailSender.class);

    private static final String BREVO_API_BASE_URL = "https://api.brevo.com";
    private static final String BREVO_ENDPOINT = "/v3/smtp/email";

    private final RestTemplate restTemplate;
    private final String apiKey;
    private final String mailFrom;
    private final String mailFromName;

    public BrevoOtpMailSender(
            RestTemplate restTemplate,
            @Value("${brevo.api.key:}") String apiKey,
            @Value("${app.mail.from:}") String mailFrom,
            @Value("${app.mail.from.name:SRH CinePass}") String mailFromName) {

        this.restTemplate = new RestTemplate();
        this.apiKey = apiKey;
        this.mailFrom = mailFrom;
        this.mailFromName = mailFromName;
    }

    @Override
    public void send(OtpMailMessage message) {
        if (apiKey == null || apiKey.isBlank()) {
            throw OtpException.serviceUnavailable(
                    "Brevo API key not configured");
        }

        try {
            Map<String, Object> request = brevoRequest(message);
            HttpHeaders headers = brevoHeaders();

            HttpEntity<Map<String, Object>> entity = new HttpEntity<>(request, headers);

            String url = BREVO_API_BASE_URL + BREVO_ENDPOINT;

            ResponseEntity<Map> response = restTemplate.exchange(
                    url,
                    HttpMethod.POST,
                    entity,
                    new ParameterizedTypeReference<Map>() {});

            if (!response.getStatusCode().is2xxSuccessful()) {
                log.warn("Brevo API returned HTTP error for purpose {}", message.purpose());
                throw OtpException.serviceUnavailable(
                        "Verification email could not be sent via Brevo");
            }

        } catch (RestClientException e) {
            log.warn("Brevo API communication failure for purpose {}: {}",
                    message.purpose(), e.getClass().getSimpleName());
            throw OtpException.serviceUnavailable(
                    "Verification email could not be sent");
        }
    }

    private Map<String, Object> brevoRequest(OtpMailMessage message) {
        Map<String, Object> sender = new HashMap<>();
        sender.put("name", mailFromName);
        sender.put("email", mailFrom);

        Map<String, Object> subjectObj = new HashMap<>();
        subjectObj.put("type", "text/plain");
        subjectObj.put("value", subject(message.purpose()));

        Map<String, Object> textContent = new HashMap<>();
        textContent.put("type", "text/plain");
        textContent.put("value", body(message));

        Map<String, Object> htmlContent = new HashMap<>();
        htmlContent.put("type", "text/html");
        htmlContent.put("value", htmlBody(message));

        Map<String, Object> replyTo = new HashMap<>();
        replyTo.put("name", mailFromName);
        replyTo.put("email", mailFrom);

        Map<String, Object> request = new HashMap<>();
        request.put("sender", sender);
        request.put("to", Collections.singletonMap("email", message.toEmail()));
        request.put("subject", subject(message.purpose()));
        request.put("textContent", textContent);
        request.put("htmlContent", htmlContent);
        request.put("replyTo", replyTo);

        return request;
    }

    private HttpHeaders brevoHeaders() {
        HttpHeaders headers = new HttpHeaders();
        headers.setContentType(MediaType.APPLICATION_JSON);
        headers.setAccept(Arrays.asList(MediaType.APPLICATION_JSON));
        headers.set("api-key", apiKey);
        return headers;
    }

    private String subject(OtpPurpose purpose) {
        return purpose == OtpPurpose.PASSWORD_RESET
                ? "SRH CinePass password reset code"
                : "SRH CinePass verification code";
    }

    private String body(OtpMailMessage message) {
        long minutes = Math.max(1, message.ttl().toMinutes());

        String action = message.purpose() == OtpPurpose.PASSWORD_RESET
                ? "reset your SRH CinePass password"
                : "confirm your SRH CinePass registration";

        return "Your SRH CinePass verification code is: " + message.code()
                + "\n\nUse it to " + action + ".\n"
                + "The code expires in " + minutes + " minute"
                + (minutes == 1 ? "" : "s") + ".\n\n"
                + "If you did not request this, you can ignore this email. "
                + "Never share this code with anyone.";
    }

    private String htmlBody(OtpMailMessage message) {
        long minutes = Math.max(1, message.ttl().toMinutes());

        String action = message.purpose() == OtpPurpose.PASSWORD_RESET
                ? "reset your SRH CinePass password"
                : "confirm your SRH CinePass registration";

        return "<p>Your SRH CinePass verification code is: <strong>" + message.code() + "</strong></p>"
                + "<p>Use it to " + action + ".</p>"
                + "<p>The code expires in " + minutes + " minute"
                + (minutes == 1 ? "" : "s") + ".</p>"
                + "<p>If you did not request this, you can ignore this email. "
                + "Never share this code with anyone.</p>";
    }
}