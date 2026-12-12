-- Read-only production diagnosis for the audience review and seat-preference
-- schema.
--
-- Run through the protected Production Database Migrations workflow (or the
-- Render migration job) with the read-only production account. Every statement
-- is a SELECT; nothing is created, altered or deleted. It never prints
-- credentials, JDBC URLs or customer rows.
--
-- Usage (inside a MySQL 8.4 client with the production credentials):
--   mysql --defaults-extra-file=<mode-0600 file> --host=<host> --port=<port> \
--         --user=<user> --database=defaultdb --protocol=TCP --ssl-mode=REQUIRED \
--         --table < backend/database/migration-validation/diagnose-review-schema.sql

SELECT 'identity' AS section,
       DATABASE() AS database_name,
       CURRENT_USER() AS connected_account,
       VERSION() AS server_version;

-- Migration history: versions, checksums and order.
SELECT 'schema_migrations' AS section;
SELECT EXISTS (
           SELECT 1 FROM information_schema.tables
           WHERE table_schema = DATABASE() AND table_name = 'schema_migrations'
       ) AS schema_migrations_exists;
SELECT filename, LEFT(checksum, 12) AS checksum_prefix, applied_at
FROM schema_migrations
ORDER BY filename;

-- Expected review migrations recorded or not.
SELECT 'expected_review_migrations' AS section;
SELECT expected.filename,
       (sm.filename IS NOT NULL) AS recorded
FROM (
    SELECT '020_audience_reviews.sql' AS filename
    UNION ALL SELECT '021_user_seat_preferences.sql'
    UNION ALL SELECT '022_repair_review_moderation_history.sql'
) AS expected
LEFT JOIN schema_migrations sm ON sm.filename = expected.filename;

-- Review tables.
SELECT 'review_tables' AS section;
SELECT t.table_name,
       t.engine,
       t.table_collation,
       t.table_rows
FROM information_schema.tables t
WHERE t.table_schema = DATABASE()
  AND t.table_name IN (
      'movie_reviews',
      'movie_review_votes',
      'movie_review_reports',
      'movie_review_moderation_history'
  )
ORDER BY t.table_name;

-- Moderation-history columns.
SELECT 'moderation_history_columns' AS section;
SELECT column_name, column_type, is_nullable, column_default, extra
FROM information_schema.columns
WHERE table_schema = DATABASE()
  AND table_name = 'movie_review_moderation_history'
ORDER BY ordinal_position;

-- Moderation-history indexes.
SELECT 'moderation_history_indexes' AS section;
SELECT index_name, seq_in_index, column_name, non_unique
FROM information_schema.statistics
WHERE table_schema = DATABASE()
  AND table_name = 'movie_review_moderation_history'
ORDER BY index_name, seq_in_index;

-- Moderation-history foreign keys.
SELECT 'moderation_history_foreign_keys' AS section;
SELECT constraint_name, column_name,
       referenced_table_name, referenced_column_name
FROM information_schema.key_column_usage
WHERE table_schema = DATABASE()
  AND table_name = 'movie_review_moderation_history'
  AND referenced_table_name IS NOT NULL
ORDER BY constraint_name, ordinal_position;

-- Row counts only; no review or customer content is returned.
SELECT 'row_counts' AS section;
SELECT 'movie_reviews' AS table_name, COUNT(*) AS row_count FROM movie_reviews
UNION ALL
SELECT 'movie_review_votes', COUNT(*) FROM movie_review_votes
UNION ALL
SELECT 'movie_review_reports', COUNT(*) FROM movie_review_reports
UNION ALL
SELECT 'movie_review_moderation_history', COUNT(*) FROM movie_review_moderation_history;

-- User seat preferences (repaired by 023 when absent). Row count comes from
-- information_schema so the script still runs when the table is missing.
SELECT 'user_seat_preferences' AS section;
SELECT table_name, engine, table_collation, table_rows
FROM information_schema.tables
WHERE table_schema = DATABASE() AND table_name = 'user_seat_preferences';

SELECT 'user_seat_preferences_columns' AS section;
SELECT column_name, column_type, is_nullable, column_default
FROM information_schema.columns
WHERE table_schema = DATABASE() AND table_name = 'user_seat_preferences'
ORDER BY ordinal_position;

SELECT 'user_seat_preferences_indexes' AS section;
SELECT index_name, seq_in_index, column_name, non_unique
FROM information_schema.statistics
WHERE table_schema = DATABASE() AND table_name = 'user_seat_preferences'
ORDER BY index_name, seq_in_index;

SELECT 'user_seat_preferences_foreign_keys' AS section;
SELECT constraint_name, column_name, referenced_table_name, referenced_column_name
FROM information_schema.key_column_usage
WHERE table_schema = DATABASE()
  AND table_name = 'user_seat_preferences'
  AND referenced_table_name IS NOT NULL
ORDER BY constraint_name, ordinal_position;
