# PHASE-30D — REWARDS, COUPONS & CANCELLATION ACCOUNTING REPORT

## 1. Executive summary

**Overall status: PASS WITH BLOCKERS.**

The accounting lifecycle was audited against the actual source (no Phase 30/30A/30B/30C report files exist in the repository — those reports were delivered in conversation only). Four real defects were found and fixed:

1. **Independent HALF_UP rounding per cancellation** under-reversed earned points and under-restored redeemed points when the seat count did not divide the point total evenly (e.g. 101 points over 4 seats: `25 × 4 = 100`, not 101). Replaced with cumulative-target deltas.
2. **Coupon restoration was blocked at the default `max-per-user = 1`** because the global usage check counted the usage being released. Fixed by excluding that usage from the limit evaluation.
3. **Coupon restoration used non-locking reads**, allowing concurrent cancellations to race. Fixed with row locks on the redemption and coupon rows.
4. **Reward/coupon React Query caches were not invalidated after cancellation**, so balances and coupon availability could remain stale. Fixed in `CancellationDialog.jsx`.

All accounting invariants are now verified by deterministic tests. Remaining blockers are environmental/architectural, not accounting defects: MySQL 8.4 migration execution, live Razorpay verification, and the absence of a DB unique constraint on `reward_redemptions.booking_id` (a service-level guard now covers it).

---

## 2. Initial Git state

| Item | Value |
|---|---|
| Branch | `main` |
| HEAD | `de483c3aad996917a229faa28f4e6f0146cfd44e` |
| Working tree entries | 80 (34 modified tracked + 46 untracked) |
| Staged changes | 0 |
| Unstaged diff | `34 files changed, 1362 insertions(+), 176 deletions(-)` |
| Existing work | All Phase 30 / 30A / 30B / 30C changes present and preserved |

No report files from earlier phases were found in the repository (`Get-ChildItem` for `*PHASE*REPORT*` returned nothing), so the audit was performed against source code only.

---

## 3. Existing architecture and accounting flow

| Stage | Owner | Transaction |
|---|---|---|
| Booking creation | `BookingService.createPendingBooking()` | `@Transactional`, seats locked by ID |
| Coupon application | `RewardService.reserveCoupon()` | `@Transactional`, coupon row locked `FOR UPDATE` |
| Points redemption | `RewardService.reservePoints()` → `applyPointsToBooking()` | `@Transactional`, reward account locked |
| Payment capture | Razorpay webhook → `RazorpayWebhookProcessor` → `BookingService.confirmPaidBooking()` | `@Transactional`, event-ID dedupe first |
| Points earning | `RewardService.creditPointsForBooking()` | Joins booking confirmation transaction; `EARN:BOOKING:{id}` idempotency |
| Partial/full cancellation | `CancellationService.cancel()` | `@Transactional`, booking → units → seats → admissions lock order |
| Refund calculation | `RefundCalculator` + seat allocation stored at confirmation | Pure integer paise |
| Earned reversal / redeemed restoration / coupon restoration | `RewardService` helpers called by `CancellationService` | Join cancellation transaction |
| Refund dispatch / reconciliation | `RefundDispatchService`, `RefundStateService` | Outside DB transaction; `REQUIRES_NEW` state writes |
| Admission | `TicketVerificationService.admitSeat()` | `@Transactional`, per-seat unique admission |

---

## 4. Files inspected

Backend: `RewardService`, `CancellationService`, `BookingService`, `TicketVerificationService`, `RefundCalculator`, `RefundDispatchService`, `RefundStateService`, `RazorpayWebhookProcessor`, `RazorpayWebhookService`, reward/coupon/cancellation/refund/admission entities and repositories, migrations `001`, `007`, `010`, `011`, `012`, and all relevant test classes.

Frontend: `CancellationDialog.jsx`, `Rewards.jsx`, `MyBookings.jsx`, `Ticket.jsx`, `StaffScanner.jsx`, `lib/tickets.js`, `lib/supportApi.js`, `lib/queryKeys.js`, and their tests.

---

## 5. Defects discovered

| # | Severity | Defect | Resolution | Status |
|---|---|---|---|---|
| D1 | HIGH | Per-cancellation HALF_UP rounding: 101 points / 4 seats reversed 25×4=100; cumulative total order-dependent and short | Cumulative-target delta accounting | **PASS** |
| D2 | HIGH | Coupon global limit counted the usage being released; default max=1 blocked all restoration | Evaluate `currentRedemptions - 1` for this booking's usage | **PASS** |
| D3 | HIGH | Coupon/redemption reads not locked; concurrent restores could both pass checks | `findByCodeForUpdate()` + `findByBookingIdForUpdate()` | **PASS** |
| D4 | MEDIUM | Reward/coupon query caches stale after cancellation | Invalidate `["rewards"]` and `["coupons"]` | **PASS** |
| D5 | LOW | `creditPointsForBooking()` did not require `PAID` | Added payment-status guard | **PASS** |
| D6 | LOW | Multiple point redemptions per booking were possible | Added `findByBookingId` guard in `reservePoints()` | **PASS** |
| D7 | LOW | `Movies.test.jsx` used async dynamic import + synchronous assertion, causing intermittent timeouts | Deterministic top-level `userEvent` import and `waitFor` | **PASS** |

