package org.aeoncorex.torkforge.engine;

import android.content.Context;

import org.aeoncorex.torkforge.utils.Core;
import com.stryker.terminal.bridge.StrykerLog;

public final class Engines {

    private Engines() {}

    private static volatile UmlEngine umlInstance;

    private static volatile EngineType lastReported;

    public static GuestEngine active(Context context, EngineType type) {
        // The terminal's "ssh:guest" session needs this factory; nothing
        // else ever registered it, so guest terminal sessions always
        // failed with "no remote shell factory registered". Registration
        // is a cheap static assignment, safe to repeat on every call.
        GuestShellFactory.install();
        if (type != lastReported) {
            lastReported = type;
            StrykerLog.i("Engines", "active engine: " + type);
        }
        GuestEngine engine = (type == EngineType.UML)
                ? uml(context) : RootlessEngine.get(context);
        // Fresh install: the APK bundles no rootfs/kernel (they are a
        // ~500 MB OTA download), so kick off the first-run download here —
        // the dashboard, service and status paths all pass through
        // active(). Guarded inside: once per process, never after a hard
        // failure, no-op when installed.
        QemuInstaller.maybeAutoInstallFirstRun(context, type, engine.isInstalled());
        return engine;
    }

    public static GuestEngine active(Core core) {
        return active(core.context, EngineType.active(core));
    }

    public static UmlEngine uml(Context context) {
        if (umlInstance == null) {
            synchronized (Engines.class) {
                if (umlInstance == null) umlInstance = new UmlEngine(context);
            }
        }
        return umlInstance;
    }

    public static GuestEngine running(Context context) {
        UmlEngine u = umlInstance;
        if (u != null && u.isRunning()) return u;
        RootlessEngine q = RootlessEngine.get(context);
        if (q.isRunning()) return q;
        return null;
    }

    public static void stopAll(Context context) {
        UmlEngine u = umlInstance;
        if (u != null && u.isRunning()) u.stop();
        RootlessEngine q = RootlessEngine.get(context);
        if (q.isRunning()) q.stop();
    }
}
