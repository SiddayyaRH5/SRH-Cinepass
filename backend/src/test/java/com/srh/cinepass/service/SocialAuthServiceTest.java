package com.srh.cinepass.service;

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
import tools.jackson.databind.ObjectMapper;

import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.security.KeyPair;
import java.security.KeyPairGenerator;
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
    private KeyPair googleKeyPair;
    private SocialAuthService service;

    @BeforeEach
    void setUp() throws Exception {
        googleKeyPair = rsa();
        googleJwksServer = jwksServer(googleKeyPair, "google-kid");
        service = new SocialAuthService(
                userRepository, identityRepository, authService, passwordEncoder, objectMapper,
                "google-client-id",
                "http://127.0.0.1:" + googleJwksServer.getAddress().getPort() + "/jwks"
        );
    }

    @AfterEach
    void tearDown() {
        if (googleJwksServer != null) googleJwksServer.stop(0);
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
        ArgumentCaptor<String> rawPasswordCaptor = ArgumentCaptor.forClass(String.class);
        verify(passwordEncoder).encode(rawPasswordCaptor.capture());
        assertThat(rawPasswordCaptor.getValue().getBytes(java.nio.charset.StandardCharsets.UTF_8).length)
                .isLessThanOrEqualTo(72);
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