---

## 6. Changes implemented

- `RewardService.java` — cumulative-target reversal/restoration; locked coupon restoration; effective global usage count; PAID guard on earning; duplicate redemption guard.
- `RewardRedemptionRepository.java` — `findByBookingIdForUpdate()`.
- `CancellationService.java` — passes cumulative cancelled-unit count to reward helpers.
- `CancellationDialog.jsx` — reward/coupon cache invalidation.
- `Movies.test.jsx` — deterministic async handling.
- New tests: `Phase30DTests.java` (13 tests), `Phase30DAccountingRollbackTests.java` (1 test).

No broad redesign was performed; existing locking, ledger, and idempotency architecture was reused.

---

## 7. Earned-points reversal results

**Policy:** cumulative target = `HALF_UP(earned × cancelledSeats / totalSeats)`; each request applies `target − alreadyReversed`. Final target at 100% cancellation equals the original earned amount exactly, regardless of order.

| Example | Sequence | Expected | Actual | Status |
|---|---|---|---|---|
| 4 seats, 101 earned | 1+1+1+1 | 101 | 101 | PASS |
| 4 seats, 101 earned | 2+1+1 | 101 | 101 | PASS |
| 4 seats, 101 earned | 1+2+1 | 101 | 101 | PASS |
| 4 seats, 101 earned | 4 (full) | 101 | 101 | PASS |
| 4 seats, 10 earned, repeated request | 1 seat + replay + different key | 3, no double reversal | 3 | PASS |
| Admitted seat | cancellation rejected | 0 reversed | 0 | PASS |

Account balance and ledger were asserted equal after every sequence (`available = 0`, `lifetime = 0`).

---

## 8. Redeemed-points restoration results

| Earned/Redeemed point total | Seats | Sequence | Expected restored | Actual | Status |
|---|---|---|---|---|---|
| 1 | 4 | 1+1+1+1 | 1 | 1 | PASS |
| 3 | 4 | 1+1+1+1 | 3 | 3 | PASS |
| 7 | 4 | 1+1+1+1 | 7 | 7 | PASS |
| 11 | 4 | 1+1+1+1 | 11 | 11 | PASS |
| 101 | 4 | 1+1+1+1 | 101 | 101 | PASS |
| 7 | 4 | 1 + 2 + remaining | 7 | 7 | PASS |
| 0 (no redemption) | 2 | full | 0 ledger rows | 0 | PASS |

A mixed-accounting test (11 earned, 7 redeemed, 4 seats) produced ledger net `+11 −11 +7 = 7` and account `available = 7` — **PASS**.

---

## 9. Coupon restoration results

**Current policy (unchanged):** restoration only on full cancellation; coupon must be active, unexpired, and below its global limit after releasing this booking's usage; per-user limit (`max-per-user = 1`) excludes only the redemption being released.

| Scenario | Expected | Actual | Status |
|---|---|---|---|
| Partial then full cancellation, max-per-user=1 | restored once, counter 1→0 | PASS | PASS |
| Partial only | not restored | not restored | PASS |
| Expired coupon | not restored | not restored | PASS |
| Global max=1 with this usage counted | restored (effective count 0) | PASS | PASS |
| Concurrent restoration attempts | one ledger entry, counter 0 | one, 0 | PASS |
| Duplicate cancellation key | no second restoration | PASS | PASS |

**Policy ambiguity documented:** "coupon remains eligible" could alternatively mean the coupon must have spare capacity *before* release (which would make restoration impossible at max capacity). This implementation interprets the released usage as no longer counting, which is the only interpretation that permits restoration under the configured default limit.

---

## 10. Concurrency and idempotency results

- Cancellation lock order (booking → locked units → locked seats → admissions) serializes accounting; reward account updates use `getOrCreateAccountForUpdate()`.
- Coupon and redemption rows are now locked before eligibility checks and counter updates.
- `reward_transactions.idempotency_key` is unique, providing DB-level replay protection for every ledger entry.
- Concurrent cancellation test: reversals and restorations never exceeded originals; balances never negative.
- Duplicate payment webhook after cancellation: no booking resurrection, no new EARN entry.
- Duplicate refund webhook: covered by Phase 30B terminal-state protection and re-verified via focused suites.
- Rollback test (mocked ledger failure): no cancellation, no refund, units still `ACTIVE`, booking still `CONFIRMED` — **PASS**.

