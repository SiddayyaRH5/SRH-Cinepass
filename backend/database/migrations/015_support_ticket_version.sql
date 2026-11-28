-- ============================================================
-- SRH CinePass Phase 33C - support ticket optimistic lock
--
-- Additive and idempotent. SupportTicket declares a @Version field,
-- but migration 008 never created the column. Hibernate ddl-auto=validate
-- therefore fails on an otherwise fully migrated database with:
--   Schema validation: missing column [version] in table [support_tickets]
--
-- Existing rows receive version = 0. No existing value is modified or
-- deleted, so no duplicate/orphan preflight is required for this change.
-- Never edit migrations 000-014 or rewrite their checksums.
-- ============================================================

SET @dbname = DATABASE();
SET @tablename = 'support_tickets';

SET @columnname = 'version';
SET @prepared_statement = (SELECT IF(
    (SELECT COUNT(*) FROM INFORMATION_SCHEMA.COLUMNS
     WHERE TABLE_SCHEMA = @dbname AND TABLE_NAME = @tablename
       AND COLUMN_NAME = @columnname) > 0,
    'SELECT 1',
    'ALTER TABLE support_tickets ADD COLUMN version BIGINT NOT NULL DEFAULT 0'
));
PREPARE alter_support_tickets FROM @prepared_statement;
EXECUTE alter_support_tickets;
DEALLOCATE PREPARE alter_support_tickets;
