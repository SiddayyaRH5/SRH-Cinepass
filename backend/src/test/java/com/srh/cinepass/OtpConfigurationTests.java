package com.srh.cinepass;

import com.srh.cinepass.config.OtpMailConfiguration;
import com.srh.cinepass.service.BrevoOtpMailSender;
import com.srh.cinepass.service.DisabledOtpMailSender;
import com.srh.cinepass.service.OtpMailSender;
import com.srh.cinepass.service.OtpMailMessage;
import com.srh.cinepass.service.SmtpOtpMailSender;
import com.srh.cinepass.service.OtpHashService;
import com.srh.cinepass.entity.OtpPurpose;
import com.srh.cinepass.exception.OtpException;

import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Import;
import org.springframework.core.io.FileSystemResource;
import org.springframework.core.io.support.PropertiesLoaderUtils;
import org.springframework.core.env.PropertiesPropertySource;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestTemplate;

import java.io.IOException;
import java.time.Duration;
import java.util.Map;
import java.util.Properties;
import java.util.stream.Collectors;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class OtpConfigurationTests {

    @Test
    void canonicalTrueEnablesOnlyBrevoSender() {
        assertSender(Map.of(
                "OTP_ENABLED", "true",
                "BREVO_API_KEY", "configured-test-key",
                "MAIL_FROM_EMAIL", "primary@example.test",
                "MAIL_FROM", "legacy@example.test",
                "MAIL_FROM_NAME", "Test sender"),
                BrevoOtpMailSender.class);
    }

    @Test
    void canonicalFalseSelectsDisabledSender() {
        assertSender(Map.of("OTP_ENABLED", "false"), DisabledOtpMailSender.class);
    }

    @Test
    void legacyTrueEnablesBrevoWhenCanonicalSwitchIsAbsent() {
        assertSender(Map.of("OTP_MAIL_ENABLED", "true"), BrevoOtpMailSender.class);
    }

    @Test
    void legacyFalseSelectsDisabledSenderWhenCanonicalSwitchIsAbsent() {
        assertSender(Map.of("OTP_MAIL_ENABLED", "false"), DisabledOtpMailSender.class);
    }

    @Test
    void missingSwitchDefaultsToDisabledSender() {
        assertSender(Map.of(), DisabledOtpMailSender.class);
    }

    @Test
    void canonicalFalseOverridesLegacyTrue() {
        assertSender(
                Map.of("OTP_ENABLED", "false", "OTP_MAIL_ENABLED", "true"),
                DisabledOtpMailSender.class);
    }

    @Test
    void smtpIsSelectedOnlyWhenExplicitlyConfigured() {
        assertSender(
                Map.of("OTP_ENABLED", "true", "MAIL_PROVIDER", "smtp"),
                SmtpOtpMailSender.class);
    }

    @Test
    void legacySenderAddressIsUsedWhenPrimaryAddressIsAbsent() {
        assertSender(
                Map.of("OTP_ENABLED", "true", "MAIL_FROM", "legacy@example.test"),
                BrevoOtpMailSender.class);
    }

    @Test
    void otpHashSecretPrefersCanonicalThenLegacyThenJwt() {
        assertHashSecret(Map.of(
                "OTP_HASH_SECRET", "primary-test-secret",
                "OTP_HMAC_SECRET", "legacy-test-secret",
                "JWT_SECRET", "jwt-test-secret"),
                "primary-test-secret",
                "legacy-test-secret");
        assertHashSecret(Map.of(
                "OTP_HMAC_SECRET", "legacy-test-secret",
                "JWT_SECRET", "jwt-test-secret"),
                "",
                "legacy-test-secret");
        assertHashSecret(
                Map.of("JWT_SECRET", "jwt-test-secret"),
                "",
                "");

        String challenge = "challenge";
        String email = "test@example.test";
        OtpPurpose purpose = OtpPurpose.REGISTRATION;
        String code = "123456";
        String primaryHash = new OtpHashService(
                "primary-secret-with-at-least-32-bytes",
                "legacy-secret-with-at-least-32-bytes",
                "jwt-secret-with-at-least-32-bytes")
                .hash(challenge, email, purpose, code);
        assertThat(primaryHash).isEqualTo(new OtpHashService(
                "primary-secret-with-at-least-32-bytes",
                "",
                "different-jwt-secret-with-at-least-32-bytes")
                .hash(challenge, email, purpose, code));

        String legacyHash = new OtpHashService(
                "",
                "legacy-secret-with-at-least-32-bytes",
                "jwt-secret-with-at-least-32-bytes")
                .hash(challenge, email, purpose, code);
        assertThat(legacyHash).isEqualTo(new OtpHashService(
                "legacy-secret-with-at-least-32-bytes",
                "",
                "different-jwt-secret-with-at-least-32-bytes")
                .hash(challenge, email, purpose, code));

        String jwtFallbackHash = new OtpHashService(
                "",
                "",
                "jwt-secret-with-at-least-32-bytes")
                .hash(challenge, email, purpose, code);
        assertThat(jwtFallbackHash).isEqualTo(new OtpHashService(
                "jwt-secret-with-at-least-32-bytes",
                "",
                "different-jwt-secret-with-at-least-32-bytes")
                .hash(challenge, email, purpose, code));
    }

    private void assertHashSecret(
            Map<String, String> environmentValues,
            String expectedSecretProperty,
            String expectedLegacySecretProperty) {
        ApplicationContextRunner runner = new ApplicationContextRunner()
                .withUserConfiguration(SenderConfiguration.class)
                .withInitializer(context -> {
                    context.getEnvironment().getPropertySources().remove("systemEnvironment");
                    try {
                        Properties properties = PropertiesLoaderUtils.loadProperties(
                                new FileSystemResource(
                                        "src/main/resources/application.properties"));
                        context.getEnvironment().getPropertySources().addLast(
                                new PropertiesPropertySource("applicationProperties", properties));
                    } catch (IOException exception) {
                        throw new IllegalStateException(
                                "Could not load application.properties for OTP configuration test",
                                exception);
                    }
                });
        String[] overrides = environmentValues.entrySet().stream()
                .map(entry -> entry.getKey() + "=" + entry.getValue())
                .toArray(String[]::new);

        runner.withPropertyValues(overrides).run(context -> {
                assertThat(context.getEnvironment().getProperty("app.otp.hash-secret"))
                        .isEqualTo(expectedSecretProperty);
                assertThat(context.getEnvironment().getProperty("app.otp.hash-secret.legacy"))
                        .isEqualTo(expectedLegacySecretProperty);
        });
    }

    private void assertSender(
            Map<String, String> environmentValues,
            Class<? extends OtpMailSender> expectedType) {

        ApplicationContextRunner runner = new ApplicationContextRunner()
                .withUserConfiguration(SenderConfiguration.class)
                .withInitializer(context -> {
                    context.getEnvironment().getPropertySources().remove("systemEnvironment");
                    try {
                        Properties properties = PropertiesLoaderUtils.loadProperties(
                                new FileSystemResource(
                                        "src/main/resources/application.properties"));
                        context.getEnvironment().getPropertySources().addLast(
                                new PropertiesPropertySource("applicationProperties", properties));
                    } catch (IOException exception) {
                        throw new IllegalStateException(
                                "Could not load application.properties for OTP configuration test",
                                exception);
                    }
                });

        String[] overrides = environmentValues.entrySet().stream()
                .map(entry -> entry.getKey() + "=" + entry.getValue())
                .collect(Collectors.toList())
                .toArray(new String[0]);

        runner.withPropertyValues(overrides).run(context -> {
            String expectedEnabled = environmentValues.containsKey("OTP_ENABLED")
                    ? environmentValues.get("OTP_ENABLED")
                    : environmentValues.getOrDefault("OTP_MAIL_ENABLED", "false");
            assertThat(context.getEnvironment().getProperty("app.otp.enabled"))
                    .isEqualTo(expectedEnabled);
            assertThat(context.getEnvironment().getProperty("brevo.api.key"))
                    .isEqualTo(environmentValues.getOrDefault("BREVO_API_KEY", ""));
            assertThat(context.getEnvironment().getProperty("app.mail.from"))
                    .isEqualTo(environmentValues.getOrDefault(
                            "MAIL_FROM_EMAIL",
                            environmentValues.getOrDefault("MAIL_FROM", "")));
            assertThat(context.getEnvironment().getProperty("app.mail.from.name"))
                    .isEqualTo(environmentValues.getOrDefault(
                            "MAIL_FROM_NAME", "SRH CodeVerse"));
            assertThat(context.getEnvironment().getProperty("app.otp.hash-secret"))
                    .isEqualTo(environmentValues.getOrDefault("OTP_HASH_SECRET", ""));
            assertThat(context).hasSingleBean(OtpMailSender.class);
            OtpMailSender sender = context.getBean(OtpMailSender.class);
            assertThat(sender).isInstanceOf(expectedType);

            if (expectedType == DisabledOtpMailSender.class) {
                MockRestServiceServer server = MockRestServiceServer.createServer(
                        context.getBean("brevoOtpRestTemplate", RestTemplate.class));
                assertThatThrownBy(() -> sender.send(new OtpMailMessage(
                        "recipient@example.test",
                        "123456",
                        OtpPurpose.REGISTRATION,
                        Duration.ofMinutes(5))))
                        .isInstanceOf(OtpException.class)
                        .hasMessageContaining("Email delivery is disabled");
                server.verify();
            }
        });
    }

    @Configuration(proxyBeanMethods = false)
    @Import({
            OtpMailConfiguration.class,
            BrevoOtpMailSender.class,
            DisabledOtpMailSender.class,
            SmtpOtpMailSender.class
    })
    static class SenderConfiguration {
    }
}
