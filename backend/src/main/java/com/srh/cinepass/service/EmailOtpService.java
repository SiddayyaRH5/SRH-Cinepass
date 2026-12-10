package com.srh.cinepass.service;

import com.srh.cinepass.dto.LoginResponse;
import com.srh.cinepass.dto.PasswordResetVerifyRequest;
import com.srh.cinepass.dto.RegistrationOtpResponse;
import com.srh.cinepass.dto.SignupRequest;
import com.srh.cinepass.dto.VerifyOtpRequest;
import com.srh.cinepass.entity.EmailOtpChallenge;
import com.srh.cinepass.entity.OtpChallengeStatus;
import com.srh.cinepass.entity.OtpPurpose;
import com.srh.cinepass.entity.User;
import com.srh.cinepass.exception.OtpException;
import com.srh.cinepass.repository.EmailOtpChallengeRepository;
import com.srh.cinepass.repository.UserRepository;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.UUID;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.dao.PessimisticLockingFailureException;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import java.time.Clock;
import java.time.Duration;
import java.time.LocalDateTime;
import java.util.Locale;

/**
 * MySQL-backed, single-use email OTP flows for registration and password
 * recovery.
 *
 * <p>Every policy decision is enforced on the server from the locked database
 * row: five-minute expiry, five attempts, sixty-second resend cooldown and
 * five sends per normalized email per hour. Normal login never enters this
 * service.</p>
 */
@Service
public class EmailOtpService {

    private static final Logger log =
            LoggerFactory.getLogger(EmailOtpService.class);

    private static final String GENERIC_INVALID_CODE =
            "Invalid or expired verification code";

    private final EmailOtpChallengeRepository challengeRepository;
    private final UserRepository userRepository;
    private final AuthService authService;
    private final PasswordEncoder passwordEncoder;
    private final OtpHashService otpHashService;
    private final OtpMailSender mailSender;
    private final Clock clock;
    private final TransactionTemplate transactionTemplate;
    private final int expirySeconds;
    private final int resendCooldownSeconds;
    private final int sendsPerHour;
    private final int maxAttempts;
    private final boolean otpEnabled;
    private final String correlationId;

    public EmailOtpService(
            EmailOtpChallengeRepository challengeRepository,
            UserRepository userRepository,
            AuthService authService,
            PasswordEncoder passwordEncoder,
            OtpHashService otpHashService,
            OtpMailSender mailSender,
            Clock clock,
            PlatformTransactionManager transactionManager,
            @Value("${app.otp.expiry-seconds:300}") int expirySeconds,
            @Value("${app.otp.resend-cooldown-seconds:60}") int resendCooldownSeconds,
            @Value("${app.otp.sends-per-hour:5}") int sendsPerHour,
            @Value("${app.otp.max-attempts:5}") int maxAttempts,
            @Value("${app.otp.enabled:false}") boolean otpEnabled,
            String correlationId) {

        this.challengeRepository = challengeRepository;
        this.userRepository = userRepository;
        this.authService = authService;
        this.passwordEncoder = passwordEncoder;
        this.otpHashService = otpHashService;
        this.mailSender = mailSender;
        this.clock = clock;
        this.transactionTemplate = new TransactionTemplate(transactionManager);
        this.expirySeconds = Math.max(60, expirySeconds);
        this.resendCooldownSeconds = Math.max(1, resendCooldownSeconds);
        this.sendsPerHour = Math.max(1, sendsPerHour);
        this.maxAttempts = Math.max(1, maxAttempts);
        this.otpEnabled = otpEnabled;
        this.correlationId = correlationId;
    }

    // ==================================================================
    // Registration
    // ==================================================================

