#!/bin/bash
# Build the TorkForge UML kernel: the Linux kernel as an Android executable
# (ARCH=um SUBARCH=arm64, linked against bionic, static), so the guest runs
# rootless and natively on the phone -- no emulation, no root.
#
# Adapted from StrykerOSS images/kernel/build-uml.sh (GPL-3.0, see
# ATTRIBUTION.md). Changes: the wireless config fragment and the wireless/
# USB driver symbol requirements are gone (a build guest has no radios to
# drive); required symbols are now what a build guest needs (hostfs share,
# ubd root disk, ext4/tmpfs/overlay, loop, vector networking). The NDK
# discovery, bionic shim and reproducible-build plumbing are upstream's.
#
# Needs: a checkout of the arm64 UML port (TREE=/path/to/linux-um-arm64)
# and an Android NDK (NDK=/path/to/android-ndk-rXX). The kernel itself is
# GPL-2.0; corresponding source is that checkout.
set -euo pipefail

HERE=$(cd "$(dirname "$0")" && pwd)
# shellcheck source=../lib/common.sh
. "$HERE/../lib/common.sh"

if [ -z "${TREE:-}" ]; then
	for c in "$IMAGES_DIR/../../linux-um-arm64" "$IMAGES_DIR/../../mlu-arm64" \
	         "$HOME/linux-um-arm64"; do
		[ -f "$c/Makefile" ] && { TREE=$c; break; }
		[ -f "$c/linux/Makefile" ] && { TREE=$c/linux; break; }
	done
fi
[ -n "${TREE:-}" ] && [ -f "$TREE/Makefile" ] \
	|| die "no UML kernel tree found. Clone the arm64 UML port and point at it:
    TREE=/path/to/linux-um-arm64 $0"
TREE=$(cd "$TREE" && pwd)

API=${API:-30}
JOBS=${JOBS:-$(nproc)}
O=${O:-$WORK_DIR/uml/build}
DEST=$OUT_DIR/uml

if [ -z "${NDK:-}" ]; then
	for c in "${ANDROID_NDK_HOME:-}" "${ANDROID_NDK_ROOT:-}" \
	         "$HOME"/Android/Sdk/ndk/* "$HOME"/Library/Android/sdk/ndk/* \
	         /usr/lib/android-ndk /opt/android-ndk* \
	         "${TMPDIR:-/tmp}"/ndk/android-ndk-*; do
		[ -n "$c" ] && [ -x "$c/toolchains/llvm/prebuilt/linux-x86_64/bin/clang" ] && NDK=$c
	done
fi
TOOL=${NDK:-}/toolchains/llvm/prebuilt/linux-x86_64/bin
[ -x "$TOOL/clang" ] || die "no Android NDK found. Set NDK=/path/to/android-ndk-rXX
  looked at \$NDK, \$ANDROID_NDK_HOME, \$ANDROID_NDK_ROOT,
  ~/Android/Sdk/ndk/*, /opt/android-ndk*, ${TMPDIR:-/tmp}/ndk/*"

need make sed
mkdir -p "$O" "$DEST"

SHIM=$O/.bionic-shim
mkdir -p "$SHIM"
cat > "$SHIM/clang" <<EOF
#!/bin/sh
exec $TOOL/clang "\$@" --target=aarch64-linux-android$API
EOF
cp "$SHIM/clang" "$SHIM/clang++"
chmod +x "$SHIM/clang" "$SHIM/clang++"
for t in ld.lld llvm-ar llvm-nm llvm-objcopy llvm-objdump llvm-readelf llvm-strip; do
	ln -sf "$TOOL/$t" "$SHIM/$t"
done
export PATH="$SHIM:$TOOL:$PATH"

HOST_ARGS=(HOSTCC=/usr/bin/clang HOSTCXX=/usr/bin/clang++)
MAKE_ARGS=(-C "$TREE" O="$O" ARCH=um SUBARCH=arm64 LLVM=1 "${HOST_ARGS[@]}" -j"$JOBS")

say "configuring (head $(git -C "$TREE" rev-parse --short HEAD 2>/dev/null || echo '?'))"
make "${MAKE_ARGS[@]}" defconfig >/dev/null

"$TREE"/scripts/config --file "$O/.config" -e STATIC_LINK -e UML_NET_VECTOR

FRAGMENTS=("$HERE/config/uml.config")
for extra in ${EXTRA_CONFIG:-}; do
	[ -f "$extra" ] || die "no such config fragment: $extra"
	FRAGMENTS+=("$extra")
done
"$TREE"/scripts/kconfig/merge_config.sh -m -O "$O" "$O/.config" "${FRAGMENTS[@]}" >/dev/null
make "${MAKE_ARGS[@]}" olddefconfig >/dev/null

say "checking the configuration took"
required=(
	STATIC_LINK UML_NET_VECTOR HOSTFS BLK_DEV_UBD
	EXT4_FS TMPFS DEVTMPFS OVERLAY_FS BLK_DEV_LOOP
	PACKET INET
)
missing=
for sym in "${required[@]}"; do
	grep -qx "CONFIG_$sym=y" "$O/.config" || missing="$missing $sym"
done
[ -z "$missing" ] || die "these did not survive olddefconfig:$missing
  Check config/uml.config against this kernel tree; a symbol that was
  renamed or gained a dependency upstream fails here rather than at
  runtime on a phone."
info "all ${#required[@]} required symbols are built in"

say "building with $JOBS jobs"
make "${MAKE_ARGS[@]}"

[ -f "$O/linux" ] || die "the build produced no kernel at $O/linux"

say "collecting"
cp -f "$O/linux" "$DEST/linux-uml"
cp -f "$O/arch/um/kernel/skas/stub_exe" "$DEST/stub_exe"
cp -f "$O/.config" "$DEST/linux-uml.config"

"$TOOL/llvm-strip" "$DEST/linux-uml" 2>/dev/null || warn "llvm-strip failed; shipping unstripped"

record_artifact "$DEST/linux-uml"
record_artifact "$DEST/stub_exe"

printf '\n'
printf '%-22s %s\n' "linux-uml:" "$(human "$(stat -c%s "$DEST/linux-uml")")"
printf '%-22s %s\n' "stub_exe:"  "$(human "$(stat -c%s "$DEST/stub_exe")")"
printf '%-22s %s\n' "libc:"      "bionic (API $API)"
file -b "$DEST/linux-uml" | sed 's/^/   /'
