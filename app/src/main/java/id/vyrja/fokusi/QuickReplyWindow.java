package id.vyrja.fokusi;

import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;
import android.graphics.Color;
import android.graphics.PixelFormat;
import android.graphics.drawable.GradientDrawable;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.text.InputType;
import android.text.TextUtils;
import android.util.DisplayMetrics;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.MotionEvent;
import android.view.ScaleGestureDetector;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowInsets;
import android.view.WindowManager;
import android.view.inputmethod.InputMethodManager;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.List;
import java.util.Locale;

/**
 * Jendela Quick Reply / Universal Chat bergaya Ramzy (Light/Dark + 12 tema).
 * Fitur: seret header, pinch-resize, inset IME API 30+, RemoteInput resmi,
 * tekan lama avatar untuk buka WhatsApp asli, dan mode Game-Safe ultra ringan.
 */
public final class QuickReplyWindow {
    public interface Listener {
        void onMinimize(String convId);
        void onClose(String convId);
    }

    private final Context ctx;
    private final WindowManager wm;
    private final ChatBubbleSettings settings;
    private final Prefs prefs;
    private final ChatConversation conv;
    private final Listener listener;
    private final Handler handler = new Handler(Looper.getMainLooper());
    private final SimpleDateFormat timeFmt = new SimpleDateFormat("HH:mm", Locale.getDefault());

    private LinearLayout root;
    private LinearLayout msgList;
    private ScrollView scroll;
    private EditText input;
    private LinearLayout inputBar;
    private TextView noReplyText;
    private ImageView avatarIv;
    private TextView avatarInitials;
    private WindowManager.LayoutParams lp;
    private ScaleGestureDetector scaleDetector;
    private boolean attached = false;
    private int screenW, screenH;
    private int savedYBeforeIme = Integer.MIN_VALUE;

    public QuickReplyWindow(Context ctx, WindowManager wm, ChatBubbleSettings settings,
                            ChatConversation conv, int cascadeIndex, Listener listener) {
        this.ctx = ctx;
        this.wm = wm;
        this.settings = settings;
        this.prefs = new Prefs(ctx);
        this.conv = conv;
        this.listener = listener;
        Ui.syncThemeFromPrefs(ctx, prefs);
        updateScreen();
        build(cascadeIndex);
    }

    private String tr(String id, String en, String es) {
        return Ui.tr3(prefs, id, en, es);
    }

    private int dp(float v) {
        return Ui.dp(ctx, v);
    }

    private boolean isGameSafe() {
        return settings.gameSafe() && FocusService.isGameFocused();
    }

    private void updateScreen() {
        DisplayMetrics dm = ctx.getResources().getDisplayMetrics();
        screenW = Math.max(320, dm.widthPixels);
        screenH = Math.max(480, dm.heightPixels);
    }

    public String convId() {
        return conv.id;
    }

    public int topY() {
        return lp != null ? lp.y : dp(80);
    }

