#!/usr/bin/env bash
# Apply SRH CinePass migrations in deterministic order with cross-instance locking.
# Requires a dedicated migration account with DDL privileges. Credentials are read
# from the environment and are never echoed.
set -euo pipefail

SCRIPT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
MIGRATIONS_DIR="$SCRIPT_DIR/../database/migrations"

: "${MIGRATION_DB_URL:?MIGRATION_DB_URL is required (jdbc:mysql://host:port/db)}"
: "${MIGRATION_DB_USER:?MIGRATION_DB_USER is required}"
: "${MIGRATION_DB_PASSWORD:?MIGRATION_DB_PASSWORD is required}"

case "$MIGRATION_DB_URL" in
  jdbc:mysql://*) ;;
  *) echo "Only jdbc:mysql:// URLs are supported" >&2; exit 1 ;;
esac

JDBC="${MIGRATION_DB_URL#jdbc:mysql://}"
JDBC="${JDBC%%\?*}"
HOSTPORT="${JDBC%%/*}"
DATABASE="${JDBC#*/}"
HOST="${HOSTPORT%%:*}"
PORT="${HOSTPORT##*:}"
if [ "$PORT" = "$HOSTPORT" ] || [ -z "$PORT" ]; then PORT=3306; fi

mysql_exec() {
  MYSQL_PWD="$MIGRATION_DB_PASSWORD" mysql \
    --host "$HOST" --port "$PORT" --user "$MIGRATION_DB_USER" \
    --database "$DATABASE" --batch --skip-column-names "$@"
}

VERSION="$(mysql_exec -e 'SELECT VERSION()')"
case "$VERSION" in
  8.4.*) ;;
  *) echo "Expected MySQL 8.4, found $VERSION" >&2; exit 1 ;;
esac

LOCKED="$(mysql_exec -e "SELECT GET_LOCK('cinepass_schema_migrations', 600)")"
if [ "$LOCKED" != "1" ]; then
  echo "Could not acquire migration lock; another instance may be migrating" >&2
  exit 1
fi
trap 'mysql_exec -e "SELECT RELEASE_LOCK(\"cinepass_schema_migrations\")" >/dev/null 2>&1 || true' EXIT

mysql_exec -e "CREATE TABLE IF NOT EXISTS schema_migrations (
  filename VARCHAR(120) NOT NULL PRIMARY KEY,
  checksum CHAR(64) NOT NULL,
  applied_at DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6)
) ENGINE=InnoDB"

for file in "$MIGRATIONS_DIR"/*.sql; do
  name="$(basename "$file")"
  checksum="$(sha256sum "$file" | cut -d' ' -f1)"
  existing="$(mysql_exec -e "SELECT checksum FROM schema_migrations WHERE filename='$name'")"

  if [ -n "$existing" ]; then
    if [ "$existing" != "$checksum" ]; then
      echo "Checksum mismatch for $name; migration was modified after application" >&2
      exit 1
    fi
    echo "Skip $name (already applied)"
    continue
  fi

  echo "Apply $name"
  mysql_exec < "$file"
  mysql_exec -e "INSERT INTO schema_migrations (filename, checksum) VALUES ('$name', '$checksum')"
done

echo "All migrations applied successfully"
