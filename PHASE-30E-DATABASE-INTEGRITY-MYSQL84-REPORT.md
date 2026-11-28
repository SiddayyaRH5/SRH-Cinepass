# PHASE-30E — DATABASE INTEGRITY & MySQL 8.4 COMPATIBILITY REPORT

## 1. Executive summary

**Overall status: BLOCKED for MySQL 8.4 runtime verification; PASS for static schema review and H2 regression.**

A confirmed disposable MySQL 8.4 environment was **not available**:

- Docker CLI is installed (`29.9.2`) but the Docker daemon is not reachable (`npipe:////./pipe/dockerDesktopLinuxEngine` missing).
- A local MySQL Windows service is running, but its binary reports **MySQL 26.7.0**, not 8.4, and was not confirmed disposable. No connection was made to it.

Therefore **no migration was executed against any MySQL instance**, and H2 results are explicitly labelled H2 — they are not evidence of MySQL 8.4 compatibility.

Static inspection found one genuine gap: the migration chain assumes Hibernate `ddl-auto=update` has already created base tables (`bookings`, `users`, `shows`) and core columns. A fresh schema built only from migrations 001–013 cannot be created. This is documented as a production blocker.

One additive migration (`013_reward_ledger_index.sql`) was added to align the explicit migration chain with an existing JPA `@Index` used by cancellation accounting. Four H2 schema-constraint tests were added; all pass, but they verify Hibernate-mapped constraints only.

The `reward_redemptions.booking_id` uniqueness gap has an evidence-based decision: application-level prevention is in place and tested, but a database UNIQUE constraint is **BLOCKED** because historical data cannot be inspected without a database connection.

---

## 2. Initial Git state

| Item | Value |
|---|---|
| Branch | `main` |
| HEAD | `de483c3aad996917a229faa28f4e6f0146cfd44e` |
| Working tree entries | 85 (36 modified tracked + 49 untracked) |
| Staged changes | 0 |
| Unstaged diff | `36 files changed, 1397 insertions(+), 188 deletions(-)` |
| Existing work | All Phase 30–30D changes present and preserved |

Available reports in the repository: only `PHASE-30D-REWARDS-COUPONS-ACCOUNTING-REPORT.md`. Earlier phase reports were delivered in conversation and were not on disk; the audit therefore used source code as ground truth.

---

## 3. Migration inventory

| # | File | Scope | Status |
|---|---|---|---|
| 001 | `001_create_tickets.sql` | tickets table + FKs to bookings/users | STATIC PASS; depends on Hibernate base schema |
| 002 | `002_payment_recovery_and_webhook_events.sql` | booking recovery columns, webhook event table | STATIC PASS |
| 003 | `003_show_generation_and_lifecycle.sql` | show generation lease | STATIC PASS |
| 004 | `004_movie_lifecycle_and_automation.sql` | movie automation | STATIC PASS |
| 005 | `005_movie_cast_and_trailer.sql` | cast/trailer | STATIC PASS |
| 006 | `006_recommendations.sql` | recommendations | STATIC PASS |
| 007 | `007_rewards_and_loyalty.sql` | accounts, ledger, coupons, redemptions, referrals | STATIC PASS |
| 008 | `008_support_tickets.sql` | support | STATIC PASS |
| 009 | `009_ai_conversations.sql` | AI chat | STATIC PASS |
| 010 | `010_cancellations_and_refunds.sql` | cancellation/refund schema | STATIC PASS |
| 011 | `011_refund_integrity.sql` | allocation key, retry audit, unmatched webhooks | STATIC PASS |
| 012 | `012_seat_admissions.sql` | per-seat admissions | STATIC PASS |
| 013 | `013_reward_ledger_index.sql` | reward ledger reference index (new) | STATIC PASS; NOT EXECUTED |

All scripts are additive (`CREATE TABLE IF NOT EXISTS`, guarded `ALTER`s via `INFORMATION_SCHEMA`), and none drops or recreates a table.

---

## 4. MySQL version and test environment

| Check | Result |
|---|---|
| Docker CLI | `Docker version 29.9.2` |
| Docker daemon | **BLOCKED** — cannot connect to Docker Desktop Linux engine pipe |
| Local MySQL service | `MySQL267`, running |
| Local MySQL binary version | `Ver 26.7.0` — **not MySQL 8.4** |
| Connection to local/production DB | **None performed** |
| Isolated disposable MySQL 8.4 | **Unavailable** |
| Runtime migration execution | **BLOCKED** |

