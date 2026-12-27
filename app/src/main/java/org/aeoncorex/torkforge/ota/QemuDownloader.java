package org.aeoncorex.torkforge.ota;

import android.content.Context;

import org.aeoncorex.torkforge.engine.EngineType;

public final class QemuDownloader {

    private QemuDownloader() {}

    public static final class Bundle {
        public final RemoteManifest.Asset qemu;
        public final RemoteManifest.Asset kernel;
        public final RemoteManifest.Asset initrd;
        public final RemoteManifest.Asset libslirp;
        public final RemoteManifest.Asset rootfs;

        Bundle(RemoteManifest.Asset qemu, RemoteManifest.Asset kernel, RemoteManifest.Asset initrd,
               RemoteManifest.Asset libslirp, RemoteManifest.Asset rootfs) {
            this.qemu = qemu;
            this.kernel = kernel;
            this.initrd = initrd;
            this.libslirp = libslirp;
            this.rootfs = rootfs;
        }
    }

    public static Bundle resolve(Context context) {
        RemoteManifest manifest = ManifestService.fetch(context);
        boolean umlOnly = EngineType.isUml(new org.aeoncorex.torkforge.utils.Core(context));
        boolean usable = manifest != null && manifest.rootless != null
                && (umlOnly ? manifest.rootless.isCompleteForUml() : manifest.rootless.isComplete());
        if (usable) {
            RemoteManifest.RootlessAssets r = manifest.rootless;
            return new Bundle(r.qemu, r.kernel, r.initrd, r.libslirp, r.rootfs);
        }
        // Manifest unreachable and nothing cached: fall back to the pinned
        // assets WITH their checksums, so the rootfs is still verified.
        return new Bundle(
                new RemoteManifest.Asset(StrykerEndpoints.FALLBACK_ROOTLESS_QEMU,
                        StrykerEndpoints.FALLBACK_ROOTLESS_QEMU_SHA256,
                        StrykerEndpoints.FALLBACK_ROOTLESS_QEMU_SIZE),
                new RemoteManifest.Asset(StrykerEndpoints.FALLBACK_ROOTLESS_KERNEL,
                        StrykerEndpoints.FALLBACK_ROOTLESS_KERNEL_SHA256,
                        StrykerEndpoints.FALLBACK_ROOTLESS_KERNEL_SIZE),
                new RemoteManifest.Asset(StrykerEndpoints.FALLBACK_ROOTLESS_INITRD,
                        StrykerEndpoints.FALLBACK_ROOTLESS_INITRD_SHA256,
                        StrykerEndpoints.FALLBACK_ROOTLESS_INITRD_SIZE),
                new RemoteManifest.Asset(StrykerEndpoints.FALLBACK_ROOTLESS_LIBSLIRP,
                        StrykerEndpoints.FALLBACK_ROOTLESS_LIBSLIRP_SHA256,
                        StrykerEndpoints.FALLBACK_ROOTLESS_LIBSLIRP_SIZE),
                new RemoteManifest.Asset(StrykerEndpoints.FALLBACK_ROOTLESS_ROOTFS,
                        StrykerEndpoints.FALLBACK_ROOTLESS_ROOTFS_SHA256,
                        StrykerEndpoints.FALLBACK_ROOTLESS_ROOTFS_SIZE));
    }
}
