-- Profile and account-lifecycle fields for the users table.
--
-- Forward-only and idempotent: each column is added only when it is absent, so
-- the migration can be re-run safely and never rewrites existing data.
-- No DROP, TRUNCATE, DELETE or UPDATE.

-- phone
SET @has_col = (SELECT COUNT(*) FROM information_schema.columns
  WHERE table_schema=DATABASE() AND table_name='users' AND column_name='phone');
SET @stmt = IF(@has_col=0, 'ALTER TABLE users ADD COLUMN phone VARCHAR(20) NULL', 'SELECT 1');
PREPARE repair_stmt FROM @stmt; EXECUTE repair_stmt; DEALLOCATE PREPARE repair_stmt;

-- address_line1
SET @has_col = (SELECT COUNT(*) FROM information_schema.columns
  WHERE table_schema=DATABASE() AND table_name='users' AND column_name='address_line1');
SET @stmt = IF(@has_col=0, 'ALTER TABLE users ADD COLUMN address_line1 VARCHAR(255) NULL', 'SELECT 1');
PREPARE repair_stmt FROM @stmt; EXECUTE repair_stmt; DEALLOCATE PREPARE repair_stmt;

-- address_line2
SET @has_col = (SELECT COUNT(*) FROM information_schema.columns
  WHERE table_schema=DATABASE() AND table_name='users' AND column_name='address_line2');
SET @stmt = IF(@has_col=0, 'ALTER TABLE users ADD COLUMN address_line2 VARCHAR(255) NULL', 'SELECT 1');
PREPARE repair_stmt FROM @stmt; EXECUTE repair_stmt; DEALLOCATE PREPARE repair_stmt;

-- city
SET @has_col = (SELECT COUNT(*) FROM information_schema.columns
  WHERE table_schema=DATABASE() AND table_name='users' AND column_name='city');
SET @stmt = IF(@has_col=0, 'ALTER TABLE users ADD COLUMN city VARCHAR(100) NULL', 'SELECT 1');
PREPARE repair_stmt FROM @stmt; EXECUTE repair_stmt; DEALLOCATE PREPARE repair_stmt;

-- state
SET @has_col = (SELECT COUNT(*) FROM information_schema.columns
  WHERE table_schema=DATABASE() AND table_name='users' AND column_name='state');
SET @stmt = IF(@has_col=0, 'ALTER TABLE users ADD COLUMN state VARCHAR(100) NULL', 'SELECT 1');
PREPARE repair_stmt FROM @stmt; EXECUTE repair_stmt; DEALLOCATE PREPARE repair_stmt;

-- postal_code
SET @has_col = (SELECT COUNT(*) FROM information_schema.columns
  WHERE table_schema=DATABASE() AND table_name='users' AND column_name='postal_code');
SET @stmt = IF(@has_col=0, 'ALTER TABLE users ADD COLUMN postal_code VARCHAR(20) NULL', 'SELECT 1');
PREPARE repair_stmt FROM @stmt; EXECUTE repair_stmt; DEALLOCATE PREPARE repair_stmt;

-- country
SET @has_col = (SELECT COUNT(*) FROM information_schema.columns
  WHERE table_schema=DATABASE() AND table_name='users' AND column_name='country');
SET @stmt = IF(@has_col=0, 'ALTER TABLE users ADD COLUMN country VARCHAR(100) NULL', 'SELECT 1');
PREPARE repair_stmt FROM @stmt; EXECUTE repair_stmt; DEALLOCATE PREPARE repair_stmt;

-- deleted_at marks an anonymised, disabled account whose financial and audit
-- records are retained. The row is never physically deleted.
SET @has_col = (SELECT COUNT(*) FROM information_schema.columns
  WHERE table_schema=DATABASE() AND table_name='users' AND column_name='deleted_at');
SET @stmt = IF(@has_col=0, 'ALTER TABLE users ADD COLUMN deleted_at DATETIME(6) NULL', 'SELECT 1');
PREPARE repair_stmt FROM @stmt; EXECUTE repair_stmt; DEALLOCATE PREPARE repair_stmt;
