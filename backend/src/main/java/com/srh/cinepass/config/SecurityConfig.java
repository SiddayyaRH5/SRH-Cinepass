
package com.srh.cinepass.config;

import com.srh.cinepass.filter.JwtAuthenticationFilter;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import org.springframework.http.HttpMethod;

import org.springframework.security.config.Customizer;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configuration.EnableWebSecurity;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.authentication.UsernamePasswordAuthenticationFilter;
import org.springframework.security.web.header.writers.ReferrerPolicyHeaderWriter;

import org.springframework.web.cors.CorsConfiguration;
import org.springframework.web.cors.CorsConfigurationSource;
import org.springframework.web.cors.UrlBasedCorsConfigurationSource;
import org.springframework.web.filter.OncePerRequestFilter;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import java.io.IOException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Set;

@Configuration
@EnableWebSecurity
public class SecurityConfig {

        private final JwtAuthenticationFilter jwtAuthenticationFilter;
        private final String frontendUrls;

        public SecurityConfig(
                        JwtAuthenticationFilter jwtAuthenticationFilter,
                        @Value("${app.frontend-url:http://localhost:5173}") String frontendUrls) {

                this.jwtAuthenticationFilter = jwtAuthenticationFilter;
                this.frontendUrls = frontendUrls;
        }

