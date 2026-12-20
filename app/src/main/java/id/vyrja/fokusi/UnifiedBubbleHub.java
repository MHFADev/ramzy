package id.vyrja.fokusi;

import android.animation.ValueAnimator;
import android.content.Context;
import android.content.Intent;
import android.graphics.Bitmap;
import android.graphics.Color;
import android.graphics.Outline;
import android.graphics.PixelFormat;
import android.graphics.drawable.GradientDrawable;
import android.os.Handler;
import android.os.Looper;
import android.provider.Settings;
import android.text.TextUtils;
import android.util.DisplayMetrics;
import android.view.Gravity;
import android.view.HapticFeedbackConstants;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.ViewOutlineProvider;
import android.view.WindowManager;
import android.view.animation.OvershootInterpolator;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * Satu orb Ramzy untuk semua bubble: jendela web yang diminimalkan dan chat
 * WhatsApp tidak lagi menumpuk jadi tumpukan ikon di tepi layar. Ketuk orb
 * membuka dock (daftar chat belum dibaca dulu, lalu aplikasi web), notifikasi
 * WA muncul dari orb sebagai lencana + kartu preview, dan ketuk chat membuka
 * popup Quick Reply (bukan aplikasi WhatsApp).
 *
 * Hub adalah singleton proses yang bisa dipakai dari BubbleWebService maupun
 * ChatNotificationListener: selalu applicationContext, semua kerja di main
 * thread, dan orb hanya tampil bila ada item dari salah satu provider.
 */
public final class UnifiedBubbleHub {

    // ---------- Model item dari provider ----------

    public static final class WebItem {
        public final String id;
        public final String label;
        public final int iconRes;
        public final boolean visible;

        public WebItem(String id, String label, int iconRes, boolean visible) {
            this.id = id;
            this.label = label;
            this.iconRes = iconRes;
            this.visible = visible;
        }
    }

    public static final class ChatItem {
        public final String id;
        public final String title;
        public final String snippet;
        public final String initials;
        public final Bitmap avatar;
        public final int unread;
        public final long lastTime;

        public ChatItem(String id, String title, String snippet, String initials,
                        Bitmap avatar, int unread, long lastTime) {
            this.id = id;
            this.title = title;
            this.snippet = snippet;
            this.initials = initials;
            this.avatar = avatar;
            this.unread = unread;
            this.lastTime = lastTime;
        }
    }

    public interface WebProvider {
        List<WebItem> webItems();
        /** Ketuk item: tampilkan jendela, atau minimalkan bila sedang tampil. */
        void toggleWeb(String id);
        void closeWeb(String id);
        void closeAllWeb();
    }

    public interface ChatProvider {
        List<ChatItem> chatItems();
        /** Ketuk chat: popup Quick Reply (atau WA Web di mode bubble-saja). */
        void openChat(String id);
        /** Buang semua chat dari dock (riwayat & Quick Reply terbuka tetap). */
        void dismissAllChats();
    }

    private static UnifiedBubbleHub instance;

    public static synchronized UnifiedBubbleHub get(Context ctx) {
        if (instance == null) instance = new UnifiedBubbleHub(ctx.getApplicationContext());
        return instance;
    }

    private final Context ctx;
    private final WindowManager wm;
    private final ChatBubbleSettings settings;
    private final Prefs prefs;
    private final Handler handler = new Handler(Looper.getMainLooper());

    private WebProvider webProvider;
    private ChatProvider chatProvider;

    private int screenW, screenH;
    private boolean orbRight = true;
    private int orbY;
    private boolean orbAttached = false;
    private boolean dockOpen = false;
    private boolean dragging = false;

    private FrameLayout orbRoot;
    private TextView badgeTv;
    private TextView countPill;
    private ImageView waBadge;
    private WindowManager.LayoutParams orbLp;

    private View scrim;
    private LinearLayout dockRoot;
    private WindowManager.LayoutParams dockLp;

    private View closeTarget;
    private boolean closeHighlighted = false;
    private boolean closeAttached = false;

    private View waPop;
    private View previewCard;
    private final Runnable hidePreviewRunnable = this::hidePreviewAndPop;

    private UnifiedBubbleHub(Context appCtx) {
        this.ctx = appCtx;
        this.wm = (WindowManager) appCtx.getSystemService(Context.WINDOW_SERVICE);
        this.settings = new ChatBubbleSettings(appCtx);
        this.prefs = new Prefs(appCtx);
        updateScreen();
        int savedY = settings.orbY();
        if (savedY == Integer.MIN_VALUE) savedY = settings.stackY();
        orbY = savedY == Integer.MIN_VALUE ? Math.round(screenH * 0.30f) : clampOrbY(savedY);
        int savedX = settings.orbX();
        if (savedX == Integer.MIN_VALUE) savedX = settings.stackX();
        orbRight = savedX == Integer.MIN_VALUE || savedX >= screenW / 2;
    }

    // ---------- Registrasi provider ----------

    public void registerWebProvider(WebProvider p) {
        handler.post(() -> { webProvider = p; refreshInternal(); });
    }

    public void unregisterWebProvider(WebProvider p) {
        handler.post(() -> {
            if (webProvider == p) webProvider = null;
            refreshInternal();
        });
    }

    public void registerChatProvider(ChatProvider p) {
        handler.post(() -> { chatProvider = p; refreshInternal(); });
    }

    public void unregisterChatProvider(ChatProvider p) {
        handler.post(() -> {
            if (chatProvider == p) chatProvider = null;
            hidePreviewAndPop();
            refreshInternal();
        });
    }

    /** Panggil setelah item berubah (jendela dibuka/ditutup, chat masuk, tema, dsb). */
    public void refresh() {
        handler.post(this::refreshInternal);
    }

    public void onScreenChanged() {
        handler.post(() -> {
            updateScreen();
            orbY = clampOrbY(orbY);
            if (orbAttached && !dragging) moveOrbToDocked(false);
            if (dockOpen) rebuildDock();
            refreshInternal();
        });
    }

    // ---------- Helper ----------

    private String tr(String id, String en, String es) {
        return Ui.tr3(prefs, id, en, es);
    }

    private int dp(float v) {
        return Ui.dp(ctx, v);
    }

