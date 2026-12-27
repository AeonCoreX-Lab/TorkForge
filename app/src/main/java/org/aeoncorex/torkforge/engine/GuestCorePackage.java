package org.aeoncorex.torkforge.engine;

import android.content.Context;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;

/**
 * Optional TorkForge guest tooling package.
 *
 * TorkForge does not bundle the upstream Stryker guest-core payload. If a
 * plain (unencrypted) tar is supplied at {@link #ASSET} in the APK assets it
 * is staged verbatim for unpacking inside the guest; when the asset is
 * absent, {@link #isBundled(Context)} is false and deployment is a no-op.
 * The guest rootfs is expected to provide its own agent/tooling, or the
 * user installs build tools in the guest with apt (see README).
 */
public final class GuestCorePackage {

    public static final String ASSET = "torkforge/guest-tooling.tar";

    private GuestCorePackage() {
    }

    public static boolean isBundled(Context ctx) {
        try {
            String[] files = ctx.getAssets().list("torkforge");
            if (files == null) return false;
            for (String f : files) {
                if (f.equals("guest-tooling.tar")) return true;
            }
        } catch (IOException ignored) {
        }
        return false;
    }

    public static void extractTo(Context ctx, File dest) throws IOException {
        try (InputStream in = ctx.getAssets().open(ASSET);
             FileOutputStream out = new FileOutputStream(dest)) {
            byte[] buf = new byte[1 << 16];
            int r;
            while ((r = in.read(buf)) != -1) out.write(buf, 0, r);
            out.flush();
            out.getFD().sync();
        }
    }
}