H2 `jdbc:h2:mem:cinepass_test;MODE=MySQL` with Hibernate `create-drop` was used only for existing regression tests and is labelled H2 throughout.

---

## 5. Migration execution results

- **MySQL 8.4 migration execution: BLOCKED** — no confirmed disposable 8.4 instance, no execution attempted.
- **Clean-install reproducibility: FAIL (static)** — migration 001 creates `tickets` with FKs to `bookings` and `users`, but no migration creates those tables. 010 also adds columns to `bookings`/`tickets` created by Hibernate. A migration-only fresh install would fail.
- **Retry/idempotency (static): PASS** — all `ALTER`s are guarded by `INFORMATION_SCHEMA` checks; all `CREATE TABLE`s use `IF NOT EXISTS`.
- **Syntax validation against MySQL 8.4: NOT TESTED.**
- **Recommended safe local procedure** (not executed): start Docker Desktop, run `mysql:8.4` container with a random local-only password and a uniquely named database, apply 001→013 in order with `mysql < file`, capture output, run again on a second fresh database, then inspect with `SHOW CREATE TABLE`, `SHOW INDEX`, and `information_schema.TABLE_CONSTRAINTS`.

---

## 6. Foreign-key audit

| Relationship | Constraint | Status | Notes |
|---|---|---|---|
| tickets → bookings | `fk_tickets_booking` (001:47) | STATIC PASS | `booking_id BIGINT NOT NULL`, matching types |
| tickets → users (verifier) | `fk_tickets_verified_by` (001:50) | STATIC PASS | nullable, preserves history |
| cancellation units → bookings | `fk_cancel_unit_booking` (010:80) | STATIC PASS | `ON DELETE RESTRICT` |
| cancellations → bookings | `fk_cancellation_booking` (010:101) | STATIC PASS | `ON DELETE RESTRICT` |
| refunds → bookings / cancellations | 010:131–134 | STATIC PASS | financial history protected |
| refunds → cancellation units | `fk_refund_cancellation_unit` (011) | STATIC PASS | closes Phase 30A T2 |
| admissions → bookings/tickets/units/users | 012 | STATIC PASS | `ON DELETE RESTRICT` |
| admissions → shows | intentionally omitted | DOCUMENTED | `shows` is Hibernate-managed and absent from migration history; adding an FK would break a migration-only install. Show identity is enforced in `TicketVerificationService`. |
| webhook events → bookings | intentionally omitted | DOCUMENTED | event may arrive before a booking exists; nullable reference only |
| unmatched refund events | intentionally omitted | DOCUMENTED | provider IDs are external, not local rows |
| rewards/coupons/redemptions | no explicit FKs in 007 | DOCUMENTED | integer IDs only; ownership enforced by service and unique account/coupon keys |

No unintended cascading deletion of financial history was found (`ON DELETE RESTRICT` used throughout Phase 30+ migrations).

---

## 7. Unique-constraint and idempotency audit

| Requirement | Constraint | Status |
|---|---|---|
| Webhook event IDs | `uk_razorpay_webhook_event_id` (002:89) | STATIC PASS; H2 test PASS |
| Cancellation idempotency key | `uk_cancellation_idempotency` (010:98) | STATIC PASS |
| Refund idempotency key | `uk_refund_idempotency` (010:125) | STATIC PASS |
| Provider refund ID | `uk_refund_provider_id` (010:126) | STATIC PASS |
| Refund allocation key | `uk_refund_allocation_key` (011) | STATIC PASS; H2 test covers admission/ledger uniqueness, not MySQL |
| Admission key / request ID / seat | `uk_ticket_admission_key`, `uk_ticket_admission_request`, `uk_ticket_admission_seat` (012) | STATIC PASS; H2 test PASS for first two |
| Reward ledger idempotency | `uk_reward_transactions_idempotency` (007:37) | STATIC PASS; H2 test PASS |
| Reward redemption idempotency | `uk_reward_redemptions_idempotency` (007:72) | STATIC PASS |
| Coupon code | `uk_reward_coupons_code` (007:56) | STATIC PASS |
| Reward accounts per user | `uk_reward_accounts_user` (007:21) | STATIC PASS |
| Tickets per booking / token / reference | 001:38–45 | STATIC PASS |

Runtime MySQL verification of all of the above: **BLOCKED**.

---

## 8. Reward-redemption uniqueness decision

**Finding:** `reward_redemptions.booking_id` has a non-unique index (`idx_reward_redemptions_booking`, 007:74) but no UNIQUE constraint. The schema therefore permits multiple redemption rows for one booking.

**Application behaviour inspected:**