    private boolean gameSafe() {
        return settings.gameSafe() && FocusService.isGameFocused();
    }

    private boolean calmMotion() {
        return gameSafe() || Ui.isReducedMotion(ctx);
    }

    private void updateScreen() {
        DisplayMetrics dm = ctx.getResources().getDisplayMetrics();
        screenW = Math.max(320, dm.widthPixels);
        screenH = Math.max(480, dm.heightPixels);
    }

    /** Diameter lingkaran orb dari pengaturan pengguna (44-80dp). */
    private int orbDp() {
        return settings.orbSizeDp();
    }

    private int orbWindowSize() {
        return dp(orbDp() + 8);
    }

    /** Terapkan ukuran orb baru ke orb yang sedang tampil, tanpa restart. */
    public void applyOrbSize() {
        handler.post(() -> {
            orbY = clampOrbY(orbY);
            if (orbAttached && orbRoot != null) {
                try { wm.removeView(orbRoot); } catch (Throwable ignored) { }
                orbAttached = false;
                orbRoot = null;
                badgeTv = null;
                countPill = null;
                waBadge = null;
            }
            hidePreviewAndPop();
            refreshInternal();
            if (orbAttached && !dragging) moveOrbToDocked(false);
            if (dockOpen) rebuildDock();
        });
    }

    private int dockedX() {
        // Sedikit menempel masuk tepi (tuck 4dp) supaya rapi, badge tetap terlihat.
        return orbRight ? screenW - orbWindowSize() + dp(4) : -dp(4);
    }

    private int clampOrbY(int y) {
        return Math.max(dp(24), Math.min(screenH - dp(80) - orbWindowSize(), y));
    }

    private List<WebItem> webItems() {
        if (webProvider == null) return Collections.emptyList();
        try {
            List<WebItem> l = webProvider.webItems();
            return l == null ? Collections.emptyList() : l;
        } catch (Throwable t) {
            return Collections.emptyList();
        }
    }

    private List<ChatItem> chatItems() {
        if (chatProvider == null || !settings.bubbleNotif()) return Collections.emptyList();
        try {
            List<ChatItem> l = chatProvider.chatItems();
            if (l == null) return Collections.emptyList();
            List<ChatItem> sorted = new ArrayList<>(l);
            Collections.sort(sorted, (a, b) -> {
                boolean au = a.unread > 0, bu = b.unread > 0;
                if (au != bu) return au ? -1 : 1;
                return Long.compare(b.lastTime, a.lastTime);
            });
            return sorted;
        } catch (Throwable t) {
            return Collections.emptyList();
        }
    }

    // ---------- Orb ----------

    private void refreshInternal() {
        Ui.syncThemeFromPrefs(ctx, prefs);
        List<WebItem> web = webItems();
        List<ChatItem> chats = chatItems();
        boolean hasItems = !web.isEmpty() || !chats.isEmpty();
        if (!hasItems || !Settings.canDrawOverlays(ctx)) {
            if (dockOpen) collapseDock(false);
            hidePreviewAndPop();
            detachOrb();
            return;
        }
        ensureOrb();
        updateBadge(web, chats);
        if (dockOpen) rebuildDock();
    }

    private void ensureOrb() {
        if (orbAttached) {
            applyOrbIdleLook();
            return;
        }
        int size = orbWindowSize();
        orbRoot = new FrameLayout(ctx);
        orbRoot.setContentDescription(tr("Bubble Ramzy", "Ramzy bubble", "Burbuja Ramzy"));

        // Lingkaran kaca sesuai ukuran pilihan pengguna: gradasi kuning + ring + maskot.
        FrameLayout circle = new FrameLayout(ctx);
        GradientDrawable bg = new GradientDrawable(
                GradientDrawable.Orientation.TL_BR,
                new int[]{Ui.withAlpha(Ui.YELLOW, 255), Ui.withAlpha(Ui.YELLOW, 215)});
        bg.setShape(GradientDrawable.OVAL);
        bg.setStroke(Math.max(1, dp(2f)), Ui.DARK ? Ui.withAlpha(0xFFFFFFFF, 90) : Ui.BORDER);
        circle.setBackground(bg);
        circle.setElevation(gameSafe() ? dp(2) : dp(10));
        FrameLayout.LayoutParams clp = new FrameLayout.LayoutParams(dp(orbDp()), dp(orbDp()));
        clp.gravity = Gravity.CENTER;
        orbRoot.addView(circle, clp);

        ImageView mascot = new ImageView(ctx);
        mascot.setImageResource(R.drawable.ramzy_mascot);
        mascot.setScaleType(ImageView.ScaleType.CENTER_CROP);
        mascot.setOutlineProvider(new ViewOutlineProvider() {
            @Override public void getOutline(View view, Outline outline) {
                outline.setOval(0, 0, view.getWidth(), view.getHeight());
            }
        });
        mascot.setClipToOutline(true);
        FrameLayout.LayoutParams mlp = new FrameLayout.LayoutParams(dp(orbDp() - 8), dp(orbDp() - 8));
        mlp.gravity = Gravity.CENTER;
        orbRoot.addView(mascot, mlp);

        // Lencana WA kecil: muncul selama ada chat belum dibaca.
        waBadge = new ImageView(ctx);
        waBadge.setImageResource(R.drawable.ic_bubble_whatsapp);
        int waBadgeDp = Math.max(16, Math.min(26, Math.round(orbDp() / 3f)));
        FrameLayout.LayoutParams wlp = new FrameLayout.LayoutParams(dp(waBadgeDp), dp(waBadgeDp));
        wlp.gravity = Gravity.BOTTOM | Gravity.END;
        wlp.setMargins(0, 0, dp(2), dp(2));
        waBadge.setVisibility(View.GONE);
        orbRoot.addView(waBadge, wlp);

        // Badge merah: total chat WA belum dibaca.
        badgeTv = Ui.textW(ctx, "", 10f, Color.WHITE, 800);
        badgeTv.setGravity(Gravity.CENTER);
        badgeTv.setBackground(BubbleDrawables.unreadBadge(ctx));
        badgeTv.setPadding(dp(4), 0, dp(4), 0);
        FrameLayout.LayoutParams blp = new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT,
                dp(Math.max(18, Math.min(24, Math.round(orbDp() / 3f)))));
        blp.gravity = Gravity.TOP | Gravity.END;
        blp.setMargins(0, dp(1), dp(1), 0);
        badgeTv.setVisibility(View.GONE);
        orbRoot.addView(badgeTv, blp);