        @Bean
        public SecurityFilterChain securityFilterChain(HttpSecurity http) throws Exception {

                http
                                .cors(cors -> cors.configurationSource(corsConfigurationSource()))
                                // Stateless JWT bearer calls do not use CSRF tokens. Cookie-authenticated
                                // mutations are protected by CookieCsrfOriginFilter below (Origin allowlist
                                // or non-simple X-Requested-With header).
                                .csrf(csrf -> csrf.disable())
                                .headers(headers -> headers
                                                .contentTypeOptions(Customizer.withDefaults())
                                                .frameOptions(frame -> frame.sameOrigin())
                                                .referrerPolicy(referrer -> referrer.policy(
                                                                ReferrerPolicyHeaderWriter.ReferrerPolicy.STRICT_ORIGIN_WHEN_CROSS_ORIGIN)))

                                .authorizeHttpRequests(auth -> auth
                                                // CORS preflight requests must never require a customer JWT.
                                                .requestMatchers(HttpMethod.OPTIONS, "/**").permitAll()

                                                // Infrastructure and unauthenticated entry points.
                                                .requestMatchers(
                                                                "/error",
                                                                "/health",
                                                                "/api/health/live",
                                                                "/api/health/ready",
                                                                "/actuator/health",
                                                                "/actuator/health/**",
                                                                "/api/auth/login",
                                                                "/api/auth/logout",
                                                                "/api/auth/signup",
                                                                "/api/auth/signup/verify",
                                                                "/api/auth/signup/resend",
                                                                "/api/auth/password-reset/request",
                                                                "/api/auth/password-reset/verify",
                                                                "/api/auth/oauth/google")
                                                .permitAll()

                                                // Detailed Actuator metrics are restricted to administrators.
                                                .requestMatchers("/actuator/metrics", "/actuator/metrics/**")
                                                .hasRole("ADMIN")

                                                /*
                                                 * Razorpay calls this endpoint server-to-server. It is
                                                 * protected by HMAC signature verification inside the
                                                 * controller, not by a customer JWT.
                                                 */
                                                .requestMatchers("/api/payments/razorpay/webhook")
                                                .permitAll()

                                                // Public catalogue browsing is read-only.
                                                .requestMatchers(
                                                                HttpMethod.GET,
                                                                "/api/movies/**",
                                                                "/api/shows/**",
                                                                "/api/locations/**",
                                                                "/api/showcase/**",
                                                                "/api/tmdb/search")
                                                .permitAll()

                                                .requestMatchers(
                                                                HttpMethod.GET,
                                                                "/api/reviews/mine",
                                                                "/api/reviews/movies/*/mine",
                                                                "/api/reviews/eligibility/**")
                                                .authenticated()
                                                .requestMatchers(HttpMethod.GET, "/api/reviews/movies/**", "/api/vibes/movies/**")
                                                .permitAll()
                                                .requestMatchers("/api/vibes/**")
                                                .authenticated()
                                                .requestMatchers("/api/reviews/**")
                                                .authenticated()

                                                /*
                                                 * Recommendation rows that do not expose private
                                                 * customer data can be read before sign-in. The
                                                 * homepage payload contains only catalogue movies
                                                 * and public engagement signals; personalised
                                                 * rows are empty for an anonymous caller.
                                                 */
                                                .requestMatchers(
                                                                HttpMethod.GET,
                                                                "/api/recommendations/home",
                                                                "/api/recommendations/similar/**",
                                                                "/api/recommendations/trending",
                                                                "/api/recommendations/genres")
                                                .permitAll()

                                                // Advisory seat suggestions are public catalogue data only.
                                                .requestMatchers(HttpMethod.GET, "/api/seats/*/recommendations")
                                                .permitAll()
                                                // A customer's saved preferences are private to that JWT subject.
                                                .requestMatchers(HttpMethod.GET, "/api/seats/preferences")
                                                .authenticated()
                                                .requestMatchers(HttpMethod.PUT, "/api/seats/preferences")
                                                .authenticated()

                                                // Theatre owners need their own theatres; this must be
                                                // declared before the public GET theatre rule.
                                                .requestMatchers(HttpMethod.GET, "/api/theatres/my")
                                                .authenticated()
                                                .requestMatchers(HttpMethod.GET, "/api/theatres/**")
                                                .permitAll()

                                                // Authenticated customer / theatre-owner endpoints.
                                                .requestMatchers("/api/auth/me").authenticated()
                                                .requestMatchers("/api/users/me", "/api/users/me/**")
                                                .authenticated()
                                                .requestMatchers("/api/notifications", "/api/notifications/**")
                                                .authenticated()
                                                .requestMatchers(
                                                                "/api/theatre-verification",
                                                                "/api/theatre-verification/",
                                                                "/api/theatre-verification/my",
                                                                "/api/theatre-verification/my/")
                                                .authenticated()

                                                // Only administrators may review applications.
                                                .requestMatchers("/api/theatre-verification/**")
                                                .hasRole("ADMIN")

                                                // Admin endpoints require an authenticated ADMIN user.
                                                .requestMatchers("/api/admin/**").hasRole("ADMIN")

                                                // Only theatre staff and administrators may consume tickets.
                                                .requestMatchers("/api/staff/**")
                                                .hasAnyRole("STAFF", "ADMIN")

                                                // All booking and payment endpoints require JWT authentication.
                                                .requestMatchers("/api/bookings/**").authenticated()

                                                // Digital tickets are private to the authenticated customer.
                                                .requestMatchers("/api/tickets/**").authenticated()

                                                // Rewards and loyalty data is private to the authenticated customer.
                                                .requestMatchers("/api/rewards/**").authenticated()

                                                // Customer support tickets and notifications are private.
                                                .requestMatchers("/api/support/**").authenticated()

                                                // AI assistant conversations are private to the signed-in customer.
                                                .requestMatchers("/api/ai/**").authenticated()

                                                /*
                                                 * Personalised recommendation data is private.
                                                 * The GET rows that are safe before sign-in are
                                                 * declared above; everything else under this
                                                 * prefix needs a verified customer identity.
                                                 */
                                                .requestMatchers("/api/recommendations/**").authenticated()

                                                // Legacy TMDB sync uses its dedicated X-SYNC-KEY header.
                                                .requestMatchers(HttpMethod.POST, "/api/tmdb/sync/**")
                                                .permitAll()

                                                // Catalogue and location mutations are administrator-only.
                                                .requestMatchers("/api/movies/**", "/api/locations/**")
                                                .hasRole("ADMIN")

                                                /*
                                                 * Show and theatre mutations remain available to approved
                                                 * theatre owners and administrators; the service layer
                                                 * enforces ownership.
                                                 */
                                                .requestMatchers("/api/shows/**", "/api/theatres/**")
                                                .authenticated()

                                                // Fail closed for anything not explicitly listed above.
                                                .anyRequest().denyAll())

                                .exceptionHandling(exceptions -> exceptions
                                                .authenticationEntryPoint((request, response, exception) ->
                                                                writeJsonError(
                                                                                response,
                                                                                HttpServletResponse.SC_UNAUTHORIZED,
                                                                                "Authentication required"))
                                                .accessDeniedHandler((request, response, exception) ->
                                                                writeJsonError(
                                                                                response,
                                                                                HttpServletResponse.SC_FORBIDDEN,
                                                                                "You do not have permission to perform this action")))

                                .addFilterBefore(
                                                jwtAuthenticationFilter,
                                                UsernamePasswordAuthenticationFilter.class)
                                .addFilterAfter(
                                                new CookieCsrfOriginFilter(buildAllowedOrigins()),
                                                JwtAuthenticationFilter.class);

                return http.build();
        }

