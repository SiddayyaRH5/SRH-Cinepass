-- ============================================================
-- SRH CinePass — read-only validation of the three outstanding
-- stricter-nullability / version conflicts.
--
-- SAFETY: SELECT only. No SET, DDL, DML, PREPARE or EXECUTE.
-- No credentials are printed. Run only through the approved
-- read-only GitHub-hosted connection (or an authorized DBA).
--
-- Expected result for every query: 0 offending rows.
-- ============================================================

SELECT 'booking_seats.seat_number IS NULL' AS check_name,
       COUNT(*) AS offending_rows
FROM booking_seats
WHERE seat_number IS NULL;

SELECT 'seats.show_id IS NULL' AS check_name,
       COUNT(*) AS offending_rows
FROM seats
WHERE show_id IS NULL;

SELECT 'support_tickets.version NULL or negative' AS check_name,
       COUNT(*) AS offending_rows
FROM support_tickets
WHERE version IS NULL OR version < 0;

-- End of read-only validation.
