#!/usr/bin/env bash

set -Eeuo pipefail

SCRIPT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
PROJECT_ROOT="$(cd "$SCRIPT_DIR/../.." && pwd)"
SUPABASE_WORKDIR="$PROJECT_ROOT/supabase"
PHASE="Supabase startup"
ENV_FILE=""

# shellcheck source=load-local-env.sh
source "$SCRIPT_DIR/load-local-env.sh"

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

podman_api() {
    podman --remote --url "$DOCKER_HOST" "$@"
}

# Recover containers left behind by an interrupted Podman/WSL shutdown.
DB_STATE="$(podman_api inspect --format '{{.State.Status}}' supabase_db_supabase 2>/dev/null || true)"
if [ "$DB_STATE" != "running" ]; then
    # Remove these first because older custom versions can break Podman's container listing.
    for container in supabase_auth_supabase supabase_inbucket_supabase; do
        if curl --silent --fail --max-time 5 --unix-socket "$SOCKET_PATH" \
            -X DELETE "http://localhost/v1.41/containers/$container?force=true" >/dev/null 2>&1 ||
            podman_api rm -f "$container" >/dev/null 2>&1; then
            echo "Removing orphaned container: $container"
        fi
    done
fi

if [ -n "$DB_STATE" ] && [ "$DB_STATE" != "running" ]; then
    PHASE="Supabase stale-container cleanup"
    echo "Found stale Supabase containers (database: $DB_STATE). Cleaning them up while preserving volumes..."
    "$SCRIPT_DIR/supabase.sh" stop --workdir "$SUPABASE_WORKDIR"
fi

PHASE="Supabase startup"
"$SCRIPT_DIR/supabase.sh" start --workdir "$SUPABASE_WORKDIR" --exclude vector,logflare

PHASE="Local database migrations"
(
    cd "$PROJECT_ROOT/backend"
    ./gradlew migrateLocal
)
podman_api exec supabase_db_supabase \
    psql -U postgres -d postgres -c "NOTIFY pgrst, 'reload schema';" >/dev/null

# The CLI can lose external-auth settings when restoring from volumes.
PHASE="Supabase Auth customization"
GOTRUE_IMAGE="$(podman_api inspect --format '{{.Image}}' supabase_auth_supabase)"
GOTRUE_NETWORK="$(
    podman_api inspect \
        --format '{{range $name, $_ := .NetworkSettings.Networks}}{{$name}}{{end}}' \
        supabase_auth_supabase
)"
if [ -z "$GOTRUE_IMAGE" ] || [ -z "$GOTRUE_NETWORK" ]; then
    echo "Unable to inspect the Supabase Auth image or network." >&2
    false
fi

ENV_FILE="$(mktemp)"
podman_api inspect --format '{{range .Config.Env}}{{println .}}{{end}}' \
    supabase_auth_supabase >"$ENV_FILE"

LOCAL_FRONTEND_URL="${LOCAL_FRONTEND_URL:-http://localhost:5173}"
LOCAL_FRONTEND_URL="${LOCAL_FRONTEND_URL%/}"
LOCAL_AUTH_URL="${LOCAL_AUTH_URL:-http://127.0.0.1:54321}"
LOCAL_AUTH_URL="${LOCAL_AUTH_URL%/}"
PUBLIC_AUTH_URL="$LOCAL_AUTH_URL"
if [ -n "${NGROK_DOMAIN:-}" ]; then
    NGROK_HOST="${NGROK_DOMAIN#http://}"
    NGROK_HOST="${NGROK_HOST#https://}"
    NGROK_HOST="${NGROK_HOST%/}"
    PUBLIC_AUTH_URL="https://$NGROK_HOST"
fi

REDIRECT_URLS="http://localhost:5173,http://localhost:5173/onboard"
REDIRECT_URLS="$REDIRECT_URLS,http://127.0.0.1:5173,http://127.0.0.1:5173/onboard"
case ",$REDIRECT_URLS," in
    *",$LOCAL_FRONTEND_URL,"*) ;;
    *) REDIRECT_URLS="$REDIRECT_URLS,$LOCAL_FRONTEND_URL,$LOCAL_FRONTEND_URL/onboard" ;;
esac

