package org.aeoncorex.torkforge.engine;

import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.content.Context;
import android.content.SharedPreferences;
import android.content.res.AssetManager;
import android.os.Build;

import androidx.core.app.NotificationCompat;

import org.aeoncorex.torkforge.R;
import org.aeoncorex.torkforge.ota.QemuDownloader;
import org.aeoncorex.torkforge.ota.StrykerEndpoints;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.util.zip.GZIPInputStream;
import com.stryker.terminal.bridge.StrykerLog;

public final class QemuInstaller {

    private static final String TAG = "QemuInstaller";
    private static final String ASSET_DIR = "rootless";

    public interface Progress {
        void onStage(Stage stage);
        void onBytes(String label, long done);
        void onLog(int level, String message);

        /** Byte progress with a total (-1 when unknown, e.g. decompressing).
         *  Default forwards to {@link #onBytes} so existing callers keep
         *  working unchanged. */
        default void onProgress(String label, long done, long total) {
            onBytes(label, done);
        }
    }

    public enum Stage {
        PREPARING("Preparing"),
        EXTRACTING_QEMU("Extracting QEMU"),
        EXTRACTING_KERNEL("Extracting kernel"),
        EXTRACTING_LIBS("Extracting libraries"),
        DECOMPRESSING_ROOTFS("Decompressing rootfs"),
        FINALIZING("Finalizing"),
        DONE("Done");

        public final String title;
        Stage(String title) { this.title = title; }
    }

    private QemuInstaller() {}

    private static String rootfsAssetName(Context c) {
        try {
            String[] files = c.getAssets().list(ASSET_DIR);
            if (files == null) return null;
            String imgz = null, gz = null, raw = null;
            for (String f : files) {
                if (f.equals("rootfs.imgz")) imgz = f;
                else if (f.equals("rootfs.img.gz")) gz = f;
                else if (f.equals("rootfs.img")) raw = f;
            }
            if (imgz != null) return imgz;
            if (gz != null) return gz;
            return raw;
        } catch (IOException e) {
            return null;
        }
    }

    private static boolean isCompressed(String assetName) {
        return assetName != null && (assetName.endsWith(".imgz") || assetName.endsWith(".gz"));
    }

    public static boolean assetsPresent(Context c) {
        try {
            String[] files = c.getAssets().list(ASSET_DIR);
            if (files == null) return false;
            boolean k = false, ird = false;
            for (String f : files) {
                if (f.equals("Image")) k = true;
                else if (f.equals("initrd.img")) ird = true;
            }
            return k && ird && rootfsAssetName(c) != null;
        } catch (IOException e) {
            return false;
        }
    }

    public enum Outcome {
        OK,
        OFFLINE,
        FAILED;

        public boolean ok() { return this == OK; }
    }

    // ---- Install state (persisted, so the dashboard/notification can show
    // a real error state after the process dies mid-download) ----
    public static final String STATE_NONE = "none";
    public static final String STATE_RUNNING = "running";
    public static final String STATE_DONE = "done";
    public static final String STATE_FAILED = "failed";
    public static final String STATE_OFFLINE = "offline";

    private static final String KEY_STATE = "install_state";
    private static final String KEY_ERROR = "install_error";
    private static final String KEY_UPDATED = "install_updated_ms";
    private static final int NOTIF_ID = 72;
    private static final String NOTIF_CHANNEL = "torkforge_install";

    private static final Object INSTALL_LOCK = new Object();
    private static boolean installing;
    private static Thread installingThread;
    private static Outcome lastOutcome;
    private static boolean autoAttemptedThisProcess;

    public static boolean isInstalling() {
        synchronized (INSTALL_LOCK) {
            return installing;
        }
    }

    public static String installState(Context context) {
        return prefs(context).getString(KEY_STATE, STATE_NONE);
    }

    /** Last install error message, or null if none recorded. */
    public static String lastInstallError(Context context) {
        String e = prefs(context).getString(KEY_ERROR, null);
        return (e == null || e.isEmpty()) ? null : e;
    }

