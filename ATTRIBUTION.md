# Attribution and licence notes

TorkForge is a fork of **StrykerOSS** (https://github.com/zalexdev/strykerapp)
and is distributed under the **GNU General Public License v3.0**, the same
licence as upstream. The full licence text ships with the app repository
(`LICENSE`); nothing in this directory changes that.

What in this guest-tooling tree derives from StrykerOSS:

| Path | Origin |
|---|---|
| `images/lib/common.sh` | Adapted from StrykerOSS `images/lib/common.sh` (identity pinning, deterministic tar/gzip, artifact recording). Build identity renamed `stryker` → `torkforge`. |
| `images/rootfs/build.sh` | Adapted from StrykerOSS `images/rootfs/build.sh` (debootstrap → chroot tarball + ext4 image + initrd). Pentest/wireless/firmware parts removed; package list, guest files, hostname, share path and artifact names are TorkForge's. |
| `images/rootfs/scrub.sh`, `images/rootfs/audit.sh` | Adapted from the StrykerOSS files of the same names (strip build-machine identity; fail the build if any survives). |
| `images/kernel/build-uml.sh` | Adapted from StrykerOSS `images/kernel/build-uml.sh` (`ARCH=um SUBARCH=arm64` against Android bionic, static). Wireless/USB driver requirements removed. |
| `images/kernel/config/uml.config` | Trimmed from StrykerOSS `images/kernel/config/uml.config`; wireless, USB/IP and netfilter blocks dropped, build-guest essentials kept. |
| `images/rootfs/guest/*` | Adapted from StrykerOSS `images/rootfs/guest/*` (key-only SSH guest init, UML init, systemctl shim, sshd config, profile). Renamed and stripped of wireless/pentest behaviour. |
| `guest/packages.list` | Format follows StrykerOSS `images/rootfs/packages.list`; contents are a TorkForge build toolchain, with no upstream pentest packages. |

Original to TorkForge (no upstream counterpart):
`guest/scripts/torkforge-setup.sh`, `guest/scripts/torkforge-build.sh`,
`guest/scripts/torkforge-doctor.sh`, `docs/guest-environment.md`.

Each adapted file also carries an origin note in its header comment.
Debian packages inside a built rootfs keep their own licences
(`/usr/share/doc/<package>/copyright` in the image). The UML kernel is
Linux (GPL-2.0) built from the arm64 UML port's tree; see
`images/kernel/build-uml.sh`.
