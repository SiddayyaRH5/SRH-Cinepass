package com.srh.cinepass.service;

import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;
import com.srh.cinepass.dto.AppleSocialLoginRequest;
import com.srh.cinepass.dto.GoogleSocialLoginRequest;
import com.srh.cinepass.dto.LoginResponse;
import com.srh.cinepass.entity.User;
import com.srh.cinepass.entity.UserSocialIdentity;
import com.srh.cinepass.repository.UserRepository;
import com.srh.cinepass.repository.UserSocialIdentityRepository;
import io.jsonwebtoken.Claims;
import io.jsonwebtoken.ExpiredJwtException;
import io.jsonwebtoken.Jws;
import io.jsonwebtoken.Jwts;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigInteger;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.security.KeyFactory;
import java.security.MessageDigest;
import java.security.interfaces.RSAPublicKey;
import java.security.spec.RSAPublicKeySpec;
import java.time.Duration;
import java.time.Instant;
import java.util.Base64;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

@Service
public class SocialAuthService {

    public static final String PROVIDER_GOOGLE = "GOOGLE";
    public static final String PROVIDER_APPLE = "APPLE";

    static final String GOOGLE_ISSUER_HTTPS = "https://accounts.google.com";
    static final String GOOGLE_ISSUER_PLAIN = "accounts.google.com";
    static final String DEFAULT_GOOGLE_JWKS_URL = "https://www.googleapis.com/oauth2/v3/certs";
    static final String APPLE_ISSUER = "https://appleid.apple.com";
    static final String DEFAULT_APPLE_JWKS_URL = "https://appleid.apple.com/auth/keys";

    private final UserRepository userRepository;
    private final UserSocialIdentityRepository identityRepository;
    private final AuthService authService;
    private final PasswordEncoder passwordEncoder;
    private final ObjectMapper objectMapper;
    private final HttpClient httpClient;
    private final String googleClientId;
    private final String appleClientId;
    private final String googleJwksUrl;
    private final String appleJwksUrl;

    private final Map<String, CachedJwks> jwksCache = new ConcurrentHashMap<>();

    public SocialAuthService(
            UserRepository userRepository,
            UserSocialIdentityRepository identityRepository,
            AuthService authService,
            PasswordEncoder passwordEncoder,
            ObjectMapper objectMapper,
            @Value("${app.auth.google.client-id:}") String googleClientId,
            @Value("${app.auth.apple.client-id:}") String appleClientId) {
        this(userRepository, identityRepository, authService, passwordEncoder, objectMapper,
                googleClientId, appleClientId, DEFAULT_GOOGLE_JWKS_URL, DEFAULT_APPLE_JWKS_URL);
    }

