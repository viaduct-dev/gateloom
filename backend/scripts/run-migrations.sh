#!/bin/bash
# Run Flyway migrations for core and all installed modules.
#
# Flyway is available in the builder Docker stage only. This script is called
# during the Docker build (not at runtime) so the runtime image needs no
# database tooling.
#
# Each module has a conf file in /app/flyway/<module>.conf that points Flyway
# at /app/migrations/<module>/ and scopes it to its own schema. Modules whose
# migration directory doesn't exist are silently skipped — this is how optional
# modules stay optional.
#
# First-deploy safety: baselineOnMigrate=true in every conf file means Flyway
# will stamp the current DB state as "already applied" rather than trying to
# re-run migrations that were applied by the old bash runner.

set -e

FLYWAY_BIN="${FLYWAY_HOME:+${FLYWAY_HOME}/flyway}"
FLYWAY_BIN="${FLYWAY_BIN:-flyway}"
FLYWAY_CONF_DIR="${FLYWAY_CONF_DIR:-/app/flyway}"
MIGRATIONS_DIR="${MIGRATIONS_DIR:-/app/migrations}"

if [ -z "$DATABASE_URL" ]; then
    echo "[Migrations] ERROR: DATABASE_URL is required"
    exit 1
fi

# Flyway requires a JDBC URL with user/password passed separately.
# DATABASE_URL format: postgresql://user:password@host:port/db?params
# Extract components so JDBC doesn't choke on dotted usernames (Supabase pooler).
_url_no_scheme="${DATABASE_URL#postgresql://}"
_url_no_scheme="${_url_no_scheme#postgres://}"
DB_USER="${_url_no_scheme%%:*}"
_rest="${_url_no_scheme#*:}"
DB_PASSWORD="${_rest%%@*}"
_rest="${_rest#*@}"
DB_HOST="${_rest%%/*}"
_rest="${_rest#*/}"
DB_NAME="${_rest%%\?*}"
DB_PARAMS="${_rest#*\?}"
# If no query params, DB_PARAMS == DB_NAME; clear it
[ "$DB_PARAMS" = "$DB_NAME" ] && DB_PARAMS="sslmode=require"
JDBC_URL="jdbc:postgresql://${DB_HOST}/${DB_NAME}?${DB_PARAMS}"

if ! command -v "$FLYWAY_BIN" &>/dev/null && ! "$FLYWAY_BIN" --version &>/dev/null 2>&1; then
    echo "[Migrations] ERROR: Flyway not found at $FLYWAY_BIN"
    exit 1
fi

if [ ! -d "$MIGRATIONS_DIR/core" ] || [ -z "$(ls -A "$MIGRATIONS_DIR/core"/*.sql 2>/dev/null)" ]; then
    echo "[Migrations] ERROR: core migrations not found at $MIGRATIONS_DIR/core"
    exit 1
fi

if [ ! -f "$FLYWAY_CONF_DIR/core.conf" ]; then
    echo "[Migrations] ERROR: core Flyway config not found at $FLYWAY_CONF_DIR/core.conf"
    exit 1
fi

run_module() {
    local module="$1"
    local conf="$FLYWAY_CONF_DIR/${module}.conf"
    local dir="$MIGRATIONS_DIR/$module"

    if [ ! -d "$dir" ] || [ -z "$(ls -A "$dir"/*.sql 2>/dev/null)" ]; then
        echo "[Migrations] [$module] No migration files — skipping"
        return
    fi

    if [ ! -f "$conf" ]; then
        echo "[Migrations] [$module] No conf file at $conf — skipping"
        return
    fi

    echo "[Migrations] [$module] Running Flyway migrate..."
    "$FLYWAY_BIN" -configFiles="$conf" -url="$JDBC_URL" -user="$DB_USER" -password="$DB_PASSWORD" migrate
    echo "[Migrations] [$module] Done."
}

# Core always runs first
run_module "core"

# Flyway keeps a lock on its history table until migrate() returns, so the
# RLS change for that table must be applied in a separate connection.
echo "[Migrations] Securing flyway_schema_history..."
java -cp "/app/build/install/viaduct-backend/lib/*" com.example.FlywayHistorySecurityKt
echo "[Migrations] flyway_schema_history secured."

# Auto-discover all other modules
for conf_file in "$FLYWAY_CONF_DIR"/*.conf; do
    module=$(basename "$conf_file" .conf)
    [ "$module" = "core" ] && continue
    run_module "$module"
done

echo "[Migrations] All modules complete."
