#!/usr/bin/env bash

set -euo pipefail

export SUPABASE_TELEMETRY_DISABLED="${SUPABASE_TELEMETRY_DISABLED:-1}"

SUPABASE_GO="${SUPABASE_GO_BINARY:-$HOME/.local/share/supabase/supabase-go}"
if [ -x "$SUPABASE_GO" ]; then
    exec "$SUPABASE_GO" "$@"
fi

SUPABASE_WRAPPER="$(command -v supabase 2>/dev/null || true)"
if [ -z "$SUPABASE_WRAPPER" ]; then
    echo "ERROR: Supabase CLI is not installed. Run 'mise install' first." >&2
    exit 1
fi

# The mise-installed wrapper downloads supabase-go on its first invocation.
echo "Bootstrapping the Supabase CLI..." >&2
"$SUPABASE_WRAPPER" --version >/dev/null

if [ -x "$SUPABASE_GO" ]; then
    exec "$SUPABASE_GO" "$@"
fi

# Some Supabase distributions are already the final CLI binary.
exec "$SUPABASE_WRAPPER" "$@"
