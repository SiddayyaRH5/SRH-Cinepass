package com.srh.cinepass.filter;

import com.srh.cinepass.entity.User;
import com.srh.cinepass.repository.UserRepository;
import com.srh.cinepass.service.JwtService;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.Cookie;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;

import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;
import java.util.List;

@Component
public class JwtAuthenticationFilter
        extends OncePerRequestFilter {

    public static final String SESSION_COOKIE_NAME = "cinepass_session";
    public static final String AUTH_VIA_COOKIE_ATTR = "srh.cinepass.authViaCookie";

    private final JwtService jwtService;
    private final UserRepository userRepository;

    public JwtAuthenticationFilter(
            JwtService jwtService,
            UserRepository userRepository) {

        this.jwtService = jwtService;
        this.userRepository = userRepository;
    }

    @Override
    protected void doFilterInternal(
            HttpServletRequest request,
            HttpServletResponse response,
            FilterChain filterChain)
            throws ServletException, IOException {

        String token = null;
        boolean viaCookie = false;

        String authorizationHeader = request.getHeader("Authorization");
        if (authorizationHeader != null &&
                authorizationHeader.startsWith("Bearer ")) {
            String candidate = authorizationHeader.substring(7).trim();
            if (!candidate.isEmpty()) {
                token = candidate;
            }
        }

        if (token == null) {
            String cookieToken = extractSessionCookie(request);
            if (cookieToken != null && !cookieToken.isBlank()) {
                token = cookieToken;
                viaCookie = true;
            }
        }

        if (token == null) {
            filterChain.doFilter(request, response);
            return;
        }

        try {
            // Get email from JWT
            String email = jwtService.extractEmail(token);

            // Only authenticate if no authentication exists
            if (email != null &&
                    SecurityContextHolder
                            .getContext()
                            .getAuthentication() == null) {

                User user = userRepository.findByEmail(email)
                        .orElse(null);

                if (user != null &&
                        user.getDeletedAt() == null &&
                        jwtService.isTokenValid(
                                token,
                                user.getEmail(),
                                user.getTokenVersion())) {

                    UsernamePasswordAuthenticationToken authentication = new UsernamePasswordAuthenticationToken(
                            user,
                            null,
                            List.of(
                                    new SimpleGrantedAuthority(
                                            "ROLE_" +
                                                    user.getRole())));

                    SecurityContextHolder
                            .getContext()
                            .setAuthentication(
                                    authentication);

                    if (viaCookie) {
                        request.setAttribute(AUTH_VIA_COOKIE_ATTR, Boolean.TRUE);
                    }
                }
            }

        } catch (Exception e) {
            // Invalid token.
            // Continue without authentication.
        }

        filterChain.doFilter(request, response);
    }

    private String extractSessionCookie(HttpServletRequest request) {
        Cookie[] cookies = request.getCookies();
        if (cookies == null) {
            return null;
        }
        for (Cookie cookie : cookies) {
            if (SESSION_COOKIE_NAME.equals(cookie.getName())) {
                return cookie.getValue();
            }
        }
        return null;
    }
}