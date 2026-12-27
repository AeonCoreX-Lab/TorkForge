package org.aeoncorex.torkforge.ota;

public final class StrykerEndpoints {
    // Upstream StrykerOSS release endpoints: TorkForge fetches the same
    // GPL QEMU/kernel/rootfs guest artifacts from upstream releases.
    //
    // The manifest is pinned to the exact upstream commit this fork was
    // taken from — the same pin scripts/fetch-engine-binaries.sh uses for
    // the bundled .so files — so the downloaded kernel/rootfs generation
    // always matches the bundled libqemu/libuml. Bump both pins together.
    // (Previously this read the moving "main" branch and the fallback
    // assets below carried no checksum at all, so a fresh install could
    // silently fetch a mismatched, unverified rootfs.)

    public static final String UPSTREAM_COMMIT =
            "7590566f05e6367602d1d18771017da0c613ef37";

    public static final String GITHUB_REPO = "https://github.com/zalexdev/strykerapp";

    public static final String MANIFEST_URL =
            "https://raw.githubusercontent.com/zalexdev/strykerapp/"
                    + UPSTREAM_COMMIT + "/stryker_manifest.json";


    private static final String ROOTLESS_BASE =
            "https://github.com/zalexdev/strykerapp/releases/download/rootless-main/";
    public static final String FALLBACK_ROOTLESS_QEMU     = ROOTLESS_BASE + "qemu-system-aarch64";
    public static final String FALLBACK_ROOTLESS_KERNEL   = ROOTLESS_BASE + "Image";
    public static final String FALLBACK_ROOTLESS_LIBSLIRP = ROOTLESS_BASE + "libslirp.so";
    public static final String FALLBACK_ROOTLESS_INITRD   = ROOTLESS_BASE + "initrd.img";
    public static final String FALLBACK_ROOTLESS_ROOTFS   = ROOTLESS_BASE + "rootfs.imgz";

    // SHA-256 + size of the fallback assets, copied from the pinned
    // manifest's "rootless" block. The release tag is rolling, so if
    // upstream ever replaces these files the checksum fails loudly
    // (install error state) instead of installing a mismatched image.
    public static final String FALLBACK_ROOTLESS_QEMU_SHA256 =
            "2a87f531371b3f8d45141d48632e0dbe2c3d968fbcb385ba105d671479fb8c99";
    public static final long FALLBACK_ROOTLESS_QEMU_SIZE = 43800304L;
    public static final String FALLBACK_ROOTLESS_KERNEL_SHA256 =
            "cbe59a02e7ea979a150661032440c94e2c4db0b735af2416e11ae5cac15a58e4";
    public static final long FALLBACK_ROOTLESS_KERNEL_SIZE = 37605312L;
    public static final String FALLBACK_ROOTLESS_LIBSLIRP_SHA256 =
            "226372426fda32c9fccd8e831d0901a86bfff3c3e6f7a60336d6dde149f756c4";
    public static final long FALLBACK_ROOTLESS_LIBSLIRP_SIZE = 1145496L;
    public static final String FALLBACK_ROOTLESS_INITRD_SHA256 =
            "655f3ef013e7818e9ee874cf3b44a4c0bdc8a586c986cf237cb74c41862dfd02";
    public static final long FALLBACK_ROOTLESS_INITRD_SIZE = 38301815L;
    public static final String FALLBACK_ROOTLESS_ROOTFS_SHA256 =
            "f80c2b1e2433c3036aa745da2a5935cf5dd61b65b17bbeabae87b49bd68a12ef";
    public static final long FALLBACK_ROOTLESS_ROOTFS_SIZE = 427974567L;

    public static final String PREFS = "torkforge_ota";

    private StrykerEndpoints() {
    }
}
