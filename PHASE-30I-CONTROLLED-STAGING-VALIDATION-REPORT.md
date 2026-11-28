# PHASE-30I — CONTROLLED STAGING VALIDATION & RELEASE CANDIDATE REPORT

## 1. Executive summary

**Overall status: BLOCKED for staging validation; local release-candidate regression PASS. Updated recommendation remains CONDITIONAL GO.**

No isolated staging environment could be established:

- Docker daemon unavailable; no MySQL 8.4 instance could be created or verified.
- No Razorpay test-mode credentials were present, and none were requested.
- No Render deployment configuration or secrets were accessed or modified.
- The browser tool has no viewport resize capability, so the requested 1440×900 / 768×1024 / 390×844 verification is **NOT TESTED**.

Consequently, all database, provider, end-to-end HTTP, and staging-workflow checks are **BLOCKED** rather than inferred from H2 or mocks. Locally verifiable artefacts were reviewed and tested: migration runner static behaviour, Render job blueprint, Dockerfile package build, Hibernate configuration, rate limits, readiness failure handling, and full frontend/backend regression suites.

One flaky frontend test timeout was investigated and hardened; no production code was changed for it.

---

## 2. Initial Git state

| Item | Value |
|---|---|
| Branch | `main` |
| HEAD | `de483c3aad996917a229faa28f4e6f0146cfd44e` |
| Working tree | 110 entries (40 modified tracked + 70 untracked) |
| Staged | 0 |
| Diff | `40 files changed, 1459 insertions(+), 197 deletions(-)` |
| Existing work | All Phase 30–30H changes preserved |

Reports reviewed: Phase 30D, 30E, 30F, 30G and 30H on disk; earlier reports were available in conversation only.

---

## 3. Staging environment details

| Requirement | Finding |
|---|---|
| Docker daemon | unavailable (`npipe:////./pipe/dockerDesktopLinuxEngine` missing) |
| Local MySQL | service binary reports `Ver 26.7.0`, not 8.4; not confirmed disposable; never contacted |
| MySQL 8.4 instance | none |
| Razorpay test credentials | none present in environment; not requested |
| Render access | none used |
| Production data | none accessed |
| Browser viewport control | unavailable |

No service was assumed to be "staging" without verified database/provider isolation; therefore no staging workflows were executed.

---

## 4. MySQL 8.4 migration results

**BLOCKED.** Nothing was executed against any database.

Static preparation reviewed:

- migrations 000–014 complete and ordered (4 inventory tests PASS in earlier phases);
- all SQL additive (`CREATE TABLE IF NOT EXISTS`, guarded `ALTER`s), no destructive statements;
- preflight queries available in `backend/database/migration-validation/preflight.sql`;
- runner enforces `8.4.*` server version before applying anything.

No fresh-install, upgrade-path, schema-inventory, FK/unique/index verification, checksum execution, or interrupted-migration recovery was performed. H2 results are not claimed as MySQL evidence.

---

## 5. Hibernate validation results

- Static configuration: production default `spring.jpa.hibernate.ddl-auto=${HIBERNATE_DDL_AUTO:validate}`; tests use `create-drop`; `render.yaml` does not override the mode (Phase 30H config tests PASS).
- Runtime startup with `ddl-auto=validate` against the migrated MySQL 8.4 schema: **BLOCKED**.
- Local Spring context startup under H2 (`create-drop`) passes as part of the full backend suite.

---

## 6. Migration runner results

`backend/scripts/run-migrations.sh` was statically reviewed:

