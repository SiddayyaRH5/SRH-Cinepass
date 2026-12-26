# Phase 3: Security Report — SRH CinePass

**Date:** 2026-12-25  
**Scope:** Argon2id password hashing with BCrypt migration, server-side secret hygiene, access control & CSRF protection, `HttpOnly` session cookies, stricter OTP/auth rate limiting, CORS & security header hardening, and automated tests.  
**Constraints respected:** No database schema changes, no paid services added, no files deleted, and backward compatibility preserved for `Authorization: Bearer` clients and existing constructor signatures.

---

## 1. Summary of Changes

### A. Argon2id Password Hashing with Automatic BCrypt Migration (Spring Boot)
- **`backend/pom.xml`**: Added `org.bouncycastle:bcprov-jdk18on:1.78.1` (required by Spring Security's `Argon2PasswordEncoder`).
- **`backend/src/main/java/com/srh/cinepass/config/PasswordConfig.java`**: Replaced plain `BCryptPasswordEncoder` with `DelegatingPasswordEncoder` defaulting to `argon2id` (`Argon2PasswordEncoder.defaultsForSpringSecurity_v5_8()`), supporting `bcrypt`, and setting `BCryptPasswordEncoder` as the default matcher so existing unprefixed `$2a$` / `$2b$` hashes keep working without downtime.
- **`backend/src/main/java/com/srh/cinepass/service/AuthService.java`**: After verifying a user's password and active status in `login()`, calls `passwordEncoder.upgradeEncoding(user.getPassword())` and transparently rehashes and saves legacy BCrypt hashes to `{argon2id}...`.
- No database migration required: the existing `users.password` column (`VARCHAR(255)`) comfortably holds Argon2id encoded strings (~107 chars).

### B. HttpOnly, Secure, SameSite Session Cookies & Logout
- **`backend/src/main/java/com/srh/cinepass/filter/JwtAuthenticationFilter.java`**: Reads JWT from `Authorization: Bearer` first, falling back to the `cinepass_session` cookie. Rejects soft-deleted accounts (`user.getDeletedAt() == null`) and flags cookie-sourced authentication on the request (`AUTH_VIA_COOKIE_ATTR`) so CSRF checks run only on cookie-authenticated mutations.
- **`backend/src/main/java/com/srh/cinepass/controller/AuthController.java`**:
  - Emits `Set-Cookie: cinepass_session=<jwt>; Path=/; HttpOnly; Secure; SameSite=None; Partitioned; Max-Age=86400` on `POST /api/auth/login` (configurable via `AUTH_COOKIE_ENABLED`, `AUTH_COOKIE_SECURE`, `AUTH_COOKIE_SAMESITE`).
  - Added `POST /api/auth/logout` clearing the `cinepass_session` cookie (`Max-Age=0`).
  - Standardised failed login responses to `401` JSON `{"message": "Invalid email or password"}` so internal exception details are never leaked.
- **`backend/src/main/java/com/srh/cinepass/controller/AuthOtpController.java`** & **`SocialAuthController.java`**: Emit the same `HttpOnly` session cookie on successful `/api/auth/signup/verify` and `/api/auth/oauth/google`.
- **`backend/src/main/resources/application.properties`**: Added `app.auth.cookie.enabled`, `app.auth.cookie.secure`, `app.auth.cookie.same-site`, and `app.rate-limit.otp-per-minute`.
- **`server.mjs`**: Enabled `trust proxy`, emits `HttpOnly; Secure; SameSite=None; Partitioned` cookies on login, signup, signup verify, and Google OAuth, parses `cinepass_session` in `getAuthUser()`, added `POST /api/auth/logout` (deletes session token + clears cookie), and added an auth check to `GET /api/theatres/my` (now returns `401` when unauthenticated).
- **`client/src/lib/api.js`** & **`client/src/context/AuthContext.jsx`**: `apiFetch()` now sends `credentials: "include"` and `X-Requested-With: XMLHttpRequest`, and `logout()` sends a best-effort `POST /api/auth/logout` to revoke the session and clear the `HttpOnly` cookie server-side.

### C. CSRF Protection, Tightened CORS & Security Headers
- **`backend/src/main/java/com/srh/cinepass/config/SecurityConfig.java`**:
  - Permitted `POST /api/auth/logout`.
  - Replaced wildcard CORS `setAllowedHeaders(List.of("*"))` with an explicit allowlist: `Authorization`, `Content-Type`, `Accept`, `Origin`, `X-Requested-With`, `X-XSRF-TOKEN`, `X-Request-Id`, `Idempotency-Key`, `X-SYNC-KEY`.
  - Exposed `Authorization` and `X-Request-Id`.
  - Added HTTP security headers: `X-Content-Type-Options: nosniff`, `X-Frame-Options: SAMEORIGIN`, and `Referrer-Policy: strict-origin-when-cross-origin`.
  - Added `CookieCsrfOriginFilter` after `JwtAuthenticationFilter`: blocks cookie-authenticated state-changing requests (`POST`/`PUT`/`PATCH`/`DELETE`) with `403` unless either `Origin` matches the allowed origins / request host OR the custom `X-Requested-With` header is present (excluding server-to-server `/api/payments/razorpay/webhook` and `/api/tmdb/sync/**`).
- **`server.mjs`**: Mirrors the same `Origin` / `X-Requested-With` CSRF guard on cookie-authenticated `POST`/`PUT`/`PATCH`/`DELETE` `/api/*` requests.

### D. Stricter Rate Limiting on OTP & Recovery Endpoints
- **`backend/src/main/java/com/srh/cinepass/service/ActionRateLimiter.java`**: Added dedicated `otpLimit` (`app.rate-limit.otp-per-minute:5`) and `checkOtp(String identity)` while preserving existing 4-arg and 5-arg constructors.
- **`backend/src/main/java/com/srh/cinepass/controller/AuthOtpController.java`**: Switched `/signup/verify`, `/signup/resend`, `/password-reset/request`, and `/password-reset/verify` to `rateLimiter.checkOtp(...)`.
- **`server.mjs`**: Added tighter sliding-window buckets (`10 req/min`) on `/api/auth/signup` and `/api/auth/password-reset` alongside the existing `/api/auth` (`30 req/min`) and `/api/ai` (`25 req/min`) buckets.

### E. API Key & Query Safety Audit
- Verified `client/src/` references only public client config variables (`VITE_API_BASE_URL` and `VITE_GOOGLE_CLIENT_ID`). No backend secrets (JWT, TMDB, Brevo, Razorpay, Gemini, Redis, DB credentials) exist in frontend code or `VITE_` variables.
- Checked `backend/src/main/java` for string-concatenated native SQL queries: none found (all queries use Spring Data JPA / parameterised bindings).
- Note: Existing `localStorage` token storage is kept solely as a backward-compatible fallback during dual-mode cutover; see cutover notes below.

---

## 2. Verification Results

### Executed in This Container (Verified)
- **Production build (`compile_applet`)**: Passed.
- **ESLint (`lint_applet`)**: Passed.
- **Express preview syntax (`node --check server.mjs`)**: Passed.
- **Frontend unit tests (`vitest`)**: 4 files passed, **22/22 tests passed** (`api.test.js` including new `credentials: "include"` + `X-Requested-With` assertions, `AuthSocialButtons.test.jsx`, `Movies.test.jsx`, `Layout.test.jsx`).
- **Static checks**: Confirmed only `VITE_API_BASE_URL` and `VITE_GOOGLE_CLIENT_ID` appear in `client/src/`, zero Jackson 2 imports in modified Java files, zero concatenated native SQL queries.
- **Live preview server security checks (`http://localhost:3000`)**:
  1. `POST /api/auth/login` → `200`, `Set-Cookie: cinepass_session=<redacted>; Path=/; HttpOnly; Secure; SameSite=None; Partitioned; Max-Age=86400`.
  2. Unauthenticated `GET /api/theatres/my` → `401`.
  3. Cookie-authenticated `GET /api/auth/me` → `200`.
  4. Cookie-authenticated `GET /api/theatres/my` → `200`.
  5. Cookie-authenticated `POST /api/auth/logout` with no `Origin` or `X-Requested-With` → `403 {"message":"CSRF verification failed"}`.
  6. Cookie-authenticated `POST /api/auth/logout` with foreign `Origin: https://evil.example` and no `X-Requested-With` → `403 {"message":"CSRF verification failed"}`.
  7. Cookie-authenticated `POST /api/auth/logout` with `X-Requested-With: XMLHttpRequest` → `200`, clears cookie (`Max-Age=0`).
  8. Reusing the revoked cookie on `GET /api/auth/me` → `401`.
  9. Calling `POST /api/auth/password-reset/request` 12 times → `200` ×10, then **`429` ×2**.

### Not Executed in This Container
- **Java 21 / Maven / MySQL / Redis** are not installed in this container, so the Spring Boot changes and new unit tests were **not compiled or executed here**.
- Added **`backend/src/test/java/com/srh/cinepass/SecurityPhase3Tests.java`** covering:
  - Argon2id encoding & legacy unprefixed BCrypt verification + `upgradeEncoding()`.
  - Transparent rehash from BCrypt → `{argon2id}` during `AuthService.login()`.
  - `HttpOnly`, `Secure`, `SameSite=None`, `Partitioned`, and `Max-Age=0` cookie attributes.
  - Dedicated OTP rate-limiter enforcement isolated from login buckets.
  - `CookieCsrfOriginFilter` blocking missing origin/header (`403`) and allowing trusted `Origin` or `X-Requested-With`.

---

## 3. How to Verify in CI / Local Java 21

```bash
cd backend
./mvnw test -Dtest=SecurityPhase3Tests,Phase30HRateLimitTests
```

For local plain-HTTP Spring Boot development (`http://localhost:8080`), set:
```env
AUTH_COOKIE_SECURE=false
AUTH_COOKIE_SAMESITE=Lax
```
In HTTPS production (Render + Vercel), keep the defaults (`AUTH_COOKIE_SECURE=true`, `AUTH_COOKIE_SAMESITE=None`).

---

## 4. Follow-Up Cutover Notes (Before/During Phase 4)
1. **Complete removal of `localStorage` tokens**: Once cookie auth is verified across your deployed Vercel and Render origins (ideally on the same parent domain, e.g., `app.example.com` and `api.example.com`), remove the JWT body/storage fallback so tokens live solely in `HttpOnly` cookies.
2. **Distributed rate limiting**: `ActionRateLimiter` is currently instance-local Caffeine. Moving rate-limit counters to Redis (planned in **Phase 4: Scale**) makes limits consistent across multiple backend instances.
3. **Note on existing `.backup` files**: `Login.backup.jsx` and `Login.jsx.backup` still exist in `client/src/pages/` (only referencing `VITE_API_BASE_URL`). They were left untouched per the no-deletion rule.