    /**
     * Validates a public signup and emails a code. No user row is created and
     * no authenticated session is issued until {@link #verifyRegistration}
     * succeeds.
     */
    public RegistrationOtpResponse startRegistration(SignupRequest request, String correlationId) {

        RegistrationDraft draft = authService.prepareRegistration(request);

        PreparedOtp prepared = prepareSend(
                draft.email(),
                OtpPurpose.REGISTRATION,
                draft);

        log.info("OTP_REQUEST_RECEIVED, correlationId={}, purpose=REGISTRATION", correlationId);

        deliverRegistrationCode(prepared, correlationId);

        return new RegistrationOtpResponse(
                "Verification code sent",
                draft.email(),
                prepared.challengeId(),
                expirySeconds,
                resendCooldownSeconds);
    }

    /**
     * Re-sends a registration code only when a pending registration still
     * exists. The response is deliberately identical for every email.
     */
    public void resendRegistration(String rawEmail, String correlationId) {

        String email = normalizeEmail(rawEmail);

        if (email == null) {
            return;
        }

        PreparedOtp prepared = tryPrepareSend(
                email,
                OtpPurpose.REGISTRATION);

        if (prepared != null) {
            deliverSilently(prepared, correlationId);
        }
    }

    /**
     * Verifies the code and creates the user in the same database transaction
     * that consumes the challenge. The challenge id returned by signup is
     * accepted as an extra binding when present, but email + code is enough:
     * that keeps resend usable after a page reload loses the id.
     */
    public LoginResponse verifyRegistration(VerifyOtpRequest request) {

        String email = normalizeEmail(request.getEmail());
        String challengeId = trimToNull(request.getChallengeId());
        String otp = trimToNull(request.getOtp());

        if (email == null || otp == null) {
            throw OtpException.badRequest(GENERIC_INVALID_CODE);
        }

        User user = transactionTemplate.execute(status ->
                verifyRegistrationInTransaction(email, challengeId, otp));

        if (user == null) {
            throw OtpException.badRequest(GENERIC_INVALID_CODE);
        }

        return authService.issueSession(user);
    }

    private User verifyRegistrationInTransaction(
            String email,
            String challengeId,
            String otp) {

        EmailOtpChallenge challenge = challengeRepository
                .findForUpdateByEmail(email)
                .orElse(null);

        if (challenge == null
                || challenge.getPurpose() != OtpPurpose.REGISTRATION) {
            return null;
        }

        if (challengeId != null
                && !challengeId.equals(challenge.getChallengeId())) {
            return null;
        }

        if (challenge.getRegistrationName() == null
                || challenge.getRegistrationPasswordHash() == null
                || challenge.getRegistrationRole() == null) {
            return null;
        }

        if (!verifyChallenge(challenge, otp)) {
            return null;
        }

        RegistrationDraft draft = new RegistrationDraft(
                challenge.getRegistrationName(),
                challenge.getEmail(),
                challenge.getRegistrationRole(),
                challenge.getRegistrationPasswordHash());

        User user = authService.createVerifiedUser(draft);

        challenge.setStatus(OtpChallengeStatus.CONSUMED);
        challenge.setConsumedAt(now());
        challengeRepository.saveAndFlush(challenge);

        return user;
    }

    // ==================================================================
    // Forgot password
    // ==================================================================

    public void requestPasswordReset(String rawEmail, String correlationId) {

        String email = normalizeEmail(rawEmail);

        if (email == null) {
            return;
        }

        if (userRepository.findByEmail(email).isEmpty()) {
            return;
        }

        PreparedOtp prepared = tryPrepareSend(
                email,
                OtpPurpose.PASSWORD_RESET);

        if (prepared != null) {
            deliverSilently(prepared, correlationId);
        }
    }

    public void resetPassword(PasswordResetVerifyRequest request) {

        String email = normalizeEmail(request.getEmail());
        String otp = trimToNull(request.getOtp());
        String newPassword = request.getNewPassword();

        if (email == null) {
            throw OtpException.badRequest("Email is required");
        }

        if (newPassword == null || newPassword.length() < 6) {
            throw OtpException.badRequest(
                    "Password must contain at least 6 characters");
        }

        Boolean reset = transactionTemplate.execute(status ->
                resetPasswordInTransaction(email, otp, newPassword));

        if (!Boolean.TRUE.equals(reset)) {
            throw OtpException.badRequest(GENERIC_INVALID_CODE);
        }
    }

