package org.aeoncorex.torkforge.utils;

import static android.Manifest.permission.WRITE_EXTERNAL_STORAGE;
import static android.content.Context.VIBRATOR_SERVICE;
import static android.os.Build.VERSION.SDK_INT;
import static android.os.Environment.getExternalStorageDirectory;

import android.annotation.SuppressLint;
import android.app.Activity;

import android.content.ActivityNotFoundException;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.ApplicationInfo;
import android.content.pm.PackageInfo;
import android.content.pm.PackageManager;




import android.net.Uri;

import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.os.VibrationEffect;
import android.os.Vibrator;
import android.preference.PreferenceManager;
import android.text.TextUtils;
import android.text.format.Formatter;
import android.view.View;


import android.widget.Toast;

import androidx.annotation.NonNull;

import androidx.core.app.ActivityCompat;
import androidx.core.content.FileProvider;
import androidx.security.crypto.EncryptedSharedPreferences;
import androidx.security.crypto.MasterKeys;




import org.aeoncorex.torkforge.BuildConfig;
import org.aeoncorex.torkforge.engine.Apt;
import org.aeoncorex.torkforge.engine.EngineType;
import org.aeoncorex.torkforge.engine.RootlessEngine;
import org.aeoncorex.torkforge.logger.LogTool;
import org.aeoncorex.torkforge.logger.Logger;





import java.io.BufferedReader;
import java.io.File;
import java.io.FileNotFoundException;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.io.OutputStreamWriter;
import java.net.HttpURLConnection;
import java.net.URI;
import java.security.GeneralSecurityException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.Locale;
import java.util.Objects;
import java.util.UUID;
import com.stryker.terminal.bridge.StrykerLog;


public class Core {

    public final static String EXECUTE = "/data/data/org.aeoncorex.torkforge/files/chroot_exec ";
    public final static String BUSYBOX = "/data/data/org.aeoncorex.torkforge/files/busybox ";
    public final static String SHELL = "bash";
    public final static String CHROOT_ROOT = "/data/local/stryker/release";

    public final static String CHROOT_MARKER_VERSION = "6.5";
    public final static String CHROOT_MARKER = CHROOT_ROOT + "/" + CHROOT_MARKER_VERSION;
    private final static String[] LEGACY_CHROOT_MARKERS = {"6.0", "4.0"};
    public final static String HIDDEN_MAC = "XX:XX:XX:XX:XX:XX";
    public final String versionName = BuildConfig.VERSION_NAME;
    public final int versionInt = BuildConfig.VERSION_CODE;
    private final SharedPreferences preferences;
    public Context context;
    public Process process;
    public Logger logger;

    private org.aeoncorex.torkforge.engine.EngineType engineOverride;

    public Core overrideEngine(org.aeoncorex.torkforge.engine.EngineType type) {
        this.engineOverride = type;
        return this;
    }

    public org.aeoncorex.torkforge.engine.EngineType engineOverride() {
        return engineOverride;
    }

    public Core(Context context) {

        SharedPreferences preferences1;
        this.context = context;
        try {
            String masterKeyAlias = MasterKeys.getOrCreate(MasterKeys.AES256_GCM_SPEC);
                    preferences1 =  EncryptedSharedPreferences.create(
                    "touchMeAndGetPhoneReset",
                    masterKeyAlias,
                    context,
                    EncryptedSharedPreferences.PrefKeyEncryptionScheme.AES256_SIV,
                    EncryptedSharedPreferences.PrefValueEncryptionScheme.AES256_GCM
            );
        } catch (GeneralSecurityException | IOException e) {
            e.printStackTrace();
            try {
                String masterKeyAlias = MasterKeys.getOrCreate(MasterKeys.AES256_GCM_SPEC);
                    preferences1 =  EncryptedSharedPreferences.create(
                    "touchMeAndGetPhoneReset",
                    masterKeyAlias,
                    context,
                    EncryptedSharedPreferences.PrefKeyEncryptionScheme.AES256_SIV,
                    EncryptedSharedPreferences.PrefValueEncryptionScheme.AES256_GCM
            ); } catch (GeneralSecurityException | IOException ex) {
            ex.printStackTrace();
            preferences1 = PreferenceManager.getDefaultSharedPreferences(context);
        }}
        preferences = preferences1;
        logger = new Logger();
    }

