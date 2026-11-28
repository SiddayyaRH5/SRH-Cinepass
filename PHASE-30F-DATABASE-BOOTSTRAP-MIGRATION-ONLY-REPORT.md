# PHASE-30F — COMPLETE DATABASE BOOTSTRAP & MIGRATION-ONLY SCHEMA REPORT

## 1. Executive summary

**Overall status: PASS WITH BLOCKERS.**

The migration chain is now self-contained: a new baseline migration `000_core_schema.sql` creates every table that was previously created only by Hibernate `ddl-auto=update`, and a new additive migration `014_reward_redemption_booking_unique.sql` enforces the one-redemption-per-booking invariant only when existing data permits it. Production Hibernate schema management is switched to **validate** by default, with an explicit local override.

All regression suites pass (backend **315 tests**, frontend **130 tests**, lint and build PASS, `git diff --check` PASS).

**Blockers:** no genuine MySQL 8.4 environment was available (Docker daemon unavailable; local MySQL is 26.7.0 and not confirmed disposable), so fresh-install execution, Hibernate `validate` startup against MySQL, and MySQL-specific constraint/concurrency behaviour are **BLOCKED / NOT TESTED**. The chain was verified statically and with H2-only tests.

---

## 2. Initial Git state

| Item | Value |
|---|---|
| Branch | `main` |
| HEAD | `de483c3aad996917a229faa28f4e6f0146cfd44e` |
| Working tree entries | 88 (36 modified tracked + 52 untracked) |
| Staged changes | 0 |
| Unstaged diff | `36 files changed, 1397 insertions(+), 188 deletions(-)` |
| Existing work | All Phase 30–30E changes present and preserved |

Phase 30–30E reports on disk: `PHASE-30D-...` and `PHASE-30E-...`; earlier phase reports were only available in conversation. The audit used source and migration files as ground truth.

---

## 3. Existing database architecture

- 39 JPA entity classes (enums excluded) mapping 30+ tables.
- Spring Boot 4 / Hibernate with `spring.jpa.hibernate.ddl-auto=update` in main configuration; test profiles use `create-drop`.
- No Flyway or Liquibase migration runner; migrations are plain SQL files executed manually.
- Timestamps use `DATETIME(6)` and the application's IST `BusinessTime` clock.
- Monetary values use `BIGINT` paise in Phase 30+ tables; older booking totals use `DOUBLE`.
- Enums are stored as `VARCHAR` strings.
- All Phase 30+ migrations use `IF NOT EXISTS` / guarded `ALTER`s and `ON DELETE RESTRICT` for financial history.

Full inventory was built by comparing every `@Entity/@Table/@Column/@JoinColumn` declaration with `CREATE TABLE`/`ALTER TABLE` statements in migrations 001–013.

---

## 4. Entity-to-migration comparison

| Entity/table | Created by | Status |
|---|---|---|
| `users` | **nothing** → now `000` | FIXED |
| `locations` | **nothing** → now `000` | FIXED |
| `movie` | **nothing** → now `000` | FIXED |
| `theatres` | **nothing** → now `000` | FIXED |
| `shows` | **nothing** → now `000` | FIXED |
| `seats` | **nothing** → now `000` | FIXED |
| `bookings` | **nothing** → now `000` | FIXED |
| `booking_seats` (`@ElementCollection`) | **nothing** → now `000` | FIXED |
| `theatre_verifications` | **nothing** → now `000` | FIXED |
| `tickets` | 001 | PASS |
| `razorpay_webhook_events` | 002 | PASS |
| `show_generation_lease` | 003 | PASS |
| `automation_run` | 004 | PASS |
| `movie_interactions`, `user_preferences` | 006 | PASS |
| `reward_accounts`, `reward_transactions`, `reward_coupons`, `reward_redemptions`, `referrals` | 007 | PASS |
| `support_tickets`, `support_notifications`, `support_messages` | 008 | PASS |
| `ai_conversations`, `ai_chat_messages` | 009 | PASS |
| `booking_cancellation_units`, `booking_cancellations`, `booking_refunds` | 010 | PASS |
| `razorpay_unmatched_refund_events` | 011 | PASS |
| `ticket_admissions` | 012 | PASS |

Column-level checks confirmed that 000 includes the columns later guarded-added by 002 (`payment_recovery_*`), 004/005 (movie lifecycle/cast), 003 (`shows.status` + `uk_shows_movie_theatre_time`), 007 (booking reward columns) and 010 (`captured_amount_paise`, `cancellation_status`), so applying the chain on a fresh DB does not conflict with those guarded ALTERs.

---

## 5. Missing schema objects discovered

- Nine base tables listed in §4 existed only via Hibernate schema update.
- `uk_bookings_razorpay_order` (entity `@Column(unique=true)`) had no migration.
- `uk_shows_movie_theatre_time` was in 003 but depended on a Hibernate-created `shows` table.
- `booking_seats` collection table had no migration.
- `idx_reward_transactions_ref` existed as JPA `@Index` but not in migration 007 (fixed in Phase 30E via 013).
- One-redemption-per-booking invariant had no DB constraint (resolved in §7).

---

## 6. Migration changes

| File | Change |
|---|---|
| `000_core_schema.sql` | **New baseline** — creates `users`, `locations`, `movie`, `theatres`, `shows`, `seats`, `bookings`, `booking_seats`, `theatre_verifications` with PKs, FKs, unique keys and indexes. Must be applied before 001 on fresh installs; no-op on existing installs. |
| `014_reward_redemption_booking_unique.sql` | **New** — conditionally adds `uk_reward_redemptions_booking` after duplicate preflight; never deletes/merges rows. |
| `README.md` | **New** — documents full ordered chain, baseline rationale, duplicate preflight, and Hibernate mode. |
| `application.properties` | `spring.jpa.hibernate.ddl-auto=${HIBERNATE_DDL_AUTO:validate}` — migrations own schema; Hibernate validates. Tests override to `create-drop`. |
| `Phase30FMigrationInventoryTests.java` | **New** — 4 static migration inventory tests. |