# Remove settings restored from a previous auth container before adding the
# current developer's configuration.
FILTERED_ENV_FILE="${ENV_FILE}.filtered"
awk -F= '
    $1 !~ /^(GOTRUE_SITE_URL|API_EXTERNAL_URL|GOTRUE_URI_ALLOW_LIST)$/ &&
    $1 !~ /^GOTRUE_EXTERNAL_(GITHUB|DISCORD)_(ENABLED|CLIENT_ID|SECRET|REDIRECT_URI)$/
' "$ENV_FILE" >"$FILTERED_ENV_FILE"
mv "$FILTERED_ENV_FILE" "$ENV_FILE"

cat >>"$ENV_FILE" <<ENVEOF
GOTRUE_SITE_URL=$LOCAL_FRONTEND_URL
API_EXTERNAL_URL=$PUBLIC_AUTH_URL/auth/v1
GOTRUE_URI_ALLOW_LIST=$REDIRECT_URLS
ENVEOF

GITHUB_STATUS="disabled"
if [ -n "${GITHUB_OAUTH_CLIENT_ID:-}" ] && [ -n "${GITHUB_OAUTH_SECRET:-}" ]; then
    cat >>"$ENV_FILE" <<ENVEOF
GOTRUE_EXTERNAL_GITHUB_ENABLED=true
GOTRUE_EXTERNAL_GITHUB_CLIENT_ID=${GITHUB_OAUTH_CLIENT_ID}
GOTRUE_EXTERNAL_GITHUB_SECRET=${GITHUB_OAUTH_SECRET}
GOTRUE_EXTERNAL_GITHUB_REDIRECT_URI=$PUBLIC_AUTH_URL/auth/v1/callback
ENVEOF
    GITHUB_STATUS="enabled"
else
    echo "GOTRUE_EXTERNAL_GITHUB_ENABLED=false" >>"$ENV_FILE"
fi

DISCORD_STATUS="disabled"
if [ -n "${DISCORD_CLIENT_ID:-}" ] && [ -n "${DISCORD_CLIENT_SECRET:-}" ]; then
    cat >>"$ENV_FILE" <<ENVEOF
GOTRUE_EXTERNAL_DISCORD_ENABLED=true
GOTRUE_EXTERNAL_DISCORD_CLIENT_ID=${DISCORD_CLIENT_ID}
GOTRUE_EXTERNAL_DISCORD_SECRET=${DISCORD_CLIENT_SECRET}
GOTRUE_EXTERNAL_DISCORD_REDIRECT_URI=$PUBLIC_AUTH_URL/auth/v1/callback
ENVEOF
    DISCORD_STATUS="enabled"
else
    echo "GOTRUE_EXTERNAL_DISCORD_ENABLED=false" >>"$ENV_FILE"
fi

podman_api stop supabase_auth_supabase >/dev/null
podman_api rm supabase_auth_supabase >/dev/null
podman_api run -d --name supabase_auth_supabase \
    --label com.supabase.cli.project=supabase \
    --network "$GOTRUE_NETWORK" --env-file "$ENV_FILE" "$GOTRUE_IMAGE" auth >/dev/null
rm -f "$ENV_FILE"
ENV_FILE=""
echo "Auth URL: $PUBLIC_AUTH_URL"
echo "OAuth callback URL: $PUBLIC_AUTH_URL/auth/v1/callback"
echo "Frontend URL: $LOCAL_FRONTEND_URL"
echo "OAuth providers: GitHub $GITHUB_STATUS, Discord $DISCORD_STATUS"

# Expose Mailpit SMTP port 1025 to the host for Jakarta Mail.
PHASE="Supabase Mailpit customization"
MAILPIT_CONTAINER="supabase_inbucket_supabase"
if ! podman_api port "$MAILPIT_CONTAINER" 1025/tcp >/dev/null 2>&1; then
    podman_api stop "$MAILPIT_CONTAINER" >/dev/null 2>&1 || true
    podman_api rm "$MAILPIT_CONTAINER" >/dev/null 2>&1 || true
    podman_api run -d --name "$MAILPIT_CONTAINER" \
        --label com.supabase.cli.project=supabase \
        --network supabase_network_supabase \
        -e MP_SMTP_DISABLE_RDNS=true \
        -p 54324:8025 -p 1025:1025 \
        "public.ecr.aws/supabase/mailpit:v1.22.3" >/dev/null
    echo "Mailpit SMTP now available at localhost:1025"
fi
