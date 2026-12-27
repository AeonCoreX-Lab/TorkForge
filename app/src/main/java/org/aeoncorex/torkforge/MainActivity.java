package org.aeoncorex.torkforge;

import android.Manifest;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.text.SpannableString;
import android.text.Spanned;
import android.text.TextUtils;
import android.text.style.ForegroundColorSpan;
import android.text.style.RelativeSizeSpan;
import android.text.style.StyleSpan;
import android.view.View;
import android.widget.EditText;
import android.widget.RadioButton;
import android.widget.RadioGroup;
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
 * TorkForge home screen: a professional dark-dashboard front end over the
 * Linux guest engine (QEMU VM or UML) inherited from StrykerOSS.
 *
 * Layout lives in res/layout/activity_main.xml (design tokens in
 * res/values/colors|dimens|styles.xml, following UI UX Pro Max dark
 * dashboard guidance: status first, one primary action, grouped cards,
 * 48dp+ touch targets, labelled controls). Build actions run inside the
 * guest through {@link GuestExec}; the terminal is the bundled NeoTerm
 * activity. No pentest tooling is exposed.
 */
public class MainActivity extends AppCompatActivity {

    private final Handler ui = new Handler(Looper.getMainLooper());
    private Core core;
    private TextView statusView;
    private TextView statusBadge;
    private View statusDot;
    private TextView logView;
    private EditText buildScriptView;
    private RadioGroup engineGroup;
    private boolean logEmpty = true;
    private boolean syncingEngineSelection;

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
        setContentView(R.layout.activity_main);
        bindUi();
        Utils.applySystemBarInsets(this);
        refreshStatus();
    }

    @Override
    protected void onResume() {
        super.onResume();
        refreshStatus();
    }

    private void bindUi() {
        statusView = findViewById(R.id.status_text);
        statusBadge = findViewById(R.id.status_badge);
        statusDot = findViewById(R.id.status_dot);
        logView = findViewById(R.id.log_text);
        buildScriptView = findViewById(R.id.build_script_input);
        engineGroup = findViewById(R.id.engine_group);

        RadioButton vmOption = findViewById(R.id.engine_vm);
        RadioButton umlOption = findViewById(R.id.engine_uml);
        vmOption.setText(engineOptionText(R.string.home_engine_vm, R.string.home_engine_vm_desc));
        umlOption.setText(engineOptionText(R.string.home_engine_uml, R.string.home_engine_uml_desc));
        syncEngineSelection(EngineType.active(core));
        engineGroup.setOnCheckedChangeListener((group, checkedId) -> {
            if (syncingEngineSelection) return;
            if (checkedId == R.id.engine_vm) {
                selectEngine(EngineType.ROOTLESS);
            } else if (checkedId == R.id.engine_uml) {
                selectEngine(EngineType.UML);
            }
        });

        findViewById(R.id.button_start).setOnClickListener(v -> {
            RootlessService.start(this);
            log("Starting " + Engines.active(core).displayName() + "…");
            ui.postDelayed(this::refreshStatus, 3000);
        });
        findViewById(R.id.button_stop).setOnClickListener(v -> {
            RootlessService.stop(this);
            new Thread(() -> {
                Engines.stopAll(getApplicationContext());
                ui.post(this::refreshStatus);
            }, "torkforge-stop").start();
            log("Stopping engine…");
        });
        findViewById(R.id.button_refresh).setOnClickListener(v -> refreshStatus());
        findViewById(R.id.button_install).setOnClickListener(v -> installEngine());
        findViewById(R.id.button_terminal).setOnClickListener(v -> openTerminal());
        findViewById(R.id.button_check_toolchain).setOnClickListener(v -> guestCommand(
                "uname -a; for t in cargo rustc cmake ninja make git godot gcc g++ python3; "
                        + "do printf '%s: ' \"$t\"; command -v \"$t\" || echo missing; done",
                "Toolchain check"));
        findViewById(R.id.button_install_tools).setOnClickListener(v -> guestCommand(
                TextUtils.join("; ", Apt.env()) + "; " + Apt.update() + "; "
                        + Apt.install("build-essential cmake ninja-build git curl "
                        + "pkg-config python3 unzip zip"),
                "Installing base build tools (this can take a while)"));

        buildScriptView.setText(core.getString("build_script"));
        if (buildScriptView.getText().length() == 0) {
            buildScriptView.setText("/root/torkengine/build.sh");
        }
        findViewById(R.id.button_run_script).setOnClickListener(v -> {
            String path = buildScriptView.getText().toString().trim();
            if (path.isEmpty()) {
                log("Enter a build script path first.");
                return;
            }
            core.putString("build_script", path);
            guestCommand("sh " + Apt.shellQuote(path), "Running build script: " + path);
        });
    }

    /** Two-line engine option: bold title over a smaller muted description. */
    private CharSequence engineOptionText(int titleRes, int descRes) {
        String title = getString(titleRes);
        String desc = getString(descRes);
        SpannableString text = new SpannableString(title + "\n" + desc);
        text.setSpan(new StyleSpan(Typeface.BOLD), 0, title.length(),
                Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        text.setSpan(new RelativeSizeSpan(1.06f), 0, title.length(),
                Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        text.setSpan(new RelativeSizeSpan(0.85f), title.length() + 1, text.length(),
                Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        text.setSpan(new ForegroundColorSpan(
                        ContextCompat.getColor(this, R.color.tf_text_muted)),
                title.length() + 1, text.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        return text;
    }

    private void syncEngineSelection(EngineType type) {
        if (engineGroup == null || type == null) return;
        syncingEngineSelection = true;
        engineGroup.check(type == EngineType.UML ? R.id.engine_uml : R.id.engine_vm);
        syncingEngineSelection = false;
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
            ui.post(() -> {
                if (statusView == null) return;
                statusView.setText(text);
                statusBadge.setText(status.badge);
                statusBadge.setVisibility(View.VISIBLE);
                if (statusDot != null
                        && statusDot.getBackground() instanceof GradientDrawable) {
                    GradientDrawable dot = (GradientDrawable) statusDot.getBackground().mutate();
                    dot.setColor(ContextCompat.getColor(this, status.colorRes));
                }
                syncEngineSelection(engine.type());
            });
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
        String next = logEmpty ? message : logView.getText() + "\n" + message;
        logEmpty = false;
        // Keep the on-screen log bounded.
        if (next.length() > 20000) next = next.substring(next.length() - 20000);
        logView.setText(next);
    }
}