No previously applied migration was edited. All new SQL is additive and idempotent.

---

## 7. Reward redemption uniqueness decision

**Decision: one redemption per booking is the intended model** — `findByBookingId()` returns `Optional`, `reservePoints()` rejects a second row (Phase 30D, H2-tested), and both restoration helpers use `findByBookingIdForUpdate()` expecting one row.

**Resolution:** migration 014 adds the UNIQUE constraint only if:

1. the constraint does not already exist, and
2. `SELECT booking_id FROM reward_redemptions WHERE booking_id IS NOT NULL GROUP BY booking_id HAVING COUNT(*) > 1` returns zero rows.

If duplicates exist, the migration deliberately skips the constraint; no financial record is deleted or merged. Historical duplicate resolution remains a manual operation with an explicit preflight query in `README.md` and the Phase 30E/30F reports.

Status: application-level prevention **PASS (H2)**; DB constraint **BLOCKED** for existing installations until the preflight is run against a real database; fresh-install constraint **PASS (static)**.

---

## 8. Hibernate configuration changes

- Main: `validate` by default (migrations own schema).
- Local override: `HIBERNATE_DDL_AUTO=update` for entity iteration only.
- Test profile remains `create-drop` (`application.properties` in test resources) so existing tests are unchanged.
- No global Hibernate setting was changed to make tests pass.

Runtime startup validation against a migrated MySQL 8.4 database: **NOT TESTED** (BLOCKED by environment).

---

## 9. Fresh-install validation results

- Static ordering and inventory: **PASS** — 4 new inventory tests verify file order, baseline table inventory, absence of destructive SQL, and presence of the reward index/unique constraint.
- Complete chain execution on fresh MySQL: **BLOCKED**.
- Second fresh-database reproducibility run: **BLOCKED**.
- H2 schema constraint tests: **PASS (H2 only)** — they verify Hibernate-mapped unique keys and the application redemption guard; they are not MySQL evidence.

---

## 10. MySQL version and environment

| Check | Result |
|---|---|
| Docker CLI | `29.9.2` |
| Docker daemon | unavailable (`npipe:////./pipe/dockerDesktopLinuxEngine` missing) |
| Local MySQL service | `MySQL267`, binary `Ver 26.7.0` — not 8.4, not confirmed disposable |
| Connection to any database | None performed |
| Production/Aiven access | None |

MySQL 8.4 runtime validation: **BLOCKED**. No H2 or MariaDB result is presented as MySQL compatibility evidence.

---

## 11. Backend and frontend regression results

| Command | Result |
|---|---|
| `mvnw.cmd "-Dtest=Phase30FMigrationInventoryTests,Phase30BTests,Phase30CTests,Phase30DTests,Phase30DAccountingRollbackTests,Phase30ESchemaTests" test` | **PASS** — 4 + 22 + 7 + 13 + 1 + 4 tests (one initial migration test failure from comment text was investigated and fixed by stripping SQL comments) |
| `mvnw.cmd -Dtest=Phase30FMigrationInventoryTests test` | **PASS — 4 tests** |
| `mvnw.cmd test` (full backend) | **PASS — 315 tests, 0 failures, 0 errors, 7 skipped** — BUILD SUCCESS |
| `npm run lint` | **PASS** |
| `npm test -- --run` | **PASS — 19 files, 130 tests** |
| `npm run build` | **PASS** — built in 27.05s |
| `git diff --check` | **PASS** — CRLF warnings only |

No frontend source change was needed in Phase 30F.

---

## 12. Remaining limitations

- MySQL 8.4 execution, `SHOW CREATE TABLE`/`SHOW INDEX` verification and Hibernate `validate` startup are BLOCKED.
- Historical duplicate redemption rows cannot be inspected without a DB connection.
- 000 adds a composite UNIQUE key on `shows(movie_id, theater_id, show_time)`; if a legacy production DB has duplicates, applying 000 is a no-op (table already exists) and 003's guarded index creation will also skip — the duplicate issue remains latent and must be checked during migration validation.
- No migration runner is configured; operators must apply files in documented order.
- Prior limitations remain: live Razorpay unverified, referral reversal unsupported, Phase 30A theme contrast defect unresolved.

---

## 13. Production blockers

1. Obtain a disposable MySQL 8.4 instance and execute 000→014 in order on two fresh databases; capture output and inspect schema.
2. Run the duplicate-redemption and duplicate-show preflights against the production-equivalent dataset before relying on the new constraints.
3. Verify application startup with `HIBERNATE_DDL_AUTO=validate` against the migrated schema and execute critical repository operations.
4. Re-run concurrency tests on MySQL 8.4 (H2 lock semantics are not sufficient evidence).
5. Complete the live Razorpay test-mode verification before release.

---

## 14. Final Git state

- Branch: `main`
- HEAD: `de483c3aad996917a229faa28f4e6f0146cfd44e` — unchanged
- Working tree: 93 entries (36 modified tracked + 57 untracked, including this report)
- Staged changes: 0
- All Phase 30–30E work preserved; no reset, clean, stash, or destructive operation performed.

**Final safety confirmation:** no production database or Aiven access, no production migration, no live Razorpay call, no commit, push, pull or deployment occurred. No credentials, tokens, connection strings or personal data were printed.

**Phase 30F is complete locally. Production readiness is not claimed.**
