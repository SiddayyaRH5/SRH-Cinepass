# PHASE-30H — RELEASE BLOCKER REMEDIATION & DEPLOYMENT PREPARATION REPORT

## 1. Executive summary

**Updated recommendation: CONDITIONAL GO (unchanged from Phase 30G, with fewer locally addressable blockers).**

All blockers that could be resolved locally were addressed:

- Deterministic, locked, checksum-tracked migration runner and Render one-off migration job prepared.
- Read-only historical-data preflight SQL and interpretation guide added.
- Hibernate production `validate` mode verified by static configuration tests.
- Login/signup/cancellation rate limiting implemented with HTTP 429 tests, window-recovery and per-user isolation coverage.
- Razorpay test-mode, Gemini configuration and referral-reward policy documented.
- Responsive browser testing attempted but the browser tool has no viewport-resize capability; marked **NOT TESTED** rather than inferred from CSS.

Full regression: backend **325 tests, 0 failures, 0 errors, 7 skipped**; frontend **19 files / 130 tests**; lint and build PASS; `git diff --check` PASS.

Remaining release conditions are all external: MySQL 8.4 runtime validation, provider test-mode verification, actual Render configuration of the migration job and secrets, and a business decision on referral rewards.

---

## 2. Initial Git state

| Item | Value |
|---|---|
| Branch | `main` |
| HEAD | `de483c3aad996917a229faa28f4e6f0146cfd44e` |
| Working tree | 97 entries (36 modified tracked + 61 untracked) |
| Staged | 0 |
| Diff | `36 files changed, 1401 insertions(+), 189 deletions(-)` |
| Existing work | All Phase 30–30G changes preserved |

---

## 3. Release blockers reviewed

| Blocker from 30G | Status after 30H |
|---|---|
| MySQL 8.4 validation | BLOCKED (no disposable 8.4 instance) — exact commands/script prepared |
| Render migration execution | ADDRESSED locally (job blueprint + runner script + Dockerfile change); Render itself not modified |
| Historical data preflight | ADDRESSED (read-only SQL + interpretation guide) |
| Hibernate validation | PASS (static config tests) |
| Razorpay test mode | PREPARED (documented checklist; provider execution BLOCKED) |
| Login/cancellation rate limiting | PASS (implemented + tested) |
| Gemini configuration | DOCUMENTED (optional; env var absent from render.yaml) |
| Referral policy | DOCUMENTED (no reversal; business decision required) |
| Responsive browser testing | NOT TESTED (no viewport tool) |

---

## 4. MySQL 8.4 validation results

- Docker CLI `29.9.2` is installed but the daemon is not reachable (`npipe:////./pipe/dockerDesktopLinuxEngine` missing).
- A local MySQL service exists but its binary reports `Ver 26.7.0`, not 8.4, and is not confirmed disposable.
- **No database connection, migration execution or schema modification was performed.**
- Runtime MySQL 8.4 validation: **BLOCKED**. No H2 or MariaDB result is claimed as MySQL evidence.
- Safe future execution is documented in `backend/database/migration-validation/README.md` and implemented by `backend/scripts/run-migrations.sh`.

---

## 5. Render migration strategy

**Problem:** `render.yaml` had no migration step; Hibernate previously created schema implicitly.

**Implemented locally:**

| File | Purpose |
|---|---|
| `backend/scripts/run-migrations.sh` | Applies migrations 000–014 in filename order; verifies MySQL 8.4; acquires advisory lock `cinepass_schema_migrations` with 600 s timeout; tracks `filename + sha256` in `schema_migrations`; skips matching rows; fails on checksum drift; never prints credentials (`MYSQL_PWD`). |
| `render-migration.yaml` | Render **job** blueprint using the same Docker image with `bash ./scripts/run-migrations.sh`; DB credentials `sync:false`. |
| `backend/Dockerfile` | Installs `default-mysql-client` in the runtime image so the migration job can execute SQL. |
| `backend/database/migrations/README.md` | Documents full 000–014 order and baseline rationale. |

