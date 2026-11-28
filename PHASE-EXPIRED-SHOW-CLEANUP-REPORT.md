# PHASE — AUTOMATED EXPIRED SHOW CLEANUP & DATABASE RETENTION

## 1. Existing show lifecycle behavior — AUDIT PASS

| Finding | Evidence |
|---|---|
| `Show` stores one IST wall-clock `LocalDateTime showTime` and a nullable `ShowStatus` (`SCHEDULED`, `EXPIRED`, `COMPLETED`, `CANCELLED`) | `entity/Show.java`, `entity/ShowStatus.java` |
| Legacy null status is treated as `SCHEDULED` throughout queries | `ShowRepository.AVAILABLE_SHOW_PREDICATE`, `markExpired` |
| Existing `ShowCleanupService` only moves shows past a 45-minute grace period from `SCHEDULED`/null to `EXPIRED`; it deletes nothing | `service/ShowCleanupService.java`, `ShowRepository.markExpired` |
| `ShowScheduler` runs status expiry every 10 minutes IST and generation daily at 02:00 IST | `scheduler/ShowScheduler.java` |
| Movie retirement archives movies after 14 days and never deletes shows/bookings/tickets/payments | `service/MovieLifecycleService.java` |
| `ShowService.deleteShow()` already refuses physical deletion when bookings exist; it marks the show `CANCELLED` and deletes seats only for booking-free shows | `service/ShowService.java` |
| Default Admin Shows listing used `findAll()`, so retained historical shows accumulated indefinitely | `service/ShowService.getAllShows()`, `client/src/pages/Admin/ListShows.jsx` |

Show classes identified: upcoming (`showTime > now`), active/running (`showTime <= now` within grace), past (`showTime <= now`), cancelled (`CANCELLED`), completed/expired, and orphaned (no dependent records).

## 2. Database dependency analysis — AUDIT PASS

| Dependent object | Relationship | Cleanup rule |
|---|---|---|
| `bookings` | `fk_core_bookings_show` → `shows(id) ON DELETE RESTRICT` | Any booking blocks physical deletion |
| `tickets` | via `booking_id` → bookings | Protected transitively by booking check |
| `booking_seats`, `booking_cancellations`, `booking_cancellation_units`, `booking_refunds`, rewards/coupons | via bookings | Protected transitively by booking check |
| `ticket_admissions` | `show_id` column plus `booking_id` | Explicit `existsByShowId` guard added |
| `seats` | `show_id`, no FK constraint | Active booked/reserved seats block physical deletion; generated unused seats are removed with an orphaned show |
| QR verification | `tickets.verification_token` via booking | Protected transitively |
| Payment/refund history | booking columns + refund rows | Protected transitively |

No cascade deletion is used. No booking, ticket, payment, refund, reward or admission row can be removed by this feature.

## 3. Retention policy — IMPLEMENTED

- Property: `app.shows.lifecycle.retention-days=${SHOW_RETENTION_DAYS:30}`.
- Eligibility: `showTime < now.minusDays(30)` only; status must be `SCHEDULED`/null/`EXPIRED`/`COMPLETED`/`CANCELLED` (never `ARCHIVED`).
- Upcoming and recently finished shows are never touched.
- Orphaned eligible shows (no bookings, admissions or active seat reservations) are physically deleted together with their generated seats.
- Eligible shows with any dependent history are moved to new status `ARCHIVED`, preserved in full, and excluded from the default listing.
- Full 30 complete days required: a show exactly at the threshold is retained; one minute older is eligible.
- Calculations use `LocalDateTime.now(clock)` with the injected `BusinessTime.clock()` (`Asia/Kolkata`) and IST wall-clock `showTime`.

## 4. Physical deletion vs archival — DECISION

| Case | Decision |
|---|---|
| Past, no dependent records | Physical deletion of show + generated seats |
| Past with bookings/tickets/payments/refunds/admissions | `ARCHIVED` status; no data changed |
| Cancelled old show with history | Same archival protection as completed shows |
| Upcoming/active/recent | No action |

## 5. Scheduler, feature flag and locking — IMPLEMENTED

| Item | Value |
|---|---|
| Feature flag | `SHOW_RETENTION_CLEANUP_ENABLED`, default **false** (`app.shows.retention.enabled`) |
| Cron | `SHOW_RETENTION_CLEANUP_CRON` default `0 15 3 * * *` (03:15 IST) |
| Timezone | `Asia/Kolkata`, matching existing scheduler convention |
| Batch size | `SHOW_RETENTION_BATCH_SIZE`, default 100, capped at 1000 |
| Max batches | `SHOW_RETENTION_MAX_BATCHES`, default 100 |
| Cross-instance lock | Reuses `show_generation_lease` table with **row id 2**; conditional UPDATE lease, 30-minute default expiry; separate from generation row id 1 |
| Conflict avoidance | 03:15 runs after 02:00 generation and away from the 10-minute status-expiry job |

