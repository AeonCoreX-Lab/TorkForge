package org.aeoncorex.torkforge;

import android.Manifest;
import android.animation.AnimatorSet;
import android.animation.ArgbEvaluator;
import android.animation.ObjectAnimator;
import android.animation.PropertyValuesHolder;
import android.animation.ValueAnimator;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.provider.Settings;
import android.text.SpannableString;
import android.text.Spanned;
import android.text.TextUtils;
import android.text.style.ForegroundColorSpan;
import android.text.style.RelativeSizeSpan;
import android.text.style.StyleSpan;
import android.view.MotionEvent;
import android.view.View;
import android.view.animation.AccelerateInterpolator;
import android.view.animation.DecelerateInterpolator;
import android.view.animation.OvershootInterpolator;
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
 *
 * Motion (all programmatic ViewPropertyAnimator / ValueAnimator, so it is
 * cancellable and needs no anim XML): splash logo scale/fade with title,
 * tagline and progress staggered in, then a gentle zoom-fade out;
 * dashboard header/cards staggered fade+rise on first reveal (after the
 * splash, or after first-run onboarding); onboarding pages slide/fade
 * with animated indicator dots; every button/row/radio gets press-scale
 * feedback that never consumes the touch (ripple, click and accessibility
 * stay intact); engine selection pops the chosen card; the status dot
 * cross-fades colour on change and pulses with a halo ring while the
 * engine is booting/ready; the output card settles in when the first log
 * line lands and cross-fades on clear. If the system animator/transition
 * duration scale is 0 (animations off / reduced motion) every animation
 * is skipped and views land in their final state immediately; otherwise
 * the platform duration scale applies to these animators as usual.
 */
public class MainActivity extends AppCompatActivity {

    private final Handler ui = new Handler(Looper.getMainLooper());
    private Core core;
    private TextView statusHeadline;
    private TextView detailEngine;
    private TextView detailInstalled;
    private TextView detailShare;
    private View detailMissingRow;
    private TextView detailMissing;
    private View onboardingOverlay;
    private View onboardingContent;
    private int onboardingPage;
    private boolean onboardingAnimating;
    private int onboardingGeneration;
    private boolean onboardingInstalling;
    private boolean onboardingInstallFailed;
    private int logGeneration;
    private TextView statusBadge;
    private View statusDot;
    private View statusDotHalo;
    private TextView logView;
    private EditText buildScriptView;
    private RadioGroup engineGroup;
    private boolean logEmpty = true;
    private boolean syncingEngineSelection;

