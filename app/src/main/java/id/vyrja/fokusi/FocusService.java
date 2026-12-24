package id.vyrja.fokusi;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.graphics.Color;
import android.graphics.PixelFormat;
import android.os.BatteryManager;
import android.os.Build;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;
import android.provider.Settings;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.WindowManager;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * Focus Mode Service ringan & tangguh:
 * - Memantau aplikasi foreground di thread latar (bebas ANR/lag, single executor di-reuse).
 * - Smart Memory Pressure Guard: auto-boost cepat saat RAM mendadak >= 88% di tengah sesi fokus.
 * - Thermal Guard: menjaga suhu baterai saat cas >= 40C dan mengerem boost berlebih saat >= 42C.
 * - Soft Focus saat aplikasi Ramzy dibuka (~50% headroom agar UI tetap mulus).
 * - Kapsul overlay RAM + Ping ringkas mengikuti tema warna & 3 bahasa (id/en/es).
 */
public class FocusService extends Service {
    public static volatile boolean RUNNING = false;
    public static volatile String ACTIVE_FOCUS_PKG = "";
    public static boolean isGameFocused() {
        return RUNNING && ACTIVE_FOCUS_PKG != null && !ACTIVE_FOCUS_PKG.isEmpty();
    }
    private static void setActiveFocusState(String pkg) {
        String prev = ACTIVE_FOCUS_PKG;
        ACTIVE_FOCUS_PKG = pkg == null ? "" : pkg;
        boolean wasFocused = prev != null && !prev.isEmpty();
        boolean nowFocused = !ACTIVE_FOCUS_PKG.isEmpty();
        if (wasFocused != nowFocused) {
        }
    }
    public static final String ACTION_START = "id.vyrja.fokusi.START_FOCUS";
    public static final String ACTION_STOP = "id.vyrja.fokusi.STOP_FOCUS";
    public static final String ACTION_BOOST_NOW = "id.vyrja.fokusi.BOOST_NOW";
    public static final String ACTION_BOOT_OPTIMIZE = "id.vyrja.fokusi.BOOT_OPTIMIZE";
    public static final String ACTION_REFRESH_UI = "id.vyrja.fokusi.REFRESH_UI";
    public static final String EXTRA_TARGET = "target_pkg";

    private static final String CHANNEL = "ramzy_focus";
    private static final int NOTIF_ID = 4201;
    private static final long TICK_MS = 2500;
    // v4.19.3: SEMUA jalur otomatis ringan-nyata. Berkala 5 menit,
    // Smart Guard >=88% cooldown 5 menit + hysteresis (re-arm <80%),
    // cooldown masuk ulang app fokus 12 menit per paket.
    private static final long PERIODIC_GAMING_MS = 300_000;
    private static final long PRESSURE_COOLDOWN_MS = 300_000;
    private static final long REENTRY_COOLDOWN_MS = 12 * 60_000L;
    private static final long SOFT_FOCUS_MS = 90_000;

    private final Handler handler = new Handler(Looper.getMainLooper());
    private final ExecutorService worker = Executors.newSingleThreadExecutor();
    private final ExecutorService pingWorker = Executors.newSingleThreadExecutor();
    private final AtomicBoolean boosting = new AtomicBoolean(false);
    private final AtomicBoolean ticking = new AtomicBoolean(false);
    private final AtomicBoolean pinging = new AtomicBoolean(false);

    private Prefs prefs;
    private volatile String currentFocus;
    private volatile String lastForeground;
    private volatile long lastBoostAt;
    private volatile long lastSoftBoostAt;
    private volatile long lastChargeGuardAt = 0;
    private volatile long lastChargeCheckAt = 0;
    private volatile Set<String> focusSetCache = null;
    private volatile long focusSetCacheAt = 0;
    private volatile long exitedAt;
    private volatile String lastProfileFg = null;
    private volatile float lastTempC = -1f;
    private volatile long lastTempAt = 0L;
    private volatile int lastPingMs = -1;
    private volatile long lastPingAt = 0L;
    private volatile int generation = 0;
    private volatile long lastBoostAttemptAt = 0L;
    private volatile long lastPressureBoostAt = 0L;
    private volatile boolean pressureArmed = true;
    private final java.util.Map<String, Long> lastEntryBoostAt =
            new java.util.concurrent.ConcurrentHashMap<>();

    private WindowManager wm;
    private View overlayView;
    private TextView overlayText;