    private boolean resetPasswordInTransaction(
            String email,
            String otp,
            String newPassword) {

        EmailOtpChallenge challenge = challengeRepository
                .findForUpdateByEmail(email)
                .orElse(null);

        if (challenge == null
                || challenge.getPurpose() != OtpPurpose.PASSWORD_RESET) {
            return false;
        }

        if (!verifyChallenge(challenge, otp)) {
            return false;
        }

        User user = userRepository.findByEmail(email).orElse(null);

        if (user == null) {
            return false;
        }

        user.setPassword(passwordEncoder.encode(newPassword));
        user.setTokenVersion(user.getTokenVersion() + 1L);
        userRepository.saveAndFlush(user);

        return true;
    }

    // ==================================================================
    // Shared challenge lifecycle
    // ==================================================================

    private PreparedOtp prepareSend(
            String email,
            OtpPurpose purpose,
            RegistrationDraft draft) {

        PrepareResult result = prepareSendWithRaceRetry(email, purpose, draft);

        if (result.prepared() != null) {
            return result.prepared();
        }

        switch (result.denial()) {
            case ACCOUNT_EXISTS ->
                    throw OtpException.badRequest(
                            "An account with this email already exists");
            case COOLDOWN ->
                    throw OtpException.tooManyRequests(
                            "Please wait before requesting another verification code");
            case HOURLY_LIMIT ->
                    throw OtpException.tooManyRequests(
                            "Too many verification codes requested. Please try again later.");
            case NOT_PENDING ->
                    throw OtpException.badRequest(
                            "No pending verification request was found");
            default ->
                    throw OtpException.serviceUnavailable(
                            "Verification is temporarily unavailable");
        }
    }

    /**
     * Best-effort variant used by resend and forgot-password initiation. Every
     * denial (cooldown, hourly quota, missing pending registration, account
     * already existing) is silent so the HTTP response stays generic.
     */
    private PreparedOtp tryPrepareSend(
            String email,
            OtpPurpose purpose) {

        try {

            PrepareResult result = prepareSendWithRaceRetry(
                    email, purpose, null);

            return result.prepared();

        } catch (RuntimeException exception) {

            log.warn("Could not prepare an OTP challenge for purpose {}: {}",
                    purpose, exception.getClass().getSimpleName());

            return null;
        }
    }

    private PrepareResult prepareSendWithRaceRetry(
            String email,
            OtpPurpose purpose,
            RegistrationDraft draft) {

        try {

            return transactionTemplate.execute(status ->
                    prepareInTransaction(email, purpose, draft));

        } catch (DataIntegrityViolationException
                | PessimisticLockingFailureException race) {

            /*
             * Two first-time requests for the same email can both see no row.
             * The unique key lets one win; the loser retries against the row
             * that is now committed. A gap-lock deadlock is retried once the
             * same way.
             */
            return transactionTemplate.execute(status ->
                    prepareInTransaction(email, purpose, draft));
        }
    }

