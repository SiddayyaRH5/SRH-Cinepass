# SRH CinePass — Production Upgrade & Audit Report

## 1. Root Cause Fix: `TypeError: Failed to fetch`
- **Cause:** `VITE_API_BASE_URL` was baked into the compiled bundle as the placeholder `https://YOUR-RENDER-SERVICE.onrender.com`, causing every browser request from the preview app to fail network resolution.
- **Fix (`client/src/lib/api.js`):** Added `resolveApiBase()` to sanitize placeholder/unreachable base URLs (`your-render-service`, `example.com`, `placeholder`, `http://localhost:8080`, `http://127.0.0.1:8080`) and route them to same-origin `/api/*`. Added `AbortController` timeout forwarding (`timeoutMs = 15000`) while honoring caller-supplied `AbortSignal`.
- **Verification:** Rebuilt `client/dist`, verified `resolveApiBase` in `client/dist/assets/index-J9KtQ34F.js`, and added regression tests in `client/src/test/api.test.js`.

## 2. Implemented & Verified Changes (Node.js / React / Express)
| Area | File(s) | Change |
| --- | --- | --- |
| API client & resilience | `client/src/lib/api.js` | `resolveApiBase()` placeholder sanitization, `AbortController` 15s timeout, external `AbortSignal` propagation |
| Search debounce | `client/src/hooks/useDebouncedValue.js`, `client/src/pages/Movies.jsx`, `client/src/pages/Trailers.jsx` | 350ms debounce on Movies (including URL query sync) and 300ms debounce on Trailers |
| Skeleton loading & CLS | `client/src/components/MovieCardSkeleton.jsx`, `client/src/pages/Movies.jsx` | Replaced spinner with layout-stable `MovieGridSkeleton` matching 2:3 card aspect ratio |
| Image & render perf | `client/src/components/MovieCard.jsx` | Explicit `width={300}` / `height={450}`, graceful `onError` poster fallback, `React.memo` |
| Bundle splitting | `client/vite.config.js` | `manualChunks` separating `react-vendor` (257 KB), `query-vendor` (39 KB), `icons-vendor` (28 KB); entry chunk `index-*.js` is 99 KB |
| Server security & headers | `server.mjs` | Disabled `x-powered-by`; added `X-Content-Type-Options: nosniff`, `X-Frame-Options: SAMEORIGIN`, `Referrer-Policy`, `Permissions-Policy`, `X-Request-Id` correlation IDs |
| Logging & reliability | `server.mjs` | Structured JSON request logging (no bodies, tokens, OTPs, or secrets), consistent error handler without stack traces, graceful `SIGTERM`/`SIGINT` shutdown |
| Rate limiting & caching | `server.mjs` | Instance-local sliding-window limiter on `/api/auth` (30/min) and `/api/ai` (25/min); `Cache-Control: public, max-age=180, stale-while-revalidate=60` on public catalogue GETs (`/api/movies`, `/api/locations`, `/api/theatres`, `/api/showcase/featured`); `no-store` on `/api/theatres/my`, live seats, bookings, auth, tickets, rewards, notifications; immutable caching on hashed `/assets/*` |
| Health probes | `server.mjs` | Added `/api/health/live` and `/api/health/ready` |
| Unit tests | `client/src/test/api.test.js` | Added `resolveApiBase` and `AbortSignal` assertions |

### Test & Verification Results (Executed)
- `npm run build` (`compile_applet`): **Succeeded**
- `npm run lint` (`lint_applet`): **Succeeded** (0 errors)
- `npm --prefix client test -- src/test/api.test.js src/test/Movies.test.jsx src/test/Trailers.test.jsx src/test/queryClient.test.js`: **4 files / 22 tests passed**
- Live HTTP checks on `http://127.0.0.1:3000`:
  - `GET /api/health/ready` -> `200 OK`, `Cache-Control: no-store`, `X-Request-Id`, security headers present
  - `GET /api/movies` -> `200 OK`, `Cache-Control: public, max-age=180, stale-while-revalidate=60`
  - `GET /api/shows/1/seats` -> `200 OK`, `Cache-Control: no-store`

## 3. Spring Boot Backend Audit Findings (Read-Only — Java/Maven Not Installed in Runtime)
Java 21 and Maven are not installed in this container, and Redis/TiDB/Razorpay are not provisioned here, so backend Java changes were **not** applied or falsely marked as tested.

Key verified findings from inspecting `backend/`:
1. **Password hashing (`PasswordConfig.java`):** Currently uses `BCryptPasswordEncoder` only. To adopt Argon2id with backward compatibility, switch to `DelegatingPasswordEncoder` defaulting to `argon2@SpringSecurity_v5_8` while keeping `bcrypt` for legacy hashes and rehashing on successful login.
2. **Caching (`CacheConfig.java`, `pom.xml`):** Currently uses Caffeine only (`movies`, `movie-details`, `theatres`, `showtimes`). `spring-boot-starter-data-redis` is not yet in `pom.xml`. Keep `spring.cache.type` switchable so only one provider is active per environment, and never cache live seat availability, bookings, or payment states.
3. **CORS & Auth (`SecurityConfig.java`, `JwtService.java`):** Strong fail-closed authorization (`anyRequest().denyAll()`), RBAC for `ADMIN` / `STAFF` / authenticated users, and JWT `tv` token-versioning already exist. `SecurityConfig` still uses `csrf.disable()` (acceptable for stateless Bearer JWT auth; re-evaluate if migrating to cookie auth) and `setAllowedHeaders(List.of("*"))` (recommended to narrow to explicit headers in production).
4. **Booking & Payment Concurrency (`BookingService.java`, `RazorpayWebhookController.java`):** Good foundation already present — duplicate-seat rejection, deterministic sorted `findByIdForUpdate` pessimistic seat locking, movie/show availability guards, 64 KB webhook body cap, HMAC verification, and generic error messages avoiding secret leakage.
5. **Observability & Scale (`application.properties`):** Graceful shutdown (`server.shutdown=graceful`, 20s timeout), DB connect/socket timeouts, and external API timeouts are already configured. Remaining production upgrades: structured JSON logging (Logback encoder), OpenTelemetry exporter/Micrometer Prometheus metrics, distributed Redis rate limiting (replacing instance-local `ActionRateLimiter`), and background queue/DLQ processing for Brevo emails and notifications.

## 4. Environment Variables Required for Full Production Deployment
Frontend (Vercel): `VITE_API_BASE_URL`, `VITE_CURRENCY`, `VITE_GOOGLE_CLIENT_ID`
Backend (Render): `APP_ENV`, `DB_URL`, `DB_USERNAME`, `DB_PASSWORD`, `FRONTEND_URL`, `JWT_SECRET`, `OTP_ENABLED`, `OTP_HASH_SECRET`, `MAIL_PROVIDER`, `BREVO_API_KEY`, `MAIL_FROM_EMAIL`, `MAIL_FROM_NAME`, `RAZORPAY_KEY_ID`, `RAZORPAY_KEY_SECRET`, `RAZORPAY_WEBHOOK_SECRET`, `TMDB_ACCESS_TOKEN`, `TMDB_SYNC_KEY`, `GEMINI_API_KEY`, `GEMINI_MODEL`, `GOOGLE_CLIENT_ID` (plus `REDIS_URL` once Redis is added).

## 5. Outstanding Items Requiring External Infrastructure
- Run `./mvnw test` (including MySQL Testcontainers concurrency/payment/schema suites) in CI or a Java 21 environment.
- Provision Redis (for shared caching + distributed rate limiting) and verify TiDB backup/restore drills.
- Do not modify production DB migrations or environment variables without explicit operator approval.
