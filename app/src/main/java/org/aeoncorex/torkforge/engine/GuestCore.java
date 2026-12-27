package org.aeoncorex.torkforge.engine;

import org.aeoncorex.torkforge.utils.Core;

/**
 * Optional guest tooling deployment. No tooling payload is bundled with
 * TorkForge (the upstream pentest guest-core was removed); when no
 * {@code assets/torkforge/guest-tooling.tar} is present these calls are
 * clearly-reported no-ops and build tools are installed in the guest
 * instead (apt / the in-app toolchain check).
 */
public final class GuestCore {

    public static final String ASSET = GuestCorePackage.ASSET;
    public static final String MARKER = "/opt/torkforge/.tooling";
    public static final String VERSION_FILE = "/opt/torkforge/.version";
    public static final String VERSION = "1";

    private GuestCore() {
    }

    public static boolean ensure(Core core) {
        if (core == null || core.context == null) return false;
        if (!GuestCorePackage.isBundled(core.context)) return false;
        if (core.isRootless()) return core.rootless().ensureGuestCore();
        return false;
    }

    public static boolean deploy(Core core) {
        if (core == null || core.context == null) return false;
        if (!GuestCorePackage.isBundled(core.context)) return false;
        if (core.isRootless()) return core.rootless().deployGuestCore();
        return false;
    }
}