## 6. Implementation files

**Added**
- `service/ExpiredShowCleanupService.java` — orchestration, lease, bounded batch loop, reporting.
- `service/ExpiredShowCleanupBatch.java` — `REQUIRES_NEW` per-batch transaction; archive/delete decision.
- `service/ShowRetentionLeaseService.java` — row-2 lease.
- `controller/AdminShowRetentionController.java` — `/api/admin/shows/archived` and `/api/admin/shows/retention`.
- `database/migrations/016_show_retention_index.sql`.
- Tests: `ExpiredShowCleanupServiceTests.java`, `ExpiredShowCleanupDisabledTests.java`.

**Modified**
- `entity/ShowStatus.java` — added `ARCHIVED`.
- `repository/ShowRepository.java` — candidate page, non-archived listing, archived listing.
- `repository/SeatRepository.java` — active reservation count guard.
- `repository/TicketAdmissionRepository.java` — `existsByShowId` guard.
- `scheduler/ShowScheduler.java` — new retention entry point.
- `service/ShowService.java` — default listing excludes archived.
- `application.properties` — retention configuration.
- `client/src/lib/api.js`, `client/src/pages/Admin/ListShows.jsx` — archived inspection toggle, status column, retention summary.
- Migration README / validation README / Phase 33A report / inventory tests — counts updated to 17 migrations.

Migrations `000`–`015` were not modified.

## 7. Admin Shows page — PASS

- Default list excludes `ARCHIVED` shows; upcoming/active remain visible.
- "Inspect archived shows" toggle loads the admin-only archived endpoint; archived rows show `ARCHIVED` status and are read-only (edit/delete disabled).
- Retention status line shows enabled flag, retention days and last lease execution time when available.
- Archived shows are explicitly labelled as retained history, not deleted.

## 8. Database performance — PASS (static) / execution plan NOT TESTED

Inspected existing indexes: `idx_shows_show_time`, `idx_shows_theatre_show_time`, `uk_shows_movie_theatre_time`. Added only `idx_shows_show_time_status ON shows(show_time, status)` in migration 016 to cover the retention range scan. No other indexes added. Actual `EXPLAIN` plans were not captured.

## 9. Tests and results

| Check | Result |
|---|---|
| Upcoming shows never deleted | PASS |
| Active shows never deleted | PASS |
| Shows less than 30 days past retained | PASS |
| Eligible orphan shows deleted | PASS |
| Shows with bookings preserved/archived | PASS |
| Shows with tickets preserved/archived | PASS |
| Shows with payment/refund history preserved/archived | PASS |
| Shows with admission records preserved/archived | PASS |
| Cancelled shows follow same retention protection | PASS |
| Repeat runs idempotent | PASS |
| Bounded batch processing (5 shows, batch size 2 → 3 batches) | PASS |
| Concurrent execution blocked by lease | PASS (H2 lease row) |
| Asia/Kolkata 30-day boundary | PASS |
| Disabled configuration prevents execution | PASS |
| Database failure mid-run cannot corrupt completed batches | PARTIAL — `REQUIRES_NEW` design verified structurally; injected failure test NOT TESTED |
| Full backend suite | PASS — 341 tests, 0 failures, 0 errors, 7 skipped |
| Backend package | PASS |
| Frontend tests | PASS — 19 files, 130 tests |
| Frontend lint / build | PASS |
| `git diff --check` | PASS (CRLF warnings only) |
| MySQL 8.4.13 fresh migration 000–016 | PASS — 17 records, index present |
| Hibernate `validate` + `/api/health/ready` on migrated MySQL 8.4 | PASS — HTTP 200 READY |

## 10. Remaining risks / NOT TESTED

- No production cleanup was executed; only disposable local data.
- MySQL 8.4 `EXPLAIN` plans for the new index were not captured.
- Injected mid-run database failure test was not implemented; batch isolation relies on `REQUIRES_NEW`.
- Archived-show UI was implemented but not visually re-screenshotted in this phase.
- Existing 10-minute status-expiry job remains unchanged by design.

## 11. Safety confirmation

No production data was touched. No Aiven connection, Render deployment, Vercel deployment, environment change, Razorpay operation, production cleanup, migration against production, commit or push was performed. No migration 000–015 was edited. Local disposable MySQL and HTTP services were stopped after validation.
