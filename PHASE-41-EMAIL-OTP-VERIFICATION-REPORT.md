# PHASE-41 - EMAIL OTP VERIFICATION (PHASE 2) IMPLEMENTATION REPORT

**Date:** 2026-12-08
**Repository:** `SRH-Cinepass`
**Branch:** `main`
**HEAD:** `498997e` (`fix(client): clear stale session on authenticated 401`)
**Overall status:** **PASS WITH ENVIRONMENTAL LIMITATIONS**

The backend now requires an emailed one-time code for new registration and for forgotten-password recovery. Normal email/password login continues to work without any OTP step. The complete backend test suite, production build, migration/schema shell tests and whitespace checks passed locally.

No commit, push, deployment, production migration, production environment change or production database connection was performed. Migration `018` remains unapplied.

Two items could not be exercised in this environment:

1. Live SMTP delivery through Brevo or another provider, because credentials are unavailable. Tests use a mocked mail sender and a fail-closed disabled sender.
2. Execution of migration `018` against a disposable MySQL 8.4 server, because no approved disposable MySQL instance is available. The migration is covered by static tests and the repository's fake-MySQL reconciliation harness, not by a real MySQL run.

---

## 1. Scope and constraints

Implemented:

- Email OTP verification for public registration.
- Email OTP verification for forgotten-password recovery.
- MySQL-backed challenge storage and server-side policy enforcement.
- JWT session invalidation after a password reset.
- Backend tests with mocked email delivery.
- Additive migration `018`, migration inventory updates and deployment-gate updates.
- Documentation and `.env.example` updates.

Deliberately not changed:

- No React/frontend route or UI implementation was added. The existing client work in the working tree is the earlier retention-backfill work and was preserved unchanged.
- No SRH CodeVerse or other repository was touched.
- Normal login, roles, sessions, payments, bookings, tickets, QR, theatre and admin APIs were left intact.
- No production database, Render environment variable or deployed service was modified.
- No migration was applied, including `018`.
- No earlier migration was rewritten.
- No commit or push was made.

The prior uncommitted retention-backfill work and untracked `PHASE-*` files remain present.

---

## 2. API changes

All routes are public and are explicitly permitted in `SecurityConfig`.

| Method | Route | Behaviour |
|---|---|---|
| `POST` | `/api/auth/signup` | Validates the signup, stores a pending registration as hashes, sends a six-digit code and returns a `challengeId`. No user row and no JWT are created. |
| `POST` | `/api/auth/signup/verify` | Verifies the emailed code, creates the user and returns the normal 24-hour JWT session. |
| `POST` | `/api/auth/signup/resend` | Sends a replacement registration code when a pending registration exists. The response is deliberately generic. |
| `POST` | `/api/auth/password-reset/request` | Sends a reset code for an existing account. The response is always the same generic message, including for unknown addresses and delivery failures. |
| `POST` | `/api/auth/password-reset/verify` | Verifies the code, replaces the password and invalidates every previously issued JWT. No replacement session is returned. |

Normal login remains at `POST /api/auth/login` and is unchanged apart from issuing a token that now carries the user's session version.

### Registration response

`/api/auth/signup` now returns OTP metadata instead of a user/session object:

```json
{
  "message": "Verification code sent",
  "email": "user@example.com",
  "challengeId": "uuid",
  "expiresInSeconds": 300,
  "resendAfterSeconds": 60
}
```

This is an intentional breaking change to the old signup response. The existing frontend signup screen must be updated in a separately approved frontend phase to collect and submit the OTP. No frontend change was made here.

### Generic forgot-password response

```text
If an account exists for that email, a verification code has been sent.
```

Unknown addresses, known addresses, an active resend cooldown and email-delivery failure all return HTTP `200` with this same message. Account existence is not exposed.

---

## 3. Registration flow

1. `POST /api/auth/signup` validates name, email and password.
2. The email is trimmed and lower-cased with `Locale.ROOT`.
3. An existing account is rejected before any challenge is written.
4. The requested role is normalised to exactly `USER` or `THEATRE_OWNER`. `ADMIN` and every other value become `USER`.
5. The password is BCrypt-hashed immediately. The plaintext password is never written to the database.
6. Inside a transaction, a single `email_otp_challenges` row for the email is locked and updated:
   - cooldown and five-per-hour quota are checked;
   - a new six-digit code is generated;
   - only an HMAC digest of the code is stored;
   - the pending name, role and BCrypt password hash are stored on the challenge.
7. The plaintext code is passed to SMTP only after the transaction commits.
8. If SMTP delivery fails, the challenge is marked `SEND_FAILED`, the user still does not exist, and the API returns `503`.
9. `POST /api/auth/signup/verify` locks the same row and checks purpose, status, expiry, attempts and digest.
10. A successful verification creates the user, consumes the challenge and then issues a JWT.

