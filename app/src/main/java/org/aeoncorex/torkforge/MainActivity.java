package org.aeoncorex.torkforge;

import android.Manifest;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.graphics.Color;
import android.graphics.Typeface;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.text.TextUtils;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import androidx.appcompat.app.AppCompatActivity;
import androidx.core.app.ActivityCompat;
import androidx.core.content.ContextCompat;

import org.aeoncorex.torkforge.engine.Apt;
import org.aeoncorex.torkforge.engine.EngineStatus;
import org.aeoncorex.torkforge.engine.EngineType;
import org.aeoncorex.torkforge.engine.Engines;
import org.aeoncorex.torkforge.engine.GuestEngine;
import org.aeoncorex.torkforge.engine.GuestExec;
import org.aeoncorex.torkforge.engine.QemuInstaller;
import org.aeoncorex.torkforge.engine.RootlessService;
import org.aeoncorex.torkforge.logger.LogStore;
import org.aeoncorex.torkforge.utils.Core;
import org.aeoncorex.torkforge.utils.Utils;

import java.util.ArrayList;
import java.util.List;

/**
 * TorkForge home screen: a minimal build-environment front end over the
 * Linux guest engine (QEMU VM or UML) inherited from StrykerOSS.
 *
 * Build actions run inside the guest through {@link GuestExec}; the
 * terminal is the bundled NeoTerm activity. No pentest tooling is exposed.
 */
public class MainActivity extends AppCompatActivity {

    private static final int NAVY = 0xFF0B1D3A;
    private static final int ORANGE = 0xFFFF7A1A;

