# Phase 4: Scale Report — SRH CinePass (Target: 1 Million Registered Users)

**Date:** 2026-12-25  
**Scope:** Shared Redis rate limiting, Resilience4j circuit breakers on outbound calls, bounded async job queue with retries & dead-letter queue (DLQ), payment idempotency audit, horizontal scaling config, and real concurrency ramp load test.  
**Constraints respected:** No database schema changes, no paid services added, no files deleted, and backward compatibility preserved on all existing constructors.

---

## 1. Reference Capacity Assumptions

Since specific traffic figures were not provided when starting Phase 4, this design targets a typical **1 million registered user** ticketing platform profile (all thresholds are env-configurable so they can be tuned once actual traffic is known):
- **Active daily users (DAU):** ~50,000–100,000
- **Peak concurrent users (ticket-drop / Friday release):** 5,000–10,000
- **Target API throughput:** ~1,500 RPS browsing/catalogue reads (served mostly from L1 Caffeine + L2 Redis + CDN) and ~150 RPS checkout/booking bursts
- **Key SLOs:** Browse API p95 < 250 ms, error rate < 0.5%, zero duplicate charges or double-booked seats

---

## 2. Summary of Changes

### A. Stateless Servers & Shared Rate Limiting
- **Sessions:** Already stateless JWT (emitted both in `HttpOnly; Secure; SameSite=None; Partitioned` cookie and `Authorization: Bearer` header). No server-side HTTP session state or local filesystem upload dependency.
- **`backend/src/main/java/com/srh/cinepass/service/ActionRateLimiter.java`**:
  - Upgraded to use **shared Redis atomic Lua fixed-window counters** (`cinepass:rl:<bucket>:<identity>`) whenever `REDIS_ENABLED=true` and `app.rate-limit.redis-enabled=true`.
  - Automatically falls back to the local Caffeine window if Redis is disabled or temporarily unreachable, so login/signup/OTP stay available during a Redis outage.
  - Preserved all existing 4-arg, 5-arg, and 6-arg constructors.

### B. Horizontal Scaling & Readiness Configuration
- **`backend/src/main/java/com/srh/cinepass/controller/HealthController.java`**: Already exposes `/api/health/live` (liveness) and `/api/health/ready` (executes `SELECT 1`, returns `503` if DB is disconnected, reports non-fatal Redis status).
- **`render.yaml`**:
  - Uses `healthCheckPath: /api/health/ready` and pre-deploy schema verification.
  - Added optional environment variables for horizontal scaling cutover: `REDIS_ENABLED`, `REDIS_HOST`, `REDIS_PORT`, `REDIS_PASSWORD`, `REDIS_SSL_ENABLED`, `AUTH_COOKIE_SECURE`, `AUTH_COOKIE_SAMESITE`.
  - Keep `REDIS_ENABLED=true` before scaling Render instance count above `1` so both L2 cache invalidation and rate limits are shared across instances.

### C. Bounded Async Job Queue with Exponential Backoff & Dead-Letter Queue
- Added **`backend/src/main/java/com/srh/cinepass/jobs/`**:
  - `JobQueueProperties.java` — `@ConfigurationProperties("app.jobs")` (worker threads, queue capacity, max attempts, base/max backoff, max DLQ entries).
  - `AsyncJob.java` — immutable job record.
  - `DeadLetterEntry.java` — dead-letter record retaining error reason, attempt count, and timestamps.
  - `BackgroundJobQueue.java` — bounded `ThreadPoolExecutor` + scheduled exponential-backoff retries (`base * 2^(attempt-1)` capped at `maxBackoffMs`), bounded dead-letter queue on exhausted retries or queue saturation, `getDeadLetters()` inspection, `replayDeadLetter(id)` recovery, `stats()`, and graceful shutdown (`DisposableBean`).
- Note: Uses no external broker or DB migration today. For durable cross-instance job replay at full 1M-user scale, swap the backing transport to Redis Streams, RabbitMQ, or SQS behind the same `BackgroundJobQueue` API.

### D. Resilience4j Circuit Breakers on External Calls
- **`backend/pom.xml`**: Added `io.github.resilience4j:resilience4j-circuitbreaker:2.2.0`.
- **`backend/src/main/java/com/srh/cinepass/config/ResilienceConfig.java`**: Configures named circuit breakers (`razorpay`, `brevo`, `gemini`, `tmdb`) with count-based sliding windows, automatic open→half-open recovery, and caller-error exclusions (`IllegalArgumentException`, `IllegalStateException`).
- Wired optional `@Autowired(required = false)` circuit-breaker injection (preserving existing constructors) into:
  - `RazorpayService.java` (`orders.create`, `payments.fetch`)
  - `BrevoOtpMailSender.java` (`restTemplate.exchange`)
  - `GeminiAiProvider.java` (`httpClient.send`, tripping only on network errors and 5xx)
  - `TmdbService.java` (`getJson`)

