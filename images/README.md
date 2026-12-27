# TorkForge guest images

Recipes for the kernels and root filesystem the TorkForge app boots.
Adapted from StrykerOSS `images/` (GPL-3.0; see `../ATTRIBUTION.md` for
exactly what came from where). One Debian tree, packed for three engines:

| file | engine | what it is |
|---|---|---|
| `linux-uml`, `stub_exe` | UML (rootless, native) | kernel as an Android executable |
| `rootfs.imgz` | QEMU fallback / UML | Debian trixie arm64 + build toolchain, ext4, gzipped |
| `initrd.img` | QEMU fallback | initramfs for a staged VM kernel (only when modules are staged) |
| `torkforge-chroot64-debian.tar.gz` | chroot (rooted) | the same Debian, as a tarball rooted at `release/` |

The package set is **not** in this directory: `rootfs/build.sh` installs
`../../guest/packages.list`, so the image and `torkforge-setup.sh` can
never drift apart. The guest scripts are also baked into the image at
`/usr/local/bin/torkforge-{setup,build,doctor}.sh`.

## Build

```sh
# Root filesystem (needs root: loop mounts, device nodes)
sudo images/rootfs/build.sh

# UML kernel (needs the arm64 UML port checkout + an Android NDK)
TREE=/path/to/linux-um-arm64 NDK=/path/to/android-ndk-rXX \
    images/kernel/build-uml.sh

# Audit before publishing: no host keys, no build-machine identity,
# key-only SSH, locked root password
sudo images/rootfs/audit.sh images/out/vm/rootfs.img
```

Build-machine requirements:

```sh
apt install debootstrap qemu-user-static binfmt-support e2fsprogs \
            gcc-aarch64-linux-gnu bc flex bison libssl-dev dpkg-dev
```

Notes inherited from upstream and still true here:

- **SSH is the transport.** Key-only, root password locked, host keys
  generated on first boot and the fingerprint written back into the share
  for the app to pin. Never reintroduce an unauthenticated shell listener;
  `rootfs/audit.sh` fails the build if one appears.
- **Nothing from the build machine.** `rootfs/scrub.sh` strips it,
  `rootfs/audit.sh` looks for what is left, and `lib/common.sh` pins the
  kernel build identity so two builds of the same inputs match.
- The QEMU VM kernel (`Image`) is not built by a recipe in this tree yet;
  `rootfs/build.sh` stages modules/initrd only when a kernel release is
  placed under `images/out/vm/` (`kernel.release`, `Image.config`,
  `modules/`). TODO: adapt upstream `images/kernel/build-vm.sh` when the
  QEMU fallback is wired into the app.
