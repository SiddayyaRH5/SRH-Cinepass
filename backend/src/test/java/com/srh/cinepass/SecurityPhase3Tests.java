package com.srh.cinepass;

import com.srh.cinepass.config.PasswordConfig;
import com.srh.cinepass.config.SecurityConfig;
import com.srh.cinepass.controller.AuthController;
import com.srh.cinepass.dto.LoginRequest;
import com.srh.cinepass.dto.LoginResponse;
import com.srh.cinepass.entity.User;
import com.srh.cinepass.exception.RateLimitExceededException;
import com.srh.cinepass.filter.JwtAuthenticationFilter;
import com.srh.cinepass.repository.UserRepository;
import com.srh.cinepass.service.ActionRateLimiter;
import com.srh.cinepass.service.AuthService;
import com.srh.cinepass.service.JwtService;

import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockFilterChain;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;

import java.lang.reflect.Constructor;
import java.time.Duration;
import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.Mockito.*;

class SecurityPhase3Tests {

    @Test
    void passwordEncoderUsesArgon2idAndMatchesLegacyBcrypt() {
        PasswordEncoder encoder = new PasswordConfig().passwordEncoder();

        String argonHash = encoder.encode("StrongPass!42");
        assertTrue(argonHash.startsWith("{argon2id}$argon2id$"),
                "New password hashes must use Argon2id");
        assertTrue(encoder.matches("StrongPass!42", argonHash));
        assertFalse(encoder.matches("WrongPass!42", argonHash));
        assertFalse(encoder.upgradeEncoding(argonHash),
                "Argon2id hashes should not trigger rehash");

        String legacyBcrypt = new BCryptPasswordEncoder().encode("LegacyPass!99");
        assertTrue(legacyBcrypt.startsWith("$2a$") || legacyBcrypt.startsWith("$2b$"));
        assertTrue(encoder.matches("LegacyPass!99", legacyBcrypt),
                "Legacy unprefixed BCrypt hashes must still authenticate");
        assertTrue(encoder.upgradeEncoding(legacyBcrypt),
                "Legacy BCrypt hashes must be flagged for upgrade");
    }

    @Test
    void loginTransparentlyRehashesLegacyBcryptToArgon2id() {
        PasswordEncoder encoder = new PasswordConfig().passwordEncoder();
        String legacyBcrypt = new BCryptPasswordEncoder().encode("MySecret123");

        User user = new User("Customer", "user@example.com", legacyBcrypt, "USER");
        UserRepository repo = mock(UserRepository.class);
        JwtService jwtService = mock(JwtService.class);

        when(repo.findByEmail("user@example.com")).thenReturn(Optional.of(user));
        when(jwtService.generateToken(eq("user@example.com"), anyLong())).thenReturn("jwt-token");

        AuthService authService = new AuthService(repo, encoder, jwtService);
        LoginRequest req = new LoginRequest();
        req.setEmail("user@example.com");
        req.setPassword("MySecret123");

        LoginResponse response = authService.login(req);

        assertEquals("jwt-token", response.getToken());
        verify(repo, times(1)).save(user);
        assertTrue(user.getPassword().startsWith("{argon2id}$argon2id$"),
                "Stored password hash must be upgraded to Argon2id after successful login");
        assertTrue(encoder.matches("MySecret123", user.getPassword()));
    }

    @Test
    void sessionCookieHeaderSetsSecurityAttributes() {
        String header = AuthController.buildSessionCookieHeader(
                "jwt-value", true, "None", Duration.ofHours(24));

        assertTrue(header.contains("cinepass_session=jwt-value"));
        assertTrue(header.contains("HttpOnly"));
        assertTrue(header.contains("Secure"));
        assertTrue(header.contains("SameSite=None"));
        assertTrue(header.contains("Partitioned"));
        assertTrue(header.contains("Max-Age=86400"));

        String logoutHeader = AuthController.buildSessionCookieHeader(
                "", true, "None", Duration.ZERO);
        assertTrue(logoutHeader.contains("Max-Age=0"));
    }

    @Test
    void otpRateLimiterEnforcesDedicatedLimit() {
        ActionRateLimiter limiter = new ActionRateLimiter(10, 10, 2, 20, 10, 60);

        limiter.checkOtp("user@example.com|otp|127.0.0.1");
        limiter.checkOtp("user@example.com|otp|127.0.0.1");
        assertThrows(RateLimitExceededException.class,
                () -> limiter.checkOtp("user@example.com|otp|127.0.0.1"));

        // Separate login bucket must remain available.
        assertDoesNotThrow(() -> limiter.checkLogin("user@example.com|127.0.0.1"));
    }

    @Test
    void cookieCsrfFilterBlocksCrossSiteMutationWithoutOriginOrHeader() throws Exception {
        Class<?> filterClass = Class.forName(
                SecurityConfig.class.getName() + "$CookieCsrfOriginFilter");
        Constructor<?> ctor = filterClass.getDeclaredConstructor(List.class);
        ctor.setAccessible(true);
        jakarta.servlet.Filter filter = (jakarta.servlet.Filter) ctor.newInstance(
                List.of("https://srh-cinepass.vercel.app"));

        // Missing both Origin and X-Requested-With -> 403
        MockHttpServletRequest blockedReq = new MockHttpServletRequest("POST", "/api/bookings");
        blockedReq.setAttribute(JwtAuthenticationFilter.AUTH_VIA_COOKIE_ATTR, Boolean.TRUE);
        MockHttpServletResponse blockedRes = new MockHttpServletResponse();
        MockFilterChain blockedChain = new MockFilterChain();
        filter.doFilter(blockedReq, blockedRes, blockedChain);
        assertEquals(403, blockedRes.getStatus());

        // Allowed Origin -> proceeds
        MockHttpServletRequest originReq = new MockHttpServletRequest("POST", "/api/bookings");
        originReq.setAttribute(JwtAuthenticationFilter.AUTH_VIA_COOKIE_ATTR, Boolean.TRUE);
        originReq.addHeader("Origin", "https://srh-cinepass.vercel.app");
        MockHttpServletResponse originRes = new MockHttpServletResponse();
        MockFilterChain originChain = new MockFilterChain();
        filter.doFilter(originReq, originRes, originChain);
        assertEquals(200, originRes.getStatus());
        assertNotNull(originChain.getRequest());

        // Custom X-Requested-With header -> proceeds
        MockHttpServletRequest headerReq = new MockHttpServletRequest("POST", "/api/bookings");
        headerReq.setAttribute(JwtAuthenticationFilter.AUTH_VIA_COOKIE_ATTR, Boolean.TRUE);
        headerReq.addHeader("X-Requested-With", "XMLHttpRequest");
        MockHttpServletResponse headerRes = new MockHttpServletResponse();
        MockFilterChain headerChain = new MockFilterChain();
        filter.doFilter(headerReq, headerRes, headerChain);
        assertEquals(200, headerRes.getStatus());
        assertNotNull(headerChain.getRequest());
    }
}