A successful registration code cannot be reused. A resend replaces the stored digest, so the previous code stops working immediately.

---

## 4. Forgot-password flow

1. `POST /api/auth/password-reset/request` normalises the email.
2. Unknown addresses return the generic response without creating a challenge and without sending mail.
3. Known addresses share the same row and the same five-sends-per-email-per-hour quota as registration.
4. The reset code is stored only as an HMAC digest.
5. `POST /api/auth/password-reset/verify` locks the row, enforces purpose, status, expiry and attempts, then:
   - BCrypt-hashes the new password;
   - increments `users.token_version`;
   - consumes the challenge.
6. All of the above happens in one database transaction.
7. The response tells the user to sign in again. No JWT is returned.

A password reset therefore invalidates every JWT issued before the reset, including tokens created before the `tv` claim existed.

---

## 5. OTP policy enforcement

| Policy | Implementation | Verified by |
|---|---|---|
| Six digits | `SecureRandom.nextInt(1_000_000)` formatted `%06d` | OTP test regex |
| Five-minute expiry | `expires_at` checked server-side under a row lock | Expiry test |
| Five attempts | Attempt counter persisted; fifth wrong code sets `LOCKED` | Registration and reset lock tests |
| 60-second resend cooldown | `last_sent_at + 60 seconds` checked inside the transaction | Cooldown test |
| Five sends per email per hour | One row per email with fixed one-hour window and shared quota | Shared quota test |
| Single use | Pessimistic `FOR UPDATE`, status `CONSUMED` inside the same transaction | Registration/reset tests |
| Code storage | HMAC-SHA-256 digest, 64 hexadecimal characters, keyed by `OTP_HASH_SECRET` or `JWT_SECRET` | Hash assertions |
| Password storage | BCrypt hash only | BCrypt assertions |
| Constant-time digest comparison | `MessageDigest.isEqual` | Code inspection |
| No account enumeration on reset | Generic response for every outcome | Known/unknown/delivery-failure tests |

The challenge digest is bound to the challenge ID, email, purpose and code. It cannot be replayed against another challenge or the other flow.

The in-process `ActionRateLimiter` is used as an additional endpoint-level limit. The database-enforced per-email cooldown, send count and attempt count remain authoritative. As with the existing login limiter, it is instance-local.

---

## 6. Database migration `018`

New file:

`backend/database/migrations/018_email_otp_verification.sql`

Changes:

- Guarded additive column:

```sql
ALTER TABLE users ADD COLUMN token_version BIGINT NOT NULL DEFAULT 0
```

Existing users receive `0`. The `ALTER` runs only when `INFORMATION_SCHEMA` says the column is absent.

- New table `email_otp_challenges`:

| Column | Purpose |
|---|---|
| `id` | Primary key |
| `challenge_id` | UUID returned to the client; unique |
| `email` | Normalised email; unique, so quota cannot be doubled by using two purposes |
| `purpose` | `REGISTRATION` or `PASSWORD_RESET` |
| `otp_hash` | HMAC-SHA-256 digest only |
| `status` | `ACTIVE`, `CONSUMED`, `LOCKED`, `EXPIRED`, `SEND_FAILED` |
| `attempts` | Wrong-code count |
| `registration_name`, `registration_role`, `registration_password_hash` | Pending registration material; password is already BCrypt |
| `expires_at` | Five-minute expiry |
| `created_at`, `last_sent_at`, `window_started_at` | Lifecycle and quota window |
| `send_count` | Sends used in the current hour |
| `consumed_at` | Consumption timestamp |

Indexes/constraints:

- Primary key `(id)`
- Unique `uk_email_otp_challenge_id (challenge_id)`
- Unique `uk_email_otp_email (email)`
- Index `idx_email_otp_expires (expires_at)`

The migration is additive and idempotent. It contains no `DROP`, `DELETE`, `TRUNCATE` or `FOREIGN_KEY_CHECKS` change.

Migration `018` has **not** been applied to any database.

---

## 7. JWT invalidation

- New JWTs contain the claim `tv` with the user's current `token_version`.
- `JwtAuthenticationFilter` loads the user and calls `isTokenValid(token, email, user.getTokenVersion())`.
- A token whose `tv` does not match the current user version is rejected.
- A token with no `tv` claim is treated as version `0`.
- Existing sessions therefore remain valid after the additive migration until that user performs a password reset.
- A reset increments the version, invalidating all older tokens. The next login issues a token with the new version.

---

## 8. Email delivery configuration

Added `spring-boot-starter-mail` and a small delivery seam:

