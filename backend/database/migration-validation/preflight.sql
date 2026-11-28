-- ============================================================
-- SRH CinePass read-only migration preflight queries.
-- Run against a COPY / production-equivalent dataset only.
-- These queries NEVER modify data.
-- ============================================================

-- 1. Duplicate reward_redemptions.booking_id (blocks 014 UNIQUE).
SELECT booking_id, COUNT(*) AS duplicate_count
FROM reward_redemptions
WHERE booking_id IS NOT NULL
GROUP BY booking_id
HAVING COUNT(*) > 1;

-- 2. Duplicate show time combinations (blocks uk_shows_movie_theatre_time).
SELECT movie_id, theater_id, show_time, COUNT(*) AS duplicate_count
FROM shows
GROUP BY movie_id, theater_id, show_time
HAVING COUNT(*) > 1;

-- 3. Duplicate refund allocation keys (blocks uk_refund_allocation_key).
SELECT allocation_key, COUNT(*) AS duplicate_count
FROM booking_refunds
WHERE allocation_key IS NOT NULL
GROUP BY allocation_key
HAVING COUNT(*) > 1;

-- 4. Duplicate ticket admission keys (blocks uk_ticket_admission_key).
SELECT admission_key, COUNT(*) AS duplicate_count
FROM ticket_admissions
GROUP BY admission_key
HAVING COUNT(*) > 1;

-- 5. Duplicate ticket admission request IDs (blocks uk_ticket_admission_request).
SELECT request_id, COUNT(*) AS duplicate_count
FROM ticket_admissions
WHERE request_id IS NOT NULL
GROUP BY request_id
HAVING COUNT(*) > 1;

-- 6. Duplicate seat admissions (blocks uk_ticket_admission_seat).
SELECT booking_id, seat_number, COUNT(*) AS duplicate_count
FROM ticket_admissions
GROUP BY booking_id, seat_number
HAVING COUNT(*) > 1;

-- 7. Orphaned cancellation units.
SELECT cu.id, cu.booking_id
FROM booking_cancellation_units cu
LEFT JOIN bookings b ON b.id = cu.booking_id
WHERE b.id IS NULL;

-- 8. Orphaned refunds.
SELECT r.id, r.booking_id, r.cancellation_id
FROM booking_refunds r
LEFT JOIN bookings b ON b.id = r.booking_id
LEFT JOIN booking_cancellations c ON c.id = r.cancellation_id
WHERE b.id IS NULL OR c.id IS NULL;

-- 9. Orphaned admissions.
SELECT ta.id, ta.booking_id, ta.ticket_id
FROM ticket_admissions ta
LEFT JOIN bookings b ON b.id = ta.booking_id
LEFT JOIN tickets t ON t.id = ta.ticket_id
WHERE b.id IS NULL OR t.id IS NULL;

-- 10. Orphaned reward ledger rows.
SELECT rt.id, rt.user_id
FROM reward_transactions rt
LEFT JOIN reward_accounts ra ON ra.user_id = rt.user_id
WHERE ra.user_id IS NULL;

-- 11. Orphaned redemptions.
SELECT rr.id, rr.user_id
FROM reward_redemptions rr
LEFT JOIN reward_accounts ra ON ra.user_id = rr.user_id
WHERE ra.user_id IS NULL;

-- 12. Invalid cancellation/refund/admission status values.
SELECT 'booking_cancellations' AS source, status FROM booking_cancellations
WHERE status NOT IN ('NONE','REQUESTED','PROCESSING','PENDING','PARTIAL','FULL','MANUAL_REVIEW','FAILED')
UNION ALL
SELECT 'booking_refunds', status FROM booking_refunds
WHERE status NOT IN ('REQUESTED','PROCESSING','PENDING','PROCESSED','FAILED','MANUAL_REVIEW')
UNION ALL
SELECT 'ticket_admissions.seat', status FROM (
  SELECT DISTINCT 'ACTIVE' AS status FROM ticket_admissions
  WHERE seat_number NOT IN (SELECT seat_number FROM booking_cancellation_units)
) invalid_admission_status;
