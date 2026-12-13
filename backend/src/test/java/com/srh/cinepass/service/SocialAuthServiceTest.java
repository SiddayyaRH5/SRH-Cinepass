package com.srh.cinepass.service;

import tools.jackson.databind.ObjectMapper;
import com.srh.cinepass.dto.AppleSocialLoginRequest;
import com.srh.cinepass.dto.GoogleSocialLoginRequest;
import com.srh.cinepass.dto.LoginResponse;
import com.srh.cinepass.entity.User;
import com.srh.cinepass.entity.UserSocialIdentity;
import com.srh.cinepass.repository.UserRepository;
import com.srh.cinepass.repository.UserSocialIdentityRepository;
import com.sun.net.httpserver.HttpServer;
import io.jsonwebtoken.Jwts;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.security.crypto.password.PasswordEncoder;

import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.security.KeyPair;
import java.security.KeyPairGenerator;
import java.security.interfaces.RSAPrivateKey;
import java.security.interfaces.RSAPublicKey;
import java.time.Instant;
import java.util.Base64;
import java.util.Date;
import java.util.Map;
import java.util.Optional;

import static org.assertj.core.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class SocialAuthServiceTest {

    @Mock UserRepository userRepository;
    @Mock UserSocialIdentityRepository identityRepository;
    @Mock AuthService authService;
    @Mock PasswordEncoder passwordEncoder;

    private final ObjectMapper objectMapper = new ObjectMapper();
    private HttpServer googleJwksServer;
    private HttpServer appleJwksServer;
    private KeyPair googleKeyPair;
    private KeyPair appleKeyPair;
    private SocialAuthService service;

    @BeforeEach
    void setUp() throws Exception {
        googleKeyPair = rsa();
        appleKeyPair = rsa();
        googleJwksServer = jwksServer(googleKeyPair, "google-kid");
        appleJwksServer = jwksServer(appleKeyPair, "apple-kid");
        service = new SocialAuthService(
                userRepository, identityRepository, authService, passwordEncoder, objectMapper,
                "google-client-id", "apple-client-id",
                "http://127.0.0.1:" + googleJwksServer.getAddress().getPort() + "/jwks",
                "http://127.0.0.1:" + appleJwksServer.getAddress().getPort() + "/jwks"
        );
    }

    @AfterEach
    void tearDown() {
        if (googleJwksServer != null) googleJwksServer.stop(0);
        if (appleJwksServer != null) appleJwksServer.stop(0);
    }

    @Test
    void googleNewUserCreatesUserAndIdentityAndIssuesSession() {
        when(identityRepository.findByProviderAndProviderSubject("GOOGLE", "sub-1")).thenReturn(Optional.empty());
        when(userRepository.findByEmail("user@example.com")).thenReturn(Optional.empty());
        when(passwordEncoder.encode(anyString())).thenReturn("hashed");
        when(userRepository.saveAndFlush(any(User.class))).thenAnswer(inv -> {
            User u = inv.getArgument(0); u.setId(10L); return u;
        });
        when(identityRepository.saveAndFlush(any(UserSocialIdentity.class))).thenAnswer(inv -> inv.getArgument(0));
        LoginResponse session = new LoginResponse("jwt", 10L, "Test User", "user@example.com", "USER");
        when(authService.issueSession(any(User.class))).thenReturn(session);

        GoogleSocialLoginRequest req = new GoogleSocialLoginRequest();
        req.setCredential(googleToken(Map.of("sub", "sub-1", "email", "user@example.com", "email_verified", true, "name", "Test User")));

        LoginResponse result = service.loginWithGoogle(req);

        assertThat(result.getToken()).isEqualTo("jwt");
        ArgumentCaptor<User> userCaptor = ArgumentCaptor.forClass(User.class);
        verify(userRepository).saveAndFlush(userCaptor.capture());
        assertThat(userCaptor.getValue().getRole()).isEqualTo("USER");
        assertThat(userCaptor.getValue().getEmail()).isEqualTo("user@example.com");
        ArgumentCaptor<UserSocialIdentity> idCaptor = ArgumentCaptor.forClass(UserSocialIdentity.class);
        verify(identityRepository).saveAndFlush(idCaptor.capture());
        assertThat(idCaptor.getValue().getProvider()).isEqualTo("GOOGLE");
        assertThat(idCaptor.getValue().getProviderSubject()).isEqualTo("sub-1");
    }

    @Test
    void googleExistingIdentityLogsInWithoutCreatingUser() {
        User user = new User("Existing", "user@example.com", "hash", "USER");
        user.setId(5L);
        UserSocialIdentity identity = new UserSocialIdentity();
        identity.setUser(user);
        identity.setProvider("GOOGLE");
        identity.setProviderSubject("sub-1");
        when(identityRepository.findByProviderAndProviderSubject("GOOGLE", "sub-1")).thenReturn(Optional.of(identity));
        when(authService.issueSession(user)).thenReturn(new LoginResponse("jwt", 5L, "Existing", "user@example.com", "USER"));

        GoogleSocialLoginRequest req = new GoogleSocialLoginRequest();
        req.setCredential(googleToken(Map.of("sub", "sub-1", "email", "user@example.com", "email_verified", true, "name", "Existing")));

        LoginResponse result = service.loginWithGoogle(req);

        assertThat(result.getId()).isEqualTo(5L);
        verify(userRepository, never()).saveAndFlush(any());
    }

    @Test
    void googleRejectsUnverifiedEmail() {
        GoogleSocialLoginRequest req = new GoogleSocialLoginRequest();
        req.setCredential(googleToken(Map.of("sub", "sub-1", "email", "user@example.com", "email_verified", false, "name", "Test")));
        assertThatThrownBy(() -> service.loginWithGoogle(req))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("not verified");
        verifyNoInteractions(userRepository);
    }

    @Test
    void googleRejectsWrongAudience() {
        GoogleSocialLoginRequest req = new GoogleSocialLoginRequest();
        req.setCredential(token(googleKeyPair, "google-kid", "https://accounts.google.com", "wrong-audience",
                Map.of("sub", "sub-1", "email", "user@example.com", "email_verified", true), Instant.now().plusSeconds(300)));
        assertThatThrownBy(() -> service.loginWithGoogle(req))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("audience");
    }

    @Test
    void googleRejectsInvalidIssuer() {
        GoogleSocialLoginRequest req = new GoogleSocialLoginRequest();
        req.setCredential(token(googleKeyPair, "google-kid", "https://evil.example", "google-client-id",
                Map.of("sub", "sub-1", "email", "user@example.com", "email_verified", true), Instant.now().plusSeconds(300)));
        assertThatThrownBy(() -> service.loginWithGoogle(req))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("issuer");
    }

    @Test
    void googleRejectsExpiredToken() {
        GoogleSocialLoginRequest req = new GoogleSocialLoginRequest();
        req.setCredential(token(googleKeyPair, "google-kid", "https://accounts.google.com", "google-client-id",
                Map.of("sub", "sub-1", "email", "user@example.com", "email_verified", true), Instant.now().minusSeconds(60)));
        assertThatThrownBy(() -> service.loginWithGoogle(req))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("expired");
    }

    @Test
    void googleDoesNotAutoLinkExistingEmailAccount() {
        when(identityRepository.findByProviderAndProviderSubject("GOOGLE", "sub-1")).thenReturn(Optional.empty());
        when(userRepository.findByEmail("user@example.com")).thenReturn(Optional.of(new User("Existing", "user@example.com", "hash", "USER")));

        GoogleSocialLoginRequest req = new GoogleSocialLoginRequest();
        req.setCredential(googleToken(Map.of("sub", "sub-1", "email", "user@example.com", "email_verified", true, "name", "Test")));

        assertThatThrownBy(() -> service.loginWithGoogle(req))
                .isInstanceOf(SocialAuthService.AccountLinkRequiredException.class)
                .hasMessageContaining("already exists");
        verify(identityRepository, never()).saveAndFlush(any());
    }

    @Test
    void appleNewUserCreatesUser() {
        when(identityRepository.findByProviderAndProviderSubject("APPLE", "apple-sub")).thenReturn(Optional.empty());
        when(userRepository.findByEmail("user@privaterelay.appleid.com")).thenReturn(Optional.empty());
        when(passwordEncoder.encode(anyString())).thenReturn("hashed");
        when(userRepository.saveAndFlush(any(User.class))).thenAnswer(inv -> { User u = inv.getArgument(0); u.setId(11L); return u; });
        when(identityRepository.saveAndFlush(any(UserSocialIdentity.class))).thenAnswer(inv -> inv.getArgument(0));
        when(authService.issueSession(any(User.class))).thenReturn(new LoginResponse("jwt", 11L, "Apple User", "user@privaterelay.appleid.com", "USER"));

        AppleSocialLoginRequest req = new AppleSocialLoginRequest();
        req.setIdToken(appleToken(Map.of("sub", "apple-sub", "email", "user@privaterelay.appleid.com", "email_verified", "true"), null));
        req.setFirstName("Apple");
        req.setLastName("User");

        LoginResponse result = service.loginWithApple(req);
        assertThat(result.getToken()).isEqualTo("jwt");
        verify(userRepository).saveAndFlush(argThat(u -> "USER".equals(u.getRole()) && "Apple User".equals(u.getName())));
    }

    @Test
    void appleRejectsNonceMismatch() {
        AppleSocialLoginRequest req = new AppleSocialLoginRequest();
        req.setIdToken(appleToken(Map.of("sub", "apple-sub", "email", "user@example.com", "email_verified", true), "actual-nonce"));
        req.setNonce("expected-nonce");
        assertThatThrownBy(() -> service.loginWithApple(req))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("nonce");
    }

    @Test
    void closedAccountIsRejected() {
        User user = new User("Closed", "user@example.com", "hash", "USER");
        user.setId(5L);
        user.setDeletedAt(java.time.LocalDateTime.now());
        UserSocialIdentity identity = new UserSocialIdentity();
        identity.setUser(user);
        identity.setProvider("GOOGLE");
        identity.setProviderSubject("sub-1");
        when(identityRepository.findByProviderAndProviderSubject("GOOGLE", "sub-1")).thenReturn(Optional.of(identity));

        GoogleSocialLoginRequest req = new GoogleSocialLoginRequest();
        req.setCredential(googleToken(Map.of("sub", "sub-1", "email", "user@example.com", "email_verified", true, "name", "Closed")));

        assertThatThrownBy(() -> service.loginWithGoogle(req))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("closed");
    }

    private String googleToken(Map<String, Object> claims) {
        return token(googleKeyPair, "google-kid", "https://accounts.google.com", "google-client-id", claims, Instant.now().plusSeconds(300));
    }

    private String appleToken(Map<String, Object> claims, String nonce) {
        java.util.Map<String, Object> mutable = new java.util.HashMap<>(claims);
        if (nonce != null) mutable.put("nonce", nonce);
        return token(appleKeyPair, "apple-kid", "https://appleid.apple.com", "apple-client-id", mutable, Instant.now().plusSeconds(300));
    }

    private String token(KeyPair kp, String kid, String iss, String aud, Map<String, Object> claims, Instant exp) {
        return Jwts.builder()
                .header().keyId(kid).and()
                .issuer(iss)
                .audience().add(aud).and()
                .issuedAt(Date.from(Instant.now().minusSeconds(10)))
                .expiration(Date.from(exp))
                .claims(claims)
                .signWith(kp.getPrivate())
                .compact();
    }

    private static KeyPair rsa() throws Exception {
        KeyPairGenerator gen = KeyPairGenerator.getInstance("RSA");
        gen.initialize(2048);
        return gen.generateKeyPair();
    }

    private static HttpServer jwksServer(KeyPair kp, String kid) throws Exception {
        RSAPublicKey pub = (RSAPublicKey) kp.getPublic();
        String n = Base64.getUrlEncoder().withoutPadding().encodeToString(pub.getModulus().toByteArray());
        String e = Base64.getUrlEncoder().withoutPadding().encodeToString(pub.getPublicExponent().toByteArray());
        String body = "{\"keys\":[{\"kty\":\"RSA\",\"kid\":\"" + kid + "\",\"use\":\"sig\",\"alg\":\"RS256\",\"n\":\"" + n + "\",\"e\":\"" + e + "\"}]}";
        HttpServer server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/jwks", exchange -> {
            exchange.getResponseHeaders().add("Content-Type", "application/json");
            byte[] bytes = body.getBytes();
            exchange.sendResponseHeaders(200, bytes.length);
            try (OutputStream os = exchange.getResponseBody()) { os.write(bytes); }
        });
        server.start();
        return server;
    }
}
