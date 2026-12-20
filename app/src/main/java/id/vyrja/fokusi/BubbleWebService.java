package id.vyrja.fokusi;

import android.annotation.SuppressLint;
import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.content.Context;
import android.content.Intent;
import android.content.res.Configuration;
import android.graphics.Color;
import android.graphics.PixelFormat;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;
import android.provider.Settings;
import android.util.DisplayMetrics;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.MotionEvent;
import android.view.ScaleGestureDetector;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowManager;
import android.view.animation.DecelerateInterpolator;
import android.view.animation.OvershootInterpolator;
import android.view.animation.PathInterpolator;
import android.view.inputmethod.InputMethodManager;
import android.webkit.CookieManager;
import android.webkit.JavascriptInterface;
import android.webkit.ValueCallback;
import android.webkit.WebChromeClient;
import android.webkit.WebResourceRequest;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.TextView;
import android.widget.Toast;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Foreground Service ultra-ringan untuk jendela web mengambang & stack bubble Ramzy.
 * Fitur unggulan:
 * - Game-Safe Mode: nol polling, throttle WindowManager saat drag, pauseTimers(),
 *   dan auto-hibernate renderer WebView tersembunyi ketika game Focus aktif / RAM padat.
 */
public class BubbleWebService extends Service implements UnifiedBubbleHub.WebProvider {
    public static volatile boolean RUNNING = false;
    private static volatile BubbleWebService instance;

    public static final String ACTION_OPEN = "id.vyrja.fokusi.BUBBLE_OPEN";
    public static final String ACTION_CLOSE_ALL = "id.vyrja.fokusi.BUBBLE_CLOSE_ALL";
    public static final String ACTION_REFRESH_THEME = "id.vyrja.fokusi.BUBBLE_REFRESH_THEME";
    public static final String ACTION_FOCUS_STATE = "id.vyrja.fokusi.BUBBLE_FOCUS_STATE";
    public static final String EXTRA_APP_ID = "app_id";
    public static final String EXTRA_LOGIN = "login";
    public static final String EXTRA_GAME_FOCUSED = "game_focused";

    private static final String CHANNEL = "ramzy_bubbles";
    private static final int NOTIF_ID = 4211;

    private static final String ORIENTATION_STUB_JS =
            "(function(){try{"
            + "if(window.__liteOri)return;window.__liteOri=true;"
            + "var o={type:'landscape-primary',angle:90,onchange:null,"
            + "lock:function(){return Promise.resolve();},unlock:function(){},"
            + "addEventListener:function(){},removeEventListener:function(){}};"
            + "Object.defineProperty(screen,'orientation',{get:function(){return o;},configurable:true});"
            + "}catch(e){}})();";

    private static final String KEYBOARD_BRIDGE_JS =
            "(function(){try{"
            + "if(window.__liteKbBound)return;window.__liteKbBound=true;"
            + "document.addEventListener('focusin',function(e){"
            + "var t=e.target;if(!t)return;"
            + "var tag=(t.tagName||'').toLowerCase();"
            + "if(tag==='input'||tag==='textarea'||t.isContentEditable){"
            + "if(window.LiteKb&&window.LiteKb.onInput)window.LiteKb.onInput();}"
            + "},true);"
            + "}catch(e){}})();";

    private final Handler handler = new Handler(Looper.getMainLooper());
    private final Map<String, WebWin> windows = new LinkedHashMap<>();
    private final PathInterpolator emphasized = new PathInterpolator(0.2f, 0f, 0f, 1f);

    private WindowManager wm;
    private Prefs prefs;
    private ChatBubbleSettings settings;
    private UnifiedBubbleHub hub;
    private WebWin focusedWin;
    private FrameLayout fullscreenContainer;
    private View fullscreenCustomView;
    private WebChromeClient.CustomViewCallback fullscreenCallback;
    private WebWin fullscreenOwner;

    private int screenW, screenH;
    private int stackEdgeX;
    private int stackY;
    private boolean stackRight = true;
    private long lastLayoutUpdateMs = 0L;

    public static void open(Context ctx, String appId, boolean login) {
        if (ctx == null || appId == null) return;
        if (!Settings.canDrawOverlays(ctx)) {
            Toast.makeText(ctx, Ui.tr3(new Prefs(ctx),
                    "Izinkan \"Tampil di atas aplikasi lain\" dulu",
                    "Allow \"Display over other apps\" first",
                    "Permite \"Mostrar sobre otras apps\" primero"), Toast.LENGTH_SHORT).show();
            return;
        }
        Intent i = new Intent(ctx, BubbleWebService.class)
                .setAction(ACTION_OPEN)
                .putExtra(EXTRA_APP_ID, appId)
                .putExtra(EXTRA_LOGIN, login);
        if (Build.VERSION.SDK_INT >= 26) ctx.startForegroundService(i);
        else ctx.startService(i);
    }