    SocialAuthService(
            UserRepository userRepository,
            UserSocialIdentityRepository identityRepository,
            AuthService authService,
            PasswordEncoder passwordEncoder,
            ObjectMapper objectMapper,
            String googleClientId,
            String appleClientId,
            String googleJwksUrl,
            String appleJwksUrl) {
        this.userRepository = userRepository;
        this.identityRepository = identityRepository;
        this.authService = authService;
        this.passwordEncoder = passwordEncoder;
        this.objectMapper = objectMapper;
        this.googleClientId = googleClientId == null ? "" : googleClientId.trim();
        this.appleClientId = appleClientId == null ? "" : appleClientId.trim();
        this.googleJwksUrl = googleJwksUrl;
        this.appleJwksUrl = appleJwksUrl;
        this.httpClient = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(5)).build();
    }

    @Transactional
    public LoginResponse loginWithGoogle(GoogleSocialLoginRequest request) {
        if (googleClientId.isBlank()) {
            throw new IllegalStateException("Google sign-in is not configured.");
        }
        if (request == null || isBlank(request.getCredential())) {
            throw new IllegalArgumentException("Google credential is required.");
        }

        Claims claims = verifyGoogleIdToken(request.getCredential().trim(), request.getNonce());
        String subject = requiredClaim(claims, "sub");
        boolean emailVerified = claimAsBoolean(claims.get("email_verified"));
        String email = normalizeEmail(claims.get("email", String.class));
        String name = firstNonBlank(claims.get("name", String.class), claims.get("given_name", String.class), emailLocalPart(email), "Google User");

        if (!emailVerified) {
            throw new IllegalArgumentException("Google email is not verified.");
        }
        if (email == null) {
            throw new IllegalArgumentException("Google account email is required.");
        }

        return authenticateOrCreate(PROVIDER_GOOGLE, subject, email, true, name, null);
    }

    @Transactional
    public LoginResponse loginWithApple(AppleSocialLoginRequest request) {
        if (appleClientId.isBlank()) {
            throw new IllegalStateException("Apple sign-in is not configured.");
        }
        if (request == null || isBlank(request.getIdToken())) {
            throw new IllegalArgumentException("Apple identity token is required.");
        }

        Claims claims = verifyAppleIdToken(request.getIdToken().trim(), request.getNonce());
        String subject = requiredClaim(claims, "sub");
        String email = normalizeEmail(claims.get("email", String.class));
        Boolean emailVerifiedClaim = claimAsNullableBoolean(claims.get("email_verified"));
        boolean emailVerified = emailVerifiedClaim == null || emailVerifiedClaim;

        if (emailVerifiedClaim != null && !emailVerifiedClaim) {
            throw new IllegalArgumentException("Apple email is not verified.");
        }

        String suppliedName = joinName(request.getFirstName(), request.getLastName());
        String name = firstNonBlank(suppliedName, emailLocalPart(email), "Apple User");

        return authenticateOrCreate(PROVIDER_APPLE, subject, email, emailVerified, name, suppliedName);
    }

    private LoginResponse authenticateOrCreate(String provider, String subject, String email, boolean emailVerified,
                                               String displayName, String suppliedName) {
        Optional<UserSocialIdentity> existingIdentity = identityRepository.findByProviderAndProviderSubject(provider, subject);
        if (existingIdentity.isPresent()) {
            User user = existingIdentity.get().getUser();
            ensureAccountUsable(user);
            updateIdentity(existingIdentity.get(), email, emailVerified);
            // Only fill missing name when Apple provides it for the first time; never overwrite with null/placeholder.
            if (isBlank(user.getName()) && !isBlank(suppliedName)) {
                user.setName(suppliedName.trim());
                userRepository.saveAndFlush(user);
            }
            return authService.issueSession(user);
        }

        if (email != null) {
            Optional<User> existingByEmail = userRepository.findByEmail(email);
            if (existingByEmail.isPresent()) {
                // Security: never auto-link by email match alone.
                throw new AccountLinkRequiredException(
                        "An account with this email already exists. Sign in with your existing CinePass method, then link " + providerLabel(provider) + " using a secure account flow.");
            }
        }

        if (email == null) {
            // Apple may hide email on later logins, but first-time creation without email
            // would create an unreachable orphan account. Require an email-bearing assertion.
            throw new IllegalArgumentException(providerLabel(provider) + " did not provide an email address for this new account.");
        }

        try {
            User user = new User();
            user.setName(displayName);
            user.setEmail(email);
            user.setPassword(passwordEncoder.encode(UUID.randomUUID() + ":" + UUID.randomUUID()));
            user.setRole("USER"); // never allow social login to assign privileged roles
            user.setTokenVersion(0L);
            User saved = userRepository.saveAndFlush(user);

            UserSocialIdentity identity = new UserSocialIdentity();
            identity.setUser(saved);
            identity.setProvider(provider);
            identity.setProviderSubject(subject);
            identity.setProviderEmail(email);
            identity.setEmailVerified(emailVerified);
            identityRepository.saveAndFlush(identity);
            return authService.issueSession(saved);
        } catch (DataIntegrityViolationException ex) {
            // Concurrent first login: unique constraint wins; retry lookup.
            UserSocialIdentity identity = identityRepository.findByProviderAndProviderSubject(provider, subject)
                    .orElseThrow(() -> ex);
            User user = identity.getUser();
            ensureAccountUsable(user);
            return authService.issueSession(user);
        }
    }

    private void ensureAccountUsable(User user) {
        if (user == null || user.getDeletedAt() != null) {
            throw new IllegalArgumentException("This account is closed.");
        }
    }

    private void updateIdentity(UserSocialIdentity identity, String email, boolean emailVerified) {
        boolean changed = false;
        if (email != null && !email.equals(identity.getProviderEmail())) {
            identity.setProviderEmail(email);
            changed = true;
        }
        if (identity.isEmailVerified() != emailVerified && emailVerified) {
            identity.setEmailVerified(true);
            changed = true;
        }
        if (changed) {
            identityRepository.saveAndFlush(identity);
        }
    }

    private Claims verifyGoogleIdToken(String idToken, String nonce) {
        Claims claims = verifyJwtWithJwks(idToken, googleJwksUrl, nonce);
        String issuer = claims.getIssuer();
        if (!GOOGLE_ISSUER_HTTPS.equals(issuer) && !GOOGLE_ISSUER_PLAIN.equals(issuer)) {
            throw new IllegalArgumentException("Invalid Google token issuer.");
        }
        if (!audienceMatches(claims, googleClientId)) {
            throw new IllegalArgumentException("Invalid Google token audience.");
        }
        return claims;
    }

    private Claims verifyAppleIdToken(String idToken, String nonce) {
        Claims claims = verifyJwtWithJwks(idToken, appleJwksUrl, nonce);
        if (!APPLE_ISSUER.equals(claims.getIssuer())) {
            throw new IllegalArgumentException("Invalid Apple token issuer.");
        }
        if (!audienceMatches(claims, appleClientId)) {
            throw new IllegalArgumentException("Invalid Apple token audience.");
        }
        return claims;
    }

    private Claims verifyJwtWithJwks(String token, String jwksUrl, String expectedNonce) {
        try {
            String[] parts = token.split("\\.");
            if (parts.length < 2) throw new IllegalArgumentException("Invalid identity token.");
            JsonNode header = objectMapper.readTree(Base64.getUrlDecoder().decode(parts[0]));
            String kid = header.path("kid").asText(null);
            String alg = header.path("alg").asText("RS256");
            if (isBlank(kid)) throw new IllegalArgumentException("Identity token is missing key id.");
            if (!"RS256".equals(alg)) throw new IllegalArgumentException("Unsupported identity token algorithm.");

            RSAPublicKey key = getPublicKey(jwksUrl, kid);
            Jws<Claims> jws = Jwts.parser().verifyWith(key).build().parseSignedClaims(token);
            Claims claims = jws.getPayload();

            if (claims.getExpiration() == null || claims.getExpiration().toInstant().isBefore(Instant.now())) {
                throw new IllegalArgumentException("Identity token has expired.");
            }
            if (!isBlank(expectedNonce)) {
                String tokenNonce = claims.get("nonce", String.class);
                if (isBlank(tokenNonce) || (!constantTimeEquals(tokenNonce, expectedNonce) && !constantTimeEquals(tokenNonce, sha256Hex(expectedNonce)))) {
                    throw new IllegalArgumentException("Identity token nonce mismatch.");
                }
            }
            return claims;
        } catch (IllegalArgumentException e) {
            throw e;
        } catch (ExpiredJwtException e) {
            throw new IllegalArgumentException("Identity token has expired.");
        } catch (Exception e) {
            throw new IllegalArgumentException("Identity token verification failed.");
        }
    }

    private RSAPublicKey getPublicKey(String jwksUrl, String kid) throws Exception {
        CachedJwks cache = jwksCache.get(jwksUrl);
        if (cache == null || cache.expiresAt.isBefore(Instant.now()) || !cache.keys.containsKey(kid)) {
            cache = fetchJwks(jwksUrl);
            jwksCache.put(jwksUrl, cache);
        }
        RSAPublicKey key = cache.keys.get(kid);
        if (key == null) {
            // Refresh once for key rotation.
            cache = fetchJwks(jwksUrl);
            jwksCache.put(jwksUrl, cache);
            key = cache.keys.get(kid);
        }
        if (key == null) {
            throw new IllegalArgumentException("Identity token key was not found.");
        }
        return key;
    }

    private CachedJwks fetchJwks(String jwksUrl) throws Exception {
        HttpRequest request = HttpRequest.newBuilder(URI.create(jwksUrl))
                .GET()
                .timeout(Duration.ofSeconds(5))
                .header("Accept", "application/json")
                .build();
        HttpResponse<String> response = httpClient.send(request, HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
        if (response.statusCode() < 200 || response.statusCode() >= 300) {
            throw new IllegalStateException("Unable to fetch provider keys.");
        }
        JsonNode root = objectMapper.readTree(response.body());
        JsonNode keys = root.path("keys");
        if (!keys.isArray()) throw new IllegalStateException("Invalid provider key response.");
        Map<String, RSAPublicKey> parsed = new ConcurrentHashMap<>();
        for (JsonNode node : keys) {
            if (!"RSA".equals(node.path("kty").asText())) continue;
            String kid = node.path("kid").asText(null);
            String n = node.path("n").asText(null);
            String e = node.path("e").asText(null);
            if (isBlank(kid) || isBlank(n) || isBlank(e)) continue;
            BigInteger modulus = new BigInteger(1, Base64.getUrlDecoder().decode(n));
            BigInteger exponent = new BigInteger(1, Base64.getUrlDecoder().decode(e));
            RSAPublicKey publicKey = (RSAPublicKey) KeyFactory.getInstance("RSA")
                    .generatePublic(new RSAPublicKeySpec(modulus, exponent));
            parsed.put(kid, publicKey);
        }
        if (parsed.isEmpty()) throw new IllegalStateException("No provider signing keys available.");
        return new CachedJwks(parsed, Instant.now().plus(Duration.ofMinutes(10)));
    }

    private boolean audienceMatches(Claims claims, String expectedAudience) {
        Object aud = claims.get("aud");
        if (aud instanceof String s) return constantTimeEquals(s, expectedAudience);
        if (aud instanceof java.util.Collection<?> col) {
            for (Object item : col) {
                if (item != null && constantTimeEquals(String.valueOf(item), expectedAudience)) return true;
            }
        }
        return false;
    }

    private static boolean claimAsBoolean(Object value) {
        if (value instanceof Boolean b) return b;
        if (value instanceof String s) return Boolean.parseBoolean(s);
        return false;
    }

    private static Boolean claimAsNullableBoolean(Object value) {
        if (value == null) return null;
        if (value instanceof Boolean b) return b;
        if (value instanceof String s) {
            if ("true".equalsIgnoreCase(s)) return true;
            if ("false".equalsIgnoreCase(s)) return false;
        }
        return null;
    }

    private static String requiredClaim(Claims claims, String name) {
        String value = claims.get(name, String.class);
        if (isBlank(value)) throw new IllegalArgumentException("Identity token is missing required claim.");
        return value.trim();
    }

    private static String normalizeEmail(String email) {
        if (isBlank(email)) return null;
        return email.trim().toLowerCase(Locale.ROOT);
    }

    private static String emailLocalPart(String email) {
        if (email == null) return null;
        int at = email.indexOf('@');
        if (at <= 0) return null;
        return email.substring(0, at);
    }

    private static String firstNonBlank(String... values) {
        for (String value : values) {
            if (!isBlank(value)) return value.trim();
        }
        return null;
    }

    private static String joinName(String first, String last) {
        String f = isBlank(first) ? "" : first.trim();
        String l = isBlank(last) ? "" : last.trim();
        String joined = (f + " " + l).trim();
        return joined.isBlank() ? null : joined;
    }

    private static boolean isBlank(String value) {
        return value == null || value.trim().isEmpty();
    }

    private static String providerLabel(String provider) {
        return PROVIDER_APPLE.equals(provider) ? "Apple" : "Google";
    }

    private static boolean constantTimeEquals(String a, String b) {
        if (a == null || b == null) return false;
        return MessageDigest.isEqual(a.getBytes(StandardCharsets.UTF_8), b.getBytes(StandardCharsets.UTF_8));
    }

    private static String sha256Hex(String value) throws Exception {
        MessageDigest digest = MessageDigest.getInstance("SHA-256");
        byte[] hash = digest.digest(value.getBytes(StandardCharsets.UTF_8));
        StringBuilder sb = new StringBuilder(hash.length * 2);
        for (byte by : hash) sb.append(String.format("%02x", by));
        return sb.toString();
    }

    private record CachedJwks(Map<String, RSAPublicKey> keys, Instant expiresAt) {}

    public static class AccountLinkRequiredException extends RuntimeException {
        public AccountLinkRequiredException(String message) { super(message); }
    }
}
