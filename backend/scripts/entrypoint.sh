#!/bin/bash
set -e

echo "[Entrypoint] Running database migrations..."
/app/scripts/run-migrations.sh

echo "[Entrypoint] Restoring from CRaC checkpoint..."
# Unset JAVA_OPTS — flags like UseContainerSupport are not restore-settable
# and will crash the JVM if present when restoring from a CRaC checkpoint.
unset JAVA_TOOL_OPTIONS
unset JAVA_OPTS
unset JDK_JAVA_OPTIONS
exec java -XX:CRaCEngine=warp -XX:CRaCRestoreFrom=/app/cr
