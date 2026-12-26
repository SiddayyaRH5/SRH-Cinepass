package com.srh.cinepass.config;

import java.util.HashMap;
import java.util.Map;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.security.crypto.argon2.Argon2PasswordEncoder;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.DelegatingPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;

@Configuration
public class PasswordConfig {

    private static final String ARGON2_ID = "argon2@SpringSecurity_v5_8";

    @Bean
    public PasswordEncoder passwordEncoder() {
        PasswordEncoder legacyBcrypt = new BCryptPasswordEncoder();

        Map<String, PasswordEncoder> encoders = new HashMap<>();
        encoders.put(ARGON2_ID, Argon2PasswordEncoder.defaultsForSpringSecurity_v5_8());
        encoders.put("bcrypt", legacyBcrypt);

        DelegatingPasswordEncoder delegating =
                new DelegatingPasswordEncoder(ARGON2_ID, encoders);

        /*
         * Existing CinePass accounts were stored as raw BCrypt strings
         * ($2a$... / $2b$...), without the {bcrypt} identifier. Keep this
         * fallback so those users can still sign in. DelegatingPasswordEncoder
         * reports these hashes as needing an upgrade, so AuthService replaces
         * them with Argon2id after a successful login.
         */
        delegating.setDefaultPasswordEncoderForMatches(legacyBcrypt);
        return delegating;
    }
}