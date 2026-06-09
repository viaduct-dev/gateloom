#!/bin/bash
set -e

echo "[Entrypoint] Running database migrations..."
/app/scripts/run-migrations.sh

echo "[Entrypoint] Restoring from CRaC checkpoint..."
# JAVA_OPTS must NOT be passed to restore — flags like UseContainerSupport
# are not restore-settable and will crash the JVM.
exec java -XX:CRaCEngine=warp -XX:CRaCRestoreFrom=/app/cr
