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
    private static final long PERIODIC_MS = 75_000;
    private static final long PRESSURE_COOLDOWN_MS = 45_000;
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
    private volatile int lastPingMs = -1;
    private volatile long lastPingAt = 0L;

    private WindowManager wm;
    private View overlayView;
    private TextView overlayText;

    // Polling adaptif (v4.17.0): layar mati = berhenti total (cek lagi 15 dtk),
    // overlay tampil = 2,5 dtk, fokus aktif = 3 dtk, siaga tanpa fokus = 6 dtk.
    // Service tidak lagi bangun tiap 2,5 dtk selamanya.
    private final Runnable tick = new Runnable() {
        @Override public void run() {
            long delay = TICK_MS;
            try {
                android.os.PowerManager pm =
                        (android.os.PowerManager) getSystemService(POWER_SERVICE);
                if (pm != null && !pm.isInteractive()) {
                    delay = 15_000L;
                } else {
                    scheduleTickWork();
                    boolean overlayOn = overlayView != null && prefs != null && prefs.overlay();
                    delay = overlayOn ? TICK_MS : (currentFocus != null ? 3000L : 6000L);
                }
            } catch (Throwable ignored) {
                scheduleTickWork();
            }
            handler.postDelayed(this, delay);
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
                handler.postDelayed(() -> {
                    notifyUser(tr(
                            "Optimasi setelah restart: membersihkan background...",
                            "Post-restart boost: clearing background apps...",
                            "Tras reinicio: limpiando segundo plano..."));
                    boostAsync(null, false, null);
                }, 15_000);
                handler.postDelayed(() -> boostAsync(null, false, () -> {
                    if (Priv.fullControl(this)) prefs.setBootPending(false);
                    prefs.setLastLog(tr(
                            "Optimasi setelah restart selesai (2 tahap).",
                            "Post-restart optimization complete (2 stages).",
                            "Optimizacion tras reinicio lista (2 etapas)."));
                    if (!prefs.focusServiceOn()) {
                        notifyUser(tr(
                                "Optimasi selesai — RAM lega. Ramzy berhenti.",
                                "Optimization done — RAM freed. Ramzy stopped.",
                                "Optimizacion lista — RAM libre. Ramzy detenido."));
                        handler.postDelayed(this::shutdown, 3000);
                    } else {
                        notifyUser(tr(
                                "Optimasi selesai — Focus Mode lanjut siaga",
                                "Optimization done — Focus Mode ready",
                                "Optimizacion lista — Modo enfoque activo"));
                    }
                }), 60_000);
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
            boostAsync(t, false, () -> launchApp(t));
        } else if (ACTION_BOOST_NOW.equals(action)) {
            boostAsync(currentFocus, false, null);
        }
        return START_STICKY;
    }

    @Override public void onDestroy() {
        Profiles.restoreAll(this);
        RUNNING = false;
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

    private void runOnWorker(Runnable r) {
        if (!worker.isShutdown()) {
            try { worker.execute(r); } catch (Throwable ignored) { }
        }
    }

    private void shutdown() {
        RamzyWidgetProvider.updateAll(this);
        if (prefs != null && prefs.bandwidthSaver()) {
            runOnWorker(() -> Priv.setRestrictBackgroundNetwork(this, false));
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
        if (!ticking.compareAndSet(false, true)) return;
        runOnWorker(() -> {
            try {
                onTickBackground();
            } catch (Throwable ignored) {
            } finally {
                ticking.set(false);
            }
        });
    }

    private float batteryTempC() {
        try {
            Intent bat = registerReceiver(null, new IntentFilter(Intent.ACTION_BATTERY_CHANGED));
            if (bat != null) {
                return bat.getIntExtra(BatteryManager.EXTRA_TEMPERATURE, 0) / 10f;
            }
        } catch (Throwable ignored) { }
        return -1f;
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
                        notifyUser(tr(
                                "Suhu baterai " + (temp / 10f) + "C saat cas — membersihkan background",
                                "Battery temp " + (temp / 10f) + "C while charging — clearing background",
                                "Temperatura " + (temp / 10f) + "C cargando — limpiando fondo"));
                        boostAsync(Apps.foregroundPkg(this), false, null);
                    }
                }
            } catch (Throwable ignored) { }
        }

        String fg = Apps.foregroundPkg(this);
        if (fg == null) fg = lastForeground;
        if (fg == null) return;
        // Profil otomatis per aplikasi (DND/kecerahan) mengikuti foreground.
        Profiles.onForeground(this, prefs, fg);
        // Sesi Fokus Terjadwal: jaga aplikasi lain tetap tertutup berkala.
        if (Sched.sessionActive(prefs)
                && System.currentTimeMillis() - lastBoostAt > PERIODIC_MS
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
                    boostAsync(fg, true, null);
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
                notifyUser(tr("Fokus: ", "Focus: ", "Enfoque: ")
                        + Apps.labelOf(this, fg)
                        + tr(" — membersihkan background...", " — clearing background...", " — limpiando fondo..."));
                boostAsync(fg, false, null);
            } else {
                long since = System.currentTimeMillis() - lastBoostAt;
                Ram r = ramNow != null ? ramNow : Ram.read(this);
                boolean highPressure = r != null && r.percent >= 88 && since > PRESSURE_COOLDOWN_MS;
                boolean hotDevice = batteryTempC() >= 42f;
                long interval = hotDevice ? PERIODIC_MS * 2 : PERIODIC_MS;
                if (highPressure || (prefs.autoKillBg() && prefs.periodicBoost() && since > interval)) {
                    boostAsync(fg, false, null);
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
     * softMode = true dipakai saat Ramzy sendiri di foreground: pangkas app background
     * berat (>=120MB) tanpa restrictStandby agar Ramzy tetap mulus.
     */
    private void boostAsync(final String activeFocusPkg, final boolean softMode, final Runnable after) {
        if (!boosting.compareAndSet(false, true)) {
            if (after != null) handler.post(after);
            return;
        }
        runOnWorker(() -> {
            try {
                // Mesin yang sama dengan Dashboard/widget/tile: target terurut
                // RAM terbesar, perlindungan penuh, freed terukur availMem.
                long thresholdKb = softMode ? 120L * 1024L : prefs.boostThresholdKb();
                BoostEngine.Result res = BoostEngine.run(this, prefs, activeFocusPkg,
                        !softMode && prefs.coolMode(), thresholdKb, !softMode);
                lastBoostAt = System.currentTimeMillis();
                String tag = softMode ? tr("Soft Focus: ", "Soft Focus: ", "Enfoque suave: ") : "Boost: ";
                String log = tag + BoostEngine.resultText(prefs, res);
                if (!softMode) {
                    prefs.setLastLog(log);
                    if (activeFocusPkg != null) {
                        notifyUser(tr("Fokus: ", "Focus: ", "Enfoque: ")
                                + Apps.labelOf(this, activeFocusPkg) + " • " + log);
                    }
                    RamzyWidgetProvider.updateAll(this);
                }
            } catch (Throwable ignored) {
            } finally {
                boosting.set(false);
                if (after != null) handler.post(after);
            }
        });
    }

    private void boostSessionAsync(final String fg) {
        if (!boosting.compareAndSet(false, true)) return;
        runOnWorker(() -> {
            try {
                BoostEngine.run(this, prefs, fg, prefs.coolMode(),
                        prefs.boostThresholdKb(), false, prefs.focusApps());
                lastBoostAt = System.currentTimeMillis();
            } catch (Throwable ignored) {
            } finally {
                boosting.set(false);
            }
        });
    }

    private void launchApp(String pkg) {
        try {
            Intent i = getPackageManager().getLaunchIntentForPackage(pkg);
            if (i != null) {
                i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                startActivity(i);
            }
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
        capsule.setOnClickListener(v -> startActivity(new Intent(this, MainActivity.class)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_SINGLE_TOP)));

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