- `OtpMailSender`
- `SmtpOtpMailSender` (default, uses `JavaMailSender`)
- `DisabledOtpMailSender` (active when `app.otp.mail.enabled=false`; fails closed)
- `OtpMailMessage` (excludes the code from `toString()`)

Configuration is environment-driven:

```text
MAIL_HOST
MAIL_PORT
MAIL_USERNAME
MAIL_PASSWORD
MAIL_FROM
OTP_HASH_SECRET
OTP_MAIL_ENABLED
OTP_EXPIRY_SECONDS
OTP_RESEND_COOLDOWN_SECONDS
OTP_SENDS_PER_HOUR
OTP_MAX_ATTEMPTS
```

SMTP authentication, STARTTLS and bounded connect/read/write timeouts are configured in `application.properties`. Brevo's free SMTP relay (`smtp-relay.brevo.com`, port `587`) is documented as the preferred provider. No credentials are hard-coded or logged.

`backend/.env.example` existed and was updated with placeholders and comments. `render.yaml` now declares the backend-only SMTP/OTP variables. `README.md` documents the setup.

Test configuration sets `app.otp.mail.enabled=false` and supplies a test-only hash secret. OTP tests replace `OtpMailSender` with a Mockito mock, so no test can open SMTP or deliver a real email.

---

## 9. Main files

### Added runtime files

- `backend/src/main/java/com/srh/cinepass/controller/AuthOtpController.java`
- `backend/src/main/java/com/srh/cinepass/service/EmailOtpService.java`
- `backend/src/main/java/com/srh/cinepass/service/OtpHashService.java`
- `backend/src/main/java/com/srh/cinepass/service/OtpMailSender.java`
- `backend/src/main/java/com/srh/cinepass/service/OtpMailMessage.java`
- `backend/src/main/java/com/srh/cinepass/service/SmtpOtpMailSender.java`
- `backend/src/main/java/com/srh/cinepass/service/DisabledOtpMailSender.java`
- `backend/src/main/java/com/srh/cinepass/service/RegistrationDraft.java`
- `backend/src/main/java/com/srh/cinepass/entity/EmailOtpChallenge.java`
- `backend/src/main/java/com/srh/cinepass/entity/OtpPurpose.java`
- `backend/src/main/java/com/srh/cinepass/entity/OtpChallengeStatus.java`
- `backend/src/main/java/com/srh/cinepass/repository/EmailOtpChallengeRepository.java`
- `backend/src/main/java/com/srh/cinepass/exception/OtpException.java`
- Five DTOs under `backend/src/main/java/com/srh/cinepass/dto/`
- `backend/database/migrations/018_email_otp_verification.sql`
- `backend/src/test/java/com/srh/cinepass/EmailOtpAuthTests.java`

### Modified for Phase 2

- `AuthService`, `AuthController`, `JwtService`, `JwtAuthenticationFilter`, `SecurityConfig`, `User`
- `pom.xml`
- `application.properties`, test `application.properties`
- `.env.example`, `README.md`, `render.yaml`
- Migration manifest, baseline/verification scripts, migration workflow comments and shell tests
- `Phase30FMigrationInventoryTests`, `Phase33AInfrastructureTests`, `TicketTestSupport`
- Production migration documentation

In total, Phase 2 adds 20 previously untracked files and modifies 26 tracked files. The other changed tracked files and untracked reports/logs belong to earlier retention work and were preserved.

---

## 10. Tests and verification actually executed

### Targeted OTP verification

Command:

```text
mvn -Dtest=EmailOtpAuthTests test
```

Result:

```text
Tests run: 17, Failures: 0, Errors: 0, Skipped: 0
BUILD SUCCESS
```

Coverage includes:

- no user exists before verification;
- only hashes are stored;
- six-digit delivery through the mock;
- `USER` and `THEATRE_OWNER` registration;
- `ADMIN` self-assignment rejected and downgraded to `USER`;
- five wrong attempts lock registration;
- expiry rejection;
- resend cooldown and shared five-per-hour quota;
- resend invalidates the old code;
- verification works after the original challenge ID is lost;
- mismatched challenge ID is rejected;
- unknown forgot-password address is generic and sends nothing;
- known forgot-password address is generic and sends a code;
- delivery failure remains generic and does not change the password;
- successful reset invalidates old JWTs and allows new login;
- five wrong reset codes lock the challenge without changing the password;
- normal login never sends email;
- existing-account signup sends nothing;
- unknown challenge/reset/resend attempts remain harmless.

### Complete backend suite

Command (Git Bash path supplied for the Windows runtime test):

```text
mvn clean test
```

Result:

```text
Tests run: 386, Failures: 0, Errors: 0, Skipped: 7
BUILD SUCCESS
```

The seven skipped tests are the pre-existing environment-dependent `MySqlInnoDbTransactionTests`.

Migration-related classes in that run:

