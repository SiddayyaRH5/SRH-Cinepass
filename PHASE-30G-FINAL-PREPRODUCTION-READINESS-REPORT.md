# PHASE-30G — FINAL PRE-PRODUCTION READINESS REPORT

## 1. Executive summary

**Recommendation: CONDITIONAL GO.**

All release-critical **application** defects identified across Phases 30–30F are resolved in the working tree: cancellation/refund concurrency, provider idempotency and recovery, terminal refund states, seat-aware admission, reward/coupon accounting, migration-only bootstrap and Hibernate validation mode. Full local regression suites pass (backend **317 tests**, frontend **130 tests**, lint and build PASS).

The release is **not** a full GO because several release-critical checks require production-equivalent infrastructure that cannot be accessed in this local-only phase:

- MySQL 8.4 migration execution and Hibernate `validate` startup: **BLOCKED**.
- Live/test-mode Razorpay provider idempotency and webhook verification: **BLOCKED**.
- Production Render/Vercel environment verification: **BLOCKED** (no secrets accessed).
- Genuine tablet/mobile viewport browser testing: **NOT TESTED** (browser tooling has no resize operation).

Two defects were fixed during this audit: the light-theme Home hero contrast issue, and the readiness probe returning HTTP 200 when the database is disconnected.

---

## 2. Initial Git state

| Item | Value |
|---|---|
| Branch | `main` |
| HEAD | `de483c3aad996917a229faa28f4e6f0146cfd44e` |
| Working tree | 93 entries (36 modified tracked + 57 untracked) |
| Staged | 0 |
| Diff | `36 files changed, 1401 insertions(+), 189 deletions(-)` |
| Existing work | All Phase 30–30F changes preserved |

Reports on disk: Phase 30D, 30E and 30F. Earlier phase reports were available only in conversation; source was treated as ground truth.

---

## 3. Phase 30–30F report review

Reviewed the three on-disk reports and verified their claims against source. Key inherited outcomes:

| Phase | Verified outcome |
|---|---|
| 30 | Theme system, cancellation/refund baseline, migrations 010 |
| 30A | Audit only — identified critical defects; not code |
| 30B | Cancellation locking, stable allocation key, `X-Refund-Idempotency` HTTP adapter, state guards, CORS fix, admin DTO |
| 30C | Seat-aware admission, unique admission records, late-payment resurrection guard |
| 30D | Cumulative reward accounting, coupon restoration fixes, cache invalidation |
| 30E | Database audit; MySQL 8.4 runtime BLOCKED; migration 013 |
| 30F | Core baseline migration 000, reward redemption uniqueness migration 014, Hibernate `validate` default |

---

## 4. Database and migration assessment

**Status: PASS (static / H2) — BLOCKED (MySQL 8.4 runtime).**

- Complete chain 000→014 present and ordered; migration inventory test passes.
- 000 creates all nine previously Hibernate-only tables (`users`, `bookings`, `movie`, `shows`, `theatres`, `locations`, `seats`, `booking_seats`, `theatre_verifications`).
- All `CREATE TABLE` use `IF NOT EXISTS`; all `ALTER`s guarded by `INFORMATION_SCHEMA`; no `DROP`/`TRUNCATE`/`DELETE` in any migration (static test).
- Critical unique keys verified statically: webhook event IDs, cancellation idempotency, refund allocation key, provider refund ID, admission key/request/seat, reward ledger idempotency, coupon code, reward redemption idempotency, and conditional `uk_reward_redemptions_booking`.
- `reward_redemptions.booking_id` uniqueness: application guard PASS (H2); DB constraint added **conditionally** by 014 with duplicate preflight — BLOCKED for existing installations until that preflight is run against real data.
- Hibernate `ddl-auto` now defaults to `validate`; tests override with `create-drop`.
- No table, index or constraint is still expected to be created implicitly by Hibernate in production (static).
- **No migration was executed anywhere.** MySQL 8.4 environment: Docker daemon unavailable; local MySQL binary 26.7.0, not 8.4, not confirmed disposable. H2 evidence is not MySQL evidence.

---

## 5. Security assessment

