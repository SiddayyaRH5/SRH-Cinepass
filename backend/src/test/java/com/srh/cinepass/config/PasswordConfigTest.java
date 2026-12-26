package com.srh.cinepass.config;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;

class PasswordConfigTest {

    private final PasswordEncoder passwordEncoder =
            new PasswordConfig().passwordEncoder();

    @Test
    void newPasswordsUseArgon2idAndCanBeVerified() {
        String rawPassword = "CinePass-test-password-2026";
        String encoded = passwordEncoder.encode(rawPassword);

        assertTrue(encoded.startsWith("{argon2@SpringSecurity_v5_8}"));
        assertTrue(passwordEncoder.matches(rawPassword, encoded));
        assertFalse(passwordEncoder.upgradeEncoding(encoded));
    }

    @Test
    void legacyUnprefixedBcryptPasswordsRemainValidAndNeedUpgrade() {
        String rawPassword = "Legacy-cinepass-password";
        String legacyHash = new BCryptPasswordEncoder().encode(rawPassword);

        assertTrue(passwordEncoder.matches(rawPassword, legacyHash));
        assertTrue(passwordEncoder.upgradeEncoding(legacyHash));

        String upgradedHash = passwordEncoder.encode(rawPassword);
        assertTrue(upgradedHash.startsWith("{argon2@SpringSecurity_v5_8}"));
        assertTrue(passwordEncoder.matches(rawPassword, upgradedHash));
    }

    @Test
    void wrongPasswordDoesNotMatchLegacyHash() {
        String legacyHash = new BCryptPasswordEncoder().encode("correct-password");

        assertFalse(passwordEncoder.matches("wrong-password", legacyHash));
    }
}