        private static void writeJsonError(
                        HttpServletResponse response,
                        int status,
                        String message) throws IOException {

                response.setStatus(status);
                response.setContentType("application/json");
                response.setCharacterEncoding("UTF-8");
                response.setHeader("Cache-Control", "no-store");
                response.getWriter().write("{\"message\":\"" + message + "\"}");
        }

        private List<String> buildAllowedOrigins() {
                List<String> origins = new ArrayList<>(List.of(
                                "http://localhost:5173",
                                "http://127.0.0.1:5173",
                                "https://srh-cinepass.vercel.app"));

                if (frontendUrls != null && !frontendUrls.isBlank()) {
                        Arrays.stream(frontendUrls.split(","))
                                        .map(String::trim)
                                        .filter(value -> !value.isBlank())
                                        .forEach(origins::add);
                }

                return origins.stream().distinct().toList();
        }

        @Bean
        public CorsConfigurationSource corsConfigurationSource() {

                CorsConfiguration configuration = new CorsConfiguration();

                configuration.setAllowedOrigins(buildAllowedOrigins());

                configuration.setAllowedMethods(List.of(
                                "GET",
                                "POST",
                                "PUT",
                                "DELETE",
                                "PATCH",
                                "OPTIONS"));

                // Explicit header allowlist for credentialed browser requests (never wildcard).
                configuration.setAllowedHeaders(List.of(
                                "Authorization",
                                "Content-Type",
                                "Accept",
                                "Origin",
                                "X-Requested-With",
                                "X-XSRF-TOKEN",
                                "X-Request-Id",
                                "Idempotency-Key",
                                "X-SYNC-KEY"));

                configuration.setExposedHeaders(List.of("Authorization", "X-Request-Id"));
                configuration.setAllowCredentials(true);

                UrlBasedCorsConfigurationSource source = new UrlBasedCorsConfigurationSource();

                source.registerCorsConfiguration("/**", configuration);

                return source;
        }

        /**
         * Enforces CSRF protection for state-changing requests authenticated via the
         * HttpOnly {@code cinepass_session} cookie: requires either an allowed {@code Origin}
         * (matching the configured allowlist or the request host) or a custom
         * {@code X-Requested-With} header that browsers block cross-site without CORS approval.
         */
        static final class CookieCsrfOriginFilter extends OncePerRequestFilter {

                private static final Set<String> SAFE_METHODS = Set.of("GET", "HEAD", "OPTIONS", "TRACE");
                private final Set<String> allowedOrigins;

                CookieCsrfOriginFilter(List<String> allowedOrigins) {
                        this.allowedOrigins = Set.copyOf(allowedOrigins);
                }

                @Override
                protected void doFilterInternal(
                                HttpServletRequest request,
                                HttpServletResponse response,
                                FilterChain filterChain) throws ServletException, IOException {

                        String method = request.getMethod();
                        String path = request.getRequestURI();

                        if (SAFE_METHODS.contains(method)
                                        || "/api/payments/razorpay/webhook".equals(path)
                                        || (path != null && path.startsWith("/api/tmdb/sync/"))) {
                                filterChain.doFilter(request, response);
                                return;
                        }

                        if (!Boolean.TRUE.equals(request.getAttribute(JwtAuthenticationFilter.AUTH_VIA_COOKIE_ATTR))) {
                                filterChain.doFilter(request, response);
                                return;
                        }

                        String origin = request.getHeader("Origin");
                        String requestedWith = request.getHeader("X-Requested-With");

                        if (isAllowedOrigin(origin, request)
                                        || (requestedWith != null && !requestedWith.isBlank())) {
                                filterChain.doFilter(request, response);
                                return;
                        }

                        writeJsonError(
                                        response,
                                        HttpServletResponse.SC_FORBIDDEN,
                                        "CSRF verification failed");
                }

                private boolean isAllowedOrigin(String origin, HttpServletRequest request) {
                        if (origin == null || origin.isBlank()) {
                                return false;
                        }
                        if (allowedOrigins.contains(origin)) {
                                return true;
                        }
                        String host = request.getHeader("X-Forwarded-Host");
                        if (host == null || host.isBlank()) {
                                host = request.getHeader("Host");
                        }
                        if (host != null && !host.isBlank()) {
                                String scheme = request.getHeader("X-Forwarded-Proto");
                                if (scheme == null || scheme.isBlank()) {
                                        scheme = request.getScheme();
                                }
                                String selfOrigin = scheme + "://" + host.split(",")[0].trim();
                                return selfOrigin.equalsIgnoreCase(origin);
                        }
                        return false;
                }
        }
}
