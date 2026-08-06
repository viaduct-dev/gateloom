#!/usr/bin/env bash

# Load developer-specific settings without replacing values already exported by
# the caller. Keep this file safe to source from the other mise scripts.
gateloom_load_local_env() {
    local config_file="${GATELOOM_ENV_FILE:-${XDG_CONFIG_HOME:-$HOME/.config}/gateloom/env}"
    local -a existing_names=()
    local -a existing_values=()
    local allexport_was_enabled=false
    local index
    local name

    [ -f "$config_file" ] || return 0

    while IFS= read -r name; do
        [[ "$name" =~ ^[A-Za-z_][A-Za-z0-9_]*$ ]] || continue
        existing_names+=("$name")
        existing_values+=("${!name}")
    done < <(compgen -e)

    [[ "$-" == *a* ]] && allexport_was_enabled=true
    set -a
    # shellcheck disable=SC1090
    source "$config_file"
    $allexport_was_enabled || set +a

    for ((index = 0; index < ${#existing_names[@]}; index++)); do
        name="${existing_names[$index]}"
        printf -v "$name" '%s' "${existing_values[$index]}"
        export "$name"
    done
}

gateloom_load_local_env
unset -f gateloom_load_local_env
