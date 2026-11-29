# Migration 011 Execution Authorization Request

## Migration under review

- File: `backend/database/migrations/011_refund_integrity.sql`
- Introduced: commit `db38ace` (author: SiddayyaRH5 <siddusrh@gmail.com>)
- Purpose: refund integrity hardening — adds `refundable_amount_paise` and
  `version` to `booking_cancellation_units`; adds `allocation_key`,
  `attempt_count`, `last_attempt_at`, `uk_refund_allocation_key`,
  `fk_refund_cancellation_unit` to `booking_refunds`; creates
  `razorpay_unmatched_refund_events`.

## Exact policy wording (from the migration file)

- "Hibernate ddl-auto=update does not execute migrations; apply manually to a
  verified isolated database only."
- "Never run this file against Aiven/production from a local session."

## What is explicitly prohibited

- Executing migration 011 against Aiven/production from a local session
  (developer workstation, Git Bash, WSL, MySQL Workbench, local Docker).

## What is required

- Apply manually to a verified isolated database only.
- The production target is NOT an isolated database; it is the live production
  database containing customer booking, ticket, payment, refund, reward and
  support history.

## Proposed execution environment (GitHub-hosted runner)

The proposed workflow (`.github/workflows/production-database-migrations.yml`)
executes migration 011 inside a GitHub-hosted `ubuntu-latest` runner using a
`mysql:8.4` container, triggered by `workflow_dispatch`, gated by a protected
GitHub Environment (`production-database`) with required reviewers and an explicit
`confirm=EXECUTE` input.

Characteristics:
- Ephemeral, controlled, non-local cloud environment (not a developer session).
- Manual approval required before secrets are exposed.
- Concurrency-protected; timeout-bounded; fail-closed on checksum mismatch.
- Uses the unchanged existing runner and migration files.

## Authorization question

Does the migration owner approve executing migration 011 against Aiven
production via the GitHub-hosted runner described above?

The migration text does not explicitly name GitHub-hosted runners as permitted.
Under a strict reading, "verified isolated database only" may prohibit direct
production application regardless of execution host. Under a permissive reading,
the prohibition targets only local developer sessions, and a controlled hosted
runner with manual approval is acceptable (analogous to the approved Render
migration job).

## Written confirmation received

Owner authorization received (SiddayyaRH5, Project Owner). Recorded verbatim in
the conversation on 2026-11-29.

- [x] Authorized: GitHub-hosted execution preparation for migration 011.
- [x] Conditions accepted: production backup completion/recoverability verified
      before execution; DB identity, TLS and connection target verified; schema
      objects and migration history inspected and reconciled without fabrication;
      checksums match repository files exactly; duplicate blockers investigated
      and resolved via explicitly approved procedure; GitHub Environment
      protection and secret handling verified; runner safeguards retained; no
      deletion/overwrite of booking, ticket, refund, payment or user data.
- [x] Explicitly NOT approved: immediate execution. A separate final
      production-readiness confirmation is required.
- [x] Local execution against production remains prohibited.

**Status: AUTHORIZED for GitHub-hosted execution preparation (method approved),
conditional on all safety checks and a separate final execution approval.
Production execution remains blocked until those conditions are met.**

## Constraints honored

- Migration 011 was not modified.
- No migration was executed.
- No production mutation occurred.