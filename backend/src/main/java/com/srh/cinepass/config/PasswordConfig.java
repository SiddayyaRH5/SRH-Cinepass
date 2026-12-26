package com.srh.cinepass.config;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.security.crypto.argon2.Argon2PasswordEncoder;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.DelegatingPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;

import java.util.Map;

@Configuration
public class PasswordConfig {

    @Bean
    public PasswordEncoder passwordEncoder() {
        BCryptPasswordEncoder bcrypt = new BCryptPasswordEncoder();
        Argon2PasswordEncoder argon2id = Argon2PasswordEncoder.defaultsForSpringSecurity_v5_8();

        DelegatingPasswordEncoder delegating = new DelegatingPasswordEncoder(
                "argon2id",
                Map.of(
                        "argon2id", argon2id,
                        "bcrypt", bcrypt
                )
        );
        // Existing database rows store raw BCrypt hashes without a {bcrypt} prefix.
        // Setting BCrypt as the default matcher keeps all existing accounts working
        // while AuthService transparently rehashes them to {argon2id} on next login.
        delegating.setDefaultPasswordEncoderForMatches(bcrypt);
        return delegating;
    }
}