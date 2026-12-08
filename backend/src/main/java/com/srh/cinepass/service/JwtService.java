package com.srh.cinepass.service;

import io.jsonwebtoken.Claims;
import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.security.Keys;

import org.springframework.stereotype.Service;
import org.springframework.beans.factory.annotation.Value;

import javax.crypto.SecretKey;
import java.nio.charset.StandardCharsets;
import java.util.Date;

@Service
public class JwtService {

    private static final long EXPIRATION_TIME = 1000L * 60 * 60 * 24; // 24 hours
    private static final String TOKEN_VERSION_CLAIM = "tv";
    private final SecretKey signingKey;

    public JwtService(@Value("${app.jwt.secret:}") String secret) {
        if (secret == null || secret.getBytes(StandardCharsets.UTF_8).length < 32) {
            throw new IllegalStateException(
                    "JWT_SECRET must be configured and contain at least 32 UTF-8 bytes.");
        }
        this.signingKey = Keys.hmacShaKeyFor(secret.getBytes(StandardCharsets.UTF_8));
    }

    // =========================
    // GENERATE TOKEN
    // =========================

    /**
     * Backwards-compatible overload for callers that have no user version
     * (tests and pre-version tokens). New sessions must use the overload that
     * carries the user's current {@code tokenVersion}.
     */
    public String generateToken(String email) {
        return generateToken(email, 0L);
    }

    public String generateToken(String email, long tokenVersion) {

        Date currentDate = new Date();

        Date expirationDate = new Date(
                currentDate.getTime()
                        + EXPIRATION_TIME);

        return Jwts.builder()
                .subject(email)
                .claim(TOKEN_VERSION_CLAIM, tokenVersion)
                .issuedAt(currentDate)
                .expiration(expirationDate)
                .signWith(signingKey)
                .compact();
    }

    // =========================
    // EXTRACT EMAIL
    // =========================

    public String extractEmail(String token) {
        return parseClaims(token).getSubject();
    }

    /**
     * Reads the session version. Tokens issued before the claim existed have
     * no value and are treated as version 0.
     */
    public long extractTokenVersion(String token) {
        Object value = parseClaims(token).get(TOKEN_VERSION_CLAIM);
        return value instanceof Number number ? number.longValue() : 0L;
    }

    // =========================
    // VALIDATE TOKEN
    // =========================

    /**
     * Backwards-compatible validation for tokens without a version. Prefer
     * {@link #isTokenValid(String, String, long)} so a password reset can
     * revoke older sessions.
     */
    public boolean isTokenValid(
            String token,
            String email) {

        return isTokenValid(token, email, 0L);
    }

    public boolean isTokenValid(
            String token,
            String email,
            long expectedTokenVersion) {

        try {

            Claims claims = parseClaims(token);

            return claims.getSubject().equals(email)
                    && claims.getExpiration().after(new Date())
                    && tokenVersion(claims) == expectedTokenVersion;

        } catch (Exception e) {

            return false;
        }
    }

    private long tokenVersion(Claims claims) {
        Object value = claims.get(TOKEN_VERSION_CLAIM);
        return value instanceof Number number ? number.longValue() : 0L;
    }

    private Claims parseClaims(String token) {
        return Jwts.parser()
                .verifyWith(signingKey)
                .build()
                .parseSignedClaims(token)
                .getPayload();
    }
}