    private void build(int cascadeIndex) {
        final boolean gs = isGameSafe();
        int w = settings.winW();
        int h = settings.winH();
        if (w <= 0) w = Math.round(screenW * 0.80f);
        if (h <= 0) h = Math.round(screenH * 0.55f);
        w = Math.max(dp(240), Math.min(screenW - dp(8), w));
        h = Math.max(dp(280), Math.min(Math.round(screenH * 0.92f), h));

        int x = settings.winX();
        int y = settings.winY();
        if (x == Integer.MIN_VALUE) x = (screenW - w) / 2;
        if (y == Integer.MIN_VALUE) y = Math.round((screenH - h) * 0.35f);
        int offset = cascadeIndex * dp(26);
        x = Math.max(dp(4), Math.min(screenW - w - dp(4), x + offset));
        y = Math.max(dp(24), Math.min(screenH - h - dp(24), y + offset));

        lp = new WindowManager.LayoutParams(
                w, h,
                WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
                WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL
                        | WindowManager.LayoutParams.FLAG_WATCH_OUTSIDE_TOUCH
                        | WindowManager.LayoutParams.FLAG_HARDWARE_ACCELERATED,
                PixelFormat.TRANSLUCENT);
        lp.gravity = Gravity.TOP | Gravity.START;
        lp.x = x;
        lp.y = y;
        lp.softInputMode = WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE;
        if (settings.hideContent()) {
            lp.flags |= WindowManager.LayoutParams.FLAG_SECURE;
        }

        root = new LinearLayout(ctx) {
            @Override public boolean dispatchKeyEvent(KeyEvent event) {
                if (event.getKeyCode() == KeyEvent.KEYCODE_BACK
                        && event.getAction() == KeyEvent.ACTION_UP) {
                    saveBounds();
                    if (listener != null) listener.onMinimize(conv.id);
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
                if (ev.getPointerCount() >= 2) {
                    scaleDetector.onTouchEvent(ev);
                    return true;
                }
                return super.onTouchEvent(ev);
            }
        };
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackground(BubbleDrawables.quickReplyFrame(ctx, gs));
        root.setElevation(gs ? dp(4) : dp(14));
        root.setClipToOutline(true);

        scaleDetector = new ScaleGestureDetector(ctx, new ScaleGestureDetector.SimpleOnScaleGestureListener() {
            @Override public boolean onScale(ScaleGestureDetector d) {
                float f = d.getScaleFactor();
                if (Math.abs(f - 1f) < 0.004f) return false;
                int oldW = lp.width, oldH = lp.height;
                int nw = Math.max(dp(240), Math.min(screenW - dp(8), Math.round(oldW * f)));
                int nh = Math.max(dp(280), Math.min(Math.round(screenH * 0.92f), Math.round(oldH * f)));
                lp.width = nw;
                lp.height = nh;
                lp.x = Math.max(dp(4), Math.min(screenW - nw - dp(4), lp.x + (oldW - nw) / 2));
                lp.y = Math.max(dp(24), Math.min(screenH - nh - dp(24), lp.y + (oldH - nh) / 2));
                safeUpdateLayout();
                return true;
            }
            @Override public void onScaleEnd(ScaleGestureDetector detector) {
                saveBounds();
            }
        });

        // Handle atas
        View handle = new View(ctx);
        handle.setBackground(Ui.rounded(Ui.HAIRLINE, 999, ctx));
        LinearLayout.LayoutParams hlp = new LinearLayout.LayoutParams(dp(40), dp(4));
        hlp.gravity = Gravity.CENTER_HORIZONTAL;
        hlp.setMargins(0, dp(8), 0, dp(4));
        root.addView(handle, hlp);

        // Header (area seret)
        LinearLayout header = new LinearLayout(ctx);
        header.setOrientation(LinearLayout.HORIZONTAL);
        header.setGravity(Gravity.CENTER_VERTICAL);
        header.setPadding(dp(12), dp(4), dp(8), dp(8));

        // Avatar 44dp (tekan lama -> buka WA asli)
        FrameLayout avBox = new FrameLayout(ctx);
        avBox.setLayoutParams(new LinearLayout.LayoutParams(dp(44), dp(44)));
        avBox.setBackground(BubbleDrawables.bubbleCircle(ctx, Ui.YELLOW, Ui.BORDER, 1f, gs));
        avBox.setClipToOutline(true);
        avatarInitials = Ui.textW(ctx, conv.initials(), 14f, Ui.ON_YELLOW, 800);
        avatarInitials.setGravity(Gravity.CENTER);
        avBox.addView(avatarInitials, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        avatarIv = new ImageView(ctx);
        avatarIv.setScaleType(ImageView.ScaleType.CENTER_CROP);
        avBox.addView(avatarIv, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        avBox.setOnLongClickListener(v -> {
            openNativeWhatsApp();
            return true;
        });
        refreshAvatar();
        header.addView(avBox);

        LinearLayout titleCol = new LinearLayout(ctx);
        titleCol.setOrientation(LinearLayout.VERTICAL);
        titleCol.setPadding(dp(10), 0, dp(8), 0);
        TextView titleTv = Ui.textW(ctx, conv.title != null ? conv.title : "WhatsApp", 16f, Ui.INK, 700);
        titleTv.setSingleLine(true);
        titleTv.setEllipsize(TextUtils.TruncateAt.END);
        titleCol.addView(titleTv);
        TextView subTv = Ui.text(ctx,
                conv.isGroup ? tr("Grup · WhatsApp", "Group · WhatsApp", "Grupo · WhatsApp") : "WhatsApp",
                11.5f, Ui.SUB, false);
        titleCol.addView(subTv);
        header.addView(titleCol, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        TextView minBtn = circleHeaderBtn("–", tr("Kecilkan", "Minimize", "Minimizar"), v -> {
            saveBounds();
            if (listener != null) listener.onMinimize(conv.id);
        });
        header.addView(minBtn);

        View btnGap = new View(ctx);
        btnGap.setLayoutParams(new LinearLayout.LayoutParams(dp(6), 1));
        header.addView(btnGap);

        TextView closeBtn = circleHeaderBtn("×", tr("Tutup", "Close", "Cerrar"), v -> {
            saveBounds();
            if (listener != null) listener.onClose(conv.id);
        });
        header.addView(closeBtn);

        header.setOnTouchListener(new View.OnTouchListener() {
            private float downX, downY;
            private int sx, sy;
            @Override public boolean onTouch(View v, MotionEvent e) {
                switch (e.getActionMasked()) {
                    case MotionEvent.ACTION_DOWN:
                        downX = e.getRawX();
                        downY = e.getRawY();
                        sx = lp.x;
                        sy = lp.y;
                        return true;
                    case MotionEvent.ACTION_MOVE:
                        lp.x = Math.max(dp(4), Math.min(screenW - lp.width - dp(4),
                                Math.round(sx + (e.getRawX() - downX))));
                        lp.y = Math.max(dp(24), Math.min(screenH - lp.height - dp(24),
                                Math.round(sy + (e.getRawY() - downY))));
                        safeUpdateLayout();
                        return true;
                    case MotionEvent.ACTION_UP:
                    case MotionEvent.ACTION_CANCEL:
                        saveBounds();
                        return true;
                    default:
                        return false;
                }
            }
        });
        root.addView(header);

        // Garis tipis
        View div = new View(ctx);
        div.setBackgroundColor(Ui.HAIRLINE);
        root.addView(div, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 1));

        // Daftar pesan
        scroll = new ScrollView(ctx);
        scroll.setFillViewport(true);
        msgList = new LinearLayout(ctx);
        msgList.setOrientation(LinearLayout.VERTICAL);
        msgList.setPadding(dp(12), dp(10), dp(12), dp(10));
        scroll.addView(msgList, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        root.addView(scroll, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));

        // Bar input bawah
        inputBar = new LinearLayout(ctx);
        inputBar.setOrientation(LinearLayout.HORIZONTAL);
        inputBar.setGravity(Gravity.CENTER_VERTICAL);
        inputBar.setPadding(dp(12), dp(8), dp(12), dp(12));
        inputBar.setBackgroundColor(Ui.DARK ? Ui.DARK_PILL : Ui.TINT_GREY);

        input = new EditText(ctx);
        input.setHint(tr("Ketik pesan", "Type a message", "Escribe un mensaje"));
        input.setHintTextColor(Ui.FAINT);
        input.setTextColor(Ui.INK);
        input.setTextSize(14.5f);
        input.setMaxLines(4);
        input.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_CAP_SENTENCES
                | InputType.TYPE_TEXT_FLAG_MULTI_LINE);
        GradientDrawable inpBg = new GradientDrawable();
        inpBg.setCornerRadius(dp(22));
        inpBg.setColor(Ui.CARD);
        inpBg.setStroke(dp(1), Ui.HAIRLINE);
        input.setBackground(inpBg);
        input.setPadding(dp(14), dp(9), dp(14), dp(9));
        inputBar.addView(input, new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        View ig = new View(ctx);
        ig.setLayoutParams(new LinearLayout.LayoutParams(dp(8), 1));
        inputBar.addView(ig);

        TextView sendBtn = new TextView(ctx);
        sendBtn.setText("➤");
        sendBtn.setTextColor(Color.WHITE);
        sendBtn.setTextSize(16f);
        sendBtn.setGravity(Gravity.CENTER);
        sendBtn.setContentDescription(tr("Kirim", "Send", "Enviar"));
        sendBtn.setBackground(BubbleDrawables.bubbleCircle(ctx, 0xFF25D366, 0xFF1EA952, 1f, gs));
        sendBtn.setLayoutParams(new LinearLayout.LayoutParams(dp(44), dp(44)));
        sendBtn.setOnClickListener(v -> sendReply());
        inputBar.addView(sendBtn);

        root.addView(inputBar);

        noReplyText = Ui.text(ctx,
                tr("Balas cepat belum tersedia untuk chat ini. Tahan foto untuk buka WhatsApp asli.",
                        "Quick reply unavailable for this chat. Hold avatar to open WhatsApp.",
                        "Respuesta rápida no disponible. Mantén el avatar para abrir WhatsApp."),
                12f, Ui.SUB, false);
        noReplyText.setGravity(Gravity.CENTER);
        noReplyText.setPadding(dp(14), dp(10), dp(14), dp(12));
        noReplyText.setBackgroundColor(Ui.DARK ? Ui.DARK_PILL : Ui.TINT_GREY);
        root.addView(noReplyText);

        // Penyesuaian IME untuk API 30+
        if (Build.VERSION.SDK_INT >= 30) {
            root.setOnApplyWindowInsetsListener((v, insets) -> {
                int imeBottom = insets.getInsets(WindowInsets.Type.ime()).bottom;
                if (imeBottom > 0) {
                    if (savedYBeforeIme == Integer.MIN_VALUE) savedYBeforeIme = lp.y;
                    int maxBottom = screenH - imeBottom - dp(10);
                    if (lp.y + lp.height > maxBottom) {
                        lp.y = Math.max(dp(24), maxBottom - lp.height);
                        safeUpdateLayout();
                    }
                } else if (savedYBeforeIme != Integer.MIN_VALUE) {
                    lp.y = savedYBeforeIme;
                    savedYBeforeIme = Integer.MIN_VALUE;
                    safeUpdateLayout();
                }
                return insets;
            });
        }

        refresh();
    }

    private TextView circleHeaderBtn(String glyph, String desc, View.OnClickListener onClick) {
        TextView tv = Ui.textW(ctx, glyph, 16f, Ui.INK, 700);
        tv.setGravity(Gravity.CENTER);
        tv.setContentDescription(desc);
        tv.setBackground(BubbleDrawables.bubbleCircle(
                ctx, Ui.DARK ? Ui.DARK_PILL_ALT : Ui.TINT_GREY, Ui.HAIRLINE, 1f, isGameSafe()));
        tv.setLayoutParams(new LinearLayout.LayoutParams(dp(44), dp(44)));
        tv.setOnClickListener(onClick);
        return tv;
    }

    public boolean show() {
        if (attached) return true;
        try {
            wm.addView(root, lp);
            attached = true;
            if (!isGameSafe()) {
                root.setScaleX(0.86f);
                root.setScaleY(0.86f);
                root.setAlpha(0f);
                root.animate().scaleX(1f).scaleY(1f).alpha(1f).setDuration(240).start();
            }
            if (conv.canReply()) {
                handler.postDelayed(() -> {
                    try {
                        if (attached && input != null) {
                            input.requestFocus();
                            InputMethodManager imm = (InputMethodManager)
                                    ctx.getSystemService(Context.INPUT_METHOD_SERVICE);
                            if (imm != null) imm.showSoftInput(input, InputMethodManager.SHOW_IMPLICIT);
                        }
                    } catch (Throwable ignored) { }
                }, 120);
            }
            return true;
        } catch (Throwable t) {
            Toast.makeText(ctx, tr("Gagal membuka Quick Reply", "Failed to open Quick Reply",
                    "Error al abrir respuesta rápida"), Toast.LENGTH_SHORT).show();
            return false;
        }
    }

    public void dismiss() {
        handler.removeCallbacksAndMessages(null);
        if (!attached) return;
        saveBounds();
        try {
            wm.removeView(root);
        } catch (Throwable ignored) { }
        attached = false;
    }

    public void refreshAvatar() {
        if (avatarIv == null || avatarInitials == null) return;
        if (conv.avatar != null && !conv.avatar.isRecycled()) {
            avatarIv.setImageBitmap(conv.avatar);
            avatarIv.setVisibility(View.VISIBLE);
            avatarInitials.setVisibility(View.GONE);
        } else {
            avatarIv.setVisibility(View.GONE);
            avatarInitials.setVisibility(View.VISIBLE);
            avatarInitials.setText(conv.initials());
        }
    }

    public void refresh() {
        if (msgList == null) return;
        refreshAvatar();
        boolean canReply = conv.canReply();
        if (inputBar != null) inputBar.setVisibility(canReply ? View.VISIBLE : View.GONE);
        if (noReplyText != null) noReplyText.setVisibility(canReply ? View.GONE : View.VISIBLE);

        msgList.removeAllViews();
        boolean hide = settings.hideContent();
        List<ChatMessage> list = conv.snapshotMessages();
        int maxW = Math.max(dp(140), Math.round((lp != null ? lp.width : screenW * 0.7f) * 0.78f));

        if (list.isEmpty()) {
            TextView empty = Ui.text(ctx,
                    hide ? tr("Pesan baru", "New message", "Mensaje nuevo")
                            : (conv.lastText == null || conv.lastText.isEmpty()
                            ? tr("Belum ada pesan masuk.", "No incoming messages yet.", "Sin mensajes aún.")
                            : conv.lastText),
                    13.5f, Ui.SUB, false);
            empty.setPadding(dp(8), dp(12), dp(8), dp(12));
            msgList.addView(empty);
        } else {
            for (int i = 0; i < list.size(); i++) {
                ChatMessage m = list.get(i);
                LinearLayout row = new LinearLayout(ctx);
                row.setGravity(m.fromMe ? Gravity.END : Gravity.START);
                LinearLayout.LayoutParams rlp = new LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
                rlp.setMargins(0, dp(3), 0, dp(3));

                LinearLayout bubble = new LinearLayout(ctx);
                bubble.setOrientation(LinearLayout.VERTICAL);
                bubble.setPadding(dp(12), dp(8), dp(12), dp(7));
                GradientDrawable bg = new GradientDrawable();
                bg.setCornerRadius(dp(16));
                if (m.fromMe) {
                    bg.setColor(Ui.DARK ? 0xFF1F4E34 : 0xFFD2F8D2);
                } else {
                    bg.setColor(Ui.DARK ? Ui.DARK_PILL_ALT : 0xFFE9E9EB);
                }
                bubble.setBackground(bg);

                if (conv.isGroup && !m.fromMe && m.sender != null && !m.sender.isEmpty()) {
                    TextView st = Ui.textW(ctx, m.sender, 11f, Ui.DARK ? Ui.ACCENT_ON_DARK : 0xFF008069, 700);
                    bubble.addView(st);
                }

                String display = (!m.fromMe && hide)
                        ? tr("Pesan baru", "New message", "Mensaje nuevo")
                        : m.text;
                TextView tv = Ui.text(ctx, display, 14.5f,
                        Ui.DARK ? Color.WHITE : 0xFF1A1A1A, false);
                tv.setMaxWidth(maxW);
                bubble.addView(tv);

                TextView timeTv = Ui.text(ctx, timeFmt.format(new Date(m.time)),
                        10f, Ui.DARK ? Ui.DARK_SUB : 0xFF6B7280, false);
                timeTv.setGravity(Gravity.END);
                bubble.addView(timeTv);

                row.addView(bubble, new LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT));
                msgList.addView(row, rlp);
            }
        }
        if (scroll != null) {
            scroll.post(() -> scroll.fullScroll(View.FOCUS_DOWN));
        }
    }

    private void sendReply() {
        if (input == null) return;
        String text = input.getText().toString().trim();
        if (text.isEmpty()) return;
        boolean ok = WhatsAppReply.send(ctx, conv, text);
        if (ok) {
            ChatMessage out = new ChatMessage(text, System.currentTimeMillis(), null, true);
            conv.addMessage(out, false, true);
            input.setText("");
            refresh();
        } else {
            Toast.makeText(ctx, tr(
                    "Balasan belum bisa dikirim. Coba buka WhatsApp asli.",
                    "Couldn't send reply. Try opening WhatsApp directly.",
                    "No se pudo enviar. Abre WhatsApp directamente."), Toast.LENGTH_SHORT).show();
        }
    }

    private void openNativeWhatsApp() {
        try {
            PendingIntent pi = conv.contentIntent;
            if (pi != null) {
                pi.send();
            } else {
                String pkg = conv.packageName != null ? conv.packageName : "com.whatsapp";
                Intent launch = ctx.getPackageManager().getLaunchIntentForPackage(pkg);
                if (launch == null) {
                    Toast.makeText(ctx, tr("Tidak bisa membuka WhatsApp.",
                            "Cannot open WhatsApp.", "No se puede abrir WhatsApp."), Toast.LENGTH_SHORT).show();
                    return;
                }
                launch.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                ctx.startActivity(launch);
            }
            if (listener != null) listener.onMinimize(conv.id);
        } catch (Throwable ignored) {
            Toast.makeText(ctx, tr("Tidak bisa membuka WhatsApp.",
                    "Cannot open WhatsApp.", "No se puede abrir WhatsApp."), Toast.LENGTH_SHORT).show();
        }
    }

    private void saveBounds() {
        if (lp != null) {
            settings.saveWinBounds(lp.width, lp.height, lp.x, lp.y);
        }
    }

    private void safeUpdateLayout() {
        if (attached && root != null && lp != null) {
            try { wm.updateViewLayout(root, lp); } catch (Throwable ignored) { }
        }
    }
}