    // Polling adaptif (v4.17.0): layar mati = berhenti total (cek lagi 15 dtk),
    // overlay tampil = 2,5 dtk, fokus aktif = 3 dtk, siaga tanpa fokus = 6 dtk.
    // Service tidak lagi bangun tiap 2,5 dtk selamanya.
    private final Runnable tick = new Runnable() {
        @Override public void run() {
            if (!RUNNING) return;
            final int gen = generation;
            long delay = TICK_MS;
            try {
                android.os.PowerManager pm =
                        (android.os.PowerManager) getSystemService(POWER_SERVICE);
                if (pm != null && !pm.isInteractive()) {
                    delay = 15_000L;
                } else {
                    scheduleTickWork();
                    boolean overlayOn = overlayView != null && prefs != null && prefs.overlay();
                    delay = overlayOn ? TICK_MS : (currentFocus != null ? 5000L : 6000L);
                }
            } catch (Throwable ignored) {
                scheduleTickWork();
            }
            if (RUNNING && gen == generation) handler.postDelayed(this, delay);
        }
    };

    public static void start(Context ctx, String targetPkg) {
        Intent i = new Intent(ctx, FocusService.class).setAction(ACTION_START);
        if (targetPkg != null) i.putExtra(EXTRA_TARGET, targetPkg);
        if (Build.VERSION.SDK_INT >= 26) ctx.startForegroundService(i);
        else ctx.startService(i);
    }

    public static void refreshUi(Context ctx) {
        if (!RUNNING) return;
        try {
            Intent i = new Intent(ctx, FocusService.class).setAction(ACTION_REFRESH_UI);
            if (Build.VERSION.SDK_INT >= 26) ctx.startForegroundService(i);
            else ctx.startService(i);
        } catch (Throwable ignored) { }
    }

    public static void stop(Context ctx) {
        Intent i = new Intent(ctx, FocusService.class).setAction(ACTION_STOP);
        ctx.startService(i);
    }

    private String tr(String id, String en, String es) {
        return Ui.tr3(prefs, id, en, es);
    }

    private void syncTheme() {
        Ui.syncThemeFromPrefs(this, prefs);
    }

    @Override public IBinder onBind(Intent intent) { return null; }

    @Override public void onCreate() {
        super.onCreate();
        generation++;
        RUNNING = true;
        prefs = new Prefs(this);
        syncTheme();
        createChannel();
    }