    public static void closeAll(Context ctx) {
        if (ctx == null || !RUNNING) return;
        try {
            ctx.startService(new Intent(ctx, BubbleWebService.class).setAction(ACTION_CLOSE_ALL));
        } catch (Throwable ignored) { }
    }

    public static void refreshTheme(Context ctx) {
        if (ctx == null || !RUNNING) return;
        BubbleWebService svc = instance;
        if (svc != null) {
            svc.handler.post(svc::applyThemeToAll);
        }
    }

    public static void onFocusStateChanged(final boolean gameFocused) {
        BubbleWebService svc = instance;
        if (svc != null) {
            svc.handler.post(() -> svc.handleGameFocusChanged(gameFocused));
        }
    }

    public static int openCount() {
        BubbleWebService svc = instance;
        return svc == null ? 0 : svc.windows.size();
    }

    private String tr(String id, String en, String es) {
        return Ui.tr3(prefs, id, en, es);
    }

    private boolean isGameSafeActive() {
        return settings != null && settings.gameSafe() && FocusService.isGameFocused();
    }

    @Override public IBinder onBind(Intent intent) { return null; }

    @Override public void onCreate() {
        super.onCreate();
        instance = this;
        RUNNING = true;
        prefs = new Prefs(this);
        settings = new ChatBubbleSettings(this);
        Ui.syncThemeFromPrefs(this, prefs);
        wm = (WindowManager) getSystemService(WINDOW_SERVICE);
        updateScreenMetrics();
        int savedY = settings.stackY();
        stackY = savedY == Integer.MIN_VALUE ? Math.round(screenH * 0.30f) : clampStackY(savedY);
        int savedX = settings.stackX();
        stackRight = savedX == Integer.MIN_VALUE || savedX >= screenW / 2;
        stackEdgeX = stackRight ? screenW - dp(56) - dp(8) : dp(8);
        hub = UnifiedBubbleHub.get(this);
        hub.registerWebProvider(this);
        createChannel();
    }

    @Override public int onStartCommand(Intent intent, int flags, int startId) {
        Ui.syncThemeFromPrefs(this, prefs);
        String action = intent != null ? intent.getAction() : null;

        if (ACTION_CLOSE_ALL.equals(action)) {
            closeAllWindows();
            return START_NOT_STICKY;
        }

        if (ACTION_REFRESH_THEME.equals(action)) {
            ensureForeground();
            applyThemeToAll();
            return windows.isEmpty() ? START_NOT_STICKY : START_STICKY;
        }

        if (ACTION_FOCUS_STATE.equals(action)) {
            boolean gameFocused = intent.getBooleanExtra(EXTRA_GAME_FOCUSED, false);
            ensureForeground();
            handleGameFocusChanged(gameFocused);
            return windows.isEmpty() ? START_NOT_STICKY : START_STICKY;
        }

        if (ACTION_OPEN.equals(action)) {
            ensureForeground();
            if (!Settings.canDrawOverlays(this)) {
                Toast.makeText(this, tr(
                        "Izinkan \"Tampil di atas aplikasi lain\" dulu",
                        "Allow \"Display over other apps\" first",
                        "Permite \"Mostrar sobre otras apps\" primero"), Toast.LENGTH_SHORT).show();
                stopIfIdle();
                return START_NOT_STICKY;
            }
            String appId = intent.getStringExtra(EXTRA_APP_ID);
            boolean login = intent.getBooleanExtra(EXTRA_LOGIN, false);
            WebAppDef def = WebApps.byId(appId);
            if (def == null) {
                stopIfIdle();
                return windows.isEmpty() ? START_NOT_STICKY : START_STICKY;
            }
            openOrPresent(def, login);
            updateNotification();
            return START_STICKY;
        }

        // Perbaikan bug PRD #6: cegah FGS zombie saat restart tanpa intent & 0 jendela
        if (windows.isEmpty()) {
            stopIfIdle();
            return START_NOT_STICKY;
        }
        ensureForeground();
        return START_STICKY;
    }

    @Override public void onConfigurationChanged(Configuration newConfig) {
        super.onConfigurationChanged(newConfig);
        relayoutOnConfigChange();
        handler.postDelayed(this::relayoutOnConfigChange, 220);
    }

    @Override public void onTrimMemory(int level) {
        super.onTrimMemory(level);
        if (level >= TRIM_MEMORY_RUNNING_MODERATE) {
            hibernateMinimizedWebViews(level >= TRIM_MEMORY_RUNNING_LOW);
        }
    }