| Finding | Severity | Status | Evidence / Impact | Action |
|---|---|---|---|---|
| RBAC via Spring Security + controller checks | — | PASS | `SecurityConfig.java:110–128` (`/api/admin/**` ADMIN, `/api/staff/**` STAFF/ADMIN, bookings/tickets/rewards authenticated); `AdminRefundController`, `StaffTicketController` re-check roles | None |
| Customer ownership checks | — | PASS | `CancellationService.requireOwner`, `TicketService.findAuthorizedTicket`, `BookingController.verifyPayment` | None |
| JWT signature/expiry validation | — | PASS | `JwtService.java:17–99` (24 h expiry, HMAC key ≥32 bytes from `JWT_SECRET`) | None |
| BCrypt password hashing | — | PASS | `PasswordConfig.java:12–14` | None |
| No SQL injection | — | PASS | No native queries / `nativeQuery=true` found; all JPQL parameterized | None |
| Webhook HMAC over raw body | — | PASS | `RazorpayWebhookController:69–87`, `RazorpayWebhookVerifier:38–82` constant-time compare | None |
| Idempotency header CORS | — | PASS | `SecurityConfig.java:228` allows `Idempotency-Key`; no wildcard origins | None |
| Rate limiting coverage | MEDIUM | FAIL (accepted risk) | Only staff verification and AI chat are rate-limited; no login/cancellation throttling | Add gateway-level throttling before exposing to internet |
| Raw exception messages in several controllers | LOW | FAIL (accepted risk) | e.g. `BookingController.safeMessage()` returns `e.getMessage()`; webhook handlers sanitize provider text | Standardize sanitized messages |
| JWT stored in `localStorage` | MEDIUM | FAIL (accepted risk) | `AuthContext.jsx:72–79`; XSS could steal a 24 h bearer token; logout clears client only, token remains valid server-side | Consider httpOnly cookie + server-side revocation |
| Admin coupon/staff operations | — | PASS | `/api/admin/**` role gate; no public coupon creation endpoint | None |
| `POST /api/rewards/release-expired` authenticated to any user | LOW | FAIL (accepted risk) | `RewardController.java:94` | Restrict to ADMIN if abuse is a concern |

No security control was weakened to obtain a passing test.

---

## 6. Authentication assessment

- Registration/login/logout implemented; invalid tokens are ignored by the filter and result in 401/403 from SecurityConfig.
- No refresh token; JWT expires after 24 h and the user must sign in again.
- `JwtAuthenticationFilter` re-loads the user from the DB on every request, so role changes take effect immediately.
- Protected/admin/staff/owner React routes enforce client-side guards; backend independently enforces authority.
- Sensitive data: JWT and minimal user profile in `localStorage`; no secrets in frontend source (`.env.example` contains only placeholder URL).
- Production identity-provider settings cannot be inspected without secrets: **BLOCKED**.

---

## 7. Booking and seat integrity

- Seats are locked in ascending ID order in `createPendingBooking` and `confirmPaidBooking`; tickets are issued only after confirmed+paid state.
- Duplicate payment webhooks are deduplicated by `event_id` before side effects.
- Late payment after a paid cancellation is parked in manual review (`BookingService` cancellation guard), never re-booked.
- Seat release is locked, order-stable and skips seats reserved by another booking.
- H2 concurrency tests pass for same-seat, different-seat, and cancellation/admission races.
- MySQL 8.4 lock/gap behaviour: **BLOCKED / NOT TESTED**.

---

## 8. Payment and refund assessment

- Order creation, signature verification and captured-status check are performed in `BookingController.verifyPayment` before confirmation.
- Webhook signature verification uses raw body HMAC; event IDs are unique in DB.
- Refund calculator uses integer paise with booking-level ceiling and largest-remainder allocation; full and partial totals agree.
- Provider-side idempotency is implemented via documented `X-Refund-Idempotency` header plus stable `receipt` in a dedicated HTTP adapter (`RazorpaySdkRefundGateway`), verified from Razorpay documentation during Phase 30B.
- Ambiguous timeouts go to `MANUAL_REVIEW`, not `FAILED`; no automatic second provider refund; bounded payment-level recovery sweep exists.
- Terminal state guards prevent `PROCESSED` regression.
- Admin can only inspect and reconcile; cannot mark success or enter amounts.
- **Live provider behaviour and account-level idempotency availability: BLOCKED** — all tests mocked.

---

## 9. Cancellation and ticket admission

- Two-hour cutoff and post-showtime rejection verified; admitted seats are ineligible for cancellation.
- Partial/full cancellation uses locked units and one immutable refund reservation per seat (`allocation_key`).
- `/verify` is read-only inspection; `/admit` requires an explicit seat, locks booking → ticket → units → admissions and records one unique admission.
- Duplicate admission and network retry are idempotent via `admission_key` and `request_id`.
- Full cancellation invalidates ticket and QR; cancelled/admitted seats are rejected by the backend.
- Verified by Phase 30C/30D H2 integration tests — PASS; MySQL concurrency BLOCKED.

---

## 10. Rewards and coupons