    @Override public int onStartCommand(Intent intent, int flags, int startId) {
        String action = intent != null ? intent.getAction() : null;
        syncTheme();

        if (ACTION_STOP.equals(action)) {
            shutdown();
            return START_NOT_STICKY;
        }
        if (ACTION_REFRESH_UI.equals(action)) {
            // startForegroundService mewajibkan startForeground segera (Android 12+)
            try { startForeground(NOTIF_ID, buildNotification(tr("Focus Mode aktif","Focus Mode active","Modo enfoque activo"))); } catch (Throwable ignored) { }
            removeOverlay();
            updateOverlay();
            return START_STICKY;
        }
        if (ACTION_BOOT_OPTIMIZE.equals(action)) {
            boolean resumeFocus = prefs.focusServiceOn();
            startForeground(NOTIF_ID, buildNotification(tr(
                    "HP baru menyala — menyiapkan optimasi RAM...",
                    "Device restarted — preparing RAM boost...",
                    "Reiniciado — preparando optimizacion...")));
            if (resumeFocus) {
                handler.removeCallbacks(tick);
                handler.post(tick);
                updateOverlay();
            }
            if (prefs.bootOptimize()) {
                // Boot = event otomatis: RINGAN saja, fail-closed bila
                // foreground tidak diketahui. keepPkg null: bukan bukti
                // foreground (v4.19.4); fg terdeteksi dilindungi mesin.
                handler.postDelayed(() -> {
                    if (!RUNNING) return;
                    boostAsync(null, false, null, true);
                }, 15_000);
                handler.postDelayed(() -> {
                    if (!RUNNING) return;
                    boostAsyncResult(null, false, res -> {
                    if (!RUNNING) return;
                    if (Priv.fullControl(this)) prefs.setBootPending(false);
                    prefs.setLastLog(tr(
                            "Optimasi ringan setelah restart selesai/dilewati bila foreground tak diketahui (2 tahap).",
                            "Light post-restart boost done/skipped if foreground unknown (2 stages).",
                            "Boost ligero tras reinicio listo/omitido si no hay primer plano (2 etapas)."));
                    // Notifikasi boot HANYA bila ada yang benar-benar
                    // dihentikan (stopped>0); 0/skipped = diam (v4.19.4).
                    boolean stoppedAny = res != null && !res.skipped
                            && res.report != null && res.report.stopped > 0;
                    if (!prefs.focusServiceOn()) {
                        if (stoppedAny) {
                            notifyUser(tr(
                                    "Optimasi ringan selesai. Ramzy berhenti.",
                                    "Light optimization done. Ramzy stopped.",
                                    "Optimizacion ligera lista. Ramzy detenido."));
                        }
                        handler.postDelayed(this::shutdown, 3000);
                    } else if (stoppedAny) {
                        notifyUser(tr(
                                "Optimasi ringan selesai — Focus Mode lanjut siaga",
                                "Light optimization done — Focus Mode ready",
                                "Optimizacion ligera lista — Modo enfoque activo"));
                    }
                    });
                }, 60_000);
            } else if (!resumeFocus) {
                shutdown();
            }
            return START_STICKY;
        }

        prefs.setFocusServiceOn(true);
        RamzyWidgetProvider.updateAll(this);
        if (prefs.bandwidthSaver()) {
            runOnWorker(() -> Priv.setRestrictBackgroundNetwork(this, true));
        }
        startForeground(NOTIF_ID, buildNotification(tr(
                "Focus Mode aktif — menunggu aplikasi fokus dibuka",
                "Focus Mode active — waiting for a focus app",
                "Modo enfoque activo — esperando una app")));
        handler.removeCallbacks(tick);
        handler.post(tick);
        updateOverlay();

        String target = intent != null ? intent.getStringExtra(EXTRA_TARGET) : null;
        if (target != null) {
            final String t = target;
            boostAsync(t, false, () -> launchApp(t), true);
        } else if (ACTION_BOOST_NOW.equals(action)) {
            boostAsync(currentFocus, false, null, true);
        }
        return START_STICKY;
    }

    @Override public void onDestroy() {
        RUNNING = false;
        generation++;
        // restoreAll bisa shell: jangan di main thread (v4.19.3).
        final Context appCtx = getApplicationContext();
        new Thread(() -> {
            try { Profiles.restoreAll(appCtx); } catch (Throwable ignored) { }
        }, "ramzy-profile-restore").start();
        setActiveFocusState("");
        if (prefs != null) {
            prefs.setFocusServiceOn(false);
            prefs.setActiveFocus("");
                setActiveFocusState("");
        }
        handler.removeCallbacksAndMessages(null);
        removeOverlay();
        worker.shutdownNow();
        pingWorker.shutdownNow();
        super.onDestroy();
    }

    private boolean runOnWorker(Runnable r) {
        if (!RUNNING || worker.isShutdown()) return false;
        try {
            worker.execute(r);
            return true;
        } catch (Throwable ignored) {
            return false;
        }
    }

    private void shutdown() {
        generation++;
        RamzyWidgetProvider.updateAll(this);
        if (prefs != null && prefs.bandwidthSaver()) {
            final Context appCtx = getApplicationContext();
            new Thread(() -> {
                try { Priv.setRestrictBackgroundNetwork(appCtx, false); }
                catch (Throwable ignored) { }
            }, "ramzy-bandwidth-restore").start();
        }
        if (prefs != null) {
            prefs.setFocusServiceOn(false);
            prefs.setActiveFocus("");
                setActiveFocusState("");
        }
        handler.removeCallbacksAndMessages(null);
        removeOverlay();
        stopForeground(true);
        stopSelf();
    }

    // ---------- Inti pemantauan & Smart Pressure Guard ----------

    private void scheduleTickWork() {
        if (!RUNNING) return;
        if (!ticking.compareAndSet(false, true)) return;
        final int gen = generation;
        boolean ok = runOnWorker(() -> {
            try {
                if (RUNNING && gen == generation) onTickBackground();
            } catch (Throwable ignored) {
            } finally {
                ticking.set(false);
            }
        });
        if (!ok) ticking.set(false);
    }

