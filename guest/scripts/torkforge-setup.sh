#!/bin/bash
# torkforge-setup.sh -- prepare a TorkForge guest to build TorkEngine games.
#
# Idempotent: safe to re-run. Already-installed packages, already-downloaded
# archives and existing directories are left alone; the version stamp and
# env file are rewritten with the same content.
#
# Configuration (environment variables):
#   TORKFORGE_HOME          state dir            (default: ~/torkforge)
#   TORKFORGE_PROJECTS      game projects dir    (default: ~/projects)
#   TORKFORGE_PACKAGES      packages.list path   (default: ../packages.list,
#                            then /usr/local/share/torkforge/packages.list)
#   TORKFORGE_SKIP_APT=1    skip the apt step (offline / prebuilt image)
#   TORK_ENGINE_BIN_URL     TODO(unverified): URL of a TorkEngine headless
#                            arm64 Linux binary archive (.zip/.tar.gz/.tar.xz).
#                            No verified public URL exists yet, so the
#                            default is empty and the step is skipped with
#                            a warning. Set it once TorkEngine publishes
#                            headless arm64 builds.
#   TORK_ENGINE_TEMPLATES_URL
#                            TODO(unverified): URL of the TorkEngine export
#                            templates archive. Same status as above.
#   ANDROID_SDK_URL         TODO(unverified): Android command-line tools
#                            archive URL for the guest's architecture.
#   JDK17_URL               TODO(unverified): JDK 17 tarball URL. Debian
#                            trixie ships OpenJDK 21, not 17 (see
#                            guest/packages.list); set this if TorkEngine's
#                            Android Gradle export requires exactly 17.
#   <NAME>_SHA256           optional expected sha256 for any *_URL above;
#                            verified after download when set.
#
# Original TorkForge code; GPL-3.0 (see ATTRIBUTION.md).
set -euo pipefail

TORKFORGE_VERSION=${TORKFORGE_VERSION:-0.1.0-dev}
TORKFORGE_HOME=${TORKFORGE_HOME:-"$HOME/torkforge"}
TORKFORGE_PROJECTS=${TORKFORGE_PROJECTS:-"$HOME/projects"}
SCRIPT_DIR=$(cd "$(dirname "$0")" && pwd)

# TODO(unverified): fill these defaults in only once real, checksummed
# TorkEngine/Android download URLs exist. Empty means "skip with warning",
# never "guess a URL".
TORK_ENGINE_BIN_URL=${TORK_ENGINE_BIN_URL:-}
TORK_ENGINE_TEMPLATES_URL=${TORK_ENGINE_TEMPLATES_URL:-}
ANDROID_SDK_URL=${ANDROID_SDK_URL:-}
JDK17_URL=${JDK17_URL:-}

say()  { printf '\n== %s ==\n' "$*"; }
info() { printf '   %s\n' "$*"; }
warn() { printf '   ! %s\n' "$*" >&2; }
die()  { printf '%s: %s\n' "${0##*/}" "$*" >&2; exit 2; }

# --- directories -------------------------------------------------------------
say "directories"
mkdir -p "$TORKFORGE_PROJECTS" \
         "$TORKFORGE_HOME/out" \
         "$TORKFORGE_HOME/engine" \
         "$TORKFORGE_HOME/templates" \
         "$TORKFORGE_HOME/sdk" \
         "$TORKFORGE_HOME/logs" \
         "$TORKFORGE_HOME/downloads"
info "projects: $TORKFORGE_PROJECTS"
info "state:    $TORKFORGE_HOME"

# --- apt toolchain -----------------------------------------------------------
packages_file() {
    if [ -n "${TORKFORGE_PACKAGES:-}" ]; then
        printf '%s\n' "$TORKFORGE_PACKAGES"
    elif [ -f "$SCRIPT_DIR/../packages.list" ]; then
        printf '%s\n' "$SCRIPT_DIR/../packages.list"
    elif [ -f /usr/local/share/torkforge/packages.list ]; then
        printf '%s\n' /usr/local/share/torkforge/packages.list
    fi
}

install_packages() {
    local list missing pkg
    list=$(packages_file)
    [ -n "$list" ] && [ -f "$list" ] \
        || die "packages.list not found (set TORKFORGE_PACKAGES)"
    command -v apt-get >/dev/null 2>&1 \
        || die "apt-get not found: this script expects a Debian guest"

    missing=()
    while read -r pkg; do
        dpkg-query -W -f='${Status}' "$pkg" 2>/dev/null \
            | grep -q 'install ok installed' || missing+=("$pkg")
    done < <(grep -vE '^[[:space:]]*(#|$)' "$list")

    if [ "${#missing[@]}" -eq 0 ]; then
        info "all packages from $list already installed"
        return 0
    fi

    local sudo=()
    if [ "$(id -u)" -ne 0 ]; then
        command -v sudo >/dev/null 2>&1 \
            || die "need root or sudo to install: ${missing[*]}"
        sudo=(sudo)
    fi

    say "installing ${#missing[@]} package(s)"
    info "${missing[*]}"
    "${sudo[@]}" apt-get update -qq
    DEBIAN_FRONTEND=noninteractive \
        "${sudo[@]}" apt-get install -y --no-install-recommends "${missing[@]}"
}

