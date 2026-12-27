#!/bin/bash
# torkforge-doctor.sh -- is this guest able to build TorkEngine games?
#
# Prints one PASS / WARN / FAIL line per check and never crashes on a
# missing tool: a missing tool is exactly what it exists to report.
# Exit status: 0 when nothing FAILed (WARNs allowed), 1 otherwise.
#
# Original TorkForge code; GPL-3.0 (see ATTRIBUTION.md).
set -uo pipefail

TORKFORGE_HOME=${TORKFORGE_HOME:-"$HOME/torkforge"}
TORKFORGE_PROJECTS=${TORKFORGE_PROJECTS:-"$HOME/projects"}
fails=0
warns=0

pass() { printf 'PASS  %s\n' "$*"; }
warn() { printf 'WARN  %s\n' "$*"; warns=$((warns + 1)); }
fail() { printf 'FAIL  %s\n' "$*"; fails=$((fails + 1)); }

# check_tool <command> [version-args...]
check_tool() {
    local cmd=$1 version
    shift
    if command -v "$cmd" >/dev/null 2>&1; then
        version=$("$cmd" "$@" 2>&1 | head -n 1)
        pass "$cmd: ${version:-present}"
    else
        fail "$cmd: not found (run torkforge-setup.sh)"
    fi
}

printf '== TorkForge guest doctor ==\n'

# --- platform ----------------------------------------------------------------
arch=$(uname -m 2>/dev/null || echo unknown)
case "$arch" in
    aarch64|arm64) pass "arch: $arch" ;;
    *) warn "arch: $arch (guest images target arm64; exports may still work)" ;;
esac

if [ -r /etc/os-release ]; then
    # shellcheck disable=SC1091
    os_name=$(. /etc/os-release && printf '%s %s' "${NAME:-?}" "${VERSION_ID:-?}")
    pass "os: $os_name"
else
    warn "os: /etc/os-release not readable"
fi

# --- toolchain ---------------------------------------------------------------
check_tool clang --version
check_tool cmake --version
check_tool ninja --version
check_tool python3 --version
check_tool git --version
check_tool curl --version
check_tool unzip -v
check_tool zip -v
check_tool scons --version
check_tool pkg-config --version
check_tool make --version

# Java: Android exports need a JDK. Debian trixie ships OpenJDK 21;
# upstream Godot documents JDK 17 for its Gradle build, so 21 is a WARN
# (unverified for TorkEngine), 17 is a PASS, anything else a WARN.
if command -v java >/dev/null 2>&1; then
    java_version=$(java -version 2>&1 | head -n 1)
    case "$java_version" in
        *'"17.'*|*'"17"'*) pass "java: $java_version" ;;
        *'"21.'*|*'"21"'*)
            warn "java: $java_version (trixie's JDK; Android export may need 17 -- see packages.list)" ;;
        *) warn "java: $java_version (expected 17 or 21)" ;;
    esac
else
    fail "java: not found (Android export needs a JDK; run torkforge-setup.sh)"
fi

# --- engine + templates ------------------------------------------------------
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
if [ -n "$engine" ] && [ -x "$engine" ]; then
    pass "engine: $engine"
else
    fail "engine: no TorkEngine binary (set TORK_ENGINE_BIN or run torkforge-setup.sh)"
fi

if [ -d "$TORKFORGE_HOME/templates" ] \
    && [ -n "$(ls -A "$TORKFORGE_HOME/templates" 2>/dev/null)" ]; then
    pass "templates: $TORKFORGE_HOME/templates"
else
    warn "templates: none in $TORKFORGE_HOME/templates (exports need matching templates)"
fi

if [ -f "$TORKFORGE_HOME/version" ]; then
    pass "setup stamp: $(head -n 1 "$TORKFORGE_HOME/version")"
else
    warn "setup stamp: $TORKFORGE_HOME/version missing (setup not run yet?)"
fi

# --- directories -------------------------------------------------------------
for dir in "$TORKFORGE_PROJECTS" "$TORKFORGE_HOME/out"; do
    if [ -d "$dir" ] && [ -w "$dir" ]; then
        pass "dir writable: $dir"
    else
        fail "dir missing or not writable: $dir (run torkforge-setup.sh)"
    fi
done

# --- resources ---------------------------------------------------------------
# Disk: toolchain + templates + one export need several GB. Check the
# filesystem that holds TORKFORGE_HOME (fall back to HOME).
disk_target=$TORKFORGE_HOME
[ -d "$disk_target" ] || disk_target=$HOME
free_kb=$(df -Pk "$disk_target" 2>/dev/null | awk 'NR == 2 {print $4}')
if [ -n "${free_kb:-}" ]; then
    free_gb=$((free_kb / 1024 / 1024))
    if [ "$free_gb" -ge 5 ]; then
        pass "disk: ${free_gb} GB free on $disk_target"
    elif [ "$free_gb" -ge 2 ]; then
        warn "disk: only ${free_gb} GB free on $disk_target (5+ GB recommended)"
    else
        fail "disk: only ${free_gb} GB free on $disk_target (need 2+ GB, 5+ recommended)"
    fi
else
    warn "disk: could not determine free space on $disk_target"
fi

mem_kb=$(awk '/^MemTotal:/ {print $2}' /proc/meminfo 2>/dev/null)
if [ -n "${mem_kb:-}" ]; then
    mem_gb=$((mem_kb / 1024 / 1024))
    if [ "$mem_gb" -ge 3 ]; then
        pass "ram: ${mem_gb} GB total"
    elif [ "$mem_gb" -ge 2 ]; then
        warn "ram: ${mem_gb} GB total (exports work, native compiles will swap-thrash)"
    else
        fail "ram: ${mem_gb} GB total (too little for clang/Gradle builds)"
    fi
else
    warn "ram: /proc/meminfo not readable"
fi

cpus=$(nproc 2>/dev/null || echo 1)
if [ "$cpus" -ge 2 ]; then
    pass "cpus: $cpus"
else
    warn "cpus: $cpus (UML guests are effectively uniprocessor; builds are serial)"
fi

printf '\n%d fail(s), %d warning(s)\n' "$fails" "$warns"
[ "$fails" -eq 0 ]
