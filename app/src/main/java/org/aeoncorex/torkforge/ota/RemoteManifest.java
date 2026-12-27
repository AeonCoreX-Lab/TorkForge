package org.aeoncorex.torkforge.ota;


import org.json.JSONException;
import org.json.JSONObject;


public final class RemoteManifest {

    public static final class Asset {
        public final String url;
        public final String sha256;
        public final long size;

        public Asset(String url, String sha256, long size) {
            this.url = url;
            this.sha256 = sha256;
            this.size = size;
        }

        public boolean isUsable() {
            return url != null && url.startsWith("https://");
        }
    }


    public static final class RootlessAssets {
        public final Asset qemu;
        public final Asset kernel;
        public final Asset initrd;
        public final Asset libslirp;
        public final Asset rootfs;
        public final Asset umlKernel;
        public final Asset umlStub;

        RootlessAssets(Asset qemu, Asset kernel, Asset initrd, Asset libslirp, Asset rootfs) {
            this(qemu, kernel, initrd, libslirp, rootfs, null, null);
        }

        RootlessAssets(Asset qemu, Asset kernel, Asset initrd, Asset libslirp, Asset rootfs,
                       Asset umlKernel, Asset umlStub) {
            this.qemu = qemu;
            this.kernel = kernel;
            this.initrd = initrd;
            this.libslirp = libslirp;
            this.rootfs = rootfs;
            this.umlKernel = umlKernel;
            this.umlStub = umlStub;
        }

        public boolean isComplete() {
            return qemu != null && qemu.isUsable()
                    && kernel != null && kernel.isUsable()
                    && initrd != null && initrd.isUsable()
                    && libslirp != null && libslirp.isUsable()
                    && rootfs != null && rootfs.isUsable();
        }

        public boolean isCompleteForUml() {
            return rootfs != null && rootfs.isUsable();
        }
    }


    public int manifestVersion = 1;
    public String rootlessVersion = "";
    public String kernelRelease = "";
    public RootlessAssets rootless;

    public static RemoteManifest fromJson(String json) throws JSONException {
        JSONObject root = new JSONObject(json);
        RemoteManifest manifest = new RemoteManifest();
        manifest.manifestVersion = root.optInt("manifest_version", 1);

        JSONObject rootless = pickForThisBuild(root, "rootless_v2", "rootless");
        if (rootless != null) {
            manifest.rootlessVersion = rootless.optString("version", "");
            manifest.kernelRelease = rootless.optString("kernel_release", "");
            manifest.rootless = new RootlessAssets(
                    asset(rootless.optJSONObject("qemu")),
                    asset(rootless.optJSONObject("kernel")),
                    asset(rootless.optJSONObject("initrd")),
                    asset(rootless.optJSONObject("libslirp")),
                    asset(rootless.optJSONObject("rootfs")),
                    asset(rootless.optJSONObject("uml_kernel")),
                    asset(rootless.optJSONObject("uml_stub")));
        }

        return manifest;
    }

    private static JSONObject pickForThisBuild(JSONObject parent, String preferred, String fallback) {
        JSONObject p = parent.optJSONObject(preferred);
        if (p != null
                && org.aeoncorex.torkforge.BuildConfig.VERSION_CODE >= p.optInt("min_version_code", 0)) {
            return p;
        }
        return parent.optJSONObject(fallback);
    }

    private static Asset asset(JSONObject o) {
        if (o == null) return null;
        return new Asset(o.optString("url", ""), o.optString("sha256", ""), o.optLong("size", 0));
    }
}