    /** Forget the recorded state (e.g. after the payload is wiped), so the
     *  first-run download can run again. */
    public static void resetInstallState(Context context) {
        prefs(context).edit()
                .putString(KEY_STATE, STATE_NONE)
                .remove(KEY_ERROR)
                .putLong(KEY_UPDATED, System.currentTimeMillis())
                .apply();
    }

    private static SharedPreferences prefs(Context context) {
        return context.getApplicationContext()
                .getSharedPreferences(StrykerEndpoints.PREFS, Context.MODE_PRIVATE);
    }

    private static void recordState(Context context, String state, String error) {
        prefs(context).edit()
                .putString(KEY_STATE, state)
                .putString(KEY_ERROR, error == null ? "" : error)
                .putLong(KEY_UPDATED, System.currentTimeMillis())
                .apply();
    }

    public static Outcome install(Context context, Progress p) {
        return install(context, p, EngineType.active(new org.aeoncorex.torkforge.utils.Core(context)));
    }

    /**
     * Install (download/extract) the engine artifacts. Single-flight: a
     * second caller while an install is already running waits for it and
     * returns its outcome instead of racing it on the same .part/rootfs
     * files (double-tapping Install, or the first-run download overlapping
     * a manual one, previously corrupted each other's downloads).
     * Progress is also mirrored to a notification, and the final state /
     * error is persisted for {@link #installState} / {@link #lastInstallError}.
     */
    public static Outcome install(Context context, Progress p, EngineType target) {
        Context app = context.getApplicationContext();
        synchronized (INSTALL_LOCK) {
            if (installing) {
                if (installingThread == Thread.currentThread()) {
                    log(p, 3, "Install already running on this thread");
                    return Outcome.FAILED;
                }
                log(p, 1, "Install already in progress — waiting for it");
                while (installing) {
                    try {
                        INSTALL_LOCK.wait();
                    } catch (InterruptedException e) {
                        Thread.currentThread().interrupt();
                        return Outcome.FAILED;
                    }
                }
                return lastOutcome == null ? Outcome.FAILED : lastOutcome;
            }
            installing = true;
            installingThread = Thread.currentThread();
            autoAttemptedThisProcess = true;
        }
        NotifyingProgress np = new NotifyingProgress(app, p);
        recordState(app, STATE_RUNNING, null);
        np.notifyText("Preparing…", -1);
        Outcome outcome;
        try {
            outcome = installInternal(app, np, target);
        } catch (Throwable t) {
            StrykerLog.e(TAG, "install crashed", t);
            np.onLog(3, "Install error: " + t.getMessage());
            outcome = Outcome.FAILED;
        }
        String error = np.lastError;
        if (outcome == Outcome.OK) {
            recordState(app, STATE_DONE, null);
            np.notifyFinal("Debian image installed");
        } else if (outcome == Outcome.OFFLINE) {
            recordState(app, STATE_OFFLINE,
                    error == null ? "No connection during download" : error);
            np.notifyFinal("Install paused: no connection. "
                    + "Reconnect and tap Install on the dashboard to resume.");
        } else {
            recordState(app, STATE_FAILED,
                    error == null ? "Install failed" : error);
            np.notifyFinal("Install failed"
                    + (error == null ? "" : ": " + error)
                    + ". Tap Install on the dashboard to retry.");
        }
        synchronized (INSTALL_LOCK) {
            lastOutcome = outcome;
            installing = false;
            installingThread = null;
            INSTALL_LOCK.notifyAll();
        }
        return outcome;
    }

    /**
     * First-run entry point: if the engine artifacts are missing, start the
     * download on a background thread (progress via {@code p} and the
     * install notification). Returns true if an install is running or was
     * started, false if everything is already installed.
     */
    public static boolean ensureInstalledAsync(Context context, Progress p) {
        Context app = context.getApplicationContext();
        EngineType target = EngineType.active(new org.aeoncorex.torkforge.utils.Core(app));
        if (Engines.active(app, target).isInstalled()) {
            if (p != null) {
                p.onStage(Stage.DONE);
                p.onLog(2, "Engine already installed");
            }
            return false;
        }
        if (isInstalling()) return true;
        new Thread(() -> install(app, p, target), "torkforge-first-run-install").start();
        return true;
    }

