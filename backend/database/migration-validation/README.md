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

## Manifest shape changes

The object manifest describes the schema at the end of all migrations. When a
later migration changes an existing attribute (for example `017` makes
`bookings.show_id` and `ticket_admissions.show_id` nullable and re-creates
`fk_core_bookings_show` with `ON DELETE SET NULL`), the historical row uses `-`
for that attribute and the later migration carries an explicit
`final-column`/`final-fk` row that enforces the final value. Those final rows
are ignored by `report`/`gate-repair` (the old shape is expected before the
pending migration runs) and are enforced only by `gate-complete` after all 19
migrations are applied. This keeps the pre-apply gate usable without weakening
post-apply verification.

Full safe validation procedure:

1. Provision a disposable MySQL 8.4 instance (do **not** use Aiven).
2. Restore a sanitised copy of the current schema/data, or build representative synthetic data.
3. Run `preflight.sql` and confirm zero rows for all blocking queries.
4. Apply migrations 000-018 with `backend/scripts/run-migrations.sh`.
5. Re-run preflight and verify constraints via `SHOW INDEX` / `SHOW CREATE TABLE`.
6. Start the application with `HIBERNATE_DDL_AUTO=validate`.
7. Repeat steps 2–6 on a second fresh database to prove clean-install reproducibility.

## Render release sequencing (manual gate)

The migration job (`render-migration.yaml`) and the web service (`render.yaml`)
are separate Render blueprints. **The migration job must complete successfully before the new backend version is started.** As defense in depth, the web
service's `preDeployCommand` runs
`backend/scripts/verify-deployment-schema.sh`, a **read-only** gate that aborts
the deploy unless every migration object exists and all 19 `schema_migrations`
rows match the repository checksums. This prevents a new backend from starting
on an incomplete schema; DDL still runs only through the protected migration
workflow or the one-off migration job. The exact operator sequence is:

1. Confirm the migration job's `MIGRATION_DB_URL`, `MIGRATION_DB_USER` and
   `MIGRATION_DB_PASSWORD` target the **same database** as the web service's
   `DB_URL`, `DB_USERNAME` and `DB_PASSWORD`. Never print or compare secret
   values directly; compare only host/port/database metadata.
2. Run the manual migration job from `render-migration.yaml`.
3. Verify the job log ends with `All migrations applied successfully` and that
   all 19 migrations (`000`-`018`) are recorded in `schema_migrations`.
4. If the job fails, **stop the release**. Do not deploy or restart the web
   service. Investigate preflight blockers or migration errors first.
5. Only after success, deploy/restart the web service and verify
   `/api/health/ready` returns `READY`.

`MIGRATION_LOCK_TIMEOUT` (optional, default `600` seconds) bounds how long the
runner waits for the `cinepass_schema_migrations` advisory lock. The lock is
held by one persistent MySQL connection for the entire run and released on
both success and failure.