    @Override public void onDestroy() {
        handler.removeCallbacksAndMessages(null);
        exitFullscreen();
        for (WebWin w : new ArrayList<>(windows.values())) {
            w.destroy();
        }
        windows.clear();
        if (hub != null) hub.unregisterWebProvider(this);
        if (instance == this) instance = null;
        RUNNING = false;
        super.onDestroy();
    }

    private void ensureForeground() {
        try {
            startForeground(NOTIF_ID, buildNotification());
        } catch (Throwable ignored) { }
    }

    private void updateScreenMetrics() {
        DisplayMetrics dm = getResources().getDisplayMetrics();
        screenW = Math.max(320, dm.widthPixels);
        screenH = Math.max(480, dm.heightPixels);
    }

    private int dp(float v) {
        return Ui.dp(this, v);
    }

    private int clampStackY(int y) {
        return Math.max(dp(24), Math.min(screenH - dp(80) - dp(56), y));
    }

    private void createChannel() {
        if (Build.VERSION.SDK_INT >= 26) {
            NotificationChannel ch = new NotificationChannel(
                    CHANNEL,
                    tr("Jendela web mengambang", "Floating web windows", "Ventanas web flotantes"),
                    NotificationManager.IMPORTANCE_LOW);
            ch.setShowBadge(false);
            ch.setSound(null, null);
            ch.enableVibration(false);
            NotificationManager nm = getSystemService(NotificationManager.class);
            if (nm != null) nm.createNotificationChannel(ch);
        }
    }

    private Notification buildNotification() {
        Intent open = new Intent(this, MainActivity.class)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_SINGLE_TOP);
        PendingIntent openPi = PendingIntent.getActivity(this, 10, open,
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);

        Intent close = new Intent(this, BubbleWebService.class).setAction(ACTION_CLOSE_ALL);
        PendingIntent closePi = PendingIntent.getService(this, 11, close,
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);

        int count = windows.size();
        String content = count > 0
                ? count + tr(" jendela web terbuka", " web windows open", " ventanas web abiertas")
                : tr("Siap", "Ready", "Listo");
        if (isGameSafeActive()) {
            content += tr(" • Mode Game-Safe", " • Game-Safe Mode", " • Modo Juego Seguro");
        }

