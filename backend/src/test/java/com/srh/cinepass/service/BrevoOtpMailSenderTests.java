package com.srh.cinepass.service;

import com.srh.cinepass.entity.OtpPurpose;
import com.srh.cinepass.exception.OtpException;

import org.junit.jupiter.api.Test;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestTemplate;

import java.io.IOException;
import java.time.Duration;

import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.header;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.jsonPath;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.method;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withException;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withStatus;

class BrevoOtpMailSenderTests {

    private static final String ENDPOINT = "https://api.brevo.com/v3/smtp/email";
    private static final String API_KEY = "test-api-key-not-for-logs";

    @Test
    void sendsConfiguredSenderWithApiKeyOnHttpSuccess() {
        RestTemplate restTemplate = new RestTemplate();
        MockRestServiceServer server = MockRestServiceServer.createServer(restTemplate);
        server.expect(requestTo(ENDPOINT))
                .andExpect(method(HttpMethod.POST))
                .andExpect(header("api-key", API_KEY))
                .andExpect(jsonPath("$.sender.email").value("verified@example.test"))
                .andExpect(jsonPath("$.sender.name").value("SRH CodeVerse"))
                .andExpect(jsonPath("$.to[0].email").value("recipient@example.test"))
                .andExpect(jsonPath("$.textContent").isString())
                .andExpect(jsonPath("$.htmlContent").isString())
                .andRespond(withSuccess("{}", MediaType.APPLICATION_JSON));

        sender(restTemplate, API_KEY, "verified@example.test")
                .send(message());

        server.verify();
    }

    @Test
    void missingApiKeyFailsBeforeMakingARequest() {
        RestTemplate restTemplate = new RestTemplate();
        MockRestServiceServer server = MockRestServiceServer.createServer(restTemplate);

        assertThatThrownBy(() ->
                sender(restTemplate, " ", "verified@example.test").send(message()))
                .isInstanceOf(OtpException.class)
                .hasMessageContaining("Brevo API key not configured")
                .hasMessageNotContaining(API_KEY);

        server.verify();
    }

    @Test
    void missingSenderFailsActionablyWithoutLeakingApiKey() {
        RestTemplate restTemplate = new RestTemplate();
        MockRestServiceServer server = MockRestServiceServer.createServer(restTemplate);

        assertThatThrownBy(() -> sender(restTemplate, API_KEY, " ").send(message()))
                .isInstanceOf(OtpException.class)
                .hasMessageContaining("OTP sender email is not configured")
                .hasMessageNotContaining(API_KEY);

        server.verify();
    }

    @Test
    void providerClientAndServerErrorsBecomeSafeDeliveryFailures() {
        assertHttpFailure(400);
        assertHttpFailure(500);
    }

    @Test
    void connectionFailureBecomesSafeDeliveryFailure() {
        RestTemplate restTemplate = new RestTemplate();
        MockRestServiceServer server = MockRestServiceServer.createServer(restTemplate);
        server.expect(requestTo(ENDPOINT))
                .andRespond(withException(new IOException("connection refused")));

        assertThatThrownBy(() ->
                sender(restTemplate, API_KEY, "verified@example.test").send(message()))
                .isInstanceOf(OtpException.class)
                .hasMessageContaining("Verification email could not be sent")
                .hasMessageNotContaining(API_KEY);

        server.verify();
    }

    private void assertHttpFailure(int status) {
        RestTemplate restTemplate = new RestTemplate();
        MockRestServiceServer server = MockRestServiceServer.createServer(restTemplate);
        server.expect(requestTo(ENDPOINT))
                .andRespond(withStatus(
                        org.springframework.http.HttpStatusCode.valueOf(status)));

        assertThatThrownBy(() ->
                sender(restTemplate, API_KEY, "verified@example.test").send(message()))
                .isInstanceOf(OtpException.class)
                .hasMessageContaining("Verification email could not be sent")
                .hasMessageNotContaining(API_KEY);

        server.verify();
    }

    private static BrevoOtpMailSender sender(
            RestTemplate restTemplate,
            String apiKey,
            String from) {
        return new BrevoOtpMailSender(
                restTemplate,
                apiKey,
                from,
                "SRH CodeVerse");
    }

    private static OtpMailMessage message() {
        return new OtpMailMessage(
                "recipient@example.test",
                "123456",
                OtpPurpose.REGISTRATION,
                Duration.ofMinutes(5),
                "correlation-test-id");
    }
}