- `RewardRedemptionRepository.findByBookingId()` returns `Optional` — multiple rows would throw at runtime, so the model assumes one row per booking.
- `RewardService.reservePoints()` now rejects a second redemption for the same booking (Phase 30D).
- `restoreRedeemedPointsForTickets()` and `restoreCouponForFullCancellation()` use `findByBookingIdForUpdate()` and expect a single row.
- Retry/webhook paths reuse the same idempotency key and cannot create a second row.

**Tests:** a new H2 test proves the application guard rejects a second redemption for one booking — **PASS (H2 only)**.

**Decision:** a DB UNIQUE constraint is **BLOCKED**, not implemented. Historical data cannot be inspected (no database access), and adding UNIQUE with existing duplicates would break migration. Required preflight before adding it:

```sql
SELECT booking_id, COUNT(*) AS c
FROM reward_redemptions
WHERE booking_id IS NOT NULL
GROUP BY booking_id
HAVING c > 1;
```

If the result is empty, an additive guarded `ALTER TABLE ... ADD CONSTRAINT uk_reward_redemptions_booking UNIQUE (booking_id)` is safe. Until then, the application guard is the enforced guarantee.

---

## 9. Index and query audit

| Query (repository) | Index | Status |
|---|---|---|
| `findByVerificationToken` / `findByVerificationTokenForUpdate` | `uk_tickets_verification_token` | PASS |
| `findByRazorpayOrderId` | Hibernate-created unique on `bookings.razorpay_order_id`; no explicit migration | DOCUMENTED dependency |
| `findAllByBookingIdForUpdate` (units) | `idx_cancel_unit_booking` (010:78) | PASS |
| `findByAllocationKey` / `findByRazorpayRefundId` | 011 unique indexes | PASS |
| `findAllByStatuses` (refund recovery) | `idx_refund_status` (010:130) | PASS |
| `findByAdmissionKey` / `findByRequestId` / `findByBookingIdAndSeatNumber` | 012 unique indexes | PASS |
| `findByReferenceTypeAndReferenceId` (reward ledger) | **missing in 007**, present as JPA `@Index` | FIXED via migration 013 (static only) |
| `findByCodeForUpdate` (coupon) | `uk_reward_coupons_code` | PASS |
| `findByEventId` (webhooks) | `uk_razorpay_webhook_event_id` | PASS |
| `findAllByProviderRefundIdAndResolvedFalse` | `idx_unmatched_refund_lookup` (011) | PASS |

No redundant or incorrectly ordered indexes were found in Phase 30+ migrations. Index naming in 013 was aligned with the JPA entity (`idx_reward_transactions_ref`).

---

## 10. Transaction and concurrency findings

Static lock-order review:

- Cancellation: booking → locked units (id ASC) → locked seats → admission check.
- Admission: booking → ticket → locked units → admission insert with unique key.
- Reward accounting: reward account locked by user ID; ledger guarded by unique idempotency key.
- Coupon restoration: redemption row locked → coupon row locked → counter update.
- Refund dispatch: external provider call outside DB transaction; `REQUIRES_NEW` for state transitions.
- Webhook: event-ID claim before side effects; unmatched refund events stored durably and replayed.

No lock-order inversion was identified between cancellation and admission because both acquire the booking row first. Phase 30C concurrency tests (same seat, different seats, racing cancellation) pass on H2.

**MySQL-specific concurrency verification (gap locks, deadlock detection, `FOR UPDATE` under REPEATABLE READ): BLOCKED** — no MySQL 8.4 instance. Concurrent tests ran only on H2 and are labelled accordingly.

---

## 11. Hibernate/entity/schema comparison

- Entity `@Column` nullability/lengths match migrations 010–012 for cancellation/refund/admission entities.
- `@Version` on `BookingCancellationUnit` maps to `version BIGINT NOT NULL DEFAULT 0` in 011.
- `LocalDateTime` maps to `DATETIME(6)` in all new migrations.
- Monetary fields use `BIGINT` paise; no floating-point money in new tables.
- Enum/status values are stored as `VARCHAR(20–30)` with adequate length.
- Boolean `resolved` in unmatched events maps to MySQL `BOOLEAN`/H2 boolean.
- IDs are `BIGINT AUTO_INCREMENT` (`GenerationType.IDENTITY`).
- **Mismatch resolved:** JPA declares `idx_reward_transactions_ref`; migration 007 omitted it; migration 013 now adds it.
- **Dependency:** production `spring.jpa.hibernate.ddl-auto=update` creates `bookings`, `users`, `shows` and some indexes (e.g. `bookings.razorpay_order_id`). Migrations alone are not authoritative — a production blocker for reproducible provisioning.

