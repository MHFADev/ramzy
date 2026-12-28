package id.vyrja.fokusi;

import android.app.Activity;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.graphics.Color;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.provider.Settings;
import android.text.Editable;
import android.text.TextUtils;
import android.text.TextWatcher;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.HorizontalScrollView;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.Switch;
import android.widget.TextView;
import android.widget.Toast;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.LinkedHashMap;
import java.util.Iterator;
import java.util.Arrays;
import java.util.Collections;
import java.util.Comparator;
import java.util.Set;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

import rikka.shizuku.Shizuku;

/**
 * Ramzy — RAM Monitor, Task Manager & Focus Mode.
 * UI Playful Bento (Design.md), digambar vektor, tanpa WebView.
 */
public class MainActivity extends Activity {
    static final int TAB_DASH = 0, TAB_TASK = 1, TAB_FOCUS = 2, TAB_MORE = 4;
    private static final int REQ_SHIZUKU = 1001;
    private static final int REQ_NOTIF = 1002;

    Prefs prefs;
    final ExecutorService bg = Executors.newSingleThreadExecutor();
    private final ExecutorService iconExec = Executors.newFixedThreadPool(3);
    // Executor update terpisah: unduh update tidak memblokir boost manual.
    private final ExecutorService updateExec = Executors.newSingleThreadExecutor();
    private Shizuku.OnRequestPermissionResultListener shizukuListener;

    /** Guard terpusat: semua callback UI hanya jalan bila activity hidup. */
    boolean alive() { return !isFinishing() && !isDestroyed(); }

    /** Wrapper anti RejectedExecutionException sesudah onDestroy. */
    void safeBg(Runnable r) {
        try { bg.execute(r); } catch (Throwable ignored) { }
    }

    void safeIcon(Runnable r) {
        try { iconExec.execute(r); } catch (Throwable ignored) { }
    }

    void safeUpdate(Runnable r) {
        try { updateExec.execute(r); } catch (Throwable ignored) { }
    }

    /** Override terpusat: semua startActivity MainActivity (termasuk dari
     *  FeaturePages/Dialogs callback) aman dari ActivityNotFoundException
     *  (pengaturan OEM/app tujuan tidak ada) — diam, bukan crash. */
    @Override public void startActivity(Intent intent) {
        if (!alive()) return;
        try {
            super.startActivity(intent);
        } catch (android.content.ActivityNotFoundException ignored) {
        }
    }

    @Override public void startActivityForResult(Intent intent, int requestCode) {
        if (!alive()) return;
        try {
            super.startActivityForResult(intent, requestCode);
        } catch (android.content.ActivityNotFoundException ignored) {
        }
    }

    // Handler UI terpusat: post/postDelayed otomatis ter-guard alive()
    // saat callback benar-benar dieksekusi (v4.19.3).
    final Handler ui = new Handler(Looper.getMainLooper()) {
        @Override public void dispatchMessage(android.os.Message msg) {
            if (!alive()) return;
            super.dispatchMessage(msg);
        }
    };

    private FrameLayout rootStack;
    private Ui.AmbientBgView ambientBg;
    private FrameLayout splashOverlay;
    private FrameLayout content;
    private Ui.LiquidNavBar navBar;
    int tab = TAB_DASH;
    private int onboardStep = 0;

    List<Apps.App> apps = new ArrayList<>();
    boolean appsLoaded = false;
    private boolean ramKnown = false;
    private boolean scanned = false;
    private final List<Float> ramHistory = new ArrayList<>();

    private String taskFilter = "Semua";
    private String focusFilter = "Game";
    private String focusSearch = "";
    private String taskSearch = "";
    private boolean focusMainOpen = true;
    private boolean focusSessionOpen = false;
    private boolean focusListOpen = true;
    private int focusPageCap = 60;
    private TextView heroMemUsed, heroMemCache, heroMemFree;

    // Referensi dinamis dashboard
    private Ui.RingView heroRing;
    private TextView heroPercent, heroDetail, heroStatus;
    private Ui.RamBar heroBar;
    private Ui.Spark spark;
    private TextView sparkPeak;

    // Polling hanya saat terlihat (onPause melepasnya, layar mati = berhenti):
    // Dashboard 2 dtk (5 dtk bila panas/Mode Dingin), tab lain cukup
    // Smart Guard tiap 15 dtk. Dulu 1,5 dtk di SEMUA tab + baca baterai tiap tick.
    private final Runnable refresher = new Runnable() {
        @Override public void run() {
            if (!alive()) return;
            try {
                if (tab == TAB_DASH) updateDashboardRam();
                smartGuardTick();
            } catch (Throwable ignored) { }
            if (tab != TAB_DASH) {
                ui.postDelayed(this, 15_000L);
                return;
            }
            boolean cool = prefs != null && prefs.get("cool_mode", false);
            ui.postDelayed(this, (cool || batteryTempC() >= 39f) ? 5000L : 2000L);
        }
    };

    @Override protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        prefs = new Prefs(this);
        CrashLog.install(this);
        try { Sched.scheduleAll(this); } catch (Throwable ignored) { }
        applyThemeChoice();
        buildScaffold();
        showTab(TAB_DASH);
        handleOpenIntent(getIntent());
        ui.postDelayed(() -> {
            try { cleanupStaleUpdateApks(); } catch (Throwable ignored) { }
            try { showWhatsNewIfUpdated(); } catch (Throwable ignored) { }
            try { checkForUpdate(false); } catch (Throwable ignored) { }
            try { showCrashNoticeIfAny(); } catch (Throwable ignored) { }
        }, 900);
        try { showSplashAndOnboarding(false); } catch (Throwable ignored) { }

        // Listener izin Shizuku: disimpan di field, dilepas onDestroy.
        try {
            shizukuListener = (code, result) -> {
                if (code != REQ_SHIZUKU || !alive()) return;
                ui.post(() -> {
                    if (!alive()) return;
                    toast(result == PackageManager.PERMISSION_GRANTED
                            ? "Shizuku terhubung. Kontrol penuh siap!"
                            : "Izin Shizuku ditolak.");
                    reloadApps();
                    showTab(tab);
                });
            };
            Shizuku.addRequestPermissionResultListener(shizukuListener);
        } catch (Throwable ignored) { }