    private float batteryTempC() {
        // Cache 30 detik: registerReceiver tiap tick tidak perlu (v4.19.2).
        long now = System.currentTimeMillis();
        if (now - lastTempAt < 30_000L) return lastTempC;
        lastTempAt = now;
        try {
            Intent bat = registerReceiver(null, new IntentFilter(Intent.ACTION_BATTERY_CHANGED));
            if (bat != null) {
                lastTempC = bat.getIntExtra(BatteryManager.EXTRA_TEMPERATURE, 0) / 10f;
                return lastTempC;
            }
        } catch (Throwable ignored) { }
        return lastTempC;
    }

    private void onTickBackground() {
        Ram ramNow = null;
        if (overlayView != null && overlayText != null) {
            if (!prefs.overlay()) {
                handler.post(this::removeOverlay);
            } else {
                ramNow = Ram.read(this);
                maybeRefreshPing();
                final Ram rf = ramNow;
                handler.post(() -> renderOverlayText(rf));
            }
        }

        // Penjaga panas saat cas >= 40C (cek baterai maks 1x/menit, bukan tiap tick)
        if (prefs.chargeGuard()
                && System.currentTimeMillis() - lastChargeCheckAt > 60_000
                && System.currentTimeMillis() - lastChargeGuardAt > 300_000) {
            lastChargeCheckAt = System.currentTimeMillis();
            try {
                Intent bat = registerReceiver(null, new IntentFilter(Intent.ACTION_BATTERY_CHANGED));
                if (bat != null) {
                    int temp = bat.getIntExtra(BatteryManager.EXTRA_TEMPERATURE, 0);
                    int plugged = bat.getIntExtra(BatteryManager.EXTRA_PLUGGED, 0);
                    if (plugged != 0 && temp >= 400) {
                        lastChargeGuardAt = System.currentTimeMillis();
                        // Selalu ringan, semua kondisi (v4.19.3). Notifikasi
                        // hanya dari hasil nyata di boostAsync (0 target = diam).
                        String fgNow = Apps.foregroundPkg(this);
                        if (fgNow != null) boostAsync(fgNow, false, null, true);
                    }
                }
            } catch (Throwable ignored) { }
        }

        String fg = Apps.foregroundPkg(this);
        if (fg == null) return; // fail-closed: jangan boost dari fg basi
        // Profil otomatis per aplikasi (DND/kecerahan) mengikuti foreground.
        // Hanya saat foreground BERUBAH, bukan tiap tick (v4.19.2).
        if (!fg.equals(lastProfileFg)) {
            lastProfileFg = fg;
            Profiles.onForeground(this, prefs, fg);
        }
        // Sesi Fokus Terjadwal: jaga aplikasi lain tetap tertutup berkala.
        if (Sched.sessionActive(prefs)
                && System.currentTimeMillis() - lastBoostAttemptAt > PERIODIC_GAMING_MS
                && prefs.autoKillBg()) {
            boostSessionAsync(fg);
        }

        // Soft Focus ringan ketika Ramzy sendiri sedang dibuka (~50% headroom)
        if (fg.equals(getPackageName())) {
            exitedAt = 0;
            long now = System.currentTimeMillis();
            if (now - lastSoftBoostAt > SOFT_FOCUS_MS) {
                Ram r = ramNow != null ? ramNow : Ram.read(this);
                if (r != null && r.percent >= 55 && Priv.fullControl(this)) {
                    lastSoftBoostAt = now;
                    boostAsync(fg, true, null, true, prefs.focusApps());
                }
            }
            lastForeground = fg;
            return;
        }

        Set<String> focusSet = focusSetCache;
        if (focusSet == null || System.currentTimeMillis() - focusSetCacheAt > 10_000L) {
            focusSet = prefs.focusApps();
            focusSetCache = focusSet;
            focusSetCacheAt = System.currentTimeMillis();
        }
        boolean fgIsFocus = focusSet.contains(fg);

        if (fgIsFocus) {
            exitedAt = 0;
            boolean justEntered = !fg.equals(currentFocus);
            currentFocus = fg;
            if (justEntered) {
                // Tulis prefs hanya saat berubah (dulu tiap tick = I/O terus).
                prefs.setActiveFocus(fg);
                RamzyWidgetProvider.updateAll(this);
            }
            setActiveFocusState(fg);
            if (justEntered) {
                long nowMs = System.currentTimeMillis();
                Long lastEntry = lastEntryBoostAt.get(fg);
                if (lastEntry == null || nowMs - lastEntry >= REENTRY_COOLDOWN_MS) {
                    lastEntryBoostAt.put(fg, nowMs);
                    // Masuk app fokus = event otomatis: ringan saja.
                    boostAsync(fg, false, null, true);
                }
            } else {
                long nowMs = System.currentTimeMillis();
                long sinceAttempt = nowMs - lastBoostAttemptAt;
                Ram r = ramNow != null ? ramNow : Ram.read(this);
                int pct = r != null ? r.percent : 0;
                if (pct < 80) pressureArmed = true; // hysteresis re-arm
                boolean highPressure = pct >= 88 && pressureArmed
                        && nowMs - lastPressureBoostAt >= PRESSURE_COOLDOWN_MS;
                boolean hotDevice = batteryTempC() >= 42f;
                long interval = hotDevice ? PERIODIC_GAMING_MS * 2 : PERIODIC_GAMING_MS;
                if (highPressure) {
                    pressureArmed = false;
                    lastPressureBoostAt = nowMs;
                    boostAsync(fg, false, null, true);
                } else if (prefs.autoKillBg() && prefs.periodicBoost()
                        && sinceAttempt > interval) {
                    boostAsync(fg, false, null, true);
                }
            }
        } else if (currentFocus != null) {
            if (exitedAt == 0) exitedAt = System.currentTimeMillis();
            if (System.currentTimeMillis() - exitedAt > 4000) {
                final String prev = currentFocus;
                currentFocus = null;
                exitedAt = 0;
                prefs.setActiveFocus("");
                setActiveFocusState("");
                RamzyWidgetProvider.updateAll(this);
                notifyUser(tr(
                        "Focus Mode siaga — menunggu aplikasi fokus dibuka",
                        "Focus Mode standby — waiting for a focus app",
                        "Modo enfoque en espera — esperando una app"));
                if (prefs.killOnExit()) {
                    List<String> one = new ArrayList<>();
                    one.add(prev);
                    Priv.forceStop(this, one);
                    String lbl = Apps.labelOf(this, prev);
                    prefs.setLastLog(tr("Kill on exit: ", "Kill on exit: ", "Cerrar al salir: ") + lbl);
                    notifyUser(tr(
                            "Focus Mode siaga — " + lbl + " ditutup, RAM bebas",
                            "Focus Mode standby — " + lbl + " closed, RAM freed",
                            "En espera — " + lbl + " cerrada, RAM libre"));
                }
            }
        }
        lastForeground = fg;
    }