    /**
     * Called from {@link Engines#active}: on a fresh install (nothing
     * downloaded yet, or a previous attempt died with the process / lost
     * its connection) kick off the first-run download automatically, at
     * most once per process. A recorded hard failure is NOT auto-retried
     * (it would re-download ~430 MB every launch); the dashboard Install
     * button is the retry path for that.
     */
    static void maybeAutoInstallFirstRun(Context context, EngineType target, boolean installed) {
        if (installed || target == EngineType.CHROOT) return;
        synchronized (INSTALL_LOCK) {
            if (installing || autoAttemptedThisProcess) return;
            autoAttemptedThisProcess = true;
        }
        Context app = context.getApplicationContext();
        String state = installState(app);
        if (!STATE_NONE.equals(state) && !STATE_RUNNING.equals(state)
                && !STATE_OFFLINE.equals(state)) {
            return;
        }
        // STATE_RUNNING here means a previous process died mid-download;
        // VerifiedDownloader resumes from the .part file.
        new Thread(() -> install(app, null, target), "torkforge-first-run-install").start();
    }

    /** Forwards progress to the caller's callback and mirrors it to a
     *  notification, remembering the last error line for the error state. */
    private static final class NotifyingProgress implements Progress {
        private final Context app;
        private final Progress delegate;
        private String lastError;
        private String label = "";
        private int lastPercent = -1;
        private long lastNotifyMs;

        NotifyingProgress(Context app, Progress delegate) {
            this.app = app;
            this.delegate = delegate;
        }

        @Override public void onStage(Stage stage) {
            if (delegate != null) delegate.onStage(stage);
            notifyText(stage.title + "…", -1);
        }

        @Override public void onBytes(String label, long done) {
            if (delegate != null) delegate.onBytes(label, done);
        }

        @Override public void onProgress(String label, long done, long total) {
            if (delegate != null) delegate.onProgress(label, done, total);
            if (total > 0) {
                int percent = (int) Math.min(100, done * 100 / total);
                if (percent != lastPercent || !label.equals(this.label)) {
                    this.label = label;
                    lastPercent = percent;
                    notifyText("Downloading " + label + " — " + percent + "% ("
                            + mb(done) + " / " + mb(total) + ")", percent);
                }
            }
        }

        @Override public void onLog(int level, String message) {
            if (level >= 3 && message != null) lastError = message;
            if (delegate != null) delegate.onLog(level, message);
        }

        void notifyText(String text, int percent) {
            long now = System.currentTimeMillis();
            if (percent < 0 || now - lastNotifyMs >= 1000 || percent >= 100) {
                lastNotifyMs = now;
                QemuInstaller.notify(app, text, percent, true);
            }
        }

        void notifyFinal(String text) {
            QemuInstaller.notify(app, text, -2, false);
        }
    }