    private PrepareResult prepareInTransaction(
            String email,
            OtpPurpose purpose,
            RegistrationDraft draft) {

        LocalDateTime now = now();

        EmailOtpChallenge challenge = challengeRepository
                .findForUpdateByEmail(email)
                .orElse(null);

        if (challenge == null) {

            if (purpose == OtpPurpose.REGISTRATION && draft == null) {
                return PrepareResult.denied(PrepareDenial.NOT_PENDING);
            }

            challenge = new EmailOtpChallenge();
            challenge.setChallengeId(UUID.randomUUID().toString());
            challenge.setEmail(email);
            challenge.setPurpose(purpose);
            challenge.setCreatedAt(now);
            challenge.setWindowStartedAt(now);
            challenge.setSendCount(0);
            challenge.setAttempts(0);
        }

        if (purpose == OtpPurpose.REGISTRATION) {

            if (userRepository.existsByEmail(email)) {
                return PrepareResult.denied(PrepareDenial.ACCOUNT_EXISTS);
            }

            if (draft == null) {

                if (challenge.getStatus() == OtpChallengeStatus.CONSUMED
                        || challenge.getPurpose() != OtpPurpose.REGISTRATION
                        || challenge.getRegistrationName() == null
                        || challenge.getRegistrationPasswordHash() == null
                        || challenge.getRegistrationRole() == null) {

                    return PrepareResult.denied(PrepareDenial.NOT_PENDING);
                }
            }
        }

        if (challenge.getWindowStartedAt() == null
                || !now.isBefore(
                        challenge.getWindowStartedAt().plusHours(1))) {
            challenge.setWindowStartedAt(now);
            challenge.setSendCount(0);
        }

        if (challenge.getSendCount() >= sendsPerHour) {
            return PrepareResult.denied(PrepareDenial.HOURLY_LIMIT);
        }

        if (challenge.getLastSentAt() != null
                && now.isBefore(
                        challenge.getLastSentAt()
                                .plusSeconds(resendCooldownSeconds))) {
            return PrepareResult.denied(PrepareDenial.COOLDOWN);
        }

        String code = otpHashService.generateCode();

        challenge.setPurpose(purpose);

        if (purpose == OtpPurpose.PASSWORD_RESET) {
            challenge.setRegistrationName(null);
            challenge.setRegistrationRole(null);
            challenge.setRegistrationPasswordHash(null);
        }

        challenge.setOtpHash(otpHashService.hash(
                challenge.getChallengeId(),
                email,
                purpose,
                code));
        challenge.setStatus(OtpChallengeStatus.ACTIVE);
        challenge.setAttempts(0);
        challenge.setConsumedAt(null);
        challenge.setExpiresAt(now.plusSeconds(expirySeconds));
        challenge.setLastSentAt(now);
        challenge.setSendCount(challenge.getSendCount() + 1);

        if (draft != null) {
            challenge.setRegistrationName(draft.name());
            challenge.setRegistrationRole(draft.role());
            challenge.setRegistrationPasswordHash(draft.passwordHash());
        }

        challengeRepository.saveAndFlush(challenge);

        return PrepareResult.ready(new PreparedOtp(
                challenge.getChallengeId(),
                email,
                purpose,
                code));
    }

    /**
     * Validates and consumes a challenge. A wrong code commits an attempt
     * increment (and the lock at the configured limit) before returning false.
     */
    private boolean verifyChallenge(EmailOtpChallenge challenge, String otp) {

        LocalDateTime now = now();

        if (challenge.getStatus() == OtpChallengeStatus.CONSUMED
                || challenge.getStatus() == OtpChallengeStatus.LOCKED) {
            return false;
        }

        if (challenge.getStatus() != OtpChallengeStatus.ACTIVE) {
            return false;
        }

        if (challenge.getExpiresAt() == null
                || !now.isBefore(challenge.getExpiresAt())) {

            challenge.setStatus(OtpChallengeStatus.EXPIRED);
            challengeRepository.saveAndFlush(challenge);
            return false;
        }

        String expectedHash = otpHashService.hash(
                challenge.getChallengeId(),
                challenge.getEmail(),
                challenge.getPurpose(),
                otp == null ? "" : otp);

        if (!otpHashService.matches(expectedHash, challenge.getOtpHash())) {

            challenge.setAttempts(challenge.getAttempts() + 1);

            if (challenge.getAttempts() >= maxAttempts) {
                challenge.setStatus(OtpChallengeStatus.LOCKED);
            }

            challengeRepository.saveAndFlush(challenge);
            return false;
        }

        challenge.setStatus(OtpChallengeStatus.CONSUMED);
        challenge.setConsumedAt(now);
        challengeRepository.saveAndFlush(challenge);
        return true;
    }