        // Cek root di latar (mungkin memicu prompt Magisk sekali).
        safeBg(() -> {
            try { Priv.hasRoot(false); } catch (Throwable ignored) { }
            ui.post(() -> { if (tab == TAB_DASH) showTab(tab); });
        });
        try {
            String sp = Priv.shizukuPackage(this);
            if (sp != null && !prefs.whitelist().contains(sp)) prefs.toggleWhitelist(sp);
        } catch (Throwable ignored) { }
        reloadApps();
        safeBg(() -> { try { History.sample(this); } catch (Throwable ignored) { } });
    }

    @Override protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        setIntent(intent);
        handleOpenIntent(intent);
    }

    private void handleOpenIntent(Intent intent) {
        if (intent == null) return;
        String shortcut = intent.getStringExtra("shortcut");
        if (shortcut != null) {
            intent.removeExtra("shortcut");
            if ("boost".equals(shortcut)) {
                showTab(TAB_DASH);
                ui.postDelayed(() -> doBoost(null), 350);
            } else if ("focus".equals(shortcut)) {
                focusSessionOpen = true;
                showTab(TAB_FOCUS);
            } else if ("task".equals(shortcut)) {
                showTab(TAB_TASK);
            }
            return;
        }
        String openPage = intent.getStringExtra("open_page");
        if ("whitelist".equals(openPage)) {
            intent.removeExtra("open_page");
            tab = TAB_MORE;
            morePage = "settings";
            settingsPage = "whitelist";
            showTab(TAB_MORE);
        }
    }

    @Override protected void onResume() {
        super.onResume();
        syncFocusStatus();
        try { RamzyWidgetProvider.updateAll(this); } catch (Throwable ignored) { }
        // Cek update otomatis ter-throttle 6 jam di checkForUpdate.
        ui.postDelayed(() -> checkForUpdate(false), 600);
        ui.removeCallbacks(refresher);
        ui.post(refresher);
        if (splashOverlay != null && introPermRefresh != null) introPermRefresh.run();
        if (appsLoaded && (tab == TAB_TASK || tab == TAB_FOCUS) && !Apps.isCacheFresh(20_000L)) reloadApps(false);
        // Optimasi boot tertunda: begitu Shizuku/root siap setelah restart,
        // jalankan pembersihan penuhnya sekarang.
        if (prefs.bootPending() && prefs.bootOptimize() && Priv.fullControl(this)) {
            prefs.setBootPending(false);
            // Event otomatis (bukan ketuk boost): ringan saja. keepPkg
            // null — paket Ramzy bukan bukti foreground (fail-closed);
            // seluruh focusApps dilindungi sebagai extraKeep.
            safeBg(() -> {
                try {
                    BoostEngine.Result res = BoostEngine.runAutoLight(
                            this, prefs, null,
                            prefs.boostThresholdKb(), true, prefs.focusApps());
                    if (res.report != null && res.report.stopped > 0) {
                        ui.post(() -> toast(tr3(
                                "Optimasi ringan setelah restart: ",
                                "Light post-restart boost: ",
                                "Boost ligero tras reinicio: ")
                                + BoostEngine.resultText(prefs, res)));
                    }
                } catch (Throwable ignored) { }
            });
        }
    }

    @Override protected void onPause() {
        super.onPause();
        ui.removeCallbacks(refresher);
        if (taskTick != null) ui.removeCallbacks(taskTick);
    }

    @Override public void onTrimMemory(int level) {
        super.onTrimMemory(level);
        Apps.trimIconCache(level);
    }

    @Override public void onBackPressed() {
        if (splashOverlay != null) {
            if (introPrivacyAccepted) finishOnboarding();
            else toast(tr("Setujui Kebijakan Privasi di intro untuk masuk", "Accept Privacy Policy to continue"));
            return;
        }
        if (tab == TAB_MORE && "settings".equals(morePage) && !"main".equals(settingsPage)) {
            settingsPage = "main";
            showTab(TAB_MORE);
            return;
        }
        if (tab == TAB_MORE && !"main".equals(morePage)) {
            morePage = "main";
            settingsPage = "main";
            showTab(TAB_MORE);
            return;
        }
        if (tab != TAB_DASH) {
            showTab(TAB_DASH);
            return;
        }
        super.onBackPressed();
    }

    /** Status Focus di aplikasi mengikuti kenyataan: bila service/notifikasi
     *  sudah mati (dibunuh sistem/user), status di aplikasi ikut mati. */
    private long lastSmartBoostAt = 0;
    private long lastSmartCheckAt = 0;
    private boolean smartPressureArmed = true;
    /**
     * Smart Guard (v4.19.3): RAM >=88% boost RINGAN cooldown 5 menit +
     * hysteresis (re-arm di bawah 80%); >=70% soft ringan. Tanpa toast/
     * statistik bila 0 target. Deep hanya manual dashboard/tile/widget.
     */
    private void smartGuardTick() {
        try {
            if (!alive() || !prefs.autoBoostCritical()) return;
            long now = System.currentTimeMillis();
            if (now - lastSmartCheckAt < 20_000L) return;
            lastSmartCheckAt = now;
            Ram r = Ram.read(this);
            if (r == null) return;
            if (r.percent < 80) smartPressureArmed = true;
            if (!Priv.fullControl(this) || splashOverlay != null) return;
            boolean critical = r.percent >= 88 && smartPressureArmed
                    && now - lastSmartBoostAt >= 5 * 60_000L;
            boolean soft = !critical && r.percent >= 70
                    && now - lastSmartBoostAt >= 5 * 60_000L;
            if (!critical && !soft) return;
            if (critical) smartPressureArmed = false;
            lastSmartBoostAt = now;
            final int pct = r.percent;
            safeBg(() -> {
                try {
                    // Smart Guard: keepPkg null (bukan bukti foreground,
                    // fail-closed), focusApps = extraKeep.
                    BoostEngine.Result res = BoostEngine.runAutoLight(
                            this, prefs, null,
                            BoostEngine.LIGHT_MIN_THRESHOLD_KB, false,
                            prefs.focusApps());
                    if (res.targets > 0 && res.report != null
                            && res.report.stopped > 0) {
                        ui.post(() -> toast(tr3(
                                "Smart Guard: RAM " + pct + "% — ",
                                "Smart Guard: RAM " + pct + "% — ",
                                "Smart Guard: RAM " + pct + "% — ")
                                + BoostEngine.resultText(prefs, res)));
                    }
                } catch (Throwable ignored) { }
            });
        } catch (Throwable ignored) { }
    }

    /** Skeleton loading saat menerapkan perubahan (tema/gaya/ukuran),
     *  bukan balik ke intro. */
    void showSkeletonThen(Runnable after) {
        if (rootStack == null) { after.run(); return; }
        FrameLayout sk = new FrameLayout(this);
        sk.setBackgroundColor(Ui.BG);
        sk.setClickable(true);
        LinearLayout col = Ui.col(this);
        col.setPadding(Ui.dp(this, 24), Ui.dp(this, 48), Ui.dp(this, 24), Ui.dp(this, 24));
        int[] heights = {28, 120, 64, 64, 96, 48};
        for (int h : heights) {
            View bar = new View(this);
            bar.setBackground(Ui.rounded(Ui.TINT_GREY, 16, this));
            bar.setLayoutParams(new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, Ui.dp(this, h)));
            Ui.margins(bar, this, 0, 0, 0, 14);
            bar.setAlpha(0.35f);
            bar.animate().alpha(0.9f).setDuration(420)
                    .setInterpolator(new android.view.animation.DecelerateInterpolator())
                    .withEndAction(() -> bar.animate().alpha(0.35f).setDuration(420).start())
                    .start();
            col.addView(bar);
        }
        sk.addView(col, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        rootStack.addView(sk, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        ui.postDelayed(() -> {
            if (sk.getParent() instanceof ViewGroup)
                ((ViewGroup) sk.getParent()).removeView(sk);
            after.run();
        }, 550);
    }

    private void showConfetti() {
        // Dipanggil dari callback worker sesudah boost: sentuhan View WAJIB
        // di UI thread (crash 2026-12-24 CalledFromWrongThreadException).
        if (Looper.myLooper() != Looper.getMainLooper()) {
            ui.post(this::showConfetti);
            return;
        }
        if (rootStack == null || isFinishing() || isDestroyed()) return;
        Ui.ConfettiView cv = new Ui.ConfettiView(this);
        rootStack.addView(cv, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        ui.postDelayed(() -> {
            if (cv.getParent() instanceof ViewGroup)
                ((ViewGroup) cv.getParent()).removeView(cv);
        }, 1600);
    }

    private void syncFocusStatus() {
        try {
            if (prefs.focusServiceOn() && !FocusService.RUNNING) {
                boolean alive = false;
                android.app.ActivityManager am = (android.app.ActivityManager)
                        getSystemService(ACTIVITY_SERVICE);
                if (am != null) {
                    for (android.app.ActivityManager.RunningServiceInfo r
                            : am.getRunningServices(50)) {
                        if (r.service.getClassName().equals(FocusService.class.getName())) {
                            alive = true; break;
                        }
                    }
                }
                if (!alive) {
                    prefs.setFocusServiceOn(false);
                    prefs.setActiveFocus("");
                    if (tab == TAB_FOCUS || tab == TAB_DASH) showTab(tab);
                }
            }
        } catch (Throwable ignored) { }
    }

    private void applyThemeChoice() {
        int mode = prefs.themeMode();
        boolean systemDark = (getResources().getConfiguration().uiMode
                & android.content.res.Configuration.UI_MODE_NIGHT_MASK)
                == android.content.res.Configuration.UI_MODE_NIGHT_YES;
        boolean dark = mode == 2 || (mode == 0 && systemDark);
        Ui.THEME_ID = prefs.themeId();
        Ui.GLASS_STYLE = prefs.glassStyle();
        Ui.SCALE = prefs.uiScale();
        Ui.applyTheme(dark);
        getWindow().setStatusBarColor(Ui.BG);
        getWindow().setNavigationBarColor(Ui.BG);
        int flags = getWindow().getDecorView().getSystemUiVisibility();
        if (dark) flags &= ~View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR;
        else flags |= View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR;
        getWindow().getDecorView().setSystemUiVisibility(flags);
        FocusService.refreshUi(this);
    }

    // ================= Kerangka =================

    private void buildScaffold() {
        rootStack = new FrameLayout(this);
        ambientBg = new Ui.AmbientBgView(this);
        rootStack.addView(ambientBg, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        LinearLayout root = Ui.col(this);
        root.setBackgroundColor(Color.TRANSPARENT);
        // Android 15 memaksa edge-to-edge untuk targetSdk 35: beri ruang
        // untuk status bar & navigation bar agar UI tidak tertutup.
        root.setOnApplyWindowInsetsListener((v, insets) -> {
            v.setPadding(0, insets.getSystemWindowInsetTop(),
                    0, insets.getSystemWindowInsetBottom());
            return insets;
        });

        // Header bersih & ringkas: maskot + nama + badge mode + tombol segarkan
        LinearLayout header = Ui.row(this);
        header.setGravity(Gravity.CENTER_VERTICAL);
        header.setPadding(Ui.dp(this, 16), Ui.dp(this, 12), Ui.dp(this, 16), Ui.dp(this, 8));
        header.addView(mascotView(40, 12));
        LinearLayout titleCol = Ui.col(this);
        titleCol.setPadding(Ui.dp(this, 12), 0, 0, 0);
        titleCol.addView(Ui.textW(this, "Ramzy", 19, Ui.INK, 800));
        titleCol.addView(Ui.text(this, "v" + displayVersion(), 12.5f, Ui.SUB, false));
        header.addView(titleCol, Ui.lpWeight(1));
        TextView modePill = Ui.badge(this,
                Priv.fullControl(this)
                        ? tr3("Kontrol Penuh", "Full Control", "Control Total")
                        : tr3("Non-Root", "No Root", "Sin Root"),
                Priv.fullControl(this) ? Ui.TINT_MINT : Ui.TINT_CREAM,
                Priv.fullControl(this) ? Ui.GREEN : Ui.INDIGO_DEEP);
        Ui.margins(modePill, this, 0, 0, 8, 0);
        if (!Priv.fullControl(this)) {
            modePill.setClickable(true);
            modePill.setMinHeight(Ui.dp(this, 48));
            modePill.setGravity(Gravity.CENTER);
            Ui.touchScale(modePill);
            modePill.setOnClickListener(v -> onShizukuButton());
        }
        header.addView(modePill);
        LinearLayout reloadWrap = Ui.col(this);
        reloadWrap.setGravity(Gravity.CENTER);
        reloadWrap.setBackground(Ui.glassChip(this, false, 999));
        reloadWrap.setLayoutParams(Ui.lp(Ui.dp(this, 48), Ui.dp(this, 48)));
        reloadWrap.setContentDescription("Muat ulang data");
        reloadWrap.setClickable(true);
        reloadWrap.setFocusable(true);
        Ui.touchScale(reloadWrap);
        reloadWrap.setOnClickListener(v -> {
            toast("Memuat ulang data...");
            reloadApps(true);
            showTab(tab);
        });
        reloadWrap.addView(Ui.icon(this, Ui.I_REFRESH, Ui.INK, 18));
        header.addView(reloadWrap);
        root.addView(header);

        // Stage bertumpuk agar konten ScrollView mengalir mulus di bawah kapsul Liquid Glass navBar
        FrameLayout stage = new FrameLayout(this);
        content = new FrameLayout(this);
        stage.addView(content, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        String[][] navItems = {
                {tr3("Beranda", "Home", "Inicio"), Ui.I_GRID},
                {tr3("Task", "Tasks", "Tareas"), Ui.I_LAYERS},
                {tr3("Focus", "Focus", "Enfoque"), Ui.I_TARGET},
                {tr3("Lainnya", "More", "Mas"), Ui.I_GEAR},
        };
        final int[] tabIds = {TAB_DASH, TAB_TASK, TAB_FOCUS, TAB_MORE};
        LinearLayout navWrap = Ui.col(this);
        navWrap.setPadding(Ui.dp(this, 16), Ui.dp(this, 4), Ui.dp(this, 16), Ui.dp(this, 12));
        navWrap.setClipToPadding(false);
        navBar = new Ui.LiquidNavBar(
                this,
                navItems,
                navIndexForTab(tab),
                idx -> {
                    int nextTab = tabIds[idx];
                    if (tab != nextTab) showTab(nextTab);
                },
                () -> doBoost(null),
                () -> boostNow(null));
        navWrap.addView(navBar, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, Ui.dp(this, 68)));
        FrameLayout.LayoutParams navLp = new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        navLp.gravity = Gravity.BOTTOM;
        stage.addView(navWrap, navLp);
        root.addView(stage, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0, 1));

        rootStack.addView(root, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        setContentView(rootStack);
        translateTree(rootStack);
        buildNav();
    }

    private int navIndexForTab(int t) {
        if (t == TAB_TASK) return 1;
        if (t == TAB_FOCUS) return 2;
        if (t == TAB_MORE) return 3;
        return 0;
    }

    private void buildNav() {
        if (navBar != null) navBar.setActiveIndex(navIndexForTab(tab), true);
    }

    private int lastShownTab = -1;

    void showTab(int t) {
        boolean tabChanged = t != lastShownTab;
        lastShownTab = t;
        tab = t;
        buildNav();
        content.removeAllViews();
        LinearLayout page = Ui.col(this);
        int pad = widthDp() >= 600 ? 28 : 16;
        int maxW = widthDp() >= 600 ? Ui.dp(this, 680) : ViewGroup.LayoutParams.MATCH_PARENT;
        {
            ScrollView scroll = new ScrollView(this);
            scroll.setFillViewport(true);
            scroll.setOnScrollChangeListener((v, sx, sy, osx, osy) -> {
                if (ambientBg != null) ambientBg.setScrollOffset(sy);
            });
            LinearLayout outer = Ui.col(this);
            outer.setGravity(Gravity.CENTER_HORIZONTAL);
            page.setPadding(Ui.dp(this, pad), Ui.dp(this, 8), Ui.dp(this, pad), Ui.dp(this, 108));
            outer.addView(page, new LinearLayout.LayoutParams(maxW, ViewGroup.LayoutParams.WRAP_CONTENT));
            scroll.addView(outer);
            content.addView(scroll);
        }
        if (tabChanged && !Ui.isReducedMotion(this)) {
            page.setAlpha(0f);
            page.setTranslationY(Ui.dp(this, 10));
        } else if (tabChanged) {
            page.setAlpha(0f);
        }
        try {
            switch (t) {
                case TAB_TASK: buildTask(page); break;
                case TAB_FOCUS: buildFocus(page); break;
                case TAB_MORE: buildMore(page); break;
                default: buildDashboard(page); break;
            }
        } catch (Throwable e) {
            // Jangan force-close: tampilkan errornya agar bisa dilaporkan.
            page.removeAllViews();
            TextView err = Ui.text(this, "Ups, ada error saat membuka layar ini:\n\n"
                    + e.getClass().getSimpleName() + ": " + e.getMessage()
                    + "\n\nScreenshot layar ini dan kirim ke developer ya.",
                    14, Ui.RED, false);
            err.setBackground(Ui.rounded(Ui.TINT_ROSE, 18, this));
            err.setPadding(Ui.dp(this, 16), Ui.dp(this, 16), Ui.dp(this, 16), Ui.dp(this, 16));
            page.addView(err);
        }
        translateTree(page);
        if (tabChanged) {
            page.animate().alpha(1f).translationY(0f).setDuration(Ui.isReducedMotion(this) ? 120 : 200)
                    .setInterpolator(Ui.easeOut()).start();
            Ui.animateChildren(page);
        } else {
            page.setAlpha(1f);
            page.setTranslationY(0f);
        }
    }

    // ================= Helper UI =================

    LinearLayout card(LinearLayout parent, int radius) {
        LinearLayout c = Ui.col(this);
        c.setBackground(Ui.card(this, radius));
        Ui.applyGlassShadow(c, 4f, Ui.INK);
        c.setPadding(Ui.dp(this, 16), Ui.dp(this, 16), Ui.dp(this, 16), Ui.dp(this, 16));
        c.setLayoutParams(new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        Ui.margins(c, this, 0, 0, 0, 14);
        parent.addView(c);
        return c;
    }

    TextView screenTitle(String s) {
        TextView t = Ui.textW(this, s, 28, Ui.INK, 800);
        t.setSingleLine(true);
        t.setEllipsize(android.text.TextUtils.TruncateAt.END);
        t.setPadding(0, Ui.dp(this, 8), 0, Ui.dp(this, 16));
        return t;
    }

    TextView sectionTitle(String s) {
        TextView t = Ui.textW(this, s, 18, Ui.INK, 700);
        t.setPadding(0, Ui.dp(this, 16), 0, Ui.dp(this, 12));
        return t;
    }

    void toast(String s) {
        // Aman dipanggil dari thread mana pun (callback worker boost dll).
        if (Looper.myLooper() != Looper.getMainLooper()) {
            ui.post(() -> toast(s));
            return;
        }
        if (isFinishing() || isDestroyed()) return;
        Toast.makeText(this, Lang.tr(prefs, s), Toast.LENGTH_LONG).show();
    }

    void confirm(String title, String msg, Runnable onYes) {
        if (Looper.myLooper() != Looper.getMainLooper()) {
            ui.post(() -> confirm(title, msg, onYes));
            return;
        }
        if (isFinishing() || isDestroyed()) return;
        Dialogs.confirm(this, Lang.tr(prefs, title), Lang.tr(prefs, msg),
                tr3("Ya, lanjut", "Continue", "Continuar"), onYes,
                tr3("Batal", "Cancel", "Cancelar"));
    }

    /** Maskot Ramzy (gambar pisang) dengan sudut membulat. */
    ImageView mascotView(int sizeDp, float radiusDp) {
        ImageView iv = new ImageView(this);
        iv.setLayoutParams(Ui.lp(Ui.dp(this, sizeDp), Ui.dp(this, sizeDp)));
        iv.setImageResource(R.drawable.ramzy_mascot);
        iv.setScaleType(ImageView.ScaleType.CENTER_CROP);
        final float r = Ui.dp(this, radiusDp);
        iv.setOutlineProvider(new android.view.ViewOutlineProvider() {
            @Override public void getOutline(View view, android.graphics.Outline outline) {
                outline.setRoundRect(0, 0, view.getWidth(), view.getHeight(), r);
            }
        });
        iv.setClipToOutline(true);
        return iv;
    }

    LinearLayout iconTile(String path, int tint, int fg, int sizeDp) {
        // Disiplin aksen (antislop): ikon netral token tema; warna hanya
        // untuk status semantik (bahaya/aman/peringatan).
        boolean semantic = fg == Ui.RED || fg == Ui.GREEN || fg == Ui.AMBER;
        LinearLayout tile = Ui.col(this);
        tile.setGravity(Gravity.CENTER);
        tile.setBackground(Ui.rounded(semantic ? tint : Ui.TINT_GREY, 12, this));
        tile.setLayoutParams(Ui.lp(Ui.dp(this, sizeDp), Ui.dp(this, sizeDp)));
        tile.addView(Ui.icon(this, path, semantic ? fg : Ui.INDIGO_DEEP, sizeDp - 18));
        return tile;
    }

    ImageView appIconView(final Apps.App a, int tint) {
        final ImageView iv = new ImageView(this);
        iv.setLayoutParams(Ui.lp(Ui.dp(this, 42), Ui.dp(this, 42)));
        iv.setScaleType(ImageView.ScaleType.FIT_CENTER);
        final float r = Ui.dp(this, 12);
        iv.setOutlineProvider(new android.view.ViewOutlineProvider() {
            @Override public void getOutline(View view, android.graphics.Outline outline) {
                outline.setRoundRect(0, 0, view.getWidth(), view.getHeight(), r);
            }
        });
        iv.setClipToOutline(true);
        if (a != null && a.pkg != null) {
            iv.setTag(a.pkg);
            android.graphics.drawable.Drawable cached = a.cachedIcon();
            if (cached != null) {
                iv.setBackground(null);
                iv.setPadding(0, 0, 0, 0);
                iv.setImageDrawable(cached);
                return iv;
            }
            iv.setBackground(Ui.rounded(tint, 12, this));
            iv.setPadding(Ui.dp(this, 4), Ui.dp(this, 4), Ui.dp(this, 4), Ui.dp(this, 4));
            final android.content.Context appCtx = getApplicationContext();
            safeIcon(() -> {
                try {
                    final android.graphics.drawable.Drawable d = a.icon(appCtx);
                    if (d != null) {
                        ui.post(() -> {
                            if (a.pkg.equals(iv.getTag())) {
                                iv.setBackground(null);
                                iv.setPadding(0, 0, 0, 0);
                                iv.setImageDrawable(d);
                            }
                        });
                    }
                } catch (Throwable ignored) { }
            });
        } else {
            iv.setBackground(Ui.rounded(tint, 12, this));
        }
        return iv;
    }

    EditText searchField(String hint, String initial, java.util.function.Consumer<String> onChange) {
        EditText et = new EditText(this);
        et.setHint(hint);
        et.setText(initial);
        et.setTextSize(14f * Ui.SCALE);
        et.setTypeface(Ui.font(this, 500));
        et.setTextColor(Ui.INK);
        et.setHintTextColor(Ui.FAINT);
        et.setSingleLine(true);
        et.setBackground(Ui.card(this, 999));
        et.setPadding(Ui.dp(this, 16), Ui.dp(this, 12), Ui.dp(this, 16), Ui.dp(this, 12));
        et.setLayoutParams(new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        Ui.margins(et, this, 0, 0, 0, 12);
        // Debounce 220 ms: mengetik tidak lagi me-render ulang daftar tiap huruf.
        final Runnable[] pending = new Runnable[1];
        et.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int a, int b, int c) {}
            @Override public void onTextChanged(CharSequence s, int a, int b, int c) {}
            @Override public void afterTextChanged(Editable s) {
                if (pending[0] != null) ui.removeCallbacks(pending[0]);
                final String q = s.toString();
                pending[0] = () -> onChange.accept(q);
                ui.postDelayed(pending[0], 220L);
            }
        });
        return et;
    }

    android.widget.HorizontalScrollView chipRow(String[] labels, String active, java.util.function.Consumer<String> onPick) {
        LinearLayout row = Ui.row(this);
        row.setPadding(0, 0, 0, Ui.dp(this, 12));
        for (String label : labels) {
            boolean on = label.equals(active);
            TextView chip = Ui.pillButton(this, label, on ? Ui.YELLOW : Ui.TINT_GREY,
                    on ? Ui.ON_YELLOW : Ui.INK, 14);
            if (Ui.GLASS_STYLE && !on) chip.setBackground(Ui.glassChip(this, false, 999));
            chip.setPadding(Ui.dp(this, 16), Ui.dp(this, 12), Ui.dp(this, 16), Ui.dp(this, 12));
            chip.setOnClickListener(v -> onPick.accept(label));
            LinearLayout.LayoutParams lp = Ui.lp(ViewGroup.LayoutParams.WRAP_CONTENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT);
            lp.setMargins(0, 0, Ui.dp(this, 8), 0);
            row.addView(chip, lp);
        }
        android.widget.HorizontalScrollView hsv = new android.widget.HorizontalScrollView(this);
        hsv.setHorizontalScrollBarEnabled(false);
        hsv.setFadingEdgeLength(Ui.dp(this, 24));
        hsv.setHorizontalFadingEdgeEnabled(true);
        hsv.setLayoutParams(new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        hsv.addView(row);
        return hsv;
    }

    LinearLayout toggleRow(String title, String desc, boolean initial,
                                   Ui.Toggle.Listener listener) {
        LinearLayout row = Ui.row(this);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setMinimumHeight(Ui.dp(this, 56));
        row.setPadding(0, Ui.dp(this, 8), 0, Ui.dp(this, 8));
        LinearLayout col = Ui.col(this);
        col.addView(Ui.textW(this, title, 16, Ui.INK, 600));
        if (desc != null && !desc.isEmpty()) {
            TextView d = Ui.text(this, desc, 13, Ui.SUB, false);
            d.setMaxLines(2);
            d.setEllipsize(android.text.TextUtils.TruncateAt.END);
            d.setPadding(0, Ui.dp(this, 4), 0, 0);
            col.addView(d);
        }
        LinearLayout.LayoutParams colLp = Ui.lpWeight(1);
        colLp.setMargins(0, 0, Ui.dp(this, 16), 0);
        row.addView(col, colLp);
        Ui.Toggle tg = new Ui.Toggle(this, initial);
        tg.setListener(listener);
        row.addView(tg);
        return row;
    }

    // ================= Data =================

    void reloadApps() {
        reloadApps(false);
    }

    private volatile boolean reloadingApps = false;

    void reloadApps(final boolean forceRefresh) {
        reloadApps(forceRefresh, true, null);
    }

    /** Muat data tanpa membangun ulang tab (refresh Task tidak lagi reset scroll). */
    private void reloadAppsQuiet(Runnable afterUi) {
        reloadApps(false, false, afterUi);
    }

    void reloadApps(final boolean forceRefresh, final boolean rebuildUi,
                            final Runnable afterUi) {
        if (reloadingApps && !forceRefresh) {
            if (afterUi != null) ui.post(afterUi);
            return;
        }
        reloadingApps = true;
        safeBg(() -> {
            try {
                List<Apps.App> loaded = Apps.loadAllCached(this, forceRefresh);
                boolean haveRam = false;
                try { haveRam = Apps.fillRam(this, loaded); } catch (Throwable ignored) { }
                Apps.sortByRam(loaded);
                final boolean ramOk = haveRam;
                ui.post(() -> {
                    reloadingApps = false;
                    apps = loaded;
                    appsLoaded = true;
                    ramKnown = ramOk;
                    if (rebuildUi && (tab == TAB_TASK || tab == TAB_FOCUS || tab == TAB_DASH)) {
                        showTab(tab);
                    }
                    if (afterUi != null) afterUi.run();
                });
            } catch (Throwable e) {
                reloadingApps = false;
                ui.post(() -> toast("Gagal memuat daftar aplikasi: " + e.getMessage()));
            }
        });
    }

    private int runningNonSystem() {
        int n = 0;
        for (Apps.App a : apps) if (!a.system && a.running) n++;
        return n;
    }

    private int suspiciousCount() {
        if (!scanned) return -1;
        int n = 0;
        for (Apps.App a : apps) if (a.suspicious()) n++;
        return n;
    }

    // ================= Dashboard =================

    // Home (mobile-ui-rapi): tugas = lihat status RAM sekarang + Boost.
    // Maks 5 blok: banner akses (bila perlu), hero RAM+Boost, status list,
    // aktivitas RAM, log terakhir. Alat Power pindah ke Lainnya, izin ke
    // Setup & Izin (tidak diduplikasi di Home).
    private void buildDashboard(LinearLayout page) {
        if (!Priv.fullControl(this)) buildAccessBanner(page);
        buildHeroRam(page);
        buildHomeStatus(page);
        buildActivityCard(page);
        String log = prefs.lastLog();
        if (!log.isEmpty()) {
            TextView t = Ui.text(this, "Terakhir: " + log, 12, Ui.SUB, false);
            t.setGravity(Gravity.CENTER);
            t.setPadding(0, Ui.dp(this, 4), 0, Ui.dp(this, 8));
            page.addView(t);
        }
    }

    /** Ikon akses: logo aplikasi Shizuku yang terhubung, atau ikon Ramzy. */
    private View accessIcon(Priv.Mode mode, boolean full) {
        String pkg = Priv.shizukuPackage(this);
        if (pkg != null && mode != Priv.Mode.ROOT) {
            try {
                android.graphics.drawable.Drawable icon =
                        getPackageManager().getApplicationIcon(pkg);
                ImageView iv = new ImageView(this);
                iv.setLayoutParams(Ui.lp(Ui.dp(this, 44), Ui.dp(this, 44)));
                iv.setPadding(Ui.dp(this, 4), Ui.dp(this, 4), Ui.dp(this, 4), Ui.dp(this, 4));
                iv.setBackground(Ui.sticker(Ui.CARD, 14, this));
                iv.setImageDrawable(icon);
                return iv;
            } catch (Exception ignored) { }
        }
        return iconTile(mode == Priv.Mode.ROOT ? Ui.I_KEY
                        : full ? Ui.I_CHECK : Ui.I_ALERT,
                Ui.CARD, full ? Ui.GREEN : Ui.AMBER, 44);
    }

    int widthDp() {
        return getResources().getConfiguration().screenWidthDp;
    }

    private void buildAccessBanner(LinearLayout page) {
        Priv.Mode mode = Priv.mode(this);
        boolean full = Priv.fullControl(this);
        LinearLayout banner = Ui.row(this);
        banner.setBackground(Ui.rounded(full ? Ui.TINT_MINT : Ui.TINT_PEACH, 18, this));
        banner.setPadding(Ui.dp(this, 12), Ui.dp(this, 12), Ui.dp(this, 12), Ui.dp(this, 12));
        banner.setLayoutParams(new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        Ui.margins(banner, this, 0, 0, 0, 12);
        banner.addView(accessIcon(mode, full));
        LinearLayout col = Ui.col(this);
        col.setPadding(Ui.dp(this, 12), 0, Ui.dp(this, 8), 0);
        String title, desc;
        switch (mode) {
            case ROOT:
                title = "Root Aktif • Kontrol Penuh Siap";
                desc = "Force-stop & RAM per-proses akurat via su.";
                break;
            case SHIZUKU:
                title = "Shizuku Aktif • Kontrol Penuh Siap";
                desc = "Tanpa root, tetap bisa force-stop total.";
                break;
            case SHIZUKU_PLUS:
                title = "Shizuku+ Aktif • Kontrol Penuh Siap";
                desc = "Terdeteksi Shizuku Plus (af.shizuku.plus.api).";
                break;
            case SHIZUKU_NEXT:
                title = "Shizuku-Next Aktif • Kontrol Penuh Siap";
                desc = "Terdeteksi via izin API (Stealth Mode): " + Priv.shizukuPackage(this);
                break;
            case LIMITED:
                title = "Shizuku terpasang, tapi belum siap";
                desc = Priv.shizukuBinderAlive()
                        ? "Binder hidup — tinggal beri izin ke Ramzy."
                        : "Nyalakan layanan Shizuku / Shizuku+ dulu ya.";
                break;
            default:
                title = "Mode Terbatas (tanpa Root/Shizuku)";
                desc = "Pasang Shizuku atau Shizuku+ untuk kontrol penuh.";
                break;
        }
        col.addView(Ui.text(this, title, 14, Ui.INK, true));
        col.addView(Ui.text(this, desc, 12, Ui.SUB, false));
        banner.addView(col, Ui.lpWeight(1));
        if (!full) {
            TextView btn = Ui.pillButton(this,
                    tr3("Sambungkan Shizuku", "Connect Shizuku", "Conectar Shizuku"),
                    Ui.DARK_CARD, Ui.ACCENT_ON_DARK, 12f);
            btn.setOnClickListener(v -> onShizukuButton());
            banner.addView(btn);
        }
        page.addView(banner);
    }

    private void onShizukuButton() {
        if (Priv.shizukuBinderAlive()) {
            try {
                Priv.requestShizuku(REQ_SHIZUKU);
            } catch (Throwable t) {
                toast(tr3("Gagal meminta izin Shizuku.", "Failed to request Shizuku permission.", "Error al pedir permiso a Shizuku."));
            }
        } else {
            toast(tr3(
                    "Layanan Shizuku belum aktif. Nyalakan Shizuku secara manual lalu ketuk lagi.",
                    "Shizuku service isn't running yet. Start it manually, then tap again.",
                    "Shizuku no esta activo. Inicialo manualmente y toca de nuevo."));
        }
    }

    private void launchOrRequestShizuku() {
        if (Priv.shizukuBinderAlive()) {
            Priv.requestShizuku(REQ_SHIZUKU);
            return;
        }
        String detected = Priv.shizukuPackage(this);
        String[] pkgs = detected != null
                ? new String[]{detected, Priv.PKG_SHIZUKU_PLUS, Priv.PKG_SHIZUKU}
                : new String[]{Priv.PKG_SHIZUKU_PLUS, Priv.PKG_SHIZUKU};
        for (String p : pkgs) {
            Intent i = getPackageManager().getLaunchIntentForPackage(p);
            if (i != null) { startActivity(i); return; }
        }
        try {
            startActivity(new Intent(Intent.ACTION_VIEW,
                    Uri.parse("market://details?id=" + Priv.PKG_SHIZUKU)));
        } catch (Exception e) {
            startActivity(new Intent(Intent.ACTION_VIEW,
                    Uri.parse("https://shizuku.rikka.app/download/")));
        }
    }


    private void buildHeroRam(LinearLayout page) {
        LinearLayout hero = card(page, 20);
        hero.setBackground(Ui.darkCard(this, 20));
        hero.setPadding(Ui.dp(this, 16), Ui.dp(this, 16), Ui.dp(this, 16), Ui.dp(this, 16));
        hero.addView(Ui.textW(this, tr3("Penggunaan RAM", "RAM Usage", "Uso de RAM"),
                14, Ui.DARK_SUB, 600));

        LinearLayout mid = Ui.row(this);
        mid.setGravity(Gravity.CENTER_VERTICAL);
        mid.setPadding(0, Ui.dp(this, 12), 0, Ui.dp(this, 12));
        heroRing = new Ui.RingView(this);
        LinearLayout.LayoutParams ringLp = Ui.lp(Ui.dp(this, 68), Ui.dp(this, 68));
        ringLp.setMargins(0, 0, Ui.dp(this, 16), 0);
        mid.addView(heroRing, ringLp);

        LinearLayout detailCol = Ui.col(this);
        heroPercent = Ui.textW(this, "—%", 34, Ui.ACCENT_ON_DARK, 800);
        lastHeroPercent = -1;
        heroPercent.setFontFeatureSettings("tnum");
        heroPercent.setSingleLine(true);
        detailCol.addView(heroPercent);
        heroDetail = Ui.textW(this, "memuat…", 12.5f, Color.WHITE, 600);
        heroDetail.setSingleLine(true);
        detailCol.addView(heroDetail);
        heroStatus = Ui.textW(this, "", 11.5f, Color.parseColor("#34D399"), 600);
        heroStatus.setSingleLine(true);
        detailCol.addView(heroStatus);
        mid.addView(detailCol, Ui.lpWeight(1));

        View mascotHero = mascotView(54, 14);
        mid.addView(mascotHero);
        hero.addView(mid);

        heroBar = new Ui.RamBar(this);
        heroBar.setLayoutParams(new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, Ui.dp(this, 8)));
        hero.addView(heroBar);

        LinearLayout memStrip = Ui.row(this);
        Ui.margins(memStrip, this, 0, 12, 0, 0);
        memStrip.setBackground(Ui.rounded(Ui.DARK_PILL, 14, this));
        memStrip.setPadding(Ui.dp(this, 12), Ui.dp(this, 8), Ui.dp(this, 12), Ui.dp(this, 8));

        LinearLayout cUsed = Ui.col(this); cUsed.setGravity(Gravity.CENTER);
        heroMemUsed = Ui.textW(this, "—", 12.5f, Color.WHITE, 700);
        cUsed.addView(heroMemUsed);
        cUsed.addView(Ui.text(this, "Terpakai", 10.5f, Ui.DARK_SUB, false));
        memStrip.addView(cUsed, Ui.lpWeight(1));

        LinearLayout cCache = Ui.col(this); cCache.setGravity(Gravity.CENTER);
        heroMemCache = Ui.textW(this, "—", 12.5f, Color.WHITE, 700);
        cCache.addView(heroMemCache);
        cCache.addView(Ui.text(this, "Cache", 10.5f, Ui.DARK_SUB, false));
        memStrip.addView(cCache, Ui.lpWeight(1));

        LinearLayout cFree = Ui.col(this); cFree.setGravity(Gravity.CENTER);
        heroMemFree = Ui.textW(this, "—", 12.5f, Ui.ACCENT_ON_DARK, 700);
        cFree.addView(heroMemFree);
        cFree.addView(Ui.text(this, "Tersedia", 10.5f, Ui.DARK_SUB, false));
        memStrip.addView(cFree, Ui.lpWeight(1));

        hero.addView(memStrip);

        // Satu aksi utama Home: Boost (Primary). Focus/Scan/Overlay tidak
        // diduplikasi di sini; tempatnya di nav, Lainnya, dan tab Focus.
        TextView boostBtn = Ui.gradientButton(this, "Boost");
        boostBtn.setContentDescription(tr3("Boost RAM sekarang", "Boost RAM now",
                "Optimizar RAM ahora"));
        LinearLayout.LayoutParams boostLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, Ui.dp(this, 52));
        boostLp.setMargins(0, Ui.dp(this, 16), 0, 0);
        boostBtn.setLayoutParams(boostLp);
        boostBtn.setOnClickListener(v -> doBoost(null));
        boostBtn.setOnLongClickListener(v -> { boostNow(null); return true; });
        hero.addView(boostBtn);

        updateDashboardRam();
    }

    private int lastHeroPercent = -1;

    private void updateDashboardRam() {
        Ram r = Ram.read(this);
        if (r.percent != lastHeroPercent || ramHistory.isEmpty()) {
            ramHistory.add(r.percent / 100f);
            if (ramHistory.size() > 40) ramHistory.remove(0);
        }
        if (heroPercent == null || tab != TAB_DASH) return;
        if (r.percent == lastHeroPercent && heroDetail.getText().length() > 0) return;
        lastHeroPercent = r.percent;
        heroPercent.setText(r.percent + "%");
        heroDetail.setText(Ram.gb(r.usedBytes) + " / " + Ram.gb(r.totalBytes) + " terpakai");
        heroStatus.setText(r.statusWord() + " • tersedia " + Ram.gb(r.availBytes));
        if (heroMemUsed != null) heroMemUsed.setText(Ram.gb(r.usedBytes));
        if (heroMemCache != null) heroMemCache.setText(r.cachedBytes > 0 ? Ram.gb(r.cachedBytes) : "—");
        if (heroMemFree != null) heroMemFree.setText(Ram.gb(r.availBytes));
        heroStatus.setTextColor(r.percent >= 85 ? Color.parseColor("#F87171")
                : (r.percent >= 70 ? Ui.ACCENT_ON_DARK : Color.parseColor("#34D399")));
        heroBar.setPercent(r.percent); if (heroRing != null) heroRing.setFrac(r.percent / 100f);
        if (spark != null) {
            spark.setPoints(ramHistory);
            sparkPeak.setText(tr3("Puncak ", "Peak ", "Pico ") + Math.round(spark.peak() * 100) + "%");
        }
    }

    /** Status Home: satu kartu list, baris dipisah divider (bukan bento). */
    private void buildHomeStatus(LinearLayout page) {
        LinearLayout c = card(page, 20);
        c.setPadding(Ui.dp(this, 16), Ui.dp(this, 8), Ui.dp(this, 16), Ui.dp(this, 8));
        // Focus Mode: switch (bukan tombol Turn Off besar), status teks jelas.
        boolean on = prefs.focusServiceOn();
        String activeFocus = prefs.activeFocus();
        String focusDesc = on
                ? (!activeFocus.isEmpty()
                        ? tr3("Menjaga ", "Guarding ", "Protegiendo ")
                                + Apps.labelOf(this, activeFocus)
                        : tr3("Siaga — buka aplikasi fokusmu",
                                "Standby — open your focus app",
                                "En espera — abre tu app de enfoque"))
                : prefs.focusApps().size() + tr3(" aplikasi di daftar fokus",
                        " apps in focus list", " apps en la lista de enfoque");
        c.addView(toggleRow("Focus Mode", focusDesc, on, v -> {
            if (v) {
                startFocusService(null);
            } else {
                FocusService.stop(this);
                prefs.setFocusServiceOn(false);
                toast("Focus Mode dimatikan.");
                showTab(tab);
            }
        }));
        c.addView(divider());
        c.addView(homeStatusRow(Ui.I_LAYERS,
                tr3("Proses berjalan", "Running processes", "Procesos activos"),
                ramKnown ? String.valueOf(runningNonSystem()) : "…",
                tr3("Aplikasi non-sistem aktif", "Active non-system apps",
                        "Apps activas no del sistema"),
                () -> showTab(TAB_TASK)));
        c.addView(divider());
        int susp = suspiciousCount();
        c.addView(homeStatusRow(Ui.I_SHIELD,
                tr3("Keamanan", "Security", "Seguridad"),
                susp < 0 ? tr3("Belum dicek", "Not scanned", "Sin revisar")
                        : (susp == 0 ? tr3("0 ancaman", "0 threats", "0 riesgos")
                                : susp + tr3(" bahaya", " risks", " riesgos")),
                tr3("Scan aplikasi & audit izin", "App scan & permission audit",
                        "Escaneo y auditoria de permisos"),
                () -> { morePage = "sec"; showTab(TAB_MORE); }));
    }

    private View divider() {
        View d = new View(this);
        d.setBackgroundColor(Ui.HAIRLINE);
        d.setLayoutParams(new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, Math.max(1, Ui.dp(this, 1))));
        return d;
    }

    private LinearLayout homeStatusRow(String icon, String title, String value,
                                       String desc, Runnable onTap) {
        LinearLayout row = Ui.row(this);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setMinimumHeight(Ui.dp(this, 56));
        row.setPadding(0, Ui.dp(this, 8), 0, Ui.dp(this, 8));
        row.setClickable(true);
        Ui.touchScale(row);
        row.setOnClickListener(v -> onTap.run());
        row.addView(iconTile(icon, Ui.TINT_GREY, Ui.INDIGO_DEEP, 40));
        LinearLayout col = Ui.col(this);
        col.setPadding(Ui.dp(this, 12), 0, Ui.dp(this, 12), 0);
        col.addView(Ui.textW(this, title, 16, Ui.INK, 600));
        TextView d = Ui.text(this, desc, 13, Ui.SUB, false);
        d.setMaxLines(1);
        d.setEllipsize(android.text.TextUtils.TruncateAt.END);
        col.addView(d);
        row.addView(col, Ui.lpWeight(1));
        TextView val = Ui.textW(this, value, 16, Ui.INK, 700);
        val.setSingleLine(true);
        row.addView(val);
        TextView chev = Ui.textW(this, "›", 18, Ui.FAINT, 600);
        chev.setPadding(Ui.dp(this, 8), 0, 0, 0);
        row.addView(chev);
        return row;
    }

    /** Aktivitas RAM: grafik sesi + pemakan RAM terbanyak, satu kartu. */
    private void buildActivityCard(LinearLayout page) {
        LinearLayout c = card(page, 20);
        LinearLayout top = Ui.row(this);
        top.setGravity(Gravity.CENTER_VERTICAL);
        top.addView(Ui.textW(this, tr3("Aktivitas RAM sesi ini", "RAM activity this session",
                "Actividad de RAM de la sesion"), 16, Ui.INK, 600), Ui.lpWeight(1));
        sparkPeak = Ui.badge(this, ramHistory.isEmpty()
                ? tr3("Belum ada data", "No data yet", "Sin datos")
                : tr3("Puncak ", "Peak ", "Pico ")
                        + Math.round(sparkPeakFrac() * 100) + "%",
                Ui.TINT_GREY, Ui.INK);
        top.addView(sparkPeak);
        c.addView(top);
        spark = new Ui.Spark(this);
        spark.setLayoutParams(new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, Ui.dp(this, 84)));
        spark.setPoints(ramHistory);
        Ui.margins(spark, this, 0, 8, 0, 0);
        c.addView(spark);
        TextView unit = Ui.text(this, tr3("Penggunaan RAM (%) selama Ramzy dibuka",
                "RAM usage (%) while Ramzy is open",
                "Uso de RAM (%) con Ramzy abierto"), 12.5f, Ui.SUB, false);
        c.addView(unit);
        buildTopHogsInto(c);
    }

    private float sparkPeakFrac() {
        float p = 0f;
        for (float f : ramHistory) p = Math.max(p, f);
        return p;
    }

    private void buildTopHogsInto(LinearLayout c) {
        View div = divider();
        Ui.margins(div, this, 0, 12, 0, 12);
        c.addView(div);
        LinearLayout hTop = Ui.row(this);
        hTop.setGravity(Gravity.CENTER_VERTICAL);
        hTop.addView(Ui.textW(this, tr3("Pemakan RAM terbanyak", "Top RAM users",
                "Mayor uso de RAM"), 16, Ui.INK, 600), Ui.lpWeight(1));
        TextView seeAll = Ui.textW(this, tr3("Semua ›", "All ›", "Todo ›"), 14,
                Ui.INDIGO_DEEP, 700);
        seeAll.setMinHeight(Ui.dp(this, 48));
        seeAll.setGravity(Gravity.CENTER);
        seeAll.setClickable(true);
        seeAll.setOnClickListener(v -> showTab(TAB_TASK));
        hTop.addView(seeAll);
        c.addView(hTop);
        if (!appsLoaded) {
            c.addView(Ui.text(this, tr3("Memuat data aplikasi…", "Loading app data…",
                    "Cargando datos…"), 13, Ui.SUB, false));
            return;
        }
        if (!ramKnown) {
            // Non-Root: RAM per-app tak terlihat, jangan pura-pura memuat.
            c.addView(Ui.text(this, tr3(
                    "RAM per-app tak terlihat di mode Non-Root. Aktifkan Shizuku/root untuk data nyata.",
                    "Per-app RAM is not visible in Non-Root mode. Enable Shizuku/root for real data.",
                    "RAM por app no visible sin root. Activa Shizuku/root para datos reales."),
                    13, Ui.SUB, false));
            return;
        }
        List<Apps.App> hogs = new ArrayList<>();
        Set<String> keep = Apps.protectedPkgs(this, prefs, prefs.activeFocus());
        for (Apps.App a : apps) {
            if (!a.system && a.running && a.ramKb >= 100 * 1024 && !keep.contains(a.pkg)) hogs.add(a);
            if (hogs.size() >= 3) break;
        }
        if (hogs.isEmpty()) {
            c.addView(Ui.text(this, tr3(
                    "Tidak ada aplikasi besar yang berjalan. RAM lega.",
                    "No large apps running. RAM is comfortable.",
                    "Sin apps grandes en ejecucion. RAM libre."),
                    13, Ui.SUB, false));
            return;
        }
        long maxHog = Math.max(1L, hogs.get(0).ramKb);
        for (int i = 0; i < hogs.size(); i++) {
            Apps.App a = hogs.get(i);
            LinearLayout row = Ui.row(this);
            row.setMinimumHeight(Ui.dp(this, 56));
            row.setGravity(Gravity.CENTER_VERTICAL);
            row.setPadding(0, Ui.dp(this, 8), 0, Ui.dp(this, 8));
            row.addView(appIconView(a, Ui.TINT_GREY));
            LinearLayout col = Ui.col(this);
            col.setPadding(Ui.dp(this, 12), 0, Ui.dp(this, 12), 0);
            LinearLayout nameRow = Ui.row(this);
            TextView name = Ui.textW(this, a.label, 13.5f, Ui.INK, 600);
            name.setSingleLine(true);
            name.setEllipsize(android.text.TextUtils.TruncateAt.END);
            nameRow.addView(name, Ui.lpWeight(1));
            TextView ramTxt = Ui.textW(this, Ram.mb(a.ramKb), 12, Ui.SUB, 700);
            nameRow.addView(ramTxt);
            col.addView(nameRow);
            Ui.MiniBar bar = new Ui.MiniBar(this, (float) a.ramKb / maxHog, Ui.YELLOW);
            bar.setLayoutParams(new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, Ui.dp(this, 7)));
            Ui.margins(bar, this, 0, 6, 0, 0);
            col.addView(bar);
            row.addView(col, Ui.lpWeight(1));
            TextView end = Ui.pillButton(this, tr3("Hentikan", "End", "Detener"),
                    Ui.TINT_GREY, Ui.INK, 14);
            end.setOnClickListener(v -> {
                if (a.enabled) endTask(a); else toggleFreeze(a);
            });
            row.addView(end);
            c.addView(row);
        }
    }

    private void buildPowerCard(LinearLayout page) {
        LinearLayout c = card(page, 18);
        LinearLayout top = Ui.row(this);
        top.addView(iconTile(Ui.I_SPARK, Ui.TINT_PEACH, Ui.AMBER, 40));
        LinearLayout col = Ui.col(this);
        col.setPadding(Ui.dp(this, 12), 0, 0, 0);
        col.addView(Ui.textW(this, "Alat Power Ramzy", 15, Ui.INK, 600));
        col.addView(Ui.text(this, "Profil boost: " + prefs.boostProfileName()
                + " • " + prefs.statBoosts() + "x boost • " + prefs.statKilled()
                + " app dihentikan • ~" + Ram.mb(prefs.statFreedKb()) + " dibebaskan",
                12, Ui.SUB, false));
        top.addView(col, Ui.lpWeight(1));
        c.addView(top);
        LinearLayout actions = Ui.row(this);
        actions.setPadding(0, Ui.dp(this, 12), 0, 0);
        TextView trim = Ui.pillButton(this, "Pangkas Cache", Ui.DARK_CARD, Ui.ACCENT_ON_DARK);
        trim.setOnClickListener(v -> trimCaches());
        actions.addView(trim, Ui.lpWeight(1));
        View gap = new View(this);
        gap.setLayoutParams(Ui.lp(Ui.dp(this, 10), 1));
        actions.addView(gap);
        TextView wl = Ui.pillButton(this, tr3("Auto Whitelist", "Auto Whitelist", "Lista Auto"), Ui.TINT_SKY, Ui.INDIGO_DEEP, 12.5f);
        wl.setOnClickListener(v -> autoWhitelist());
        actions.addView(wl, Ui.lpWeight(1));
        c.addView(actions);
        // Thermal & Lag Guard
        float tempC = batteryTempC();
        String status = tempC < 0 ? "Tidak diketahui"
                : tempC < 38 ? "Aman" : tempC < 43 ? "Hangat" : "Panas";
        LinearLayout thermal = Ui.row(this);
        thermal.setGravity(Gravity.CENTER_VERTICAL);
        thermal.setPadding(0, Ui.dp(this, 12), 0, 0);
        thermal.addView(iconTile(Ui.I_THERMO,
                tempC >= 43 ? Ui.TINT_ROSE : tempC >= 38 ? Ui.TINT_PEACH : Ui.TINT_MINT,
                tempC >= 43 ? Ui.RED : tempC >= 38 ? Ui.AMBER : Ui.GREEN, 40));
        LinearLayout tcol = Ui.col(this);
        tcol.setPadding(Ui.dp(this, 12), 0, Ui.dp(this, 8), 0);
        TextView tTitle = Ui.textW(this,
                (tempC < 0 ? "—" : String.format(Locale.ROOT, "%.1f°C", tempC)) + " • " + status,
                14.5f, Ui.INK, 700);
        tTitle.setSingleLine(true);
        tcol.addView(tTitle);
        tcol.addView(Ui.text(this, tr3("Suhu Baterai", "Battery Temp", "Temp. bateria"), 11.5f, Ui.SUB, false));
        thermal.addView(tcol, Ui.lpWeight(1));
        TextView cool = Ui.pillButton(this, tr3("Dinginkan", "Cool Down", "Enfriar"),
                Ui.DARK_CARD, Ui.ACCENT_ON_DARK, 12.5f);
        cool.setOnClickListener(v -> doBoost(null, true));
        thermal.addView(cool);
        c.addView(thermal);
        TextView tHint = Ui.text(this, tempC >= 43
                ? tr3("Panas! Pangkas proses background sekarang agar tidak thermal-throttling.",
                      "Hot! Clear background processes now to prevent thermal throttling.",
                      "Caliente. Limpia el fondo ahora para evitar throttling.")
                : tr3("Pantau suhu saat gaming; Ramzy memberi tahu bila mulai panas.",
                      "Monitors temperature while gaming and alerts you when warming up.",
                      "Monitorea la temperatura al jugar y avisa si sube."),
                11.5f, Ui.SUB, false);
        tHint.setPadding(0, Ui.dp(this, 8), 0, Ui.dp(this, 8));
        c.addView(tHint);
        c.addView(toggleRow("Mode Dingin (Anti-Panas)",
                "Kurangi polling CPU & batasi background agar HP tetap adem (Non-Root & Shizuku)",
                prefs.get("cool_mode", false), on -> {
                    prefs.set("cool_mode", on);
                    toast(on ? "Mode Dingin aktif — CPU lebih hemat & adem" : "Mode Dingin dimatikan");
                    if (on) doBoost(null, true);
                }));
    }

    private float batteryTempCache = -1f;
    private long batteryTempCacheAt = 0L;

    float batteryTempC() {
        long nowMs = System.currentTimeMillis();
        if (nowMs - batteryTempCacheAt < 10_000L) return batteryTempCache;
        batteryTempCacheAt = nowMs;
        try {
            Intent i = registerReceiver(null,
                    new android.content.IntentFilter(Intent.ACTION_BATTERY_CHANGED));
            if (i != null) {
                int t = i.getIntExtra(android.os.BatteryManager.EXTRA_TEMPERATURE, -1);
                if (t > 0) { batteryTempCache = t / 10f; return batteryTempCache; }
            }
        } catch (Exception ignored) { }
        return -1;
    }

    /** Kartu Telemetri Kernel Akurat & Tweaks Selevel Root (Shell UID 2000 / su). */

    private void trimCaches() {
        if (!Priv.fullControl(this)) {
            toast("Pangkas cache butuh Root atau Shizuku/Shizuku+ aktif.");
            return;
        }
        toast("Memangkas cache semua aplikasi...");
        safeBg(() -> {
            boolean ok = false;
            try { ok = Priv.trimCaches(this); } catch (Throwable ignored) { }
            final boolean done = ok;
            ui.post(() -> toast(done ? "Cache berhasil dipangkas. Penyimpanan lebih lega!"
                    : "Gagal memangkas cache."));
        });
    }

    /** Tambahkan aplikasi chat/alarm/musik populer ke whitelist. */
    private void autoWhitelist() {
        String[] known = {"com.whatsapp", "org.telegram.messenger", "com.instagram.android",
                "com.facebook.orca", "com.discord", "jp.naver.line.android",
                "com.google.android.deskclock", "com.spotify.music", "com.google.android.gm"};
        safeBg(() -> {
            int added = 0;
            Set<String> wl = prefs.whitelist();
            for (String pkg : known) {
                if (Priv.isInstalled(this, pkg) && !wl.contains(pkg)) {
                    prefs.toggleWhitelist(pkg);
                    added++;
                }
            }
            final int n = added;
            ui.post(() -> {
                toast(n > 0 ? n + " aplikasi penting masuk whitelist (aman dari boost)."
                        : "Semua aplikasi penting sudah di whitelist.");
                if (tab == TAB_TASK || tab == TAB_DASH) showTab(tab);
            });
        });
    }

    private void buildPermissionCard(LinearLayout page) {
        boolean usage = Apps.hasUsageAccess(this);
        boolean overlayOk = Settings.canDrawOverlays(this);
        boolean notif = Build.VERSION.SDK_INT < 33
                || checkSelfPermission("android.permission.POST_NOTIFICATIONS")
                == PackageManager.PERMISSION_GRANTED;
        if (usage && overlayOk && notif) return;
        LinearLayout c = card(page, 18);
        c.addView(Ui.text(this, "Izin yang dibutuhkan", 15, Ui.INK, true));
        TextView d = Ui.text(this, "Sekali atur, setelah itu Ramzy jalan sendiri.", 12, Ui.SUB, false);
        d.setPadding(0, Ui.dp(this, 4), 0, Ui.dp(this, 8));
        c.addView(d);
        if (!usage) c.addView(permRow("Akses Penggunaan (Usage Access)",
                "Untuk tahu aplikasi apa yang sedang tampil di layar.",
                () -> startActivity(new Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS))));
        if (!overlayOk) c.addView(permRow("Tampil di Atas Aplikasi Lain",
                "Untuk kapsul RAM melayang saat main game.",
                () -> startActivity(new Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                        Uri.parse("package:" + getPackageName())))));
        if (!notif) c.addView(permRow("Notifikasi",
                "Untuk status Focus Mode yang sedang berjalan.",
                () -> requestPermissions(
                        new String[]{"android.permission.POST_NOTIFICATIONS"}, REQ_NOTIF)));
    }

    private LinearLayout permRow(String title, String desc, Runnable action) {
        LinearLayout row = Ui.row(this);
        row.setPadding(0, Ui.dp(this, 8), 0, Ui.dp(this, 8));
        LinearLayout col = Ui.col(this);
        col.addView(Ui.text(this, title, 13.5f, Ui.INK, true));
        col.addView(Ui.text(this, desc, 12, Ui.SUB, false));
        row.addView(col, Ui.lpWeight(1));
        TextView btn = Ui.pillButton(this, "Atur", Ui.TINT_PEACH, Ui.AMBER, 12.5f);
        btn.setOnClickListener(v -> action.run());
        row.addView(btn);
        return row;
    }

    // ---------- Aksi dashboard ----------

    void startFocusService(String targetPkg) {
        if (prefs.focusApps().isEmpty() && targetPkg == null) {
            toast("Tambahkan dulu aplikasi/game di tab Focus ya.");
            showTab(TAB_FOCUS);
            return;
        }
        if (!Apps.hasUsageAccess(this)) {
            confirm("Butuh Usage Access",
                    "Focus Mode perlu tahu aplikasi apa yang sedang tampil. Aktifkan \"Ramzy\" di layar Akses Penggunaan, lalu kembali ke sini.",
                    () -> startActivity(new Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS)));
            return;
        }
        if (Build.VERSION.SDK_INT >= 33
                && checkSelfPermission("android.permission.POST_NOTIFICATIONS")
                != PackageManager.PERMISSION_GRANTED) {
            requestPermissions(new String[]{"android.permission.POST_NOTIFICATIONS"}, REQ_NOTIF);
        }
        FocusService.start(this, targetPkg);
        prefs.setFocusServiceOn(true);
        toast(targetPkg != null
                ? "Membersihkan background, lalu membuka " + Apps.labelOf(this, targetPkg) + "…"
                : "Focus Mode siaga. Buka aplikasi fokusmu!");
        showTab(tab);
    }

    private void toggleOverlay() {
        boolean next = !prefs.overlay();
        if (next && !Settings.canDrawOverlays(this)) {
            confirm("Izin Overlay",
                    "Kapsul RAM butuh izin \"Tampil di atas aplikasi lain\".",
                    () -> startActivity(new Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                            Uri.parse("package:" + getPackageName()))));
            return;
        }
        prefs.set("overlay", next);
        toast(next ? "Overlay RAM dinyalakan (muncul saat Focus Mode aktif)."
                : "Overlay RAM dimatikan.");
        if (prefs.focusServiceOn()) FocusService.start(this, null);
    }

    /** Boost manual: pilihan Boost Cepat atau Boost Maksimal + Mode Dingin.
     *  Non-Root jujur (v4.19.4): RAM per-app tak terlihat di Android
     *  modern, boost bisa 0 target — jangan menjanjikan hentikan
     *  background/pangkas cache seolah kontrol penuh. */
    void boostNow(String keepPkg) {
        Ram r = Ram.read(this);
        float t = batteryTempC();
        boolean full = Priv.fullControl(this);
        String mode = Priv.hasRoot() ? "Root" : (full ? "Shizuku / ADB" : "Non-Root");
        String head = tr3("Mode aktif: ", "Active mode: ", "Modo activo: ") + mode
                + "\nRAM: " + r.percent + "% (" + Ram.gb(r.availBytes) + " "
                + tr3("bebas", "free", "libre") + ")"
                + (t > 0 ? "\n" + tr3("Suhu Baterai: ", "Battery temp: ",
                        "Temperatura: ")
                        + String.format(Locale.ROOT, "%.1f°C", t) : "");
        String info = head + (full
                ? tr3("\n\n• Boost + Dinginkan: hentikan background, pangkas cache, aktifkan Mode Dingin & standby hemat."
                                + "\n• Boost Performa: bebaskan RAM maksimal untuk gaming/multitasking."
                                + "\nWhitelist, keyboard, launcher & Shizuku tetap aman.",
                        "\n\n• Boost + Cool: stop background apps, trim caches, enable Cool Mode & power-saving standby."
                                + "\n• Performance Boost: free maximum RAM for gaming/multitasking."
                                + "\nWhitelist, keyboard, launcher & Shizuku stay safe.",
                        "\n\n• Boost + Enfriar: detiene fondo, recorta cache, activa Modo Frio y espera de ahorro."
                                + "\n• Boost de rendimiento: libera RAM maxima para jugar/multitarea."
                                + "\nLista blanca, teclado, lanzador y Shizuku estan seguros.")
                : tr3("\n\nMode Non-Root: RAM per-app tak terlihat di Android modern, jadi boost bisa 0 target dan tidak bisa force-stop/trim-cache seperti Shizuku/root."
                                + "\nAktifkan Shizuku/root untuk boost nyata. Whitelist, keyboard & launcher tetap aman.",
                        "\n\nNon-Root mode: per-app RAM is not visible on modern Android, so boost may find 0 targets and cannot force-stop/trim caches like Shizuku/root."
                                + "\nEnable Shizuku/root for a real boost. Whitelist, keyboard & launcher stay safe.",
                        "\n\nModo sin root: la RAM por app no es visible en Android moderno, el boost puede dar 0 objetivos y no puede forzar cierre/limpiar cache como Shizuku/root."
                                + "\nActiva Shizuku/root para un boost real. Lista blanca, teclado y lanzador estan seguros."));
        Dialogs.message(this, Lang.tr(prefs, "Boost & Pendingin HP"),
                info,
                new Dialogs.Btn(Lang.tr(prefs, "Boost + Dinginkan"),
                        Dialogs.PRIMARY, () -> doBoost(keepPkg, true)),
                new Dialogs.Btn(Lang.tr(prefs, "Boost Performa"),
                        Dialogs.NEUTRAL, () -> doBoost(keepPkg, false)),
                new Dialogs.Btn(Lang.tr(prefs, "Batal"), Dialogs.SECONDARY, null));
    }

    void doBoost(String keepPkg) {
        doBoost(keepPkg, prefs.get("cool_mode", false) || batteryTempC() >= 38.5f);
    }

    private void doBoost(String keepPkg, boolean coolMode) {
        if (!alive()) return;
        toast(coolMode ? "Boosting & mendinginkan HP..." : "Boosting maksimal...");
        if (coolMode) prefs.set("cool_mode", true);
        safeBg(() -> {
          try {
            float tempBefore = batteryTempC();
            // Mesin yang sama dengan widget/tile/Focus: target hanya yang
            // benar-benar berjalan, terurut RAM terbesar, perlindungan penuh,
            // dan angka bebas = selisih availMem terukur (bukan jumlah PSS).
            long threshold = coolMode ? 0L : prefs.boostThresholdKb();
            // Dashboard manual atas ketuk: deep, fg terdeteksi dilindungi.
            BoostEngine.Result res = BoostEngine.runManual(
                    this, prefs, keepPkg, coolMode, threshold, true);
            Priv.BoostReport rep = res.report;
            if (rep == null) return;
            RamzyWidgetProvider.updateAll(this);
            // Confetti HANYA bila ada yang benar-benar dihentikan;
            // skipped/0 target/shell gagal tidak dirayakan (v4.19.4).
            if (!res.skipped && rep.stopped > 0) showConfetti();
            String log = (coolMode ? "Boost & Dingin" : "Boost") + " [" + rep.modeLabel + "]: "
                    + BoostEngine.resultText(prefs, res)
                    + (rep.retried > 0 ? tr3(" • " + rep.retried + " bandel di-retry",
                            " • " + rep.retried + " stubborn retried",
                            " • " + rep.retried + " rebeldes reintentadas") : "")
                    + (rep.trimmedCaches ? " • Cache dibersihkan" : "")
                    + (rep.droppedKernelCaches ? " • Kernel drop_caches" : "")
                    + (tempBefore > 0 ? String.format(Locale.ROOT, " • %.1f°C", tempBefore) : "");
            prefs.setLastLog(log);
            ui.post(() -> {
                toast(log);
                if (tab == TAB_DASH) showTab(TAB_DASH);
                else reloadApps();
                if (coolMode && !Priv.fullControl(this) && tempBefore >= 39.5f) {
                    android.os.PowerManager pm = (android.os.PowerManager) getSystemService(POWER_SERVICE);
                    if (pm != null && !pm.isPowerSaveMode()) {
                        confirm("HP masih hangat (" + String.format(Locale.ROOT, "%.1f°C", tempBefore) + ")",
                                "Di mode Non-Root, mengaktifkan Penghemat Baterai sistem membantu menurunkan clock CPU & sinkronisasi agar cepat dingin. Buka Pengaturan Baterai?",
                                () -> {
                                    try { startActivity(new Intent(Settings.ACTION_BATTERY_SAVER_SETTINGS)); }
                                    catch (Exception ignored) {}
                                });
                    }
                }
            });
          } catch (Throwable ignored) { }
        });
    }

    // ================= Task Manager =================

    private Runnable taskTick = null;
    private int taskShown = 60;
    private String wlSearch = "";
    private String wlFilter = "all";
    private int wlShown = 60;
    private Runnable wlSearchTask = null;

    private void buildWhitelistPage(LinearLayout page) {
        page.addView(screenTitle(tr3("Whitelist", "Whitelist", "Lista blanca")));
        page.addView(Ui.text(this, tr3(
                "Semua aplikasi terpasang. Ketuk untuk whitelist agar aman dari boost & End Task. Instan tanpa lag.",
                "All installed apps. Tap to whitelist — safe from boost & End Task. Fast & lag-free.",
                "Todas las apps instaladas. Toca para protegerlas del boost y End Task."),
                12.5f, Ui.SUB, false));

        final TextView countBadge = Ui.textW(this, "", 12f, Ui.INDIGO_DEEP, 700);
        countBadge.setBackground(Ui.rounded(Ui.TINT_CREAM, 999, this));
        countBadge.setPadding(Ui.dp(this, 12), Ui.dp(this, 4), Ui.dp(this, 12), Ui.dp(this, 4));
        LinearLayout countWrap = Ui.row(this);
        Ui.margins(countWrap, this, 0, 8, 0, 8);
        countWrap.addView(countBadge);
        page.addView(countWrap);

        final LinearLayout box = Ui.col(this);
        final LinearLayout filterHolder = Ui.col(this);
        final Runnable[] renderRef = new Runnable[1];
        renderRef[0] = () -> {
            filterHolder.removeAllViews();
            String fAll = tr3("Semua", "All", "Todo");
            String fWl = tr3("Whitelist", "Whitelisted", "Protegidas");
            String fUser = tr3("Non-Sistem", "User Apps", "Usuario");
            String fSys = tr3("Sistem", "System", "Sistema");
            String activeLabel = "wl".equals(wlFilter) ? fWl
                    : ("user".equals(wlFilter) ? fUser : ("sys".equals(wlFilter) ? fSys : fAll));
            filterHolder.addView(chipRow(new String[]{fAll, fWl, fUser, fSys}, activeLabel, pick -> {
                if (pick.equals(fWl)) wlFilter = "wl";
                else if (pick.equals(fUser)) wlFilter = "user";
                else if (pick.equals(fSys)) wlFilter = "sys";
                else wlFilter = "all";
                wlShown = 60;
                renderRef[0].run();
                populateWhitelist(box, countBadge);
            }));
        };

        page.addView(searchField(tr3("Cari nama atau package...", "Search name or package...", "Buscar nombre o paquete..."),
                wlSearch, q -> {
                    wlSearch = q;
                    wlShown = 60;
                    populateWhitelist(box, countBadge);
                }));
        page.addView(filterHolder);
        renderRef[0].run();
        page.addView(box);

        if (!appsLoaded) {
            box.addView(Ui.text(this, tr3("Memuat aplikasi...", "Loading apps...", "Cargando apps..."),
                    13, Ui.SUB, false));
            reloadApps(false);
        } else {
            populateWhitelist(box, countBadge);
        }
    }

    private void populateWhitelist(LinearLayout box, TextView countBadge) {
        box.removeAllViews();
        if (!appsLoaded) {
            box.addView(Ui.text(this, tr3("Memuat aplikasi...", "Loading apps...", "Cargando apps..."),
                    13, Ui.SUB, false));
            return;
        }
        final Set<String> wl = prefs.whitelist();
        final String q = wlSearch == null ? "" : wlSearch.trim().toLowerCase(Locale.ROOT);
        final String myPkg = getPackageName();
        final List<Apps.App> shown = new ArrayList<>();
        int totalApps = 0;
        for (Apps.App a : apps) {
            if (a.pkg.equals(myPkg)) continue;
            totalApps++;
            boolean isWl = wl.contains(a.pkg);
            if ("wl".equals(wlFilter) && !isWl) continue;
            if ("user".equals(wlFilter) && a.system) continue;
            if ("sys".equals(wlFilter) && !a.system) continue;
            if (!q.isEmpty()) {
                String lbl = a.label != null ? a.label.toLowerCase(Locale.ROOT) : "";
                String pkg = a.pkg != null ? a.pkg.toLowerCase(Locale.ROOT) : "";
                if (!lbl.contains(q) && !pkg.contains(q)) continue;
            }
            shown.add(a);
        }
        if (countBadge != null) {
            countBadge.setText(wl.size() + tr3(" terlindungi • ", " protected • ", " protegidas • ")
                    + totalApps + tr3(" aplikasi", " apps", " apps"));
        }
        shown.sort((x, y) -> {
            boolean xw = wl.contains(x.pkg), yw = wl.contains(y.pkg);
            if (xw != yw) return xw ? -1 : 1;
            if (x.system != y.system) return x.system ? 1 : -1;
            String xl = x.label != null ? x.label : "";
            String yl = y.label != null ? y.label : "";
            return xl.compareToIgnoreCase(yl);
        });
        if (shown.isEmpty()) {
            box.addView(Ui.text(this, tr3(
                    "Tidak ada aplikasi yang cocok.",
                    "No matching apps found.",
                    "No se encontraron apps."), 13, Ui.SUB, false));
            return;
        }
        final int totalFinal = totalApps;
        final String lblOn = tr3("Whitelist", "Protected", "Protegida");
        final String lblOff = tr3("Tambah", "Add", "Anadir");
        final String lblSys = tr3(" - Sistem", " - System", " - Sistema");
        int limit = Math.min(wlShown, shown.size());
        for (int i = 0; i < limit; i++) {
            final Apps.App a = shown.get(i);
            final boolean on = wl.contains(a.pkg);
            final LinearLayout row = Ui.row(this);
            row.setGravity(Gravity.CENTER_VERTICAL);
            row.setPadding(Ui.dp(this, 12), Ui.dp(this, 12), Ui.dp(this, 12), Ui.dp(this, 12));
            row.setBackground(Ui.tintedCard(on ? Ui.TINT_CREAM : Ui.TINT_GREY, 14, this));
            Ui.margins(row, this, 0, 0, 0, 8);

            final android.widget.ImageView iv = new android.widget.ImageView(this);
            iv.setLayoutParams(Ui.lp(Ui.dp(this, 40), Ui.dp(this, 40)));
            iv.setScaleType(ImageView.ScaleType.FIT_CENTER);
            final float ir = Ui.dp(this, 10);
            iv.setOutlineProvider(new android.view.ViewOutlineProvider() {
                @Override public void getOutline(View view, android.graphics.Outline outline) {
                    outline.setRoundRect(0, 0, view.getWidth(), view.getHeight(), ir);
                }
            });
            iv.setClipToOutline(true);
            iv.setTag(a.pkg);
            android.graphics.drawable.Drawable cachedIcon = a.cachedIcon();
            if (cachedIcon != null) {
                iv.setBackground(null);
                iv.setImageDrawable(cachedIcon);
            } else {
                iv.setBackground(Ui.rounded(Ui.TINT_GREY, 10, this));
                final android.content.Context appCtx = getApplicationContext();
                // Muat ikon di pool khusus agar tidak tertahan tugas berat bg executor
                safeIcon(() -> {
                    try {
                        final android.graphics.drawable.Drawable d = a.icon(appCtx);
                        if (d != null) {
                            ui.post(() -> {
                                if (a.pkg.equals(iv.getTag())) {
                                    iv.setBackground(null);
                                    iv.setImageDrawable(d);
                                }
                            });
                        }
                    } catch (Throwable ignored) { }
                });
            }
            row.addView(iv);

            LinearLayout col = Ui.col(this);
            col.setPadding(Ui.dp(this, 12), 0, Ui.dp(this, 8), 0);
            TextView title = Ui.textW(this, a.label, 14, Ui.INK, 600);
            title.setSingleLine(true);
            col.addView(title);
            TextView sub = Ui.text(this, a.pkg + (a.system ? lblSys : ""), 11, Ui.SUB, false);
            sub.setSingleLine(true);
            col.addView(sub);
            row.addView(col, Ui.lpWeight(1));

            final TextView badge = Ui.badge(this, on ? lblOn : lblOff,
                    on ? Ui.YELLOW : Ui.TINT_GREY, on ? Ui.ON_YELLOW : Ui.INK);
            row.addView(badge);

            // Toggle in-place tanpa rebuild seluruh list (bebas lag & posisi scroll tetap)
            row.setOnClickListener(v -> {
                boolean added = prefs.toggleWhitelist(a.pkg);
                row.setBackground(Ui.tintedCard(added ? Ui.TINT_CREAM : Ui.TINT_GREY, 14, this));
                badge.setText(added ? lblOn : lblOff);
                badge.setBackground(Ui.rounded(added ? Ui.YELLOW : Ui.TINT_GREY, 999, this));
                badge.setTextColor(added ? Ui.ON_YELLOW : Ui.INK);
                if (countBadge != null) {
                    countBadge.setText(prefs.whitelist().size()
                            + tr3(" terlindungi • ", " protected • ", " protegidas • ")
                            + totalFinal + tr3(" aplikasi", " apps", " apps"));
                }
            });
            box.addView(row);
        }
        if (shown.size() > limit) {
            TextView more = Ui.pillButton(this,
                    tr3("Muat lagi (", "Load more (", "Cargar mas (") + (shown.size() - limit) + ")",
                    Ui.TINT_GREY, Ui.INK, 13f);
            more.setOnClickListener(v -> {
                wlShown += 60;
                populateWhitelist(box, countBadge);
            });
            box.addView(more);
        }
            translateTree(box);
    }

    private void buildTask(LinearLayout page) {
        page.addView(screenTitle("Task Manager"));
        if (!Priv.fullControl(this)) {
            TextView warn = Ui.text(this,
                    "Mode terbatas: RAM per-aplikasi & force-stop total butuh Root atau Shizuku/Shizuku+ yang aktif. End Task tetap dicoba via kill background.",
                    12.5f, Ui.AMBER, false);
            warn.setBackground(Ui.rounded(Ui.TINT_PEACH, 14, this));
            warn.setPadding(Ui.dp(this, 12), Ui.dp(this, 12), Ui.dp(this, 12), Ui.dp(this, 12));
            Ui.margins(warn, this, 0, 0, 0, 12);
            page.addView(warn);
        }
        final LinearLayout taskListBox = Ui.col(this);
        page.addView(searchField("Cari aplikasi…", taskSearch, q -> {
            taskSearch = q;
            taskShown = 60;
            populateTaskList(taskListBox);
        LinearLayout restrictCard = card(page, 22);
        restrictCard.addView(toggleRow("Batasi Background Otomatis",
                "Setelah End Task, aplikasi dibatasi agar tidak menyala ulang sendiri.",
                prefs.autoRestrict(), v -> prefs.setAutoRestrict(v)));
        TextView endWarn = Ui.text(this, tr3(
                "End All menghentikan aplikasi non-sistem yang berjalan. Whitelist, keyboard, launcher, dan Shizuku tetap aman.",
                "End All stops running non-system apps. Whitelist, keyboard, launcher, and Shizuku stay safe.",
                "End All detiene apps no del sistema. Lista blanca, teclado, lanzador y Shizuku quedan seguros."),
                13, Ui.SUB, false);
        endWarn.setPadding(0, Ui.dp(this, 12), 0, Ui.dp(this, 8));
        restrictCard.addView(endWarn);
        TextView endAll = Ui.pillButton(this, "End All Non-System", Ui.TINT_GREY, Ui.INK, 14f);
        endAll.setPadding(Ui.dp(this, 24), Ui.dp(this, 12), Ui.dp(this, 24), Ui.dp(this, 12));
        Ui.margins(endAll, this, 0, 10, 0, 0);
        endAll.setOnClickListener(v -> confirm("End All Non-System?",
                "Semua aplikasi non-sistem yang berjalan akan dihentikan, kecuali whitelist, keyboard, launcher, Shizuku, dan aplikasi yang sedang tampil.",
                () -> doBoost(null)));
        restrictCard.addView(endAll);

        }));
        page.addView(chipRow(new String[]{"Semua", "Non-Sistem", "Sistem", "Whitelist", "Dibekukan"},
                taskFilter, f -> { taskFilter = f; taskShown = 60; showTab(TAB_TASK); }));

        if ("Whitelist".equals(taskFilter)) {
            TextView auto = Ui.pillButton(this, "Whitelist Otomatis (Chat, Alarm, Musik)",
                    Ui.TINT_SKY, Ui.INDIGO_DEEP);
            Ui.margins(auto, this, 0, 0, 0, 12);
            auto.setOnClickListener(v -> autoWhitelist());
            page.addView(auto);
        }
        page.addView(taskListBox);
        populateTaskList(taskListBox);
        // Refresh 4 dtk hanya saat tab Task terlihat & layar menyala; data
        // dimuat diam-diam lalu daftar saja yang digambar ulang (scroll tetap,
        // tidak ada rebuild tab + animasi tiap tick seperti dulu).
        if (taskTick != null) ui.removeCallbacks(taskTick);
        taskTick = new Runnable() {
            @Override public void run() {
                if (tab != TAB_TASK || taskListBox.getParent() == null) return;
                android.os.PowerManager pm =
                        (android.os.PowerManager) getSystemService(POWER_SERVICE);
                if (pm == null || pm.isInteractive()) {
                    reloadAppsQuiet(() -> {
                        if (tab == TAB_TASK && taskListBox.getParent() != null) {
                            populateTaskList(taskListBox);
                        }
                    });
                }
                ui.postDelayed(this, 4000L);
            }
        };
        ui.postDelayed(taskTick, 4000L);
    }

    private void populateTaskList(LinearLayout box) {
        box.removeAllViews();
        if (!appsLoaded) {
            box.addView(Ui.text(this, "Memuat daftar proses…", 13, Ui.SUB, false));
            return;
        }
        Set<String> wl = prefs.whitelist();
        List<Apps.App> shown = new ArrayList<>();
        String q = taskSearch.toLowerCase(Locale.ROOT);
        for (Apps.App a : apps) {
            if (a.pkg.equals(getPackageName())) continue;
            if ("Dibekukan".equals(taskFilter) && a.enabled) continue;
            if (ramKnown && !a.running && !"Whitelist".equals(taskFilter)
                    && !"Dibekukan".equals(taskFilter)) continue;
            if (!ramKnown && a.system && !"Sistem".equals(taskFilter)) continue;
            if ("Non-Sistem".equals(taskFilter) && a.system) continue;
            if ("Sistem".equals(taskFilter) && !a.system) continue;
            if ("Whitelist".equals(taskFilter) && !wl.contains(a.pkg)) continue;
            if (!q.isEmpty()
                    && !a.label.toLowerCase(Locale.ROOT).contains(q)
                    && !a.pkg.toLowerCase(Locale.ROOT).contains(q)) continue;
            shown.add(a);
        }
        TextView count = Ui.text(this, shown.size() + " proses"
                + (ramKnown ? " • diurutkan dari RAM terbesar" : " • RAM per-proses belum tersedia"),
                12, Ui.SUB, false);
        count.setPadding(Ui.dp(this, 4), 0, 0, Ui.dp(this, 12));
        box.addView(count);

        int cap = Math.min(shown.size(), taskShown);
        for (int i = 0; i < cap; i++) box.addView(taskRow(shown.get(i), wl));
        if (shown.size() > cap) {
            TextView more = Ui.pillButton(this,
                    tr3("Muat lagi (", "Load more (", "Cargar mas (") + (shown.size() - cap) + ")",
                    Ui.TINT_GREY, Ui.INK, 13f);
            more.setOnClickListener(v -> {
                taskShown += 60;
                populateTaskList(box);
            });
            box.addView(more);
        }
        if (shown.isEmpty()) {
            box.addView(emptyState("Tidak ada proses di filter ini.",
                    "Coba filter lain, atau tekan Boost RAM di Dashboard."));
        }
            translateTree(box);
    }

    private LinearLayout taskRow(Apps.App a, Set<String> wl) {
        LinearLayout row = Ui.row(this);
        row.setBackground(Ui.card(this, 18));
        row.setPadding(Ui.dp(this, 12), Ui.dp(this, 12), Ui.dp(this, 12), Ui.dp(this, 12));
        row.setLayoutParams(new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        Ui.margins(row, this, 0, 0, 0, 10);
        row.addView(appIconView(a, a.system ? Ui.TINT_GREY : Ui.TINT_SKY));

        LinearLayout col = Ui.col(this);
        col.setPadding(Ui.dp(this, 12), 0, Ui.dp(this, 8), 0);
        LinearLayout nameRow = Ui.row(this);
        TextView name = Ui.textW(this, a.label, 14, Ui.INK, 600);
        name.setSingleLine(true);
        name.setEllipsize(android.text.TextUtils.TruncateAt.END);
        nameRow.addView(name, Ui.lpWeight(1));
        TextView badge = Ui.badge(this, a.system ? "Sistem" : "Non-Sistem",
                a.system ? Ui.TINT_GREY : Ui.TINT_SKY,
                a.system ? Ui.SUB : Ui.INDIGO_DEEP);
        LinearLayout.LayoutParams blp = Ui.lp(ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT);
        blp.setMargins(Ui.dp(this, 8), 0, 0, 0);
        nameRow.addView(badge, blp);
        if (a.suspicious()) {
            TextView rb = Ui.badge(this, "Mencurigakan", Ui.TINT_ROSE, Ui.RED);
            LinearLayout.LayoutParams rlp = Ui.lp(ViewGroup.LayoutParams.WRAP_CONTENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT);
            rlp.setMargins(Ui.dp(this, 8), 0, 0, 0);
            nameRow.addView(rb, rlp);
        }
        col.addView(nameRow);
        col.addView(Ui.text(this,
                !a.enabled ? "Dibekukan • tidak bisa berjalan"
                        : (a.ramKb >= 0 ? Ram.mb(a.ramKb) : "RAM —")
                        + (a.running ? " • Berjalan" : " • Tidak berjalan")
                        + (wl.contains(a.pkg) ? " • Whitelist" : ""),
                12, Ui.SUB, false));
        if (a.enabled && a.ramKb > 0) {
            float barFrac = Math.min(1f, a.ramKb / (512f * 1024f));
            int barCol = a.ramKb >= 250 * 1024 ? Ui.CORAL : (a.ramKb >= 100 * 1024 ? Ui.YELLOW : Ui.GREEN);
            Ui.MiniBar bar = new Ui.MiniBar(this, barFrac, barCol);
            bar.setLayoutParams(new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, Ui.dp(this, 5)));
            Ui.margins(bar, this, 0, 5, 0, 0);
            col.addView(bar);
        }
        row.addView(col, Ui.lpWeight(1));

        if (!a.system) {
            LinearLayout starWrap = Ui.col(this);
            starWrap.setGravity(Gravity.CENTER);
            starWrap.setLayoutParams(Ui.lp(Ui.dp(this, 38), Ui.dp(this, 38)));
            starWrap.setClickable(true);
            Ui.touchScale(starWrap);
            starWrap.addView(Ui.icon(this, Ui.I_STAR,
                    wl.contains(a.pkg) ? Ui.ORANGE : Ui.FAINT, 20));
            starWrap.setOnClickListener(v -> {
                boolean added = prefs.toggleWhitelist(a.pkg);
                toast(added ? a.label + " masuk whitelist (aman dari boost)."
                        : a.label + " keluar dari whitelist.");
                showTab(TAB_TASK);
            });
            row.addView(starWrap);

            LinearLayout freezeWrap = Ui.col(this);
            freezeWrap.setGravity(Gravity.CENTER);
            freezeWrap.setLayoutParams(Ui.lp(Ui.dp(this, 38), Ui.dp(this, 38)));
            freezeWrap.setClickable(true);
            Ui.touchScale(freezeWrap);
            freezeWrap.addView(Ui.icon(this, Ui.I_FREEZE,
                    a.enabled ? Ui.INDIGO_DEEP : Ui.AMBER, 20));
            freezeWrap.setOnClickListener(v -> toggleFreeze(a));
            row.addView(freezeWrap);

            TextView end = Ui.pillButton(this, a.enabled ? "End Task" : "Cairkan",
                    Ui.DARK_CARD, Ui.ACCENT_ON_DARK, 12f);
            end.setMinHeight(Ui.dp(this, 36));
            end.setGravity(Gravity.CENTER);
            end.setPadding(Ui.dp(this, 12), Ui.dp(this, 8), Ui.dp(this, 12), Ui.dp(this, 8));
            Ui.margins(end, this, 2, 0, 0, 0);
            end.setOnClickListener(v -> endTask(a));
            row.addView(end);
        } else {
            LinearLayout lockWrap = Ui.col(this);
            lockWrap.setGravity(Gravity.CENTER);
            lockWrap.setLayoutParams(Ui.lp(Ui.dp(this, 38), Ui.dp(this, 38)));
            lockWrap.setClickable(true);
            lockWrap.addView(Ui.icon(this, Ui.I_LOCK, Ui.FAINT, 18));
            lockWrap.setOnClickListener(v -> toast("Proses sistem dikunci demi keamanan perangkat."));
            row.addView(lockWrap);
        }
        return row;
    }

    private void endTask(Apps.App a) {
        toast("Menghentikan " + a.label + "...");
        safeBg(() -> {
          try {
            boolean dead = Priv.forceStopVerified(this, a.pkg);
            if (prefs.autoRestrict()) Priv.restrictBackground(this, a.pkg);
            Apps.invalidateRamCache(); // End Task: buang cache dumpsys basi
            ui.post(() -> {
                if (dead) {
                    toast(a.label + " benar-benar berhenti — RAM dibebaskan.");
                } else if (!Priv.fullControl(this)) {
                    toast(a.label + " hanya dibersihkan dari cache (mode terbatas). "
                            + "Aktifkan Shizuku/Root untuk End Task total.");
                } else {
                    toast(a.label + " menyala ulang sendiri (push service). "
                            + "Sudah dibatasi background-nya; bekukan bila masih bandel.");
                }
                reloadApps();
            });
          } catch (Throwable e) {
            ui.post(() -> toast("Gagal menghentikan " + a.label + ": " + e.getMessage()));
          }
        });
    }

    private void toggleFreeze(Apps.App a) {
        if (!Priv.fullControl(this)) {
            toast("Bekukan/Cairkan butuh Root atau Shizuku/Shizuku+ aktif.");
            return;
        }
        boolean freeze = a.enabled;
        confirm(freeze ? "Bekukan " + a.label + "?" : "Cairkan " + a.label + "?",
                freeze ? "Aplikasi dibekukan total: tidak bisa berjalan, tidak makan RAM, dan ikonnya hilang dari launcher sampai dicairkan lagi di sini."
                        : "Aplikasi akan diaktifkan kembali seperti semula.",
                () -> safeBg(() -> {
                    boolean ok = false;
                    try { ok = Priv.freeze(this, a.pkg, freeze); } catch (Throwable ignored) { }
                    final boolean done = ok;
                    ui.post(() -> {
                        toast(done ? (freeze ? a.label + " dibekukan." : a.label + " dicairkan, membuka...")
                                : "Gagal " + (freeze ? "membekukan " : "mencairkan ") + a.label + ".");
                        reloadApps();
                        if (done && !freeze) {
                            Intent i = getPackageManager().getLaunchIntentForPackage(a.pkg);
                            if (i != null) startActivity(i);
                        }
                    });
                }));
    }

    // ================= DPI & Rasio Layar (ala Pixels) =================

    private static final String[][] DPI_TEMPLATES = {
            {"iPhone SE (2022)", "750", "1334", "326"},
            {"iPhone 8 Plus", "1080", "1920", "401"},
            {"iPhone X / XS", "1125", "2436", "458"},
            {"iPhone XR / 11", "828", "1792", "326"},
            {"iPhone 12 / 13 / 14", "1170", "2532", "460"},
            {"iPhone 12 / 13 Pro Max", "1284", "2778", "458"},
            {"iPhone 14 / 15 / 16 Pro", "1179", "2556", "460"},
            {"iPhone 15 / 16 Pro Max", "1290", "2796", "460"},
            {"Galaxy S24", "1080", "2340", "416"},
            {"Galaxy S24 Ultra", "1440", "3120", "505"},
            {"Pixel 8", "1080", "2400", "428"},
            {"Pixel 8 Pro", "1344", "2992", "489"},
            {"Redmi Note 13", "1080", "2400", "395"},
            {"Poco X6 / F6", "1220", "2712", "446"},
            {"ROG Phone 8", "1080", "2400", "388"},
            {"Infinix Note 40", "1080", "2436", "396"},
    };

    private boolean dpiSafe(int dpi) {
        int nativeDpi = getResources().getDisplayMetrics().densityDpi;
        return dpi >= nativeDpi * 0.72 && dpi <= nativeDpi * 1.35;
    }

    private void buildDpiCard(LinearLayout page) {
        page.addView(sectionTitle("DPI & Rasio Layar"));
        LinearLayout c = card(page, 18);
        android.util.DisplayMetrics dm = getResources().getDisplayMetrics();
        LinearLayout head = Ui.row(this);
        head.addView(iconTile(Ui.I_DISPLAY, Ui.TINT_LAV, Ui.INDIGO_DEEP, 44));
        LinearLayout hcol = Ui.col(this);
        hcol.setPadding(Ui.dp(this, 12), 0, 0, 0);
        hcol.addView(Ui.textW(this, android.os.Build.MODEL, 15, Ui.INK, 700));
        hcol.addView(Ui.text(this, "Sekarang: " + dm.widthPixels + "x" + dm.heightPixels
                + " • " + dm.densityDpi + " dpi", 12.5f, Ui.SUB, false));
        head.addView(hcol, Ui.lpWeight(1));
        c.addView(head);
        int recLow = Math.round(dm.densityDpi * 0.85f);
        int recHigh = Math.round(dm.densityDpi * 1.15f);
        TextView rec = Ui.text(this, "Rekomendasi aman untuk HP kamu: " + recLow + "-"
                + recHigh + " dpi. Template bertanda Aman berada di dekat rentang itu; "
                + "yang Ekstrem bisa bikin UI kepotong atau aplikasi crash. "
                + "Selalu bisa dikembalikan dengan tombol Reset.",
                12.5f, Ui.SUB, false);
        rec.setPadding(0, Ui.dp(this, 12), 0, Ui.dp(this, 4));
        c.addView(rec);
        for (String[] t : DPI_TEMPLATES) {
            int dpi = Integer.parseInt(t[3]);
            boolean safe = dpiSafe(dpi);
            LinearLayout row = Ui.row(this);
            row.setPadding(0, Ui.dp(this, 8), 0, Ui.dp(this, 8));
            row.setClickable(true);
            row.setOnClickListener(v -> confirmDpi(t[0],
                    Integer.parseInt(t[1]), Integer.parseInt(t[2]), dpi));
            row.addView(Ui.icon(this, t[0].startsWith("iPhone") ? Ui.I_PHONE : Ui.I_DISPLAY,
                    Ui.INDIGO_DEEP, 22));
            LinearLayout col = Ui.col(this);
            col.setPadding(Ui.dp(this, 12), 0, Ui.dp(this, 8), 0);
            TextView name = Ui.textW(this, t[0], 13.5f, Ui.INK, 600);
            name.setSingleLine(true);
            col.addView(name);
            col.addView(Ui.text(this, t[1] + "x" + t[2] + " • " + dpi + " dpi",
                    12, Ui.SUB, false));
            row.addView(col, Ui.lpWeight(1));
            row.addView(Ui.badge(this, safe ? "Aman" : "Ekstrem",
                    safe ? Ui.TINT_MINT : Ui.TINT_PEACH, safe ? Ui.GREEN : Ui.AMBER));
            c.addView(row);
        }
        TextView manualTitle = Ui.textW(this, "Manual", 14, Ui.INK, 700);
        manualTitle.setPadding(0, Ui.dp(this, 12), 0, Ui.dp(this, 8));
        c.addView(manualTitle);
        LinearLayout inputs = Ui.row(this);
        EditText dpiIn = dpiInput("DPI");
        EditText wIn = dpiInput("Lebar");
        EditText hIn = dpiInput("Tinggi");
        inputs.addView(dpiIn, Ui.lpWeight(1));
        View g1 = new View(this); g1.setLayoutParams(Ui.lp(Ui.dp(this, 8), 1));
        inputs.addView(g1);
        inputs.addView(wIn, Ui.lpWeight(1));
        View g2 = new View(this); g2.setLayoutParams(Ui.lp(Ui.dp(this, 8), 1));
        inputs.addView(g2);
        inputs.addView(hIn, Ui.lpWeight(1));
        c.addView(inputs);
        TextView applyManual = Ui.gradientButton(this, "Terapkan Manual");
        Ui.margins(applyManual, this, 0, 12, 0, 0);
        applyManual.setOnClickListener(v -> {
            try {
                int dpi = Integer.parseInt(dpiIn.getText().toString().trim());
                int w = wIn.getText().toString().trim().isEmpty() ? 0
                        : Integer.parseInt(wIn.getText().toString().trim());
                int h = hIn.getText().toString().trim().isEmpty() ? 0
                        : Integer.parseInt(hIn.getText().toString().trim());
                if (dpi < 120 || dpi > 800) { toast("DPI harus 120-800."); return; }
                if ((w != 0 && (w < 240 || w > 4320)) || (h != 0 && (h < 240 || h > 4320))) {
                    toast("Resolusi harus 240-4320."); return;
                }
                confirmDpi("Manual", w, h, dpi);
            } catch (Exception e) { toast("Isi DPI dengan angka ya."); }
        });
        c.addView(applyManual);
        TextView reset = Ui.pillButton(this, "Reset ke Bawaan HP", Ui.DARK_CARD, Ui.ACCENT_ON_DARK);
        reset.setGravity(Gravity.CENTER);
        reset.setPadding(Ui.dp(this, 12), Ui.dp(this, 12), Ui.dp(this, 12), Ui.dp(this, 12));
        Ui.margins(reset, this, 0, 10, 0, 0);
        reset.setOnClickListener(v -> applyDpi(0, 0, 0));
        c.addView(reset);
    }

    private EditText dpiInput(String hint) {
        EditText et = Ui.input(this, hint);
        et.setInputType(android.text.InputType.TYPE_CLASS_NUMBER);
        et.setSingleLine(true);
        et.setTypeface(Ui.font(this, 600));
        return et;
    }

    private void confirmDpi(String name, int w, int h, int dpi) {
        if (!Priv.fullControl(this)) {
            toast("Ubah DPI butuh Root atau Shizuku aktif.");
            return;
        }
        String warn = dpiSafe(dpi) ? ""
                : "\n\nPERINGATAN: DPI ini di luar rentang aman HP kamu. UI bisa "
                + "kepotong atau aplikasi crash. Kalau kacau, buka Ramzy dan "
                + "tekan Reset ke Bawaan HP.";
        confirm("Terapkan " + name + "?",
                (w > 0 ? "Resolusi " + w + "x" + h + ", " : "")
                        + "DPI " + dpi + ". Layar berubah seketika dan beberapa "
                        + "aplikasi mungkin restart." + warn,
                () -> applyDpi(w, h, dpi));
    }

    private void applyDpi(int w, int h, int dpi) {
        if (!Priv.fullControl(this)) {
            toast("Ubah DPI butuh Root atau Shizuku aktif.");
            return;
        }
        toast(dpi == 0 ? "Mengembalikan layar ke bawaan..." : "Menerapkan DPI " + dpi + "...");
        safeBg(() -> {
            String cmd = dpi == 0
                    ? "wm density reset; wm size reset; echo RAMZY_OK"
                    : (w > 0 && h > 0)
                    ? "wm size " + w + "x" + h + "; wm density " + dpi + "; echo RAMZY_OK"
                    : "wm density " + dpi + "; echo RAMZY_OK";
            String out = Priv.shell(this, cmd, 15);
            boolean ok = out != null && out.contains("RAMZY_OK");
            ui.post(() -> {
                toast(ok ? "Berhasil. Kalau terasa aneh, tekan Reset ya."
                        : "Gagal mengubah DPI dari shell.");
                if (ok) showSkeletonThen(this::recreate);
            });
        });
    }

    // ================= Pengaturan =================
    // Semua fitur yang tidak termasuk menu utama tinggal di sini, rapi
    // per subhalaman. Menu utama tidak mengulanginya lagi.

    String settingsPage = "main";
    private String appPickSearch = "";

    private void buildSettings(LinearLayout page) {
        switch (settingsPage) {
            case "update":
                page.addView(backRow("Pengaturan", () -> { settingsPage = "main"; showTab(TAB_MORE); }));
                LinearLayout uc = card(page, 18);
                uc.addView(Ui.textW(this, "Ramzy v" + myVersionName(), 18, Ui.INK, 800));
                uc.addView(Ui.text(this, changelogNow(), 12.5f, Ui.SUB, false));
                TextView chk = Ui.pillButton(this, tr3("Cek Update Sekarang", "Check for Updates Now", "Buscar ahora"),
                        Ui.YELLOW, Ui.ON_YELLOW, 13f);
                chk.setOnClickListener(v -> checkForUpdate(true));
                uc.addView(toggleRow(
                        tr3("Cek update otomatis", "Automatic update check",
                                "Buscar actualizaciones automaticamente"),
                        tr3("Ramzy mengecek versi baru sendiri. Matikan bila hanya mau cek manual.",
                                "Ramzy checks for new versions by itself. Turn off for manual checks only.",
                                "Ramzy busca versiones nuevas solo. Desactiva para solo manual."),
                        prefs.get("auto_update_check", true),
                        v -> prefs.set("auto_update_check", v)));
                LinearLayout.LayoutParams chkLp = new LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
                chkLp.setMargins(0, Ui.dp(this, 16), 0, 0);
                uc.addView(chk, chkLp);
                break;
            case "dpi":
                page.addView(backRow("Pengaturan", () -> { settingsPage = "main"; showTab(TAB_MORE); }));
                buildDpiCard(page);
                break;
            case "bahasa": {
                page.addView(backRow("Pengaturan", () -> { settingsPage = "main"; showTab(TAB_MORE); }));
                LinearLayout lc = card(page, 20);
                lc.addView(Ui.textW(this, tr3("Bahasa", "Language", "Idioma"), 16, Ui.INK, 800));
                TextView lSub = Ui.text(this, tr3(
                        "Pilihan manual selalu diprioritaskan di atas bahasa perangkat.",
                        "Manual selection always overrides your device language.",
                        "La seleccion manual siempre tiene prioridad sobre el dispositivo."),
                        12f, Ui.SUB, false);
                lSub.setPadding(0, Ui.dp(this, 4), 0, Ui.dp(this, 12));
                lc.addView(lSub);
                String[][] langs = {
                        {"auto", tr3("Otomatis (region perangkat)", "Automatic (device region)", "Automatico (region)")},
                        {"id", "Bahasa Indonesia"},
                        {"en", "English"},
                        {"es", "Español"}
                };
                for (int i = 0; i < langs.length; i++) {
                    final String[] L = langs[i];
                    boolean on = L[0].equals(prefs.getStr("lang", "auto"));
                    LinearLayout row = Ui.row(this);
                    row.setGravity(Gravity.CENTER_VERTICAL);
                    row.setBackground(Ui.roundedStroke(
                            on ? Ui.TINT_CREAM : Ui.TINT_GREY,
                            on ? Ui.YELLOW : Color.TRANSPARENT, on ? 1.5f : 0f, 14, this));
                    row.setPadding(Ui.dp(this, 12), Ui.dp(this, 12), Ui.dp(this, 12), Ui.dp(this, 12));
                    row.setClickable(true);
                    Ui.touchScale(row);
                    View dot = new View(this);
                    dot.setBackground(on
                            ? Ui.rounded(Ui.YELLOW, 999, this)
                            : Ui.roundedStroke(Color.TRANSPARENT, Ui.SUB, 1.5f, 999, this));
                    LinearLayout.LayoutParams dlp = Ui.lp(Ui.dp(this, 16), Ui.dp(this, 16));
                    dlp.setMargins(0, 0, Ui.dp(this, 12), 0);
                    row.addView(dot, dlp);
                    row.addView(Ui.textW(this, L[1], 13.5f, Ui.INK, on ? 700 : 500), Ui.lpWeight(1));
                    row.setOnClickListener(v -> {
                        prefs.setStr("lang", L[0]);
                        FocusService.refreshUi(this);
                        toast(tr3("Menerapkan bahasa...", "Applying language...", "Aplicando idioma..."));
                        showSkeletonThen(this::recreate);
                    });
                    LinearLayout.LayoutParams rlp = new LinearLayout.LayoutParams(
                            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
                    rlp.setMargins(0, i == 0 ? 0 : Ui.dp(this, 8), 0, 0);
                    lc.addView(row, rlp);
                }
                break;
            }
            case "whitelist":
                page.addView(backRow("Pengaturan", () -> { settingsPage = "main"; showTab(TAB_MORE); }));
                buildWhitelistPage(page);
                break;
            case "tema":
                page.addView(backRow("Pengaturan", () -> { settingsPage = "main"; showTab(TAB_MORE); }));
                buildThemeCard(page);
                break;
            case "setup":
                page.addView(backRow("Pengaturan", () -> { settingsPage = "main"; showTab(TAB_MORE); }));
                FeaturePages.buildSetupPage(this, page);
                break;
            case "backup": {
                page.addView(backRow("Pengaturan", () -> { settingsPage = "main"; showTab(TAB_MORE); }));
                LinearLayout bc = card(page, 20);
                bc.addView(Ui.textW(this, tr3("Export & Import Pengaturan",
                        "Export & Import Settings", "Exportar e importar ajustes"),
                        16, Ui.INK, 800));
                TextView bSub = Ui.text(this, tr3(
                        "Satu berkas JSON berisi whitelist, daftar fokus, tema, bahasa, grup bekukan, jadwal, dan profil. Pindah HP atau install ulang tidak mulai dari nol.",
                        "One JSON file with whitelist, focus list, theme, language, freeze groups, schedules, and profiles. Moving phones or reinstalling does not start from zero.",
                        "Un archivo JSON con lista blanca, enfoque, tema, idioma, grupos, horarios y perfiles. Cambiar de telefono no empieza de cero."),
                        12.5f, Ui.SUB, false);
                bSub.setPadding(0, Ui.dp(this, 8), 0, Ui.dp(this, 12));
                bc.addView(bSub);
                TextView exp = FeaturePages.bigButton(this,
                        tr3("Export Pengaturan", "Export Settings", "Exportar ajustes"),
                        Ui.YELLOW, Ui.ON_YELLOW);
                exp.setOnClickListener(v -> {
                    Intent i = new Intent(Intent.ACTION_CREATE_DOCUMENT)
                            .addCategory(Intent.CATEGORY_OPENABLE)
                            .setType("application/json")
                            .putExtra(Intent.EXTRA_TITLE, "ramzy-backup.json");
                    try { startActivityForResult(i, 4101); } catch (Throwable e) {
                        toast(tr3("Pemilih berkas tidak tersedia.",
                                "File picker unavailable.", "Selector no disponible."));
                    }
                });
                bc.addView(exp);
                TextView imp = FeaturePages.bigButton(this,
                        tr3("Import Pengaturan", "Import Settings", "Importar ajustes"),
                        Ui.TINT_GREY, Ui.INK);
                imp.setOnClickListener(v -> {
                    Intent i = new Intent(Intent.ACTION_OPEN_DOCUMENT)
                            .addCategory(Intent.CATEGORY_OPENABLE)
                            .setType("*/*");
                    try { startActivityForResult(i, 4102); } catch (Throwable e) {
                        toast(tr3("Pemilih berkas tidak tersedia.",
                                "File picker unavailable.", "Selector no disponible."));
                    }
                });
                bc.addView(imp, FeaturePages.fullWidth(this, 10));
                break;
            }
            case "crash": {
                page.addView(backRow("Pengaturan", () -> { settingsPage = "main"; showTab(TAB_MORE); }));
                LinearLayout cc = card(page, 20);
                cc.addView(Ui.textW(this, tr3("Crash Log Lokal", "Local Crash Log",
                        "Registro de fallos local"), 16, Ui.INK, 800));
                String log = CrashLog.read(this);
                TextView logText = Ui.text(this, log.isEmpty()
                        ? tr3("Tidak ada crash tercatat. Ramzy sehat.",
                                "No crashes recorded. Ramzy is healthy.",
                                "Sin fallos registrados. Ramzy esta sano.")
                        : log, 11, Ui.SUB, false);
                logText.setPadding(0, Ui.dp(this, 8), 0, 0);
                logText.setTextIsSelectable(true);
                cc.addView(logText);
                if (!log.isEmpty()) {
                    TextView share = FeaturePages.bigButton(this,
                            tr3("Bagikan Crash Log", "Share Crash Log", "Compartir registro"),
                            Ui.YELLOW, Ui.ON_YELLOW);
                    share.setOnClickListener(v -> {
                        Intent send = new Intent(Intent.ACTION_SEND)
                                .setType("text/plain")
                                .putExtra(Intent.EXTRA_TEXT, log);
                        try {
                            startActivity(Intent.createChooser(send,
                                    tr3("Bagikan crash log", "Share crash log",
                                            "Compartir registro")));
                        } catch (Throwable ignored) { }
                    });
                    cc.addView(share, FeaturePages.fullWidth(this, 12));
                    TextView clear = FeaturePages.bigButton(this,
                            tr3("Hapus Crash Log", "Clear Crash Log", "Borrar registro"),
                            Ui.TINT_ROSE, Ui.RED);
                    clear.setOnClickListener(v -> {
                        CrashLog.clear(this);
                        showTab(TAB_MORE);
                    });
                    cc.addView(clear, FeaturePages.fullWidth(this, 10));
                }
                break;
            }
            case "widget": {
                page.addView(backRow("Pengaturan", () -> { settingsPage = "main"; showTab(TAB_MORE); }));
                LinearLayout wc = card(page, 20);
                wc.addView(Ui.textW(this, tr3("Widget Beranda", "Home Widget", "Widget de inicio"),
                        16, Ui.INK, 800));
                TextView wSub = Ui.text(this, tr3(
                        "Satu gaya banana krem, hitam, dan kuning untuk semua ukuran. Widget 4x2 menampilkan RAM persen besar, RAM terpakai dan bebas, bar progres, status Focus, dan tombol Boost. Widget 2x2 ringkas menampilkan RAM persen dan Boost dengan gaya yang sama persis.",
                        "One banana cream, black, and yellow style for every size. The 4x2 widget shows a big RAM percent, used and free RAM, a progress bar, Focus status, and a Boost button. The compact 2x2 shows RAM percent and Boost in exactly the same style.",
                        "Un estilo banana crema, negro y amarillo para todos los tamanos. El widget 4x2 muestra el porcentaje de RAM grande, RAM usada y libre, barra de progreso, estado de Enfoque y boton Boost. El 2x2 compacto muestra el porcentaje y Boost con el mismo estilo exacto."),
                        12.5f, Ui.SUB, false);
                wSub.setPadding(0, Ui.dp(this, 8), 0, Ui.dp(this, 12));
                wc.addView(wSub);
                wc.addView(Ui.text(this, tr3(
                        "Cara menambahkan: tekan lama area kosong layar beranda, pilih Widget, cari Ramzy, lalu seret ukuran 4x2 atau 2x2 ke beranda. Di sebagian launcher: tekan lama ikon Ramzy, lalu pilih Widget.",
                        "How to add: long-press an empty spot on your home screen, choose Widgets, find Ramzy, then drag the 4x2 or 2x2 size onto your home screen. On some launchers: long-press the Ramzy icon, then choose Widgets.",
                        "Como agregarlo: mantén presionado un espacio vacio de la pantalla de inicio, elige Widgets, busca Ramzy y arrastra el tamano 4x2 o 2x2. En algunos lanzadores: mantén presionado el icono de Ramzy y elige Widgets."),
                        12.5f, Ui.INK, false));
                TextView wNote = Ui.text(this, tr3(
                        "Boost dari widget menghormati whitelist, keyboard, launcher, Shizuku, dan aplikasi yang sedang tampil. Angka RAM bebas yang ditampilkan adalah hasil ukur sebelum dan sesudah, bukan perkiraan. Widget menyegarkan diri tiap 30 menit dan setelah Boost atau Focus berubah, tanpa polling boros baterai. Ketuk badan widget untuk membuka Ramzy.",
                        "Widget Boost respects your whitelist, keyboard, launcher, Shizuku, and the app on screen. The free RAM number shown is measured before and after, not an estimate. The widget refreshes every 30 minutes and after Boost or Focus changes, with no battery-hungry polling. Tap the widget body to open Ramzy.",
                        "El Boost del widget respeta tu lista blanca, teclado, lanzador, Shizuku y la app en pantalla. El numero de RAM libre mostrado se mide antes y despues, no es una estimacion. El widget se actualiza cada 30 minutos y tras cambios de Boost o Enfoque, sin sondeo que gaste bateria. Toca el widget para abrir Ramzy."),
                        12f, Ui.SUB, false);
                wNote.setPadding(0, Ui.dp(this, 12), 0, 0);
                wc.addView(wNote);
                TextView pinBtn = Ui.pillButton(this,
                        tr3("Tambahkan Widget 4x2", "Add 4x2 Widget", "Agregar widget 4x2"),
                        Ui.YELLOW, Ui.ON_YELLOW, 13.5f);
                pinBtn.setGravity(Gravity.CENTER);
                LinearLayout.LayoutParams pinLp = new LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
                pinLp.setMargins(0, Ui.dp(this, 12), 0, 0);
                pinBtn.setOnClickListener(v -> requestPinWidget());
                wc.addView(pinBtn, pinLp);
                break;
            }
            default:
                page.addView(screenTitle("Pengaturan"));
                settingsGroup(page, tr3("Tampilan", "Appearance", "Apariencia"),
                        settingsRow(Ui.I_SUN, "Tema Tampilan",
                                "Sistem, terang krim, atau gelap hitam logo", "tema"),
                        settingsRow(Ui.I_GEAR, tr3("Bahasa", "Language", "Idioma"),
                                tr3("Otomatis ikut region, Indonesia, English, Espanol",
                                    "Auto by region, Indonesian, English, Espanol",
                                    "Automatico por region, indonesio, ingles, espanol"),
                                "bahasa"),
                        settingsRow(Ui.I_GRID, tr3("Widget Beranda", "Home Widget",
                                        "Widget de inicio"),
                                tr3("RAM persen + Boost sekali ketuk, warna ikut tema",
                                    "RAM percent + one-tap Boost, colors follow theme",
                                    "RAM en porcentaje + Boost de un toque"), "widget"));
                settingsGroup(page, tr3("Aplikasi & izin", "Apps & permissions",
                                "Apps y permisos"),
                        settingsRow(Ui.I_SHIELD, tr3("Whitelist", "Whitelist", "Lista blanca"),
                                tr3("Semua aplikasi terpasang, pilih yang aman dari boost",
                                    "All installed apps, pick ones safe from boost",
                                    "Todas las apps, elige las seguras"), "whitelist"),
                        settingsRow(Ui.I_DISPLAY, "DPI & Rasio Layar",
                                "Template iPhone/Android, manual, rekomendasi aman", "dpi"),
                        settingsRow(Ui.I_CHECK, tr3("Setup & Izin", "Setup & Permissions",
                                        "Configuracion y permisos"),
                                tr3("Shizuku, Usage Access, Overlay + pulihkan efek",
                                    "Shizuku, Usage Access, Overlay + restore effects",
                                    "Shizuku, Usage Access, Overlay + restaurar"),
                                "setup"));
                settingsGroup(page, tr3("Data & diagnostik", "Data & diagnostics",
                                "Datos y diagnostico"),
                        settingsRow(Ui.I_DOWNLOAD, tr3("Export & Import", "Export & Import",
                                        "Exportar e importar"),
                                tr3("Cadangkan pengaturan ke satu berkas JSON",
                                    "Back up settings to one JSON file",
                                    "Respalda ajustes en un JSON"), "backup"),
                        settingsRow(Ui.I_ALERT, tr3("Crash Log", "Crash Log",
                                        "Registro de fallos"),
                                tr3("Catatan error terakhir, hanya di HP ini",
                                    "Last error record, only on this phone",
                                    "Ultimo error, solo en este telefono"), "crash"),
                        settingsRow(Ui.I_REFRESH, "Cek Update",
                                "Versi terpasang, changelog, update tersedia", "update"));
                page.addView(sectionTitle(tr3("Dukungan", "Support", "Apoyo")));

                // Kartu Support Kreator / Donasi Saweria dengan logo Saweria
                LinearLayout donateCard = card(page, 20);
                LinearLayout dTop = Ui.row(this);
                dTop.setGravity(Gravity.CENTER_VERTICAL);
                Ui.SaweriaLogoView sawLogo = new Ui.SaweriaLogoView(this);
                sawLogo.setLayoutParams(Ui.lp(Ui.dp(this, 44), Ui.dp(this, 44)));
                dTop.addView(sawLogo);
                LinearLayout dCol = Ui.col(this);
                dCol.setPadding(Ui.dp(this, 12), 0, 0, 0);
                dCol.addView(Ui.textW(this, tr3("Support Kreator", "Support Creator", "Apoya al creador"), 15, Ui.INK, 800));
                dCol.addView(Ui.text(this, tr3(
                        "Donasi sukarela via Saweria untuk mendukung pengembangan Ramzy. Semua fitur tetap 100% gratis.",
                        "Voluntary support via Saweria to help keep Ramzy evolving. All features remain 100% free.",
                        "Apoyo voluntario por Saweria para seguir mejorando Ramzy. Todo sigue 100% gratis."),
                        11.5f, Ui.SUB, false));
                dTop.addView(dCol, Ui.lpWeight(1));
                donateCard.addView(dTop);

                LinearLayout sawBtn = Ui.row(this);
                sawBtn.setGravity(Gravity.CENTER);
                sawBtn.setBackground(Ui.roundedStroke(Color.parseColor("#FAAD14"), Color.argb(40, 0, 0, 0), 1f, 14, this));
                sawBtn.setPadding(Ui.dp(this, 12), Ui.dp(this, 11), Ui.dp(this, 12), Ui.dp(this, 11));
                Ui.margins(sawBtn, this, 0, 12, 0, 0);
                sawBtn.setClickable(true);
                sawBtn.setFocusable(true);
                Ui.touchScale(sawBtn);
                Ui.SaweriaLogoView sawBtnIcon = new Ui.SaweriaLogoView(this);
                sawBtnIcon.setLayoutParams(Ui.lp(Ui.dp(this, 22), Ui.dp(this, 22)));
                sawBtn.addView(sawBtnIcon);
                TextView sawTxt = Ui.textW(this, tr3("Dukung di Saweria", "Support on Saweria", "Apoyar en Saweria"), 13.5f, Color.parseColor("#1A1A1A"), 800);
                sawTxt.setPadding(Ui.dp(this, 8), 0, 0, 0);
                sawBtn.addView(sawTxt);
                sawBtn.setOnClickListener(v -> {
                    try {
                        startActivity(new Intent(Intent.ACTION_VIEW,
                                Uri.parse("https://saweria.co/MHFADev")));
                    } catch (Exception e) {
                        toast("https://saweria.co/MHFADev");
                    }
                });
                donateCard.addView(sawBtn, new LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

                LinearLayout about = card(page, 18);
                LinearLayout arow = Ui.row(this);
                arow.addView(mascotView(44, 12));
                LinearLayout acol = Ui.col(this);
                acol.setPadding(Ui.dp(this, 12), 0, 0, 0);
                acol.addView(Ui.textW(this, "Ramzy", 15, Ui.INK, 700));
                acol.addView(Ui.text(this, "RAM Manager & Focus Mode • "
                        + Priv.androidVersion(), 12, Ui.SUB, false));
                arow.addView(acol, Ui.lpWeight(1));
                about.addView(arow);
                TextView lic = Ui.text(this, tr3(
                        "Lisensi: Ramzy GPL-3.0. Shizuku oleh RikkaApps (Apache-2.0). Font Plus Jakarta Sans (SIL Open Font License 1.1).",
                        "Licenses: Ramzy GPL-3.0. Shizuku by RikkaApps (Apache-2.0). Plus Jakarta Sans font (SIL Open Font License 1.1).",
                        "Licencias: Ramzy GPL-3.0. Shizuku de RikkaApps (Apache-2.0). Fuente Plus Jakarta Sans (SIL OFL 1.1)."),
                        11.5f, Ui.SUB, false);
                lic.setPadding(0, Ui.dp(this, 12), 0, 0);
                lic.setLineSpacing(0, 1.15f);
                about.addView(lic);
                break;
        }
    }

    /** Minta launcher memasang widget 4x2 (Android 8+ bila launcher mendukung). */
    private void requestPinWidget() {
        try {
            android.appwidget.AppWidgetManager mgr =
                    android.appwidget.AppWidgetManager.getInstance(this);
            if (mgr != null && Build.VERSION.SDK_INT >= 26 && mgr.isRequestPinAppWidgetSupported()) {
                boolean ok = mgr.requestPinAppWidget(
                        new android.content.ComponentName(this, RamzyWidgetProvider.class), null, null);
                toast(ok ? tr3("Ikuti petunjuk launcher untuk memasang widget.",
                                "Follow your launcher prompts to place the widget.",
                                "Sigue las indicaciones del lanzador para colocar el widget.")
                        : tr3("Launcher tidak mendukung pasang langsung. Tekan lama layar beranda, pilih Widget, cari Ramzy.",
                                "Your launcher does not support direct pinning. Long-press your home screen, choose Widgets, find Ramzy.",
                                "Tu lanzador no admite fijado directo. Mantén presionada la pantalla de inicio, elige Widgets y busca Ramzy."));
                return;
            }
        } catch (Throwable ignored) { }
        toast(tr3("Tekan lama layar beranda, pilih Widget, cari Ramzy.",
                "Long-press your home screen, choose Widgets, find Ramzy.",
                "Mantén presionada la pantalla de inicio, elige Widgets y busca Ramzy."));
    }

    LinearLayout settingsRow(String icon, String title, String desc, String target) {
        LinearLayout row = Ui.row(this);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setMinimumHeight(Ui.dp(this, 56));
        row.setPadding(0, Ui.dp(this, 8), 0, Ui.dp(this, 8));
        row.setClickable(true);
        Ui.touchScale(row);
        row.setOnClickListener(v -> { settingsPage = target; showTab(TAB_MORE); });
        row.addView(iconTile(icon, Ui.TINT_GREY, Ui.INDIGO_DEEP, 40));
        LinearLayout col = Ui.col(this);
        col.setPadding(Ui.dp(this, 12), 0, Ui.dp(this, 12), 0);
        TextView t = Ui.textW(this, title, 16, Ui.INK, 600);
        t.setSingleLine(true);
        t.setEllipsize(android.text.TextUtils.TruncateAt.END);
        col.addView(t);
        TextView d = Ui.text(this, desc, 13, Ui.SUB, false);
        d.setSingleLine(true);
        d.setEllipsize(android.text.TextUtils.TruncateAt.END);
        col.addView(d);
        row.addView(col, Ui.lpWeight(1));
        row.addView(Ui.icon(this, Ui.I_CHEV_R, Ui.FAINT, 22));
        return row;
    }

    /** Grup pengaturan: judul seksi + satu kartu list ber-divider. */
    void settingsGroup(LinearLayout page, String title, LinearLayout... rows) {
        page.addView(sectionTitle(title));
        LinearLayout g = card(page, 20);
        g.setPadding(Ui.dp(this, 16), Ui.dp(this, 8), Ui.dp(this, 16), Ui.dp(this, 8));
        for (int i = 0; i < rows.length; i++) {
            if (i > 0) g.addView(divider());
            g.addView(rows[i]);
        }
    }

    LinearLayout backRow(String label, Runnable onBack) {
        LinearLayout row = Ui.row(this);
        row.setPadding(0, Ui.dp(this, 4), 0, Ui.dp(this, 12));
        LinearLayout pill = Ui.row(this);
        pill.setGravity(Gravity.CENTER_VERTICAL);
        pill.setMinimumHeight(Ui.dp(this, 48));
        pill.setBackground(Ui.rounded(Ui.TINT_GREY, 999, this));
        pill.setPadding(Ui.dp(this, 12), Ui.dp(this, 8), Ui.dp(this, 16), Ui.dp(this, 8));
        pill.setClickable(true);
        Ui.touchScale(pill);
        pill.setOnClickListener(v -> onBack.run());
        pill.addView(Ui.icon(this, Ui.I_CHEV_L, Ui.INK, 16));
        TextView txt = Ui.textW(this, label, 14, Ui.INK, 700);
        txt.setPadding(Ui.dp(this, 8), 0, 0, 0);
        pill.addView(txt);
        row.addView(pill);
        return row;
    }

    private void buildThemeCard(LinearLayout page) {
        page.addView(sectionTitle("Tema & Gaya Tampilan"));
        LinearLayout c = card(page, 22);
        c.addView(Ui.textW(this, "Mode Kecerahan", 13, Ui.INK, 700));
        String themeNow = prefs.themeMode() == 1 ? "Terang"
                : prefs.themeMode() == 2 ? "Gelap" : "Sistem";
        c.addView(chipRow(new String[]{"Sistem", "Terang", "Gelap"}, themeNow, name -> {
            prefs.setThemeMode("Terang".equals(name) ? 1 : "Gelap".equals(name) ? 2 : 0);
            RamzyWidgetProvider.updateAll(this);
            showSkeletonThen(this::recreate);
        }));

        c.addView(Ui.textW(this, "12 Palet Warna", 13, Ui.INK, 700));
        c.addView(themeSwatchRow(prefs.themeId(), id -> {
            prefs.setThemeId(id);
            RamzyWidgetProvider.updateAll(this);
            showSkeletonThen(this::recreate);
        }));

        c.addView(Ui.textW(this, tr3("Liquid Glass (opsional)",
                "Liquid Glass (optional)", "Cristal liquido (opcional)"), 13, Ui.INK, 700));
        c.addView(Ui.text(this, tr3(
                "Efek kaca transparan di kartu, chip, dan navigasi. Bawaan mati; nyalakan bila suka. Tetap ringan dan terbaca di mode terang maupun gelap.",
                "Translucent glass on cards, chips, and navigation. Off by default; turn it on if you like it. Stays light and readable in light or dark mode.",
                "Efecto de cristal translucido en tarjetas, chips y navegacion. Desactivado por defecto; activalo si te gusta. Sigue siendo ligero y legible en modo claro u oscuro."),
                12, Ui.SUB, false));
        LinearLayout glassToggle = toggleRow(tr3("Aktifkan Liquid Glass",
                        "Enable Liquid Glass", "Activar cristal liquido"),
                tr3("Matikan untuk tampilan Bento solid yang lebih hemat.",
                        "Turn off for the lighter solid Bento look.",
                        "Desactiva para el aspecto Bento solido mas ligero."),
                prefs.glassStyle(), on -> {
                    prefs.setGlassStyle(on);
                    RamzyWidgetProvider.updateAll(this);
                    showSkeletonThen(this::recreate);
                });
        Ui.margins(glassToggle, this, 0, 4, 0, 10);
        c.addView(glassToggle);

        c.addView(Ui.textW(this, "Ukuran UI", 13, Ui.INK, 700));
        c.addView(Ui.text(this, "Kecil muat banyak, Besar enak dibaca. Berlaku ke seluruh aplikasi.",
                12, Ui.SUB, false));
        String scaleNow = prefs.uiScale() < 0.95f ? "Kecil" : prefs.uiScale() > 1.05f ? "Besar" : "Medium";
        c.addView(chipRow(new String[]{"Kecil", "Medium", "Besar"}, scaleNow, name -> {
            prefs.setUiScale("Kecil".equals(name) ? 0.88f : "Besar".equals(name) ? 1.15f : 1f);
            showSkeletonThen(this::recreate);
        }));

        TextView replay = Ui.pillButton(this, "Putar Ulang Intro & Setup Awal", Ui.TINT_CREAM, Ui.INDIGO_DEEP);
        Ui.margins(replay, this, 0, 8, 0, 0);
        replay.setOnClickListener(v -> {
            onboardStep = 0;
            showSplashAndOnboarding(true);
        });
        c.addView(replay);
    }

    private HorizontalScrollView themeSwatchRow(int activeId, java.util.function.Consumer<Integer> onPick) {
        LinearLayout row = Ui.row(this);
        row.setPadding(0, Ui.dp(this, 8), 0, Ui.dp(this, 12));
        for (int i = 0; i < Ui.THEME_NAMES.length; i++) {
            final int id = i;
            boolean on = i == activeId;
            LinearLayout pill = Ui.row(this);
            pill.setBackground(Ui.rounded(on ? Ui.DARK_CARD : Ui.TINT_GREY, 999, this));
            pill.setPadding(Ui.dp(this, 12), Ui.dp(this, 8), Ui.dp(this, 12), Ui.dp(this, 8));
            pill.setClickable(true);
            Ui.touchScale(pill);
            pill.setOnClickListener(v -> onPick.accept(id));

            View dot = new View(this);
            android.graphics.drawable.GradientDrawable dg = Ui.rounded(Ui.THEME_ACCENTS[i], 999, this);
            dg.setStroke(Math.max(1, Ui.dp(this, 1f)), Color.argb(120, 255, 255, 255));
            dot.setBackground(dg);
            dot.setLayoutParams(Ui.lp(Ui.dp(this, 14), Ui.dp(this, 14)));
            pill.addView(dot);

            TextView lbl = Ui.textW(this, Ui.THEME_NAMES[i], 12, on ? Ui.ACCENT_ON_DARK : Ui.INK, 700);
            lbl.setPadding(Ui.dp(this, 8), 0, 0, 0);
            lbl.setSingleLine(true);
            pill.addView(lbl);

            LinearLayout.LayoutParams lp = Ui.lp(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            lp.setMargins(0, 0, Ui.dp(this, 8), 0);
            row.addView(pill, lp);
        }
        HorizontalScrollView hsv = new HorizontalScrollView(this);
        hsv.setHorizontalScrollBarEnabled(false);
        hsv.addView(row);
        return hsv;
    }

    // ================= Splash, Intro Scroll Vertikal & Support Kreator =================
    private boolean introPrivacyAccepted = false;
    private Runnable introPermRefresh = null;

    private String appLang() {
        return Ui.appLang(prefs);
    }
    private boolean isIdLang() { return "id".equals(appLang()); }
    private String tr(String id, String en) { return isIdLang() ? id : ("es".equals(appLang()) ? Lang.tr(prefs, id) : en); }
    private void translateTree(View v) {
        Lang.translateTree(prefs, v);
    }
    String tr3(String id, String en, String es) {
        String l = appLang();
        return "id".equals(l) ? id : ("es".equals(l) ? es : en);
    }

    private String displayVersion() {
        String v = myVersionName();
        return (v == null || v.isEmpty() || "?".equals(v) || "1.0.0".equals(v)) ? "4.19.5" : v;
    }

    private void showSplashAndOnboarding(boolean forceOnboarding) {
        if (rootStack == null) return;
        if (splashOverlay != null) rootStack.removeView(splashOverlay);

        splashOverlay = new FrameLayout(this);
        splashOverlay.setClickable(true);
        splashOverlay.addView(new Ui.AmbientBgView(this), new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        LinearLayout center = Ui.col(this);
        center.setGravity(Gravity.CENTER);
        center.setPadding(Ui.dp(this, 32), Ui.dp(this, 32), Ui.dp(this, 32), Ui.dp(this, 32));

        ImageView logo = mascotView(96, 28);
        logo.setScaleX(0.55f);
        logo.setScaleY(0.55f);
        logo.setAlpha(0f);
        center.addView(logo);

        TextView title = Ui.textW(this, "Ramzy", 32, Ui.INK, 800);
        title.setGravity(Gravity.CENTER);
        title.setPadding(0, Ui.dp(this, 16), 0, Ui.dp(this, 4));
        title.setAlpha(0f);
        title.setTranslationY(Ui.dp(this, 10));
        center.addView(title);

        TextView sub = Ui.textW(this, "RAM Manager & Focus Engine", 13, Ui.SUB, 600);
        sub.setGravity(Gravity.CENTER);
        sub.setAlpha(0f);
        sub.setTranslationY(Ui.dp(this, 10));
        center.addView(sub);

        splashOverlay.addView(center, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        rootStack.addView(splashOverlay, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        logo.animate().scaleX(1f).scaleY(1f).alpha(1f).setDuration(400)
                .setInterpolator(new android.view.animation.OvershootInterpolator(1.25f)).start();
        title.animate().alpha(1f).translationY(0f).setStartDelay(100).setDuration(280)
                .setInterpolator(new android.view.animation.DecelerateInterpolator()).start();
        sub.animate().alpha(1f).translationY(0f).setStartDelay(150).setDuration(280)
                .setInterpolator(new android.view.animation.DecelerateInterpolator()).start();

        boolean needOnboard = forceOnboarding || !prefs.get("intro_v2_done", false);
        ui.postDelayed(() -> {
            if (splashOverlay == null) return;
            if (!needOnboard) {
                splashOverlay.animate().alpha(0f).scaleX(1.04f).scaleY(1.04f).setDuration(260)
                        .setInterpolator(new android.view.animation.DecelerateInterpolator())
                        .withEndAction(() -> {
                            if (splashOverlay != null && rootStack != null) {
                                rootStack.removeView(splashOverlay);
                                splashOverlay = null;
                            }
                        }).start();
            } else {
                introPrivacyAccepted = prefs.get("privacy_accepted", false);
                renderOnboardingStep();
            }
        }, forceOnboarding ? 450 : 700);
    }

    private void renderOnboardingStep() {
        if (splashOverlay == null) return;
        splashOverlay.removeAllViews();
        splashOverlay.setAlpha(1f);
        splashOverlay.setBackgroundColor(Ui.BG);

        ScrollView sc = new ScrollView(this);
        sc.setVerticalScrollBarEnabled(true);
        sc.setFillViewport(true);
        sc.setOnApplyWindowInsetsListener((v, insets) -> {
            v.setPadding(Ui.dp(this, 16), insets.getSystemWindowInsetTop() + Ui.dp(this, 12),
                    Ui.dp(this, 18), insets.getSystemWindowInsetBottom() + Ui.dp(this, 24));
            return insets;
        });
        sc.setPadding(Ui.dp(this, 16), Ui.dp(this, 24), Ui.dp(this, 16), Ui.dp(this, 24));

        LinearLayout stack = Ui.col(this);
        int minSectionH = Math.max(Ui.dp(this, 560),
                getResources().getDisplayMetrics().heightPixels - Ui.dp(this, 92));

        // ================= LANGKAH 1: RINGKASAN REAL-TIME + FITUR AKTIF =================
        LinearLayout sec1 = Ui.col(this);
        sec1.setMinimumHeight(minSectionH);
        sec1.setGravity(Gravity.CENTER_VERTICAL);
        sec1.setPadding(Ui.dp(this, 4), Ui.dp(this, 8), Ui.dp(this, 4), Ui.dp(this, 16));

        LinearLayout heroIntro = Ui.col(this);
        heroIntro.setGravity(Gravity.CENTER_HORIZONTAL);
        heroIntro.setBackground(Ui.card(this, 26));
        heroIntro.setPadding(Ui.dp(this, 24), Ui.dp(this, 24), Ui.dp(this, 24), Ui.dp(this, 24));

        TextView step1 = Ui.badge(this, tr("Langkah 1 dari 3", "Step 1 of 3"), Ui.TINT_CREAM, Ui.INDIGO_DEEP);
        Ui.margins(step1, this, 0, 0, 0, 14);
        heroIntro.addView(step1);

        ImageView appLogo = mascotView(88, 26);
        heroIntro.addView(appLogo);

        TextView appTitle = Ui.textW(this, "Ramzy", 28, Ui.INK, 800);
        appTitle.setGravity(Gravity.CENTER);
        appTitle.setPadding(0, Ui.dp(this, 12), 0, Ui.dp(this, 4));
        heroIntro.addView(appTitle);

        heroIntro.addView(Ui.badge(this, "v" + displayVersion() + " • " + tr("Gratis & Lokal", "Free & Local"),
                Ui.YELLOW, Ui.ON_YELLOW));

        TextView appDesc = Ui.text(this, tr(
                "Pengelola RAM ringan, Focus Mode anti-gangguan, dan utilitas perangkat untuk Non-Root, Shizuku, maupun Root.",
                "Lightweight RAM manager, distraction-free Focus Mode, and device utilities for Non-Root, Shizuku, and Root."),
                13.5f, Ui.SUB, false);
        appDesc.setGravity(Gravity.CENTER);
        appDesc.setPadding(0, Ui.dp(this, 12), 0, Ui.dp(this, 12));
        heroIntro.addView(appDesc);

        // Snapshot perangkat REAL-TIME
        Ram liveRam = Ram.read(this);
        LinearLayout liveBox = Ui.row(this);
        liveBox.setBackground(Ui.darkCard(this, 18));
        liveBox.setPadding(Ui.dp(this, 12), Ui.dp(this, 12), Ui.dp(this, 12), Ui.dp(this, 12));
        Ui.margins(liveBox, this, 0, 0, 0, 12);

        LinearLayout l1 = Ui.col(this); l1.setGravity(Gravity.CENTER);
        l1.addView(Ui.textW(this, liveRam.percent + "%", 18, Ui.ACCENT_ON_DARK, 800));
        l1.addView(Ui.text(this, tr("RAM Saat Ini", "Live RAM"), 10.5f, Ui.DARK_SUB, false));
        liveBox.addView(l1, Ui.lpWeight(1));

        LinearLayout l2 = Ui.col(this); l2.setGravity(Gravity.CENTER);
        l2.addView(Ui.textW(this, Ram.gb(liveRam.availBytes), 14, Color.WHITE, 700));
        l2.addView(Ui.text(this, tr("Tersedia", "Available"), 10.5f, Ui.DARK_SUB, false));
        liveBox.addView(l2, Ui.lpWeight(1));

        LinearLayout l3 = Ui.col(this); l3.setGravity(Gravity.CENTER);
        l3.addView(Ui.textW(this, Priv.fullControl(this) ? Priv.modeLabel(this) : "Non-Root", 13.5f, Color.WHITE, 700));
        l3.addView(Ui.text(this, tr("Akses Aktif", "Access Mode"), 10.5f, Ui.DARK_SUB, false));
        liveBox.addView(l3, Ui.lpWeight(1));

        heroIntro.addView(liveBox, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        // Daftar fitur HANYA yang benar-benar ada saat ini
        LinearLayout featBox = Ui.col(this);
        featBox.setBackground(Ui.tintedCard(Ui.TINT_CREAM, 16, this));
        featBox.setPadding(Ui.dp(this, 12), Ui.dp(this, 12), Ui.dp(this, 12), Ui.dp(this, 12));
        featBox.addView(Ui.textW(this, tr("Fitur yang siap dipakai", "Features ready to use"), 12.5f, Ui.INK, 700));
        featBox.addView(Ui.text(this, tr(
                "• Dashboard RAM real-time & Boost Dual-Engine (tombol petir di tengah nav)\n"
                + "• Task Manager: urut RAM terbesar, End Task, Freeze, dan Whitelist\n"
                + "• Focus Mode: jaga hanya aplikasi yang sedang dibuka di layar\n"
                + "• Utilitas: Keamanan lokal, Cas & Panas, Hapus Bawaan HP, dan DPI",
                "• Real-time RAM Dashboard & Dual-Engine Boost (center bolt button)\n"
                + "• Task Manager: sort by RAM, End Task, Freeze, and Whitelist\n"
                + "• Focus Mode: keep only the active foreground app protected\n"
                + "• Utilities: Local Security, Charge & Thermal, Debloater, and DPI"),
                12f, Ui.SUB, false));
        heroIntro.addView(featBox, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        sec1.addView(heroIntro);

        final LinearLayout sec2 = Ui.col(this);
        final LinearLayout sec3 = Ui.col(this);

        TextView scrollCue1 = Ui.pillButton(this, tr("Lanjut ke Privasi", "Continue to Privacy"),
                Ui.DARK_CARD, Ui.ACCENT_ON_DARK, 13.5f);
        scrollCue1.setGravity(Gravity.CENTER);
        scrollCue1.setPadding(Ui.dp(this, 16), Ui.dp(this, 12), Ui.dp(this, 16), Ui.dp(this, 12));
        Ui.margins(scrollCue1, this, 0, 14, 0, 0);
        scrollCue1.setOnClickListener(v -> sc.smoothScrollTo(0, sec2.getTop()));
        sec1.addView(scrollCue1, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        stack.addView(sec1);

        // ================= LANGKAH 2: PRIVASI & TRANSPARANSI =================
        sec2.setMinimumHeight(minSectionH);
        sec2.setGravity(Gravity.CENTER_VERTICAL);
        sec2.setPadding(Ui.dp(this, 4), Ui.dp(this, 16), Ui.dp(this, 4), Ui.dp(this, 16));

        LinearLayout privCard = Ui.col(this);
        privCard.setBackground(Ui.card(this, 26));
        privCard.setPadding(Ui.dp(this, 24), Ui.dp(this, 24), Ui.dp(this, 24), Ui.dp(this, 24));

        TextView step2 = Ui.badge(this, tr("Langkah 2 dari 3", "Step 2 of 3"), Ui.TINT_MINT, Ui.GREEN);
        Ui.margins(step2, this, 0, 0, 0, 12);
        privCard.addView(step2);

        LinearLayout privHead = Ui.row(this);
        privHead.addView(iconTile(Ui.I_SHIELD, Ui.TINT_MINT, Ui.GREEN, 42));
        LinearLayout phCol = Ui.col(this);
        phCol.setPadding(Ui.dp(this, 12), 0, 0, 0);
        phCol.addView(Ui.textW(this, tr("Privasi & Transparansi", "Privacy & Transparency"), 19, Ui.INK, 800));
        phCol.addView(Ui.text(this, tr3("Data lokal, internet seperlunya", "Local data, internet only when needed", "Datos locales, internet solo si hace falta"), 12, Ui.SUB, false));
        privHead.addView(phCol, Ui.lpWeight(1));
        privCard.addView(privHead);

        TextView privBody = Ui.text(this, tr3(
                "Data Ramzy tinggal di perangkatmu. Internet hanya dipakai untuk cek update dari GitHub dan ping kapsul overlay (1.1.1.1) bila kamu menyalakannya:\n\n"
                + "• Tidak ada iklan, akun, analitik, atau penjualan data.\n"
                + "• Akses Penggunaan: mendeteksi aplikasi aktif untuk Focus Mode & Task Manager.\n"
                + "• Tampil di Atas Aplikasi: menampilkan kapsul RAM & ping melayang saat diminta.\n"
                + "• Notifikasi: tombol kontrol cepat saat Focus Mode berjalan.\n"
                + "• Shizuku / Root (opsional): menjalankan perintah optimasi saat kamu menekan Boost/Focus atau penjaga otomatis yang kamu aktifkan.",
                "Your Ramzy data stays on your device. Internet is only used to check GitHub for updates and for the overlay capsule ping (1.1.1.1) if you enable it:\n\n"
                + "• No ads, accounts, analytics, or data selling.\n"
                + "• Usage Access: detects the active app for Focus Mode & Task Manager.\n"
                + "• Display Over Apps: shows the optional floating RAM & ping capsule.\n"
                + "• Notifications: quick controls while Focus Mode is running.\n"
                + "• Shizuku / Root (optional): runs optimization commands when you tap Boost/Focus or an automatic guard you enabled.",
                "Tus datos de Ramzy quedan en tu dispositivo. Internet solo se usa para buscar actualizaciones en GitHub y para el ping de la capsula (1.1.1.1) si lo activas:\n\n"
                + "• Sin anuncios, cuentas, analitica ni venta de datos.\n"
                + "• Acceso de uso: detecta la app activa para Enfoque y Tareas.\n"
                + "• Mostrar sobre apps: capsula flotante de RAM y ping si la pides.\n"
                + "• Notificaciones: controles rapidos durante el modo enfoque.\n"
                + "• Shizuku / Root (opcional): ejecuta comandos al pulsar Boost/Enfoque o un guardian automatico que actives."),
                12.5f, Ui.INK, false);
        privBody.setPadding(0, Ui.dp(this, 12), 0, Ui.dp(this, 12));
        privCard.addView(privBody);

        LinearLayout cbBox = Ui.row(this);
        cbBox.setBackground(Ui.tintedCard(Ui.TINT_CREAM, 14, this));
        cbBox.setPadding(Ui.dp(this, 12), Ui.dp(this, 12), Ui.dp(this, 12), Ui.dp(this, 12));
        android.widget.CheckBox cbPrivacy = new android.widget.CheckBox(this);
        cbPrivacy.setChecked(introPrivacyAccepted);
        cbPrivacy.setText(tr(
                "Saya setuju dengan Kebijakan Privasi lokal Ramzy",
                "I agree to Ramzy's local Privacy Policy"));
        cbPrivacy.setTextColor(Ui.INK);
        cbPrivacy.setTextSize(13f);
        cbBox.addView(cbPrivacy, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        privCard.addView(cbBox);

        TextView nextToPerm = Ui.pillButton(this, tr("Lanjut ke Izin Dasar", "Continue to Permissions"),
                Ui.DARK_CARD, Ui.ACCENT_ON_DARK, 13.5f);
        nextToPerm.setGravity(Gravity.CENTER);
        nextToPerm.setPadding(Ui.dp(this, 16), Ui.dp(this, 12), Ui.dp(this, 16), Ui.dp(this, 12));
        Ui.margins(nextToPerm, this, 0, 14, 0, 0);

        final TextView finishBtn = Ui.pillButton(this, tr("Mulai Pakai Ramzy", "Start Using Ramzy"),
                Ui.YELLOW, Ui.ON_YELLOW, 14.5f);

        Runnable syncConsentUi = () -> {
            boolean ok = cbPrivacy.isChecked();
            introPrivacyAccepted = ok;
            prefs.set("privacy_accepted", ok);
            nextToPerm.setEnabled(ok);
            nextToPerm.setAlpha(ok ? 1f : 0.42f);
            finishBtn.setAlpha(ok ? 1f : 0.45f);
        };
        cbPrivacy.setOnCheckedChangeListener((b, checked) -> syncConsentUi.run());
        nextToPerm.setOnClickListener(v -> {
            if (!cbPrivacy.isChecked()) {
                toast(tr("Centang persetujuan privasi terlebih dahulu", "Please check the privacy agreement first"));
                return;
            }
            sc.smoothScrollTo(0, sec3.getTop());
        });
        privCard.addView(nextToPerm, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        sec2.addView(privCard);
        stack.addView(sec2);

        // ================= LANGKAH 3: IZIN DASAR REAL-TIME =================
        sec3.setMinimumHeight(minSectionH);
        sec3.setGravity(Gravity.CENTER_VERTICAL);
        sec3.setPadding(Ui.dp(this, 4), Ui.dp(this, 16), Ui.dp(this, 4), Ui.dp(this, 16));

        LinearLayout permCard = Ui.col(this);
        permCard.setBackground(Ui.card(this, 26));
        permCard.setPadding(Ui.dp(this, 24), Ui.dp(this, 24), Ui.dp(this, 24), Ui.dp(this, 24));

        LinearLayout permTopRow = Ui.row(this);
        permTopRow.setGravity(Gravity.CENTER_VERTICAL);
        permTopRow.addView(Ui.badge(this, tr("Langkah 3 dari 3", "Step 3 of 3"), Ui.TINT_SKY, Ui.INDIGO_DEEP));
        permTopRow.addView(new View(this), Ui.lpWeight(1));
        final TextView permCountBadge = Ui.badge(this, "0 / 4 aktif", Ui.TINT_GREY, Ui.SUB);
        permTopRow.addView(permCountBadge);
        Ui.margins(permTopRow, this, 0, 0, 0, 12);
        permCard.addView(permTopRow);

        permCard.addView(Ui.textW(this, tr("Izin Dasar Aplikasi", "App Permissions"), 19, Ui.INK, 800));
        TextView permSub = Ui.text(this, tr(
                "Aktifkan izin yang kamu butuhkan agar Focus Mode dan monitor berjalan optimal. Shizuku / Root bisa diatur nanti dari Beranda.",
                "Enable the permissions you need so Focus Mode and monitoring work smoothly. Shizuku / Root can be configured later from Home."),
                12.5f, Ui.SUB, false);
        permSub.setPadding(0, Ui.dp(this, 8), 0, Ui.dp(this, 12));
        permCard.addView(permSub);

        LinearLayout permList = Ui.col(this);
        permCard.addView(permList);

        introPermRefresh = () -> {
            permList.removeAllViews();
            boolean notifOk = Build.VERSION.SDK_INT < 33 || checkSelfPermission(android.Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED;
            boolean overlayOk = Settings.canDrawOverlays(this);
            boolean usageOk = Apps.hasUsageAccess(this);
            android.os.PowerManager pm = (android.os.PowerManager) getSystemService(POWER_SERVICE);
            boolean battOk = pm != null && pm.isIgnoringBatteryOptimizations(getPackageName());

            int activeCount = (notifOk ? 1 : 0) + (overlayOk ? 1 : 0) + (usageOk ? 1 : 0) + (battOk ? 1 : 0);
            permCountBadge.setText(activeCount + " / 4 " + tr("aktif", "active"));
            permCountBadge.setBackground(Ui.rounded(activeCount == 4 ? Ui.TINT_MINT : Ui.TINT_CREAM, 999, this));
            permCountBadge.setTextColor(activeCount == 4 ? Ui.GREEN : Ui.INDIGO_DEEP);

            permList.addView(introPermRow(
                    tr("Notifikasi", "Notifications"),
                    tr("Kontrol Focus Mode dari bilah notifikasi", "Focus Mode controls from notifications"),
                    notifOk, () -> {
                        if (Build.VERSION.SDK_INT >= 33) {
                            requestPermissions(new String[]{android.Manifest.permission.POST_NOTIFICATIONS}, 4241);
                        }
                    }));
            permList.addView(introPermRow(
                    tr("Tampil di Atas Aplikasi", "Display Over Apps"),
                    tr("Kapsul RAM & ping melayang (opsional)", "Floating RAM & ping capsule (optional)"),
                    overlayOk, () -> {
                        try {
                            startActivity(new Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                                    Uri.parse("package:" + getPackageName())));
                        } catch (Exception ignored) {}
                    }));
            permList.addView(introPermRow(
                    tr("Akses Penggunaan", "Usage Access"),
                    tr("Deteksi aplikasi aktif untuk Focus Mode", "Detects foreground app for Focus Mode"),
                    usageOk, () -> {
                        try { startActivity(new Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS)); }
                        catch (Exception ignored) {}
                    }));
            permList.addView(introPermRow(
                    tr("Bebas Optimasi Baterai", "Ignore Battery Optimizations"),
                    tr("Menjaga layanan Focus Mode tetap stabil", "Keeps Focus Mode reliable in background"),
                    battOk, () -> {
                        try {
                            startActivity(new Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS));
                        } catch (Exception ignored) {}
                    }));
        };
        introPermRefresh.run();

        finishBtn.setGravity(Gravity.CENTER);
        finishBtn.setPadding(Ui.dp(this, 24), Ui.dp(this, 16), Ui.dp(this, 24), Ui.dp(this, 16));
        Ui.margins(finishBtn, this, 0, 14, 0, 0);
        finishBtn.setOnClickListener(v -> {
            if (!cbPrivacy.isChecked()) {
                toast(tr("Setujui Kebijakan Privasi terlebih dahulu", "Please agree to the Privacy Policy first"));
                sc.smoothScrollTo(0, sec2.getTop());
                return;
            }
            finishOnboarding();
        });
        permCard.addView(finishBtn, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        sec3.addView(permCard);
        stack.addView(sec3);

        syncConsentUi.run();
        sc.addView(stack);
        splashOverlay.addView(sc, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        translateTree(splashOverlay);
    } { if (splashOverlay != null) translateTree(splashOverlay); }

    private LinearLayout introPermRow(String title, String desc, boolean granted, Runnable onGrant) {
        LinearLayout row = Ui.row(this);
        row.setBackground(Ui.tintedCard(granted ? Ui.TINT_MINT : Ui.TINT_GREY, 16, this));
        row.setPadding(Ui.dp(this, 12), Ui.dp(this, 12), Ui.dp(this, 12), Ui.dp(this, 12));
        Ui.margins(row, this, 0, 0, 0, 8);
        LinearLayout col = Ui.col(this);
        col.addView(Ui.textW(this, title, 13.5f, Ui.INK, 700));
        col.addView(Ui.text(this, desc, 11.5f, Ui.SUB, false));
        row.addView(col, Ui.lpWeight(1));
        TextView btn = Ui.pillButton(this,
                granted ? tr("✓ Aktif", "✓ Active") : tr("Izinkan", "Allow"),
                granted ? Ui.GREEN : Ui.DARK_CARD,
                Color.WHITE, 11.5f);
        Ui.margins(btn, this, 8, 0, 0, 0);
        if (!granted) btn.setOnClickListener(v -> onGrant.run());
        row.addView(btn);
        return row;
    }

    private void showSupportCreatorDialog() {
        LinearLayout box = Ui.col(this);
        box.setGravity(Gravity.CENTER_HORIZONTAL);
        box.setBackground(Dialogs.sheetBg(this));
        box.setPadding(Ui.dp(this, 24), Ui.dp(this, 24), Ui.dp(this, 24), Ui.dp(this, 16));

        LinearLayout iconRow = Ui.row(this);
        iconRow.setGravity(Gravity.CENTER);
        iconRow.addView(mascotView(56, 16));
        View g = new View(this); g.setLayoutParams(Ui.lp(Ui.dp(this, 10), 1)); iconRow.addView(g);
        iconRow.addView(iconTile(Ui.I_SHIELD, Ui.TINT_PEACH, Ui.CORAL, 46));
        box.addView(iconRow);

        TextView t = Ui.textW(this, tr("Support Kreator Ramzy", "Support the Ramzy Creator"), 19, Ui.INK, 800);
        t.setGravity(Gravity.CENTER);
        t.setPadding(0, Ui.dp(this, 12), 0, Ui.dp(this, 8));
        box.addView(t);

        box.addView(Ui.badge(this, "MHFADev • v" + displayVersion(), Ui.YELLOW, Ui.ON_YELLOW));

        TextView msg = Ui.text(this, tr(
                "Kreator: Hilmi (MHFADev)\n"
                + "Mulai dikembangkan: 2025\n"
                + "Versi saat ini: v" + displayVersion() + "\n\n"
                + "Ramzy 100% GRATIS — semua fitur terbuka untuk semua pengguna tanpa iklan atau fitur premium terkunci. "
                + "Donasi lewat Saweria tidak membuka fitur tambahan apa pun, murni dukungan sukarela agar kreator bisa terus mengembangkan Ramzy.",
                "Creator: Hilmi (MHFADev)\n"
                + "Started: 2025\n"
                + "Current Version: v" + displayVersion() + "\n\n"
                + "Ramzy is 100% FREE — every feature is unlocked for everyone with zero ads and zero paid tiers. "
                + "Donations via Saweria do not unlock any premium features; they are purely voluntary support for the creator."),
                13f, Ui.SUB, false);
        msg.setGravity(Gravity.CENTER);
        msg.setPadding(0, Ui.dp(this, 12), 0, Ui.dp(this, 4));
        box.addView(msg);

        translateTree(box);
        Dialogs.customButtons(this, box,
                new Dialogs.Btn(Lang.tr(prefs, "Nanti Saja"), Dialogs.SECONDARY, null),
                new Dialogs.Btn(Lang.tr(prefs, "Support via Saweria"), Dialogs.PRIMARY, () -> {
                    try {
                        startActivity(new Intent(Intent.ACTION_VIEW,
                                Uri.parse("https://saweria.co/MHFADev")));
                    } catch (Exception e) { toast("https://saweria.co/MHFADev"); }
                }));
    }

    // ---------- Popup update & installer APK langsung di dalam aplikasi ----------
    // Sumber cek update: satu berkas JSON statis gratis (GitHub raw).
    // Format: {"versionCode":27,"versionName":"4.11.2","changelog":"..." atau [...],"url":"https://...apk","sha256":"(opsional)"}
    private static final String UPDATE_JSON_URL =
            "https://raw.githubusercontent.com/MHFADev/ramzy/main/update.json";
    private String changelogNow() {
        return tr3("- Fix Mode Fokus: masuk aplikasi fokus sekarang langsung terdeteksi (siaga 1,5 detik) dan notifikasi langsung berubah menyebut nama aplikasi + hasil optimasi\n"
                + "- Cooldown boost masuk ulang 12 menit yang memblokir optimasi tanpa penjelasan dipangkas jadi 90 detik anti alt-tab, dan bila boost ditahan alasannya tampil di notifikasi\n"
                + "- Notifikasi siaga menyebut aplikasi fokus yang ditunggu; hasil 0 target/Shizuku mati dilaporkan jujur. Data dan whitelist utuh",
                "- Focus Mode fix: entering a focus app is now detected right away (1.5s standby) and the notification immediately shows the app name + optimization result\n"
                + "- The 12-minute re-entry boost cooldown that silently blocked optimization is cut to 90s anti alt-tab, and held boosts now state the reason in the notification\n"
                + "- Standby notification names the awaited focus app; 0-target/Shizuku-off results are reported honestly. Data preserved",
                "- Correccion Modo enfoque: entrar a la app de enfoque se detecta al instante (espera 1,5s) y la notificacion muestra el nombre + resultado\n"
                + "- La pausa de 12 minutos que bloqueaba la optimizacion sin aviso baja a 90s anti alt-tab, y si el boost se pausa el motivo se muestra\n"
                + "- La notificacion en espera nombra la app; 0 objetivos/sin Shizuku se informa con honestidad. Datos intactos");
    }

    private volatile boolean updateDownloading = false;
    private volatile boolean updateCancelRequested = false;

    private int myVersionCode() {
        try {
            return (int) getPackageManager().getPackageInfo(getPackageName(), 0)
                    .getLongVersionCode();
        } catch (Exception e) { return 0; }
    }

    private String myVersionName() {
        try {
            return getPackageManager().getPackageInfo(getPackageName(), 0).versionName;
        } catch (Exception e) { return "?"; }
    }

    private java.io.File updateDir() {
        java.io.File dir = new java.io.File(getFilesDir(), "updates");
        if (!dir.exists()) dir.mkdirs();
        return dir;
    }

    /** Hapus berkas APK update dari direktori internal bila versi sudah terpasang atau kedaluwarsa. */
    private void cleanupStaleUpdateApks() {
        safeBg(() -> {
            try {
                java.io.File dir = new java.io.File(getFilesDir(), "updates");
                if (!dir.exists() || !dir.isDirectory()) return;
                int curVc = myVersionCode();
                java.io.File[] files = dir.listFiles();
                if (files == null) return;
                for (java.io.File f : files) {
                    if (f == null || !f.isFile()) continue;
                    if (!f.getName().endsWith(".apk")) {
                        f.delete();
                        continue;
                    }
                    try {
                        android.content.pm.PackageInfo pi =
                                getPackageManager().getPackageArchiveInfo(f.getAbsolutePath(), 0);
                        if (pi == null || pi.getLongVersionCode() <= curVc) {
                            f.delete();
                        }
                    } catch (Throwable t) {
                        f.delete();
                    }
                }
            } catch (Throwable ignored) { }
        });
    }

    /** Crash terakhir ditampilkan sekali di pembukaan berikutnya, agar
     *  pengguna bisa melihat/membagikan stack trace tanpa menebak. */
    private void showCrashNoticeIfAny() {
        String log = CrashLog.read(this);
        if (log.isEmpty()) return;
        String stamp = String.valueOf(log.hashCode());
        if (stamp.equals(prefs.getStr("crash_notice_shown", ""))) return;
        prefs.setStr("crash_notice_shown", stamp);
        String first = log.split("\n", 2)[0];
        Dialogs.message(this,
                tr3("Ramzy sempat crash", "Ramzy crashed last time",
                        "Ramzy se cerro la vez pasada"),
                first + "\n\n" + tr3(
                        "Detailnya tersimpan lokal. Buka untuk melihat atau membagikannya ke developer.",
                        "Details are saved locally. Open them to view or share with the developer.",
                        "Los detalles estan guardados localmente. Abrelos para verlos o compartirlos."),
                new Dialogs.Btn(tr3("Tutup", "Close", "Cerrar"),
                        Dialogs.SECONDARY, null),
                new Dialogs.Btn(tr3("Lihat detail", "View details", "Ver detalles"),
                        Dialogs.PRIMARY, () -> {
                            tab = TAB_MORE;
                            morePage = "settings";
                            settingsPage = "crash";
                            showTab(TAB_MORE);
                        }));
    }

    private void showWhatsNewIfUpdated() {
        int vc = myVersionCode();
        if (prefs.lastSeenVersion() != 0 && prefs.lastSeenVersion() < vc) {
            LinearLayout box = Ui.col(this);
            box.setBackground(Ui.card(this, 24));
            box.setPadding(Ui.dp(this, 24), Ui.dp(this, 24), Ui.dp(this, 24), Ui.dp(this, 16));

            LinearLayout head = Ui.row(this);
            head.setGravity(Gravity.CENTER_VERTICAL);
            head.addView(mascotView(42, 12));
            LinearLayout hc = Ui.col(this);
            hc.setPadding(Ui.dp(this, 12), 0, 0, 0);
            hc.addView(Ui.textW(this, "Ramzy v" + myVersionName() + " terpasang", 17, Ui.INK, 800));
            hc.addView(Ui.text(this, "Berkas APK update sementara sudah dibersihkan otomatis.", 11.5f, Ui.SUB, false));
            head.addView(hc, Ui.lpWeight(1));
            box.addView(head);

            LinearLayout listCard = Ui.col(this);
            listCard.setBackground(Ui.tintedCard(Ui.TINT_CREAM, 16, this));
            listCard.setPadding(Ui.dp(this, 12), Ui.dp(this, 12), Ui.dp(this, 12), Ui.dp(this, 12));
            Ui.margins(listCard, this, 0, 14, 0, 12);
            listCard.addView(Ui.text(this, changelogNow(), 12.5f, Ui.INK, false));
            box.addView(listCard);

            final android.app.Dialog[] holder = new android.app.Dialog[1];
            TextView ok = Ui.pillButton(this, "Mantap", Ui.YELLOW, Ui.ON_YELLOW, 13.5f);
            ok.setGravity(Gravity.CENTER);
            ok.setMinHeight(Ui.dp(this, 52));
            ok.setOnClickListener(v -> { if (holder[0] != null) holder[0].dismiss(); });
            box.addView(ok, new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
            translateTree(box);
            holder[0] = Dialogs.showCustom(this, box, true);
        }
        prefs.setLastSeenVersion(vc);
    }

    private List<String> parseChangelogLines(org.json.JSONObject o) {
        List<String> lines = new ArrayList<>();
        org.json.JSONArray arr = o.optJSONArray("changelog");
        if (arr != null && arr.length() > 0) {
            for (int i = 0; i < arr.length(); i++) {
                String s = arr.optString(i, "").trim();
                if (!s.isEmpty()) lines.add(s);
            }
            return lines;
        }
        String raw = o.optString("changelog", "").trim();
        if (!raw.isEmpty()) {
            for (String s : raw.split("\\n")) {
                String t = s.trim();
                if (t.startsWith("•") || t.startsWith("-") || t.startsWith("*")) {
                    t = t.substring(1).trim();
                }
                if (!t.isEmpty()) lines.add(t);
            }
        }
        return lines;
    }

    void checkForUpdate(boolean manual) {
        if (!alive()) return;
        if (!manual && !prefs.get("auto_update_check", true)) return;
        if (!manual) {
            long last = prefs.getLong("update_last_check_ms", 0L);
            if (System.currentTimeMillis() - last < 6 * 3600_000L) return;
            prefs.setLong("update_last_check_ms", System.currentTimeMillis());
        }
        if (manual) toast("Memeriksa update terbaru…");
        safeUpdate(() -> {
            String body = null;
            try {
                java.net.HttpURLConnection c = (java.net.HttpURLConnection)
                        new java.net.URL(UPDATE_JSON_URL + "?t=" + System.currentTimeMillis()).openConnection();
                c.setConnectTimeout(7000);
                c.setReadTimeout(7000);
                c.setUseCaches(false);
                c.setRequestProperty("Cache-Control", "no-cache");
                c.setRequestProperty("Pragma", "no-cache");
                if (c.getResponseCode() == 200) {
                    try (java.io.BufferedReader br = new java.io.BufferedReader(
                            new java.io.InputStreamReader(c.getInputStream(), "UTF-8"))) {
                        StringBuilder sb = new StringBuilder();
                        String line;
                        while ((line = br.readLine()) != null) sb.append(line).append('\n');
                        body = sb.toString();
                    }
                }
            } catch (Exception ignored) { }
            final String json = body;
            ui.post(() -> {
                if (json == null) {
                    if (manual) toast("Gagal menghubungi server update GitHub.");
                    return;
                }
                try {
                    org.json.JSONObject o = new org.json.JSONObject(json);
                    int vc = o.optInt("versionCode", 0);
                    String vn = o.optString("versionName", String.valueOf(vc));
                    List<String> notes = parseChangelogLines(o);
                    String url = o.optString("url", "").trim();
                    String sha256 = o.optString("sha256", "").trim();
                    if (vc > myVersionCode()) {
                        showUpdateDialog(vc, vn, notes, url, sha256);
                    } else if (manual) {
                        toast("Sudah versi terbaru: v" + myVersionName());
                    }
                } catch (Exception ignored) {
                    if (manual) toast("Format update.json tidak terbaca.");
                }
            });
        });
    }

    private void showUpdateDialog(int newVc, String newVn, List<String> notes,
                                  String apkUrl, String expectedSha256) {
        updateCancelRequested = false;

        LinearLayout box = Ui.col(this);
        box.setBackground(Ui.card(this, 24));
        box.setPadding(Ui.dp(this, 24), Ui.dp(this, 24), Ui.dp(this, 24), Ui.dp(this, 16));

        // Header popup update modern
        LinearLayout head = Ui.row(this);
        head.setGravity(Gravity.CENTER_VERTICAL);
        head.addView(mascotView(48, 14));
        LinearLayout hCol = Ui.col(this);
        hCol.setPadding(Ui.dp(this, 12), 0, 0, 0);
        hCol.addView(Ui.textW(this, "Pembaruan Tersedia", 18.5f, Ui.INK, 800));
        LinearLayout verRow = Ui.row(this);
        verRow.setGravity(Gravity.CENTER_VERTICAL);
        verRow.setPadding(0, Ui.dp(this, 4), 0, 0);
        verRow.addView(Ui.badge(this, "v" + myVersionName(), Ui.TINT_GREY, Ui.SUB));
        verRow.addView(Ui.textW(this, "  →  ", 12, Ui.SUB, 700));
        verRow.addView(Ui.badge(this, "v" + newVn, Ui.YELLOW, Ui.ON_YELLOW));
        hCol.addView(verRow);
        head.addView(hCol, Ui.lpWeight(1));
        box.addView(head);

        // Daftar perubahan real-time dari update.json
        LinearLayout logCard = Ui.col(this);
        logCard.setBackground(Ui.tintedCard(Ui.TINT_CREAM, 16, this));
        logCard.setPadding(Ui.dp(this, 12), Ui.dp(this, 12), Ui.dp(this, 12), Ui.dp(this, 12));
        Ui.margins(logCard, this, 0, 14, 0, 12);
        TextView logTitle = Ui.textW(this, "Yang baru di versi ini", 12.5f, Ui.INK, 700);
        Ui.margins(logTitle, this, 0, 0, 0, 6);
        logCard.addView(logTitle);

        ScrollView logScroll = new ScrollView(this);
        LinearLayout logList = Ui.col(this);
        if (notes.isEmpty()) {
            logList.addView(Ui.text(this, "Peningkatan performa, stabilitas, dan penyegaran tampilan.", 12.5f, Ui.SUB, false));
        } else {
            for (String item : notes) {
                LinearLayout row = Ui.row(this);
                Ui.margins(row, this, 0, 0, 0, 5);
                TextView dot = Ui.textW(this, "• ", 12.5f, Ui.INDIGO_DEEP, 800);
                TextView txt = Ui.text(this, item, 12.5f, Ui.INK, false);
                row.addView(dot);
                row.addView(txt, Ui.lpWeight(1));
                logList.addView(row);
            }
        }
        logScroll.addView(logList);
        int maxLogH = Math.min(Ui.dp(this, 190), getResources().getDisplayMetrics().heightPixels / 3);
        logCard.addView(logScroll, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        logScroll.post(() -> {
            if (logScroll.getHeight() > maxLogH) {
                ViewGroup.LayoutParams slp = logScroll.getLayoutParams();
                slp.height = maxLogH;
                logScroll.setLayoutParams(slp);
            }
        });
        box.addView(logCard);

        box.addView(Ui.text(this,
                "Dipasang langsung dari dalam Ramzy. File APK disimpan di folder internal lalu otomatis terhapus setelah update selesai.",
                11.5f, Ui.SUB, false));

        LinearLayout btnRow = Ui.row(this);
        Ui.margins(btnRow, this, 0, 14, 0, 0);
        final TextView laterBtn = Ui.pillButton(this, "Nanti", Ui.TINT_GREY, Ui.INK, 13f);
        laterBtn.setGravity(Gravity.CENTER);
        final TextView goBtn = Ui.pillButton(this, "Unduh & Pasang", Ui.YELLOW, Ui.ON_YELLOW, 13.5f);
        goBtn.setGravity(Gravity.CENTER);
        View gap = new View(this);
        gap.setLayoutParams(Ui.lp(Ui.dp(this, 10), 1));
        btnRow.addView(laterBtn, Ui.lpWeight(1));
        btnRow.addView(gap);
        btnRow.addView(goBtn, Ui.lpWeight(1.5f));
        box.addView(btnRow);

        final android.app.Dialog[] holder = new android.app.Dialog[1];
        laterBtn.setMinHeight(Ui.dp(this, 52));
        goBtn.setMinHeight(Ui.dp(this, 52));
        laterBtn.setOnClickListener(v -> { if (holder[0] != null) holder[0].dismiss(); });
        final String finalUrl = apkUrl;
        goBtn.setOnClickListener(v -> {
            if (!isAllowedUpdateUrl(finalUrl)) {
                toast("Link APK update belum tersedia di update.json.");
                return;
            }
            if (holder[0] != null) holder[0].dismiss();
            showUpdateProgressDialog(newVc, newVn, finalUrl, expectedSha256);
        });

        translateTree(box);
        holder[0] = Dialogs.showCustom(this, box, true);
    }

    private String formatEta(long remainingBytes, double bytesPerSec) {
        if (remainingBytes <= 0 || bytesPerSec <= 1024) return "menghitung waktu…";
        long secs = Math.max(1, Math.round(remainingBytes / bytesPerSec));
        if (secs < 60) return "~" + secs + " dtk lagi";
        long mins = secs / 60;
        long rem = secs % 60;
        return rem > 0 ? "~" + mins + " mnt " + rem + " dtk lagi" : "~" + mins + " mnt lagi";
    }

    /**
     * Popup indikator ringkas 3 tahap:
     * 1) Mengunduh update (MB, %, kecepatan, ETA)
     * 2) Mencari & memeriksa berkas APK
     * 3) Memasang update langsung otomatis
     */
    private void showUpdateProgressDialog(int newVc, String newVn,
                                          String apkUrl, String expectedSha256) {
        LinearLayout box = Ui.col(this);
        box.setBackground(Ui.card(this, 24));
        box.setPadding(Ui.dp(this, 24), Ui.dp(this, 16), Ui.dp(this, 24), Ui.dp(this, 16));

        // Header ringkas
        LinearLayout top = Ui.row(this);
        top.setGravity(Gravity.CENTER_VERTICAL);
        top.addView(mascotView(38, 11));
        LinearLayout tc = Ui.col(this);
        tc.setPadding(Ui.dp(this, 12), 0, 0, 0);
        final TextView titleView = Ui.textW(this, "Mengunduh update…", 16.5f, Ui.INK, 800);
        final TextView subView = Ui.text(this, "Ramzy v" + newVn + " • menyiapkan file", 11.5f, Ui.SUB, false);
        tc.addView(titleView);
        tc.addView(subView);
        top.addView(tc, Ui.lpWeight(1));
        final TextView pctBadge = Ui.badge(this, "0%", Ui.TINT_CREAM, Ui.INDIGO_DEEP);
        top.addView(pctBadge);
        box.addView(top);

        // Stepper 3 tahap: Unduh -> Periksa -> Pasang
        LinearLayout steps = Ui.row(this);
        Ui.margins(steps, this, 0, 14, 0, 10);
        final TextView st1 = Ui.badge(this, "1 · Unduh", Ui.YELLOW, Ui.ON_YELLOW);
        final TextView st2 = Ui.badge(this, "2 · Periksa", Ui.TINT_GREY, Ui.SUB);
        final TextView st3 = Ui.badge(this, "3 · Pasang", Ui.TINT_GREY, Ui.SUB);
        steps.addView(st1);
        View sg1 = new View(this); sg1.setLayoutParams(Ui.lp(Ui.dp(this, 6), 1)); steps.addView(sg1);
        steps.addView(st2);
        View sg2 = new View(this); sg2.setLayoutParams(Ui.lp(Ui.dp(this, 6), 1)); steps.addView(sg2);
        steps.addView(st3);
        box.addView(steps);

        final android.widget.ProgressBar progBar = new android.widget.ProgressBar(
                this, null, android.R.attr.progressBarStyleHorizontal);
        progBar.setMax(100);
        progBar.setProgress(0);
        progBar.setIndeterminate(true);
        box.addView(progBar, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, Ui.dp(this, 8)));

        // Baris detail ukuran MB + estimasi sisa waktu (ETA)
        LinearLayout metaRow = Ui.row(this);
        Ui.margins(metaRow, this, 0, 8, 0, 0);
        final TextView sizeText = Ui.textW(this, "Menghubungi server…", 11.5f, Ui.INK, 600);
        final TextView etaText = Ui.text(this, "", 11.5f, Ui.SUB, false);
        metaRow.addView(sizeText, Ui.lpWeight(1));
        metaRow.addView(etaText);
        box.addView(metaRow);

        // Tombol aksi (Batal / Pasang Sekarang / Tutup)
        LinearLayout btnRow = Ui.row(this);
        Ui.margins(btnRow, this, 0, 14, 0, 0);
        final TextView cancelBtn = Ui.pillButton(this, "Batal", Ui.TINT_GREY, Ui.INK, 12.5f);
        cancelBtn.setGravity(Gravity.CENTER);
        final TextView actionBtn = Ui.pillButton(this, "Mengunduh…", Ui.DARK_CARD, Ui.ACCENT_ON_DARK, 12.5f);
        actionBtn.setGravity(Gravity.CENTER);
        actionBtn.setAlpha(0.55f);
        actionBtn.setEnabled(false);
        View gap = new View(this); gap.setLayoutParams(Ui.lp(Ui.dp(this, 10), 1));
        btnRow.addView(cancelBtn, Ui.lpWeight(1));
        btnRow.addView(gap);
        btnRow.addView(actionBtn, Ui.lpWeight(1.4f));
        box.addView(btnRow);

        final android.app.Dialog[] holder = new android.app.Dialog[1];

        final java.io.File targetApk = new java.io.File(updateDir(), "ramzy-update-" + newVc + ".apk");

        cancelBtn.setOnClickListener(v -> {
            if (updateDownloading) {
                updateCancelRequested = true;
                titleView.setText("Membatalkan…");
            } else if (holder[0] != null) {
                holder[0].dismiss();
            }
        });

        translateTree(box);
        holder[0] = Dialogs.showCustom(this, box, false);
        final android.app.Dialog dlg = holder[0];

        // Jika APK sudah tersedia & valid di folder internal, langsung lompat ke tahap 2 -> 3
        if (isValidUpdateApk(targetApk, newVc, expectedSha256)) {
            st1.setBackground(Ui.rounded(Ui.TINT_MINT, 999, this));
            st1.setTextColor(Ui.GREEN);
            st2.setBackground(Ui.rounded(Ui.TINT_MINT, 999, this));
            st2.setTextColor(Ui.GREEN);
            st3.setBackground(Ui.rounded(Ui.YELLOW, 999, this));
            st3.setTextColor(Ui.ON_YELLOW);
            titleView.setText("Memasang update…");
            subView.setText("Berkas APK ditemukan & terverifikasi");
            pctBadge.setText("100%");
            progBar.setIndeterminate(false);
            progBar.setProgress(100);
            sizeText.setText(String.format(Locale.US, "%.1f MB siap dipasang", targetApk.length() / 1048576f));
            etaText.setText("");
            cancelBtn.setText("Tutup");
            actionBtn.setText("Pasang Sekarang");
            actionBtn.setBackground(Ui.rounded(Ui.YELLOW, 999, this));
            actionBtn.setTextColor(Ui.ON_YELLOW);
            actionBtn.setAlpha(1f);
            actionBtn.setEnabled(true);
            actionBtn.setOnClickListener(v -> launchInAppInstaller(targetApk));
            ui.postDelayed(() -> launchInAppInstaller(targetApk), 380);
            return;
        }

        startInAppUpdateDownload(apkUrl, targetApk, newVc, newVn, expectedSha256,
                titleView, subView, pctBadge, st1, st2, st3, progBar, sizeText, etaText,
                actionBtn, cancelBtn, dlg);
    }

    private void startInAppUpdateDownload(String apkUrl, java.io.File outFile, int targetVc,
                                          String targetVn, String expectedSha256,
                                          TextView titleView, TextView subView, TextView pctBadge,
                                          TextView st1, TextView st2, TextView st3,
                                          android.widget.ProgressBar progBar,
                                          TextView sizeText, TextView etaText,
                                          TextView actionBtn, TextView cancelBtn,
                                          android.app.Dialog dlg) {
        updateDownloading = true;
        updateCancelRequested = false;

        safeUpdate(() -> {
            java.io.File tmpFile = new java.io.File(outFile.getParentFile(), outFile.getName() + ".part");
            try {
                // Ikuti redirect HTTP/HTTPS (GitHub Releases -> CDN)
                String currentUrl = apkUrl;
                java.net.HttpURLConnection conn = null;
                for (int hops = 0; hops < 6; hops++) {
                    if (!isAllowedUpdateUrl(currentUrl)) throw new java.io.IOException("Host update tidak diizinkan");
                    conn = (java.net.HttpURLConnection) new java.net.URL(currentUrl).openConnection();
                    conn.setConnectTimeout(12_000);
                    conn.setReadTimeout(20_000);
                    conn.setInstanceFollowRedirects(false);
                    conn.setUseCaches(false);
                    conn.setRequestProperty("User-Agent", "RamzyUpdater/" + myVersionName());
                    int code = conn.getResponseCode();
                    if (code == 301 || code == 302 || code == 303 || code == 307 || code == 308) {
                        String loc = conn.getHeaderField("Location");
                        conn.disconnect();
                        if (loc == null || loc.isEmpty()) throw new java.io.IOException("Redirect tidak valid");
                        currentUrl = new java.net.URL(new java.net.URL(currentUrl), loc).toString();
                        continue;
                    }
                    if (code != 200) throw new java.io.IOException("HTTP " + code);
                    break;
                }
                if (conn == null) throw new java.io.IOException("Koneksi gagal");

                final long total = conn.getContentLengthLong();
                if (total > 64L * 1024 * 1024) throw new java.io.IOException("File update terlalu besar");
                long downloaded = 0L;
                long startTimeMs = System.currentTimeMillis();
                long lastUiUpdateMs = 0L;
                byte[] buf = new byte[16 * 1024];

                try (java.io.InputStream in = conn.getInputStream();
                     java.io.FileOutputStream out = new java.io.FileOutputStream(tmpFile)) {
                    int n;
                    while ((n = in.read(buf)) != -1) {
                        if (updateCancelRequested) throw new InterruptedException("Dibatalkan");
                        out.write(buf, 0, n);
                        downloaded += n;
                        if (downloaded > 64L * 1024 * 1024) throw new java.io.IOException("File update terlalu besar");
                        long now = System.currentTimeMillis();
                        if (now - lastUiUpdateMs >= 160 || (total > 0 && downloaded >= total)) {
                            lastUiUpdateMs = now;
                            final long dlNow = downloaded;
                            final double elapsedSec = Math.max(0.2, (now - startTimeMs) / 1000.0);
                            final double speedBps = dlNow / elapsedSec;
                            final int pct = total > 0 ? (int) Math.min(100, (dlNow * 100L) / total) : -1;
                            final String speedStr = speedBps >= 1048576
                                    ? String.format(Locale.US, "%.1f MB/s", speedBps / 1048576.0)
                                    : String.format(Locale.US, "%.0f KB/s", speedBps / 1024.0);
                            final String etaStr = total > 0
                                    ? formatEta(total - dlNow, speedBps)
                                    : speedStr;

                            ui.post(() -> {
                                if (pct >= 0) {
                                    progBar.setIndeterminate(false);
                                    progBar.setProgress(pct);
                                    pctBadge.setText(pct + "%");
                                    subView.setText("Ramzy v" + targetVn + " • " + speedStr);
                                    sizeText.setText(String.format(Locale.US, "%.1f / %.1f MB",
                                            dlNow / 1048576f, total / 1048576f));
                                    etaText.setText(etaStr);
                                } else {
                                    progBar.setIndeterminate(true);
                                    pctBadge.setText("…");
                                    sizeText.setText(String.format(Locale.US, "%.1f MB diunduh",
                                            dlNow / 1048576f));
                                    etaText.setText(speedStr);
                                }
                            });
                        }
                    }
                    out.flush();
                }
                conn.disconnect();

                if (outFile.exists()) outFile.delete();
                if (!tmpFile.renameTo(outFile)) throw new java.io.IOException("Gagal menyimpan file update");

                // Tahap 2: Mencari & memeriksa berkas APK di direktori internal
                ui.post(() -> {
                    st1.setBackground(Ui.rounded(Ui.TINT_MINT, 999, this));
                    st1.setTextColor(Ui.GREEN);
                    st2.setBackground(Ui.rounded(Ui.YELLOW, 999, this));
                    st2.setTextColor(Ui.ON_YELLOW);
                    titleView.setText("Mencari berkas APK…");
                    subView.setText("Memeriksa keutuhan & tanda tangan paket");
                    progBar.setIndeterminate(true);
                    sizeText.setText(String.format(Locale.US, "%.1f MB tersimpan di internal",
                            outFile.length() / 1048576f));
                    etaText.setText("Memverifikasi…");
                });

                try { Thread.sleep(450); } catch (InterruptedException ignored) { }

                boolean ok = isValidUpdateApk(outFile, targetVc, expectedSha256);
                if (!ok) {
                    outFile.delete();
                    throw new java.io.IOException("Berkas APK tidak valid atau korup");
                }

                // Tahap 3: Berkas ditemukan -> otomatis memasang update
                ui.post(() -> {
                    updateDownloading = false;
                    st2.setBackground(Ui.rounded(Ui.TINT_MINT, 999, this));
                    st2.setTextColor(Ui.GREEN);
                    st3.setBackground(Ui.rounded(Ui.YELLOW, 999, this));
                    st3.setTextColor(Ui.ON_YELLOW);
                    titleView.setText("Memasang update…");
                    subView.setText("Berkas ditemukan & siap dipasang");
                    pctBadge.setText("100%");
                    pctBadge.setBackground(Ui.rounded(Ui.TINT_MINT, 999, this));
                    pctBadge.setTextColor(Ui.GREEN);
                    progBar.setIndeterminate(false);
                    progBar.setProgress(100);
                    sizeText.setText(String.format(Locale.US, "Ramzy v%s (%.1f MB)",
                            targetVn, outFile.length() / 1048576f));
                    etaText.setText("Membuka installer");

                    cancelBtn.setText("Tutup");
                    actionBtn.setText("Pasang Sekarang");
                    actionBtn.setBackground(Ui.rounded(Ui.YELLOW, 999, this));
                    actionBtn.setTextColor(Ui.ON_YELLOW);
                    actionBtn.setAlpha(1f);
                    actionBtn.setEnabled(true);
                    actionBtn.setOnClickListener(v -> launchInAppInstaller(outFile));

                    // Otomatis jalankan installer tanpa buka browser
                    ui.postDelayed(() -> launchInAppInstaller(outFile), 420);
                });
            } catch (InterruptedException ie) {
                tmpFile.delete();
                ui.post(() -> {
                    updateDownloading = false;
                    dlg.dismiss();
                    toast("Unduhan update dibatalkan.");
                });
            } catch (Throwable err) {
                tmpFile.delete();
                final String msg = err.getMessage() != null ? err.getMessage() : "Koneksi terputus";
                ui.post(() -> {
                    updateDownloading = false;
                    titleView.setText("Unduhan gagal");
                    subView.setText(msg);
                    progBar.setIndeterminate(false);
                    progBar.setProgress(0);
                    pctBadge.setText("!");
                    pctBadge.setBackground(Ui.rounded(Ui.TINT_ROSE, 999, this));
                    pctBadge.setTextColor(Ui.RED);
                    sizeText.setText("Periksa koneksi lalu coba lagi");
                    etaText.setText("");
                    cancelBtn.setText("Tutup");
                    actionBtn.setText("Coba Lagi");
                    actionBtn.setBackground(Ui.rounded(Ui.YELLOW, 999, this));
                    actionBtn.setTextColor(Ui.ON_YELLOW);
                    actionBtn.setAlpha(1f);
                    actionBtn.setEnabled(true);
                    actionBtn.setOnClickListener(v -> {
                        dlg.dismiss();
                        showUpdateProgressDialog(targetVc, targetVn, apkUrl, expectedSha256);
                    });
                });
            }
        });
    }

    private boolean isAllowedUpdateUrl(String url) {
        try {
            java.net.URL u = new java.net.URL(url);
            if (!"https".equalsIgnoreCase(u.getProtocol())) return false;
            String host = u.getHost().toLowerCase(Locale.US);
            return host.equals("github.com") || host.equals("raw.githubusercontent.com")
                    || host.equals("objects.githubusercontent.com")
                    || host.equals("release-assets.githubusercontent.com");
        } catch (Exception e) { return false; }
    }

    private boolean isValidUpdateApk(java.io.File apkFile, int expectedVc, String expectedSha256) {
        if (apkFile == null || !apkFile.exists() || apkFile.length() < 100 * 1024) return false;
        try {
            android.content.pm.PackageInfo pi =
                    getPackageManager().getPackageArchiveInfo(apkFile.getAbsolutePath(), 0);
            if (pi == null) return false;
            if (!getPackageName().equals(pi.packageName)) return false;
            if (expectedVc > 0 && pi.getLongVersionCode() < expectedVc) return false;
            // Tanda tangan APK update harus sama persis dengan app terpasang
            android.content.pm.PackageInfo cur = getPackageManager().getPackageInfo(
                    getPackageName(), android.content.pm.PackageManager.GET_SIGNING_CERTIFICATES);
            android.content.pm.PackageInfo arc = getPackageManager().getPackageArchiveInfo(
                    apkFile.getAbsolutePath(), android.content.pm.PackageManager.GET_SIGNING_CERTIFICATES);
            if (cur.signingInfo == null || arc == null || arc.signingInfo == null) return false;
            android.content.pm.Signature[] a = cur.signingInfo.getApkContentsSigners();
            android.content.pm.Signature[] sigB = arc.signingInfo.getApkContentsSigners();
            if (a == null || sigB == null || a.length != sigB.length) return false;
            for (int i = 0; i < a.length; i++) if (!a[i].equals(sigB[i])) return false;
            if (expectedSha256 != null && !expectedSha256.isEmpty()) {
                java.security.MessageDigest md = java.security.MessageDigest.getInstance("SHA-256");
                try (java.io.FileInputStream fis = new java.io.FileInputStream(apkFile)) {
                    byte[] buf = new byte[16 * 1024];
                    int n;
                    while ((n = fis.read(buf)) != -1) md.update(buf, 0, n);
                }
                byte[] digest = md.digest();
                StringBuilder hex = new StringBuilder();
                for (byte b : digest) hex.append(String.format(Locale.US, "%02x", b & 0xff));
                if (!hex.toString().equalsIgnoreCase(expectedSha256.trim())) return false;
            }
            return true;
        } catch (Throwable t) {
            return false;
        }
    }

    private void launchInAppInstaller(java.io.File apkFile) {
        if (Build.VERSION.SDK_INT >= 26 && !getPackageManager().canRequestPackageInstalls()) {
            confirm("Izinkan Instalasi",
                    "Aktifkan izin \"Instal aplikasi tidak dikenal\" untuk Ramzy agar update bisa langsung dipasang dari dalam aplikasi.",
                    () -> {
                        try {
                            startActivity(new Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                                    Uri.parse("package:" + getPackageName())));
                        } catch (Exception e) {
                            toast("Buka Pengaturan → Instal aplikasi tidak dikenal.");
                        }
                    });
            return;
        }
        try {
            Uri uri = RamzyFileProvider.uriFor(apkFile);
            Intent install = new Intent(Intent.ACTION_VIEW);
            install.setDataAndType(uri, "application/vnd.android.package-archive");
            install.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION | Intent.FLAG_ACTIVITY_NEW_TASK);
            startActivity(install);
        } catch (Exception e) {
            toast("Gagal membuka installer: " + e.getMessage());
        }
    }

    private void finishOnboarding() {
        prefs.setOnboardingDone(true);
        prefs.set("intro_v2_done", true);
        introPermRefresh = null;
        FrameLayout oldOverlay = splashOverlay;
        if (oldOverlay != null && oldOverlay.getParent() instanceof ViewGroup) {
            ((ViewGroup) oldOverlay.getParent()).removeView(oldOverlay);
        }
        applyThemeChoice();
        buildScaffold();
        showTab(TAB_DASH);
        ui.postDelayed(() -> { showSupportCreatorDialog(); checkForUpdate(false); }, 550);
        if (oldOverlay != null && rootStack != null) {
            splashOverlay = oldOverlay;
            rootStack.addView(splashOverlay, new FrameLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
            splashOverlay.animate().alpha(0f).scaleX(1.03f).scaleY(1.03f).setDuration(280)
                    .setInterpolator(new android.view.animation.DecelerateInterpolator())
                    .withEndAction(() -> {
                        if (splashOverlay != null && rootStack != null) {
                            rootStack.removeView(splashOverlay);
                            splashOverlay = null;
                        }
                    }).start();
        }
    }

    // ================= Focus Mode =================

    private void buildFocus(LinearLayout page) {
        page.addView(screenTitle("Focus Mode"));
        boolean on = prefs.focusServiceOn();
        int focusedCount = prefs.focusApps().size();
        boolean sessionActive = Sched.sessionActive(prefs);
        if (sessionActive) focusSessionOpen = true;

        // Hero status ringkas
        LinearLayout hero = Ui.col(this);
        hero.setBackground(Ui.darkCard(this, 24));
        hero.setPadding(Ui.dp(this, 16), Ui.dp(this, 16), Ui.dp(this, 16), Ui.dp(this, 16));
        hero.setLayoutParams(new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        Ui.margins(hero, this, 0, 0, 0, 14);
        LinearLayout heroRow = Ui.row(this);
        heroRow.setGravity(Gravity.CENTER_VERTICAL);
        heroRow.addView(iconTile(Ui.I_GAMEPAD, Color.argb(48, 255, 255, 255), Color.WHITE, 46));
        LinearLayout heroCol = Ui.col(this);
        heroCol.setPadding(Ui.dp(this, 12), 0, 0, 0);
        TextView heroTitle = Ui.textW(this, sessionActive
                ? tr3("Sesi Fokus Berjalan", "Focus Session Running", "Sesion de enfoque en curso")
                : on ? "Focus Mode Siaga" : "Focus Mode Nonaktif",
                17.5f, Color.WHITE, 800);
        heroTitle.setSingleLine(true);
        heroTitle.setEllipsize(android.text.TextUtils.TruncateAt.END);
        heroCol.addView(heroTitle);
        String active = prefs.activeFocus();
        TextView heroSub = Ui.text(this, sessionActive
                ? tr3("Berakhir " + Sched.fmtClock(Sched.sessionUntil(prefs))
                                + " • ringan maks 8 app ≥140MB",
                        "Ends " + Sched.fmtClock(Sched.sessionUntil(prefs))
                                + " • light, up to 8 apps ≥140MB",
                        "Termina " + Sched.fmtClock(Sched.sessionUntil(prefs))
                                + " • ligero, hasta 8 apps ≥140MB")
                : !active.isEmpty()
                ? "Menjaga: " + Apps.labelOf(this, active)
                : focusedCount + " aplikasi fokus • profil " + prefs.boostProfileName(),
                12.5f, Ui.DARK_SUB, false);
        heroSub.setMaxLines(2);
        heroSub.setEllipsize(android.text.TextUtils.TruncateAt.END);
        heroCol.addView(heroSub);
        heroRow.addView(heroCol, Ui.lpWeight(1));
        hero.addView(heroRow);
        // Nyala/mati = switch, bukan tombol besar (mobile-ui-rapi §6).
        LinearLayout switchRow = Ui.row(this);
        switchRow.setGravity(Gravity.CENTER_VERTICAL);
        switchRow.setMinimumHeight(Ui.dp(this, 56));
        Ui.margins(switchRow, this, 0, 8, 0, 0);
        TextView switchLbl = Ui.textW(this, "Focus Mode", 16, Color.WHITE, 600);
        LinearLayout.LayoutParams slLp = Ui.lpWeight(1);
        slLp.setMargins(0, 0, Ui.dp(this, 16), 0);
        switchRow.addView(switchLbl, slLp);
        Ui.Toggle focusToggle = new Ui.Toggle(this, on);
        focusToggle.setContentDescription("Focus Mode");
        focusToggle.setListener(v -> {
            if (v) {
                startFocusService(null);
            } else {
                FocusService.stop(this);
                prefs.setFocusServiceOn(false);
                showTab(TAB_FOCUS);
            }
        });
        switchRow.addView(focusToggle);
        hero.addView(switchRow);
        page.addView(hero);

        // (a) Container Mode Fokus utama
        LinearLayout mainBody = FeaturePages.expandable(this, page, Ui.I_TARGET,
                Ui.TINT_CREAM, Ui.INDIGO_DEEP,
                tr3("Mode Fokus Utama", "Main Focus Mode", "Modo enfoque principal"),
                tr3("Profil " + prefs.boostProfileName()
                                + (prefs.autoKillBg() ? " • Auto-kill" : "")
                                + (prefs.overlay() ? " • Overlay" : ""),
                        "Profile " + prefs.boostProfileName()
                                + (prefs.autoKillBg() ? " • Auto-kill" : "")
                                + (prefs.overlay() ? " • Overlay" : ""),
                        "Perfil " + prefs.boostProfileName()
                                + (prefs.autoKillBg() ? " • Auto-kill" : "")
                                + (prefs.overlay() ? " • Overlay" : "")),
                focusMainOpen, false, open -> focusMainOpen = open);
        mainBody.addView(toggleRow("Optimasi Saat HP Menyala",
                "Bersihkan RAM 2 tahap otomatis setelah restart.",
                prefs.bootOptimize(), v -> {
                    prefs.setBootOptimize(v);
                    toast(v ? "Optimasi saat HP menyala: AKTIF" : "Optimasi saat HP menyala: mati");
                }));
        mainBody.addView(toggleRow("Auto-Kill Background",
                "Hentikan aplikasi non-sistem boros RAM saat fokus aktif.",
                prefs.autoKillBg(), v -> prefs.set("auto_kill_bg", v)));
        mainBody.addView(toggleRow("Kill App on Exit",
                "Tutup aplikasi fokus otomatis setelah kamu keluar.",
                prefs.killOnExit(), v -> prefs.set("kill_on_exit", v)));
        mainBody.addView(toggleRow("Pembersihan Berkala",
                "Pembersihan ringan tiap 5 menit selama aplikasi fokus tampil (maks 8 app latar besar).",
                prefs.periodicBoost(), v -> prefs.set("periodic_boost", v)));
        LinearLayout profileCol = Ui.col(this);
        profileCol.setPadding(0, Ui.dp(this, 8), 0, Ui.dp(this, 4));
        profileCol.addView(Ui.textW(this, "Profil Boost", 13.5f, Ui.INK, 700));
        profileCol.addView(Ui.text(this,
                "Lembut: >80 MB • Normal: >20 MB • Ekstrem: semua + batasi wakeup.",
                11.5f, Ui.SUB, false));
        mainBody.addView(profileCol);
        mainBody.addView(chipRow(new String[]{"Lembut", "Normal", "Ekstrem"},
                prefs.boostProfileName(), name -> {
                    prefs.setBoostProfile("Lembut".equals(name) ? 0 : "Ekstrem".equals(name) ? 2 : 1);
                    toast("Profil boost: " + name);
                }));
        mainBody.addView(toggleRow("Hemat Bandwidth Background",
                "Batasi jaringan aplikasi lain saat Focus Mode aktif.",
                prefs.bandwidthSaver(), v -> {
                    prefs.setBandwidthSaver(v);
                    toast(v ? "Hemat bandwidth: AKTIF saat Focus Mode" : "Hemat bandwidth: mati");
                }));
        mainBody.addView(toggleRow("Overlay RAM + Ping",
                "Kapsul kecil persen RAM & ping melayang di layar.",
                prefs.overlay(), v -> {
                    if (v && !Settings.canDrawOverlays(this)) {
                        prefs.set("overlay", false);
                        confirm("Izin Overlay",
                                "Aktifkan izin \"Tampil di atas aplikasi lain\" untuk Ramzy.",
                                () -> startActivity(new Intent(
                                        Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                                        Uri.parse("package:" + getPackageName()))));
                    } else {
                        prefs.set("overlay", v);
                        if (prefs.focusServiceOn()) FocusService.start(this, null);
                    }
                }));
        FeaturePages.buildProfilesBody(this, mainBody);
        if (!on) {
            TextView offNote = Ui.text(this, tr3(
                    "Focus Mode mati — pengaturan di atas berlaku saat dinyalakan.",
                    "Focus Mode is off — settings above apply when turned on.",
                    "Enfoque apagado — los ajustes aplican al encenderlo."),
                    13, Ui.SUB, false);
            offNote.setPadding(0, Ui.dp(this, 8), 0, 0);
            mainBody.addView(offNote);
            for (int i = 0; i < mainBody.getChildCount() - 1; i++) {
                mainBody.getChildAt(i).setAlpha(0.55f);
            }
        }

        // (b) Container Sesi Fokus Terjadwal — dibedakan visualnya (gelap)
        LinearLayout sessionBody = FeaturePages.expandable(this, page, Ui.I_HISTORY,
                Ui.YELLOW, Ui.ON_YELLOW,
                tr3("Sesi Fokus Terjadwal", "Scheduled Focus Session",
                        "Sesion de enfoque programada"),
                sessionActive
                        ? tr3("Berjalan sampai " + Sched.fmtClock(Sched.sessionUntil(prefs)),
                                "Running until " + Sched.fmtClock(Sched.sessionUntil(prefs)),
                                "En curso hasta " + Sched.fmtClock(Sched.sessionUntil(prefs)))
                        : Sched.windowOn(prefs)
                        ? tr3("Jadwal " + Sched.fmtMin(Sched.winStartMin(prefs))
                                        + "-" + Sched.fmtMin(Sched.winEndMin(prefs))
                                        + " • " + Sched.durMin(prefs) + " menit",
                                "Schedule " + Sched.fmtMin(Sched.winStartMin(prefs))
                                        + "-" + Sched.fmtMin(Sched.winEndMin(prefs))
                                        + " • " + Sched.durMin(prefs) + " min",
                                "Horario " + Sched.fmtMin(Sched.winStartMin(prefs))
                                        + "-" + Sched.fmtMin(Sched.winEndMin(prefs))
                                        + " • " + Sched.durMin(prefs) + " min")
                        : tr3("Atur durasi & jam optimalisasi HP",
                                "Set duration & phone optimization times",
                                "Ajusta duracion y horas de optimizacion"),
                focusSessionOpen, true, open -> focusSessionOpen = open);
        // Isi sesi di atas permukaan terang agar teks terbaca di tema apa pun:
        // bungkus dengan kartu solid di dalam container gelap.
        LinearLayout sessionInner = Ui.col(this);
        sessionInner.setBackground(Ui.card(this, 18));
        sessionInner.setPadding(Ui.dp(this, 12), Ui.dp(this, 12), Ui.dp(this, 12), Ui.dp(this, 12));
        sessionBody.addView(sessionInner);
        FeaturePages.buildSessionBody(this, sessionInner);

        // (c) Container daftar aplikasi/game fokus
        LinearLayout listBody = FeaturePages.expandable(this, page, Ui.I_GAMEPAD,
                Ui.TINT_LAV, Ui.INDIGO_DEEP,
                tr3("Aplikasi Fokus (" + focusedCount + ")",
                        "Focus Apps (" + focusedCount + ")",
                        "Apps de enfoque (" + focusedCount + ")"),
                tr3("Game & aplikasi yang dijaga saat Focus Mode aktif",
                        "Games & apps protected while Focus Mode is on",
                        "Juegos y apps protegidas con el Modo Enfoque"),
                focusListOpen, false, open -> focusListOpen = open);
        final LinearLayout focusListBox = Ui.col(this);
        final LinearLayout filterHolder = Ui.col(this);
        listBody.addView(searchField("Cari game atau aplikasi…", focusSearch, q -> {
            focusSearch = q;
            focusPageCap = 60;
            populateFocusList(focusListBox);
        }));
        listBody.addView(filterHolder);
        Runnable renderFilters = new Runnable() {
            @Override public void run() {
                filterHolder.removeAllViews();
                filterHolder.addView(chipRow(new String[]{"Fokus Saya", "Game", "Aplikasi Biasa"},
                        focusFilter, f -> {
                            focusFilter = f;
                            focusPageCap = 60;
                            this.run();
                            populateFocusList(focusListBox);
                        }));
            }
        };
        renderFilters.run();
        listBody.addView(focusListBox);
        populateFocusList(focusListBox);
    }

    void populateFocusList(final LinearLayout box) {
        box.removeAllViews();
        if (!appsLoaded) {
            box.addView(emptyState("Memuat daftar aplikasi…",
                    "Ramzy mengambil daftar aplikasi dari cache agar tetap ringan."));
            return;
        }
        Set<String> focusSet = prefs.focusApps();
        List<Apps.App> shown = new ArrayList<>();
        String q = focusSearch.toLowerCase(Locale.ROOT);
        for (Apps.App a : apps) {
            if (a.system || a.pkg.equals(getPackageName())) continue;
            if (!a.hasLauncher && !"Fokus Saya".equals(focusFilter)) continue;
            if ("Game".equals(focusFilter) && !a.game) continue;
            if ("Aplikasi Biasa".equals(focusFilter) && a.game) continue;
            if ("Fokus Saya".equals(focusFilter) && !focusSet.contains(a.pkg)) continue;
            if (!q.isEmpty() && !a.label.toLowerCase(Locale.ROOT).contains(q)) continue;
            shown.add(a);
        }
        shown.sort((x, y) -> {
            boolean xf = focusSet.contains(x.pkg), yf = focusSet.contains(y.pkg);
            if (xf != yf) return xf ? -1 : 1;
            return x.label.compareToIgnoreCase(y.label);
        });
        if ("Game".equals(focusFilter) && shown.isEmpty()) {
            box.addView(emptyState("Belum ada game terdeteksi",
                    "Kalau game tidak muncul di sini, pilih filter \"Aplikasi Biasa\" lalu tambahkan ke Fokus."));
            return;
        }
        if ("Fokus Saya".equals(focusFilter) && shown.isEmpty()) {
            box.addView(emptyState("Daftar fokus masih kosong",
                    "Pilih filter \"Game\" atau \"Aplikasi Biasa\" untuk menambahkan aplikasi ke Focus Mode."));
            return;
        }
        if (shown.isEmpty()) {
            box.addView(emptyState("Tidak ada aplikasi yang cocok",
                    "Coba kata kunci lain atau ubah filter di atas."));
            return;
        }
        int cap = Math.min(shown.size(), focusPageCap);
        for (int i = 0; i < cap; i++) {
            box.addView(focusRow(shown.get(i), focusSet, box));
        }
        if (shown.size() > cap) {
            TextView more = Ui.pillButton(this,
                    "Tampilkan lebih banyak (" + (shown.size() - cap) + " tersisa)",
                    Ui.TINT_GREY, Ui.INK, 12.5f);
            more.setGravity(Gravity.CENTER);
            Ui.margins(more, this, 0, 4, 0, 8);
            more.setOnClickListener(v -> {
                focusPageCap += 60;
                populateFocusList(box);
            });
            box.addView(more, new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        }
            translateTree(box);
    }

    LinearLayout focusRow(Apps.App a, Set<String> focusSet, final LinearLayout parentBox) {
        boolean focused = focusSet.contains(a.pkg);
        LinearLayout row = Ui.row(this);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setBackground(Ui.card(this, 18));
        row.setPadding(Ui.dp(this, 12), Ui.dp(this, 11), Ui.dp(this, 12), Ui.dp(this, 11));
        row.setLayoutParams(new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        Ui.margins(row, this, 0, 0, 0, 10);
        row.addView(appIconView(a, a.game ? Ui.TINT_LAV : Ui.TINT_SKY));
        LinearLayout col = Ui.col(this);
        col.setPadding(Ui.dp(this, 12), 0, Ui.dp(this, 8), 0);
        TextView name = Ui.textW(this, a.label, 14, Ui.INK, 600);
        name.setSingleLine(true);
        name.setEllipsize(android.text.TextUtils.TruncateAt.END);
        col.addView(name);
        col.addView(Ui.text(this, (a.game ? "Game" : "Aplikasi")
                + (a.ramKb >= 0 ? " • " + Ram.mb(a.ramKb) : ""), 11.5f, Ui.SUB, false));
        row.addView(col, Ui.lpWeight(1));

        if (focused) {
            LinearLayout playWrap = Ui.col(this);
            playWrap.setGravity(Gravity.CENTER);
            playWrap.setContentDescription("Buka dan fokuskan " + a.label);
            playWrap.setLayoutParams(Ui.lp(Ui.dp(this, 40), Ui.dp(this, 40)));
            playWrap.setClickable(true);
            Ui.touchScale(playWrap);
            playWrap.addView(Ui.icon(this, Ui.I_PLAY, Ui.INDIGO_DEEP, 20));
            playWrap.setOnClickListener(v -> startFocusService(a.pkg));
            row.addView(playWrap);
        }
        TextView btn = Ui.pillButton(this, focused ? "Aktif" : "Tambah",
                focused ? Ui.DARK_CARD : Ui.TINT_CREAM,
                focused ? Ui.ACCENT_ON_DARK : Ui.INDIGO_DEEP, 12f);
        btn.setPadding(Ui.dp(this, 12), Ui.dp(this, 8), Ui.dp(this, 12), Ui.dp(this, 8));
        btn.setOnClickListener(v -> {
            boolean added = prefs.toggleFocus(a.pkg);
            toast(added ? a.label + " ditambahkan ke Focus Mode."
                    : a.label + " dihapus dari Focus Mode.");
            populateFocusList(parentBox);
        });
        row.addView(btn);
        return row;
    }

    // ================= Security =================

    private void buildSecurity(LinearLayout page) {
        page.addView(screenTitle("Keamanan"));
        int susp = suspiciousCount();
        LinearLayout hero = card(page, 24);
        hero.setGravity(Gravity.CENTER_HORIZONTAL);
        LinearLayout shieldWrap = Ui.col(this);
        shieldWrap.setGravity(Gravity.CENTER);
        shieldWrap.setBackground(Ui.rounded(susp > 0 ? Ui.TINT_ROSE : Ui.TINT_MINT, 999, this));
        shieldWrap.setLayoutParams(Ui.lp(Ui.dp(this, 84), Ui.dp(this, 84)));
        shieldWrap.addView(Ui.icon(this, Ui.I_SHIELD, susp > 0 ? Ui.RED : Ui.GREEN, 44));
        hero.addView(shieldWrap);
        TextView title = Ui.text(this,
                !scanned ? "Belum dipindai"
                        : susp == 0 ? "Aman! Tidak ada yang mencurigakan"
                        : susp + " aplikasi mencurigakan",
                17, Ui.INK, true);
        title.setGravity(Gravity.CENTER);
        title.setPadding(0, Ui.dp(this, 12), 0, Ui.dp(this, 8));
        hero.addView(title);
        TextView desc = Ui.text(this,
                tr3("Pemeriksaan heuristik lokal: sumber instalasi, ikon tersembunyi, kombinasi izin berisiko, dan aktivitas background yang tidak wajar. Hasilnya petunjuk untuk ditinjau, bukan vonis malware. Semua diproses di perangkat.",
                "Local heuristic check: install source, hidden icons, risky permission combos, and unusual background activity. Results are hints to review, not a malware verdict. Everything runs on-device.",
                "Revision heuristica local: origen de instalacion, iconos ocultos, permisos riesgosos y actividad en fondo inusual. Son pistas para revisar, no un veredicto de malware. Todo se procesa en el dispositivo."),
                12.5f, Ui.SUB, false);
        desc.setGravity(Gravity.CENTER);
        desc.setPadding(Ui.dp(this, 8), 0, Ui.dp(this, 8), Ui.dp(this, 16));
        hero.addView(desc);
        TextView scan = Ui.gradientButton(this, scanned ? "Pindai Lagi" : "Pindai Sekarang");
        scan.setOnClickListener(v -> runScan());
        hero.addView(scan);

        LinearLayout settings = card(page, 18);
        settings.addView(toggleRow("Auto-Kill Mencurigakan",
                "Langsung hentikan proses mencurigakan setelah pemindaian.",
                prefs.autoKillSuspicious(), v -> prefs.set("auto_kill_suspicious", v)));

        buildPrivacyCard(page);

        if (scanned) {
            List<Apps.App> findings = new ArrayList<>();
            for (Apps.App a : apps) if (a.suspicious()) findings.add(a);
            findings.sort((x, y) -> Integer.compare(y.riskScore, x.riskScore));
            if (!findings.isEmpty()) page.addView(sectionTitle("Temuan"));
            for (Apps.App a : findings) page.addView(findingRow(a));
        }
    }

    private List<String[]> privacyRows;
    private boolean privacyLoading;

    private void buildPrivacyCard(LinearLayout page) {
        page.addView(sectionTitle("Audit Izin Sensitif"));
        LinearLayout c = card(page, 18);
        if (privacyRows == null) {
            c.addView(Ui.text(this, "Memeriksa izin kamera, mikrofon, lokasi, overlay, dan accessibility...",
                    13, Ui.SUB, false));
            if (!privacyLoading) {
                privacyLoading = true;
                safeBg(() -> {
                    List<String[]> rows = new ArrayList<>();
                    try {
                        android.content.pm.PackageManager pm = getPackageManager();
                        for (Apps.App a : apps) {
                            if (a.system) continue;
                            android.content.pm.PackageInfo pi = pm.getPackageInfo(
                                    a.pkg, android.content.pm.PackageManager.GET_PERMISSIONS);
                            if (pi.requestedPermissions == null) continue;
                            List<String> hits = new ArrayList<>();
                            List<String> rawPerms = new ArrayList<>();
                            for (String perm : pi.requestedPermissions) {
                                if (perm.equals("android.permission.CAMERA")) { hits.add("Kamera"); rawPerms.add(perm); }
                                else if (perm.equals("android.permission.RECORD_AUDIO")) { hits.add("Mikrofon"); rawPerms.add(perm); }
                                else if (perm.contains("ACCESS_FINE_LOCATION")
                                        || perm.contains("ACCESS_COARSE_LOCATION")) {
                                    if (!hits.contains("Lokasi")) hits.add("Lokasi");
                                    if (!rawPerms.contains(perm)) rawPerms.add(perm);
                                } else if (perm.equals("android.permission.SYSTEM_ALERT_WINDOW")) hits.add("Overlay");
                            }
                            boolean acc = false;
                            try {
                                android.content.pm.PackageInfo si = pm.getPackageInfo(a.pkg,
                                        android.content.pm.PackageManager.GET_SERVICES);
                                if (si.services != null) {
                                    for (android.content.pm.ServiceInfo svc : si.services) {
                                        if ("android.permission.BIND_ACCESSIBILITY_SERVICE"
                                                .equals(svc.permission)) acc = true;
                                    }
                                }
                            } catch (Exception ignored) { }
                            if (acc) hits.add("Accessibility");
                            if (hits.size() >= 2) {
                                rows.add(new String[]{a.label, a.pkg,
                                        String.join(" • ", hits),
                                        String.join(",", rawPerms)});
                            }
                        }
                    } catch (Exception ignored) { }
                    // Terakhir dipakai dari UsageStats (nyata, bukan perkiraan).
                    java.util.Map<String, Long> lastUsed = new java.util.HashMap<>();
                    try {
                        android.app.usage.UsageStatsManager usm =
                                (android.app.usage.UsageStatsManager)
                                        getSystemService(USAGE_STATS_SERVICE);
                        if (usm != null) {
                            long nowMs = System.currentTimeMillis();
                            java.util.List<android.app.usage.UsageStats> stats =
                                    usm.queryUsageStats(
                                            android.app.usage.UsageStatsManager.INTERVAL_DAILY,
                                            nowMs - 90L * 24 * 3600_000L, nowMs);
                            if (stats != null) {
                                for (android.app.usage.UsageStats u : stats) {
                                    Long prev = lastUsed.get(u.getPackageName());
                                    if (prev == null || u.getLastTimeUsed() > prev) {
                                        lastUsed.put(u.getPackageName(), u.getLastTimeUsed());
                                    }
                                }
                            }
                        }
                    } catch (Throwable ignored) { }
                    for (String[] r : rows) {
                        Long lu = lastUsed.get(r[1]);
                        r[2] = r[2] + " • " + (lu == null || lu == 0
                                ? tr3("belum pernah tampil (90 hari)",
                                        "never on screen (90 days)",
                                        "nunca en pantalla (90 dias)")
                                : tr3("terakhir ", "last used ", "ultimo uso ")
                                        + android.text.format.DateUtils.getRelativeTimeSpanString(
                                                lu, System.currentTimeMillis(),
                                                android.text.format.DateUtils.DAY_IN_MILLIS));
                    }
                    rows.sort((x, y) -> y[2].length() - x[2].length());
                    privacyRows = rows;
                    privacyLoading = false;
                    ui.post(() -> { if (tab == TAB_MORE) showTab(TAB_MORE); });
                });
            }
            return;
        }
        if (privacyRows.isEmpty()) {
            c.addView(Ui.text(this, "Tidak ada aplikasi non-sistem dengan kombinasi izin sensitif.",
                    13, Ui.SUB, false));
            return;
        }
        c.addView(Ui.text(this, privacyRows.size()
                + " aplikasi memakai 2+ izin sensitif. Ketuk untuk membuka info aplikasi.",
                12.5f, Ui.SUB, false));
        int shown = 0;
        for (String[] r : privacyRows) {
            if (shown++ >= 15) break;
            LinearLayout row = Ui.row(this);
            row.setPadding(0, Ui.dp(this, 8), 0, Ui.dp(this, 8));
            row.setClickable(true);
            row.setOnClickListener(v -> showPrivacyDialog(r));
            LinearLayout col = Ui.col(this);
            TextView name = Ui.textW(this, r[0], 14, Ui.INK, 600);
            name.setSingleLine(true);
            name.setEllipsize(android.text.TextUtils.TruncateAt.END);
            col.addView(name);
            col.addView(Ui.text(this, r[2], 12, Ui.AMBER, false));
            row.addView(col, Ui.lpWeight(1));
            row.addView(Ui.icon(this, Ui.I_INFO, Ui.FAINT, 20));
            c.addView(row);
        }
    }

    void openAppInfo(String pkg) {
        try {
            startActivity(new Intent(android.provider.Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                    Uri.parse("package:" + pkg)));
        } catch (Exception ignored) { }
    }

    private void showPrivacyDialog(final String[] r) {
        String[] options = {
                tr3("Cabut izin sensitif (Shizuku)", "Revoke sensitive permissions (Shizuku)",
                        "Revocar permisos sensibles (Shizuku)"),
                tr3("Buka info aplikasi", "Open app info", "Abrir info de la app")};
        Dialogs.items(this, r[0], r[2], options, which -> {
                    if (which == 1) {
                        openAppInfo(r[1]);
                        return;
                    }
                    if (!Priv.fullControl(this)) {
                        toast(tr3("Cabut izin langsung butuh Shizuku/root. Membuka info aplikasi…",
                                "Direct revoke needs Shizuku/root. Opening app info…",
                                "Revocar directo necesita Shizuku/root. Abriendo info…"));
                        openAppInfo(r[1]);
                        return;
                    }
                    confirm(tr3("Cabut izin?", "Revoke permissions?", "Revocar permisos?"),
                            tr3("Izin kamera/mikrofon/lokasi " + r[0]
                                            + " dicabut. Aplikasi bisa memintanya lagi saat dibuka.",
                                    "Camera/microphone/location permissions of " + r[0]
                                            + " will be revoked. The app may ask again when opened.",
                                    "Se revocaran camara/microfono/ubicacion de " + r[0]
                                            + ". La app puede pedirlos de nuevo."),
                            () -> safeBg(() -> {
                                int done = 0;
                                if (r.length > 3 && !r[3].isEmpty()) {
                                    for (String perm : r[3].split(",")) {
                                        if (PrivTools.revokePermission(this, prefs, r[1], perm)) done++;
                                    }
                                }
                                final int doneF = done;
                                ui.post(() -> toast(doneF > 0
                                        ? tr3(doneF + " izin dicabut dari " + r[0] + ".",
                                                doneF + " permissions revoked from " + r[0] + ".",
                                                doneF + " permisos revocados de " + r[0] + ".")
                                        : tr3("Tidak ada izin yang berhasil dicabut.",
                                                "No permissions were revoked.",
                                                "Ningun permiso revocado.")));
                            }));
                });
    }

    private LinearLayout findingRow(Apps.App a) {
        LinearLayout row = Ui.row(this);
        row.setBackground(Ui.card(this, 18));
        row.setPadding(Ui.dp(this, 12), Ui.dp(this, 12), Ui.dp(this, 12), Ui.dp(this, 12));
        row.setLayoutParams(new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        Ui.margins(row, this, 0, 0, 0, 10);
        row.addView(appIconView(a, Ui.TINT_ROSE));
        LinearLayout col = Ui.col(this);
        col.setPadding(Ui.dp(this, 12), 0, Ui.dp(this, 8), 0);
        LinearLayout nameRow = Ui.row(this);
        TextView name = Ui.textW(this, a.label, 14, Ui.INK, 600);
        name.setSingleLine(true);
        name.setEllipsize(android.text.TextUtils.TruncateAt.END);
        nameRow.addView(name, Ui.lpWeight(1));
        TextView badge = Ui.badge(this, "Skor " + a.riskScore, Ui.TINT_ROSE, Ui.RED);
        LinearLayout.LayoutParams blp = Ui.lp(ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT);
        blp.setMargins(Ui.dp(this, 8), 0, 0, 0);
        nameRow.addView(badge, blp);
        col.addView(nameRow);
        StringBuilder reasons = new StringBuilder();
        for (String r : a.riskReasons) {
            if (reasons.length() > 0) reasons.append(" • ");
            reasons.append(r);
        }
        if (a.ramKb >= 0) reasons.append(" • ").append(Ram.mb(a.ramKb));
        col.addView(Ui.text(this, reasons.toString(), 12, Ui.SUB, false));
        row.addView(col, Ui.lpWeight(1));

        LinearLayout actions = Ui.col(this);
        TextView kill = Ui.pillButton(this, "Kill", Ui.RED, Color.WHITE, 12.5f);
        kill.setPadding(Ui.dp(this, 16), Ui.dp(this, 8), Ui.dp(this, 16), Ui.dp(this, 8));
        kill.setOnClickListener(v -> endTask(a));
        actions.addView(kill);
        TextView info = Ui.pillButton(this, "Info", Ui.TINT_GREY, Ui.INK, 12.5f);
        info.setPadding(Ui.dp(this, 16), Ui.dp(this, 8), Ui.dp(this, 16), Ui.dp(this, 8));
        Ui.margins(info, this, 0, 8, 0, 0);
        info.setOnClickListener(v -> {
            Intent i = new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                    Uri.parse("package:" + a.pkg));
            startActivity(i);
        });
        actions.addView(info);
        row.addView(actions);
        return row;
    }

    private void runScan() {
        toast("Memindai aplikasi…");
        safeBg(() -> {
            List<Apps.App> loaded = Apps.loadAll(this);
            Apps.fillRam(this, loaded);
            for (Apps.App a : loaded) Apps.scoreRisk(this, a);
            Apps.sortByRam(loaded);
            int susp = 0;
            List<String> toKill = new ArrayList<>();
            Set<String> keep = Apps.protectedPkgs(this, prefs, getPackageName());
            for (Apps.App a : loaded) {
                if (a.suspicious()) {
                    susp++;
                    if (prefs.autoKillSuspicious() && a.running && !keep.contains(a.pkg)) {
                        toKill.add(a.pkg);
                    }
                }
            }
            int killed = toKill.isEmpty() ? 0 : Priv.forceStop(this, toKill);
            final int suspF = susp;
            ui.post(() -> {
                apps = loaded;
                appsLoaded = true;
                scanned = true;
                toast(suspF == 0 ? "Pemindaian selesai: aman."
                        : "Ditemukan " + suspF + " aplikasi mencurigakan"
                        + (killed > 0 ? ", " + killed + " langsung dihentikan." : "."));
                if (tab == TAB_MORE || tab == TAB_DASH) showTab(tab);
            });
        });
    }

    LinearLayout emptyState(String title, String desc) {
        LinearLayout c = card(new LinearLayout(this), 18);
        c.removeAllViews();
        c.setGravity(Gravity.CENTER_HORIZONTAL);
        c.addView(mascotView(72, 20));
        TextView t = Ui.text(this, title, 15, Ui.INK, true);
        t.setGravity(Gravity.CENTER);
        t.setPadding(0, Ui.dp(this, 12), 0, Ui.dp(this, 4));
        c.addView(t);
        TextView d = Ui.text(this, desc, 12.5f, Ui.SUB, false);
        d.setGravity(Gravity.CENTER);
        c.addView(d);
        // card() menempel ke parent sementara; lepas agar bisa ditambah ke page.
        ((ViewGroup) c.getParent()).removeView(c);
        return c;
    }


    private EditText findEditText(View v) {
        if (v instanceof EditText) return (EditText) v;
        if (v instanceof ViewGroup) {
            ViewGroup g = (ViewGroup) v;
            for (int i = 0; i < g.getChildCount(); i++) {
                EditText r = findEditText(g.getChildAt(i));
                if (r != null) return r;
            }
        }
        return null;
    }

    // ================= Lainnya =================

    private String debloatFilter = "rekomendasi";
    private static final String[] BLOAT_PREFIX = {
        "com.miui.", "com.xiaomi.", "com.samsung.", "com.sec.", "com.oppo.",
        "com.coloros.", "com.vivo.", "com.bbk.", "com.realme.", "com.oneplus.",
        "com.transsion.", "com.infinix.", "com.tecno.", "com.itel.",
        "com.huawei.", "com.honor.", "com.asus.", "com.motorola.",
        "com.lge.", "com.sonymobile.", "com.facebook.", "com.netflix.",
        "com.spotify.", "com.amazon.", "com.microsoft.", "com.yahoo.",
        "com.google.android.apps.youtube", "com.google.android.music",
        "com.google.android.videos", "com.google.android.apps.magazines",
        "com.google.android.apps.books", "com.google.android.play.games"
    };
    private static final String[] CRITICAL = {
        "android", "com.android.systemui", "com.android.settings",
        "com.android.phone", "com.android.server.telecom",
        "com.google.android.gms", "com.google.android.gsf",
        "com.android.packageinstaller", "com.google.android.packageinstaller",
        "com.android.permissioncontroller", "com.android.shell",
        "com.android.providers.settings", "com.android.providers.media",
        "com.android.externalstorage", "com.android.documentsui",
        "com.android.vending", "com.google.android.webview", "com.android.webview",
        "com.android.bluetooth", "com.android.nfc",
        "com.android.providers.telephony", "com.android.providers.contacts",
        "com.android.providers.downloads", "com.android.keychain",
        "com.android.certinstaller", "com.android.captiveportallogin",
        "com.android.networkstack", "com.android.tethering",
        "com.google.android.modulemetadata", "com.android.modulemetadata",
        "com.google.android.permissioncontroller", "com.android.vpndialogs",
        "com.android.managedprovisioning", "com.android.storagemanager"
    };
    boolean isCriticalPkg(String pkg) {
        if (Priv.isProtectedPkg(this, pkg)) return true;
        for (String c : CRITICAL) if (c.equals(pkg)) return true;
        return pkg.contains("launcher") || pkg.contains("inputmethod")
                || pkg.contains("keyboard") || pkg.endsWith(".ime");
    }
    private boolean isBloat(String pkg) {
        for (String pre : BLOAT_PREFIX) if (pkg.startsWith(pre)) return true;
        return false;
    }

    private void buildDebloat(LinearLayout page) {
        page.addView(screenTitle("Hapus Bawaan HP"));
        LinearLayout info = card(page, 18);
        info.addView(Ui.text(this,
                "Hapus paksa aplikasi bawaan semua merk (Xiaomi, Samsung, Oppo, Vivo, "
                + "Realme, Infinix/Tecno/Itel, Huawei/Honor, Asus, Motorola, LG, Sony, dll) "
                + "dan aplikasi sistem tak terpakai yang makan storage.\n\n"
                + "Tanpa root: cukup Shizuku/Shizuku-Next aktif (prioritas). Root juga bisa. "
                + "Cara kerja: pm uninstall --user 0 — aplikasi hilang untuk akunmu, "
                + "APK sistem tetap di partisi jadi bisa dipulihkan kapan saja tanpa "
                + "flash ulang. Aplikasi kritis (SystemUI, Pengaturan, telepon, keyboard, "
                + "launcher, Shizuku, Ramzy) dikunci dan tidak bisa dihapus.\n\n" + "Tekan lama tombol Hapus Paksa untuk HAPUS PERMANEN (root saja, " + "backup APK otomatis ke /sdcard/RamzyBackup). Tanpa root, hapus " + "permanen dari partisi sistem dilarang Android — jalur tanpa root " + "di atas sudah menghilangkan aplikasi + datanya untuk akunmu.",
                12.5f, Ui.SUB, false));
        if (!Priv.fullControl(this)) {
            TextView warn = Ui.text(this,
                    "Mode saat ini: " + Priv.modeLabel(this)
                    + ". Aktifkan Shizuku-Next atau Root dulu agar hapus paksa bekerja.",
                    12.5f, Ui.RED, true);
            Ui.margins(warn, this, 0, 0, 0, 12);
            page.addView(warn);
        }
        page.addView(chipRow(new String[]{"Rekomendasi", "Semua Sistem"},
                "rekomendasi".equals(debloatFilter) ? "Rekomendasi" : "Semua Sistem", name -> {
                    debloatFilter = "Rekomendasi".equals(name) ? "rekomendasi" : "semua";
                    showTab(TAB_MORE);
                }));
        LinearLayout listWrap = Ui.col(this);
        Ui.margins(listWrap, this, 0, 12, 0, 0);
        listWrap.addView(Ui.text(this, "Memuat aplikasi sistem...", 13, Ui.SUB, false));
        page.addView(listWrap);
        safeBg(() -> {
            java.util.List<android.content.pm.ApplicationInfo> all =
                    getPackageManager().getInstalledApplications(0);
            java.util.List<Object[]> rows = new java.util.ArrayList<>();
            for (android.content.pm.ApplicationInfo ai : all) {
                boolean system = (ai.flags & android.content.pm.ApplicationInfo.FLAG_SYSTEM) != 0
                        || (ai.flags & android.content.pm.ApplicationInfo.FLAG_UPDATED_SYSTEM_APP) != 0;
                if (!system) continue;
                if ("rekomendasi".equals(debloatFilter) && !isBloat(ai.packageName)) continue;
                long size = 0;
                try { size = new java.io.File(ai.sourceDir).length(); } catch (Exception ignored) { }
                String label = String.valueOf(getPackageManager().getApplicationLabel(ai));
                rows.add(new Object[]{label, ai.packageName, size, isCriticalPkg(ai.packageName)});
            }
            rows.sort((a, b) -> Long.compare((Long) b[2], (Long) a[2]));
            ui.post(() -> {
                if (tab != TAB_MORE || !"debloat".equals(morePage)) return;
                listWrap.removeAllViews();
                if (rows.isEmpty()) {
                    listWrap.addView(Ui.text(this,
                            "Tidak ada aplikasi bawaan terdeteksi di kategori ini.",
                            13, Ui.SUB, false));
                    return;
                }
                int shown = 0;
                for (Object[] r : rows) {
                    if (shown++ >= 150) break;
                    String label = (String) r[0], pkg = (String) r[1];
                    long size = (Long) r[2]; boolean critical = (Boolean) r[3];
                    LinearLayout row = Ui.row(this);
                    row.setBackground(Ui.card(this, 18));
                    row.setPadding(Ui.dp(this, 12), Ui.dp(this, 12), Ui.dp(this, 12), Ui.dp(this, 12));
                    Ui.margins(row, this, 0, 0, 0, 10);
                    try {
                        ImageView appIcon = new ImageView(this);
                        appIcon.setImageDrawable(getPackageManager().getApplicationIcon(pkg));
                        appIcon.setLayoutParams(Ui.lp(Ui.dp(this, 42), Ui.dp(this, 42)));
                        Ui.margins(appIcon, this, 0, 0, 12, 0);
                        row.addView(appIcon);
                    } catch (Exception ignored) { }
                    LinearLayout col = Ui.col(this);
                    col.addView(Ui.textW(this, label, 14, Ui.INK, 700));
                    col.addView(Ui.text(this, pkg + " \u2022 " + Ram.mb(size / 1024),
                            11, Ui.SUB, false));
                    row.addView(col, Ui.lpWeight(1));
                    if (critical) {
                        row.addView(Ui.badge(this, "Dikunci", Ui.TINT_GREY, Ui.SUB));
                    } else {
                        TextView del = Ui.pillButton(this, "Hapus Paksa", Ui.RED, Color.WHITE, 12f);
                        del.setOnClickListener(v -> confirm("Hapus " + label + "?",
                                pkg + " akan dihapus untuk akunmu (tanpa root via Shizuku). "
                                + "Bisa dipulihkan nanti dari tombol Pulihkan. "
                                + "Pastikan ini bukan aplikasi yang kamu pakai.",
                                () -> safeBg(() -> {
                                    boolean ok = Priv.uninstallForUser(this, pkg);
                                    ui.post(() -> {
                                        toast(ok ? label + " terhapus. Storage lega!"
                                                : "Gagal menghapus. Cek Shizuku-Next/Root aktif.");
                                        showTab(TAB_MORE);
                                    });
                                })));
                        del.setOnLongClickListener(v -> {
                            confirm("Hapus PERMANEN " + label + "?",
                                    "Hanya root. APK sistem dihapus dari partisi "
                                    + "(backup otomatis ke /sdcard/RamzyBackup). "
                                    + "Tanpa root ini tidak bisa permanen — batas Android. "
                                    + "Yakin aplikasi ini tidak dipakai sistem?",
                                    () -> safeBg(() -> {
                                        String src = null;
                                        try { src = getPackageManager()
                                                .getApplicationInfo(pkg, 0).sourceDir; }
                                        catch (Exception ignored) { }
                                        boolean ok = Priv.permanentDeleteRoot(this, pkg, src);
                                        ui.post(() -> {
                                            toast(ok ? label + " terhapus permanen (backup di RamzyBackup)."
                                                    : "Gagal: butuh root aktif & partisi bisa remount.");
                                            showTab(TAB_MORE);
                                        });
                                    }));
                            return true;
                        });
                        row.addView(del);
                        TextView res = Ui.pillButton(this, "Pulihkan", Ui.TINT_GREY, Ui.INK, 12f);
                        Ui.margins(res, this, 8, 0, 0, 0);
                        res.setOnClickListener(v -> safeBg(() -> {
                            boolean ok = Priv.restoreForUser(this, pkg);
                            ui.post(() -> toast(ok ? label + " dipulihkan." : "Gagal memulihkan."));
                        }));
                        row.addView(res);
                    }
                    listWrap.addView(row);
                }
            });
        });
    }

    String morePage = "main";
    private void buildMore(LinearLayout page) {
        switch (morePage) {
            case "sec":
                page.addView(backRow("Lainnya", () -> { morePage = "main"; showTab(TAB_MORE); }));
                buildSecurity(page);
                break;
            case "charge":
                page.addView(backRow("Lainnya", () -> { morePage = "main"; showTab(TAB_MORE); }));
                buildCharge(page);
                break;
            case "debloat":
                page.addView(backRow("Lainnya", () -> { morePage = "main"; showTab(TAB_MORE); }));
                buildDebloat(page);
                break;
            case "settings":
                page.addView(backRow("Lainnya", () -> { morePage = "main"; settingsPage = "main"; showTab(TAB_MORE); }));
                buildSettings(page);
                break;
            case "history":
                page.addView(backRow("Lainnya", () -> { morePage = "main"; showTab(TAB_MORE); }));
                FeaturePages.buildHistoryPage(this, page);
                break;
            case "groups":
                page.addView(backRow("Lainnya", () -> { morePage = "main"; showTab(TAB_MORE); }));
                FeaturePages.buildGroupsPage(this, page);
                break;
            case "storage":
                page.addView(backRow("Lainnya", () -> { morePage = "main"; showTab(TAB_MORE); }));
                FeaturePages.buildStoragePage(this, page);
                break;
            case "bucket":
                page.addView(backRow("Lainnya", () -> { morePage = "main"; showTab(TAB_MORE); }));
                FeaturePages.buildBucketPage(this, page);
                break;
            case "power":
                page.addView(backRow("Lainnya", () -> { morePage = "main"; showTab(TAB_MORE); }));
                page.addView(screenTitle(tr3("Alat Power", "Power Tools", "Herramientas")));
                buildPowerCard(page);
                buildPermissionCard(page);
                break;
            case "setup":
                page.addView(backRow("Lainnya", () -> { morePage = "main"; showTab(TAB_MORE); }));
                FeaturePages.buildSetupPage(this, page);
                break;
            default:
                page.addView(screenTitle("Lainnya"));
                // Statistik seumur pakai: satu kartu, label sesuai arti angka.
                LinearLayout stats = card(page, 20);
                stats.setPadding(Ui.dp(this, 16), Ui.dp(this, 16), Ui.dp(this, 16), Ui.dp(this, 16));
                LinearLayout statsRow = Ui.row(this);
                statsRow.addView(statCell(prefs.statBoosts() + "x", "Boost"), Ui.lpWeight(1));
                statsRow.addView(statCell(String.valueOf(prefs.statKilled()),
                        tr3("Dihentikan", "Stopped", "Detenidas")), Ui.lpWeight(1));
                statsRow.addView(statCell(Ram.mb(prefs.statFreedKb()),
                        tr3("Total dibebaskan", "Total freed", "Total liberado")),
                        Ui.lpWeight(1));
                stats.addView(statsRow);

                // >6 menu: list berkelompok judul seksi, bukan grid kartu tinggi.
                page.addView(sectionTitle(tr3("Keamanan & sistem", "Security & system",
                        "Seguridad y sistema")));
                LinearLayout g1 = card(page, 20);
                g1.setPadding(Ui.dp(this, 16), Ui.dp(this, 8), Ui.dp(this, 16), Ui.dp(this, 8));
                g1.addView(moreRow(Ui.I_SHIELD, "Keamanan",
                        tr3("Scan aplikasi & audit izin", "App scan & permission audit",
                                "Escaneo y auditoria de permisos"), "sec"));
                g1.addView(divider());
                g1.addView(moreRow(Ui.I_CHECK,
                        tr3("Setup & Izin", "Setup & Permissions", "Configuracion y permisos"),
                        tr3("3 langkah + pulihkan efek", "3 steps + restore effects",
                                "3 pasos + restaurar efectos"), "setup"));
                g1.addView(divider());
                g1.addView(moreRow(Ui.I_PLUG, "Cas & Panas",
                        tr3("Suhu & penjaga baterai", "Temperature & battery guard",
                                "Temperatura y bateria"), "charge"));
                page.addView(sectionTitle(tr3("Alat power", "Power tools", "Herramientas")));
                LinearLayout g2 = card(page, 20);
                g2.setPadding(Ui.dp(this, 16), Ui.dp(this, 8), Ui.dp(this, 16), Ui.dp(this, 8));
                g2.addView(moreRow(Ui.I_SPARK,
                        tr3("Alat Power", "Power Tools", "Herramientas"),
                        tr3("Pangkas cache, suhu, mode dingin",
                                "Trim cache, temperature, cool mode",
                                "Cache, temperatura, modo frio"), "power"));
                g2.addView(divider());
                g2.addView(moreRow(Ui.I_FREEZE,
                        tr3("Grup Bekukan", "Freeze Groups", "Grupos de congelacion"),
                        tr3("Bekukan banyak aplikasi sekaligus",
                                "Freeze many apps at once",
                                "Congela muchas apps a la vez"), "groups"));
                g2.addView(divider());
                g2.addView(moreRow(Ui.I_CPU, "Bucket & AppOps",
                        tr3("Kontrol latar ala power user",
                                "Power-user background control",
                                "Control de fondo avanzado"), "bucket"));
                g2.addView(divider());
                g2.addView(moreRow(Ui.I_TRASH, "Hapus Bawaan HP",
                        tr3("Debloat aman tanpa root", "Safe debloat without root",
                                "Debloat seguro sin root"), "debloat"));
                page.addView(sectionTitle(tr3("Data & aplikasi", "Data & apps",
                        "Datos y apps")));
                LinearLayout g3 = card(page, 20);
                g3.setPadding(Ui.dp(this, 16), Ui.dp(this, 8), Ui.dp(this, 16), Ui.dp(this, 8));
                g3.addView(moreRow(Ui.I_CHART,
                        tr3("Riwayat", "History", "Historial"),
                        tr3("RAM, suhu & aplikasi terlaris",
                                "RAM, temperature & top apps",
                                "RAM, temperatura y apps top"), "history"));
                g3.addView(divider());
                g3.addView(moreRow(Ui.I_STORAGE,
                        tr3("Penyimpanan & Data", "Storage & Data",
                                "Almacenamiento y datos"),
                        tr3("Ukuran & kuota per aplikasi", "Size & data per app",
                                "Tamano y datos por app"), "storage"));
                g3.addView(divider());
                g3.addView(moreRow(Ui.I_TARGET,
                        tr3("Sesi Fokus", "Focus Session", "Sesion de enfoque"),
                        tr3("Durasi & jadwal optimalisasi",
                                "Duration & optimization schedule",
                                "Duracion y horario"), "focus-session"));
                page.addView(sectionTitle(tr3("Aplikasi", "App", "Aplicacion")));
                LinearLayout g4 = card(page, 20);
                g4.setPadding(Ui.dp(this, 16), Ui.dp(this, 8), Ui.dp(this, 16), Ui.dp(this, 8));
                g4.addView(moreRow(Ui.I_GEAR, "Pengaturan",
                        tr3("Tema, update, DPI, donasi", "Theme, updates, DPI, donate",
                                "Tema, actualizaciones, DPI, donar"), "settings"));
                break;
        }
    }

    private LinearLayout statCell(String val, String label) {
        LinearLayout c = Ui.col(this);
        c.setGravity(Gravity.CENTER);
        TextView v = Ui.textW(this, val, 18, Ui.INK, 800);
        v.setFontFeatureSettings("tnum");
        v.setSingleLine(true);
        v.setEllipsize(android.text.TextUtils.TruncateAt.END);
        v.setGravity(Gravity.CENTER);
        c.addView(v);
        TextView l = Ui.text(this, label, 12.5f, Ui.SUB, false);
        l.setSingleLine(true);
        l.setEllipsize(android.text.TextUtils.TruncateAt.END);
        l.setGravity(Gravity.CENTER);
        l.setPadding(0, Ui.dp(this, 4), 0, 0);
        c.addView(l);
        return c;
    }

    /** Baris menu Lainnya: ikon netral, judul item, deskripsi 1 baris, chevron kanan. */
    private LinearLayout moreRow(String icon, String title, String desc, String target) {
        LinearLayout row = Ui.row(this);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setMinimumHeight(Ui.dp(this, 56));
        row.setPadding(0, Ui.dp(this, 8), 0, Ui.dp(this, 8));
        row.setClickable(true);
        Ui.touchScale(row);
        row.setOnClickListener(v -> {
            if ("focus-session".equals(target)) {
                focusSessionOpen = true;
                showTab(TAB_FOCUS);
            } else {
                morePage = target;
                showTab(TAB_MORE);
            }
        });
        row.addView(iconTile(icon, Ui.TINT_GREY, Ui.INDIGO_DEEP, 40));
        LinearLayout col = Ui.col(this);
        col.setPadding(Ui.dp(this, 12), 0, Ui.dp(this, 12), 0);
        TextView t = Ui.textW(this, title, 16, Ui.INK, 600);
        t.setSingleLine(true);
        t.setEllipsize(android.text.TextUtils.TruncateAt.END);
        col.addView(t);
        TextView d = Ui.text(this, desc, 13, Ui.SUB, false);
        d.setSingleLine(true);
        d.setEllipsize(android.text.TextUtils.TruncateAt.END);
        col.addView(d);
        row.addView(col, Ui.lpWeight(1));
        row.addView(Ui.textW(this, "›", 18, Ui.FAINT, 600));
        return row;
    }

    // ================= Jaringan =================

    // ================= Cas & Panas =================
    private void buildCharge(LinearLayout page) {
        page.addView(sectionTitle("Cas & Panas"));
        android.content.Intent bat = registerReceiver(null,
                new android.content.IntentFilter(android.content.Intent.ACTION_BATTERY_CHANGED));
        int level = -1, temp10 = -1, volt = -1, status = -1, plugged = 0, health = -1;
        if (bat != null) {
            level = bat.getIntExtra(android.os.BatteryManager.EXTRA_LEVEL, -1);
            temp10 = bat.getIntExtra(android.os.BatteryManager.EXTRA_TEMPERATURE, -1);
            volt = bat.getIntExtra(android.os.BatteryManager.EXTRA_VOLTAGE, -1);
            status = bat.getIntExtra(android.os.BatteryManager.EXTRA_STATUS, -1);
            plugged = bat.getIntExtra(android.os.BatteryManager.EXTRA_PLUGGED, 0);
            health = bat.getIntExtra(android.os.BatteryManager.EXTRA_HEALTH, -1);
        }
        float tempC = temp10 / 10f;
        boolean charging = status == android.os.BatteryManager.BATTERY_STATUS_CHARGING
                || status == android.os.BatteryManager.BATTERY_STATUS_FULL;
        android.os.BatteryManager bm = (android.os.BatteryManager) getSystemService(BATTERY_SERVICE);
        long currentUa = bm == null ? 0 : bm.getLongProperty(
                android.os.BatteryManager.BATTERY_PROPERTY_CURRENT_NOW);
        long capacityUah = bm == null ? 0 : bm.getLongProperty(
                android.os.BatteryManager.BATTERY_PROPERTY_CHARGE_COUNTER);
        LinearLayout c = card(page, 18);
        LinearLayout r = Ui.row(this);
        int tcol = tempC >= 43 ? Ui.RED : tempC >= 38 ? Ui.AMBER : Ui.GREEN;
        r.addView(iconTile(Ui.I_THERMO, Ui.TINT_PEACH, tcol, 52));
        LinearLayout col = Ui.col(this); col.setPadding(Ui.dp(this, 12), 0, 0, 0);
        col.addView(Ui.textW(this, String.format(Locale.US, "%.1f°C", tempC)
                + (tempC >= 43 ? " — PANAS" : tempC >= 38 ? " — Hangat" : " — Aman"),
                20, tcol, 800));
        col.addView(Ui.text(this, "Baterai " + level + "% • "
                + (charging ? "sedang ngecas" : plugged != 0 ? "tercolok" : "tidak ngecas")
                + " • " + (volt / 1000f) + " V", 12.5f, Ui.SUB, false));
        if (currentUa != 0 && currentUa != Long.MIN_VALUE)
            col.addView(Ui.text(this, "Arus: " + Math.abs(currentUa / 1000) + " mA"
                    + (capacityUah > 0 ? " • sisa muatan " + (capacityUah / 1000) + " mAh" : ""),
                    12.5f, Ui.SUB, false));
        col.addView(Ui.text(this, "Kesehatan baterai: " + batteryHealth(health), 12.5f, Ui.SUB, false));
        r.addView(col, Ui.lpWeight(1));
        c.addView(r);
        TextView refresh = Ui.pillButton(this, "Segarkan Suhu", Ui.TINT_GREY, Ui.INK);
        Ui.margins(refresh, this, 0, 10, 0, 0);
        refresh.setOnClickListener(v -> showTab(TAB_MORE));
        c.addView(refresh);

        LinearLayout guard = card(page, 18);
        guard.addView(Ui.textW(this, "Penjaga Panas Saat Ngecas", 15, Ui.INK, 700));
        guard.addView(Ui.text(this,
                "Panas saat ngecas biasanya dari aplikasi background yang tetap kerja + "
                + "cas cepat. Ramzy tidak bisa menurunkan daya cas tanpa root, tapi bisa "
                + "memotong sumber panasnya: saat suhu melewati 40°C dan HP ngecas, "
                + "Ramzy menutup ringan aplikasi latar besar dan memberi tahu kamu bila ada target.",
                12.5f, Ui.SUB, false));
        guard.addView(toggleRow("Smart Guard RAM Kritis",
                "RAM 88% ke atas: boost ringan otomatis (cooldown 5 menit). 70% ke atas: soft ringan.",
                prefs.autoBoostCritical(), v -> prefs.setAutoBoostCritical(v)));
        guard.addView(toggleRow("Penjaga Panas otomatis",
                "Cek suhu tiap menit selama Focus/penjaga aktif; bersihkan background bila >40°C saat ngecas",
                prefs.chargeGuard(), v -> {
                    prefs.setChargeGuard(v);
                    if (v) FocusService.start(this, null); else toast("Penjaga panas mati");
                }));
        TextView cool = Ui.gradientButton(this, "Dinginkan Sekarang (Boost Ekstrem)");
        Ui.margins(cool, this, 0, 10, 0, 0);
        cool.setOnClickListener(v -> doBoost(null, true));
        guard.addView(cool);

        LinearLayout tips = card(page, 18);
        tips.addView(Ui.textW(this, "Biar tidak panas banget", 15, Ui.INK, 700));
        tips.addView(Ui.text(this,
                "• Lepas casing saat ngecas, jauhkan dari bantal/permukaan empuk.\n"
                + "• Jangan main game berat sambil cas cepat; itu kombinasi terpanas.\n"
                + "• Di atas 80% cas melambat dan panas turun — cabut di 80-90% untuk harian.\n"
                + "• Suhu baterai di atas 43°C terus-menerus mempercepat aus baterai.\n"
                + "• Charger/kabel tidak original sering bikin arus tidak stabil dan panas.",
                12.5f, Ui.SUB, false));
    }
    private String batteryHealth(int h) {
        switch (h) {
            case android.os.BatteryManager.BATTERY_HEALTH_GOOD: return "Baik";
            case android.os.BatteryManager.BATTERY_HEALTH_OVERHEAT: return "Kepanasan";
            case android.os.BatteryManager.BATTERY_HEALTH_DEAD: return "Rusak";
            case android.os.BatteryManager.BATTERY_HEALTH_OVER_VOLTAGE: return "Tegangan berlebih";
            case android.os.BatteryManager.BATTERY_HEALTH_COLD: return "Terlalu dingin";
            default: return "Tidak diketahui";
        }
    }

    @Override
    protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (resultCode != RESULT_OK || data == null || data.getData() == null) return;
        final android.net.Uri uri = data.getData();
        if (requestCode == 4101) {
            safeBg(() -> {
                String json = Backup.exportJson(prefs);
                boolean ok = false;
                if (json != null) {
                    try (java.io.OutputStream out = getContentResolver().openOutputStream(uri)) {
                        if (out != null) {
                            out.write(json.getBytes("UTF-8"));
                            ok = true;
                        }
                    } catch (Throwable ignored) { }
                }
                final boolean okF = ok;
                ui.post(() -> toast(okF
                        ? tr3("Pengaturan diexport.", "Settings exported.", "Ajustes exportados.")
                        : tr3("Export gagal.", "Export failed.", "Exportacion fallida.")));
            });
        } else if (requestCode == 4102) {
            safeBg(() -> {
                String text = null;
                try (java.io.InputStream in = getContentResolver().openInputStream(uri)) {
                    if (in != null) {
                        java.io.ByteArrayOutputStream bos = new java.io.ByteArrayOutputStream();
                        byte[] buf = new byte[8192];
                        int n;
                        while ((n = in.read(buf)) > 0) {
                            bos.write(buf, 0, n);
                            if (bos.size() > 2_000_000) break;
                        }
                        text = bos.toString("UTF-8");
                    }
                } catch (Throwable ignored) { }
                final String err = Backup.importJson(prefs, text);
                ui.post(() -> {
                    if (err == null) {
                        Sched.scheduleAll(this);
                        toast(tr3("Pengaturan diimport. Menerapkan…",
                                "Settings imported. Applying…",
                                "Ajustes importados. Aplicando…"));
                        showSkeletonThen(this::recreate);
                    } else {
                        toast(tr3("Berkas tidak valid, tidak ada yang diubah.",
                                "Invalid file, nothing was changed.",
                                "Archivo no valido, nada cambio."));
                    }
                });
            });
        }
    }

    @Override
    protected void onDestroy() {
        ui.removeCallbacksAndMessages(null);
        try {
            if (shizukuListener != null) {
                Shizuku.removeRequestPermissionResultListener(shizukuListener);
            }
        } catch (Throwable ignored) { }
        shizukuListener = null;
        iconExec.shutdownNow();
        updateExec.shutdownNow();
        bg.shutdownNow();
        super.onDestroy();
    }
}
