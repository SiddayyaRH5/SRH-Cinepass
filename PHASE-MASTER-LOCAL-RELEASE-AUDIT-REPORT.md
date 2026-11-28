# MASTER LOCAL RELEASE AUDIT — PASS

## Phase 1 — Repository and change audit — PASS

- Branch `main`, HEAD `e514d5cae2b3be5429663d9a83af5b3ec3917269`.
- No staged changes at audit start; all work unstaged/untracked.
- Modified files are limited to the approved Staff Access/Admin UI and expired-show retention work.
- Migrations `000`–`015` unchanged; `016_show_retention_index.sql` present and unique. Only the migrations README changed (documentation, not SQL).
- `client/index.html` contains no QA harness after browser QA; all temporary harnesses removed.
- Only `.env.example` placeholders exist; no real `.env`, secret, token, private key or build output in the change set.

## Phase 2 — Staff Access and Admin UI — PASS

- Staff Access uses semantic tokens in both themes; cyan Save button unchanged.
- Back to Website uses `<Link to="/">`; present on all 10 Admin routes.
- Shared `ThemeToggle` + global `ThemeContext`; no Admin-only theme state, no duplicate toggle on Admin routes.
- Browser-verified: theme switch persists across navigation and refresh; `cinepassToken`/`cinepassUser` remain present; profile and logout intact.

## Phase 3 — Expired-show retention — PASS

- `SHOW_RETENTION_CLEANUP_ENABLED` defaults to `false`; distinct from `SHOW_CLEANUP_ENABLED`.
- Upcoming/active/<30-day shows protected; orphaned old shows deleted; shows with history archived.
- Booking/ticket/payment/refund/reward/coupon/admission records protected; no cascade deletion.
- Bounded batches, `REQUIRES_NEW`, DB row-2 lease, idempotency and Asia/Kolkata boundary verified by tests.
- No HTTP endpoint can trigger cleanup; only the scheduler calls `runCleanup()`.
- Admin Shows archived toggle verified in browser with local fixtures.

## Phase 4 — Migration audit — PASS

- `015` adds `support_tickets.version BIGINT NOT NULL DEFAULT 0` (guarded).
- `016` adds guarded `idx_shows_show_time_status` matching the candidate query pattern.
- MySQL 8.4.13 fresh chain 000–016: 17 records; index present; version column correct.
- Upgrade 000–014 → 015 → 016: 17 records; both migrations applied successfully.
- Hibernate `validate` and `/api/health/ready` 200 READY on the migrated fresh database.

## Phase 5 — Automated testing — PASS

| Command | Result |
|---|---|
| `mvnw.cmd clean test` | 341 tests, 0 failures, 0 errors, 7 skipped; BUILD SUCCESS |
| `mvnw.cmd -DskipTests package` | BUILD SUCCESS |
| `npm test -- --run` | 20 files, 132 tests PASS |
| `npm run lint` | PASS |
| `npm run build` | PASS |
| `git diff --check` | PASS (CRLF warnings only) |

## Phase 6 — Responsive browser verification — PASS (mock data)

Public pages, Admin header, Staff Access and Admin Shows were browser-verified in both themes at 1920×1080, 1366×768, 768×1024, 390×844, 375×812 and 360×800. No document-level horizontal overflow; Admin Shows table uses an intentional internal horizontal scroll container on narrow screens. Screenshots were captured as session artifacts.

## Phase 7 — Security/data integrity — PASS

- `/api/admin/**` requires `ADMIN`; staff creation uses `PasswordEncoder`.
- Ticket/booking endpoints require authentication; rewards/support/tickets scoped to users.
- Cleanup has no public trigger; scheduler-only, lease-protected.
- SQL is JPA parameterised/prepared; migrations use guarded DDL; no financial history is deleted.
- No secrets or sensitive data exposed in reports or logs.

## Phase 8 — Local release gate — PASS

All mandatory local gates pass. No unresolved critical defect. Proceed to commit/push.
