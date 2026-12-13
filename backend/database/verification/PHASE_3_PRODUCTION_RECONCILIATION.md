# Phase 3 - Production Migration History Reconciliation

Date: 2026-12-13
Branch: `feat/srh-cinepass-production-recovery` (base `7b7da89f`)
Access: no production connection was made or is made by this document.

## 1. Verified production facts (owner supplied)

- `schema_migrations` contains **17 records**; the actual filenames/checksums/timestamps were **not supplied**.
- The query for the `025` and `026` history rows returned **zero rows**.
- Tables `user_social_identities`, `notification_preferences` and `user_notifications` **exist**.
- 33 column metadata rows, 18 index metadata rows and 3 foreign-key rows were returned.
- `shows.idx_shows_show_time` exists.
- All three new foreign keys reference `users(id)`.

These facts prove the objects were executed manually. They do **not** prove that the complete
migration files ran successfully or that every column/constraint matches the migration SQL.

## 2. Migration history schema and runner behaviour (from source)

`backend/scripts/run-migrations.sh`:

- `schema_migrations(filename VARCHAR(120) PRIMARY KEY, checksum CHAR(64) NOT NULL,
  applied_at DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6))`.
- Discovers `"$MIGRATIONS_DIR"/*.sql`, i.e. lexical order of zero-padded names.
- For each file: computes the file SHA-256; if a row exists, skips only when the checksum
  matches, otherwise aborts; executes the whole file on one persistent connection under a
  MySQL advisory lock; inserts the history row only after successful execution.
- A failure leaves **no** row but may leave partially executed DDL (MySQL DDL auto-commits).

## 3. Migration-by-migration comparison

Production history status: `000-016` = present but values **NOT PROVIDED** (only the count 17 is
known); `017-026` = **NOT VERIFIED** (the 17 rows may include some of them; nothing is assumed).
Object status: `025/026` = existence confirmed by the owner, structure only partially compared;
`000-024` = not supplied.

| # | Migration | Source SHA-256 (authoritative) | Production history | Checksum compared |
|---|---|---|---|---|
| 000 | 000_core_schema.sql | 51883464...5CD52A | ROW EXISTS (values NOT PROVIDED) | No |
| 001 | 001_create_tickets.sql | 153131FF...11041A | ROW EXISTS (values NOT PROVIDED) | No |
| 002 | 002_payment_recovery_and_webhook_events.sql | B9399B53...49ECE | ROW EXISTS (values NOT PROVIDED) | No |
| 003 | 003_show_generation_and_lifecycle.sql | 51568C44...30959 | ROW EXISTS (values NOT PROVIDED) | No |
| 004 | 004_movie_lifecycle_and_automation.sql | C3A8A555...1094 | ROW EXISTS (values NOT PROVIDED) | No |
| 005 | 005_movie_cast_and_trailer.sql | 12B7C3A9...F4AEAB | ROW EXISTS (values NOT PROVIDED) | No |
| 006 | 006_recommendations.sql | FCD190CB...79CFBA | ROW EXISTS (values NOT PROVIDED) | No |
| 007 | 007_rewards_and_loyalty.sql | E1C0FE02...3FF027 | ROW EXISTS (values NOT PROVIDED) | No |
| 008 | 008_support_tickets.sql | A6B9A669...0D9FE7 | ROW EXISTS (values NOT PROVIDED) | No |
| 009 | 009_ai_conversations.sql | 09574AA9...C0E0995 | ROW EXISTS (values NOT PROVIDED) | No |
| 010 | 010_cancellations_and_refunds.sql | EA94AB8B...871795 | ROW EXISTS (values NOT PROVIDED) | No |
| 011 | 011_refund_integrity.sql | F36E6D9E...EB18F9 | ROW EXISTS (values NOT PROVIDED) | No |
| 012 | 012_seat_admissions.sql | 39FC0C1F...F00B9 | ROW EXISTS (values NOT PROVIDED) | No |
| 013 | 013_reward_ledger_index.sql | 89F18EE5...264BD58 | ROW EXISTS (values NOT PROVIDED) | No |
| 014 | 014_reward_redemption_booking_unique.sql | F19D66EF...284C8D | ROW EXISTS (values NOT PROVIDED) | No |
| 015 | 015_support_ticket_version.sql | 77B3741B...8E3C9B | ROW EXISTS (values NOT PROVIDED) | No |
| 016 | 016_show_retention_index.sql | 37DF4E88...254A393C | ROW EXISTS (values NOT PROVIDED) | No |
| 017 | 017_permanent_retention_snapshots.sql | 79E16273...34FB91 | NOT VERIFIED | No |
| 018 | 018_email_otp_verification.sql | 0418115F...596639 | NOT VERIFIED | No |
| 019 | 019_automation_run_retention_columns_repair.sql | DC8F9F1F...406C2A | NOT VERIFIED | No |
| 020 | 020_audience_reviews.sql | 15FDE8F6...D0B35 | NOT VERIFIED | No |
| 021 | 021_user_seat_preferences.sql | BA1E0860...26DBC0 | NOT VERIFIED | No |
| 022 | 022_repair_review_moderation_history.sql | 5ACF538A...CA842B | NOT VERIFIED | No |
| 023 | 023_repair_user_seat_preferences.sql | BA87FA22...0BE16A | NOT VERIFIED | No |
| 024 | 024_user_profile_and_account_lifecycle.sql | 4AC0042E...F2B69 | NOT VERIFIED | No |
| 025 | 025_user_social_identities.sql | C61B2F4F...1E4A8F1 | **ZERO ROWS** | No |
| 026 | 026_notification_centre.sql | 5BCD6AFF...7DBFB6F | **ZERO ROWS** | No |

