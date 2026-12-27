# TorkForge

![TorkForge logo](branding/logo.png)

**TorkForge** is a GPL-3.0 Android build-environment app by AeonCoreX: it
boots a Linux guest on the phone — rootless User Mode Linux, a QEMU
virtual machine, or chroot on rooted devices — so TorkEngine export
games can be built on-device, with a real terminal and guest build
tools. First run walks through onboarding with the engine
installation built in (rootfs download is SHA-256-verified; roughly
428 MB, Wi-Fi recommended), then a dashboard for engine start/stop,
terminal, guest toolchain setup and build scripts. TorkForge
branding throughout: launcher, splash, onboarding and terminal.

Application ID: `org.aeoncorex.torkforge` · Version: `0.1.0` · arm64-v8a only.

## Fork attribution

TorkForge is a fork of **StrykerOSS** by **zalexdev**
(<https://github.com/zalexdev/strykerapp>), taken at commit
`7590566f05e6367602d1d18771017da0c613ef37` and licensed under the
**GNU General Public License v3.0** (see [`LICENSE`](LICENSE) and
[`THIRD-PARTY-NOTICES.md`](THIRD-PARTY-NOTICES.md)).

What was kept: the separable proven layers — the NeoTerm terminal
(`terminal/`, `NeoLang/`, `NeoTermBridge/`, `chrome-tabs/`, `Xorg/`) and
the Linux guest engines (`engine/`: QEMU rootless VM + UML, guest exec
over SSH, USB passthrough), logging, and the QEMU artifact downloader.

What was removed: the entire pentest application layer — Wi-Fi attack,
exploit/arsenal, Metasploit/Nuclei/Hydra/SearchSploit, HID/Ducky,
MAC changer, hash cracking, wordlists, network scanning, Cameradar,
handshake capture, and the bundled pentest guest-core payload
(`stryker-guest-core.tar.enc`) with its assets (`checker.py`, HID
payloads/keymaps, `changemac`, `routes.txt`, vendor/codename databases,
wordlists). The app package was renamed
`com.zalexdev.stryker` → `org.aeoncorex.torkforge`; upstream copyright
headers are preserved. Guest-internal names the upstream rootfs expects
(agent binaries, share mount tag, kernel command line) were deliberately
left unchanged so the guest still boots.

## What it does

- Install/download the engine artifacts (QEMU kernel, initrd, Debian
  rootfs) from the upstream StrykerOSS releases, SHA/manifest-verified by
  the inherited downloader.
- Start/stop the VM (QEMU) or UML guest as a foreground service.
- Open the bundled terminal.
- Check the guest toolchain (`cargo`, `rustc`, `cmake`, `ninja`, `make`,
  `git`, `godot`, …), install base build tools with apt inside the guest,
  and run a build script (path inside the guest, default
  `/root/torkengine/build.sh`) through guest exec.

## Build

Requirements: JDK 17, Android SDK platform 36, build-tools 36.0.0,
NDK 25.1.8937393, CMake 3.22.1 (see `.github/workflows/build.yml`).

The prebuilt engine binaries (~54 MB of `arm64-v8a` `.so` files) are not
carried in git. Fetch the exact pinned upstream files first — each is
SHA-256-verified:

```sh
bash scripts/fetch-engine-binaries.sh
./gradlew assembleDebug
```

CI (`.github/workflows/build.yml`, `ubuntu-24.04`) does exactly this and
uploads the debug APK as an artifact.

## Honest limits

- **Not yet built or device-tested.** This tree was assembled and
  reference-checked (imports, resources, assets) without a local Java/
  Android toolchain; the first CI build and a phone test are still
  pending. Treat `0.1.0` as a first fork snapshot, not a proven release.
- **No guest tooling payload is bundled.** The upstream guest-core tarball
  was pentest tooling and was removed, so guest-agent/tooling deployment
  is an optional no-op: if `assets/torkforge/guest-tooling.tar` is
  supplied it is staged into the guest, otherwise build tools are
  installed in the guest with apt. If the downloaded rootfs does not
  already provide the guest agent the engine expects, guest exec/build
  actions will not answer until that is resolved.
- **Engine artifacts come from upstream releases.** Kernel/rootfs/QEMU
  downloads still point at StrykerOSS release endpoints (GPL artifacts,
  see notices); TorkForge does not yet publish its own guest images.
- **arm64-v8a only**, matching the upstream engines. Performance is that
  of QEMU/UML on a phone — suitable for building export games, not a
  desktop replacement.
- Root (chroot) mode code paths inherited from upstream remain in the
  engine layer but are not exposed in the UI; the supported modes are
  the rootless VM and UML.
- Release signing is not configured; CI produces a debug APK.

## License

GPL-3.0. See [`LICENSE`](LICENSE) and
[`THIRD-PARTY-NOTICES.md`](THIRD-PARTY-NOTICES.md) for component licenses
and fork attribution.

## Guest build environment

The Debian guest toolchain lives in [`guest/`](guest/) (package list and
`torkforge-setup` / `torkforge-build` / `torkforge-doctor` scripts), the
rootfs and UML kernel recipes in [`images/`](images/), and the design and
honest limits in [`docs/guest-environment.md`](docs/guest-environment.md).