| Behaviour | Static finding | Runtime |
|---|---|---|
| MySQL version enforcement | `SELECT VERSION()` matched against `8.4.*`, exits 1 otherwise | BLOCKED |
| DB connection failure | `set -euo pipefail` + failing `mysql_exec` stops script | BLOCKED |
| Advisory lock | `GET_LOCK('cinepass_schema_migrations',600)`; exit 1 if unavailable | BLOCKED |
| Lock release on success/failure | `trap ... RELEASE_LOCK ... EXIT` | BLOCKED |
| Checksum tracking | `schema_migrations(filename, checksum)`; skip matching rows | BLOCKED |
| Checksum mismatch | exits 1, no silent drift | BLOCKED |
| Already-applied migrations | skipped | BLOCKED |
| Interrupted recovery | re-applies guards (`IF NOT EXISTS`) and records checksum | BLOCKED |
| SQL error propagation | `set -e` after `mysql_exec < file` | BLOCKED |
| Credential exposure | `MYSQL_PWD` used, never echoed; no `set -x` | PASS (static) |
| Render job | `render-migration.yaml` uses the Java image + mysql client, `sync:false` credentials, no DB host hardcoded | PASS (static) |

`bash` was unavailable locally (WSL relay error), so even shell syntax execution could not be performed; review was source-based only. No Render job was launched.

---

## 7. Render deployment simulation

Locally performed:

- `mvnw.cmd package -DskipTests` → **PASS**, produced `target/cinepass-0.0.1-SNAPSHOT.jar` matching the Dockerfile's expected artifact.
- Frontend production build → PASS.
- Static review of `render.yaml`, `render-migration.yaml`, `backend/Dockerfile` and `application.properties`.

Not performed:

- Docker image build (daemon unavailable).
- Migration job execution.
- Backend startup with Render-style env vars or MySQL 8.4.
- `/api/health/ready` against a real database.

Unit-level readiness failure behaviour is verified (see §13): a mocked `SQLException` produces HTTP 503 and `NOT_READY`.

Migration failure preventing release progression is enforced by the runner's non-zero exit and the job being a prerequisite step, but this was not exercised on Render — **BLOCKED**.

---

## 8. Razorpay test-mode results

**BLOCKED.** No test credentials and no provider calls.

Preparation retained from Phase 30H: `docs/RAZORPAY-TEST-MODE.md` covering order creation, signature verification, webhook signatures, duplicate/out-of-order events, `X-Refund-Idempotency` + `receipt`, timeout/`MANUAL_REVIEW`, reconciliation, partial/full cancellation and late capture. Automated local tests mock the gateway; they verify local state logic only, not provider behaviour.

---

## 9. End-to-end booking results

**BLOCKED.** Requires staging MySQL, a running backend/frontend and Razorpay test mode.

No real booking, payment confirmation, ticket issuance, QR scan or seat admission was executed in this phase. H2-backed Phase 30C tests covering the same logic passed in the full backend suite; they are not end-to-end evidence.

---

## 10. Cancellation and refund results

**BLOCKED for staging.** No provider or database-backed end-to-end run.

Local H2 integration coverage from Phases 30B–30D (cutoff, partial/full, admitted-seat rejection, 90% ceiling, duplicate requests, refund state guards, timeout/recovery) passed in the full backend suite. No live refund or Razorpay reconciliation was attempted.

---

## 11. Rewards and coupon results

**BLOCKED for MySQL.** Phase 30D numerical examples were not re-run against MySQL 8.4.

H2-backed reward/coupon suites (reversal/restoration sequences, odd point totals, coupon limits/expiry, ledger consistency, duplicate redemption guard) passed in the full backend suite. No financial records were modified.

---

## 12. Rate-limiting and multi-instance results

| Check | Status |
|---|---|
| Login 10/min, signup 5/min, cancellation 20/min | PASS (H2/MockMvc tests) |
| HTTP 429 with generic message | PASS |
| Recovery after configured window | PASS (unit test, 1 s window) |
| Unrelated-user isolation | PASS (unit test) |
| Multi-instance effective limit | **FAIL / documented limitation** — limiter is instance-local Caffeine; N instances allow up to N× the intended rate. No Redis or new dependency introduced. |

Condition for scaling: keep a single backend instance, or replace `ActionRateLimiter` with a shared/distributed limiter before scaling out. This was documented in Phase 30H and re-confirmed here.

---

## 13. Responsive browser results

**NOT TESTED at the requested viewport sizes.**

