package com.srh.cinepass;

import com.srh.cinepass.controller.HealthController;
import com.srh.cinepass.filter.RequestCorrelationFilter;
import com.srh.cinepass.jobs.BackgroundJobQueue;
import com.srh.cinepass.jobs.JobQueueProperties;

import io.github.resilience4j.circuitbreaker.CircuitBreakerRegistry;
import org.junit.jupiter.api.Test;
import org.slf4j.MDC;
import org.springframework.http.ResponseEntity;
import org.springframework.mock.web.MockFilterChain;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

import javax.sql.DataSource;
import java.sql.Connection;
import java.sql.Statement;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class ReliabilityPhase5Tests {

    @Test
    void correlationFilterPropagatesSafeIdRejectsUnsafeAndClearsMdc() throws Exception {
        RequestCorrelationFilter filter = new RequestCorrelationFilter();

        MockHttpServletRequest safeReq = new MockHttpServletRequest("GET", "/api/movies");
        safeReq.addHeader(RequestCorrelationFilter.HEADER_NAME, "req_abc-123.ok");
        MockHttpServletResponse safeRes = new MockHttpServletResponse();
        final String[] capturedMdc = new String[1];

        filter.doFilter(safeReq, safeRes, (req, res) ->
                capturedMdc[0] = MDC.get(RequestCorrelationFilter.MDC_KEY));

        assertEquals("req_abc-123.ok", safeRes.getHeader(RequestCorrelationFilter.HEADER_NAME));
        assertEquals("req_abc-123.ok", capturedMdc[0]);
        assertNull(MDC.get(RequestCorrelationFilter.MDC_KEY), "MDC must be cleared after request");

        // Unsafe characters (CRLF/spaces) must be replaced with a fresh UUID.
        MockHttpServletRequest unsafeReq = new MockHttpServletRequest("GET", "/api/movies");
        unsafeReq.addHeader(RequestCorrelationFilter.HEADER_NAME, "bad id\r\nInjected: 1");
        MockHttpServletResponse unsafeRes = new MockHttpServletResponse();

        filter.doFilter(unsafeReq, unsafeRes, new MockFilterChain());
        String generated = unsafeRes.getHeader(RequestCorrelationFilter.HEADER_NAME);
        assertNotNull(generated);
        assertFalse(generated.contains("\r"));
        assertFalse(generated.contains(" "));
        assertNull(MDC.get(RequestCorrelationFilter.MDC_KEY));
    }

    @Test
    @SuppressWarnings("unchecked")
    void readinessProbeSurfacesCircuitsAndJobsNonFatally() throws Exception {
        DataSource ds = mock(DataSource.class);
        Connection conn = mock(Connection.class);
        Statement stmt = mock(Statement.class);
        when(ds.getConnection()).thenReturn(conn);
        when(conn.createStatement()).thenReturn(stmt);
        when(stmt.execute("SELECT 1")).thenReturn(true);

        CircuitBreakerRegistry registry = CircuitBreakerRegistry.ofDefaults();
        registry.circuitBreaker("razorpay");

        BackgroundJobQueue queue = new BackgroundJobQueue(new JobQueueProperties());
        try {
            HealthController controller = new HealthController(ds);
            controller.setCircuitBreakerRegistry(registry);
            controller.setBackgroundJobQueue(queue);

            ResponseEntity<Map<String, Object>> response = controller.ready();
            assertEquals(200, response.getStatusCode().value());
            assertNotNull(response.getBody());
            assertEquals("READY", response.getBody().get("status"));
            assertEquals("CONNECTED", response.getBody().get("database"));

            Map<String, String> circuits = (Map<String, String>) response.getBody().get("circuits");
            assertEquals("CLOSED", circuits.get("razorpay"));

            Map<String, Object> jobs = (Map<String, Object>) response.getBody().get("jobs");
            assertEquals(0, jobs.get("deadLetterSize"));
        } finally {
            queue.destroy();
        }
    }
}
