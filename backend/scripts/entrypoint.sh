#!/bin/bash

unset JAVA_TOOL_OPTIONS
unset JAVA_OPTS
unset JDK_JAVA_OPTIONS

if [ -z "${DATABASE_URL:-}" ]; then
    echo "[Entrypoint] DATABASE_URL is required; refusing to start"
    exit 1
fi

echo "[Entrypoint] Running database migrations..."
if ! java -cp "/app/lib/*" com.example.FlywayMigrateKt; then
    echo "[Entrypoint] Database migrations failed; refusing to start"
    exit 1
fi

echo "[Entrypoint] Attempting CRaC restore..."
java -XX:CRaCEngine=warp -XX:CRaCRestoreFrom=/app/cr
RESTORE_EXIT=$?

if [ $RESTORE_EXIT -eq 0 ]; then
    exit 0
fi

echo "[Entrypoint] CRaC restore failed (exit $RESTORE_EXIT), falling back to normal startup..."
exec /app/bin/viaduct-backend