    /**
     * Semua boost FocusService = otomatis RINGAN. Deep hanya manual
     * dashboard/tile/widget. SEMUA jalur ini melindungi seluruh
     * focusApps sebagai extraKeep (v4.19.4), bukan hanya sesi/soft.
     */
    private void boostAsync(final String activeFocusPkg, final boolean softMode,
                            final Runnable after, final boolean light) {
        boostAsync(activeFocusPkg, softMode, after, light,
                prefs != null ? prefs.focusApps() : null);
    }

    private void boostAsync(final String activeFocusPkg, final boolean softMode,
                            final Runnable after, final boolean light,
                            final Set<String> extraKeep) {
        boostAsyncCore(activeFocusPkg, softMode, light, extraKeep,
                after != null ? res -> after.run() : null);
    }

    /** Varian dengan hasil boost untuk callback (notifikasi boot). */
    private void boostAsyncResult(final String activeFocusPkg, final boolean softMode,
                                  final java.util.function.Consumer<BoostEngine.Result> after) {
        boostAsyncCore(activeFocusPkg, softMode, true,
                prefs != null ? prefs.focusApps() : null, after);
    }

    private void boostAsyncCore(final String activeFocusPkg, final boolean softMode,
                                final boolean light, final Set<String> extraKeep,
                                final java.util.function.Consumer<BoostEngine.Result> after) {
        if (!RUNNING) return;
        if (!boosting.compareAndSet(false, true)) {
            if (after != null && RUNNING) handler.post(() -> after.accept(null));
            return;
        }
        final int gen = generation;
        final BoostEngine.Result[] resultBox = new BoostEngine.Result[1];
        boolean ok = runOnWorker(() -> {
            try {
                if (!RUNNING || gen != generation) return;
                long thresholdKb = softMode ? BoostEngine.LIGHT_MIN_THRESHOLD_KB
                        : prefs.boostThresholdKb();
                BoostEngine.Result res = BoostEngine.runAutoLight(this, prefs,
                        activeFocusPkg, thresholdKb, !softMode, extraKeep);
                resultBox[0] = res;
                lastBoostAttemptAt = System.currentTimeMillis();
                if (res.targets > 0 && res.report != null && res.report.stopped > 0) {
                    lastBoostAt = System.currentTimeMillis();
                }
                String tag = softMode ? tr("Soft Focus: ", "Soft Focus: ", "Enfoque suave: ") : "Boost: ";
                String log = tag + BoostEngine.resultText(prefs, res);
                // 0 target / skipped: tanpa statistik (mesin) dan tanpa
                // notifikasi klaim; log jujur tetap dicatat untuk non-soft.
                if (!softMode && !res.skipped) {
                    prefs.setLastLog(log);
                    if (activeFocusPkg != null && res.report != null
                            && res.report.stopped > 0) {
                        notifyUser(tr("Fokus: ", "Focus: ", "Enfoque: ")
                                + Apps.labelOf(this, activeFocusPkg) + " • " + log);
                    }
                }
            } catch (Throwable ignored) {
            } finally {
                boosting.set(false);
                if (after != null && RUNNING && gen == generation) {
                    final BoostEngine.Result r = resultBox[0];
                    handler.post(() -> after.accept(r));
                }
            }
        });
        if (!ok) {
            boosting.set(false);
            if (after != null && RUNNING) handler.post(() -> after.accept(null));
        }
    }