    private final Handler ui = new Handler(Looper.getMainLooper());
    private Core core;
    private TextView statusView;
    private TextView logView;
    private EditText buildScriptView;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        core = new Core(this);
        if (!EngineType.isChosen(core)) {
            EngineType.persist(core, EngineType.ROOTLESS);
        }
        new Thread(() -> Core.extractBusybox(getApplicationContext()),
                "torkforge-busybox").start();
        try {
            LogStore.from(getApplicationContext());
        } catch (Throwable ignored) {
        }
        if (Build.VERSION.SDK_INT >= 33
                && ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS)
                        != PackageManager.PERMISSION_GRANTED) {
            ActivityCompat.requestPermissions(this,
                    new String[]{Manifest.permission.POST_NOTIFICATIONS}, 2);
        }
        setContentView(buildUi());
        Utils.applySystemBarInsets(this);
        refreshStatus();
    }

    @Override
    protected void onResume() {
        super.onResume();
        refreshStatus();
    }

    private ScrollView buildUi() {
        int pad = (int) Utils.convertDpToPixel(20, this);
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(pad, pad, pad, pad);
        root.setBackgroundColor(NAVY);

        TextView title = text("TorkForge", 30, Color.WHITE, true);
        root.addView(title);
        root.addView(text("Linux build environment for TorkEngine export games",
                15, 0xFFB8C6DB, false));

        statusView = text("Engine: …", 16, Color.WHITE, false);
        statusView.setPadding(0, pad / 2, 0, pad / 2);
        root.addView(statusView);

        root.addView(button("Use VM engine (QEMU)", v -> selectEngine(EngineType.ROOTLESS)));
        root.addView(button("Use UML engine", v -> selectEngine(EngineType.UML)));
        root.addView(button("Install / download engine", v -> installEngine()));
        root.addView(button("Start engine", v -> {
            RootlessService.start(this);
            log("Starting " + Engines.active(core).displayName() + "…");
            ui.postDelayed(this::refreshStatus, 3000);
        }));
        root.addView(button("Stop engine", v -> {
            RootlessService.stop(this);
            new Thread(() -> {
                Engines.stopAll(getApplicationContext());
                ui.post(this::refreshStatus);
            }, "torkforge-stop").start();
            log("Stopping engine…");
        }));
        root.addView(button("Refresh status", v -> refreshStatus()));
        root.addView(button("Open terminal", v -> openTerminal()));

        root.addView(text("Guest build tools", 18, Color.WHITE, true));
        root.addView(button("Check toolchain in guest", v -> guestCommand(
                "uname -a; for t in cargo rustc cmake ninja make git godot gcc g++ python3; "
                        + "do printf '%s: ' \"$t\"; command -v \"$t\" || echo missing; done",
                "Toolchain check")));
        root.addView(button("Install base build tools (apt)", v -> guestCommand(
                TextUtils.join("; ", Apt.env()) + "; " + Apt.update() + "; "
                        + Apt.install("build-essential cmake ninja-build git curl "
                        + "pkg-config python3 unzip zip"),
                "Installing base build tools (this can take a while)")));

        root.addView(text("Build script (path inside guest)", 18, Color.WHITE, true));
        buildScriptView = new EditText(this);
        buildScriptView.setText(core.getString("build_script"));
        if (buildScriptView.getText().length() == 0) {
            buildScriptView.setText("/root/torkengine/build.sh");
        }
        buildScriptView.setTextColor(Color.WHITE);
        buildScriptView.setHintTextColor(0xFF8FA3BF);
        buildScriptView.setSingleLine(true);
        root.addView(buildScriptView, matchWrap());
        root.addView(button("Run build script in guest", v -> {
            String path = buildScriptView.getText().toString().trim();
            if (path.isEmpty()) {
                log("Enter a build script path first.");
                return;
            }
            core.putString("build_script", path);
            guestCommand("sh " + Apt.shellQuote(path), "Running build script: " + path);
        }));

        logView = text("", 13, 0xFFD7E3F4, false);
        logView.setTypeface(Typeface.MONOSPACE);
        logView.setPadding(0, pad / 2, 0, 0);
        root.addView(logView);

        ScrollView scroll = new ScrollView(this);
        scroll.setBackgroundColor(NAVY);
        scroll.addView(root);
        return scroll;
    }

    private LinearLayout.LayoutParams matchWrap() {
        return new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
    }

    private TextView text(String value, int sp, int color, boolean bold) {
        TextView view = new TextView(this);
        view.setText(value);
        view.setTextSize(sp);
        view.setTextColor(color);
        if (bold) view.setTypeface(Typeface.DEFAULT_BOLD);
        view.setLayoutParams(matchWrap());
        return view;
    }

    private Button button(String label, android.view.View.OnClickListener listener) {
        Button button = new Button(this);
        button.setText(label);
        button.setTextColor(Color.BLACK);
        button.setBackgroundColor(ORANGE);
        button.setAllCaps(false);
        LinearLayout.LayoutParams params = matchWrap();
        params.topMargin = (int) Utils.convertDpToPixel(8, this);
        button.setLayoutParams(params);
        button.setOnClickListener(listener);
        return button;
    }

    private void selectEngine(EngineType type) {
        EngineType.persist(core, type);
        log("Selected engine: " + type.name());
        refreshStatus();
    }

    private void refreshStatus() {
        new Thread(() -> {
            GuestEngine engine = Engines.active(core);
            EngineStatus status = EngineStatus.current(core, false);
            List<String> missing = engine.missing();
            String text = "Engine: " + engine.displayName() + " (" + engine.type().name() + ")\n"
                    + "Status: " + status.label + " · " + engine.status().name() + "\n"
                    + "Installed: " + (engine.isInstalled() ? "yes" : "no")
                    + (missing.isEmpty() ? "" : "\nMissing: " + TextUtils.join(", ", missing))
                    + "\nGuest share: " + engine.guestSharePath();
            ui.post(() -> statusView.setText(text));
        }, "torkforge-status").start();
    }

    private void installEngine() {
        log("Installing engine artifacts (download may be large)…");
        new Thread(() -> {
            QemuInstaller.Outcome outcome = QemuInstaller.install(this, new QemuInstaller.Progress() {
                @Override public void onStage(QemuInstaller.Stage stage) {
                    ui.post(() -> log(stage.title));
                }

                @Override public void onBytes(String label, long done) {
                    ui.post(() -> log(label + ": " + done + " bytes"));
                }

                @Override public void onLog(int level, String message) {
                    ui.post(() -> log(message));
                }
            }, EngineType.active(core));
            ui.post(() -> {
                log("Install result: " + outcome.name());
                refreshStatus();
            });
        }, "torkforge-install").start();
    }

    private void openTerminal() {
        try {
            Class<?> terminal = Class.forName("com.stryker.terminal.ui.term.NeoTermActivity");
            startActivity(new Intent(this, terminal));
        } catch (Exception e) {
            log("Terminal unavailable: " + e.getMessage());
        }
    }

    private void guestCommand(String command, String label) {
        log(label + "…");
        new Thread(() -> {
            ArrayList<String> out = GuestExec.run(command);
            ui.post(() -> {
                if (out.isEmpty()) {
                    log("(no output — is the engine started and ready?)");
                } else {
                    for (String line : out) log(line);
                }
                refreshStatus();
            });
        }, "torkforge-guest").start();
    }

    private void log(String message) {
        if (logView == null || message == null) return;
        CharSequence current = logView.getText();
        String next = current.length() == 0 ? message : current + "\n" + message;
        // Keep the on-screen log bounded.
        if (next.length() > 20000) next = next.substring(next.length() - 20000);
        logView.setText(next);
    }
}