Note: `025`/`026` source checksums match the expected values; the 17 history rows cannot be
matched to migrations without their actual values.

## 4. Object validation (owner metadata vs source)

| Object | Existence | Structure |
|---|---|---|
| user_social_identities | CONFIRMED | PARTIALLY CONFIRMED (2 indexes, 1 FK reported; columns not individually matched) |
| notification_preferences | CONFIRMED | PARTIALLY CONFIRMED (PK, unique user index, FK reported) |
| user_notifications | CONFIRMED | PARTIALLY CONFIRMED (PK, dedupe, user-created, user-read, category indexes, FK reported) |
| shows.idx_shows_show_time | CONFIRMED | CONFIRMED (index exists) |

Nothing is marked fully verified: the owner output was summarised as counts, not compared
column by column with the entity mappings.

## 5. Runner risks

- **017-024 in history**: if all rows exist with matching checksums, the runner skips them.
- **Any 017-024 row missing**: the runner would attempt that file. Earlier migrations are not
  guaranteed idempotent (e.g. plain `ALTER TABLE ... ADD COLUMN` in older files), so re-running
  could fail with "duplicate column" partway through a file - a real risk that must be checked
  file by file before any execute run.
- **025/026 objects exist but have no history rows**: the runner re-executes them. Both use
  `CREATE TABLE IF NOT EXISTS` and `information_schema`-guarded index/constraint creation, so
  they are idempotent and would then record truthful history. This is the safe path.
- **Checksum mismatch**: the runner aborts - correct.
- **Partial execution**: no history row, but partial DDL may remain; the guarded DDL of 022-026
  makes a retry safe, older migrations need review.

## 6. Recovery options

| Option | Risk | Prerequisite |
|---|---|---|
| A. Protected workflow after backup + preflight | Medium: re-executes every unrecorded file, including possibly non-idempotent 017-024 | Verified backup, preflight, approval, per-file review of 017-024 |
| B. Insert history rows manually | High: fabricates evidence; forbidden by safety rules | - |
| C. Object-level reconciliation in the runner | Medium code change to a production-critical script | Review and tests |
| D. Forward-only reconciliation migration | Low, but does not record the true history of 025/026 | Approval; the runner would still try 017-019 if unrecorded |

**Recommended**: first obtain the full 17-row history output, then run the read-only preflight.
If only 025/026 lack rows, Option A is safe because those files are idempotent. If any of
017-024 lack rows, review those files individually before approving any execute run.

## 7. Still required from the owner

1. The complete `SELECT filename, checksum, applied_at FROM schema_migrations ORDER BY filename;` output.
2. The full column/index/FK detail of the three new tables (the raw query output).
3. A verified recent Aiven backup and restore readiness.
