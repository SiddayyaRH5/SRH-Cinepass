# SRH CinePass — Operations, Backup, Rollback & Scaling Runbook

## 1. Automated Backups & Restore Verification

- **Workflow**: `.github/workflows/database-backup.yml` runs daily at `02:15 UTC` (`07:45 IST`) and supports manual `workflow_dispatch`.
- **Method**: Read-only logical dump (`mysqldump --single-transaction --quick --skip-lock-tables --no-tablespaces --routines --triggers`), gzip-compressed with a `.sha256` checksum, uploaded as a 14-day workflow artifact.
- **Restore verification drill (monthly, non-production target ONLY)**:
  1. Download the latest `srh-cinepass-db-backup-*` artifact and verify checksum:
     ```bash
     sha256sum -c srh-cinepass-<timestamp>.sql.gz.sha256
     ```
  2. Restore into an isolated temporary MySQL/TiDB staging database:
     ```bash
     gunzip -c srh-cinepass-<timestamp>.sql.gz | mysql --host="$STAGING_HOST" --port="$STAGING_PORT" --user="$STAGING_USER" --ssl-mode=REQUIRED "$STAGING_DB"
     ```
  3. Confirm row counts for `movies`, `theatres`, `shows`, `bookings`, `tickets`, `schema_migrations`.
  4. Never restore over production without incident approval.

## 2. Automated Rollback & Post-Deploy Health Gate

- **Pre-deploy gate**: `render.yaml` runs `preDeployCommand: bash ./scripts/verify-deployment-schema.sh` and probes `/api/health/ready` (`SELECT 1`, 2s query timeout).
- **Post-deploy verification**: Run `.github/workflows/post-deploy-verify.yml` with the backend URL and optional expected `RENDER_GIT_COMMIT`.
- **Rollback steps**:
  1. If `/api/health/ready` fails or p95 latency / 5xx spikes after deploy, roll back immediately in **Render Dashboard → Events → Rollback to previous healthy deploy** (or redeploy previous healthy Vercel frontend deployment).
  2. Never run destructive SQL/DDL rollbacks; schema migrations must remain backward-compatible across N and N-1 app releases.
  3. Confirm recovery via `/health` (commit SHA), `/api/health/ready`, and `node scripts/check-api-latency.mjs`.

## 3. Structured Logging, Tracing & p95 Monitoring

- **Correlation IDs**: `RequestCorrelationFilter` propagates or generates `X-Request-Id`, binds `requestId` in SLF4J MDC, and logs method, path, status, and `durationMs` (no tokens, OTPs, passwords, or request bodies).
- **JSON structured logs**: Set `LOG_FORMAT=logstash` (or `ecs`) in production. Blank keeps readable console logs locally.
- **p95 / p99 latency histograms**: Enabled in `application.properties`:
  - `management.metrics.distribution.percentiles-histogram.http.server.requests=true`
  - `management.metrics.distribution.percentiles.http.server.requests=0.5,0.95,0.99`
  - `management.metrics.distribution.sla.http.server.requests=100ms,250ms,500ms,1s,2s`
  - `/actuator/health` is public (`show-details=when_authorized`); `/actuator/metrics/**` requires `ROLE_ADMIN`.
- **OpenTelemetry distributed tracing**:
  - Hooks configured via `TRACING_ENABLED`, `TRACING_SAMPLING_PROBABILITY` (default `0.1`), and `OTEL_EXPORTER_OTLP_ENDPOINT`.
  - Recommended zero-code-change production setup on Render: attach `opentelemetry-javaagent.jar` via `JAVA_TOOL_OPTIONS=-javaagent:/app/otel-javaagent.jar` with `OTEL_SERVICE_NAME=srh-cinepass` and `OTEL_EXPORTER_OTLP_ENDPOINT=<collector>`.
- **Suggested alert thresholds**:
  - Availability: `/api/health/ready` non-200 for > 2 minutes (page).
  - Error rate: HTTP 5xx > 1% over 5 minutes (page).
  - Latency: p95 > 500ms for catalogue reads or > 1500ms for bookings over 5 minutes (warn).
  - Circuit breakers: `razorpay` or `brevo` `OPEN` > 1 minute (page).
  - DB pool: Hikari pending connections > 0 sustained > 2 minutes (warn).

## 4. Horizontal Scaling Readiness Checklist (Toward 1M Users)

Before raising Render instance count above `1`:
- [ ] Keep API servers stateless (JWT + `tokenVersion` revocation; no HTTP session affinity required).
- [ ] Set `REDIS_ENABLED=true` with TLS (`REDIS_SSL_ENABLED=true`) so L2 cache, pub/sub invalidation, and `ActionRateLimiter` are shared across all nodes.
- [ ] Verify DB lease locking (`show_generation_lease`) and unique constraints remain active for schedulers.
- [ ] Upgrade `BackgroundJobQueue` from in-process `ThreadPoolExecutor` to a durable queue (Redis Streams / SQS / database outbox worker) before relying on multi-instance async job durability across restarts.
- [ ] Enable CDN edge caching for static assets (`immutable`) and Brotli compression; keep live seat availability and private user endpoints uncached (`Cache-Control: no-store`).
- [ ] Run load tests against a staging clone (never production) with realistic read/booking ratios before scaling concurrency targets.