        Notification.Builder b = Build.VERSION.SDK_INT >= 26
                ? new Notification.Builder(this, CHANNEL)
                : new Notification.Builder(this);
        return b.setContentTitle(tr("Ramzy Bubble aktif", "Ramzy Bubble active", "Ramzy Bubble activo"))
                .setContentText(content)
                .setSmallIcon(R.drawable.ic_bubble_notif)
                .setContentIntent(openPi)
                .setOngoing(true)
                .addAction(new Notification.Action.Builder(
                        null, tr("Tutup semua", "Close all", "Cerrar todo"), closePi).build())
                .build();
    }

    private void updateNotification() {
        try {
            NotificationManager nm = getSystemService(NotificationManager.class);
            if (nm != null) nm.notify(NOTIF_ID, buildNotification());
        } catch (Throwable ignored) { }
    }

    private void stopIfIdle() {
        handler.postDelayed(() -> {
            if (windows.isEmpty()) {
                if (hub != null) hub.refresh();
                try { stopForeground(true); } catch (Throwable ignored) { }
                stopSelf();
            }
        }, 300);
    }

    private void closeAllWindows() {
        exitFullscreen();
        for (WebWin w : new ArrayList<>(windows.values())) {
            w.destroy();
        }
        windows.clear();
        focusedWin = null;
        if (hub != null) hub.refresh();
        stopIfIdle();
    }

    private void handleGameFocusChanged(boolean gameFocused) {
        updateNotification();
        applyThemeToAll();
        if (gameFocused && settings.gameSafe()) {
            hibernateMinimizedWebViews(settings.autoHibernate());
        }
        layoutBubbles();
    }

    private void hibernateMinimizedWebViews(boolean allowDestroyRenderer) {
        for (WebWin w : windows.values()) {
            if (!w.visible) {
                w.pauseForGame(allowDestroyRenderer);
            }
        }
    }

    private void applyThemeToAll() {
        Ui.syncThemeFromPrefs(this, prefs);
        boolean gs = isGameSafeActive();
        for (WebWin w : windows.values()) {
            w.applyTheme(gs);
        }
        if (hub != null) hub.refresh();
    }

    private void relayoutOnConfigChange() {
        updateScreenMetrics();
        stackY = clampStackY(stackY);
        stackEdgeX = stackRight ? screenW - dp(56) - dp(8) : dp(8);
        for (WebWin w : windows.values()) {
            w.clampToScreen();
        }
        if (hub != null) hub.onScreenChanged();
        layoutBubbles();
    }

    private boolean anyWindowVisible() {
        for (WebWin w : windows.values()) {
            if (w.visible) return true;
        }
        return false;
    }

    private int topVisibleWindowY() {
        int best = Integer.MAX_VALUE;
        for (WebWin w : windows.values()) {
            if (w.visible) best = Math.min(best, w.winLp.y);
        }
        return best == Integer.MAX_VALUE ? stackY : best;
    }

    private void openOrPresent(WebAppDef def, boolean login) {
        WebWin existing = windows.get(def.id);
        if (existing != null) {
            if (login && def.loginUrl != null) existing.loadUrl(def.loginUrl);
            existing.present();
            layoutBubbles();
            return;
        }
        WebWin win = new WebWin(def, login && def.loginUrl != null ? def.loginUrl : def.url);
        windows.put(def.id, win);
        win.present();
        layoutBubbles();
    }

    private void setFocus(WebWin target) {
        if (focusedWin == target) return;
        if (focusedWin != null) focusedWin.setFocusable(false);
        focusedWin = target;
        if (focusedWin != null) focusedWin.setFocusable(true);
    }

    private void closeWindow(WebWin w) {
        if (fullscreenOwner == w) exitFullscreen();
        if (focusedWin == w) focusedWin = null;
        windows.remove(w.def.id);
        w.destroy();
        layoutBubbles();
        updateNotification();
        stopIfIdle();
    }

    /**
     * Jendela web tidak lagi punya bubble per aplikasi: semua masuk orb
     * tunggal UnifiedBubbleHub (ketuk orb -> dock -> pilih aplikasi).
     */
    private void layoutBubbles() {
        if (hub != null) hub.refresh();
    }

    /**
     * Batasi renderer WebView hidup maks 3 (vivo Y17s gampang kena LMK):
     * jendela minimal tertua di-hibernate memakai mekanisme yang sama dengan
     * Game-Safe (saveState + destroy renderer, pulih saat ditampilkan lagi).
     * Jendela yang sedang tampil tidak pernah disentuh, dan pengaturan
     * Auto-Hibernate mati berarti pengguna memilih semua tetap hidup.
     */
    private void enforceRendererCap() {
        if (settings == null || !settings.autoHibernate()) return;
        int live = 0;
        for (WebWin w : windows.values()) if (w.webView != null) live++;
        for (WebWin w : windows.values()) {
            if (live <= 3) break;
            if (!w.visible && w.webView != null) {
                w.pauseForGame(true);
                live--;
            }
        }
    }

    // ---------- UnifiedBubbleHub.WebProvider ----------

    @Override public java.util.List<UnifiedBubbleHub.WebItem> webItems() {
        java.util.List<UnifiedBubbleHub.WebItem> out = new ArrayList<>();
        for (WebWin w : windows.values()) {
            out.add(new UnifiedBubbleHub.WebItem(w.def.id, w.def.label, w.def.iconRes, w.visible));
        }
        return out;
    }

    @Override public void toggleWeb(String id) {
        WebWin w = windows.get(id);
        if (w == null) return;
        if (w.visible) w.minimize();
        else w.present();
        layoutBubbles();
    }

    @Override public void closeWeb(String id) {
        WebWin w = windows.get(id);
        if (w != null) closeWindow(w);
    }

    @Override public void closeAllWeb() {
        closeAllWindows();
    }

    private void updateViewLayoutThrottled(View v, WindowManager.LayoutParams lp, boolean force) {
        long now = System.currentTimeMillis();
        if (!force && isGameSafeActive() && (now - lastLayoutUpdateMs) < 16L) {
            return;
        }
        lastLayoutUpdateMs = now;
        try {
            wm.updateViewLayout(v, lp);
        } catch (Throwable ignored) { }
    }

    private void showFullscreen(WebWin owner, View view, WebChromeClient.CustomViewCallback cb) {
        if (!windows.containsKey(owner.def.id)) {
            if (cb != null) cb.onCustomViewHidden();
            return;
        }
        exitFullscreen();
        fullscreenOwner = owner;
        fullscreenCustomView = view;
        fullscreenCallback = cb;

        int fw = Math.round(screenW * 0.75f);
        int fh = Math.min(Math.round(fw * 9f / 16f), Math.round(screenH * 0.90f));
        FrameLayout box = new FrameLayout(this);
        box.setBackgroundColor(Color.BLACK);
        box.addView(view, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        WindowManager.LayoutParams lp = new WindowManager.LayoutParams(
                fw, fh,
                WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
                WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL
                        | WindowManager.LayoutParams.FLAG_HARDWARE_ACCELERATED,
                PixelFormat.TRANSLUCENT);
        lp.gravity = Gravity.TOP | Gravity.START;
        lp.x = dp(10);
        lp.y = (screenH - fh) / 2;
        try {
            wm.addView(box, lp);
            fullscreenContainer = box;
        } catch (Throwable t) {
            exitFullscreen();
        }
    }

    private void exitFullscreen() {
        if (fullscreenContainer != null) {
            try { wm.removeView(fullscreenContainer); } catch (Throwable ignored) { }
            fullscreenContainer = null;
        }
        fullscreenCustomView = null;
        if (fullscreenCallback != null) {
            try { fullscreenCallback.onCustomViewHidden(); } catch (Throwable ignored) { }
            fullscreenCallback = null;
        }
        fullscreenOwner = null;
    }

    // ---------- Satu Jendela Web (tanpa bubble per aplikasi) ----------

    private final class WebWin {
        final WebAppDef def;
        String currentUrl;
        String lastLoadedUrl;
        Bundle savedWebState;
        boolean hibernated = false;
        boolean visible = false;
        boolean destroyed = false;

        FrameLayout frame;
        WebView webView;
        ImageView backBtn;
        WindowManager.LayoutParams winLp;
        ScaleGestureDetector scaleDetector;
        int winW, winH;
        int baseWebW = 1;

        WebWin(WebAppDef def, String initialUrl) {
            this.def = def;
            this.currentUrl = initialUrl;
            this.lastLoadedUrl = initialUrl;
            computeDefaultWindowSize();
            initWindowLayoutParams();
            buildFrameAndWebView();
        }

        private void computeDefaultWindowSize() {
            boolean portrait = screenH >= screenW;
            if (portrait) {
                int shortSide = Math.min(screenW, screenH);
                winW = Math.round(shortSide * 0.66f);
                winH = Math.min(Math.round(winW * 1.6f), Math.round(screenH * 0.62f));
            } else {
                winH = Math.round(screenH * 0.82f);
                winW = Math.round(winH * 0.62f);
            }
            clampSize();
        }

        private void clampSize() {
            winW = Math.max(dp(220), Math.min(screenW - dp(8), winW));
            winH = Math.max(dp(260), Math.min(screenH - dp(24), winH));
        }

        private void initWindowLayoutParams() {
            winLp = new WindowManager.LayoutParams(
                    winW, winH,
                    WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
                    WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE
                            | WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL
                            | WindowManager.LayoutParams.FLAG_WATCH_OUTSIDE_TOUCH
                            | WindowManager.LayoutParams.FLAG_HARDWARE_ACCELERATED,
                    PixelFormat.TRANSLUCENT);
            winLp.gravity = Gravity.TOP | Gravity.START;
            winLp.softInputMode = WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE;
            winLp.x = Math.max(dp(4), (screenW - winW) / 2);
            winLp.y = Math.max(dp(40), (screenH - winH) / 3);
        }

        private void buildFrameAndWebView() {
            final boolean gs = isGameSafeActive();
            frame = new FrameLayout(BubbleWebService.this) {
                @Override public boolean dispatchKeyEvent(KeyEvent event) {
                    if (event.getKeyCode() == KeyEvent.KEYCODE_BACK
                            && event.getAction() == KeyEvent.ACTION_UP) {
                        handleBack();
                        return true;
                    }
                    return super.dispatchKeyEvent(event);
                }

                @Override public boolean onInterceptTouchEvent(MotionEvent ev) {
                    if (ev.getPointerCount() >= 2) {
                        scaleDetector.onTouchEvent(ev);
                        return true;
                    }
                    return super.onInterceptTouchEvent(ev);
                }

                @Override public boolean onTouchEvent(MotionEvent ev) {
                    if (ev.getActionMasked() == MotionEvent.ACTION_OUTSIDE) {
                        setFocusable(false);
                        if (focusedWin == WebWin.this) focusedWin = null;
                        return false;
                    }
                    if (ev.getPointerCount() >= 2) {
                        scaleDetector.onTouchEvent(ev);
                        return true;
                    }
                    if (ev.getActionMasked() == MotionEvent.ACTION_DOWN) {
                        setFocus(WebWin.this);
                    }
                    return super.onTouchEvent(ev);
                }
            };
            frame.setBackground(BubbleDrawables.windowFrame(BubbleWebService.this, gs));
            frame.setClipToOutline(true);
            frame.setElevation(gs ? dp(2) : dp(10));

            scaleDetector = new ScaleGestureDetector(BubbleWebService.this,
                    new ScaleGestureDetector.SimpleOnScaleGestureListener() {
                        @Override public boolean onScale(ScaleGestureDetector d) {
                            float f = d.getScaleFactor();
                            if (Math.abs(f - 1f) < 0.004f) return false;
                            int oldW = winW, oldH = winH;
                            winW = Math.round(winW * f);
                            winH = Math.round(winH * f);
                            clampSize();
                            winLp.width = winW;
                            winLp.height = winH;
                            winLp.x = Math.max(dp(4), Math.min(screenW - winW - dp(4),
                                    winLp.x + (oldW - winW) / 2));
                            winLp.y = Math.max(dp(24), Math.min(screenH - winH - dp(24),
                                    winLp.y + (oldH - winH) / 2));
                            applyWebScale();
                            updateViewLayoutThrottled(frame, winLp, false);
                            return true;
                        }
                    });

            ensureWebView();

            backBtn = new ImageView(BubbleWebService.this);
            backBtn.setImageResource(R.drawable.ic_bubble_back);
            backBtn.setColorFilter(Color.WHITE);
            backBtn.setBackground(BubbleDrawables.bubbleCircle(
                    BubbleWebService.this, Ui.withAlpha(0xFF111111, 210), Ui.YELLOW, 1.25f, gs));
            int p = dp(11);
            backBtn.setPadding(p, p, p, p);
            backBtn.setContentDescription(tr("Kembali", "Back", "Atrás"));
            FrameLayout.LayoutParams blp = new FrameLayout.LayoutParams(dp(44), dp(44));
            blp.gravity = Gravity.TOP | Gravity.START;
            blp.setMargins(dp(8), dp(8), 0, 0);
            backBtn.setOnClickListener(v -> handleBack());
            frame.addView(backBtn, blp);
        }

        @SuppressLint({"SetJavaScriptEnabled", "JavascriptInterface"})
        private void ensureWebView() {
            if (webView != null || destroyed) return;
            webView = new WebView(BubbleWebService.this);
            webView.setOverScrollMode(View.OVER_SCROLL_NEVER);
            webView.setBackgroundColor(def.focusCss != null ? Color.BLACK : Color.WHITE);
            webView.setLayerType(View.LAYER_TYPE_NONE, null);

            WebSettings ws = webView.getSettings();
            ws.setJavaScriptEnabled(true);
            ws.setDomStorageEnabled(true);
            ws.setDatabaseEnabled(true);
            ws.setMediaPlaybackRequiresUserGesture(false);
            ws.setUseWideViewPort(true);
            ws.setLoadWithOverviewMode(true);
            ws.setSupportZoom(false);
            ws.setBuiltInZoomControls(false);
            ws.setDisplayZoomControls(false);
            ws.setJavaScriptCanOpenWindowsAutomatically(true);
            ws.setMixedContentMode(WebSettings.MIXED_CONTENT_COMPATIBILITY_MODE);
            ws.setAllowFileAccess(false);
            ws.setAllowContentAccess(false);
            ws.setAllowFileAccessFromFileURLs(false);
            ws.setAllowUniversalAccessFromFileURLs(false);
            ws.setGeolocationEnabled(false);
            ws.setUserAgentString(def.desktop ? WebApps.UA_DESKTOP : WebApps.UA_MOBILE);

            CookieManager cm = CookieManager.getInstance();
            cm.setAcceptCookie(true);
            cm.setAcceptThirdPartyCookies(webView, true);

            webView.addJavascriptInterface(new Object() {
                private long lastKbAt = 0L;
                @JavascriptInterface public void onInput() {
                    long now = System.currentTimeMillis();
                    if (now - lastKbAt < 600L) return;
                    lastKbAt = now;
                    handler.post(() -> {
                        if (destroyed || !visible || webView == null) return;
                        setFocus(WebWin.this);
                        handler.postDelayed(() -> {
                            try {
                                InputMethodManager imm = (InputMethodManager)
                                        getSystemService(INPUT_METHOD_SERVICE);
                                if (imm != null && webView != null) {
                                    imm.showSoftInput(webView, InputMethodManager.SHOW_IMPLICIT);
                                }
                            } catch (Throwable ignored) { }
                        }, 60);
                    });
                }
            }, "LiteKb");

            webView.setWebViewClient(new WebViewClient() {
                @Override public boolean shouldOverrideUrlLoading(WebView view, WebResourceRequest req) {
                    Uri u = req != null ? req.getUrl() : null;
                    if (u == null) return false;
                    String scheme = u.getScheme();
                    if ("http".equalsIgnoreCase(scheme) || "https".equalsIgnoreCase(scheme)) {
                        return false;
                    }
                    // Tolak skema berbahaya/eksternal dengan aman
                    return true;
                }

                @Override public void onPageFinished(WebView view, String url) {
                    super.onPageFinished(view, url);
                    if (destroyed || url == null) return;
                    lastLoadedUrl = url;
                    injectScripts(view, url);
                }
            });

            webView.setWebChromeClient(new WebChromeClient() {
                @Override public void onShowCustomView(View view, CustomViewCallback callback) {
                    showFullscreen(WebWin.this, view, callback);
                }

                @Override public void onHideCustomView() {
                    exitFullscreen();
                }
            });

            baseWebW = Math.max(screenW, Math.round(screenW * def.renderWidthFactor));
            int baseWebH = Math.max(winH, Math.round(winH * (baseWebW / (float) Math.max(1, winW))));
            FrameLayout.LayoutParams wlp = new FrameLayout.LayoutParams(baseWebW, baseWebH);
            wlp.gravity = Gravity.TOP | Gravity.START;
            frame.addView(webView, 0, wlp);
            applyWebScale();

            if (hibernated && savedWebState != null) {
                hibernated = false;
                webView.restoreState(savedWebState);
                savedWebState = null;
            } else {
                webView.loadUrl(currentUrl != null ? currentUrl : def.url);
            }
        }

        private void applyWebScale() {
            if (webView == null) return;
            baseWebW = Math.max(screenW, Math.round(screenW * def.renderWidthFactor));
            float scale = winW / (float) Math.max(1, baseWebW);
            int targetH = Math.max(200, Math.round(winH / Math.max(0.25f, scale)));
            ViewGroup.LayoutParams lp = webView.getLayoutParams();
            if (lp != null && (lp.width != baseWebW || lp.height != targetH)) {
                lp.width = baseWebW;
                lp.height = targetH;
                webView.setLayoutParams(lp);
            }
            webView.setPivotX(0f);
            webView.setPivotY(0f);
            webView.setScaleX(scale);
            webView.setScaleY(scale);
        }

        private void injectScripts(WebView view, String url) {
            view.evaluateJavascript(ORIENTATION_STUB_JS, null);
            view.evaluateJavascript(KEYBOARD_BRIDGE_JS, null);

            String lower = url.toLowerCase();
            boolean isLoginPage = lower.contains("/login") || lower.contains("/signup")
                    || lower.contains("/register") || lower.contains("passport");

            if (def.focusCss != null && !isLoginPage) {
                String escaped = def.focusCss
                        .replace("\\", "\\\\")
                        .replace("'", "\\'")
                        .replace("\n", " ");
                String js = "(function(){if(document.getElementById('lite-focus-css'))return;"
                        + "var s=document.createElement('style');s.id='lite-focus-css';"
                        + "s.textContent='" + escaped + "';"
                        + "(document.head||document.documentElement).appendChild(s);})();";
                view.evaluateJavascript(js, null);
            }

            if ("whatsapp".equals(def.id)) {
                view.evaluateJavascript(WhatsAppMobile.LAYOUT, null);
                view.evaluateJavascript(WhatsAppMobile.loginScript(
                        tr("Tautkan WhatsApp", "Link WhatsApp", "Vincular WhatsApp"),
                        tr("Hubungkan akun WhatsApp kamu untuk mulai chat.",
                           "Connect your WhatsApp account to start chatting.",
                           "Conecta tu cuenta de WhatsApp para chatear."),
                        tr("Login dengan Nomor HP", "Log in with phone number", "Iniciar sesión con número"),
                        tr("Pindai QR Code", "Scan QR Code", "Escanear código QR")), null);
            }
        }

        void loadUrl(String url) {
            this.currentUrl = url;
            this.lastLoadedUrl = url;
            if (webView != null) webView.loadUrl(url);
        }

        void applyTheme(boolean gs) {
            if (frame != null) {
                frame.setBackground(BubbleDrawables.windowFrame(BubbleWebService.this, gs));
                frame.setElevation(gs ? dp(2) : dp(10));
            }
            if (backBtn != null) {
                backBtn.setBackground(BubbleDrawables.bubbleCircle(
                        BubbleWebService.this, Ui.withAlpha(0xFF111111, 210), Ui.YELLOW, 1.25f, gs));
            }
        }

        void setFocusable(boolean focus) {
            if (winLp == null || !visible || frame == null) return;
            if (focus) {
                winLp.flags &= ~WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE;
            } else {
                winLp.flags |= WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE;
            }
            updateViewLayoutThrottled(frame, winLp, true);
        }

        void clampToScreen() {
            clampSize();
            winLp.width = winW;
            winLp.height = winH;
            winLp.x = Math.max(dp(4), Math.min(screenW - winW - dp(4), winLp.x));
            winLp.y = Math.max(dp(24), Math.min(screenH - winH - dp(24), winLp.y));
            if (visible && frame != null) {
                applyWebScale();
                updateViewLayoutThrottled(frame, winLp, true);
            }
        }

        void present() {
            if (destroyed) return;
            if (!Settings.canDrawOverlays(BubbleWebService.this)) {
                Toast.makeText(BubbleWebService.this, tr(
                        "Izin overlay dicabut, buka Pengaturan",
                        "Overlay permission revoked, open Settings",
                        "Permiso de superposición revocado"), Toast.LENGTH_SHORT).show();
                return;
            }
            ensureWebView();
            if (webView != null) {
                webView.onResume();
                webView.resumeTimers();
            }
            if (!visible) {
                clampToScreen();
                try {
                    wm.addView(frame, winLp);
                    visible = true;
                } catch (Throwable t) {
                    Toast.makeText(BubbleWebService.this, tr(
                            "Gagal menampilkan jendela mengambang",
                            "Failed to show floating window",
                            "No se pudo mostrar la ventana flotante"), Toast.LENGTH_SHORT).show();
                    return;
                }
                boolean gs = isGameSafeActive();
                if (!gs) {
                    frame.setScaleX(0.86f);
                    frame.setScaleY(0.86f);
                    frame.setAlpha(0f);
                    frame.animate().scaleX(1f).scaleY(1f).alpha(1f)
                            .setDuration(260).setInterpolator(emphasized).start();
                } else {
                    frame.setScaleX(1f);
                    frame.setScaleY(1f);
                    frame.setAlpha(1f);
                }
            } else {
                // Bawa ke depan
                try {
                    wm.removeView(frame);
                    wm.addView(frame, winLp);
                } catch (Throwable ignored) { }
            }
            layoutBubbles();
            enforceRendererCap();
        }

        void minimize() {
            if (!visible || destroyed) return;
            if (fullscreenOwner == this) exitFullscreen();
            if (focusedWin == this) focusedWin = null;
            visible = false;
            final boolean gs = isGameSafeActive();
            Runnable finishRemove = () -> {
                if (!visible && frame != null) {
                    try { wm.removeView(frame); } catch (Throwable ignored) { }
                    pauseForGame(gs && settings.autoHibernate());
                }
                layoutBubbles();
            };
            if (gs) {
                finishRemove.run();
            } else {
                frame.animate().scaleX(0.82f).scaleY(0.82f).alpha(0f)
                        .setDuration(200).setInterpolator(emphasized)
                        .withEndAction(finishRemove).start();
            }
        }

        /** Game-Safe: hentikan JS timer dan opsional destroy Chromium renderer untuk hemat RAM. */
        void pauseForGame(boolean allowDestroyRenderer) {
            if (webView == null || destroyed) return;
            try {
                webView.onPause();
                // pauseTimers() bersifat global per proses: hanya bila semua jendela minimal
                boolean anyVisible = false;
                for (WebWin w : windows.values()) if (w != this && w.visible) { anyVisible = true; break; }
                if (!anyVisible) webView.pauseTimers();
            } catch (Throwable ignored) { }
            if (allowDestroyRenderer) {
                try {
                    savedWebState = new Bundle();
                    webView.saveState(savedWebState);
                    currentUrl = webView.getUrl() != null ? webView.getUrl() : lastLoadedUrl;
                    CookieManager.getInstance().flush();
                    frame.removeView(webView);
                    webView.stopLoading();
                    webView.loadUrl("about:blank");
                    webView.destroy();
                    webView = null;
                    hibernated = true;
                } catch (Throwable ignored) { }
            }
        }

        void handleBack() {
            if (fullscreenOwner == this) {
                exitFullscreen();
                return;
            }
            if ("whatsapp".equals(def.id) && webView != null) {
                webView.evaluateJavascript(
                        "(function(){return window.__liteWaBack?window.__liteWaBack():false;})()",
                        new ValueCallback<String>() {
                            @Override public void onReceiveValue(String val) {
                                if ("true".equals(val)) return;
                                fallbackBack();
                            }
                        });
                return;
            }
            fallbackBack();
        }

        private void fallbackBack() {
            if (webView != null && webView.canGoBack()) {
                webView.goBack();
            } else {
                minimize();
            }
        }

        void destroy() {
            if (destroyed) return;
            destroyed = true;
            visible = false;
            if (frame != null) {
                try { wm.removeView(frame); } catch (Throwable ignored) { }
            }
            if (webView != null) {
                try {
                    webView.stopLoading();
                    CookieManager.getInstance().flush();
                    webView.loadUrl("about:blank");
                    webView.destroy();
                } catch (Throwable ignored) { }
                webView = null;
            }
            savedWebState = null;
            frame = null;
        }
    }
}
