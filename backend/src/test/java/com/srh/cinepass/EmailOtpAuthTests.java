package com.srh.cinepass;

import com.srh.cinepass.entity.EmailOtpChallenge;
import com.srh.cinepass.entity.OtpChallengeStatus;
import com.srh.cinepass.entity.OtpPurpose;
import com.srh.cinepass.entity.User;
import com.srh.cinepass.service.OtpMailMessage;
import com.srh.cinepass.service.OtpMailSender;
import com.srh.cinepass.support.TicketTestSupport;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import org.mockito.ArgumentCaptor;

import org.springframework.http.MediaType;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.boot.test.context.SpringBootTest;

import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

import java.time.Duration;
import java.time.LocalDateTime;
import java.util.HashMap;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.atLeastOnce;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.reset;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * End-to-end HTTP tests for registration OTP and forgotten-password OTP.
 *
 * <p>The mail sender is a Mockito replacement: no SMTP connection is opened
 * and no real address can receive a code.</p>
 */
@SpringBootTest(properties = "app.otp.enabled=true")
class EmailOtpAuthTests extends TicketTestSupport {

    private static final String GENERIC_RESET_MESSAGE =
            "If an account exists for that email, a verification code has been sent.";

    @MockitoBean
    private OtpMailSender mailSender;

    private final ObjectMapper objectMapper = new ObjectMapper();

    @BeforeEach
    void setUp() {
        reset(mailSender);
        testClock.set(LocalDateTime.of(2026, 6, 1, 12, 0));
    }

    @Test
    void signupStoresOnlyHashesAndSendsSixDigitCode() throws Exception {

        String email = "otp.new@example.test";

        MvcResult result = signup(
                "OTP New", email, "Password123!", "USER");

        assertThat(result.getResponse().getStatus()).isEqualTo(200);

        JsonNode body = json(result);
        assertThat(body.get("challengeId").asText()).isNotBlank();
        assertThat(body.get("email").asText()).isEqualTo(email);

        assertThat(userRepository.findByEmail(email)).isEmpty();

        EmailOtpChallenge challenge = challenge(email, OtpPurpose.REGISTRATION);

        assertThat(challenge.getStatus()).isEqualTo(OtpChallengeStatus.ACTIVE);
        assertThat(challenge.getAttempts()).isZero();
        assertThat(challenge.getSendCount()).isEqualTo(1);
        assertThat(challenge.getOtpHash()).hasSize(64);
        assertThat(challenge.getRegistrationPasswordHash())
                .startsWith("{argon2id}$argon2id$")
                .isNotEqualTo("Password123!");

        OtpMailMessage mail = lastMail();

        assertThat(mail.toEmail()).isEqualTo(email);
        assertThat(mail.purpose()).isEqualTo(OtpPurpose.REGISTRATION);
        assertThat(mail.code()).matches("\\d{6}");
        assertThat(mail.correlationId()).isNotBlank();
        assertThat(challenge.getOtpHash()).isNotEqualTo(mail.code());
        assertThat(challenge.getRegistrationPasswordHash())
                .doesNotContain("Password123!");
    }

    @Test
    void registrationDeliveryFailureCreatesNoUser() throws Exception {

        String email = "otp.mail.fail@example.test";

        doThrow(new RuntimeException("smtp unavailable"))
                .when(mailSender).send(any());

        MvcResult result = signup(
                "OTP Mail Fail", email, "Password123!", "USER");

        assertThat(result.getResponse().getStatus()).isEqualTo(503);
        assertThat(userRepository.findByEmail(email)).isEmpty();
        assertThat(challenge(email, OtpPurpose.REGISTRATION).getStatus())
                .isEqualTo(OtpChallengeStatus.SEND_FAILED);
    }