    private void boostSessionAsync(final String fg) {
        if (!RUNNING || fg == null) return;
        if (!boosting.compareAndSet(false, true)) return;
        final int gen = generation;
        boolean ok = runOnWorker(() -> {
            try {
                if (!RUNNING || gen != generation) return;
                // Sesi Fokus melindungi SEMUA app fokus di daftar (v4.19.3),
                // ringan + threshold aman dari BoostEngine.
                BoostEngine.runAutoLight(this, prefs, fg,
                        prefs.boostThresholdKb(), false, prefs.focusApps());
                lastBoostAttemptAt = System.currentTimeMillis();
                lastBoostAt = lastBoostAttemptAt;
            } catch (Throwable ignored) {
            } finally {
                boosting.set(false);
            }
        });
        if (!ok) boosting.set(false);
    }

    private void launchApp(String pkg) {
        if (!RUNNING) return;
        try {
            Intent i = getPackageManager().getLaunchIntentForPackage(pkg);
            if (i != null) {
                i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                startActivity(i);
            }
        } catch (android.content.ActivityNotFoundException ignored) {
        } catch (Throwable ignored) { }
    }

    // ---------- Notifikasi ----------

    private void createChannel() {
        if (Build.VERSION.SDK_INT >= 26) {
            NotificationChannel ch = new NotificationChannel(
                    CHANNEL, "Focus Mode", NotificationManager.IMPORTANCE_LOW);
            ch.setDescription("Status Focus Mode Ramzy");
            NotificationManager nm = getSystemService(NotificationManager.class);
            if (nm != null) nm.createNotificationChannel(ch);
        }
    }