**Required Render action (not performed):** apply `render-migration.yaml` as a one-off job and run it successfully **before** starting/restarting the web service. Use a dedicated migration user with DDL privileges; the runtime application user should not need DDL because Hibernate is in `validate` mode.

Concurrency safety: MySQL advisory lock serializes multiple job instances; version tracking and checksum comparison make re-runs deterministic and fail loudly on drift. Failed migrations exit non-zero and stop the release.

---

## 6. Historical-data preflight queries

Created `backend/database/migration-validation/preflight.sql` and `README.md`. All queries are read-only and cover:

1. duplicate `reward_redemptions.booking_id` (blocks migration 014 UNIQUE);
2. duplicate show `(movie_id, theater_id, show_time)`;
3. duplicate refund allocation keys;
4. duplicate admission keys;
5. duplicate admission request IDs;
6. duplicate `(booking_id, seat_number)` admissions;
7–11. orphaned cancellation units, refunds, admissions, reward ledger rows and redemptions;
12. invalid status values.

Every query should return zero rows. Non-zero results block the corresponding constraint and require manual, audited remediation — no query deletes, merges or rewrites financial history.

---

## 7. Hibernate configuration verification

- `application.properties`: `spring.jpa.hibernate.ddl-auto=${HIBERNATE_DDL_AUTO:validate}`.
- Local development can explicitly set `HIBERNATE_DDL_AUTO=update`; production defaults to validation.
- Test resources still use `create-drop`, so existing H2 tests are unaffected.
- `render.yaml` does not set `HIBERNATE_DDL_AUTO`, so the `validate` default survives deployment.
- 4 new static configuration tests assert these facts and the presence of the migration runner/job/preflight files.
- Runtime startup against a migrated MySQL 8.4 schema: **NOT TESTED / BLOCKED**.

---

## 8. Rate-limiting implementation and tests

**Implemented:** `ActionRateLimiter` (Caffeine fixed-window, instance-local):

| Endpoint | Limit | Key |
|---|---|---|
| `POST /api/auth/login` | 10/min | lowercased email + client IP (`X-Forwarded-For` first hop where present) |
| `POST /api/auth/signup` | 5/min | client IP |
| `POST /api/bookings/{id}/cancel` | 20/min | authenticated user ID |

All return HTTP 429 with a generic message; no exception details exposed. Per-user keying prevents one customer from consuming another's allowance.

**Tests (4 new):**

| Test | Result |
|---|---|
| Login limit enforces, recovers after 1 s window, other identity unaffected | PASS |
| Cancellation limit is per customer | PASS |
| HTTP login third attempt → 429 with safe message | PASS |
| HTTP cancellation third attempt → 429 | PASS |

**Limitation:** the limiter is instance-local. Multiple backend instances require a shared limiter (e.g. Redis) before limits are globally authoritative. No new infrastructure was introduced.

---

## 9. Razorpay test-mode preparation

`docs/RAZORPAY-TEST-MODE.md` documents: test key setup, webhook URL/events, signature checks, duplicate/out-of-order events, `X-Refund-Idempotency` + stable `receipt`, timeout/`MANUAL_REVIEW`, reconciliation, partial/full cancellation and late capture expectations.

Automated tests continue to use mocked gateways only. Provider-side behaviour and merchant-account idempotency availability remain **BLOCKED** until the operator performs test-mode verification. No live or test Razorpay call was made.

---

## 10. Gemini configuration

`docs/GEMINI-CONFIGURATION.md` documents that the chatbot is optional, controlled by backend-only `GEMINI_API_KEY`, degrades to a controlled unavailable response when missing, and is not present in the frontend bundle. `render.yaml` does not declare the key; it must be added manually if the chatbot is a launch requirement. The key is currently used in a URL query parameter (no logging observed); a header-based approach is recommended but not required for launch.

---

## 11. Referral policy and remaining limitations

`docs/REFERRAL-REWARD-POLICY.md` records: referral rewards are granted once on qualifying confirmed+paid bookings (locked referral row + unique ledger key), are **not reversed** on cancellation, and create an accounting exposure where a referrer keeps points after the referred booking is refunded. No speculative reversal was implemented and no balances were changed. An explicit business decision is required before launch.