    @Test
    void verifiedRegistrationCreatesTheRequestedPublicRoleAndIssuesSession()
            throws Exception {

        for (String role : new String[] {"USER", "THEATRE_OWNER"}) {

            String email = role.toLowerCase() + ".otp@example.test";

            MvcResult signup = signup(
                    "OTP " + role, email, "Password123!", role);
            String challengeId = json(signup).get("challengeId").asText();
            String code = lastMail().code();

            MvcResult verified = verifySignup(email, challengeId, code);

            assertThat(verified.getResponse().getStatus()).isEqualTo(200);

            JsonNode body = json(verified);
            String token = body.get("token").asText();

            assertThat(token).isNotBlank();
            assertThat(body.get("role").asText()).isEqualTo(role);

            User user = userRepository.findByEmail(email).orElseThrow();
            assertThat(user.getRole()).isEqualTo(role);
            assertThat(passwordEncoder.matches("Password123!", user.getPassword()))
                    .isTrue();
            assertThat(challenge(email, OtpPurpose.REGISTRATION).getStatus())
                    .isEqualTo(OtpChallengeStatus.CONSUMED);

            mockMvc.perform(get("/api/auth/me")
                            .header("Authorization", "Bearer " + token))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.email").value(email));
        }
    }

    @Test
    void adminRoleCannotBeSelfAssigned() throws Exception {

        String email = "otp.admin.attempt@example.test";

        MvcResult signup = signup(
                "OTP Admin Attempt", email, "Password123!", "ADMIN");

        String challengeId = json(signup).get("challengeId").asText();
        String code = lastMail().code();

        verifySignup(email, challengeId, code);

        User user = userRepository.findByEmail(email).orElseThrow();

        assertThat(user.getRole()).isEqualTo("USER");
    }

    @Test
    void fiveWrongAttemptsLockTheChallenge() throws Exception {

        String email = "otp.lock@example.test";

        MvcResult signup = signup(
                "OTP Lock", email, "Password123!", "USER");

        String challengeId = json(signup).get("challengeId").asText();
        String correctCode = lastMail().code();
        String wrongCode = "000000".equals(correctCode) ? "000001" : "000000";

        for (int attempt = 0; attempt < 5; attempt++) {
            MvcResult wrong = verifySignup(email, challengeId, wrongCode);
            assertThat(wrong.getResponse().getStatus()).isEqualTo(400);
        }

        EmailOtpChallenge challenge = challenge(email, OtpPurpose.REGISTRATION);

        assertThat(challenge.getAttempts()).isEqualTo(5);
        assertThat(challenge.getStatus()).isEqualTo(OtpChallengeStatus.LOCKED);

        MvcResult correctAfterLock = verifySignup(
                email, challengeId, correctCode);

        assertThat(correctAfterLock.getResponse().getStatus()).isEqualTo(400);
        assertThat(userRepository.findByEmail(email)).isEmpty();
    }

    @Test
    void expiredCodeIsRejected() throws Exception {

        String email = "otp.expired@example.test";

        MvcResult signup = signup(
                "OTP Expired", email, "Password123!", "USER");

        String challengeId = json(signup).get("challengeId").asText();
        String code = lastMail().code();

        testClock.advance(Duration.ofSeconds(301));

        MvcResult result = verifySignup(email, challengeId, code);

        assertThat(result.getResponse().getStatus()).isEqualTo(400);

        assertThat(challenge(email, OtpPurpose.REGISTRATION).getStatus())
                .isEqualTo(OtpChallengeStatus.EXPIRED);
        assertThat(userRepository.findByEmail(email)).isEmpty();
    }