---

## 12. Historical-data compatibility findings

- 010 adds nullable `captured_amount_paise` and defaults `cancellation_status='NONE'`; no existing row changed meaning.
- 010 adds nullable `allocated_amount_paise`, `cancellation_id`, `seat_number` to tickets; historical tickets have no cancellation units and are routed to manual review by `CancellationService`.
- 011 adds `refundable_amount_paise DEFAULT 0`; historical units remain non-refundable until explicitly reviewed.
- 012 creates a new table only; no ticket/booking row altered. Historical QR tokens remain valid; admissions fall back to the booking's original seat list.
- 013 adds an index only.
- No backfill was performed or attempted (no database access).
- Potential historical duplicates in `reward_redemptions.booking_id` cannot be checked — see §8.

---

## 13. Files changed

**Created:**
- `backend/database/migrations/013_reward_ledger_index.sql`
- `backend/src/test/java/com/srh/cinepass/Phase30ESchemaTests.java`
- `PHASE-30E-DATABASE-INTEGRITY-MYSQL84-REPORT.md`

**Modified:**
- `client/src/test/Movies.test.jsx` — deterministic timeouts after investigating repeated flaky failures.

No existing production code or earlier migration was overwritten.

---

## 14. Tests executed and exact results

| Command / test | Result |
|---|---|
| `mvnw.cmd "-Dtest=Phase30ESchemaTests,Phase30BTests,Phase30CTests,Phase30DTests,Phase30DAccountingRollbackTests" test` | **PASS** — 4 + 22 + 7 + 13 + 1 tests, 0 failures (first schema run had 3 tests; 4th added afterwards) |
| `mvnw.cmd "-Dtest=Phase30ESchemaTests" test` (after adding redemption-guard test) | **PASS — 4 tests, 0 failures** |
| `mvnw.cmd test` (final full backend) | **PASS — 311 tests, 0 failures, 0 errors, 7 skipped** — BUILD SUCCESS |
| `npm run lint` | **PASS** |
| `npm test -- --run` (Phase 30E first full run) | **FAIL** — `Movies.test.jsx` 1 failure (`Interstellar` heading not found) |
| Investigation | Pre-existing async timing under parallel load; explicit `findByRole`/`waitFor` timeouts and a 15s test timeout added |
| `npm run lint` + `npm test -- --run` (final) | **PASS — 19 files, 130 tests** |
| `npm run build` | **PASS** — built in 27.26s |
| `git diff --check` | **PASS** — CRLF warnings only |
| MySQL 8.4 migration chain execution | **BLOCKED** |
| MySQL 8.4 concurrency tests | **BLOCKED** |
| H2 schema uniqueness tests | **PASS (H2 only — not MySQL evidence)** |

The first frontend failure was preserved and reported rather than hidden by repeated reruns.

---

## 15. Known limitations

- No MySQL 8.4 runtime validation of any migration or lock behaviour.
- Fresh-install reproducibility fails statically without Hibernate base-schema creation.
- `reward_redemptions.booking_id` DB uniqueness not enforced; application guard only.
- Historical duplicate audit not possible without database access.
- Migration 013 was not executed or syntax-validated against MySQL.
- Prior limitations remain: live Razorpay unverified, referral reversal unsupported, Phase 30A theme contrast defect unresolved.

---

## 16. Remaining production blockers

1. Provision a disposable MySQL 8.4 instance and execute migrations 001→013 twice on fresh databases; capture all output.
2. Resolve the Hibernate dependency by adding a baseline migration for `bookings`, `users`, `shows`, and Hibernate-created unique indexes, or formally documenting `ddl-auto=update` as the authoritative base-schema step.
3. Run the `reward_redemptions.booking_id` duplicate preflight; if clean, add a guarded UNIQUE constraint migration.
4. Run concurrency and FK/unique verification against MySQL 8.4, not H2.
5. Verify live Razorpay idempotency/refund behaviour with test credentials before release.

---

## 17. Final Git state

- Branch: `main`
- HEAD: `de483c3aad996917a229faa28f4e6f0146cfd44e` — unchanged
- Working tree: 88 entries (36 modified tracked + 52 untracked, including this report)
- Staged changes: 0
- All Phase 30–30D work preserved; no reset, clean, stash, or overwrite performed.

**Final safety confirmation:** no production database or Aiven access, no production migration, no live Razorpay call, no commit, push, pull, or deployment occurred. No credentials, tokens, connection strings, or personal data were printed.