    private void deliverRegistrationCode(PreparedOtp prepared, String correlationId) {

        if (!otpEnabled) {
            log.warn("OTP_DELIVERY_ENABLED, correlationId={}, purpose={}, otpEnabled=false",
                    correlationId, prepared.purpose());
            throw OtpException.serviceUnavailable(
                    "Email delivery is disabled. OTP functionality is currently disabled.");
        }

        log.info("OTP_SENDER_INVOKED, correlationId={}, purpose={}, sender=BrevoOtpMailSender",
                correlationId, prepared.purpose());

        try {

            mailSender.send(mailMessage(prepared));

            log.info("BREVO_RESPONSE_RECEIVED, correlationId={}, purpose={}",
                    correlationId, prepared.purpose());

        } catch (RuntimeException exception) {

            markSendFailed(prepared.challengeId());

            log.info("OTP_DELIVERY_FAILED, correlationId={}, purpose={}, error={}",
                    correlationId, prepared.purpose(), exception.getClass().getSimpleName());

            throw OtpException.serviceUnavailable(
                    "Verification email could not be sent. Please try again shortly.");
        }
    }

    private void deliverSilently(PreparedOtp prepared, String correlationId) {

        if (!otpEnabled) {
            log.warn("OTP_DELIVERY_ENABLED, correlationId={}, purpose={}, otpEnabled=false",
                    correlationId, prepared.purpose());
            throw OtpException.serviceUnavailable(
                    "Email delivery is disabled. OTP functionality is currently disabled.");
        }

        log.info("OTP_SENDER_INVOKED, correlationId={}, purpose={}, sender=BrevoOtpMailSender",
                correlationId, prepared.purpose());

        try {

            mailSender.send(mailMessage(prepared));

            log.info("BREVO_RESPONSE_RECEIVED, correlationId={}, purpose={}",
                    correlationId, prepared.purpose());

        } catch (RuntimeException exception) {

            markSendFailed(prepared.challengeId());

            log.info("OTP_DELIVERY_FAILED, correlationId={}, purpose={}, error={}",
                    correlationId, prepared.purpose(), exception.getClass().getSimpleName());
        }
    }

    private OtpMailMessage mailMessage(PreparedOtp prepared) {
        return new OtpMailMessage(
                prepared.email(),
                prepared.code(),
                prepared.purpose(),
                Duration.ofSeconds(expirySeconds));
    }

    private void markSendFailed(String challengeId) {

        try {

            transactionTemplate.executeWithoutResult(status ->
                    challengeRepository.markSendFailed(
                            challengeId,
                            OtpChallengeStatus.ACTIVE,
                            OtpChallengeStatus.SEND_FAILED));

        } catch (RuntimeException exception) {

            log.warn("Could not mark an OTP challenge as send-failed: {}",
                    exception.getClass().getSimpleName());
        }
    }

    private LocalDateTime now() {
        return LocalDateTime.now(clock);
    }

    private static String normalizeEmail(String email) {

        if (email == null) {
            return null;
        }

        String normalized = email.trim().toLowerCase(Locale.ROOT);
        return normalized.isEmpty() ? null : normalized;
    }

    private static String trimToNull(String value) {

        if (value == null) {
            return null;
        }

        String trimmed = value.trim();
        return trimmed.isEmpty() ? null : trimmed;
    }

    private record PreparedOtp(
            String challengeId,
            String email,
            OtpPurpose purpose,
            String code) {
    }

    private enum PrepareDenial {
        ACCOUNT_EXISTS,
        COOLDOWN,
        HOURLY_LIMIT,
        NOT_PENDING
    }

    private record PrepareResult(PreparedOtp prepared, PrepareDenial denial) {

        static PrepareResult ready(PreparedOtp prepared) {
            return new PrepareResult(prepared, null);
        }

        static PrepareResult denied(PrepareDenial denial) {
            return new PrepareResult(null, denial);
        }
    }
}