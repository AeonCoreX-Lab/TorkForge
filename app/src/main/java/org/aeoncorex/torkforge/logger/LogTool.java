package org.aeoncorex.torkforge.logger;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;

public final class LogTool {

    public static final String SHELL = "shell";
    public static final String CORE = "core";

    private LogTool() {}

    private static final Map<String, String> KEYWORDS = new LinkedHashMap<>();
    static {
        KEYWORDS.put("x11vnc", "vnc");
        KEYWORDS.put("vncserver", "vnc");
        KEYWORDS.put("xfce4-session", "vnc");
        KEYWORDS.put("startxfce4", "vnc");
        KEYWORDS.put("xvfb", "vnc");
        KEYWORDS.put("apt-get", "apt");
        KEYWORDS.put("apt-cache", "apt");
        KEYWORDS.put("apt", "apt");
        KEYWORDS.put("dpkg-query", "apt");
        KEYWORDS.put("dpkg", "apt");
        KEYWORDS.put("pip", "apt");
        KEYWORDS.put("cargo", "build");
        KEYWORDS.put("rustc", "build");
        KEYWORDS.put("cmake", "build");
        KEYWORDS.put("ninja", "build");
        KEYWORDS.put("make", "build");
        KEYWORDS.put("gradle", "build");
        KEYWORDS.put("gradlew", "build");
        KEYWORDS.put("godot", "build");
        KEYWORDS.put("torkengine", "build");
        KEYWORDS.put("svc", "android");
        KEYWORDS.put("pm", "android");
        KEYWORDS.put("settings", "android");
        KEYWORDS.put("getprop", "android");
        KEYWORDS.put("setprop", "android");
        KEYWORDS.put("dumpsys", "android");
    }

    private static boolean isCoreBuiltin(String token) {
        switch (token) {
            case "[":
            case "test":
            case "ls":
            case "cat":
            case "echo":
            case "cp":
            case "mv":
            case "rm":
            case "mkdir":
            case "chmod":
            case "chown":
            case "touch":
            case "ln":
            case "id":
            case "ps":
            case "kill":
            case "killall":
            case "pkill":
            case "sleep":
            case "sync":
            case "mount":
            case "umount":
            case "sysctl":
            case "mknod":
            case "sqlite3":
                return true;
            default:
                return false;
        }
    }

    @NonNull
    public static String classify(@Nullable String command) {
        if (command == null) return SHELL;
        String c = command.trim();
        if (c.isEmpty()) return SHELL;

        c = stripPrefix(c, "executing chroot command:");
        c = stripPrefix(c, "executing command:");
        c = stripPrefix(c, "command:");
        c = c.trim();

        String lower = c.toLowerCase(Locale.US);

        for (Map.Entry<String, String> e : KEYWORDS.entrySet()) {
            if (containsToken(lower, e.getKey())) {
                return e.getValue();
            }
        }

        String token = firstMeaningfulToken(c);
        if (token == null || token.isEmpty()) return SHELL;
        if (isCoreBuiltin(token)) return CORE;
        return token;
    }

    private static String stripPrefix(String c, String lowerPrefix) {
        if (c.length() >= lowerPrefix.length()
                && c.substring(0, lowerPrefix.length()).toLowerCase(Locale.US).equals(lowerPrefix)) {
            return c.substring(lowerPrefix.length());
        }
        return c;
    }

    private static boolean containsToken(String haystack, String word) {
        int from = 0;
        while (true) {
            int idx = haystack.indexOf(word, from);
            if (idx < 0) return false;
            boolean leftOk = idx == 0 || !isWordChar(haystack.charAt(idx - 1));
            int end = idx + word.length();
            boolean rightOk = end >= haystack.length() || !isWordChar(haystack.charAt(end));
            if (leftOk && rightOk) return true;
            from = idx + 1;
        }
    }

    private static boolean isWordChar(char ch) {
        return Character.isLetterOrDigit(ch) || ch == '_' || ch == '-';
    }

    private static String firstMeaningfulToken(String c) {
        String[] parts = c.split("\\s+");
        for (String raw : parts) {
            if (raw.isEmpty()) continue;
            if (raw.indexOf('=') > 0 && !raw.startsWith("-")) continue;
            if (raw.startsWith("-")) continue;
            String base = basename(raw);
            String low = base.toLowerCase(Locale.US);
            switch (low) {
                case "su":
                case "sudo":
                case "sh":
                case "bash":
                case "busybox":
                case "chroot":
                case "env":
                case "chroot_exec":
                case "bash_exec":
                case "stryker-ch":
                    continue;
                default:
                    return low;
            }
        }
        return null;
    }

    private static String basename(String path) {
        int slash = path.lastIndexOf('/');
        String base = slash >= 0 ? path.substring(slash + 1) : path;
        base = base.replaceAll("^['\"(]+", "").replaceAll("['\")]+$", "");
        return base;
    }
}