    @Test
    void resendHonoursCooldownAndTheFivePerHourQuota() throws Exception {

        String email = "otp.resend@example.test";

        signup("OTP Resend", email, "Password123!", "USER");

        resend(email);
        assertThat(lastMail().correlationId()).isNotBlank();

        // The immediate resend is inside the 60-second cooldown.
        verify(mailSender, times(1)).send(any());

        for (int send = 1; send < 5; send++) {
            testClock.advance(Duration.ofSeconds(61));
            resend(email);
        }

        verify(mailSender, times(5)).send(any());

        testClock.advance(Duration.ofSeconds(61));
        resend(email);

        // The row already used its five sends in this hour.
        verify(mailSender, times(5)).send(any());

        EmailOtpChallenge challenge = challenge(email, OtpPurpose.REGISTRATION);

        assertThat(challenge.getSendCount()).isEqualTo(5);

        /*
         * Verify with the fifth code so the address becomes a real account,
         * then confirm the quota is shared with password recovery instead of
         * being doubled by a second per-purpose row.
         */
        MvcResult verified = verifySignup(
                email, challenge.getChallengeId(), lastMail().code());

        assertThat(verified.getResponse().getStatus()).isEqualTo(200);

        passwordResetRequest(email);

        verify(mailSender, times(5)).send(any());
        assertThat(challenge(email, OtpPurpose.REGISTRATION).getSendCount())
                .isEqualTo(5);

        // A new hourly window restores the shared allowance.
        testClock.advance(Duration.ofHours(1));

        passwordResetRequest(email);

        verify(mailSender, times(6)).send(any());

        EmailOtpChallenge reset = challenge(email, OtpPurpose.PASSWORD_RESET);

        assertThat(reset.getSendCount()).isEqualTo(1);
        assertThat(reset.getPurpose()).isEqualTo(OtpPurpose.PASSWORD_RESET);
    }

    @Test
    void resendInvalidatesThePreviousCode() throws Exception {

        String email = "otp.resend.code@example.test";

        MvcResult signup = signup(
                "OTP Resend Code", email, "Password123!", "USER");

        String challengeId = json(signup).get("challengeId").asText();
        String firstCode = lastMail().code();

        testClock.advance(Duration.ofSeconds(61));
        resend(email);

        String secondCode = lastMail().code();
        assertThat(lastMail().correlationId()).isNotBlank();

        MvcResult oldCode = verifySignup(email, challengeId, firstCode);
        assertThat(oldCode.getResponse().getStatus()).isEqualTo(400);

        MvcResult newCode = verifySignup(email, challengeId, secondCode);
        assertThat(newCode.getResponse().getStatus()).isEqualTo(200);

        assertThat(userRepository.findByEmail(email)).isPresent();
    }

    @Test
    void resendAllowsVerificationWithoutTheOriginalChallengeId()
            throws Exception {

        String email = "otp.lost.id@example.test";

        signup("OTP Lost Id", email, "Password123!", "USER");

        testClock.advance(Duration.ofSeconds(61));
        resend(email);

        String code = lastMail().code();

        MvcResult wrongId = verifySignup(
                email,
                "00000000-0000-0000-0000-000000000000",
                code);

        assertThat(wrongId.getResponse().getStatus()).isEqualTo(400);
        assertThat(userRepository.findByEmail(email)).isEmpty();

        MvcResult verified = verifySignupWithoutChallengeId(email, code);

        assertThat(verified.getResponse().getStatus()).isEqualTo(200);
        assertThat(json(verified).get("token").asText()).isNotBlank();
        assertThat(userRepository.findByEmail(email)).isPresent();
    }

    @Test
    void forgotPasswordUnknownAddressIsGenericAndSendsNothing() throws Exception {

        MvcResult result = passwordResetRequest("nobody@example.test");

        assertThat(result.getResponse().getStatus()).isEqualTo(200);
        assertThat(json(result).get("message").asText())
                .isEqualTo(GENERIC_RESET_MESSAGE);

        verify(mailSender, never()).send(any());
        assertThat(emailOtpChallengeRepository.findAll()).isEmpty();
    }

    @Test
    void forgotPasswordKnownAddressIsGenericButSendsCode() throws Exception {

        User user = createUser("Reset Request", "USER");

        MvcResult result = passwordResetRequest(user.getEmail());

        assertThat(result.getResponse().getStatus()).isEqualTo(200);
        assertThat(json(result).get("message").asText())
                .isEqualTo(GENERIC_RESET_MESSAGE);

        OtpMailMessage mail = lastMail();

        assertThat(mail.toEmail()).isEqualTo(user.getEmail());
        assertThat(mail.purpose()).isEqualTo(OtpPurpose.PASSWORD_RESET);
        assertThat(mail.correlationId()).isNotBlank();
        assertThat(challenge(user.getEmail(), OtpPurpose.PASSWORD_RESET)
                .getStatus()).isEqualTo(OtpChallengeStatus.ACTIVE);
    }

