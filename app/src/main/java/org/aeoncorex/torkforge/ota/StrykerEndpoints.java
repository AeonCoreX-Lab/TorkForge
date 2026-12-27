package org.aeoncorex.torkforge.ota;

public final class StrykerEndpoints {
    // Upstream StrykerOSS release endpoints: TorkForge fetches the same
    // GPL QEMU/kernel/rootfs guest artifacts from upstream releases.


    public static final String GITHUB_REPO = "https://github.com/zalexdev/strykerapp";

    public static final String MANIFEST_URL =
            "https://raw.githubusercontent.com/zalexdev/strykerapp/main/stryker_manifest.json";


    private static final String ROOTLESS_BASE =
            "https://github.com/zalexdev/strykerapp/releases/download/rootless-main/";
    public static final String FALLBACK_ROOTLESS_QEMU     = ROOTLESS_BASE + "qemu-system-aarch64";
    public static final String FALLBACK_ROOTLESS_KERNEL   = ROOTLESS_BASE + "Image";
    public static final String FALLBACK_ROOTLESS_LIBSLIRP = ROOTLESS_BASE + "libslirp.so";
    public static final String FALLBACK_ROOTLESS_INITRD   = ROOTLESS_BASE + "initrd.img";
    public static final String FALLBACK_ROOTLESS_ROOTFS   = ROOTLESS_BASE + "rootfs.imgz";

    public static final String PREFS = "torkforge_ota";

    private StrykerEndpoints() {
    }
}
