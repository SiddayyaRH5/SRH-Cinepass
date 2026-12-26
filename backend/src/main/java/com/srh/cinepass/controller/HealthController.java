package com.srh.cinepass.controller;

import com.srh.cinepass.cache.RedisCacheBackend;
import com.srh.cinepass.jobs.BackgroundJobQueue;
import io.github.resilience4j.circuitbreaker.CircuitBreakerRegistry;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.Map;
import javax.sql.DataSource;
import java.sql.Connection;
import java.sql.Statement;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
public class HealthController {

    private final DataSource dataSource;
    private final RedisCacheBackend redisBackend;
    private CircuitBreakerRegistry circuitBreakerRegistry;
    private BackgroundJobQueue backgroundJobQueue;

    /** Backward-compatible constructor for unit tests. */
    public HealthController(DataSource dataSource) {
        this.dataSource = dataSource;
        this.redisBackend = null;
    }

    @Autowired
    public HealthController(DataSource dataSource, ObjectProvider<RedisCacheBackend> redisBackendProvider) {
        this.dataSource = dataSource;
        this.redisBackend = redisBackendProvider == null ? null : redisBackendProvider.getIfAvailable();
    }

    @Autowired(required = false)
    public void setCircuitBreakerRegistry(CircuitBreakerRegistry circuitBreakerRegistry) {
        this.circuitBreakerRegistry = circuitBreakerRegistry;
    }

    @Autowired(required = false)
    public void setBackgroundJobQueue(BackgroundJobQueue backgroundJobQueue) {
        this.backgroundJobQueue = backgroundJobQueue;
    }

    @GetMapping("/api/health/live")
    public Map<String, Object> live() {
        return Map.of(
            "status", "UP",
            "service", "SRH-CinePass",
            "timestamp", Instant.now().toString()
        );
    }

    @GetMapping("/api/health/ready")
    public ResponseEntity<Map<String, Object>> ready() {
        String redisStatus = checkRedisStatus();
        Map<String, String> circuits = collectCircuitStates();
        Map<String, Object> jobStats = backgroundJobQueue == null ? Map.of() : backgroundJobQueue.stats();
        try (Connection connection = dataSource.getConnection();
             Statement statement = connection.createStatement()) {
            statement.setQueryTimeout(2);
            statement.execute("SELECT 1");
            Map<String, Object> body = new LinkedHashMap<>();
            body.put("status", "READY");
            body.put("database", "CONNECTED");
            body.put("redis", redisStatus);
            if (!circuits.isEmpty()) {
                body.put("circuits", circuits);
            }
            if (!jobStats.isEmpty()) {
                body.put("jobs", jobStats);
            }
            body.put("timestamp", Instant.now().toString());
            return ResponseEntity.ok(body);
        } catch (Exception e) {
            // A failed DB probe must be visible as a non-2xx to monitoring.
            Map<String, Object> body = new LinkedHashMap<>();
            body.put("status", "NOT_READY");
            body.put("database", "DISCONNECTED");
            body.put("redis", redisStatus);
            if (!circuits.isEmpty()) {
                body.put("circuits", circuits);
            }
            if (!jobStats.isEmpty()) {
                body.put("jobs", jobStats);
            }
            body.put("timestamp", Instant.now().toString());
            return ResponseEntity.status(503).body(body);
        }
    }

    private Map<String, String> collectCircuitStates() {
        if (circuitBreakerRegistry == null) {
            return Map.of();
        }
        Map<String, String> states = new LinkedHashMap<>();
        circuitBreakerRegistry.getAllCircuitBreakers()
                .forEach(cb -> states.put(cb.getName(), cb.getState().name()));
        return states;
    }

    private String checkRedisStatus() {
        if (redisBackend == null) {
            return "DISABLED";
        }
        try {
            return redisBackend.ping() ? "UP" : "DOWN";
        } catch (Exception ignored) {
            return "DOWN";
        }
    }

    @GetMapping("/health")
    public Map<String, Object> health() {
        return Map.of(
            "status", "UP",
            "service", "SRH-CinePass",
            "commit", deployedCommit(),
            "timestamp", Instant.now().toString()
        );
    }

    /**
     * Render injects the deployed revision into the service environment. Expose
     * only the public commit SHA so operators can prove the live deployment
     * matches the reviewed revision; never expose secrets or branch data.
     */
    private static String deployedCommit() {
        String commit = System.getenv("RENDER_GIT_COMMIT");
        return (commit == null || commit.isBlank()) ? "unknown" : commit;
    }
}