    public Context getContext() {
        return context;
    }





    public void copyToClipBoard(String s){
        ClipboardManager clipboard = (ClipboardManager) context.getSystemService(Context.CLIPBOARD_SERVICE);
        ClipData clip = ClipData.newPlainText("Stryker", s);
        clipboard.setPrimaryClip(clip);
    }


    public int getInt(String key) {
        return preferences.getInt(key, 0);
    }

    public int getInt(String key, int defaultValue) {
        return preferences.getInt(key, defaultValue);
    }


    public String getString(String key) {
        return preferences.getString(key, "");
    }
    public ArrayList<String> getListString(String key) {
        try {
            return new ArrayList<>(Arrays.asList(TextUtils.split(preferences.getString(key, ""), "‚‗‚")));
        } catch (RuntimeException e) {
            logger.writeLine("Unreadable stored value '" + key + "': " + e, 3, LogTool.CORE);
            return new ArrayList<>();
        }
    }


    public boolean getBoolean(String key) {
        if (preferences != null){
            return preferences.getBoolean(key, false);}else{
            return false;
        }
    }

    public void putInt(String key, int value) {
        isNull(key);
        preferences.edit().putInt(key, value).apply();
    }


    public void putString(String key, String value) {
        isNull(key);
        preferences.edit().putString(key, value).apply();
    }

    public void putListString(String key, ArrayList<String> stringList) {
        isNull(key);
        String[] myStringList = stringList.toArray(new String[stringList.size()]);
        preferences.edit().putString(key, TextUtils.join("‚‗‚", myStringList)).apply();
    }

    public void putBoolean(String key, boolean value) {
        isNull(key);
        preferences.edit().putBoolean(key, value).apply();
    }

    public void remove(String key) {
        preferences.edit().remove(key).apply();
    }

    public boolean contains(String key) {
        return preferences != null && preferences.contains(key);
    }

    public void clear() {
        preferences.edit().clear().apply();
    }

    private void isNull(String key) {
        if (key == null) {
            throw new NullPointerException();
        }
    }


    public Logger getLogger() {
        return logger;
    }

    public void toaster(String msg) {
        Toast toast = Toast.makeText(context,
                msg, Toast.LENGTH_SHORT);
        toast.show();
    }
    public void toaster(Activity activity,String msg) {
        activity.runOnUiThread(new Runnable() {
            @Override
            public void run() {
                Toast toast = Toast.makeText(activity,
                        msg, Toast.LENGTH_SHORT);
                toast.show();
            }
        });

    }





    public void vibrate(int mil) {
        if (SDK_INT >= 26) {
            ((Vibrator) context.getSystemService(VIBRATOR_SERVICE)).vibrate(VibrationEffect.createOneShot(mil, VibrationEffect.DEFAULT_AMPLITUDE));
        } else {
            ((Vibrator) context.getSystemService(VIBRATOR_SERVICE)).vibrate(mil);
        }
    }

    public String guestShare() {
        if (isRootless()) return guest().guestSharePath();
        return "/sdcard/TorkForge";
    }

    public String hostPath(String path) {
        if (path == null || path.isEmpty()) return null;
        String mapped = null;
        String guestRoot = null;
        for (String candidate : new String[]{"/sdcard/TorkForge", "/host"}) {
            if (path.equals(candidate) || path.startsWith(candidate + "/")) {
                guestRoot = candidate;
                break;
            }
        }
        if (guestRoot != null) {
            mapped = getShareRoot() + path.substring(guestRoot.length());
        } else {
            String legacyRoot = getStorage() + "TorkForge";
            if (path.startsWith(legacyRoot)) {
                mapped = getShareRoot() + path.substring(legacyRoot.length());
            } else if (path.startsWith(getStorage())) {
                mapped = path;
            }
        }
        return reachableByApp(mapped) ? mapped : null;
    }

