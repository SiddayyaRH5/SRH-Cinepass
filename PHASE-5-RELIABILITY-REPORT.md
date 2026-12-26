# Phase 5: Reliability Report — SRH CinePass

**Date:** 2026-12-26  
**Scope:** End-to-end request correlation tracing, readiness resilience visibility, frontend crash recovery, automated smoke verification, disaster-recovery runbook, and unit tests.  
**Constraints respected:** No database schema changes, no paid services added, no files deleted, and backward compatibility preserved on all existing constructors.

---

## 1. Summary of Changes

### A. Request Correlation ID & Safe Structured Logging (Spring Boot)
- **`backend/src/main/java/com/srh/cinepass/filter/RequestCorrelationFilter.java`**:
  - Runs at `Ordered.HIGHEST_PRECEDENCE`.
  - Accepts a sanitized incoming `X-Request-Id` (`^[A-Za-z0-9._-]{1,64}$`) or generates a fresh UUID, echoes it on the response header, and binds it to SLF4J `MDC` (`requestId`) for log correlation across every service call.
  - Emits concise request timing logs (`http_request method=... path=... status=... durationMs=... requestId=...`) without logging bodies, query secrets, cookies, or tokens, and always clears `MDC` in `finally`.
- Matches the existing `X-Request-Id` correlation & structured JSON logging in `server.mjs`.

### B. Readiness Probe Visibility for Resilience & Jobs
- **`backend/src/main/java/com/srh/cinepass/controller/HealthController.java`**:
  - Preserves existing 1-arg and 2-arg constructors.
  - Added optional `@Autowired(required = false)` setters for `CircuitBreakerRegistry` and `BackgroundJobQueue`.
  - `/api/health/ready` now surfaces non-fatal `"circuits"` (current Resilience4j state per external provider: `CLOSED` / `OPEN` / `HALF_OPEN`) and `"jobs"` (queue depth, completed/retried counts, `deadLetterSize`) while keeping HTTP `200`/`503` driven strictly by database connectivity (`SELECT 1`).

### C. Frontend Crash Recovery (`ErrorBoundary`)
- **`client/src/components/ErrorBoundary.jsx`**: Theme-aware React error boundary with **Try again** (resets state without losing navigation) and **Reload page** fallback actions. Never exposes raw stack traces or internal errors to users.
- **`client/src/main.jsx`**: Wrapped `<App />` in `<ErrorBoundary>` inside `<ThemeProvider>`.
- **`client/src/test/ErrorBoundary.test.jsx`**: Verifies fallback UI hides internal error text and recovers cleanly when **Try again** is clicked.

### D. Automated Post-Deploy Smoke Check & CI Integration
- **`scripts/smoke-check.mjs`**: Zero-dependency post-deploy check verifying `/api/health/live`, `/api/health/ready`, `/api/movies?page=0&size=12`, auth guards (`/api/auth/me` and `/api/theatres/my` return `401` unauthenticated), and security headers (`X-Request-Id`, `X-Content-Type-Options: nosniff`, `X-Frame-Options: SAMEORIGIN`).
- Verified `.github/workflows/cinepass-ci.yml` executes `mvn -B clean test` (automatically picks up `SecurityPhase3Tests`, `ScalePhase4Tests`, and `ReliabilityPhase5Tests`) plus frontend `npm test`, `npm run lint`, and `npm run build`.

---

## 2. Verification Results

### Executed in This Container (Verified)
- **`compile_applet`**: Passed.
- **`lint_applet`**: Passed.
- **Vitest**: 3 files passed, **13/13 tests passed** (`ErrorBoundary.test.jsx`, `api.test.js`, `Layout.test.jsx`).
- **Live smoke check (`node scripts/smoke-check.mjs` against `http://localhost:3000`)**:
  - `PASS | liveness probe              | HTTP 200 | 102.35 ms`
  - `PASS | readiness probe             | HTTP 200 | 4.38 ms`
  - `PASS | paginated catalogue         | HTTP 200 | 7.43 ms`
  - `PASS | auth guard /api/auth/me     | HTTP 401 | 29.97 ms`
  - `PASS | auth guard /api/theatres/my | HTTP 401 | 2.74 ms`
- **Static check**: Confirmed zero Jackson 2 imports in new/modified Java files.

### Not Executed in This Container
- **Java 21 / Maven / MySQL / Redis** are not installed here, so the Spring Boot updates and **`backend/src/test/java/com/srh/cinepass/ReliabilityPhase5Tests.java`** must be run in CI or locally:
  ```bash
  cd backend
  ./mvnw test -Dtest=ReliabilityPhase5Tests,ScalePhase4Tests,SecurityPhase3Tests,Phase30HRateLimitTests
  ```

---

## 3. Operational Runbook (SLO, Rollback & Recovery)

### Recommended Alerts & SLOs
- **Availability:** `/api/health/ready` returns `200` >= 99.9% of checks.
- **Latency:** Browse API p95 < 250 ms; checkout/booking API p95 < 600 ms.
- **Errors:** 5xx rate < 0.5% over any 5-minute window.
- **Resilience:** Alert if any `circuits.*` stays `OPEN` > 2 minutes or `jobs.deadLetterSize` grows above `0`.
- **Database:** Alert when Hikari pool pending connections > 5 or query timeout errors occur.

### Deployment & Rollback Checklist
1. Before deploying a release, ensure CI (`cinepass-ci.yml`) is green and schema verification pre-deploy script passes (`render.yaml`).
2. After deploy, run:
   ```bash
   BASE_URL=https://your-backend.onrender.com node scripts/smoke-check.mjs
   ```
3. If readiness fails or 5xx spikes: roll back the Render service to the previous healthy commit immediately. Because all migrations across this upgrade are backward-compatible (no schema changes were made in Phases 1–5), rollbacks require no destructive database reversal.

### Backups & Disaster Recovery
- Enable automated daily snapshots + point-in-time recovery (PITR) on your managed MySQL/TiDB host.
- Practice a quarterly restore drill into a temporary staging database and verify `bash backend/scripts/verify-deployment-schema.sh` plus `node scripts/smoke-check.mjs`.
- Note: Redis is used strictly as an acceleration cache and shared rate-limit store; losing Redis does not lose bookings, tickets, payments, or user accounts (the app degrades safely to local Caffeine).

### Dead-Letter Job Recovery
- Monitor `jobs.deadLetterSize` on `/api/health/ready`.
- Once the root cause (e.g., transient provider outage) resolves, inspect `BackgroundJobQueue.getDeadLetters()` and invoke `replayDeadLetter(jobId)` (or swap to Redis Streams / RabbitMQ / SQS before multi-instance durable replay is needed).
