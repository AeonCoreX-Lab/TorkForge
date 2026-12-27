# The TorkForge guest environment

TorkForge is a GPL-3.0 Android app (a fork of StrykerOSS) whose job is to
let a phone build and export TorkEngine games. It does that by booting a
real Debian trixie arm64 system — the *guest* — inside the app, with a
game-build toolchain installed: clang, cmake, ninja, scons, Python, Git,
a JDK, and the `torkforge-setup` / `torkforge-build` / `torkforge-doctor`
scripts from `guest/scripts/`.

## Architecture: one guest, three engines

The same Debian tree (built by `images/rootfs/build.sh` from
`guest/packages.list`) runs under whichever engine the device allows:

| Engine | Root needed | How it runs | Speed |
|---|---|---|---|
| **UML** (User-Mode Linux) | No | The Linux kernel compiled as an Android executable (`images/kernel/build-uml.sh`, `ARCH=um SUBARCH=arm64`, static against bionic). Guest processes are native arm64 code; the kernel is a user process. | Native instruction speed, but effectively **uniprocessor** and with syscall overhead. |
| **QEMU** | No | `qemu-system-aarch64 -M virt` booting the ext4 rootfs image. Fallback for devices where UML cannot run. | Emulated. Slow — a last resort, not a build machine. |
| **chroot** | Yes | The tarball unpacked and chrooted into directly; guest processes run on the phone's own kernel. | Fastest: native and multi-core. |

UML is the primary rootless path: no root, no emulation, real Linux
syscalls for clang/Gradle/scons. The guest is reached over **key-only
SSH** in all three engines — the app generates a keypair, drops the
public half into the shared folder, the guest's init installs it before
sshd starts, host keys are generated on first boot (never shipped in the
image) and the fingerprint is written back for the app to pin. Projects
and build output cross between phone and guest through the shared folder
(`/sdcard/TorkForge`, hostfs under UML, 9p under QEMU).

Inside the guest:

```sh
torkforge-setup.sh                 # toolchain, templates, ~/projects, ~/torkforge
torkforge-doctor.sh                # PASS/WARN/FAIL per tool, disk, RAM, engine
torkforge-build.sh ~/projects/my-game android   # or: linux
```

Exports land in `~/torkforge/out/<project>-<target>-<timestamp>/` with a
`sha256sums.txt` and the full export log.

## Why build on the phone at all?

Because for many TorkEngine developers the phone *is* the computer. A
guest that can export an installable APK on-device closes the loop —
edit, export, install, playtest — with no PC, no account, and no upload
of the project to someone else's server. It also makes builds
reproducible in a pinned Debian environment instead of depending on
whatever happens to be installed on a desktop.

## Honest limits

- **UML is effectively uniprocessor.** Guest builds are serial no matter
  how many cores the phone has. Exporting a game with prebuilt templates
  (packaging assets, signing an APK) is fine. Compiling the engine or a
  large native library from source in the guest is slow — tens of
  minutes to hours — and thermally throttled on top of that.
- **QEMU is emulation.** It exists so the guest still boots where UML
  cannot; do not plan real builds on it.
- **RAM and storage are the phone's.** clang + Gradle together want
  several GB; `torkforge-doctor.sh` reports what is actually available.
  The toolchain image itself is a few GB on internal storage.
- **CI remains the main path for heavy builds.** Engine releases, custom
  export templates and large native compiles belong on GitHub Actions or
  a desktop. The guest is for game exports, small native modules, and
  being able to build *at all* without a PC — not a replacement for CI.
- **Unverified pieces are marked, not guessed.** There is no verified
  public URL yet for a TorkEngine headless arm64 binary or its export
  templates, so `torkforge-setup.sh` takes them as environment variables
  (`TORK_ENGINE_BIN_URL`, `TORK_ENGINE_TEMPLATES_URL`, …) with empty,
  TODO-marked defaults and skips those steps with a warning. Likewise
  the JDK: Debian trixie ships OpenJDK 21, not the 17 that upstream
  Godot documents for Android Gradle exports, so setup can fetch a JDK 17
  tarball (`JDK17_URL`) if TorkEngine turns out to require exactly 17.
  Until those are verified on a real device, treat Android export from
  the guest as *designed and scripted, not yet proven*.

## Security notes

- **Key-only SSH, locked root password, per-install host keys.** The
  image ships no credentials; `images/rootfs/audit.sh` fails a build
  that reintroduces host keys, a root password hash, password
  authentication, or an unauthenticated shell listener. Any other app on
  the phone must not be able to reach a guest shell.
- **The guest is not a sandbox for hostile code.** Under chroot it shares
  the phone's kernel; under UML/QEMU it is isolated from Android but the
  shared folder is deliberately shared. Only build projects you trust —
  build scripts (scons, Gradle, project Python) execute arbitrary code
  by design.
- **Downloads are checksum-verified when a checksum is configured**
  (`<NAME>_SHA256` next to each `*_URL` in setup) and loudly warned about
  when not. Prefer configuring checksums for the engine, templates, SDK
  and JDK archives.
- **Signing keys stay in the guest.** Android release keystores used for
  exports should be generated in the guest (or copied in deliberately),
  backed up by the developer, and never committed to the game repo.
  Debug exports use the standard debug key and are for playtesting only.
- **No pentest tooling.** TorkForge forks StrykerOSS's guest machinery,
  not its arsenal: `guest/packages.list` is a build toolchain and the
  wireless/USB kernel surface was removed from the UML config. See
  `ATTRIBUTION.md` for provenance (GPL-3.0 throughout).
