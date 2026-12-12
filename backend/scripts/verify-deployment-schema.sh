#!/usr/bin/env bash
# Read-only pre-deploy gate for the Render web service.
#
# Render runs this after building the new image but BEFORE starting the new
# backend instance. It never executes DDL/DML and never mutates
# schema_migrations: it only proves that every baseline migration object
# exists and that the applied history matches the repository checksums. Extra
# rows for later migrations (020_audience_reviews, 021_user_seat_preferences,
# ...) are validated against their repository files too. If a migration has not
# been applied, the deploy is aborted and the previous backend keeps running.
#
# DB_URL / DB_USERNAME / DB_PASSWORD are the web service's normal environment
# variables. Credentials are never printed. DDL remains restricted to the
# protected production-database GitHub workflow or the one-off migration job.
set -euo pipefail

SCRIPT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
ROOT_DIR="$(cd "$SCRIPT_DIR/.." && pwd)"
MANIFEST="$ROOT_DIR/database/migration-validation/object-manifest.tsv"
MIGRATIONS="$ROOT_DIR/database/migrations"

: "${DB_URL:?DB_URL is required for the pre-deploy schema gate}"
: "${DB_USERNAME:?DB_USERNAME is required for the pre-deploy schema gate}"
: "${DB_PASSWORD:?DB_PASSWORD is required for the pre-deploy schema gate}"

export PROD_DB_URL="$DB_URL"
export PROD_DB_USER="$DB_USERNAME"
export PROD_DB_PASSWORD="$DB_PASSWORD"

TMP_DIR="$(mktemp -d)"
trap 'rm -rf "$TMP_DIR"' EXIT
REPORT="$TMP_DIR/object-report.tsv"
REPAIR="$TMP_DIR/missing-objects.sql"

echo ":: Pre-deploy schema gate: verifying every migration object (read-only)"
bash "$SCRIPT_DIR/verify-schema-objects.sh" \
  "$MANIFEST" "$REPORT" "$REPAIR" gate-complete

echo ":: Pre-deploy schema gate: verifying baseline checksums and applied history (read-only)"
bash "$SCRIPT_DIR/reconcile-baseline.sh" \
  "$REPORT" "$MIGRATIONS" gate

echo ":: Pre-deploy schema gate passed; the backend may start."