    private static void notify(Context app, String text, int percent, boolean ongoing) {
        try {
            NotificationManager nm = (NotificationManager)
                    app.getSystemService(Context.NOTIFICATION_SERVICE);
            if (nm == null) return;
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                nm.createNotificationChannel(new NotificationChannel(
                        NOTIF_CHANNEL, "Engine install",
                        NotificationManager.IMPORTANCE_LOW));
            }
            NotificationCompat.Builder b = new NotificationCompat.Builder(app, NOTIF_CHANNEL)
                    .setSmallIcon(R.drawable.bolt)
                    .setContentTitle("TorkForge engine install")
                    .setContentText(text)
                    .setStyle(new NotificationCompat.BigTextStyle().bigText(text))
                    .setOngoing(ongoing)
                    .setAutoCancel(!ongoing)
                    .setOnlyAlertOnce(true);
            if (percent >= 0) b.setProgress(100, percent, false);
            else if (ongoing) b.setProgress(0, 0, true);
            nm.notify(NOTIF_ID, b.build());
        } catch (Throwable ignored) {
            // Notification permission denied etc. — install continues;
            // state/error are still persisted and logged.
        }
    }

    private static Outcome installInternal(Context context, Progress p, EngineType target) {
        if (!assetsPresent(context)) {
            log(p, 1, "No bundled artifacts — fetching the engine from the release");
            return installFromNetwork(context, p, target);
        }
        return installFromAssets(context, p, target);
    }

    private static Outcome installFromAssets(Context context, Progress p, EngineType target) {
        AssetManager am = context.getAssets();
        File base = RootlessPaths.base(context);
        try {
            stage(p, Stage.PREPARING);
            if (!base.exists() && !base.mkdirs()) {
                log(p, 3, "Cannot create " + base.getAbsolutePath());
                return Outcome.FAILED;
            }

            stage(p, Stage.EXTRACTING_KERNEL);
            copyAsset(am, ASSET_DIR + "/Image", RootlessPaths.kernel(context), p, "kernel");
            copyAsset(am, ASSET_DIR + "/initrd.img", RootlessPaths.initrd(context), p, "initrd");

            stage(p, Stage.DECOMPRESSING_ROOTFS);
            if (RootlessPaths.rootfs(context).isFile()) {
                log(p, 1, "Debian image already present — keeping it");
                stage(p, Stage.FINALIZING);
                ensureMinimumDisk(context, p);
                return verify(context, p, target);
            }
            String rootfsAsset = rootfsAssetName(context);
            if (rootfsAsset == null) {
                log(p, 3, "rootfs asset not found in assets/rootless");
                return Outcome.FAILED;
            }
            if (isCompressed(rootfsAsset)) {
                log(p, 1, "Decompressing " + rootfsAsset + " (this can take a minute)");
                gunzipAsset(am, ASSET_DIR + "/" + rootfsAsset, RootlessPaths.rootfs(context), p);
            } else {
                log(p, 1, "Copying " + rootfsAsset + " (already decompressed by the build)");
                copyAsset(am, ASSET_DIR + "/" + rootfsAsset, RootlessPaths.rootfs(context), p, "rootfs.img");
            }

            stage(p, Stage.FINALIZING);
            ensureMinimumDisk(context, p);
            return verify(context, p, target);
        } catch (Exception e) {
            StrykerLog.e(TAG, "install failed", e);
            log(p, 3, "Install error: " + e.getMessage());
            return Outcome.FAILED;
        }
    }

    private static Outcome verify(Context context, Progress p, EngineType target) {
        GuestEngine engine = Engines.active(context, target);
        if (engine.isInstalled()) {
            stage(p, Stage.DONE);
            log(p, 2, engine.displayName() + " installed");
            return Outcome.OK;
        }
        log(p, 3, "Post-install check failed, missing: "
                + android.text.TextUtils.join(", ", engine.missing()));
        return Outcome.FAILED;
    }

    private static Outcome installFromNetwork(Context context, Progress p, EngineType target) {
        File base = RootlessPaths.base(context);
        try {
            stage(p, Stage.PREPARING);
            if (!base.exists() && !base.mkdirs()) {
                log(p, 3, "Cannot create " + base.getAbsolutePath());
                return Outcome.FAILED;
            }
            QemuDownloader.Bundle b = QemuDownloader.resolve(context);

            boolean needsQemu = target != EngineType.UML;

            if (needsQemu) {
                stage(p, Stage.EXTRACTING_KERNEL);
                String err = fetch(b.kernel, RootlessPaths.kernel(context), "kernel", p);
                if (err == null) err = fetch(b.initrd, RootlessPaths.initrd(context), "initrd", p);
                if (err != null) return classify(context, err);
            } else {
                log(p, 1, "UML engine: the kernel ships in the app, only the disk image is needed");
            }

            stage(p, Stage.DECOMPRESSING_ROOTFS);
            File rootfs = RootlessPaths.rootfs(context);
            if (rootfs.isFile()) {
                log(p, 1, "Debian image already present — keeping it");
                stage(p, Stage.FINALIZING);
                ensureMinimumDisk(context, p);
                return verify(context, p, target);
            }
            boolean compressed = b.rootfs != null && b.rootfs.url != null
                    && (b.rootfs.url.endsWith(".imgz") || b.rootfs.url.endsWith(".gz"));
            if (!compressed) {
                String err = fetch(b.rootfs, rootfs, "rootfs.img", p);
                if (err != null) return classify(context, err);
            } else {
                File archive = new File(base, "rootfs.download");
                String err = fetch(b.rootfs, archive, "rootfs", p);
                if (err != null) return classify(context, err);
                log(p, 1, "Decompressing rootfs (this can take a minute)");
                if (!gunzipFile(archive, rootfs, p)) {
                    archive.delete();
                    return Outcome.FAILED;
                }
                archive.delete();
            }

            stage(p, Stage.FINALIZING);
            ensureMinimumDisk(context, p);
            return verify(context, p, target);
        } catch (Exception e) {
            StrykerLog.e(TAG, "network install failed", e);
            log(p, 3, "Install error: " + e.getMessage());
            return classify(context, e.getMessage());
        }
    }

    private static Outcome classify(Context context, String error) {
        if (!hasInternet(context)) return Outcome.OFFLINE;
        String e = error == null ? "" : error.toLowerCase(java.util.Locale.ROOT);
        if (e.contains("unable to resolve host") || e.contains("no address associated")
                || e.contains("unknownhost") || e.contains("network is unreachable")
                || e.contains("failed to connect") || e.contains("connection reset")
                || e.contains("timeout") || e.contains("timed out")) {
            return Outcome.OFFLINE;
        }
        return Outcome.FAILED;
    }

    private static boolean hasInternet(Context context) {
        try {
            android.net.ConnectivityManager cm = (android.net.ConnectivityManager)
                    context.getSystemService(Context.CONNECTIVITY_SERVICE);
            if (cm == null) return true;
            android.net.Network net = cm.getActiveNetwork();
            android.net.NetworkCapabilities caps =
                    net == null ? null : cm.getNetworkCapabilities(net);
            return caps != null && caps.hasCapability(
                    android.net.NetworkCapabilities.NET_CAPABILITY_INTERNET);
        } catch (Throwable t) {
            return true;
        }
    }

    private static String fetch(org.aeoncorex.torkforge.ota.RemoteManifest.Asset asset, File dest,
                                String label, Progress p) {
        if (asset == null || !asset.isUsable()) {
            String why = "no download URL in the manifest";
            log(p, 3, label + ": " + why);
            return why;
        }
        log(p, 1, "GET " + asset.url);
        if (asset.size > 0) {
            log(p, 1, "Downloading " + label + " (" + mb(asset.size) + ")");
        }
        // Percent lines (every 5%) so the dashboard log shows real progress
        // on the ~430 MB rootfs instead of raw byte counts.
        final int[] lastPercent = {-1};
        final long[] lastLoggedBytes = {0};
        org.aeoncorex.torkforge.ota.VerifiedDownloader.Result r =
                org.aeoncorex.torkforge.ota.VerifiedDownloader.download(
                        asset.url, dest, asset.sha256, asset.size,
                        (done, total) -> {
                            if (p == null) return;
                            p.onProgress(label, done, total);
                            if (total > 0) {
                                int percent = (int) Math.min(100, done * 100 / total);
                                if (percent >= lastPercent[0] + 5 || percent == 100) {
                                    lastPercent[0] = percent;
                                    log(p, 1, label + ": " + mb(done) + " / "
                                            + mb(total) + " (" + percent + "%)");
                                }
                            } else if (done - lastLoggedBytes[0] >= 32L * 1024 * 1024) {
                                lastLoggedBytes[0] = done;
                                log(p, 1, label + ": " + mb(done) + " downloaded");
                            }
                        });
        if (!r.ok) {
            log(p, 3, label + ": " + r.error);
            return r.error == null ? "download failed" : r.error;
        }
        if (asset.sha256 == null || asset.sha256.isEmpty()) {
            log(p, 3, label + " downloaded but the manifest carries no checksum");
        }
        log(p, 2, label + " ready (" + mb(dest.length()) + ")");
        return null;
    }

    private static boolean gunzipFile(File src, File dest, Progress p) {
        File tmp = new File(dest.getAbsolutePath() + ".tmp");
        long total = 0;
        try (GZIPInputStream in = new GZIPInputStream(new java.io.FileInputStream(src), 1 << 16);
             OutputStream out = new FileOutputStream(tmp)) {
            byte[] buf = new byte[1 << 16];
            int read;
            long lastReport = 0;
            while ((read = in.read(buf)) != -1) {
                out.write(buf, 0, read);
                total += read;
                if (total - lastReport > 16 * 1024 * 1024) {
                    lastReport = total;
                    if (p != null) p.onProgress("rootfs.img", total, -1);
                }
            }
            out.flush();
        } catch (IOException e) {
            log(p, 3, "Decompression failed: " + e.getMessage());
            tmp.delete();
            return false;
        }
        if (!tmp.renameTo(dest)) {
            dest.delete();
            if (!tmp.renameTo(dest)) {
                log(p, 3, "rename failed for " + dest);
                return false;
            }
        }
        log(p, 2, "rootfs.img ready (" + mb(total) + ")");
        return true;
    }

    private static void ensureMinimumDisk(Context context, Progress p) {
        try {
            File img = RootlessPaths.rootfs(context);
            if (!img.exists()) return;
            long target = Math.min((long) VmSpecs.MIN_DISK_GB * VmSpecs.GB,
                    VmSpecs.autoDiskTargetBytes(context));
            if (img.length() >= target) return;
            try (java.io.RandomAccessFile raf = new java.io.RandomAccessFile(img, "rw")) {
                raf.setLength(target);
                raf.getFD().sync();
            }
            if (img.length() < target) {
                log(p, 3, "Could not reserve " + (target / VmSpecs.GB) + " GB for the VM disk");
                return;
            }
            org.aeoncorex.torkforge.utils.Core core = new org.aeoncorex.torkforge.utils.Core(context);
            core.putBoolean(VmSpecs.K_RESIZE_PENDING, true);
            log(p, 2, "VM disk starts at " + (target / VmSpecs.GB)
                    + " GB and grows into free storage automatically");
        } catch (Exception e) {
            log(p, 3, "Disk sizing skipped: " + e.getMessage());
        }
    }

    private static void copyAsset(AssetManager am, String assetPath, File dest, Progress p, String label)
            throws IOException {
        File tmp = new File(dest.getAbsolutePath() + ".tmp");
        long total = 0;
        try (InputStream in = am.open(assetPath);
             OutputStream out = new FileOutputStream(tmp)) {
            byte[] buf = new byte[1 << 16];
            int r;
            long lastReport = 0;
            while ((r = in.read(buf)) != -1) {
                out.write(buf, 0, r);
                total += r;
                if (total - lastReport > 4 * 1024 * 1024) {
                    lastReport = total;
                    if (p != null) p.onProgress(label, total, -1);
                }
            }
            out.flush();
        }
        if (!tmp.renameTo(dest)) {
            dest.delete();
            if (!tmp.renameTo(dest)) throw new IOException("rename failed for " + dest);
        }
        if (p != null) p.onProgress(label, total, -1);
        log(p, 2, label + " extracted (" + mb(total) + ")");
    }

    private static void gunzipAsset(AssetManager am, String assetPath, File dest, Progress p)
            throws IOException {
        File tmp = new File(dest.getAbsolutePath() + ".tmp");
        long total = 0;
        try (GZIPInputStream in = new GZIPInputStream(am.open(assetPath), 1 << 16);
             OutputStream out = new FileOutputStream(tmp)) {
            byte[] buf = new byte[1 << 16];
            int r;
            long lastReport = 0;
            while ((r = in.read(buf)) != -1) {
                out.write(buf, 0, r);
                total += r;
                if (total - lastReport > 16 * 1024 * 1024) {
                    lastReport = total;
                    if (p != null) p.onProgress("rootfs.img", total, -1);
                }
            }
            out.flush();
        }
        if (!tmp.renameTo(dest)) {
            dest.delete();
            if (!tmp.renameTo(dest)) throw new IOException("rename failed for " + dest);
        }
        log(p, 2, "rootfs.img ready (" + mb(total) + ")");
    }

    private static String mb(long bytes) {
        return String.format(java.util.Locale.US, "%.1f MB", bytes / 1024.0 / 1024.0);
    }

    private static void stage(Progress p, Stage s) { if (p != null) p.onStage(s); }
    private static void log(Progress p, int level, String msg) { if (p != null) p.onLog(level, msg); }
}
