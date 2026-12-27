# SRH CinePass migration order

Migrations are plain MySQL 8.4 SQL scripts. There is no Flyway/Liquibase
runner in the project; apply them in **filename order** from the `backend`
directory:

```
000_core_schema.sql
001_create_tickets.sql
002_payment_recovery_and_webhook_events.sql
003_show_generation_and_lifecycle.sql
004_movie_lifecycle_and_automation.sql
005_movie_cast_and_trailer.sql
006_recommendations.sql
007_rewards_and_loyalty.sql
008_support_tickets.sql
009_ai_conversations.sql
010_cancellations_and_refunds.sql
011_refund_integrity.sql
012_seat_admissions.sql
013_reward_ledger_index.sql
014_reward_redemption_booking_unique.sql
015_support_ticket_version.sql
016_show_retention_index.sql
017_permanent_retention_snapshots.sql
018_email_otp_verification.sql
019_automation_run_retention_columns_repair.sql
020_audience_reviews.sql
021_user_seat_preferences.sql
022_repair_review_moderation_history.sql
023_repair_user_seat_preferences.sql
024_user_profile_and_account_lifecycle.sql
025_user_social_identities.sql
026_notification_centre.sql
027_movie_vibe_votes.sql
028_movie_vibe_review_text.sql
029_widen_email_otp_registration_hash.sql
```

`000` is mandatory on a fresh database: older migrations reference `bookings`,
`users`, `movie`, `shows`, `theatres`, `locations` and `seats`, which were
previously created implicitly by Hibernate `ddl-auto=update`.

All scripts are additive and use `CREATE TABLE IF NOT EXISTS` or guarded
`ALTER`s, so re-running them on an existing database is safe. `014` skips the
unique constraint if historical duplicate redemption rows exist; it never
deletes or merges rows. Run this preflight before relying on that constraint:

```sql
SELECT booking_id, COUNT(*) AS c
FROM reward_redemptions
WHERE booking_id IS NOT NULL
GROUP BY booking_id
HAVING c > 1;
```

All migration files above are discovered by `backend/scripts/run-migrations.sh` in
filename order. The runner records a SHA-256 checksum per filename in
`schema_migrations` and refuses to continue if a recorded checksum changes.
It holds the `cinepass_schema_migrations` advisory lock on one persistent
connection for the whole run.

Duplicate/orphan checks must be reviewed with
`backend/database/migration-validation/preflight.sql` before relying on the
guarded constraints, especially `003`/`004` unique indexes and `011` foreign
keys.

After migrations are applied, start the application with Hibernate in
validation mode (the default in `application.properties`; override locally
with `HIBERNATE_DDL_AUTO=update` only for development).
