#!/usr/bin/env bash
# Fetch the prebuilt engine binaries TorkForge does not carry in git.
#
# The .so files are the exact arm64-v8a jniLibs from upstream StrykerOSS
# (zalexdev/strykerapp) at the pinned commit below — the same commit this
# fork was taken from. Each file is verified against the SHA-256 recorded
# here (computed from that checkout) before it is placed where the engine
# code expects it (nativeLibraryDir names: libqemu.so, libuml.so, ...).
#
# Licenses for these binaries are listed in THIRD-PARTY-NOTICES.md
# (QEMU GPL-2.0-only, libslirp BSD-3-Clause, UML kernel GPL-2.0, bash
# GPL-3.0-or-later). Corresponding source is available from upstream.
set -euo pipefail

UPSTREAM_COMMIT="7590566f05e6367602d1d18771017da0c613ef37"
BASE="https://raw.githubusercontent.com/zalexdev/strykerapp/${UPSTREAM_COMMIT}"
ROOT="$(cd "$(dirname "$0")/.." && pwd)"
APP_JNI="${ROOT}/app/src/main/jniLibs/arm64-v8a"
TERM_JNI="${ROOT}/terminal/src/main/jniLibs/arm64-v8a"
mkdir -p "${APP_JNI}" "${TERM_JNI}"

fetch() {
    # fetch <repo-path> <dest> <sha256>
    local src="$1" dest="$2" sha="$3"
    if [ -f "${dest}" ] && echo "${sha}  ${dest}" | sha256sum -c - >/dev/null 2>&1; then
        echo "ok (cached) ${dest##*/}"
        return
    fi
    echo "downloading ${src}"
    curl -fL --retry 5 --retry-all-errors --retry-delay 3 -o "${dest}.part" "${BASE}/${src}" || curl -fL --retry 5 --retry-all-errors --retry-delay 3 -o "${dest}.part" "https://github.com/zalexdev/strykerapp/raw/${UPSTREAM_COMMIT}/${src}"
    echo "${sha}  ${dest}.part" | sha256sum -c -
    mv "${dest}.part" "${dest}"
}

fetch "app/src/main/jniLibs/arm64-v8a/libqemu.so"  "${APP_JNI}/libqemu.so"  "2a87f531371b3f8d45141d48632e0dbe2c3d968fbcb385ba105d671479fb8c99"
fetch "app/src/main/jniLibs/arm64-v8a/libslirp.so" "${APP_JNI}/libslirp.so" "226372426fda32c9fccd8e831d0901a86bfff3c3e6f7a60336d6dde149f756c4"
fetch "app/src/main/jniLibs/arm64-v8a/libuml.so"   "${APP_JNI}/libuml.so"   "25990d4a0cd8caa26bc1761be112f91790e7ec9695b58cdbe6ee00e08ad8e5c3"
fetch "app/src/main/jniLibs/arm64-v8a/libstub.so"  "${APP_JNI}/libstub.so"  "27273efe3344f5ea48e30fc0bd9c564f8ba56ad7e9e4662868c95ee1609b0f55"
fetch "app/src/main/jniLibs/arm64-v8a/libumnet.so" "${APP_JNI}/libumnet.so" "a6e1af3986d354aa9268a6dce665d5c08ca761da2c79ca7dc5709b12121a5694"
fetch "app/src/main/jniLibs/arm64-v8a/libpasst.so" "${APP_JNI}/libpasst.so" "4747d22dae598289f5d208667a70fd2d1a5712de7e381a58da4325abf3540282"
fetch "app/src/main/jniLibs/arm64-v8a/libumusb.so" "${APP_JNI}/libumusb.so" "7e394b59524594d9f7ca919b925d1fd2f081b2a85321a8cb973bb7c1b04f363e"
fetch "terminal/src/main/jniLibs/arm64-v8a/libbash.so" "${TERM_JNI}/libbash.so" "c5bdf70fb32e67dda45cf60f8f800934fb01690da55ed472065d536790ee0ba0"

echo "Engine binaries ready in app/ and terminal/ jniLibs (arm64-v8a)."
