#!/usr/bin/env bash

set -Eeuo pipefail

SCRIPT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
PROJECT_ROOT="$(cd "$SCRIPT_DIR/../.." && pwd)"
SUPABASE_WORKDIR="$PROJECT_ROOT/supabase"
PHASE="Supabase startup"
ENV_FILE=""

on_error() {
    local status=$?
    trap - ERR
    [ -z "$ENV_FILE" ] || rm -f "$ENV_FILE"
    echo
    echo "$PHASE failed. Collecting diagnostics..." >&2
    bash "$SCRIPT_DIR/diagnose-local-deps.sh" || true
    exit "$status"
}
trap on_error ERR

DOCKER_HOST="$(bash "$SCRIPT_DIR/get-podman-socket.sh" 2>/dev/null)"
export DOCKER_HOST
echo "Using DOCKER_HOST: $DOCKER_HOST"
SOCKET_PATH="${DOCKER_HOST#unix://}"

# Recover containers left behind by an interrupted Podman/WSL shutdown.
DB_STATE="$(podman inspect --format '{{.State.Status}}' supabase_db_supabase 2>/dev/null || true)"
if [ "$DB_STATE" != "running" ]; then
    # Remove these first because older custom versions can break Podman's container listing.
    for container in supabase_auth_supabase supabase_inbucket_supabase; do
        if curl --silent --fail --max-time 5 --unix-socket "$SOCKET_PATH" \
            -X DELETE "http://localhost/v1.41/containers/$container?force=true" >/dev/null 2>&1 ||
            podman rm -f "$container" >/dev/null 2>&1; then
            echo "Removing orphaned container: $container"
        fi
    done
fi

if [ -n "$DB_STATE" ] && [ "$DB_STATE" != "running" ]; then
    PHASE="Supabase stale-container cleanup"
    echo "Found stale Supabase containers (database: $DB_STATE). Cleaning them up while preserving volumes..."
    "$SCRIPT_DIR/supabase.sh" stop --workdir "$SUPABASE_WORKDIR"
fi

if [ "$DB_STATE" != "running" ]; then
    PHASE="Supabase stale-container removal"
    # Supabase CLI can mistake stopped Podman containers for a running stack.
    # Docker API deletion does not remove named volumes unless v=true is requested.
    for container in \
        supabase_pooler_supabase \
        supabase_vector_supabase \
        supabase_analytics_supabase \
        supabase_imgproxy_supabase \
        supabase_studio_supabase \
        supabase_pg_meta_supabase \
        supabase_edge_runtime_supabase \
        supabase_storage_supabase \
        supabase_rest_supabase \
        supabase_realtime_supabase \
        supabase_kong_supabase \
        supabase_auth_supabase \
        supabase_inbucket_supabase \
        supabase_db_supabase; do
        CONTAINER_STATE="$(podman inspect --format '{{.State.Status}}' "$container" 2>/dev/null || true)"
        if [ -n "$CONTAINER_STATE" ] && [ "$CONTAINER_STATE" != "running" ]; then
            curl --silent --fail --max-time 5 --unix-socket "$SOCKET_PATH" \
                -X DELETE "http://localhost/v1.41/containers/$container?force=true" >/dev/null
            echo "Removed stale container: $container"
        fi
    done
fi

PHASE="Supabase startup"
"$SCRIPT_DIR/supabase.sh" start --workdir "$SUPABASE_WORKDIR" --exclude vector,logflare

# The CLI can lose external-auth settings when restoring from volumes.
PHASE="Supabase Auth customization"
GOTRUE_IMAGE="$(podman inspect --format '{{.Image}}' supabase_auth_supabase)"
GOTRUE_NETWORK="$(
    podman inspect \
        --format '{{range $name, $_ := .NetworkSettings.Networks}}{{$name}}{{end}}' \
        supabase_auth_supabase
)"
if [ -z "$GOTRUE_IMAGE" ] || [ -z "$GOTRUE_NETWORK" ]; then
    echo "Unable to inspect the Supabase Auth image or network." >&2
    false
fi

ENV_FILE="$(mktemp)"
podman inspect --format '{{range .Config.Env}}{{println .}}{{end}}' \
    supabase_auth_supabase >"$ENV_FILE"

cat >>"$ENV_FILE" <<ENVEOF
GOTRUE_SITE_URL=https://veneering-unbitten-hemstitch.ngrok-free.dev
API_EXTERNAL_URL=https://veneering-unbitten-hemstitch.ngrok-free.dev/auth/v1
GOTRUE_URI_ALLOW_LIST=https://veneering-unbitten-hemstitch.ngrok-free.dev,http://localhost:5173
ENVEOF

if [ -n "${GITHUB_OAUTH_SECRET:-}" ]; then
    cat >>"$ENV_FILE" <<ENVEOF
GOTRUE_EXTERNAL_GITHUB_ENABLED=true
GOTRUE_EXTERNAL_GITHUB_CLIENT_ID=Ov23liwFPuO95YlqL368
GOTRUE_EXTERNAL_GITHUB_SECRET=${GITHUB_OAUTH_SECRET}
GOTRUE_EXTERNAL_GITHUB_REDIRECT_URI=https://veneering-unbitten-hemstitch.ngrok-free.dev/auth/v1/callback
ENVEOF
fi

if [ -n "${DISCORD_CLIENT_ID:-}" ] && [ -n "${DISCORD_CLIENT_SECRET:-}" ]; then
    cat >>"$ENV_FILE" <<ENVEOF
GOTRUE_EXTERNAL_DISCORD_ENABLED=true
GOTRUE_EXTERNAL_DISCORD_CLIENT_ID=${DISCORD_CLIENT_ID}
GOTRUE_EXTERNAL_DISCORD_SECRET=${DISCORD_CLIENT_SECRET}
GOTRUE_EXTERNAL_DISCORD_REDIRECT_URI=https://veneering-unbitten-hemstitch.ngrok-free.dev/auth/v1/callback
ENVEOF
fi

podman stop supabase_auth_supabase >/dev/null
podman rm supabase_auth_supabase >/dev/null
podman run -d --name supabase_auth_supabase \
    --label com.supabase.cli.project=supabase \
    --network "$GOTRUE_NETWORK" --env-file "$ENV_FILE" "$GOTRUE_IMAGE" auth >/dev/null
rm -f "$ENV_FILE"
ENV_FILE=""
echo "Auth container patched with local OAuth settings"

# Expose Mailpit SMTP port 1025 to the host for Jakarta Mail.
PHASE="Supabase Mailpit customization"
MAILPIT_CONTAINER="supabase_inbucket_supabase"
if ! podman port "$MAILPIT_CONTAINER" 1025/tcp >/dev/null 2>&1; then
    podman stop "$MAILPIT_CONTAINER" >/dev/null 2>&1 || true
    podman rm "$MAILPIT_CONTAINER" >/dev/null 2>&1 || true
    podman run -d --name "$MAILPIT_CONTAINER" \
        --label com.supabase.cli.project=supabase \
        --network supabase_network_supabase \
        -e MP_SMTP_DISABLE_RDNS=true \
        -p 54324:8025 -p 1025:1025 \
        "public.ecr.aws/supabase/mailpit:v1.22.3" >/dev/null
    echo "Mailpit SMTP now available at localhost:1025"
fi