    private Notification buildNotification(String text) {
        Intent open = new Intent(this, MainActivity.class);
        PendingIntent openPi = PendingIntent.getActivity(this, 0, open,
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
        Intent stop = new Intent(this, FocusService.class).setAction(ACTION_STOP);
        PendingIntent stopPi = PendingIntent.getService(this, 1, stop,
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
        Notification.Builder b = Build.VERSION.SDK_INT >= 26
                ? new Notification.Builder(this, CHANNEL)
                : new Notification.Builder(this);
        return b.setContentTitle("Ramzy — Focus Mode")
                .setContentText(text)
                .setSmallIcon(android.R.drawable.ic_dialog_info)
                .setContentIntent(openPi)
                .setOngoing(true)
                .addAction(new Notification.Action.Builder(
                        null, tr("Berhenti", "Stop", "Detener"), stopPi).build())
                .build();
    }

    private void notifyUser(String text) {
        try {
            NotificationManager nm = getSystemService(NotificationManager.class);
            if (nm != null) nm.notify(NOTIF_ID, buildNotification(text));
        } catch (Throwable ignored) { }
    }

    // ---------- Kapsul Overlay RAM + Ping Ringan ----------

    private void updateOverlay() {
        if (prefs.overlay() && Settings.canDrawOverlays(this)) showOverlay();
        else removeOverlay();
    }

    private void showOverlay() {
        if (overlayView != null) return;
        wm = (WindowManager) getSystemService(WINDOW_SERVICE);
        if (wm == null) return;
        syncTheme();

        LinearLayout capsule = new LinearLayout(this);
        capsule.setOrientation(LinearLayout.HORIZONTAL);
        capsule.setGravity(Gravity.CENTER);
        capsule.setBackground(Ui.roundedStroke(
                Ui.withAlpha(Ui.DARK_CARD, 238), Ui.YELLOW, 1.5f, 999, this));
        capsule.setElevation(Ui.dp(this, 6));
        capsule.setPadding(Ui.dp(this, 11), Ui.dp(this, 5), Ui.dp(this, 11), Ui.dp(this, 5));
        overlayText = Ui.text(this, "RAM ...", 11.5f, Color.WHITE, true);
        overlayText.setFontFeatureSettings("tnum");
        capsule.addView(overlayText);
        capsule.setOnClickListener(v -> {
            try {
                startActivity(new Intent(this, MainActivity.class)
                        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK
                                | Intent.FLAG_ACTIVITY_SINGLE_TOP));
            } catch (android.content.ActivityNotFoundException ignored) {
            } catch (Throwable ignored) { }
        });

        int type = Build.VERSION.SDK_INT >= 26
                ? WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
                : WindowManager.LayoutParams.TYPE_PHONE;
        WindowManager.LayoutParams lp = new WindowManager.LayoutParams(
                WindowManager.LayoutParams.WRAP_CONTENT,
                WindowManager.LayoutParams.WRAP_CONTENT,
                type,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE,
                PixelFormat.TRANSLUCENT);
        lp.gravity = Gravity.TOP | Gravity.END;
        lp.x = Ui.dp(this, 12);
        lp.y = Ui.dp(this, 48);
        capsule.setOnTouchListener(new View.OnTouchListener() {
            private int startX, startY;
            private float touchX, touchY;
            private long downAt;
            @Override public boolean onTouch(View v, MotionEvent e) {
                switch (e.getAction()) {
                    case MotionEvent.ACTION_DOWN:
                        startX = lp.x; startY = lp.y;
                        touchX = e.getRawX(); touchY = e.getRawY();
                        downAt = System.currentTimeMillis();
                        return true;
                    case MotionEvent.ACTION_MOVE:
                        lp.x = startX - (int) (e.getRawX() - touchX);
                        lp.y = startY + (int) (e.getRawY() - touchY);
                        try { wm.updateViewLayout(capsule, lp); } catch (Throwable ignored) {}
                        return true;
                    case MotionEvent.ACTION_UP:
                        if (System.currentTimeMillis() - downAt < 200
                                && Math.abs(e.getRawX() - touchX) < 12) v.performClick();
                        return true;
                    default: return false;
                }
            }
        });
        try {
            wm.addView(capsule, lp);
            overlayView = capsule;
            renderOverlayText(Ram.read(this));
        } catch (Throwable ignored) { }
    }

    private void removeOverlay() {
        if (overlayView != null && wm != null) {
            try { wm.removeView(overlayView); } catch (Throwable ignored) { }
        }
        overlayView = null;
        overlayText = null;
    }

    private void maybeRefreshPing() {
        long now = System.currentTimeMillis();
        if (now - lastPingAt < 6000 || pingWorker.isShutdown()) return;
        if (!pinging.compareAndSet(false, true)) return;
        lastPingAt = now;
        try {
            pingWorker.execute(() -> {
                long start = System.currentTimeMillis();
                try (java.net.Socket sock = new java.net.Socket()) {
                    sock.connect(new java.net.InetSocketAddress("1.1.1.1", 53), 1800);
                    lastPingMs = (int) (System.currentTimeMillis() - start);
                } catch (Throwable e) {
                    lastPingMs = -1;
                } finally {
                    pinging.set(false);
                }
            });
        } catch (Throwable t) {
            pinging.set(false);
        }
    }

    private void renderOverlayText(Ram r) {
        if (overlayView == null || overlayText == null || r == null) return;
        overlayText.setText(r.percent + "% RAM"
                + (lastPingMs >= 0 ? " • " + lastPingMs + "ms" : ""));
        overlayText.setTextColor(r.percent >= 85 || lastPingMs > 150 ? Ui.RED
                : (r.percent >= 70 || lastPingMs > 80 ? Ui.ACCENT_ON_DARK : Color.WHITE));
    }
}