    @Test
    void forgotPasswordDeliveryFailureIsStillGeneric() throws Exception {

        User user = createUser("Reset Mail Fail", "USER");

        doThrow(new RuntimeException("smtp unavailable"))
                .when(mailSender).send(any());

        MvcResult result = passwordResetRequest(user.getEmail());

        assertThat(result.getResponse().getStatus()).isEqualTo(200);
        assertThat(json(result).get("message").asText())
                .isEqualTo(GENERIC_RESET_MESSAGE);

        assertThat(challenge(user.getEmail(), OtpPurpose.PASSWORD_RESET)
                .getStatus()).isEqualTo(OtpChallengeStatus.SEND_FAILED);
        assertThat(passwordEncoder.matches(
                "Password123!",
                userRepository.findByEmail(user.getEmail())
                        .orElseThrow().getPassword())).isTrue();
    }

    @Test
    void passwordResetChangesPasswordAndRevokesOldTokens() throws Exception {

        User user = createUser("Reset Success", "USER");
        String oldToken = jwtService.generateToken(user.getEmail());

        passwordResetRequest(user.getEmail());
        String code = lastMail().code();

        MvcResult reset = resetPassword(
                user.getEmail(), code, "NewPassword123!");

        assertThat(reset.getResponse().getStatus()).isEqualTo(200);

        User updated = userRepository.findByEmail(user.getEmail()).orElseThrow();

        assertThat(passwordEncoder.matches("NewPassword123!", updated.getPassword()))
                .isTrue();
        assertThat(updated.getTokenVersion()).isEqualTo(1L);
        assertThat(challenge(user.getEmail(), OtpPurpose.PASSWORD_RESET).getStatus())
                .isEqualTo(OtpChallengeStatus.CONSUMED);

        mockMvc.perform(get("/api/auth/me")
                        .header("Authorization", "Bearer " + oldToken))
                .andExpect(status().isUnauthorized());

        mockMvc.perform(post("/api/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(Map.of(
                                "email", user.getEmail(),
                                "password", "Password123!"))))
                .andExpect(status().isUnauthorized());

        MvcResult login = mockMvc.perform(post("/api/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(Map.of(
                                "email", user.getEmail(),
                                "password", "NewPassword123!"))))
                .andExpect(status().isOk())
                .andReturn();

        String newToken = json(login).get("token").asText();

        mockMvc.perform(get("/api/auth/me")
                        .header("Authorization", "Bearer " + newToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.email").value(user.getEmail()));
    }

    @Test
    void fiveWrongResetCodesLockTheChallengeWithoutChangingThePassword()
            throws Exception {

        User user = createUser("Reset Lock", "USER");
        String originalHash = user.getPassword();

        passwordResetRequest(user.getEmail());
        String correctCode = lastMail().code();
        String wrongCode = "000000".equals(correctCode) ? "000001" : "000000";

        for (int attempt = 0; attempt < 5; attempt++) {
            MvcResult result = resetPassword(
                    user.getEmail(), wrongCode, "NewPassword123!");
            assertThat(result.getResponse().getStatus()).isEqualTo(400);
        }

        assertThat(challenge(user.getEmail(), OtpPurpose.PASSWORD_RESET)
                .getStatus()).isEqualTo(OtpChallengeStatus.LOCKED);

        User unchanged = userRepository.findByEmail(user.getEmail()).orElseThrow();

        assertThat(unchanged.getPassword()).isEqualTo(originalHash);
        assertThat(passwordEncoder.matches("NewPassword123!", unchanged.getPassword()))
                .isFalse();
    }

    @Test
    void normalLoginNeverSendsEmail() throws Exception {

        User user = createUser("Normal Login", "USER");

        MvcResult login = mockMvc.perform(post("/api/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(Map.of(
                                "email", user.getEmail(),
                                "password", "Password123!"))))
                .andExpect(status().isOk())
                .andReturn();

        assertThat(json(login).get("token").asText()).isNotBlank();
        verify(mailSender, never()).send(any());
    }

    @Test
    void signupRejectsAnExistingAccountWithoutSendingEmail() throws Exception {

        User user = createUser("Existing Account", "USER");

        MvcResult result = signup(
                "Existing Account", user.getEmail(), "Password123!", "USER");

        assertThat(result.getResponse().getStatus()).isEqualTo(400);
        verify(mailSender, never()).send(any());
    }

    @Test
    void unknownChallengesAndResendsStayHarmless() throws Exception {

        MvcResult verifyResult = verifySignup(
                "missing@example.test",
                "00000000-0000-0000-0000-000000000000",
                "123456");

        assertThat(verifyResult.getResponse().getStatus()).isEqualTo(400);

        MvcResult reset = resetPassword(
                "missing@example.test", "123456", "NewPassword123!");

        assertThat(reset.getResponse().getStatus()).isEqualTo(400);

        MvcResult resend = resendEmail("missing@example.test");

        assertThat(resend.getResponse().getStatus()).isEqualTo(200);
        verify(mailSender, never()).send(any());
    }

    // ------------------------------------------------------------------
    // Helpers
    // ------------------------------------------------------------------

    private MvcResult signup(
            String name,
            String email,
            String password,
            String role) throws Exception {

        Map<String, String> request = new HashMap<>();
        request.put("name", name);
        request.put("email", email);
        request.put("password", password);
        request.put("role", role);

        return mockMvc.perform(post("/api/auth/signup")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(request)))
                .andReturn();
    }

    private MvcResult verifySignup(
            String email,
            String challengeId,
            String otp) throws Exception {

        return mockMvc.perform(post("/api/auth/signup/verify")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(Map.of(
                                "email", email,
                                "challengeId", challengeId,
                                "otp", otp))))
                .andReturn();
    }

    private MvcResult verifySignupWithoutChallengeId(
            String email,
            String otp) throws Exception {

        return mockMvc.perform(post("/api/auth/signup/verify")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(Map.of(
                                "email", email,
                                "otp", otp))))
                .andReturn();
    }

    private MvcResult resend(String email) throws Exception {
        return resendEmail(email);
    }

    private MvcResult resendEmail(String email) throws Exception {
        return mockMvc.perform(post("/api/auth/signup/resend")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(Map.of("email", email))))
                .andReturn();
    }

    private MvcResult passwordResetRequest(String email) throws Exception {
        return mockMvc.perform(post("/api/auth/password-reset/request")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(Map.of("email", email))))
                .andReturn();
    }

    private MvcResult resetPassword(
            String email,
            String otp,
            String newPassword) throws Exception {

        return mockMvc.perform(post("/api/auth/password-reset/verify")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(Map.of(
                                "email", email,
                                "otp", otp,
                                "newPassword", newPassword))))
                .andReturn();
    }

    private JsonNode json(MvcResult result) throws Exception {
        return objectMapper.readTree(
                result.getResponse().getContentAsString());
    }

    private String json(Object value) throws Exception {
        return objectMapper.writeValueAsString(value);
    }

    private EmailOtpChallenge challenge(String email, OtpPurpose purpose) {
        return emailOtpChallengeRepository.findAll().stream()
                .filter(challenge -> challenge.getEmail().equals(email))
                .filter(challenge -> challenge.getPurpose() == purpose)
                .findFirst()
                .orElseThrow();
    }

    private OtpMailMessage lastMail() {
        ArgumentCaptor<OtpMailMessage> captor =
                ArgumentCaptor.forClass(OtpMailMessage.class);

        verify(mailSender, atLeastOnce()).send(captor.capture());

        return captor.getValue();
    }
}