H2 `READ_COMMITTED` tests exercise row locks but cannot prove MySQL 8.4 gap/next-key lock behaviour — see limitations.

---

## 11. Numerical examples and expected vs actual

| Case | Expected | Actual |
|---|---|---|
| 101 pts / 4 seats, cancel 1 then 3 | 25 + 76 = 101 | 25 + 76 = 101 |
| 101 pts / 4 seats, cancel 2 then 1 then 1 | 51 + 25 + 25 = 101 | 51 + 25 + 25 = 101 |
| 1 pt / 4 seats sequential | 1+0+0+0 = 1 | 1 |
| 7 pts / 4 seats sequential | 2+2+2+1 = 7 | 7 |
| Coupon max=1, current=1, full cancel | counter 0, 1 ledger row | counter 0, 1 row |

---

## 12. Migration changes

**No new migration was required.** Reviewed existing constraints:

- `reward_transactions.idempotency_key` UNIQUE (`007:37`) — ledger idempotency guaranteed.
- `reward_redemptions.idempotency_key` UNIQUE (`007:72`) — redemption idempotency guaranteed.
- `reward_accounts.user_id` UNIQUE (`007:21`) — account locking target is unique.
- `reward_coupons.code` UNIQUE (`007:56`) — coupon row-lock target is unique.
- Migrations `010` (cancellation/refunds) and `011` (refund integrity), `012` (seat admissions) remain additive and untouched.

**Residual gap:** `reward_redemptions.booking_id` has no DB unique constraint. A service-level guard now rejects a second redemption for a booking; a UNIQUE index would be unsafe to add without verifying existing data, so it was not added. MySQL 8.4 execution of any migration: **NOT TESTED**.

---

## 13. Tests executed and exact results

| Command | Result |
|---|---|
| `mvnw.cmd "-Dtest=Phase30DTests,Phase30DAccountingRollbackTests,Phase30BTests,Phase30CTests" test` | **PASS** — 13 + 1 + 22 + 7 tests, 0 failures |
| `mvnw.cmd test` | **PASS — 307 tests, 0 failures, 0 errors, 7 skipped** (MySQL Testcontainers skipped: no Docker) |
| `npm run lint` | **PASS** |
| `npm test -- --run` (first full run) | **FAIL** — `Movies.test.jsx` 2 failures (one heading-not-found, one 5000 ms timeout) |
| Investigated cause | Dynamic `import("@testing-library/user-event")` plus synchronous assertions under load; test harness hardened, no production change |
| `npm test -- --run` (final) | **PASS — 19 files, 130 tests** |
| `npm run build` | **PASS** — built in 19.97s |
| `git diff --check` | **PASS** — CRLF warnings only |

The first frontend failure was preserved and is reported above rather than hidden by repeated reruns.

---

## 14. Known limitations

- MySQL 8.4 migration execution and lock semantics: **NOT TESTED / BLOCKED** (no isolated instance).
- Live Razorpay create/refund/webhook behaviour: **NOT TESTED / BLOCKED**.
- Referral reward reversal remains unsupported (pre-existing Phase 30A limitation).
- `reward_redemptions.booking_id` lacks a DB unique constraint (service guard only).
- Coupon policy ambiguity documented in §9.
- Pre-existing light-theme Home hero contrast defect (Phase 30A TH4) remains out of scope.

---

## 15. Remaining production blockers

1. Execute and validate migrations 010–012 on a verified isolated MySQL 8.4 instance.
2. Verify provider idempotency and refund lifecycle with Razorpay test credentials (no live payments).
3. Decide and document the coupon-eligibility interpretation in §9 as an explicit business rule.
4. Consider adding a conditional UNIQUE index on `reward_redemptions.booking_id` after data audit.
5. Resolve the Phase 30A theme contrast defect before UI release.

---

## 16. Final Git state

- Branch: `main`
- HEAD: `de483c3aad996917a229faa28f4e6f0146cfd44e` — unchanged
- Working tree: 85 entries (36 modified tracked + 49 untracked, including this report), diff `36 files changed, 1394 insertions(+), 185 deletions(-)`
- Staged changes: 0
- This report was added as a new file; no earlier work was altered destructively.

---

## 17. Final safety confirmation

- No source or test file was reset, stashed, cleaned, or discarded.
- No commit, amend, push, pull, or deployment was performed.
- No Aiven or production database was accessed; no migration was executed against any remote database.
- No live Razorpay API call, payment, refund, or admission was triggered.
- No credentials, tokens, payment details, or personal information were exposed.
- All Phase 30–30C changes remain intact.

**Phase 30D is complete locally. No further phase was started.**
