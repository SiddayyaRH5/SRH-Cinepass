package com.srh.cinepass.filter;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.slf4j.MDC;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;
import java.util.UUID;
import java.util.regex.Pattern;

/**
 * Propagates or generates a safe {@code X-Request-Id} correlation header across
 * every HTTP request, binds it into SLF4J MDC for structured log correlation,
 * and logs concise timing metadata (never request bodies, tokens, or secrets).
 */
@Component
@Order(Ordered.HIGHEST_PRECEDENCE)
public class RequestCorrelationFilter extends OncePerRequestFilter {

    public static final String HEADER_NAME = "X-Request-Id";
    public static final String MDC_KEY = "requestId";

    private static final Logger log = LoggerFactory.getLogger(RequestCorrelationFilter.class);
    private static final Pattern SAFE_ID = Pattern.compile("^[A-Za-z0-9._-]{1,64}$");

    @Override
    protected void doFilterInternal(
            HttpServletRequest request,
            HttpServletResponse response,
            FilterChain filterChain)
            throws ServletException, IOException {

        String incoming = request.getHeader(HEADER_NAME);
        String requestId = (incoming != null && SAFE_ID.matcher(incoming.trim()).matches())
                ? incoming.trim()
                : UUID.randomUUID().toString();

        response.setHeader(HEADER_NAME, requestId);
        MDC.put(MDC_KEY, requestId);

        long startNanos = System.nanoTime();
        try {
            filterChain.doFilter(request, response);
        } finally {
            long durationMs = (System.nanoTime() - startNanos) / 1_000_000L;
            String path = request.getRequestURI();
            if (path != null && path.startsWith("/api/")) {
                int status = response.getStatus();
                if (status >= 500) {
                    log.error("http_request method={} path={} status={} durationMs={} requestId={}",
                            request.getMethod(), path, status, durationMs, requestId);
                } else {
                    log.info("http_request method={} path={} status={} durationMs={} requestId={}",
                            request.getMethod(), path, status, durationMs, requestId);
                }
            }
            MDC.remove(MDC_KEY);
        }
    }
}