- Cumulative-target accounting fixes rounding drift; 101-point/4-seat sequences and odd point totals pass.
- Earned reversal never exceeds earned; redeemed restoration never exceeds redeemed; ledger and balances agree.
- Coupon restoration only on full cancellation, idempotent, excludes the released usage from per-user and global limit checks, respects expiry/active status.
- Duplicate redemption per booking prevented in application layer and conditionally in DB.
- Duplicate payment/refund webhooks cannot change accounting twice (idempotent keys + terminal states).
- React Query caches invalidated after cancellation so reward/coupon UI refreshes.
- Referral rewards: see §12.

---

## 11. Frontend and responsive assessment

**Status: PASS (browser desktop, both themes) — NOT TESTED (tablet/mobile viewports).**

- Browser-verified `/` in dark and light themes. Light-theme Home hero contrast defect **confirmed and fixed** (`cine-dark-hero` class + scoped CSS); screenshot shows white text on the dark hero while the rest of the page uses the light theme.
- Dark theme unchanged (`body rgb(5,7,11)`, hero heading white).
- Console errors observed were only failed local API calls to `localhost:8080` (no backend running), not application defects.
- Routes, loading/empty/error states, cancellation dialog, staff scanner seat selection, customer ticket seat statuses, rewards and coupon views inspected; no broken links found.
- Actual tablet/mobile viewport emulation is unavailable in the browser tool — **NOT TESTED**.

---

## 12. Referral limitations

- Referral rewards **are granted** by `RewardService.qualifyReferral()` when a qualifying booking is confirmed.
- No reversal path exists on cancellation; ledger type `REFERRAL` has no corresponding reversal entry.
- **Risk (HIGH, accepted/documented):** a user can refer, make a qualifying booking, cancel it and retain referral points. Business/accounting decision required; no speculative policy was implemented.

---

## 13. Render and Vercel configuration assessment

| Item | Finding | Status |
|---|---|---|
| Java 21 / Spring Boot startup | Dockerfile uses Temurin 21, Maven 3.9, health path `/health`, `PORT` respected | PASS |
| Production Hibernate mode | `validate` default; `HIBERNATE_DDL_AUTO` override exists; no env var in `render.yaml` overrides it | PASS |
| Migration execution | **No migration runner in Render**; `render.yaml`/Dockerfile do not apply 000–014 | HIGH / BLOCKED — must be applied manually before deploy |
| DB/JWT/Razorpay settings | `render.yaml` uses `sync:false` placeholders; values not inspected | BLOCKED (correctly) |
| Gemini API key | `GEMINI_API_KEY` **absent from `render.yaml`**; `GeminiAiProvider` disables chat when blank | MEDIUM — chatbot will be unavailable unless configured in Render |
| CORS | Production Vercel origin set; localhost origins retained; `Idempotency-Key` allowed | PASS |
| Vercel SPA fallback | `vercel.json` rewrites all routes to `/` | PASS |
| Frontend API URL | `.env.example` placeholder only; Vercel env not inspected | BLOCKED (correctly) |
| Scheduler flags | Environment defaults enable show generation, sync, retirement, cleanup and refund recovery | PASS with monitoring caveat |
| Gemini key in URL | `GeminiAiProvider.java:87` puts key in query string; no logging observed | LOW — prefer header if provider supports it |

---

## 14. Scheduler assessment

- Show generation 02:00 IST, cleanup every 10 min, AI retention 03:15 IST (all zoned `Asia/Kolkata`); refund recovery fixed-delay 5 min (server timezone, not business-critical).
- Enable/disable flags and property overrides present; scheduler errors caught and logged.
- Show generation uses a singleton lease to prevent duplicate runs; no destructive cleanup of active records found.
- Ticket backfill runs only on startup when enabled; no production execution performed here.

---

## 15. Observability assessment

- `/health` liveness and `/api/health/ready` DB readiness endpoints exist; readiness now returns **503 on DB failure** (fixed in this phase) with 2 new H2 tests.
- Structured logs use SLF4J; no secrets/tokens/passwords logged (searched).
- Admin refund inspection and reconciliation UI available; refund recovery logs counted recoveries.
- **Missing:** no metrics/alerting integration, no structured incident dashboard, Render health check uses liveness only — operational errors require log inspection. Documented limitation.

---

## 16. Defects found and fixed

| # | Severity | Defect | Fix | Test |
|---|---|---|---|---|
| D1 | MEDIUM | Light-theme Home hero text unreadable on dark gradient | Added `cine-dark-hero` class and scoped light-theme text override | Browser screenshot in both themes |
| D2 | LOW | `/api/health/ready` returned HTTP 200 with `NOT_READY` during DB outage | Returns 503 on failure | `Phase30GHealthTests` (2 tests) |

Earlier-phase fixes (concurrency, refund safety, admission, accounting, bootstrap) were inherited and regression-tested, not re-implemented here.