        // Pil jumlah item di dalam orb (saat tidak ada chat belum dibaca).
        countPill = Ui.textW(ctx, "", 10f, Color.WHITE, 800);
        countPill.setGravity(Gravity.CENTER);
        countPill.setBackground(Ui.rounded(Ui.withAlpha(0xFF111111, 225), 999, ctx));
        countPill.setPadding(dp(6), dp(1), dp(6), dp(1));
        FrameLayout.LayoutParams plp = new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        plp.gravity = Gravity.BOTTOM | Gravity.START;
        plp.setMargins(dp(1), 0, 0, dp(2));
        countPill.setVisibility(View.GONE);
        orbRoot.addView(countPill, plp);

        orbLp = new WindowManager.LayoutParams(
                size, size,
                WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE
                        | WindowManager.LayoutParams.FLAG_HARDWARE_ACCELERATED,
                PixelFormat.TRANSLUCENT);
        orbLp.gravity = Gravity.TOP | Gravity.START;
        orbLp.x = dockedX();
        orbLp.y = orbY;

        orbRoot.setOnTouchListener(new OrbTouch());
        try {
            wm.addView(orbRoot, orbLp);
            orbAttached = true;
            applyOrbIdleLook();
            if (!calmMotion()) {
                orbRoot.setScaleX(0.6f);
                orbRoot.setScaleY(0.6f);
                orbRoot.animate().scaleX(1f).scaleY(1f)
                        .setDuration(240).setInterpolator(new OvershootInterpolator(1.15f)).start();
            }
        } catch (Throwable t) {
            orbAttached = false;
            orbRoot = null;
        }
    }

    private void applyOrbIdleLook() {
        if (!orbAttached || orbRoot == null || dragging) return;
        float alpha = dockOpen ? 1f : (gameSafe() ? 0.6f : 0.88f);
        orbRoot.animate().alpha(alpha).setDuration(160).start();
    }

    private void detachOrb() {
        if (orbAttached && orbRoot != null) {
            try { wm.removeView(orbRoot); } catch (Throwable ignored) { }
        }
        orbAttached = false;
        orbRoot = null;
        badgeTv = null;
        countPill = null;
        waBadge = null;
    }

    private void updateBadge(List<WebItem> web, List<ChatItem> chats) {
        if (!orbAttached) return;
        int unread = 0;
        for (ChatItem c : chats) unread += Math.max(0, c.unread);
        if (badgeTv != null) {
            if (unread > 0) {
                badgeTv.setText(unread > 99 ? "99+" : String.valueOf(unread));
                badgeTv.setMinWidth(dp(Math.max(18, Math.min(24, Math.round(orbDp() / 3f)))));
                badgeTv.setVisibility(View.VISIBLE);
            } else {
                badgeTv.setVisibility(View.GONE);
            }
        }
        if (waBadge != null) {
            waBadge.setVisibility(unread > 0 ? View.VISIBLE : View.GONE);
        }
        int total = web.size() + chats.size();
        if (countPill != null) {
            if (unread == 0 && total > 1) {
                countPill.setText(String.valueOf(total));
                countPill.setVisibility(View.VISIBLE);
            } else {
                countPill.setVisibility(View.GONE);
            }
        }
    }

    private void moveOrbToDocked(boolean animate) {
        if (!orbAttached || orbRoot == null) return;
        final int targetX = dockedX();
        final int targetY = clampOrbY(orbY);
        orbY = targetY;
        settings.saveOrbPos(orbRight ? screenW : 0, orbY);
        if (!animate || calmMotion()) {
            orbLp.x = targetX;
            orbLp.y = targetY;
            try { wm.updateViewLayout(orbRoot, orbLp); } catch (Throwable ignored) { }
            return;
        }
        final int startX = orbLp.x;
        final int startY = orbLp.y;
        ValueAnimator va = ValueAnimator.ofFloat(0f, 1f);
        va.setDuration(280);
        va.setInterpolator(Ui.springRelease());
        va.addUpdateListener(a -> {
            float f = (float) a.getAnimatedValue();
            orbLp.x = Math.round(startX + (targetX - startX) * f);
            orbLp.y = Math.round(startY + (targetY - startY) * f);
            try { wm.updateViewLayout(orbRoot, orbLp); } catch (Throwable ignored) { }
        });
        va.start();
    }

    /** Denyut kecil orb saat pesan baru masuk. */
    public void pulseOrb() {
        handler.post(() -> {
            if (!orbAttached || orbRoot == null || calmMotion()) return;
            orbRoot.animate().cancel();
            orbRoot.setScaleX(1f);
            orbRoot.setScaleY(1f);
            orbRoot.animate().scaleX(1.14f).scaleY(1.14f).setDuration(130)
                    .withEndAction(() -> {
                        if (orbRoot != null) {
                            orbRoot.animate().scaleX(1f).scaleY(1f).setDuration(220)
                                    .setInterpolator(new OvershootInterpolator(2.2f)).start();
                        }
                    }).start();
        });
    }

    private final class OrbTouch implements View.OnTouchListener {
        private float downRawX, downRawY;
        private int startX, startY;
        private long downAt;

        @Override public boolean onTouch(View v, MotionEvent e) {
            int size = orbWindowSize();
            switch (e.getActionMasked()) {
                case MotionEvent.ACTION_DOWN:
                    downRawX = e.getRawX();
                    downRawY = e.getRawY();
                    startX = orbLp.x;
                    startY = orbLp.y;
                    dragging = false;
                    downAt = System.currentTimeMillis();
                    if (orbRoot != null) orbRoot.animate().alpha(1f).setDuration(90).start();
                    return true;
                case MotionEvent.ACTION_MOVE: {
                    float dx = e.getRawX() - downRawX;
                    float dy = e.getRawY() - downRawY;
                    if (!dragging && (Math.abs(dx) > dp(8) || Math.abs(dy) > dp(8))) {
                        dragging = true;
                        if (dockOpen) collapseDock(false);
                        hidePreviewAndPop();
                        showCloseTarget();
                        v.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS);
                    }
                    if (dragging) {
                        orbLp.x = Math.max(-dp(10), Math.min(screenW - size + dp(10),
                                Math.round(startX + dx)));
                        orbLp.y = Math.max(dp(16), Math.min(screenH - size - dp(16),
                                Math.round(startY + dy)));
                        try { wm.updateViewLayout(orbRoot, orbLp); } catch (Throwable ignored) { }
                        setCloseHighlight(isOverClose(e.getRawX(), e.getRawY()));
                    }
                    return true;
                }
                case MotionEvent.ACTION_UP: {
                    if (dragging) {
                        boolean overClose = isOverClose(e.getRawX(), e.getRawY());
                        hideCloseTarget();
                        dragging = false;
                        if (overClose) {
                            v.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS);
                            closeEverything();
                        } else {
                            orbRight = (orbLp.x + size / 2) >= screenW / 2;
                            orbY = clampOrbY(orbLp.y);
                            moveOrbToDocked(true);
                            v.performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP);
                            applyOrbIdleLook();
                        }
                    } else if (System.currentTimeMillis() - downAt < 400) {
                        v.performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP);
                        if (dockOpen) collapseDock(true);
                        else expandDock();
                    }
                    return true;
                }
                case MotionEvent.ACTION_CANCEL:
                    if (dragging) {
                        dragging = false;
                        hideCloseTarget();
                        orbRight = (orbLp.x + size / 2) >= screenW / 2;
                        orbY = clampOrbY(orbLp.y);
                        moveOrbToDocked(true);
                    }
                    applyOrbIdleLook();
                    return true;
                default:
                    return false;
            }
        }
    }

    private void closeEverything() {
        if (dockOpen) collapseDock(false);
        hidePreviewAndPop();
        if (chatProvider != null) {
            try { chatProvider.dismissAllChats(); } catch (Throwable ignored) { }
        }
        if (webProvider != null) {
            try { webProvider.closeAllWeb(); } catch (Throwable ignored) { }
        }
        refreshInternal();
    }

    // ---------- Target tutup ✕ (seret orb ke sini) ----------

    private int closeCx() { return screenW / 2; }
    private int closeCy() { return screenH - dp(110); }

    private void showCloseTarget() {
        if (closeTarget == null) {
            int size = dp(64);
            FrameLayout box = new FrameLayout(ctx);
            box.setBackground(BubbleDrawables.closeTargetBg(ctx, false));
            TextView x = new TextView(ctx);
            x.setText("✕");
            x.setTextColor(Color.WHITE);
            x.setTextSize(22f);
            x.setGravity(Gravity.CENTER);
            box.addView(x, new FrameLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
            WindowManager.LayoutParams lp = new WindowManager.LayoutParams(
                    size, size,
                    WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
                    WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE
                            | WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE,
                    PixelFormat.TRANSLUCENT);
            lp.gravity = Gravity.TOP | Gravity.START;
            lp.x = closeCx() - size / 2;
            lp.y = closeCy() - size / 2;
            try {
                wm.addView(box, lp);
                closeTarget = box;
                closeAttached = true;
            } catch (Throwable ignored) { }
        }
        if (closeAttached && closeTarget != null) {
            closeTarget.setVisibility(View.VISIBLE);
            closeTarget.setAlpha(0f);
            closeTarget.setScaleX(0.75f);
            closeTarget.setScaleY(0.75f);
            closeTarget.animate().alpha(1f).scaleX(1f).scaleY(1f)
                    .setDuration(calmMotion() ? 80 : 160).start();
        }
    }

    private void hideCloseTarget() {
        setCloseHighlight(false);
        if (closeAttached && closeTarget != null) {
            final View t = closeTarget;
            t.animate().alpha(0f).scaleX(0.75f).scaleY(0.75f).setDuration(110)
                    .withEndAction(() -> t.setVisibility(View.GONE)).start();
        }
    }

    private boolean isOverClose(float rawX, float rawY) {
        float dx = rawX - closeCx();
        float dy = rawY - closeCy();
        float r = dp(70);
        return dx * dx + dy * dy <= r * r;
    }

    private void setCloseHighlight(boolean on) {
        if (closeHighlighted == on || !closeAttached || closeTarget == null) return;
        closeHighlighted = on;
        closeTarget.setBackground(BubbleDrawables.closeTargetBg(ctx, on));
        float s = on ? 1.25f : 1f;
        closeTarget.animate().scaleX(s).scaleY(s).setDuration(120).start();
        if (on && orbRoot != null) {
            orbRoot.performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP);
        }
    }

    // ---------- Dock ----------

    private void expandDock() {
        if (dockOpen || !orbAttached) return;
        hidePreviewAndPop();
        dockOpen = true;
        // Scrim transparan hanya selama dock terbuka: ketuk di luar = tutup.
        scrim = new View(ctx);
        scrim.setBackgroundColor(Color.argb(46, 0, 0, 0));
        scrim.setOnClickListener(v -> collapseDock(true));
        WindowManager.LayoutParams slp = new WindowManager.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT,
                WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE
                        | WindowManager.LayoutParams.FLAG_HARDWARE_ACCELERATED,
                PixelFormat.TRANSLUCENT);
        slp.gravity = Gravity.TOP | Gravity.START;
        try {
            wm.addView(scrim, slp);
        } catch (Throwable t) {
            scrim = null;
            dockOpen = false;
            return;
        }
        rebuildDock();
        // Orb tetap di atas scrim/dock: ketuk orb menutup dock, seret orb
        // menutup dock lalu memindahkan orb.
        if (orbAttached && orbRoot != null) {
            try {
                wm.removeView(orbRoot);
                wm.addView(orbRoot, orbLp);
            } catch (Throwable ignored) { }
        }
        applyOrbIdleLook();
        if (orbRoot != null) {
            orbRoot.performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP);
        }
    }

    private void collapseDock(boolean animate) {
        if (!dockOpen && scrim == null && dockRoot == null) return;
        dockOpen = false;
        if (scrim != null) {
            try { wm.removeView(scrim); } catch (Throwable ignored) { }
            scrim = null;
        }
        if (dockRoot != null) {
            final View d = dockRoot;
            dockRoot = null;
            if (animate && !calmMotion()) {
                d.animate().alpha(0f).scaleX(0.9f).scaleY(0.9f).setDuration(150)
                        .withEndAction(() -> {
                            try { wm.removeView(d); } catch (Throwable ignored) { }
                        }).start();
            } else {
                try { wm.removeView(d); } catch (Throwable ignored) { }
            }
        }
        applyOrbIdleLook();
    }

    private void rebuildDock() {
        if (!dockOpen) return;
        List<WebItem> web = webItems();
        List<ChatItem> chats = chatItems();
        if (web.isEmpty() && chats.isEmpty()) {
            collapseDock(false);
            refreshInternal();
            return;
        }
        boolean firstBuild = dockRoot == null;
        LinearLayout panel = buildDockPanel(web, chats);

        int dockW = Math.min(dp(320), screenW - dp(24));
        int estH = estimateDockHeight(web, chats);
        int maxH = Math.round(screenH * 0.60f);
        int dockH = Math.min(estH, maxH);
        boolean below = orbY + orbWindowSize() / 2 < screenH / 2;
        int avail = below ? screenH - (orbY + orbWindowSize() + dp(16))
                : orbY - dp(16);
        dockH = Math.max(dp(140), Math.min(dockH, Math.max(dp(140), avail)));
        int dockX = orbRight ? screenW - dockW - dp(10) : dp(10);
        int dockY = below ? orbY + orbWindowSize() + dp(8)
                : Math.max(dp(16), orbY - dockH - dp(8));

        if (dockRoot == null) {
            dockLp = new WindowManager.LayoutParams(
                    dockW, dockH,
                    WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
                    WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE
                            | WindowManager.LayoutParams.FLAG_HARDWARE_ACCELERATED,
                    PixelFormat.TRANSLUCENT);
            dockLp.gravity = Gravity.TOP | Gravity.START;
            dockLp.x = dockX;
            dockLp.y = dockY;
            dockRoot = panel;
            try {
                wm.addView(dockRoot, dockLp);
            } catch (Throwable t) {
                dockRoot = null;
                collapseDock(false);
                return;
            }
        } else {
            // Ganti isi di tempat supaya posisi & animasi tidak meloncat.
            LinearLayout old = dockRoot;
            dockRoot = panel;
            dockLp.width = dockW;
            dockLp.height = dockH;
            dockLp.x = dockX;
            dockLp.y = dockY;
            try {
                wm.removeView(old);
                wm.addView(dockRoot, dockLp);
            } catch (Throwable t) {
                dockRoot = null;
                collapseDock(false);
                return;
            }
        }

        if (firstBuild && !calmMotion()) {
            dockRoot.setPivotX(orbRight ? dockW - dp(30) : dp(30));
            dockRoot.setPivotY(below ? 0f : dockH);
            dockRoot.setScaleX(0.82f);
            dockRoot.setScaleY(0.82f);
            dockRoot.setAlpha(0f);
            dockRoot.animate().scaleX(1f).scaleY(1f).alpha(1f)
                    .setDuration(300).setInterpolator(new OvershootInterpolator(0.9f)).start();
            staggerRows(panel);
        }
    }

    private int estimateDockHeight(List<WebItem> web, List<ChatItem> chats) {
        int h = dp(54); // header
        if (!chats.isEmpty()) h += dp(30) + chats.size() * dp(62);
        if (!web.isEmpty()) h += dp(30) + web.size() * dp(62);
        if (chats.isEmpty() && web.isEmpty()) h += dp(52);
        h += dp(58); // footer
        return h;
    }

    private void staggerRows(ViewGroup root) {
        List<View> rows = new ArrayList<>();
        collectRows(root, rows);
        int i = 0;
        for (View row : rows) {
            row.setAlpha(0f);
            row.setTranslationY(dp(14));
            row.animate().alpha(1f).translationY(0f)
                    .setStartDelay(Math.min(i, 8) * 28L)
                    .setDuration(260)
                    .setInterpolator(new OvershootInterpolator(0.8f))
                    .start();
            i++;
        }
    }

    private void collectRows(View v, List<View> out) {
        if (v.getTag() != null && "dock-row".equals(v.getTag())) out.add(v);
        if (v instanceof ViewGroup) {
            ViewGroup g = (ViewGroup) v;
            for (int i = 0; i < g.getChildCount(); i++) collectRows(g.getChildAt(i), out);
        }
    }

    private LinearLayout buildDockPanel(List<WebItem> web, List<ChatItem> chats) {
        LinearLayout panel = new LinearLayout(ctx);
        panel.setOrientation(LinearLayout.VERTICAL);
        GradientDrawable bg = new GradientDrawable();
        bg.setCornerRadius(dp(24));
        bg.setColor(Ui.withAlpha(Ui.CARD, gameSafe() ? 255 : 248));
        bg.setStroke(Math.max(1, dp(1.25f)),
                Ui.DARK ? Ui.withAlpha(Ui.YELLOW, 110) : Ui.HAIRLINE);
        panel.setBackground(bg);
        panel.setElevation(gameSafe() ? dp(3) : dp(14));
        panel.setPadding(dp(10), dp(8), dp(10), dp(10));

        // Header
        LinearLayout header = new LinearLayout(ctx);
        header.setOrientation(LinearLayout.HORIZONTAL);
        header.setGravity(Gravity.CENTER_VERTICAL);
        header.setPadding(dp(8), dp(4), dp(4), dp(2));
        ImageView logo = new ImageView(ctx);
        logo.setImageResource(R.drawable.ramzy_mascot);
        logo.setScaleType(ImageView.ScaleType.CENTER_CROP);
        logo.setOutlineProvider(new ViewOutlineProvider() {
            @Override public void getOutline(View view, Outline outline) {
                outline.setOval(0, 0, view.getWidth(), view.getHeight());
            }
        });
        logo.setClipToOutline(true);
        header.addView(logo, new LinearLayout.LayoutParams(dp(30), dp(30)));
        TextView title = Ui.textW(ctx, tr("Bubble Ramzy", "Ramzy Bubble", "Burbuja Ramzy"),
                15f, Ui.INK, 800);
        LinearLayout.LayoutParams tlp = new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        tlp.setMargins(dp(10), 0, 0, 0);
        header.addView(title, tlp);
        int unread = 0;
        for (ChatItem c : chats) unread += Math.max(0, c.unread);
        if (unread > 0) {
            TextView ub = Ui.textW(ctx,
                    unread + " " + tr("baru", "new", "nuevos"), 11f, Color.WHITE, 800);
            ub.setBackground(Ui.rounded(0xFFFF2D3F, 999, ctx));
            ub.setPadding(dp(9), dp(3), dp(9), dp(3));
            header.addView(ub);
        }
        panel.addView(header, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(46)));

        ScrollView scroll = new ScrollView(ctx);
        scroll.setVerticalScrollBarEnabled(false);
        scroll.setOverScrollMode(View.OVER_SCROLL_NEVER);
        LinearLayout list = new LinearLayout(ctx);
        list.setOrientation(LinearLayout.VERTICAL);

        if (!chats.isEmpty()) {
            list.addView(sectionLabel(tr("Chat WhatsApp", "WhatsApp chats", "Chats de WhatsApp")));
            for (ChatItem c : chats) list.addView(chatRow(c));
        }
        if (!web.isEmpty()) {
            list.addView(sectionLabel(tr("Aplikasi web", "Web apps", "Apps web")));
            for (WebItem w : web) list.addView(webRow(w));
        }
        if (chats.isEmpty() && web.isEmpty()) {
            TextView empty = Ui.text(ctx,
                    tr("Belum ada bubble aktif. Tambah aplikasi di bawah.",
                       "No active bubbles yet. Add an app below.",
                       "Aún no hay burbujas activas. Añade una app abajo."),
                    13f, Ui.SUB, false);
            empty.setGravity(Gravity.CENTER);
            empty.setPadding(dp(12), dp(16), dp(12), dp(16));
            list.addView(empty);
        }
        scroll.addView(list, new ScrollView.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        panel.addView(scroll, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));

        // Footer
        LinearLayout footer = new LinearLayout(ctx);
        footer.setOrientation(LinearLayout.HORIZONTAL);
        footer.setGravity(Gravity.CENTER_VERTICAL);
        footer.setPadding(0, dp(8), 0, 0);

        TextView add = Ui.textW(ctx,
                "+  " + tr("Tambah aplikasi", "Add app", "Añadir app"), 13f, Ui.ON_YELLOW, 800);
        add.setGravity(Gravity.CENTER);
        add.setBackground(Ui.rounded(Ui.YELLOW, 999, ctx));
        add.setPadding(dp(14), dp(11), dp(14), dp(11));
        add.setClickable(true);
        add.setOnClickListener(v -> {
            collapseDock(false);
            Intent i = new Intent(ctx, MainActivity.class)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_SINGLE_TOP)
                    .putExtra("open_page", "bubble");
            try { ctx.startActivity(i); } catch (Throwable ignored) { }
        });
        footer.addView(add, new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        TextView closeAll = Ui.textW(ctx,
                tr("Tutup semua", "Close all", "Cerrar todo"), 13f, Ui.RED, 700);
        closeAll.setGravity(Gravity.CENTER);
        closeAll.setPadding(dp(14), dp(11), dp(10), dp(11));
        closeAll.setClickable(true);
        closeAll.setOnClickListener(v -> closeEverything());
        footer.addView(closeAll);

        panel.addView(footer, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        return panel;
    }

    private TextView sectionLabel(String s) {
        TextView t = Ui.textW(ctx, s.toUpperCase(), 10.5f, Ui.FAINT, 800);
        t.setLetterSpacing(0.08f);
        t.setPadding(dp(10), dp(10), dp(10), dp(4));
        return t;
    }

    private View chatRow(final ChatItem c) {
        LinearLayout row = new LinearLayout(ctx);
        row.setTag("dock-row");
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(dp(8), dp(7), dp(8), dp(7));
        row.setBackground(Ui.rounded(
                c.unread > 0 ? Ui.TINT_CREAM : Color.TRANSPARENT, 18, ctx));
        row.setClickable(true);
        row.setContentDescription(c.title);

        FrameLayout avBox = new FrameLayout(ctx);
        FrameLayout circle = new FrameLayout(ctx);
        circle.setBackground(BubbleDrawables.chatHeadBg(ctx, gameSafe()));
        circle.setClipToOutline(true);
        TextView initials = Ui.textW(ctx, c.initials == null ? "W" : c.initials, 15f, Ui.INK, 800);
        initials.setGravity(Gravity.CENTER);
        circle.addView(initials, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        if (c.avatar != null && !c.avatar.isRecycled()) {
            ImageView av = new ImageView(ctx);
            av.setImageBitmap(c.avatar);
            av.setScaleType(ImageView.ScaleType.CENTER_CROP);
            circle.addView(av, new FrameLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        }
        avBox.addView(circle, new FrameLayout.LayoutParams(dp(46), dp(46)));
        ImageView wa = new ImageView(ctx);
        wa.setImageResource(R.drawable.ic_bubble_whatsapp);
        FrameLayout.LayoutParams wlp = new FrameLayout.LayoutParams(dp(16), dp(16));
        wlp.gravity = Gravity.BOTTOM | Gravity.END;
        avBox.addView(wa, wlp);
        row.addView(avBox, new LinearLayout.LayoutParams(dp(48), dp(48)));

        LinearLayout texts = new LinearLayout(ctx);
        texts.setOrientation(LinearLayout.VERTICAL);
        TextView name = Ui.textW(ctx, c.title == null ? "WhatsApp" : c.title, 14f, Ui.INK, 700);
        name.setSingleLine(true);
        name.setEllipsize(TextUtils.TruncateAt.END);
        texts.addView(name);
        String snippet = settings.hideContent()
                ? tr("Pesan baru", "New message", "Mensaje nuevo")
                : (c.snippet == null ? "" : c.snippet);
        TextView snip = Ui.text(ctx, snippet, 12f, Ui.SUB, false);
        snip.setSingleLine(true);
        snip.setEllipsize(TextUtils.TruncateAt.END);
        snip.setPadding(0, dp(2), 0, 0);
        texts.addView(snip);
        LinearLayout.LayoutParams txlp = new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        txlp.setMargins(dp(11), 0, dp(6), 0);
        row.addView(texts, txlp);

        if (c.unread > 0) {
            TextView ub = Ui.textW(ctx, c.unread > 99 ? "99+" : String.valueOf(c.unread),
                    11f, Color.WHITE, 800);
            ub.setGravity(Gravity.CENTER);
            ub.setBackground(BubbleDrawables.unreadBadge(ctx));
            ub.setMinWidth(dp(22));
            ub.setPadding(dp(5), dp(2), dp(5), dp(2));
            row.addView(ub);
        }

        row.setOnClickListener(v -> {
            collapseDock(false);
            if (chatProvider != null) {
                try { chatProvider.openChat(c.id); } catch (Throwable ignored) { }
            }
            refreshInternal();
        });
        LinearLayout.LayoutParams rlp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(62));
        rlp.setMargins(0, dp(1), 0, dp(1));
        row.setLayoutParams(rlp);
        return row;
    }

    private View webRow(final WebItem w) {
        LinearLayout row = new LinearLayout(ctx);
        row.setTag("dock-row");
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(dp(8), dp(7), dp(4), dp(7));
        row.setClickable(true);
        row.setContentDescription(w.label);

        FrameLayout iconBox = new FrameLayout(ctx);
        iconBox.setBackground(BubbleDrawables.appTileCircle(ctx));
        ImageView iv = new ImageView(ctx);
        iv.setImageResource(w.iconRes);
        FrameLayout.LayoutParams ilp = new FrameLayout.LayoutParams(dp(28), dp(28));
        ilp.gravity = Gravity.CENTER;
        iconBox.addView(iv, ilp);
        row.addView(iconBox, new LinearLayout.LayoutParams(dp(48), dp(48)));

        LinearLayout texts = new LinearLayout(ctx);
        texts.setOrientation(LinearLayout.VERTICAL);
        TextView name = Ui.textW(ctx, w.label, 14f, Ui.INK, 700);
        name.setSingleLine(true);
        name.setEllipsize(TextUtils.TruncateAt.END);
        texts.addView(name);
        TextView state = Ui.text(ctx,
                w.visible
                        ? tr("Terbuka — ketuk untuk minimalkan", "Open — tap to minimize",
                             "Abierta — toca para minimizar")
                        : tr("Minimal — ketuk untuk buka", "Minimized — tap to open",
                             "Minimizada — toca para abrir"),
                12f, Ui.SUB, false);
        state.setSingleLine(true);
        state.setEllipsize(TextUtils.TruncateAt.END);
        state.setPadding(0, dp(2), 0, 0);
        texts.addView(state);
        LinearLayout.LayoutParams txlp = new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        txlp.setMargins(dp(11), 0, dp(6), 0);
        row.addView(texts, txlp);

        TextView chip = Ui.textW(ctx,
                w.visible ? tr("Terbuka", "Open", "Abierta")
                          : tr("Minimal", "Minimized", "Minimizada"),
                10.5f, w.visible ? Ui.ON_YELLOW : Ui.SUB, 800);
        chip.setBackground(Ui.rounded(w.visible ? Ui.YELLOW : Ui.TINT_GREY, 999, ctx));
        chip.setPadding(dp(9), dp(3), dp(9), dp(3));
        row.addView(chip);

        TextView x = Ui.textW(ctx, "✕", 15f, Ui.FAINT, 700);
        x.setGravity(Gravity.CENTER);
        x.setContentDescription(tr("Tutup", "Close", "Cerrar") + " " + w.label);
        x.setClickable(true);
        x.setOnClickListener(v -> {
            if (webProvider != null) {
                try { webProvider.closeWeb(w.id); } catch (Throwable ignored) { }
            }
            refreshInternal();
        });
        row.addView(x, new LinearLayout.LayoutParams(dp(44), dp(48)));

        row.setOnClickListener(v -> {
            collapseDock(false);
            if (webProvider != null) {
                try { webProvider.toggleWeb(w.id); } catch (Throwable ignored) { }
            }
            refreshInternal();
        });
        LinearLayout.LayoutParams rlp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(62));
        rlp.setMargins(0, dp(1), 0, dp(1));
        row.setLayoutParams(rlp);
        return row;
    }

    // ---------- Kemunculan WhatsApp dari orb ----------

    /**
     * Pesan WA baru: lencana WA kecil meletup keluar dari orb + kartu preview
     * menempel di orb. Ketuk preview membuka kontak itu (Quick Reply popup).
     * Bila preview dimatikan di pengaturan, hanya letupan lencana + badge.
     */
    public void showChatPreview(final String title, final String body, final String timeText,
                                final Runnable onTap) {
        handler.post(() -> {
            refreshInternal();
            pulseOrb();
            if (orbAttached && orbRoot != null) {
                orbRoot.performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP);
            }
            if (!orbAttached || dockOpen) return;
            hidePreviewAndPop();

            // Lencana WA yang keluar dari orb ke arah tengah layar.
            int popSize = dp(Math.max(28, Math.min(48, Math.round(orbDp() * 0.6f))));
            FrameLayout pop = new FrameLayout(ctx);
            pop.setBackground(BubbleDrawables.bubbleCircle(ctx, 0xFF25D366, 0xFFFFFFFF, 2f, gameSafe()));
            pop.setElevation(dp(10));
            ImageView wa = new ImageView(ctx);
            wa.setImageResource(R.drawable.ic_bubble_whatsapp);
            int waIconPx = Math.round(popSize * 0.61f);
            FrameLayout.LayoutParams wilp = new FrameLayout.LayoutParams(waIconPx, waIconPx);
            wilp.gravity = Gravity.CENTER;
            pop.addView(wa, wilp);
            int popX = orbRight ? orbLp.x - popSize - dp(6) : orbLp.x + orbWindowSize() + dp(6);
            int popY = orbY + dp(2);
            WindowManager.LayoutParams plp = new WindowManager.LayoutParams(
                    popSize, popSize,
                    WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
                    WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE
                            | WindowManager.LayoutParams.FLAG_HARDWARE_ACCELERATED,
                    PixelFormat.TRANSLUCENT);
            plp.gravity = Gravity.TOP | Gravity.START;
            plp.x = Math.max(dp(4), Math.min(screenW - popSize - dp(4), popX));
            plp.y = popY;
            try {
                wm.addView(pop, plp);
                waPop = pop;
                if (!calmMotion()) {
                    pop.setPivotX(orbRight ? popSize : 0f);
                    pop.setPivotY(popSize / 2f);
                    pop.setScaleX(0.3f);
                    pop.setScaleY(0.3f);
                    pop.setAlpha(0f);
                    pop.setTranslationX(orbRight ? dp(26) : -dp(26));
                    pop.animate().scaleX(1f).scaleY(1f).alpha(1f).translationX(0f)
                            .setDuration(320).setInterpolator(new OvershootInterpolator(1.6f)).start();
                }
                pop.setClickable(true);
                pop.setOnClickListener(v -> {
                    hidePreviewAndPop();
                    if (onTap != null) onTap.run();
                });
            } catch (Throwable ignored) { }

            if (!settings.preview()) {
                handler.postDelayed(hidePreviewRunnable, 1100L);
                return;
            }

            int w = settings.previewW();
            if (w <= 0) w = dp(250);
            w = Math.max(dp(180), Math.min(Math.min(screenW - dp(96), dp(320)), w));
            LinearLayout card = new LinearLayout(ctx);
            card.setOrientation(LinearLayout.VERTICAL);
            card.setBackground(BubbleDrawables.previewCapsule(ctx, gameSafe()));
            card.setPadding(dp(14), dp(10), dp(14), dp(10));
            card.setElevation(gameSafe() ? dp(2) : dp(10));

            LinearLayout top = new LinearLayout(ctx);
            top.setOrientation(LinearLayout.HORIZONTAL);
            top.setGravity(Gravity.CENTER_VERTICAL);
            ImageView waSmall = new ImageView(ctx);
            waSmall.setImageResource(R.drawable.ic_bubble_whatsapp);
            top.addView(waSmall, new LinearLayout.LayoutParams(dp(16), dp(16)));
            TextView name = Ui.textW(ctx, title == null ? "WhatsApp" : title, 13f, Color.WHITE, 700);
            name.setSingleLine(true);
            name.setEllipsize(TextUtils.TruncateAt.END);
            LinearLayout.LayoutParams nlp = new LinearLayout.LayoutParams(
                    0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
            nlp.setMargins(dp(7), 0, dp(6), 0);
            top.addView(name, nlp);
            if (timeText != null) {
                top.addView(Ui.text(ctx, timeText, 10.5f, Ui.DARK_SUB, false));
            }
            card.addView(top);

            TextView msgTv = Ui.text(ctx, body == null ? "" : body, 12.5f, Ui.DARK_SUB, false);
            msgTv.setMaxLines(2);
            msgTv.setEllipsize(TextUtils.TruncateAt.END);
            msgTv.setPadding(0, dp(3), 0, 0);
            card.addView(msgTv);

            int cardX = orbRight ? orbLp.x - w - dp(10) : orbLp.x + orbWindowSize() + dp(10);
            cardX = Math.max(dp(8), Math.min(screenW - w - dp(8), cardX));
            int cardY = Math.max(dp(24), Math.min(screenH - dp(140), orbY + orbWindowSize() - dp(22)));
            WindowManager.LayoutParams clp = new WindowManager.LayoutParams(
                    w, ViewGroup.LayoutParams.WRAP_CONTENT,
                    WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
                    WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE
                            | WindowManager.LayoutParams.FLAG_HARDWARE_ACCELERATED,
                    PixelFormat.TRANSLUCENT);
            clp.gravity = Gravity.TOP | Gravity.START;
            clp.x = cardX;
            clp.y = cardY;
            card.setOnTouchListener(new View.OnTouchListener() {
                private float downX;
                private long downAt;

                @Override public boolean onTouch(View v, MotionEvent e) {
                    switch (e.getActionMasked()) {
                        case MotionEvent.ACTION_DOWN:
                            downX = e.getRawX();
                            downAt = System.currentTimeMillis();
                            return true;
                        case MotionEvent.ACTION_UP:
                            float moved = Math.abs(e.getRawX() - downX);
                            if (moved > dp(56)) {
                                hidePreviewAndPop();
                            } else if (System.currentTimeMillis() - downAt < 400 && moved < dp(12)) {
                                hidePreviewAndPop();
                                if (onTap != null) onTap.run();
                            }
                            return true;
                        default:
                            return false;
                    }
                }
            });
            try {
                wm.addView(card, clp);
                previewCard = card;
                if (!calmMotion()) {
                    card.setPivotX(orbRight ? w : 0f);
                    card.setPivotY(0f);
                    card.setScaleX(0.8f);
                    card.setScaleY(0.8f);
                    card.setAlpha(0f);
                    card.setTranslationX(orbRight ? dp(30) : -dp(30));
                    card.animate().scaleX(1f).scaleY(1f).alpha(1f).translationX(0f)
                            .setStartDelay(70)
                            .setDuration(320).setInterpolator(new OvershootInterpolator(1.1f)).start();
                }
            } catch (Throwable ignored) { }
            handler.postDelayed(hidePreviewRunnable, gameSafe() ? 2500L : 3500L);
        });
    }

    public void hidePreview() {
        handler.post(this::hidePreviewAndPop);
    }

    private void hidePreviewAndPop() {
        handler.removeCallbacks(hidePreviewRunnable);
        if (previewCard != null) {
            final View c = previewCard;
            previewCard = null;
            if (!calmMotion()) {
                c.animate().alpha(0f).scaleX(0.9f).scaleY(0.9f).setDuration(150)
                        .withEndAction(() -> {
                            try { wm.removeView(c); } catch (Throwable ignored) { }
                        }).start();
            } else {
                try { wm.removeView(c); } catch (Throwable ignored) { }
            }
        }
        if (waPop != null) {
            final View p = waPop;
            waPop = null;
            if (!calmMotion()) {
                p.animate().alpha(0f).scaleX(0.4f).scaleY(0.4f)
                        .translationX(orbRight ? dp(22) : -dp(22)).setDuration(200)
                        .withEndAction(() -> {
                            try { wm.removeView(p); } catch (Throwable ignored) { }
                        }).start();
            } else {
                try { wm.removeView(p); } catch (Throwable ignored) { }
            }
        }
    }
}