    // Motion state.
    private boolean reducedMotion;
    private boolean dashboardIntroPlayed;
    private final List<View> dashboardIntroViews = new ArrayList<>();
    private String lastStatusLabel;
    private int lastDotColor;
    private boolean statusRunning;
    private AnimatorSet statusPulse;
    private ValueAnimator dotColorAnimator;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        reducedMotion = isReducedMotion();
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
        prepareDashboardIntro();
        refreshStatus();
        showSplashThenOnboarding();
    }

    @Override
    protected void onResume() {
        super.onResume();
        refreshStatus();
        if (statusRunning) applyStatusPulse();
    }

    @Override
    protected void onPause() {
        stopStatusPulse();
        super.onPause();
    }

    @Override
    protected void onDestroy() {
        ui.removeCallbacksAndMessages(null);
        stopStatusPulse();
        if (dotColorAnimator != null) dotColorAnimator.cancel();
        super.onDestroy();
    }

    private void bindUi() {
        statusHeadline = findViewById(R.id.status_headline);
        detailEngine = findViewById(R.id.detail_engine_value);
        detailInstalled = findViewById(R.id.detail_installed_value);
        detailShare = findViewById(R.id.detail_share_value);
        detailMissingRow = findViewById(R.id.detail_missing_row);
        detailMissing = findViewById(R.id.detail_missing_value);
        statusBadge = findViewById(R.id.status_badge);
        statusDot = findViewById(R.id.status_dot);
        statusDotHalo = findViewById(R.id.status_dot_halo);
        logView = findViewById(R.id.log_text);
        buildScriptView = findViewById(R.id.build_script_input);
        engineGroup = findViewById(R.id.engine_group);
        onboardingOverlay = findViewById(R.id.onboarding_overlay);
        onboardingContent = findViewById(R.id.onboarding_content);

        int[] introIds = {R.id.dashboard_header, R.id.card_status, R.id.card_engine,
                R.id.card_setup, R.id.card_build, R.id.card_output,
                R.id.button_show_guide, R.id.footer_text};
        for (int id : introIds) {
            View view = findViewById(id);
            if (view != null) dashboardIntroViews.add(view);
        }

        RadioButton vmOption = findViewById(R.id.engine_vm);
        RadioButton umlOption = findViewById(R.id.engine_uml);
        vmOption.setText(engineOptionText(R.string.home_engine_vm, R.string.home_engine_vm_desc));
        umlOption.setText(engineOptionText(R.string.home_engine_uml, R.string.home_engine_uml_desc));
        syncEngineSelection(EngineType.active(core));
        engineGroup.setOnCheckedChangeListener((group, checkedId) -> {
            if (syncingEngineSelection) return;
            if (checkedId == R.id.engine_vm) {
                animateEngineSelection(checkedId);
                selectEngine(EngineType.ROOTLESS);
            } else if (checkedId == R.id.engine_uml) {
                animateEngineSelection(checkedId);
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

        findViewById(R.id.button_clear_output).setOnClickListener(v -> clearOutput());
        findViewById(R.id.button_show_guide).setOnClickListener(v -> showOnboarding());
        findViewById(R.id.button_onboarding_skip)
                .setOnClickListener(v -> finishOnboarding());
        findViewById(R.id.button_onboarding_next).setOnClickListener(v -> {
            if (onboardingAnimating || onboardingInstalling) return;
            if (onboardingPage >= 3 && onboardingInstallFailed) {
                startOnboardingInstall();
            } else if (onboardingPage >= 3) {
                finishOnboarding();
            } else {
                showOnboardingPage(onboardingPage + 1, true);
            }
        });

        installPressFeedback();
    }

    // ------------------------------------------------------------------
    // Motion helpers
    // ------------------------------------------------------------------

    /** True when the user turned system animations off (duration scale 0). */
    private boolean isReducedMotion() {
        try {
            float animator = Settings.Global.getFloat(getContentResolver(),
                    Settings.Global.ANIMATOR_DURATION_SCALE, 1f);
            float transition = Settings.Global.getFloat(getContentResolver(),
                    Settings.Global.TRANSITION_ANIMATION_SCALE, 1f);
            return animator == 0f || transition == 0f;
        } catch (Throwable ignored) {
            return false;
        }
    }

    private float dp(float value) {
        return value * getResources().getDisplayMetrics().density;
    }

    private static void resetTransform(View view) {
        if (view == null) return;
        view.setAlpha(1f);
        view.setTranslationX(0f);
        view.setTranslationY(0f);
        view.setScaleX(1f);
        view.setScaleY(1f);
    }

    /**
     * Press-scale feedback for buttons, action rows and engine cards.
     * The touch listener never consumes the event, so ripples, clicks,
     * checked-state changes and accessibility actions behave as before.
     */
    private void installPressFeedback() {
        if (reducedMotion) return;
        int[] buttons = {R.id.button_start, R.id.button_stop, R.id.button_run_script,
                R.id.button_onboarding_next};
        int[] ghostButtons = {R.id.button_refresh, R.id.button_clear_output,
                R.id.button_show_guide, R.id.button_onboarding_skip};
        int[] rows = {R.id.button_install, R.id.button_terminal,
                R.id.button_check_toolchain, R.id.button_install_tools};
        int[] engineCards = {R.id.engine_vm, R.id.engine_uml};
        for (int id : buttons) attachPressFeedback(findViewById(id), 0.965f);
        for (int id : ghostButtons) attachPressFeedback(findViewById(id), 0.94f);
        for (int id : rows) attachPressFeedback(findViewById(id), 0.985f);
        for (int id : engineCards) attachPressFeedback(findViewById(id), 0.99f);
    }

    private void attachPressFeedback(View view, float pressedScale) {
        if (view == null) return;
        view.setOnTouchListener((v, event) -> {
            switch (event.getActionMasked()) {
                case MotionEvent.ACTION_DOWN:
                    v.animate().cancel();
                    v.animate().scaleX(pressedScale).scaleY(pressedScale)
                            .setDuration(90)
                            .setInterpolator(new DecelerateInterpolator())
                            .start();
                    break;
                case MotionEvent.ACTION_UP:
                case MotionEvent.ACTION_CANCEL:
                    v.animate().cancel();
                    v.animate().scaleX(1f).scaleY(1f)
                            .setDuration(180)
                            .setInterpolator(new OvershootInterpolator(1.6f))
                            .withEndAction(() -> {
                                v.setScaleX(1f);
                                v.setScaleY(1f);
                            })
                            .start();
                    break;
                default:
                    break;
            }
            return false;
        });
    }

    /** Chosen engine card pops; the other settles back and re-brightens. */
    private void animateEngineSelection(int checkedId) {
        if (reducedMotion) return;
        View selected = findViewById(checkedId);
        View other = findViewById(checkedId == R.id.engine_vm
                ? R.id.engine_uml : R.id.engine_vm);
        if (other != null) {
            other.animate().cancel();
            other.setAlpha(0.72f);
            other.animate().alpha(1f).scaleX(1f).scaleY(1f)
                    .setDuration(240)
                    .setInterpolator(new DecelerateInterpolator())
                    .withEndAction(() -> resetTransform(other))
                    .start();
        }
        if (selected != null) {
            selected.animate().cancel();
            selected.setScaleX(0.982f);
            selected.setScaleY(0.982f);
            selected.animate().scaleX(1f).scaleY(1f).alpha(1f)
                    .setDuration(320)
                    .setInterpolator(new OvershootInterpolator(1.8f))
                    .withEndAction(() -> resetTransform(selected))
                    .start();
        }
    }

    // ------------------------------------------------------------------
    // Splash + dashboard entrance
    // ------------------------------------------------------------------

    /** Dashboard starts hidden under the splash so it can stagger in. */
    private void prepareDashboardIntro() {
        if (reducedMotion) return;
        for (int i = 0; i < dashboardIntroViews.size(); i++) {
            View view = dashboardIntroViews.get(i);
            view.setAlpha(0f);
            view.setTranslationY(dp(i == 0 ? 14 : 28));
        }
    }

    /** Header and cards fade/rise in sequence, once, on first reveal. */
    private void playDashboardIntro() {
        if (dashboardIntroPlayed) return;
        dashboardIntroPlayed = true;
        if (reducedMotion) {
            for (View view : dashboardIntroViews) resetTransform(view);
            return;
        }
        for (int i = 0; i < dashboardIntroViews.size(); i++) {
            View view = dashboardIntroViews.get(i);
            view.animate().cancel();
            view.animate().alpha(1f).translationY(0f)
                    .setStartDelay(i * 65L)
                    .setDuration(430)
                    .setInterpolator(new DecelerateInterpolator(1.5f))
                    .withEndAction(() -> resetTransform(view))
                    .start();
        }
        // Safety net: never leave a card invisible if an animator is cut.
        ui.postDelayed(() -> {
            for (View view : dashboardIntroViews) {
                if (view.getAlpha() < 1f) resetTransform(view);
            }
        }, dashboardIntroViews.size() * 65L + 700);
    }

    /**
     * Splash: logo scales/fades in with a soft overshoot, title/tagline
     * rise in behind it, progress bar fades and stretches in; then the
     * whole overlay zoom-fades out into onboarding (first run) or the
     * staggered dashboard.
     */
    private void showSplashThenOnboarding() {
        View splash = findViewById(R.id.splash_overlay);
        if (splash == null) {
            if (!core.getBoolean("onboarding_done")) showOnboarding();
            else playDashboardIntro();
            return;
        }
        if (reducedMotion) {
            splash.setVisibility(View.GONE);
            if (!core.getBoolean("onboarding_done")) showOnboarding();
            else playDashboardIntro();
            return;
        }
        View logo = findViewById(R.id.splash_logo);
        View title = findViewById(R.id.splash_title);
        View tagline = findViewById(R.id.splash_tagline);
        View progress = findViewById(R.id.splash_progress);
        if (logo != null) {
            logo.setAlpha(0f);
            logo.setScaleX(0.8f);
            logo.setScaleY(0.8f);
            logo.animate().alpha(1f).scaleX(1f).scaleY(1f)
                    .setDuration(560)
                    .setInterpolator(new OvershootInterpolator(1.1f))
                    .start();
        }
        riseIn(title, 180);
        riseIn(tagline, 280);
        if (progress != null) {
            progress.setAlpha(0f);
            progress.setScaleX(0.55f);
            progress.animate().alpha(1f).scaleX(1f)
                    .setStartDelay(400)
                    .setDuration(460)
                    .setInterpolator(new DecelerateInterpolator(1.5f))
                    .start();
        }
        ui.postDelayed(() -> {
            if (logo != null) {
                logo.animate().scaleX(1.07f).scaleY(1.07f)
                        .setDuration(320)
                        .setInterpolator(new AccelerateInterpolator())
                        .start();
            }
            splash.animate().alpha(0f)
                    .setDuration(320)
                    .setInterpolator(new AccelerateInterpolator())
                    .withEndAction(() -> {
                        splash.setVisibility(View.GONE);
                        splash.setAlpha(1f);
                        if (logo != null) resetTransform(logo);
                        if (!core.getBoolean("onboarding_done")) showOnboarding();
                        else playDashboardIntro();
                    }).start();
        }, 1200);
    }

    private void riseIn(View view, long delayMs) {
        if (view == null) return;
        view.setAlpha(0f);
        view.setTranslationY(dp(16));
        view.animate().alpha(1f).translationY(0f)
                .setStartDelay(delayMs)
                .setDuration(440)
                .setInterpolator(new DecelerateInterpolator(1.5f))
                .withEndAction(() -> resetTransform(view))
                .start();
    }

    // ------------------------------------------------------------------
    // Onboarding
    // ------------------------------------------------------------------

    private void showOnboarding() {
        if (onboardingOverlay == null) {
            playDashboardIntro();
            return;
        }
        onboardingAnimating = false;
        onboardingGeneration++;
        applyOnboardingPage(0);
        onboardingOverlay.animate().cancel();
        if (reducedMotion) {
            onboardingOverlay.setAlpha(1f);
            onboardingOverlay.setVisibility(View.VISIBLE);
            resetTransform(onboardingContent);
            return;
        }
        onboardingOverlay.setAlpha(0f);
        onboardingOverlay.setVisibility(View.VISIBLE);
        onboardingOverlay.animate().alpha(1f).setDuration(240).start();
        if (onboardingContent != null) {
            onboardingContent.animate().cancel();
            onboardingContent.setAlpha(0f);
            onboardingContent.setTranslationX(0f);
            onboardingContent.setTranslationY(dp(26));
            onboardingContent.animate().alpha(1f).translationY(0f)
                    .setStartDelay(50)
                    .setDuration(420)
                    .setInterpolator(new DecelerateInterpolator(1.5f))
                    .withEndAction(() -> resetTransform(onboardingContent))
                    .start();
        }
        View dots = findViewById(R.id.onboarding_dots);
        if (dots != null) {
            dots.setAlpha(0f);
            dots.setTranslationY(dp(10));
            dots.animate().alpha(1f).translationY(0f)
                    .setStartDelay(170)
                    .setDuration(360)
                    .setInterpolator(new DecelerateInterpolator(1.5f))
                    .withEndAction(() -> resetTransform(dots))
                    .start();
        }
    }

    /**
     * Page change: current content slides/fades out to the left, the new
     * page (icon popping in) slides/fades in from the right, and the
     * indicator dots stretch/shrink to their new widths.
     */
    private void showOnboardingPage(int page, boolean animateTransition) {
        if (!animateTransition || reducedMotion || onboardingContent == null
                || onboardingOverlay == null
                || onboardingOverlay.getVisibility() != View.VISIBLE) {
            applyOnboardingPage(page);
            return;
        }
        if (onboardingAnimating) return;
        onboardingAnimating = true;
        final int generation = ++onboardingGeneration;
        onboardingContent.animate().cancel();
        onboardingContent.animate().alpha(0f).translationX(-dp(30))
                .setDuration(150)
                .setInterpolator(new AccelerateInterpolator())
                .withEndAction(() -> {
                    if (generation != onboardingGeneration) return;
                    applyOnboardingPage(page);
                    onboardingContent.setTranslationX(dp(38));
                    onboardingContent.animate().alpha(1f).translationX(0f)
                            .setDuration(310)
                            .setInterpolator(new DecelerateInterpolator(1.5f))
                            .withEndAction(() -> {
                                if (generation != onboardingGeneration) return;
                                onboardingAnimating = false;
                                resetTransform(onboardingContent);
                            })
                            .start();
                })
                .start();
    }

    private void applyOnboardingPage(int page) {
        onboardingPage = page;
        int[] titles = {R.string.onboarding_1_title, R.string.onboarding_2_title,
                R.string.onboarding_3_title, R.string.onboarding_4_title};
        int[] bodies = {R.string.onboarding_1_body, R.string.onboarding_2_body,
                R.string.onboarding_3_body, R.string.onboarding_4_body};
        int[] icons = {R.drawable.logo_mark, R.drawable.ic_engine, R.drawable.ic_hammer,
                R.drawable.ic_engine};
        TextView title = findViewById(R.id.onboarding_title);
        TextView body = findViewById(R.id.onboarding_body);
        android.widget.ImageView icon = findViewById(R.id.onboarding_icon);
        title.setText(titles[page]);
        body.setText(bodies[page]);
        icon.setImageResource(icons[page]);
        // Page 1 shows the logo mark at full size; step icons sit smaller.
        int size = (int) ((page == 0 ? 120 : 84)
                * getResources().getDisplayMetrics().density);
        icon.getLayoutParams().width = size;
        icon.getLayoutParams().height = size;
        icon.requestLayout();
        if (!reducedMotion) {
            icon.animate().cancel();
            icon.setScaleX(0.88f);
            icon.setScaleY(0.88f);
            icon.animate().scaleX(1f).scaleY(1f)
                    .setStartDelay(40)
                    .setDuration(360)
                    .setInterpolator(new OvershootInterpolator(1.7f))
                    .withEndAction(() -> resetTransform(icon))
                    .start();
        }
        int[] dots = {R.id.onboarding_dot_1, R.id.onboarding_dot_2, R.id.onboarding_dot_3,
                R.id.onboarding_dot_4};
        for (int i = 0; i < dots.length; i++) {
            View dot = findViewById(dots[i]);
            boolean active = i == page;
            dot.setBackgroundResource(active
                    ? R.drawable.bg_dot_active : R.drawable.bg_dot_inactive);
            animateDotWidth(dot, (int) dp(active ? 22 : 7), active);
        }
        TextView next = findViewById(R.id.button_onboarding_next);
        next.setText(page >= 3 ? R.string.onboarding_done : R.string.onboarding_next);
        View skip = findViewById(R.id.button_onboarding_skip);
        if (page >= 3) {
            if (reducedMotion || skip.getVisibility() != View.VISIBLE) {
                skip.setVisibility(View.INVISIBLE);
            } else {
                skip.animate().alpha(0f).setDuration(160)
                        .withEndAction(() -> {
                            skip.setVisibility(View.INVISIBLE);
                            skip.setAlpha(1f);
                        }).start();
            }
        } else {
            skip.animate().cancel();
            skip.setVisibility(View.VISIBLE);
            if (!reducedMotion) {
                skip.setAlpha(0f);
                skip.animate().alpha(1f).setDuration(220).start();
            } else {
                skip.setAlpha(1f);
            }
        }
    }

        if (page == 3) startOnboardingInstall();
    }

    /**
     * StrykerOSS-style install slide: reaching the last onboarding page
     * starts engine installation immediately, with live stage/progress,
     * Next locked until it finishes, and Retry / continue-anyway on
     * failure. Already-installed engines skip straight to ready.
     */
    private void startOnboardingInstall() {
        if (onboardingInstalling) return;
        android.widget.ProgressBar bar =
                findViewById(R.id.onboarding_install_progress);
        TextView status = findViewById(R.id.onboarding_install_status);
        TextView next = findViewById(R.id.button_onboarding_next);
        TextView skip = findViewById(R.id.button_onboarding_skip);
        if (bar == null || status == null || next == null) return;
        onboardingInstallFailed = false;
        bar.setVisibility(View.VISIBLE);
        status.setVisibility(View.VISIBLE);
        if (Engines.active(core).isInstalled()) {
            bar.setIndeterminate(false);
            bar.setProgress(100);
            status.setText(R.string.onboarding_install_ready);
            next.setEnabled(true);
            next.setText(R.string.onboarding_done);
            return;
        }
        onboardingInstalling = true;
        next.setEnabled(false);
        next.setText(R.string.onboarding_4_title);
        if (skip != null) skip.setVisibility(View.INVISIBLE);
        bar.setIndeterminate(true);
        status.setText(QemuInstaller.Stage.PREPARING.title + "…");
        new Thread(() -> {
            QemuInstaller.Outcome outcome = QemuInstaller.install(this,
                    new QemuInstaller.Progress() {
                        @Override public void onStage(QemuInstaller.Stage stage) {
                            ui.post(() -> status.setText(stage.title + "…"));
                        }
                        @Override public void onBytes(String label, long done) {
                            ui.post(() -> status.setText(label + ": "
                                    + (done / (1024 * 1024)) + " MB"));
                        }
                        @Override public void onProgress(String label, long done, long total) {
                            ui.post(() -> {
                                if (total > 0) {
                                    bar.setIndeterminate(false);
                                    bar.setProgress((int) (done * 100 / total));
                                }
                                status.setText(label + ": "
                                        + (done / (1024 * 1024)) + " MB");
                            });
                        }
                        @Override public void onLog(int level, String message) {
                            ui.post(() -> status.setText(message));
                        }
                    }, EngineType.active(core));
            ui.post(() -> {
                onboardingInstalling = false;
                next.setEnabled(true);
                if (outcome.ok()) {
                    bar.setIndeterminate(false);
                    bar.setProgress(100);
                    status.setText(R.string.onboarding_install_done);
                    next.setText(R.string.onboarding_done);
                } else {
                    onboardingInstallFailed = true;
                    bar.setIndeterminate(false);
                    bar.setProgress(0);
                    status.setText(R.string.onboarding_install_failed);
                    next.setText(R.string.onboarding_install_retry);
                    if (skip != null) {
                        skip.setText(R.string.onboarding_install_skip);
                        skip.setVisibility(View.VISIBLE);
                        skip.setAlpha(1f);
                    }
                }
                refreshStatus();
            });
        }, "torkforge-onboarding-install").start();
    }

    /** Indicator dot stretches to a pill when active, shrinks when not. */
    private void animateDotWidth(View dot, int targetWidth, boolean active) {
        Object previous = dot.getTag();
        if (previous instanceof ValueAnimator) ((ValueAnimator) previous).cancel();
        int startWidth = dot.getLayoutParams().width;
        if (reducedMotion || startWidth <= 0 || startWidth == targetWidth) {
            dot.getLayoutParams().width = targetWidth;
            dot.requestLayout();
            return;
        }
        ValueAnimator animator = ValueAnimator.ofInt(startWidth, targetWidth);
        animator.setDuration(260);
        animator.setInterpolator(new DecelerateInterpolator(1.5f));
        animator.addUpdateListener(a -> {
            dot.getLayoutParams().width = (Integer) a.getAnimatedValue();
            dot.requestLayout();
        });
        dot.setTag(animator);
        animator.start();
        if (active) {
            dot.setScaleY(1.35f);
            dot.animate().scaleY(1f).setDuration(260)
                    .setInterpolator(new OvershootInterpolator(1.6f))
                    .withEndAction(() -> dot.setScaleY(1f))
                    .start();
        }
    }

    private void finishOnboarding() {
        core.putBoolean("onboarding_done", true);
        if (onboardingOverlay == null
                || onboardingOverlay.getVisibility() != View.VISIBLE) {
            playDashboardIntro();
            return;
        }
        onboardingAnimating = false;
        onboardingGeneration++;
        if (onboardingContent != null) onboardingContent.animate().cancel();
        if (reducedMotion) {
            onboardingOverlay.setVisibility(View.GONE);
            resetTransform(onboardingContent);
            playDashboardIntro();
            return;
        }
        if (onboardingContent != null) {
            onboardingContent.animate().translationY(dp(18)).alpha(0f)
                    .setDuration(240)
                    .setInterpolator(new AccelerateInterpolator())
                    .start();
        }
        onboardingOverlay.animate().cancel();
        onboardingOverlay.animate().alpha(0f).setDuration(260)
                .withEndAction(() -> {
                    onboardingOverlay.setVisibility(View.GONE);
                    onboardingOverlay.setAlpha(1f);
                    resetTransform(onboardingContent);
                    playDashboardIntro();
                }).start();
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

    // ------------------------------------------------------------------
    // Status (headline/badge/dot transitions + running pulse)
    // ------------------------------------------------------------------

    private void refreshStatus() {
        new Thread(() -> {
            GuestEngine engine = Engines.active(core);
            EngineStatus status = EngineStatus.current(core, false);
            List<String> missing = engine.missing();
            boolean installed = engine.isInstalled();
            String engineName = engine.displayName() + " (" + engine.type().name() + ")";
            String sharePath = engine.guestSharePath();
            ui.post(() -> {
                if (statusHeadline == null) return;
                boolean firstStatus = lastStatusLabel == null;
                boolean statusChanged = !firstStatus
                        && !status.label.equals(lastStatusLabel);
                statusHeadline.setText(status.label);
                detailEngine.setText(engineName);
                detailInstalled.setText(installed ? R.string.home_yes : R.string.home_no);
                detailShare.setText(sharePath);
                boolean missingWasVisible =
                        detailMissingRow.getVisibility() == View.VISIBLE;
                detailMissingRow.setVisibility(missing.isEmpty() ? View.GONE : View.VISIBLE);
                if (!missing.isEmpty()) {
                    detailMissing.setText(TextUtils.join(", ", missing));
                    if (!missingWasVisible && !reducedMotion) {
                        detailMissingRow.setAlpha(0f);
                        detailMissingRow.setTranslationY(-dp(6));
                        detailMissingRow.animate().alpha(1f).translationY(0f)
                                .setDuration(280)
                                .setInterpolator(new DecelerateInterpolator(1.5f))
                                .withEndAction(() -> resetTransform(detailMissingRow))
                                .start();
                    }
                }
                statusBadge.setText(status.badge);
                statusBadge.setVisibility(View.VISIBLE);
                statusRunning = status.ready || status.label.contains("booting");
                if (!reducedMotion && (firstStatus || statusChanged)) {
                    animateStatusChange(firstStatus);
                }
                int targetColor = ContextCompat.getColor(this, status.colorRes);
                animateDotColor(targetColor, firstStatus);
                applyStatusPulse();
                lastStatusLabel = status.label;
                syncEngineSelection(engine.type());
            });
        }, "torkforge-status").start();
    }

    /** Headline cross-fades/rises and the badge pops on a status change. */
    private void animateStatusChange(boolean firstStatus) {
        if (!firstStatus && statusHeadline != null) {
            statusHeadline.animate().cancel();
            statusHeadline.setAlpha(0.25f);
            statusHeadline.setTranslationY(dp(7));
            statusHeadline.animate().alpha(1f).translationY(0f)
                    .setDuration(300)
                    .setInterpolator(new DecelerateInterpolator(1.5f))
                    .withEndAction(() -> resetTransform(statusHeadline))
                    .start();
            TextView[] details = {detailEngine, detailInstalled, detailShare};
            for (int i = 0; i < details.length; i++) {
                TextView detail = details[i];
                if (detail == null) continue;
                detail.animate().cancel();
                detail.setAlpha(0.35f);
                detail.animate().alpha(1f)
                        .setStartDelay(i * 45L)
                        .setDuration(280)
                        .withEndAction(() -> detail.setAlpha(1f))
                        .start();
            }
        }
        if (statusBadge != null) {
            statusBadge.animate().cancel();
            statusBadge.setAlpha(0f);
            statusBadge.setScaleX(0.78f);
            statusBadge.setScaleY(0.78f);
            statusBadge.animate().alpha(1f).scaleX(1f).scaleY(1f)
                    .setDuration(320)
                    .setInterpolator(new OvershootInterpolator(1.9f))
                    .withEndAction(() -> resetTransform(statusBadge))
                    .start();
        }
        if (statusDot != null && !statusRunning) {
            // One confirming pop when the state settles to stopped; while
            // running the continuous pulse below owns the dot's scale.
            statusDot.animate().cancel();
            statusDot.setScaleX(1.45f);
            statusDot.setScaleY(1.45f);
            statusDot.animate().scaleX(1f).scaleY(1f)
                    .setDuration(300)
                    .setInterpolator(new OvershootInterpolator(1.8f))
                    .withEndAction(() -> {
                        statusDot.setScaleX(1f);
                        statusDot.setScaleY(1f);
                    })
                    .start();
        }
    }

    /** Dot (and its halo) cross-fade between status colours. */
    private void animateDotColor(int targetColor, boolean firstStatus) {
        if (dotColorAnimator != null) dotColorAnimator.cancel();
        if (reducedMotion || firstStatus || lastDotColor == 0
                || lastDotColor == targetColor) {
            setDotColor(targetColor);
            lastDotColor = targetColor;
            return;
        }
        int fromColor = lastDotColor;
        lastDotColor = targetColor;
        dotColorAnimator = ValueAnimator.ofObject(
                new ArgbEvaluator(), fromColor, targetColor);
        dotColorAnimator.setDuration(380);
        dotColorAnimator.addUpdateListener(a ->
                setDotColor((Integer) a.getAnimatedValue()));
        dotColorAnimator.start();
    }

    private void setDotColor(int color) {
        if (statusDot != null
                && statusDot.getBackground() instanceof GradientDrawable) {
            GradientDrawable dot =
                    (GradientDrawable) statusDot.getBackground().mutate();
            dot.setColor(color);
        }
        if (statusDotHalo != null
                && statusDotHalo.getBackground() instanceof GradientDrawable) {
            GradientDrawable halo =
                    (GradientDrawable) statusDotHalo.getBackground().mutate();
            halo.setColor((color & 0x00FFFFFF) | (72 << 24));
        }
    }

    /**
     * While booting/ready the dot breathes and its halo ring expands and
     * fades on repeat; stopped (or reduced motion) leaves a still dot.
     */
    private void applyStatusPulse() {
        if (!statusRunning || reducedMotion || statusDot == null) {
            stopStatusPulse();
            return;
        }
        if (statusPulse != null && statusPulse.isRunning()) return;
        stopStatusPulse();
        ObjectAnimator dotBeat = ObjectAnimator.ofPropertyValuesHolder(statusDot,
                PropertyValuesHolder.ofFloat(View.SCALE_X, 1f, 1.3f),
                PropertyValuesHolder.ofFloat(View.SCALE_Y, 1f, 1.3f),
                PropertyValuesHolder.ofFloat(View.ALPHA, 1f, 0.78f));
        dotBeat.setDuration(820);
        dotBeat.setRepeatCount(ValueAnimator.INFINITE);
        dotBeat.setRepeatMode(ValueAnimator.REVERSE);
        dotBeat.setInterpolator(new DecelerateInterpolator(1.4f));
        AnimatorSet set = new AnimatorSet();
        if (statusDotHalo != null) {
            statusDotHalo.setAlpha(0f);
            statusDotHalo.setScaleX(0.55f);
            statusDotHalo.setScaleY(0.55f);
            ObjectAnimator haloRing = ObjectAnimator.ofPropertyValuesHolder(statusDotHalo,
                    PropertyValuesHolder.ofFloat(View.SCALE_X, 0.55f, 1.65f),
                    PropertyValuesHolder.ofFloat(View.SCALE_Y, 0.55f, 1.65f),
                    PropertyValuesHolder.ofFloat(View.ALPHA, 0.5f, 0f));
            haloRing.setDuration(1640);
            haloRing.setRepeatCount(ValueAnimator.INFINITE);
            haloRing.setRepeatMode(ValueAnimator.RESTART);
            haloRing.setInterpolator(new DecelerateInterpolator(1.2f));
            set.playTogether(dotBeat, haloRing);
        } else {
            set.play(dotBeat);
        }
        statusPulse = set;
        set.start();
    }

    private void stopStatusPulse() {
        if (statusPulse != null) {
            statusPulse.cancel();
            statusPulse = null;
        }
        if (statusDot != null) {
            statusDot.setScaleX(1f);
            statusDot.setScaleY(1f);
            statusDot.setAlpha(1f);
        }
        if (statusDotHalo != null) {
            statusDotHalo.setAlpha(0f);
            statusDotHalo.setScaleX(0.55f);
            statusDotHalo.setScaleY(0.55f);
        }
    }

    // ------------------------------------------------------------------
    // Engine actions + output
    // ------------------------------------------------------------------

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

    /** Clear cross-fades the log out and the empty placeholder back in. */
    private void clearOutput() {
        boolean wasEmpty = logEmpty;
        logEmpty = true;
        final int generation = ++logGeneration;
        if (reducedMotion || wasEmpty || logView == null) {
            if (logView != null) logView.setText(R.string.home_output_empty);
            return;
        }
        logView.animate().cancel();
        logView.animate().alpha(0f).translationY(-dp(6))
                .setDuration(150)
                .setInterpolator(new AccelerateInterpolator())
                .withEndAction(() -> {
                    if (generation != logGeneration) {
                        resetTransform(logView);
                        return;
                    }
                    logView.setText(R.string.home_output_empty);
                    logView.setTranslationY(dp(8));
                    logView.animate().alpha(1f).translationY(0f)
                            .setDuration(260)
                            .setInterpolator(new DecelerateInterpolator(1.5f))
                            .withEndAction(() -> resetTransform(logView))
                            .start();
                })
                .start();
    }

    private void log(String message) {
        if (logView == null || message == null) return;
        boolean firstContent = logEmpty;
        logGeneration++;
        String next = logEmpty ? message : logView.getText() + "\n" + message;
        logEmpty = false;
        // Keep the on-screen log bounded.
        if (next.length() > 20000) next = next.substring(next.length() - 20000);
        logView.animate().cancel();
        logView.setText(next);
        if (firstContent && !reducedMotion) {
            // Output card appears: log rises in, card settles from a
            // hair under full size. Later lines append without motion
            // so streaming install output never jitters.
            logView.setAlpha(0.2f);
            logView.setTranslationY(dp(9));
            logView.animate().alpha(1f).translationY(0f)
                    .setDuration(330)
                    .setInterpolator(new DecelerateInterpolator(1.5f))
                    .withEndAction(() -> resetTransform(logView))
                    .start();
            View outputCard = findViewById(R.id.card_output);
            if (outputCard != null && dashboardIntroPlayed) {
                outputCard.animate().cancel();
                outputCard.setScaleX(0.99f);
                outputCard.setScaleY(0.99f);
                outputCard.animate().scaleX(1f).scaleY(1f)
                        .setDuration(340)
                        .setInterpolator(new DecelerateInterpolator(1.5f))
                        .withEndAction(() -> {
                            outputCard.setScaleX(1f);
                            outputCard.setScaleY(1f);
                        })
                        .start();
            }
        } else {
            resetTransform(logView);
        }
    }
}
