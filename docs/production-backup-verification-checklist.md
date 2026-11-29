# Production Backup Verification Checklist

## Purpose

Capture and verify Aiven backup evidence before any production migration. Do not
claim a backup is verified based on a dashboard screenshot alone. Do not create,
modify or delete backups. Do not initiate restoration.

## Checklist (operator must complete)

- [ ] Aiven service name and identifier (e.g. `mysql-35843000`).
- [ ] Database identifier (intended production database, e.g. `defaultdb`).
- [ ] Backup identifier / reference (provider backup ID or snapshot reference).
- [ ] Backup completion status (success / partial / failed).
- [ ] Backup timestamp and timezone (UTC or local; record both).
- [ ] Backup retention period and expiry date.
- [ ] Backup creation method (automated daily / manual / PITR).
- [ ] Backup size and storage location.
- [ ] Whether the backup is from immediately before the proposed migration.
- [ ] Restore method documented (point-in-time vs full restore).
- [ ] Whether a restore test has been completed (date, result, target).
- [ ] Recovery point objective (RPO) agreed.
- [ ] Recovery time objective (RTO) agreed.
- [ ] Person responsible for approving restoration.
- [ ] Confirmation that the backup covers all application tables (bookings,
      tickets, payments, refunds, rewards, support, admissions, cancellation units).

## Evidence sources (non-secret metadata only)

- Aiven Console backup list (status, timestamp, size, location, retention).
- Aiven backup detail page (identifier, type, service binding).
- Restore-test record (if any) from the operator's runbook.

## Prohibited

- Do not paste credentials, connection strings or certificates into chat.
- Do not create, modify or delete production backups.
- Do not initiate a restore without separate authorization.
- Do not claim recoverability without a verified restore test or provider
  guarantee.