#!/bin/bash

set -u

CRAC_CACHE_DIR="${CRAC_CACHE_DIR:-/var/data/crac}"
CHECKPOINT_DIR="$CRAC_CACHE_DIR/checkpoint"
FINGERPRINT_FILE="$CRAC_CACHE_DIR/fingerprint"
COMPLETE_FILE="$CRAC_CACHE_DIR/complete"

unset JAVA_TOOL_OPTIONS
unset JAVA_OPTS
unset JDK_JAVA_OPTIONS

cold_start() {
    echo "[Entrypoint] Starting without CRaC"
    unset JAVA_TOOL_OPTIONS
    unset JAVA_OPTS
    unset JDK_JAVA_OPTIONS
    exec /app/bin/viaduct-backend
}

clear_checkpoint() {
    rm -rf -- "$CHECKPOINT_DIR"
    rm -f -- "$FINGERPRINT_FILE" "$COMPLETE_FILE"
}

run_child() {
    "$@" &
    CHILD_PID=$!
    trap 'kill -TERM "$CHILD_PID" 2>/dev/null; wait "$CHILD_PID"; exit 143' TERM INT
    wait "$CHILD_PID"
    CHILD_EXIT=$?
    trap - TERM INT
    return "$CHILD_EXIT"
}

if ! mkdir -p "$CRAC_CACHE_DIR"; then
    echo "[Entrypoint] Cannot create CRaC cache at $CRAC_CACHE_DIR"
    cold_start
fi

APP_HASH="$(
    find /app/lib -maxdepth 1 -type f -name '*.jar' -print \
        | LC_ALL=C sort \
        | xargs sha256sum \
        | sha256sum \
        | awk '{print $1}'
)"
JVM_VERSION="$(
    java -XshowSettings:properties -version 2>&1 \
        | sed -n 's/^[[:space:]]*java.runtime.version = //p' \
        | head -n 1
)"

CONFIG_VARS=(
    ALLOWED_ORIGINS
    ASANA_TOKEN
    ASANA_WORKSPACE_GID
    BUFFER_ACCESS_TOKEN
    DATABASE_URL
    DISCORD_BOT_TOKEN
    GITHUB_ORG
    GITHUB_ORGS
    GITHUB_TOKEN
    GOOGLE_DOMAINS
    PORT
    PULUMI_BACKEND_URL
    PULUMI_CONFIG_PASSPHRASE
    SMTP_FROM
    SMTP_HOST
    SMTP_PASS
    SMTP_PORT
    SMTP_USER
    SUPABASE_ANON_KEY
    SUPABASE_DB_PASSWORD
    SUPABASE_PROJECT_ID
    SUPABASE_PUBLIC_URL
    SUPABASE_SERVICE_ROLE_KEY
    SUPABASE_URL
)
CONFIG_HASH="$(
    for name in "${CONFIG_VARS[@]}"; do
        printf '%s\0%s\0' "$name" "${!name-}"
    done | sha256sum | awk '{print $1}'
)"

FINGERPRINT="${RENDER_GIT_COMMIT:-local}|$APP_HASH|$JVM_VERSION|$(uname -m)|$CONFIG_HASH"
STORED_FINGERPRINT=""
if [ -f "$FINGERPRINT_FILE" ]; then
    STORED_FINGERPRINT="$(cat "$FINGERPRINT_FILE")"
fi

if [ "$STORED_FINGERPRINT" != "$FINGERPRINT" ]; then
    if [ -n "$STORED_FINGERPRINT" ]; then
        echo "[Entrypoint] Deployment changed; deleting the previous CRaC checkpoint"
    fi
    clear_checkpoint
elif [ ! -f "$COMPLETE_FILE" ] || [ ! -s "$CHECKPOINT_DIR/core.img" ]; then
    echo "[Entrypoint] Deleting an incomplete CRaC checkpoint"
    clear_checkpoint
fi

if [ -f "$COMPLETE_FILE" ] && [ -s "$CHECKPOINT_DIR/core.img" ]; then
    echo "[Entrypoint] Restoring CRaC checkpoint"
    run_child java -XX:CRaCEngine=warp -XX:CRaCRestoreFrom="$CHECKPOINT_DIR"
    RESTORE_EXIT=$?

    if [ "$RESTORE_EXIT" -eq 0 ]; then
        exit 0
    fi

    echo "[Entrypoint] CRaC restore failed (exit $RESTORE_EXIT); deleting the checkpoint"
    clear_checkpoint
fi

echo "[Entrypoint] Creating CRaC checkpoint at $CHECKPOINT_DIR"
mkdir -p "$CHECKPOINT_DIR"
export JAVA_OPTS="-XX:CRaCEngine=warp -XX:CRaCCheckpointTo=$CHECKPOINT_DIR -Dcrac.checkpoint=true --add-opens java.base/java.lang=ALL-UNNAMED"

run_child /app/bin/viaduct-backend
CHECKPOINT_EXIT=$?
unset JAVA_OPTS

if [ ! -s "$CHECKPOINT_DIR/core.img" ]; then
    echo "[Entrypoint] CRaC checkpoint failed (exit $CHECKPOINT_EXIT)"
    clear_checkpoint
    cold_start
fi

printf '%s\n' "$FINGERPRINT" > "$FINGERPRINT_FILE.tmp"
mv -f -- "$FINGERPRINT_FILE.tmp" "$FINGERPRINT_FILE"
printf 'complete\n' > "$COMPLETE_FILE.tmp"
mv -f -- "$COMPLETE_FILE.tmp" "$COMPLETE_FILE"

echo "[Entrypoint] CRaC checkpoint complete ($(du -h "$CHECKPOINT_DIR/core.img" | awk '{print $1}')); restoring"
run_child java -XX:CRaCEngine=warp -XX:CRaCRestoreFrom="$CHECKPOINT_DIR"
RESTORE_EXIT=$?

if [ "$RESTORE_EXIT" -eq 0 ]; then
    exit 0
fi

echo "[Entrypoint] New CRaC checkpoint failed to restore (exit $RESTORE_EXIT); deleting it"
clear_checkpoint
cold_start
