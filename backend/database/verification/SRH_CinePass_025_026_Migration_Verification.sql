-- SRH CinePass: read-only verification for migrations 025 and 026.
--
-- STRICTLY READ-ONLY. Every statement is a SELECT against
-- information_schema or the application tables. It never creates, alters,
-- drops, inserts, updates, deletes or repairs anything.
--
-- schema_migrations columns (filename, checksum, applied_at) match the
-- definition in backend/scripts/run-migrations.sh.
--
-- Run with the production read-only account, for example:
--   mysql --defaults-extra-file=<mode-0600 file> --host=<host> --port=<port> \
--         --user=<user> --database=defaultdb --protocol=TCP --ssl-mode=REQUIRED \
--         --table < SRH_CinePass_025_026_Migration_Verification.sql

SELECT 'identity' AS section,
       DATABASE() AS database_name,
       CURRENT_USER() AS connected_account,
       VERSION() AS mysql_version;

-- Actual shape of the history table (column names are never assumed).
SELECT 'schema_migrations_structure' AS section;
SELECT column_name, column_type, is_nullable, column_key, extra
FROM information_schema.columns
WHERE table_schema = DATABASE() AND table_name = 'schema_migrations'
ORDER BY ordinal_position;

SELECT 'schema_migrations_history' AS section;
SELECT filename, checksum, applied_at
FROM schema_migrations
ORDER BY filename;

SELECT 'migration_025_026_records' AS section;
SELECT filename, checksum, applied_at
FROM schema_migrations
WHERE filename IN ('025_user_social_identities.sql', '026_notification_centre.sql')
ORDER BY filename;

SELECT 'expected_checksums' AS section;
SELECT '025_user_social_identities.sql' AS filename,
       'C61B2F4FF9F4287C3791A459B81F5F265064E515FAE505F814912882E1E4A8F1' AS expected_sha256
UNION ALL
SELECT '026_notification_centre.sql',
       '5BCD6AFF9BF28728BCEEF4B2F8487AC74BF25349B0339D66962BC64C07DBFB6F';

-- Table existence (a LEFT JOIN, so a missing table is reported, not an error).
SELECT 'expected_tables' AS section;
SELECT expected.table_name,
       (t.table_name IS NOT NULL) AS exists_now,
       t.engine,
       t.table_collation
FROM (
    SELECT 'user_social_identities' AS table_name
    UNION ALL SELECT 'user_notifications'
    UNION ALL SELECT 'notification_preferences'
) expected
LEFT JOIN information_schema.tables t
       ON t.table_schema = DATABASE() AND t.table_name = expected.table_name
ORDER BY expected.table_name;

SELECT 'columns' AS section;
SELECT table_name, column_name, column_type, is_nullable, column_default, extra
FROM information_schema.columns
WHERE table_schema = DATABASE()
  AND table_name IN ('user_social_identities', 'user_notifications', 'notification_preferences')
ORDER BY table_name, ordinal_position;

SELECT 'indexes' AS section;
SELECT table_name, index_name, seq_in_index, column_name, non_unique
FROM information_schema.statistics
WHERE table_schema = DATABASE()
  AND table_name IN ('user_social_identities', 'user_notifications', 'notification_preferences')
ORDER BY table_name, index_name, seq_in_index;

SELECT 'foreign_keys' AS section;
SELECT table_name, constraint_name, column_name,
       referenced_table_name, referenced_column_name
FROM information_schema.key_column_usage
WHERE table_schema = DATABASE()
  AND table_name IN ('user_social_identities', 'user_notifications', 'notification_preferences')
  AND referenced_table_name IS NOT NULL
ORDER BY table_name, constraint_name, ordinal_position;

SELECT 'foreign_key_rules' AS section;
SELECT table_name, constraint_name, update_rule, delete_rule
FROM information_schema.referential_constraints
WHERE constraint_schema = DATABASE()
  AND table_name IN ('user_social_identities', 'user_notifications', 'notification_preferences')
ORDER BY table_name, constraint_name;

SELECT 'shows_show_time_index' AS section;
SELECT index_name, seq_in_index, column_name, non_unique
FROM information_schema.statistics
WHERE table_schema = DATABASE()
  AND table_name = 'shows'
  AND index_name = 'idx_shows_show_time'
ORDER BY seq_in_index;

-- Approximate row counts (information_schema never fails on a missing table).
SELECT 'row_counts' AS section;
SELECT table_name, table_rows
FROM information_schema.tables
WHERE table_schema = DATABASE()
  AND table_name IN ('user_social_identities', 'user_notifications', 'notification_preferences');

-- Data-preservation spot check: existing customers must remain.
SELECT 'users_preserved' AS section, COUNT(*) AS user_count FROM users;
