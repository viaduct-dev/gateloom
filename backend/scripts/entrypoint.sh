#!/bin/bash
set -e

# Unset all JVM env var variants — flags like UseContainerSupport are not
# restore-settable and will crash the JVM if present during CRaC restore.
unset JAVA_TOOL_OPTIONS
unset JAVA_OPTS
unset JDK_JAVA_OPTIONS

echo "[Entrypoint] Running database migrations..."
/app/scripts/run-migrations.sh

echo "[Entrypoint] Restoring from CRaC checkpoint..."
export PATH="/root/.pulumi/bin:${PATH}"
exec java -XX:CRaCEngine=warp -XX:CRaCRestoreFrom=/app/cr