Tool inventory was checked: browser tools support page open, evaluate, screenshot (with optional `maxWidth` only) and Lighthouse, but no explicit viewport resize operation. CSS inspection is not equivalent to real viewport testing, so no PASS claim is made for 1440×900, 768×1024 or 390×844, dark or light.

Previous phases did perform desktop dark/light browser verification of the Home page and the Phase 30G contrast fix; that evidence is unchanged.

---

## 14. Regression results

| Category | Command | Result |
|---|---|---|
| Focused 30I | `mvnw.cmd "-Dtest=Phase30IHealthFailureTests,Phase30HConfigTests,Phase30HRateLimitTests,Phase30HRateLimitHttpTests,Phase30FMigrationInventoryTests" test` | **PASS** — 1+4+2+2+4 tests |
| Backend full | `mvnw.cmd test` | **PASS — 326 tests, 0 failures, 0 errors, 7 skipped** — BUILD SUCCESS |
| Backend package | `mvnw.cmd package -DskipTests` | **PASS** — executable JAR built |
| Frontend lint | `npm run lint` | **PASS** |
| Frontend tests (first run) | `npm test -- --run` | **FAIL** — `MovieDetails.test.jsx` sold-out showtime button not found within default 1 s timeout |
| Investigation | Under parallel load the async showtime render exceeded Testing Library's default timeout; explicit 5 s `findByRole` timeout added to that test only | fixed |
| Frontend tests (final) | `npm test -- --run` | **PASS — 19 files, 130 tests** |
| Frontend build | `npm run build` | **PASS** — built in 22.76s |
| Diff hygiene | `git diff --check` | **PASS** — CRLF warnings only |
| MySQL tests | none | **BLOCKED** |
| Provider tests | none | **BLOCKED** |
| Browser viewport | none | **NOT TESTED** |

H2, unit, mocked, provider and browser results are kept separate above.

---

## 15. Defects discovered and fixed

| Severity | Defect | Fix | Verification |
|---|---|---|---|
| LOW | `MovieDetails.test.jsx` intermittently timed out waiting for a sold-out showtime button under parallel load | Explicit 5 s timeout on that `findByRole` query | Final frontend suite PASS; first failure preserved above |

No production code was changed in Phase 30I. One new unit test was added to prove readiness returns HTTP 503 on a database outage.

---

## 16. Remaining blockers

1. **P0** — MySQL 8.4 staging instance and full 000→014 fresh/upgrade validation.
2. **P0** — Hibernate `validate` startup and critical repository operations against that schema.
3. **P0** — Render migration job execution and ordering before web deployment.
4. **P0** — Razorpay test-mode verification of order, webhook, refund idempotency, timeout, reconciliation and late capture.
5. **P0** — End-to-end booking/cancellation/admission workflow on staging.
6. **P1** — Preflight queries against production-equivalent data.
7. **P1** — Referral reward business decision.
8. **P1** — Single-instance constraint or distributed rate limiter before scaling.
9. **P2** — Real viewport verification at the three requested sizes.

---

## 17. Final Git state

- Branch: `main`
- HEAD: `de483c3aad996917a229faa28f4e6f0146cfd44e` — unchanged
- Working tree: 113 entries (41 modified tracked + 72 untracked, including this report)
- Staged: 0
- All Phase 30–30H work preserved; no destructive Git operation used.

---

## 18. Updated GO / NO-GO recommendation

**CONDITIONAL GO (unchanged).**

Rationale: local release-candidate regression is green and all locally addressable defects are fixed, but the staging validation that would justify a full GO could not be performed. No critical defect was found in the reviewed artefacts; the remaining blockers are environmental/provider/business decisions rather than unresolved application faults.

Do not promote to GO until the P0 items in §16 are completed with genuine evidence. Passing unit/H2 tests alone is not production readiness.

**Final safety confirmation:** no commit, push, pull, deployment, Aiven access, production database access, production migration, live/test Razorpay call, production environment modification, or secret exposure occurred. Existing uncommitted work was preserved.