```text
EmailOtpAuthTests                       17 passed
Phase30FMigrationInventoryTests          4 passed
Phase33AInfrastructureTests              5 passed
Phase33AMigrationRunnerRuntimeTests      4 passed
```

### Production build

Command:

```text
mvn clean package -DskipTests
```

Result:

```text
BUILD SUCCESS
Building jar: backend/target/cinepass-0.0.1-SNAPSHOT.jar
```

### Shell migration and schema tests

Run with Git Bash on Windows:

```text
backend/scripts/tests/test-schema-reconciliation.sh
backend/scripts/tests/test-workflow-dispatch.sh
backend/scripts/tests/test-production-db-checks.sh
```

Results:

```text
133 passed, 0 failed   (schema reconciliation)
 72 passed, 0 failed   (workflow dispatch)
 88 passed, 0 failed   (production DB checks)
```

These tests use simulated MySQL clients and repository fixtures. They do not connect to production and do not execute production DDL.

### Diff and whitespace checks

`git diff --check` exited `0`. Git emitted only LF-to-CRLF normalization warnings on Windows. A separate check found no trailing whitespace in the new Phase 2 files.

One non-blocking Java deprecation warning is emitted while compiling the test source. It did not affect compilation or test results.

### Not run

- Frontend tests were not run because Phase 2 made no frontend changes.
- No live SMTP test was run.
- Migration `018` was not executed against real MySQL.
- No production read-only query was run.

---

## 11. Deployment prerequisites (not performed)

Before this backend can be deployed for real registration/reset use:

1. Review and approve the complete working-tree diff.
2. Apply migration `018` through the approved protected migration workflow. The pre-deploy gate now requires all 19 checksum-correct migration rows, so the backend deploy will block until `018` is applied.
3. Configure `MAIL_HOST`, `MAIL_PORT`, `MAIL_USERNAME`, `MAIL_PASSWORD`, `MAIL_FROM` and preferably a dedicated `OTP_HASH_SECRET` in Render. Use Brevo's verified sender and SMTP login.
4. Keep `OTP_MAIL_ENABLED` unset or `true` outside tests.
5. Deploy the backend only after the database migration succeeds.
6. Update the frontend signup and reset screens in a separately approved frontend phase.
7. Smoke-test with a controlled mailbox: registration, resend, expiry, lockout, reset and old-token rejection.

None of these steps was executed.

---

## 12. Limitations and operational notes

- **Live SMTP is unverified.** Brevo credentials were unavailable. The code path, configuration binding and failure handling are tested with a mock, but actual deliverability and sender verification must be confirmed in staging.
- **Migration `018` is unexecuted on MySQL.** The SQL is additive, guarded, represented in the object manifest, and covered by migration inventory and fake-MySQL tests. A real MySQL 8.4 application should be performed through the protected workflow before deployment.
- **Registration depends on email delivery.** If SMTP is unconfigured or unavailable, new registration returns `503`; existing login remains unaffected.
- **Deployment gate is intentionally stricter.** Updating the gate from 18 to 19 migrations means a deploy is blocked until `018` is applied.
- **Old frontend signup is incompatible by design.** It will receive a challenge response and no token until the frontend Phase 2 work is approved.
- **No challenge cleanup job exists.** One row per email bounds growth by distinct addresses, but a future maintenance job could prune old consumed/expired rows.
- **Endpoint rate limiting is instance-local**, matching the existing application pattern. The database quota and attempt limits remain global per email.
- **Rollback:** the migration is additive. Rolling back the backend does not require dropping `token_version` or `email_otp_challenges`; leaving them in place is the safer course.

---

## 13. Completion checklist

| Requirement | Status |
|---|---|
| Backend-only registration OTP | PASS |
| Backend-only forgot-password OTP | PASS |
| No authenticated access before registration verification | PASS |
| Public roles limited to `USER` / `THEATRE_OWNER` | PASS |
| Six digits, five-minute expiry, five attempts, 60-second cooldown, five sends/hour | PASS |
| `SecureRandom` generation | PASS |
| Only cryptographic hashes stored | PASS |
| MySQL-backed storage and server-side enforcement | PASS in code/tests; MySQL execution not performed |
| Atomic single-use consumption | PASS |
| Generic forgot-password initiation | PASS |
| Configurable `MAIL_*`, Brevo preference, no hard-coded credentials | PASS |
| Additive checksummed migration convention | PASS statically; not applied |
| Backend tests with mocked email | PASS |
| Full backend suite | PASS: 386 tests |
| Production build | PASS |
| Full diff inspection and whitespace check | PASS |
| Detailed implementation report | PASS |
| No commit/push/deploy/production changes | CONFIRMED |
| Prior retention work preserved | CONFIRMED |