if [ "${TORKFORGE_SKIP_APT:-0}" = 1 ]; then
    say "packages (skipped: TORKFORGE_SKIP_APT=1)"
else
    install_packages
fi

# --- downloads ---------------------------------------------------------------
# fetch <name> <url> <sha256-or-empty> <dest-dir>
# Downloads to a .part file, verifies the checksum when given, then unpacks
# into dest-dir. Skips (with a warning) when the URL is empty, and skips
# re-downloading when dest-dir already has content.
fetch() {
    local name=$1 url=$2 sha=$3 dest=$4 archive
    if [ -z "$url" ]; then
        warn "$name: no URL configured (TODO, unverified) -- skipped."
        warn "  set the matching *_URL variable and re-run to fetch it."
        return 0
    fi
    if [ -n "$(ls -A "$dest" 2>/dev/null)" ]; then
        info "$name: already present in $dest -- skipped"
        return 0
    fi
    command -v curl >/dev/null 2>&1 || die "curl is required to fetch $name"

    archive="$TORKFORGE_HOME/downloads/${url##*/}"
    say "fetching $name"
    info "$url"
    curl -fL --retry 3 -o "$archive.part" "$url"
    mv "$archive.part" "$archive"

    if [ -n "$sha" ]; then
        printf '%s  %s\n' "$sha" "$archive" | sha256sum -c - >/dev/null \
            || die "$name: sha256 mismatch for $archive (expected $sha)"
        info "sha256 verified"
    else
        warn "$name: no checksum configured; downloaded archive is unverified"
    fi

    mkdir -p "$dest"
    case "$archive" in
        *.zip)          unzip -q -o "$archive" -d "$dest" ;;
        *.tar.gz|*.tgz) tar -xzf "$archive" -C "$dest" ;;
        *.tar.xz)       tar -xJf "$archive" -C "$dest" ;;
        *.tar)          tar -xf "$archive" -C "$dest" ;;
        *) die "$name: do not know how to unpack $archive" ;;
    esac
    info "$name unpacked into $dest"
}

fetch "TorkEngine headless binary" "$TORK_ENGINE_BIN_URL" \
      "${TORK_ENGINE_BIN_SHA256:-}" "$TORKFORGE_HOME/engine"
fetch "TorkEngine export templates" "$TORK_ENGINE_TEMPLATES_URL" \
      "${TORK_ENGINE_TEMPLATES_SHA256:-}" "$TORKFORGE_HOME/templates"
fetch "Android SDK command-line tools" "$ANDROID_SDK_URL" \
      "${ANDROID_SDK_SHA256:-}" "$TORKFORGE_HOME/sdk"
fetch "JDK 17" "$JDK17_URL" \
      "${JDK17_SHA256:-}" "$TORKFORGE_HOME/jdk17"

# --- env file ----------------------------------------------------------------
# Sourced by torkforge-build.sh; also handy in an interactive guest shell:
#   . ~/torkforge/env.sh
say "environment"
env_file="$TORKFORGE_HOME/env.sh"
{
    printf '# Generated by torkforge-setup.sh -- do not edit by hand.\n'
    printf 'export TORKFORGE_HOME=%q\n' "$TORKFORGE_HOME"
    printf 'export TORKFORGE_PROJECTS=%q\n' "$TORKFORGE_PROJECTS"
    if [ -d "$TORKFORGE_HOME/jdk17" ] \
        && [ -n "$(ls -A "$TORKFORGE_HOME/jdk17" 2>/dev/null)" ]; then
        # Tarball layout (top-level dir or not) is unverified; find javac.
        javac=$(find "$TORKFORGE_HOME/jdk17" -maxdepth 3 -path '*/bin/javac' \
                -print -quit 2>/dev/null || true)
        if [ -n "$javac" ]; then
            printf 'export JAVA_HOME=%q\n' "$(dirname "$(dirname "$javac")")"
        fi
    fi
    if [ -n "$(ls -A "$TORKFORGE_HOME/sdk" 2>/dev/null)" ]; then
        printf 'export ANDROID_HOME=%q\n' "$TORKFORGE_HOME/sdk"
        printf 'export ANDROID_SDK_ROOT=%q\n' "$TORKFORGE_HOME/sdk"
    fi
    for candidate in "$TORKFORGE_HOME/engine/torkengine" \
                     "$TORKFORGE_HOME/engine/godot"; do
        if [ -x "$candidate" ]; then
            printf 'export TORK_ENGINE_BIN=%q\n' "$candidate"
            break
        fi
    done
} > "$env_file"
info "wrote $env_file"

# --- version stamp -----------------------------------------------------------
stamp="$TORKFORGE_HOME/version"
{
    printf 'torkforge-guest=%s\n' "$TORKFORGE_VERSION"
    printf 'arch=%s\n' "$(uname -m)"
    if [ -r /etc/os-release ]; then
        # shellcheck disable=SC1091
        printf 'os=%s\n' "$(. /etc/os-release && printf '%s %s' "$NAME" "$VERSION_ID")"
    fi
    printf 'setup-date=%s\n' "$(date -u +%Y-%m-%dT%H:%M:%SZ)"
} > "$stamp"
info "wrote $stamp"

say "done"
info "check the guest:  torkforge-doctor.sh"
info "build a game:     torkforge-build.sh $TORKFORGE_PROJECTS/<game> android"