### E. Payment Idempotency Database Constraint Audit (Read-Only)
Verified existing `UNIQUE` constraints in `backend/database/migrations/`:
- `bookings.razorpay_order_id` → **`UNIQUE KEY uk_bookings_razorpay_order`** (`000_core_schema.sql:134`)
- `razorpay_webhook_events.event_id` → **`UNIQUE KEY uk_razorpay_webhook_event_id`** (`002_payment_recovery_and_webhook_events.sql:89-90`)
- `booking_cancellations.idempotency_key` → **`UNIQUE KEY uk_cancellation_idempotency`** (`010_cancellations_and_refunds.sql:98`)
- `refunds.idempotency_key` → **`UNIQUE KEY uk_refund_idempotency`** (`010_cancellations_and_refunds.sql:125`)
- `refunds.razorpay_refund_id` → **`UNIQUE KEY uk_refund_provider_id`** (`010_cancellations_and_refunds.sql:126`)
- `shows (movie_id, theater_id, show_time)` → **`UNIQUE KEY uk_shows_movie_theatre_time`** (`000_core_schema.sql:87`)

**Schema gap noted (not modified without approval):** `bookings.razorpay_payment_id` does not yet have a `UNIQUE` index in `000_core_schema.sql`. Adding a nullable unique index (`UNIQUE KEY uk_bookings_razorpay_payment (razorpay_payment_id)`) in a future additive migration provides a second DB-level guard against attaching the same captured payment ID to two bookings.

---

## 3. Load Test Results (`load-tests/cinepass-load-test.mjs`)

Executed against the live preview server (`http://localhost:3000`, 2 s/stage, mixed reads across `/api/movies?page=0&size=12`, `/api/movies/1`, `/api/shows/1/seats`, and `/api/health/ready` with `Accept-Encoding: br, gzip`):

| Concurrency | Requests | Throughput (RPS) | p50 (ms) | p95 (ms) | p99 (ms) | Error % | 429s |
|---:|---:|---:|---:|---:|---:|---:|---:|
| 10 | 705 | **351.8** | 16.54 | 67.44 | 93.89 | 0% | 0 |
| 50 | 1,397 | **673.6** | 76.02 | 129.88 | 292.59 | 0% | 0 |
| 100 | 1,719 | **815.5** | 106.51 | 208.90 | 506.14 | 0% | 0 |
| 200 | 2,066 | **937.8** | 130.03 | 254.17 | **2,119.23** | 0% | 0 |

### Where This System Starts to Saturate
1. **Single-process tail-latency knee at ~200 concurrent clients:** Throughput grows +91% from 10→50 concurrency, +21% from 50→100, and only +15% from 100→200 while **p99 jumps 4.2× (506 ms → 2,119 ms)**.
2. **Primary CPU bottleneck in preview server:** Per-response dynamic Brotli compression inside `server.mjs` contends on the single Node.js event loop / libuv threadpool. In production, terminate Brotli/gzip at the CDN/edge proxy (Vercel / Cloudflare / Render) or cache compressed catalogue responses.
3. **Environment caveat:** These numbers measure the in-memory Node preview server, not Spring Boot + TiDB + Redis + Razorpay. Before a production ticket-drop, re-run against staging:
   ```bash
   BASE_URL=https://your-staging-api.example.com LEVELS=25,50,100,250 DURATION_SEC=15 node load-tests/cinepass-load-test.mjs
   ```

---

## 4. Verification Summary

### Executed in This Container
- `compile_applet`: Passed.
- `lint_applet`: Passed.
- `node --check load-tests/cinepass-load-test.mjs`: Passed.
- Live concurrency ramp load test (`http://localhost:3000`): Passed with 0% errors across 5,887 total requests.
- Static checks: Confirmed zero Jackson 2 imports across all new/modified Java files and read-only audit of SQL `UNIQUE` constraints.

### Not Executed in This Container
- **Java 21 / Maven / MySQL / Redis** are not installed here, so Spring Boot edits and the new unit test suite **`backend/src/test/java/com/srh/cinepass/ScalePhase4Tests.java`** (Redis Lua rate limiter + Caffeine fallback, Resilience4j open/fast-fail on Razorpay, and `BackgroundJobQueue` retry + DLQ + replay) must be executed in CI or local Java 21:
  ```bash
  cd backend
  ./mvnw test -Dtest=ScalePhase4Tests,SecurityPhase3Tests,Phase30HRateLimitTests
  ```
