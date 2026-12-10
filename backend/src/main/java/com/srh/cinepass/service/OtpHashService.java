package com.srh.cinepass.service;

import com.srh.cinepass.entity.OtpPurpose;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.util.HexFormat;
import java.util.Locale;

/**
 * Generates six-digit codes with {@link SecureRandom} and stores only a keyed
 * digest. The HMAC covers the challenge id, email, purpose and code, so a
 * digest cannot be replayed against a different challenge or flow.
 */
@Service
public class OtpHashService {

    private static final String HMAC_ALGORITHM = "HmacSHA256";
    private static final String DOMAIN = "cinepass-email-otp-v1";
    private static final int CODE_BOUND = 1_000_000;

    private final SecureRandom secureRandom = new SecureRandom();
    private final byte[] hashKey;

    public OtpHashService(
            @Value("${app.otp.hash-secret:}") String otpSecret,
            @Value("${app.otp.hash-secret.legacy:}") String legacyOtpSecret,
            @Value("${app.jwt.secret:}") String jwtSecret) {

        String secret = firstNonBlank(otpSecret, legacyOtpSecret, jwtSecret);

        if (secret == null
                || secret.getBytes(StandardCharsets.UTF_8).length < 32) {
            throw new IllegalStateException(
                    "OTP_HASH_SECRET, OTP_HMAC_SECRET, or JWT_SECRET must contain at least 32 UTF-8 bytes");
        }

        this.hashKey = secret.getBytes(StandardCharsets.UTF_8);
    }

    private static String firstNonBlank(String... values) {
        for (String value : values) {
            if (value != null && !value.isBlank()) {
                return value;
            }
        }
        return null;
    }

    public String generateCode() {
        return String.format(
                Locale.ROOT,
                "%06d",
                secureRandom.nextInt(CODE_BOUND));
    }

    public String hash(
            String challengeId,
            String email,
            OtpPurpose purpose,
            String code) {

        try {

            Mac mac = Mac.getInstance(HMAC_ALGORITHM);
            mac.init(new SecretKeySpec(hashKey, HMAC_ALGORITHM));

            String payload = DOMAIN
                    + '\n' + challengeId
                    + '\n' + email
                    + '\n' + purpose.name()
                    + '\n' + code;

            return HexFormat.of().formatHex(
                    mac.doFinal(payload.getBytes(StandardCharsets.UTF_8)));

        } catch (Exception exception) {

            throw new IllegalStateException(
                    "Unable to hash the email OTP", exception);
        }
    }

    public boolean matches(String expectedHash, String storedHash) {

        if (expectedHash == null || storedHash == null) {
            return false;
        }

        return MessageDigest.isEqual(
                expectedHash.getBytes(StandardCharsets.US_ASCII),
                storedHash.getBytes(StandardCharsets.US_ASCII));
    }
}