---

## 12. Responsive browser test results

**NOT TESTED at 1440×900, 768×1024 or 390×844.**

The browser tool inventory was inspected: it supports opening pages, evaluated scripts, screenshots (with optional `maxWidth` only) and Lighthouse, but provides **no viewport resize operation**. CSS media-query inspection is not equivalent to real viewport testing, so no visual claim is made. Previous phases did perform desktop dark/light verification of the Home page; that result is unchanged.

---

## 13. Backend and frontend regression results

| Category | Command | Result |
|---|---|---|
| Focused 30H | `mvnw.cmd "-Dtest=Phase30HConfigTests,Phase30HRateLimitTests,Phase30HRateLimitHttpTests,Phase30GHealthTests,Phase30FMigrationInventoryTests" test` | **PASS** — 4+2+2+2+4 tests |
| Backend full | `mvnw.cmd test` | **PASS — 325 tests, 0 failures, 0 errors, 7 skipped** — BUILD SUCCESS |
| Frontend lint | `npm run lint` | **PASS** |
| Frontend tests | `npm test -- --run` | **PASS — 19 files, 130 tests** |
| Frontend build | `npm run build` | **PASS** — built in 16.39s |
| Diff hygiene | `git diff --check` | **PASS** — CRLF warnings only |
| MySQL integration | none executed | **BLOCKED** |
| External provider | none executed | **BLOCKED** |
| Viewport browser | none at requested sizes | **NOT TESTED** |

No first failures occurred in this phase's suites; results are from the actual runs above.

---

## 14. Files changed

**Created:** `backend/scripts/run-migrations.sh`, `render-migration.yaml`, `backend/database/migration-validation/preflight.sql`, `backend/database/migration-validation/README.md`, `docs/RAZORPAY-TEST-MODE.md`, `docs/GEMINI-CONFIGURATION.md`, `docs/REFERRAL-REWARD-POLICY.md`, `backend/src/main/java/com/srh/cinepass/service/ActionRateLimiter.java`, `backend/src/test/java/com/srh/cinepass/Phase30HConfigTests.java`, `Phase30HRateLimitTests.java`, `Phase30HRateLimitHttpTests.java`, `PHASE-30H-RELEASE-BLOCKER-REMEDIATION-REPORT.md`.

**Modified:** `AuthController.java`, `CancellationController.java`, `application.properties`, `backend/Dockerfile`.

All earlier Phase 30–30G files preserved.

---

## 15. Remaining external verification requirements

1. Disposable MySQL 8.4 fresh install with 000→014, schema inspection, upgrade-path test, Hibernate `validate` startup, critical repository operations and concurrency tests.
2. Execute `preflight.sql` on production-equivalent data and resolve all blocking findings manually.
3. Configure Render migration job + secrets (`MIGRATION_DB_*` with least privilege) and run it before web deployment.
4. Razorpay test-mode verification per `docs/RAZORPAY-TEST-MODE.md`.
5. Add `GEMINI_API_KEY` in Render if chatbot is required.
6. Obtain business decision on referral reward retention.
7. Perform real tablet/mobile viewport testing with a tool that supports resizing.
8. Replace instance-local rate limits with a shared limiter if backend scales beyond one instance.

---

## 16. Final Git state

- Branch: `main`
- HEAD: `de483c3aad996917a229faa28f4e6f0146cfd44e` — unchanged
- Working tree: 110 entries (40 modified tracked + 70 untracked, including this report)
- Staged: 0
- All Phase 30–30G work preserved; no destructive Git operation used.

---

## 17. Updated GO / NO-GO recommendation

**CONDITIONAL GO.**
No critical application defect remains unfixed; locally addressable blockers are resolved and regression suites pass. Production release must remain conditional until the external verification tasks in §15 are completed. Passing local tests alone is not treated as production readiness.

**Final safety confirmation:** no commit, push, pull, deployment, Aiven/production database access, production migration, live Razorpay operation, production environment-variable modification, or secret exposure occurred.
