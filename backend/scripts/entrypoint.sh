#!/bin/bash
set -e

echo "[Entrypoint] Running database migrations..."
/app/scripts/run-migrations.sh

echo "[Entrypoint] Restoring from CRaC checkpoint..."
exec java \
  -XX:CRaCEngine=warp \
  -XX:CRaCRestoreFrom=/app/cr \
  $JAVA_OPTS