    public ArrayList<String> getListFiles(String parentDir) {
        String host = hostPath(parentDir);
        if (host != null) {
            ArrayList<String> names = new ArrayList<>();
            File[] fs = new File(host).listFiles();
            if (fs != null) for (File f : fs) names.add(f.getName());
            return names;
        }
        return customCommand("ls "+parentDir);
    }





    public static boolean isArm64() {
        if (Build.SUPPORTED_ABIS == null) return false;
        for (String abi : Build.SUPPORTED_ABIS) {
            if ("arm64-v8a".equals(abi)) return true;
        }
        return false;
    }
    public void scale(View v, Float x){
        v.animate().scaleY(x);
        v.animate().scaleX(x);
    }


    public String getStorage() {
        return getExternalStorageDirectory().getAbsolutePath() + "/";
    }

    public String getShareRoot() {
        if (isRootless()) {
            File d = guest().shareDir();
            if (d != null) return d.getAbsolutePath();
            File ext = context.getExternalFilesDir(null);
            if (ext != null) return new File(ext, "TorkForge").getAbsolutePath();
        }
        return getStorage() + "TorkForge";
    }

    public boolean hasAllFilesAccess() {
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                return android.os.Environment.isExternalStorageManager();
            }
            return context.checkSelfPermission(WRITE_EXTERNAL_STORAGE)
                    == PackageManager.PERMISSION_GRANTED;
        } catch (Throwable t) {
            return false;
        }
    }

    private boolean reachableByApp(String path) {
        if (path == null) return false;
        if (!path.startsWith(getStorage())) return true;
        if (hasAllFilesAccess()) return true;
        File ext = context.getExternalFilesDir(null);
        return ext != null && path.startsWith(ext.getAbsolutePath());
    }












    public String chrootPath(String guestPath){
        if (guestPath == null || guestPath.isEmpty()) return CHROOT_ROOT;
        return CHROOT_ROOT + (guestPath.startsWith("/") ? guestPath : "/" + guestPath);
    }



    public void guestRemove(String spaceSeparatedPaths){
        if (spaceSeparatedPaths == null || spaceSeparatedPaths.trim().isEmpty()) return;
        if (isRootless()) {
            customChrootCommand("rm -rf " + spaceSeparatedPaths, true);
            return;
        }
        StringBuilder cmd = new StringBuilder("rm -rf");
        for (String p : spaceSeparatedPaths.trim().split("\\s+")) {
            if (!p.isEmpty()) cmd.append(' ').append(Apt.shellQuote(chrootPath(p)));
        }
        customCommand(cmd.toString(), true);
    }

    public boolean guestFileExists(String... guestPaths){
        if (guestPaths == null || guestPaths.length == 0) return false;
        StringBuilder test = new StringBuilder();
        for (String p : guestPaths) {
            if (p == null || p.isEmpty()) continue;
            if (test.length() > 0) test.append(" || ");
            test.append("[ -e ").append(Apt.shellQuote(isRootless() ? p : chrootPath(p))).append(" ]");
        }
        if (test.length() == 0) return false;
        String cmd = "{ " + test + "; } && echo " + Apt.INSTALLED_MARK
                + " || echo " + Apt.MISSING_MARK;
        return marked(isRootless() ? customChrootCommand(cmd, true) : customCommand(cmd, true));
    }

    public boolean hasBinary(String bin){
        return marked(customChrootCommand(Apt.hasBinary(bin), true));
    }

    public boolean hasPackage(String pkg){
        return marked(customChrootCommand(Apt.isInstalled(pkg), true));
    }

    private static boolean marked(ArrayList<String> out){
        if (out == null) return false;
        for (String l : out) {
            if (l != null && l.trim().equals(Apt.INSTALLED_MARK)) return true;
        }
        return false;
    }
    public boolean unzip(String zipFile, String targetDirectory)  {
        customCommand(BUSYBOX+"unzip -o "+zipFile+" -d "+targetDirectory);
        return checkFolder(targetDirectory);

    }
    public boolean hasLegacyChroot(){
        if (isRootless()) return false;
        if (checkFile(CHROOT_MARKER)) return false;
        for (String m : LEGACY_CHROOT_MARKERS) {
            if (checkFile(CHROOT_ROOT + "/" + m)) return true;
        }
        return false;
    }

    public ArrayList<String> mountsUnder(String path) {
        ArrayList<String> mounts = new ArrayList<>();
        if (path == null || path.isEmpty()) return mounts;
        String root = path.endsWith("/") ? path.substring(0, path.length() - 1) : path;
        for (String s : customCommand("cat /proc/mounts", true)) {
            if (s == null) continue;
            String[] parts = s.trim().split("\\s+");
            if (parts.length < 2) continue;
            String target = parts[1].replace("\\040", " ");
            if (target.equals(root) || target.startsWith(root + "/")) mounts.add(target);
        }
        return mounts;
    }

    private boolean mountTableReadable() {
        for (String s : customCommand("cat /proc/mounts", true)) {
            if (s != null && s.contains(" / ")) return true;
        }
        return false;
    }

    public boolean safeDeleteTree(String path) {
        if (path == null || path.trim().isEmpty() || path.trim().equals("/")) {
            logger.writeLine("Refusing to delete an empty or root path", 3);
            return false;
        }
        if (!mountTableReadable()) {
            logger.writeLine("Could not read /proc/mounts — refusing to delete " + path, 3);
            return false;
        }
        ArrayList<String> live = mountsUnder(path);
        if (!live.isEmpty()) {
            StringBuilder sb = new StringBuilder();
            for (String m : live) {
                if (sb.length() > 0) sb.append(", ");
                sb.append(m);
            }
            logger.writeLine("Refusing to delete " + path + " — still mounted: " + sb, 3);
            return false;
        }
        customCommand("rm -rf " + path);
        return true;
    }


    public Boolean isMounted(){
        return isChrootMounted(CHROOT_ROOT);
    }
    private boolean isChrootMounted(String root){
        boolean proc = false, sys = false, dev = false, sdcard = false;
        for (String s : customCommand("cat /proc/mounts", true)) {
            if (s == null) continue;
            if (s.contains(" " + root + "/proc ")) proc = true;
            if (s.contains(" " + root + "/sys ")) sys = true;
            if (s.contains(" " + root + "/dev ")) dev = true;
            if (s.contains(" " + root + "/sdcard/Stryker ")) sdcard = true;
        }
        return proc && sys && dev && sdcard;
    }
    public boolean ping(String ip, int port,int timeout) {
        try {
            URI uri;
            if(port !=443){uri = URI.create("http://" + ip + ":" + port + "/");}else{uri = URI.create("https://" + ip + "/"); }
            HttpURLConnection connection = (HttpURLConnection) uri.toURL().openConnection();
            connection.setRequestMethod("GET");
            connection.setConnectTimeout(timeout);
            final Handler handler = new Handler(Looper.getMainLooper());
            handler.postDelayed(connection::disconnect, timeout + 4000);
            return connection.getResponseCode() >= 200 && !(connection.getResponseCode() == 404) && !(connection.getResponseCode() == 403);
        } catch (Exception e) {
            return false;
        }
    }

    public boolean ping(String ip, int timeout) {
        try {
            URI uri;
            uri = URI.create("https://" + ip + "/");
            HttpURLConnection connection = (HttpURLConnection) uri.toURL().openConnection();
            connection.setRequestMethod("GET");
            connection.setConnectTimeout(timeout);
            final Handler handler = new Handler(Looper.getMainLooper());
            handler.postDelayed(connection::disconnect, timeout + 4000);
            return connection.getResponseCode() >= 200 && !(connection.getResponseCode() == 404) && !(connection.getResponseCode() == 403);
        } catch (Exception e) {
            return false;
        }
    }



    public boolean isInstalledOnSdCard() {
        PackageManager pm = context.getPackageManager();
        try {
            PackageInfo pi = pm.getPackageInfo(context.getPackageName(), 0);
            ApplicationInfo ai = pi.applicationInfo;
            return (ai.flags & ApplicationInfo.FLAG_EXTERNAL_STORAGE) == ApplicationInfo.FLAG_EXTERNAL_STORAGE;
        } catch (PackageManager.NameNotFoundException ignored) {
        }

        return false;
    }


    public void reCreateProcess(){
        try {
            if (process != null) {
                process.getOutputStream().write("exit\nexit\n".getBytes());
                process.getOutputStream().flush();
                process.destroy();}
            process = Runtime.getRuntime().exec("su");
        } catch (IOException e) {
            e.printStackTrace();
        }
    }

    private volatile boolean suSpawnFailed = false;

    public boolean suSpawnFailed() { return suSpawnFailed; }

    public Process generateSuProcess(){
        try {
            Process process = Runtime.getRuntime().exec("su");
            suSpawnFailed = false;
            return process;
        } catch (IOException e) {
            suSpawnFailed = true;
            logger.writeLine("su is not available on this device", 3);
            try {
                return Runtime.getRuntime().exec(new String[]{"/system/bin/sh", "-c", "exit 1"});
            } catch (IOException ex) {
                return null;
            }
        }
    }


    public enum Presence { YES, NO, UNKNOWN }

    private static final String PROBE_MARK = "__STRYKER_PROBE__";
    private static final int PROBE_ATTEMPTS = 3;
    private static final long PROBE_RETRY_MS = 1200;

    private Presence probe(String test, String path) {
        logger.writeLine("Checking " + ("-d".equals(test) ? "folder " : "file ") + path, 1);
        if (isRootless()) {
            File f = new File(path);
            boolean there = "-d".equals(test) ? f.isDirectory() : f.isFile();
            return there ? Presence.YES : Presence.NO;
        }
        String cmd = "printf '" + PROBE_MARK + "%s\\n' \"$([ " + test + " " + path
                + " ] && echo 1 || echo 0)\"";
        for (int attempt = 0; attempt < PROBE_ATTEMPTS; attempt++) {
            for (String line : customCommand(cmd, true)) {
                if (line == null) continue;
                int at = line.indexOf(PROBE_MARK);
                if (at < 0) continue;
                String value = line.substring(at + PROBE_MARK.length()).trim();
                if (value.startsWith("1")) return Presence.YES;
                if (value.startsWith("0")) return Presence.NO;
            }
            if (attempt + 1 < PROBE_ATTEMPTS) {
                try {
                    Thread.sleep(PROBE_RETRY_MS);
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                    break;
                }
            }
        }
        logger.writeLine("No answer from su about " + path + " — treating it as unknown", 3);
        return Presence.UNKNOWN;
    }

    public Presence probeFile(String path)   { return probe("-f", path); }

    public Presence probeFolder(String path) { return probe("-d", path); }

    public boolean checkFile(String path){
        return probeFile(path) == Presence.YES;
    }

    public boolean checkFolder(String path){
        return probeFolder(path) == Presence.YES;
    }

    public boolean checkRoot(){
        return contains(customCommand("id"),"uid=0");
    }


    private static final String RC_MARK = "__STRYKER_RC__";
    private static final long IDLE_LIMIT_MS = 10 * 60 * 1000L;

    private ArrayList<String> pumpProcess(Process process, String script, boolean log, String tool,
                                          boolean answerNoOnPrompt) {
        return pumpProcess(process, script, log, tool, answerNoOnPrompt, IDLE_LIMIT_MS);
    }

    private ArrayList<String> pumpProcess(Process process, String script, boolean log, String tool,
                                          boolean answerNoOnPrompt, long idleLimitMs) {
        ArrayList<String> result = new ArrayList<>();
        if (process == null) return result;
        final ArrayList<String> errors = new ArrayList<>();
        Thread errReader = new Thread(() -> {
            try (BufferedReader br = new BufferedReader(
                    new InputStreamReader(process.getErrorStream()))) {
                String l;
                while ((l = br.readLine()) != null) {
                    synchronized (errors) { errors.add(l); }
                    if (log) logger.writeLine(l, 3, tool);
                }
            } catch (IOException ignored) {
            }
        }, "stryker-su-stderr");
        errReader.setDaemon(true);
        errReader.start();
        final long[] lastActivity = {android.os.SystemClock.elapsedRealtime()};
        final boolean[] finished = {false};
        final boolean[] timedOut = {false};
        Thread watchdog = new Thread(() -> {
            while (!finished[0]) {
                try { Thread.sleep(5000); } catch (InterruptedException e) { return; }
                if (finished[0]) return;
                if (android.os.SystemClock.elapsedRealtime() - lastActivity[0] > idleLimitMs) {
                    timedOut[0] = true;
                    process.destroy();
                    return;
                }
            }
        }, "stryker-su-watchdog");
        watchdog.setDaemon(true);
        if (idleLimitMs > 0) watchdog.start();
        boolean sawMark = false;
        try {
            OutputStream stdin = process.getOutputStream();
            stdin.write(script.getBytes());
            stdin.flush();
            if (!answerNoOnPrompt) stdin.close();
            BufferedReader br = new BufferedReader(new InputStreamReader(process.getInputStream()));
            String line;
            boolean pendingBlank = false;
            while ((line = br.readLine()) != null) {
                if (line.startsWith(RC_MARK)) {
                    sawMark = true;
                    break;
                }
                lastActivity[0] = android.os.SystemClock.elapsedRealtime();
                if (line.isEmpty()) {
                    pendingBlank = true;
                    continue;
                }
                if (pendingBlank) {
                    pendingBlank = false;
                    result.add("");
                    if (log) logger.writeLine("", 2, tool);
                }
                result.add(line);
                if (log) logger.writeLine(line, 2, tool);
                if (answerNoOnPrompt && line.contains("no interfaces assigned")) {
                    if (log) logger.writeLine("No interfaces assigned. Answering no", 3, tool);
                    stdin.write("n\n".getBytes());
                    stdin.flush();
                }
            }
            if (answerNoOnPrompt) {
                try { stdin.close(); } catch (IOException ignored) {}
            }
            if (!sawMark) process.waitFor();
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        } catch (IOException ignored) {
        } finally {
            finished[0] = true;
            watchdog.interrupt();
            try { errReader.join(sawMark ? 300 : 2000); } catch (InterruptedException ignored) {}
            process.destroy();
        }
        if (timedOut[0]) {
            String msg = "command produced no output for " + (IDLE_LIMIT_MS / 60000)
                    + " min and was killed";
            result.add("[E] " + msg);
            logger.writeLine(msg, 3, tool);
        }
        synchronized (errors) { result.addAll(errors); }
        return result;
    }

    private static String terminated(String command) {
        return command + "\nprintf '\\n" + RC_MARK + "%s\\n' \"$?\"\n";
    }

    public String executeCommand(String command){
        String tool = LogTool.classify(command);
        logger.writeLine("Executing command: " + command,1, tool);
        ArrayList<String> lines = pumpProcess(generateSuProcess(),
                terminated(command) + "exit\nexit\n", true, tool, false);
        StringBuilder result = new StringBuilder();
        for (String l : lines) result.append(l).append('\n');
        if (result.length() > 0) result.setLength(result.length() - 1);
        return result.toString();
    }
    public ArrayList<String> customCommand(String command){
        String tool = LogTool.classify(command);
        logger.writeLine("Executing command: " + command,1, tool);
        return pumpProcess(generateSuProcess(), terminated(command) + "exit\nexit\n", true, tool, false);
    }
    public ArrayList<String> customCommand(String command,boolean nolog){
        return pumpProcess(generateSuProcess(), terminated(command) + "exit\n", false, null, false);
    }

    public ArrayList<String> customCommand(String command, long idleLimitMs){
        String tool = LogTool.classify(command);
        logger.writeLine("Executing command: " + command, 1, tool);
        return pumpProcess(generateSuProcess(), terminated(command) + "exit\nexit\n",
                true, tool, false, idleLimitMs);
    }
    public void threadCommand(String cmd){new Thread(() -> customCommand(cmd)).start();}

    public void threadChrootCommand(String cmd){new Thread(() -> customChrootCommand(cmd)).start();}


    public ArrayList<String> customMegaCommand(String command){
        Process process;
        try {
            process = Runtime.getRuntime().exec("su -mm");
        } catch (IOException e) {
            e.printStackTrace();
            return new ArrayList<>();
        }
        String tool = LogTool.classify(command);
        logger.writeLine("Executing command: " + command,1, tool);
        return pumpProcess(process, terminated(command), true, tool, false);
    }
    public boolean isRootless() {
        return EngineType.isRootless(this);
    }

    public RootlessEngine rootless() {
        return RootlessEngine.get(context);
    }

    public org.aeoncorex.torkforge.engine.GuestEngine guest() {
        return org.aeoncorex.torkforge.engine.Engines.active(this);
    }

    public ArrayList<String> customChrootCommand(String command)  {
        if (isRootless()) {
            String tool = LogTool.classify(command);
            logger.writeLine("Executing rootless command: " + command, 1, tool);
            ArrayList<String> out = guest().exec(command);
            for (String l : out) logger.writeLine(l, 2, tool);
            return out;
        }
        String tool = LogTool.classify(command);
        logger.writeLine("Executing chroot command: " + command,1, tool);
        return pumpProcess(generateSuProcess(),
                EXECUTE + "'" + SHELL + "'\n" + terminated(command) + "exit\n", true, tool, true);
    }

    public ArrayList<String> customChrootCommand(String command, boolean nolog)  {
        if (isRootless()) {
            return guest().exec(command);
        }
        return pumpProcess(generateSuProcess(),
                EXECUTE + "'" + SHELL + "'\n" + terminated(command) + "exit\n", false, null, false);
    }


    @Deprecated
    public boolean guestHasBinary(String bin) {
        return hasBinary(bin);
    }

    public static final String BUSYBOX_ASSET = "busybox64";

    public static File busyboxFile(Context ctx) {
        return new File(ctx.getFilesDir(), "busybox");
    }

    public static boolean extractBusybox(Context ctx) {
        return extractBusybox(ctx, false);
    }

    public static boolean extractBusybox(Context ctx, boolean force) {
        File out = busyboxFile(ctx);
        if (!force && out.length() > 0 && out.canExecute()) return true;
        File tmp = new File(out.getParentFile(), "busybox.part");
        try (InputStream in = ctx.getAssets().open(BUSYBOX_ASSET);
             OutputStream os = new FileOutputStream(tmp)) {
            byte[] buf = new byte[8192];
            int r;
            while ((r = in.read(buf)) != -1) os.write(buf, 0, r);
            os.flush();
        } catch (IOException e) {
            StrykerLog.e("Core", "Failed to extract " + BUSYBOX_ASSET, e);
            tmp.delete();
            return out.length() > 0 && out.canExecute();
        }
        if (tmp.length() <= 0) {
            tmp.delete();
            return false;
        }
        try { tmp.setExecutable(true, false); } catch (Exception ignored) {}
        out.delete();
        if (!tmp.renameTo(out)) {
            tmp.delete();
            return false;
        }
        try { out.setExecutable(true, false); } catch (Exception ignored) {}
        return true;
    }

    public boolean busyboxUsable() {
        for (String l : customCommand(BUSYBOX + "true >/dev/null 2>&1; echo BBEXIT=$?", true)) {
            if (l != null && l.contains("BBEXIT=0")) return true;
        }
        return false;
    }

    public String tarCommand() {
        if (busyboxUsable()) return BUSYBOX + "tar";
        extractBusybox(context, true);
        if (busyboxUsable()) return BUSYBOX + "tar";
        for (String l : customCommand("command -v tar 2>/dev/null", true)) {
            if (l != null && l.trim().startsWith("/")) return l.trim();
        }
        return null;
    }

    public String tarFailureReason() {
        if (suSpawnFailed() || !checkRoot()) {
            return "no root access — su did not return a root shell";
        }
        return "no usable tar — busybox could not run and the system provides none";
    }

    public void moveFile(@NonNull String source, @NonNull String destination){
        if (isRootless()) {
            try {
                File src = new File(source);
                File dst = new File(destination);
                if (dst.getParentFile() != null) dst.getParentFile().mkdirs();
                if (!src.renameTo(dst)) {
                    try (InputStream in = new java.io.FileInputStream(src);
                         OutputStream out = new FileOutputStream(dst)) {
                        byte[] buf = new byte[8192]; int r;
                        while ((r = in.read(buf)) != -1) out.write(buf, 0, r);
                    }
                    src.delete();
                }
            } catch (Exception e) {
                logger.writeLine("Rootless move failed: " + e.getMessage(), 3);
            }
            return;
        }
        customCommand("mv " + source + " " + destination);
    }
    public void copyFile(@NonNull String source, @NonNull String destination){
        customCommand("cp -R " + source + " " + destination);

    }
    public void deleteFile(@NonNull String file){
        if (isRootless()) {
            deleteRecursively(new File(file));
            return;
        }
        customCommand("rm -rf " + file);
    }

    private static void deleteRecursively(File target) {
        if (target == null || !target.exists()) return;
        File[] children = target.listFiles();
        if (children != null) {
            for (File c : children) deleteRecursively(c);
        }
        target.delete();
    }

    public void createFolder(@NonNull String folder){
        if (isRootless()) {
            new File(folder).mkdirs();
            return;
        }
        customCommand("mkdir " + folder);

    }
    public void chmodFolder(@NonNull String folder){
        if (isRootless()) return;
        customCommand("chmod 777 -R " + folder);

    }
    public boolean checkInet(){
        logger.writeLine("Checking internet connection...",1);
        return customCommand("ping -c 1 8.8.8.8 ; echo $?").contains("0");
    }





    public static String toTitleCase(String givenString) {
        if (givenString == null) return "";
        StringBuilder sb = new StringBuilder();
        for (String word : givenString.toLowerCase(Locale.ROOT).split(" ")) {
            if (word.isEmpty()) continue;
            if (sb.length() > 0) sb.append(' ');
            sb.append(Character.toUpperCase(word.charAt(0))).append(word.substring(1));
        }
        return sb.toString();
    }
    public static boolean isNumeric(String string) {


        if(string == null || string.equals("")) {
            return false;
        }else{
            try {
                Integer.parseInt(string);
                return true;
            } catch (NumberFormatException e) {
                return false;

            }}
    }






    public static boolean contains(ArrayList<String> list, String item){
        for (String s : list){if (s.contains(item)){return true;}}
        return false;
    }

    public static String generateString() {return UUID.randomUUID().toString().replace("-", "");}



    public void requestAllFilesAccess(Activity activity) {
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                if (!hasAllFilesAccess()) {
                    Intent i = new Intent(
                            android.provider.Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION,
                            Uri.parse("package:" + context.getPackageName()));
                    i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                    activity.startActivity(i);
                }
            } else if (activity != null) {
                ActivityCompat.requestPermissions(activity,
                        new String[]{WRITE_EXTERNAL_STORAGE}, 1);
            }
        } catch (Exception ignored) {
        }
    }
    public void openlink(String url) {
        Intent browserIntent = new Intent(Intent.ACTION_VIEW, Uri.parse(url));
        context.startActivity(browserIntent);
    }
    public int getRandomNumber(int min, int max) {
        return (int) ((Math.random() * (max - min)) + min);
    }
    public String getDeviceId(){
        if (getString("device_id").length() >1){
            return getString("device_id");
        }else{
            String id = Build.HARDWARE+Build.MODEL+getRandomNumber(100,9999);
            id = id.replace(" ","");
            putString("device_id",id);
            return id;
        }
    }














}
