#!/bin/bash
# torkforge-build.sh -- export a TorkEngine game project inside the guest.
#
# Usage:
#   torkforge-build.sh <project-dir> [android|linux] [export-preset-name]
#
# The project dir must contain project.godot (TorkEngine is a Godot fork and
# keeps the Godot project format). The preset name defaults to "Android" or
# "Linux" -- the names Godot's export dialog creates -- and can be
# overridden with the third argument or TORK_EXPORT_PRESET; the project's
# export_presets.cfg must contain a preset with that name.
#
# Environment:
#   TORK_ENGINE_BIN   path to the TorkEngine headless binary. Falls back to
#                     ~/torkforge/engine/{torkengine,godot}, then PATH.
#   TORKFORGE_HOME    state dir (default: ~/torkforge); artifacts land in
#                     $TORKFORGE_HOME/out/<project>-<target>-<timestamp>/.
#   TORK_EXPORT_DEBUG=1   export a debug build instead of release.
#
# Exit codes: 0 exported, 2 usage/project error, 3 engine binary missing,
# 4 export ran but produced no artifact.
#
# Original TorkForge code; GPL-3.0 (see ATTRIBUTION.md).
set -euo pipefail

TORKFORGE_HOME=${TORKFORGE_HOME:-"$HOME/torkforge"}

die() { printf '%s: %s\n' "${0##*/}" "$*" >&2; exit "${2:-2}"; }

usage() {
    printf 'usage: %s <project-dir> [android|linux] [export-preset-name]\n' \
        "${0##*/}" >&2
    exit 2
}

[ "$#" -ge 1 ] && [ "$#" -le 3 ] || usage
project_dir=$1
target=${2:-android}

case "$target" in
    android) default_preset=Android; artifact_name=game.apk ;;
    linux)   default_preset=Linux;   artifact_name=game.arm64 ;;
    *) die "unknown target '$target' (expected: android or linux)" ;;
esac
preset=${3:-${TORK_EXPORT_PRESET:-$default_preset}}

[ -d "$project_dir" ] || die "project dir does not exist: $project_dir"
project_dir=$(cd "$project_dir" && pwd)
[ -f "$project_dir/project.godot" ] \
    || die "no project.godot in $project_dir -- not a TorkEngine/Godot project"
[ -f "$project_dir/export_presets.cfg" ] \
    || die "no export_presets.cfg in $project_dir -- create an export preset named '$preset' in the editor first"

# Pick up JAVA_HOME / ANDROID_HOME / TORK_ENGINE_BIN from setup, if present.
if [ -f "$TORKFORGE_HOME/env.sh" ]; then
    # shellcheck disable=SC1091
    . "$TORKFORGE_HOME/env.sh"
fi

# --- find the engine ---------------------------------------------------------
engine=${TORK_ENGINE_BIN:-}
if [ -z "$engine" ]; then
    for candidate in "$TORKFORGE_HOME/engine/torkengine" \
                     "$TORKFORGE_HOME/engine/godot"; do
        [ -x "$candidate" ] && { engine=$candidate; break; }
    done
fi
if [ -z "$engine" ]; then
    engine=$(command -v torkengine || command -v godot || true)
fi
if [ -z "$engine" ] || [ ! -x "$engine" ]; then
    printf '%s: no TorkEngine binary found.\n' "${0##*/}" >&2
    printf '  Looked at: $TORK_ENGINE_BIN, %s/engine/{torkengine,godot}, PATH.\n' \
        "$TORKFORGE_HOME" >&2
    printf '  Run torkforge-setup.sh (with TORK_ENGINE_BIN_URL set once a\n' >&2
    printf '  verified headless arm64 build exists), or point TORK_ENGINE_BIN\n' >&2
    printf '  at an engine binary you placed in the guest yourself.\n' >&2
    exit 3
fi

# --- export ------------------------------------------------------------------
project_name=$(basename "$project_dir")
stamp=$(date -u +%Y%m%dT%H%M%SZ)
out_dir="$TORKFORGE_HOME/out/${project_name}-${target}-${stamp}"
mkdir -p "$out_dir"
artifact="$out_dir/$artifact_name"
log="$out_dir/export.log"

export_flag=--export-release
[ "${TORK_EXPORT_DEBUG:-0}" = 1 ] && export_flag=--export-debug

printf '== exporting %s (%s, preset "%s") ==\n' "$project_name" "$target" "$preset"
printf '   engine:   %s\n' "$engine"
printf '   artifact: %s\n' "$artifact"
printf '   log:      %s\n' "$log"

# Godot-compatible headless export. TODO(verify): confirm TorkEngine keeps
# these exact flag names (--headless/--path/--export-release) in its
# headless arm64 build; adjust here if the fork renames them.
if ! "$engine" --headless --path "$project_dir" \
        "$export_flag" "$preset" "$artifact" >"$log" 2>&1; then
    printf '%s: export failed; last lines of %s:\n' "${0##*/}" "$log" >&2
    tail -n 30 "$log" >&2 || true
    exit 4
fi

if [ ! -s "$artifact" ]; then
    printf '%s: export reported success but %s is missing or empty.\n' \
        "${0##*/}" "$artifact" >&2
    printf '  See %s -- a preset name mismatch is the usual cause.\n' "$log" >&2
    exit 4
fi

# --- collect + hash ----------------------------------------------------------
# Android exports may also drop a .idsig / .aab next to the .apk; hash
# everything the export produced in out_dir except the log and sums file.
(
    cd "$out_dir"
    # shellcheck disable=SC2012
    ls -1 | grep -vE '^(export\.log|sha256sums\.txt)$' \
        | while read -r f; do sha256sum "$f"; done > sha256sums.txt
)

printf '\n== done ==\n'
printf '   %s (%s bytes)\n' "$artifact" "$(stat -c%s "$artifact")"
printf '   checksums: %s\n' "$out_dir/sha256sums.txt"
cat "$out_dir/sha256sums.txt"
