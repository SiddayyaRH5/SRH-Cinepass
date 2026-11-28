# Migration validation (read-only)

Run `preflight.sql` against a database that mirrors production shape and data.
It performs **no writes**. Every query should return zero rows before the
corresponding constraint is considered safe.

| Query | Expected | If rows are returned |
|---|---|---|
| 1 | 0 rows | Blocks `014_reward_redemption_booking_unique.sql`. Resolve duplicates manually; never delete or merge financial records automatically. |
| 2 | 0 rows | Existing `shows` rows conflict with `uk_shows_movie_theatre_time`; migration 003's guarded index creation will skip. Resolve manually. |
| 3 | 0 rows | Duplicate refund allocation keys would break one-refund-per-seat accounting. Stop release. |
| 4–6 | 0 rows | Duplicate admission state would break per-seat admission. Stop release. |
| 7–11 | 0 rows | Orphaned financial/reward records. Stop release and repair with audited manual operations. |
| 12 | 0 rows | Unexpected status values. Stop release and investigate. |

Full safe validation procedure:

1. Provision a disposable MySQL 8.4 instance (do **not** use Aiven).
2. Restore a sanitised copy of the current schema/data, or build representative synthetic data.
3. Run `preflight.sql` and confirm zero rows for all blocking queries.
4. Apply migrations 000–014 with `backend/scripts/run-migrations.sh`.
5. Re-run preflight and verify constraints via `SHOW INDEX` / `SHOW CREATE TABLE`.
6. Start the application with `HIBERNATE_DDL_AUTO=validate`.
7. Repeat steps 2–6 on a second fresh database to prove clean-install reproducibility.
