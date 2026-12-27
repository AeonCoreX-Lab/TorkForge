# Third-Party Notices

TorkForge is licensed under the **GNU General Public License v3.0** (see
[`LICENSE`](LICENSE)).

TorkForge is a fork of **StrykerOSS** by **zalexdev**
(<https://github.com/zalexdev/strykerapp>, forked at commit
`7590566f05e6367602d1d18771017da0c613ef37`). The pentest application layer
of StrykerOSS was removed; the terminal, Linux guest engines (QEMU/UML),
and supporting modules below were kept, rebranded, and adapted into a
build-environment app. Upstream copyright headers are preserved in the
source files that carry them.

It incorporates and/or bundles the third-party components listed below.
Each component remains under its own license; only the combined work is
distributed under the GPLv3. All listed licenses are GPLv3-compatible.

> Corresponding source for every GPL-licensed binary distributed with the
> app is available from its upstream project (linked below) and on request.

---

## Bundled modules (source)

| Component | Origin | License | Notes |
|---|---|---|---|
| App engine/logger/utils layer (`app/`) | [StrykerOSS](https://github.com/zalexdev/strykerapp) (© zalexdev), pentest parts removed, package renamed `com.zalexdev.stryker` → `org.aeoncorex.torkforge` | **GPL-3.0** | Fork attribution: see above and README. |
| Terminal emulator (`terminal/`) | [NeoTerm](https://github.com/NeoTerm/NeoTerm) (© imkiva) built on [Termux](https://termux.com) terminal-emulator (© 2016–2017 Fredrik Fornwall), via StrykerOSS | **GPL-3.0** | Strong-copyleft core; the reason the combined work is GPLv3. |
| `NeoTermBridge/` | NeoTerm remote-execute bridge (© imkiva), via StrykerOSS | **GPL-3.0** | Package renamed upstream `io.neoterm.bridge` → `com.stryker.terminal.bridge` (kept as-is). |
| `NeoLang/` | NeoLang config language (NeoTerm / Kiva) | **Apache-2.0** | Compatible one-way into GPLv3. |
| `Xorg/` | [libsdl-android / XServer XSDL](https://sourceforge.net/projects/libsdl-android/) (© 2009–2014 Sergii Pylypenko) | **zlib** | `GLSurfaceView_SDL.java` © 2008 The Android Open Source Project — **Apache-2.0**. |
| `chrome-tabs/` | [ChromeLikeTabSwitcher](https://github.com/michael-rapp/ChromeLikeTabSwitcher) (© 2016–2017 Michael Rapp) + android-util | **Apache-2.0** | |

Additional libraries referenced by the terminal module (EventBus,
RecyclerView-FastScroll, RecyclerTabLayout, SortedListAdapter/
ModularAdapter, Color-O-Matic, etc.) remain under their respective
upstream licenses.

## Bundled binaries & data (APK assets)

| Asset | Origin | License | Notes |
|---|---|---|---|
| `busybox64` | [BusyBox](https://busybox.net) v1.36.1 (osm0sis build), via StrykerOSS | **GPL-2.0-only** | Shipped as a standalone executable, invoked via `exec` from shell scripts (mere aggregation / separate program). Not statically linked into app code. Corresponding source: busybox.net. |
| `bash` (`terminal/` assets + `libbash.so`) | [GNU Bash](https://www.gnu.org/software/bash/) 5.2.37, via StrykerOSS | **GPL-3.0-or-later** | Unmodified upstream source, signature-checked against GNU's upstream. |
| `usb-attach.sh`, `systemctl-shim` | StrykerOSS (© zalexdev) guest helper scripts | **GPL-3.0** | Kept for USB passthrough / UML guest service handling. |
| Fonts: `SourceCodePro.ttf`, `ZedMono*.ttf`, `UbuntuMono.ttf`, `eks_font.ttf` | Adobe Source Code Pro; be5invis Iosevka/Zed Mono; Canonical Ubuntu Mono; Google Noto | **OFL-1.1** / **UFL-1.0** | License texts retained; OFL Reserved Font Names respected. |

No guest-core payload is bundled: the upstream Stryker guest-core tarball
(pentest tools) was removed. An optional, user-supplied
`assets/torkforge/guest-tooling.tar` may be staged into the guest if
present; it is not part of this distribution.

## Engine binaries (fetched at build time, not in git)

`scripts/fetch-engine-binaries.sh` downloads these exact `arm64-v8a`
jniLibs from the pinned upstream StrykerOSS commit and verifies SHA-256
before placing them in the build.

| Artifact | Origin | License | Notes |
|---|---|---|---|
| `libqemu.so` (`qemu-system-aarch64`) | [QEMU](https://www.qemu.org) — custom build (`--enable-libusb`, virtfs), via StrykerOSS | **GPL-2.0-only** | Not stock Debian QEMU. Corresponding source and build configuration on request from upstream. |
| `libuml.so`, `libstub.so` | User-Mode Linux kernel + stub, via StrykerOSS | **GPL-2.0** | |
| `libslirp.so` | [libslirp](https://gitlab.freedesktop.org/slirp/libslirp) | **BSD-3-Clause** | Binary redistribution requires the upstream copyright notice, reproduced in the release notes. |
| `libumnet.so`, `libpasst.so`, `libumusb.so` | UML networking / USB helpers, via StrykerOSS | per upstream | See StrykerOSS for source. |
| `libbash.so` | [GNU Bash](https://www.gnu.org/software/bash/) 5.2.37 | **GPL-3.0-or-later** | See above. |

## Downloaded by the app at first install (not bundled)

| Artifact | Origin | License | Notes |
|---|---|---|---|
| `Image`, `initrd.img` | Debian kernel `6.12.94+deb13-arm64`, via StrykerOSS releases | **GPL-2.0** | Unmodified Debian binary; source via `apt source linux`. |
| `rootfs.imgz` | Debian trixie arm64, via StrykerOSS releases | per-package | `/usr/share/doc/<package>/copyright` inside the image; see <https://www.debian.org/legal/licenses/>. |
| Build tools installed in the guest (apt) | Debian packages chosen by the user | per-package | Installed by the user inside the guest; not distributed by this project. |