---

## 17. Tests and exact results

| Category | Command / check | Result |
|---|---|---|
| Backend focused | `mvnw.cmd "-Dtest=Phase30GHealthTests,Phase30FMigrationInventoryTests,Phase30BTests,Phase30CTests,Phase30DTests,Phase30ESchemaTests" test` | **PASS** — 2+4+22+7+13+1+4 tests |
| Backend full | `mvnw.cmd test` | **PASS — 317 tests, 0 failures, 0 errors, 7 skipped** — BUILD SUCCESS |
| Frontend lint | `npm run lint` | **PASS** |
| Frontend tests | `npm test -- --run` | **PASS — 19 files, 130 tests** |
| Frontend build | `npm run build` | **PASS** — built in 17.22s |
| Diff hygiene | `git diff --check` | **PASS** — CRLF warnings only |
| Browser | `/` in dark and light themes at desktop viewport | **PASS** after D1 fix |
| H2 integration | Cancellation/refund/admission/accounting suites | **PASS** (H2 only) |
| Genuine MySQL 8.4 | Migration chain, constraints, Hibernate validate, concurrency | **BLOCKED** |
| External provider | Razorpay create/refund/webhook live behaviour | **BLOCKED** |
| Tablet/mobile viewport | Browser resize unavailable | **NOT TESTED** |

---

## 18. External verification limitations

- No Aiven or production database connection was attempted.
- No production migration executed; no local MySQL 8.4 instance available.
- No live or test-mode Razorpay call; all provider interactions mocked.
- Production Render/Vercel environment variables were not read or printed.
- No deployment was performed.

Safe manual procedure for the remaining checks: provision a disposable MySQL 8.4 instance, apply migrations 000→014 twice to fresh databases, run the app with `HIBERNATE_DDL_AUTO=validate`, exercise critical repositories and concurrency tests, then repeat Razorpay flows in Razorpay test mode with a dedicated test account and webhook secret.

---

## 19. Remaining blockers

| Priority | Blocker | Status |
|---|---|---|
| P0 | MySQL 8.4 fresh-install + upgrade migration validation | BLOCKED |
| P0 | Hibernate `validate` startup against migrated schema | BLOCKED |
| P0 | Migration execution strategy in Render (currently none) | BLOCKED |
| P0 | Razorpay test-mode idempotency/refund/webhook verification | BLOCKED |
| P1 | `reward_redemptions.booking_id` duplicate preflight on real dataset | BLOCKED |
| P1 | Referral reward reversal business decision | BLOCKED (policy) |
| P1 | Rate limiting for login/cancellation | FAIL (accepted risk) |
| P2 | `GEMINI_API_KEY` not declared in `render.yaml` | FAIL (config) |
| P2 | Tablet/mobile browser verification | NOT TESTED |
| P2 | Metrics/alerting integration | NOT TESTED |

---

## 20. Final Git state

- Branch: `main`
- HEAD: `de483c3aad996917a229faa28f4e6f0146cfd44e` — unchanged
- Working tree: 97 entries (38 modified tracked + 59 untracked, including this report)
- Staged: 0
- All Phase 30–30F changes preserved; no reset, clean, stash or destructive operation performed.

---

## 21. Final GO / NO-GO recommendation

**CONDITIONAL GO.**

Rationale: no unresolved CRITICAL application defect remains; all identified HIGH-risk application defects were fixed and verified locally. However, a full GO cannot be issued because migration execution, MySQL 8.4 compatibility, provider idempotency behaviour and production configuration cannot be genuinely verified under local-only constraints.

**Conditions that must be completed before enabling the affected production functionality:**

1. Apply migrations 000→014 to a disposable MySQL 8.4 database twice (fresh + upgrade path) and capture all output.
2. Start the backend with `HIBERNATE_DDL_AUTO=validate` against that database and exercise critical booking, cancellation, refund, admission and reward operations.
3. Add a migration step to the Render deployment process (or run migrations as a controlled release task) before starting the new backend image.
4. Verify Razorpay test-mode order/payment/webhook/refund flows, including idempotency-key behaviour, duplicate webhooks and refund reconciliation.
5. Run the `reward_redemptions.booking_id` and duplicate-show preflight queries against production-equivalent data.
6. Set `GEMINI_API_KEY` in Render if the chatbot is intended to be enabled, and configure external rate limiting for login/cancellation.
7. Obtain an explicit business decision on retained referral rewards after cancellation.

Do not treat this report or passing local tests as proof of production readiness.

**Final safety confirmation:** no commit, push, pull, deployment, Aiven/production database access, production migration, live Razorpay operation, or production secret exposure occurred. Existing uncommitted work was preserved.
