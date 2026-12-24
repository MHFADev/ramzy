package id.vyrja.fokusi;

import android.app.PendingIntent;
import android.appwidget.AppWidgetManager;
import android.appwidget.AppWidgetProvider;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.widget.RemoteViews;
import android.widget.Toast;

/**
 * Widget beranda Ramzy — SATU layout/gaya untuk semua ukuran (sudut
 * membulat, Plus Jakarta Sans), WARNA mengikuti tema aplikasi (keputusan
 * Hilmi 2026-12-21): aksen 12 palet, terang/gelap, dan glass dibaca dari
 * token Ui saat update; latar + pil Boost digambar sebagai bitmap karena
 * RemoteViews tidak bisa menerima Drawable custom. Glass di widget adalah
 * aproksimasi (fill hampir opak + sheen + rim), bukan refraksi asli:
 * - 4x2 (kelas ini): RAM% besar, terpakai/total, bar progres, status Focus,
 *   tombol Boost nyata. Ketuk badan widget membuka Ramzy.
 * - 2x2 (RamzyWidgetCompactProvider): gaya sama, RAM% + Boost saja.
 *
 * Hemat baterai: updatePeriodMillis 30 menit (di XML) + update saat Boost,
 * Focus berubah, dan Ramzy dibuka. Tidak ada polling agresif.
 * Boost widget memakai BoostEngine yang sama dengan Dashboard: whitelist,
 * keyboard, launcher, Shizuku, dan aplikasi foreground tidak pernah disentuh,
 * angka bebas yang ditampilkan hasil ukur availMem, bukan karangan.
 */
public class RamzyWidgetProvider extends AppWidgetProvider {
    public static final String ACTION_WIDGET_BOOST = "id.vyrja.fokusi.WIDGET_BOOST";

    protected int layoutRes() { return R.layout.widget_ramzy; }
    protected boolean compact() { return false; }

    @Override public void onUpdate(Context ctx, AppWidgetManager mgr, int[] ids) {
        for (int id : ids) mgr.updateAppWidget(id, buildViews(ctx, compact()));
    }

    @Override public void onReceive(Context ctx, Intent intent) {
        super.onReceive(ctx, intent);
        if (intent != null && ACTION_WIDGET_BOOST.equals(intent.getAction())) {
            runWidgetBoost(ctx);
        }
    }

    /** Flag boosting kedaluwarsa 2 menit: proses mati di tengah boost
     *  tidak mengunci widget selamanya (v4.19.3). */
    static boolean widgetBoosting(Prefs prefs) {
        if (!prefs.get("widget_boosting", false)) return false;
        long at = prefs.getLong("widget_boosting_at", 0L);
        if (System.currentTimeMillis() - at > 120_000L) {
            prefs.set("widget_boosting", false);
            return false;
        }
        return true;
    }

    private void runWidgetBoost(final Context ctx) {
        final Prefs prefs = new Prefs(ctx);
        if (widgetBoosting(prefs)) return;
        prefs.set("widget_boosting", true);
        prefs.setLong("widget_boosting_at", System.currentTimeMillis());
        updateAll(ctx);
        Toast.makeText(ctx, Ui.tr3(prefs, "Ramzy: membersihkan RAM...",
                "Ramzy: freeing RAM...", "Ramzy: liberando RAM..."), Toast.LENGTH_SHORT).show();
        final PendingResult pending = goAsync();
        new Thread(() -> {
            String msg;
            try {
                boolean cool = prefs.coolMode();
                // Widget = manual atas ketuk: deep, fg terdeteksi dilindungi.
                BoostEngine.Result res = BoostEngine.runManual(ctx, prefs, null, cool,
                        prefs.boostThresholdKb(), true);
                long freedMb = res.freedBytes > 0 ? res.freedBytes / (1024L * 1024L) : 0L;
                prefs.setStr("widget_freed_mb", String.valueOf(freedMb));
                prefs.setStr("widget_freed_at", String.valueOf(System.currentTimeMillis()));
                msg = "Ramzy Boost: " + BoostEngine.resultText(prefs, res);
                prefs.setLastLog(msg);
            } catch (Throwable t) {
                msg = Ui.tr3(prefs, "Ramzy Boost gagal, coba lagi dari aplikasi.",
                        "Ramzy Boost failed, try again in the app.",
                        "Ramzy Boost fallo, intentalo en la app.");
            } finally {
                prefs.set("widget_boosting", false);
            }
            final String toastMsg = msg;
            try {
                new android.os.Handler(android.os.Looper.getMainLooper()).post(() -> {
                    try {
                        Toast.makeText(ctx, toastMsg, Toast.LENGTH_LONG).show();
                        updateAll(ctx);
                    } catch (Throwable ignored) { }
                });
            } catch (Throwable ignored) {
            } finally {
                // finish() di finally (v4.19.4): toast/post gagal pun
                // PendingResult tetap ditutup, proses tidak digantung.
                try { pending.finish(); } catch (Throwable ignored) { }
            }
        }, "ramzy-widget-boost").start();
    }

    /** Segarkan semua widget Ramzy (kedua ukuran) sekarang juga. */
    public static void updateAll(Context ctx) {
        try {
            AppWidgetManager mgr = AppWidgetManager.getInstance(ctx);
            if (mgr == null) return;
            int[] wide = mgr.getAppWidgetIds(new ComponentName(ctx, RamzyWidgetProvider.class));
            for (int id : wide) mgr.updateAppWidget(id, buildViews(ctx, false));
            int[] small = mgr.getAppWidgetIds(new ComponentName(ctx, RamzyWidgetCompactProvider.class));
            for (int id : small) mgr.updateAppWidget(id, buildViews(ctx, true));
        } catch (Throwable ignored) { }
    }

    static RemoteViews buildViews(Context ctx, boolean compact) {
        Prefs prefs = new Prefs(ctx);
        // Warna widget = tema aplikasi saat ini (palet, terang/gelap, glass).
        Ui.syncThemeFromPrefs(ctx, prefs);
        Ram r = Ram.read(ctx);
        RemoteViews v = new RemoteViews(ctx.getPackageName(),
                compact ? R.layout.widget_ramzy_compact : R.layout.widget_ramzy);

        v.setImageViewBitmap(R.id.widget_bg_img, bgBitmap());
        v.setImageViewBitmap(R.id.widget_boost_bg_img, pillBitmap(Ui.YELLOW));
        v.setTextColor(R.id.widget_title, Ui.INK);
        v.setTextColor(R.id.widget_percent, Ui.YELLOW);
        v.setTextColor(R.id.widget_boost_text, Ui.ON_YELLOW);
        if (android.os.Build.VERSION.SDK_INT >= 31) {
            v.setColorStateList(R.id.widget_bar, "setProgressTintList",
                    android.content.res.ColorStateList.valueOf(Ui.YELLOW));
            v.setColorStateList(R.id.widget_bar, "setProgressBackgroundTintList",
                    android.content.res.ColorStateList.valueOf(Ui.HAIRLINE));
        }

        v.setTextViewText(R.id.widget_percent, r.percent + "%");
        v.setProgressBar(R.id.widget_bar, 100, r.percent, false);

        boolean boosting = widgetBoosting(prefs);
        v.setTextViewText(R.id.widget_boost_text, boosting
                ? Ui.tr3(prefs, "Membersihkan...", "Boosting...", "Optimizando...")
                : "Boost");
        v.setBoolean(R.id.widget_boost, "setEnabled", !boosting);

        if (!compact) {
            v.setTextColor(R.id.widget_detail, Ui.SUB);
            v.setTextColor(R.id.widget_status, Ui.SUB);
            v.setTextViewText(R.id.widget_detail,
                    Ram.gb(r.usedBytes) + " / " + Ram.gb(r.totalBytes) + " "
                            + Ui.tr3(prefs, "terpakai", "used", "usada")
                            + " • " + Ram.gb(r.availBytes) + " "
                            + Ui.tr3(prefs, "bebas", "free", "libre"));
            v.setTextViewText(R.id.widget_status, focusStatus(ctx, prefs));
        }

        Intent open = new Intent(ctx, MainActivity.class)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP);
        PendingIntent openPi = PendingIntent.getActivity(ctx, compact ? 72 : 71, open,
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
        v.setOnClickPendingIntent(R.id.widget_root, openPi);

        Intent boost = new Intent(ctx, RamzyWidgetProvider.class).setAction(ACTION_WIDGET_BOOST);
        PendingIntent boostPi = PendingIntent.getBroadcast(ctx, 73, boost,
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
        v.setOnClickPendingIntent(R.id.widget_boost, boostPi);
        return v;
    }

    /**
     * Latar widget dari token tema: solid CARD + stroke HAIRLINE; glass =
     * aproksimasi fill hampir opak (alpha 242) + sheen atas + rim terang +
     * glow aksen sudut, tetap terbaca di wallpaper apa pun.
     */
    // Cache bitmap latar/pil per tema (v4.19.2): digambar ulang hanya bila
    // palet/terang-gelap/glass berubah, bukan tiap updateAll/boost.
    private static android.graphics.Bitmap cachedBg;
    private static android.graphics.Bitmap cachedPill;
    private static String cachedBgKey;
    private static String cachedPillKey;

    private static String themeKey() {
        return Ui.CARD + "|" + Ui.HAIRLINE + "|" + Ui.YELLOW + "|"
                + Ui.DARK + "|" + Ui.GLASS_STYLE;
    }

    private static synchronized android.graphics.Bitmap bgBitmap() {
        String key = themeKey();
        if (cachedBg != null && key.equals(cachedBgKey)) return cachedBg;
        android.graphics.Bitmap bmp = drawBgBitmap();
        cachedBg = bmp;
        cachedBgKey = key;
        return bmp;
    }

    private static android.graphics.Bitmap drawBgBitmap() {
        int w = 720, h = 420;
        android.graphics.Bitmap bmp = android.graphics.Bitmap.createBitmap(
                w, h, android.graphics.Bitmap.Config.ARGB_8888);
        android.graphics.Canvas cv = new android.graphics.Canvas(bmp);
        android.graphics.Paint p = new android.graphics.Paint(
                android.graphics.Paint.ANTI_ALIAS_FLAG);
        float radius = 64f;
        android.graphics.RectF rect = new android.graphics.RectF(2, 2, w - 2, h - 2);
        if (Ui.GLASS_STYLE) {
            int top = Ui.withAlpha(Ui.blendColors(Ui.CARD, android.graphics.Color.WHITE,
                    Ui.DARK ? 0.14f : 0.35f), 244);
            int bot = Ui.withAlpha(Ui.blendColors(Ui.CARD, android.graphics.Color.BLACK,
                    Ui.DARK ? 0.10f : 0.02f), 238);
            p.setShader(new android.graphics.LinearGradient(0, 0, w * 0.35f, h,
                    top, bot, android.graphics.Shader.TileMode.CLAMP));
            cv.drawRoundRect(rect, radius, radius, p);
            p.setShader(new android.graphics.RadialGradient(w * 0.85f, h * 0.1f,
                    w * 0.55f, Ui.withAlpha(Ui.YELLOW, Ui.DARK ? 52 : 70),
                    Ui.withAlpha(Ui.YELLOW, 0), android.graphics.Shader.TileMode.CLAMP));
            cv.drawRoundRect(rect, radius, radius, p);
            p.setShader(null);
            p.setStyle(android.graphics.Paint.Style.STROKE);
            p.setStrokeWidth(3f);
            p.setColor(android.graphics.Color.argb(Ui.DARK ? 110 : 200, 255, 255, 255));
            cv.drawRoundRect(new android.graphics.RectF(3.5f, 3.5f, w - 3.5f, h - 3.5f),
                    radius - 2, radius - 2, p);
        } else {
            p.setColor(Ui.CARD);
            cv.drawRoundRect(rect, radius, radius, p);
            p.setStyle(android.graphics.Paint.Style.STROKE);
            p.setStrokeWidth(3f);
            p.setColor(Ui.HAIRLINE);
            cv.drawRoundRect(new android.graphics.RectF(3.5f, 3.5f, w - 3.5f, h - 3.5f),
                    radius - 2, radius - 2, p);
        }
        return bmp;
    }

    /** Pil tombol Boost warna aksen tema (glass: sheen tipis di atasnya). */
    private static synchronized android.graphics.Bitmap pillBitmap(int accent) {
        String key = accent + "|" + Ui.GLASS_STYLE;
        if (cachedPill != null && key.equals(cachedPillKey)) return cachedPill;
        android.graphics.Bitmap bmp = drawPillBitmap(accent);
        cachedPill = bmp;
        cachedPillKey = key;
        return bmp;
    }

    private static android.graphics.Bitmap drawPillBitmap(int accent) {
        int w = 480, h = 132;
        android.graphics.Bitmap bmp = android.graphics.Bitmap.createBitmap(
                w, h, android.graphics.Bitmap.Config.ARGB_8888);
        android.graphics.Canvas cv = new android.graphics.Canvas(bmp);
        android.graphics.Paint p = new android.graphics.Paint(
                android.graphics.Paint.ANTI_ALIAS_FLAG);
        android.graphics.RectF rect = new android.graphics.RectF(2, 2, w - 2, h - 2);
        if (Ui.GLASS_STYLE) {
            int top = Ui.blendColors(accent, android.graphics.Color.WHITE, 0.22f);
            p.setShader(new android.graphics.LinearGradient(0, 0, 0, h,
                    top, accent, android.graphics.Shader.TileMode.CLAMP));
        } else {
            p.setColor(accent);
        }
        cv.drawRoundRect(rect, h / 2f, h / 2f, p);
        return bmp;
    }

    private static String focusStatus(Context ctx, Prefs prefs) {
        String base;
        String active = prefs.activeFocus();
        if (active != null && !active.isEmpty()) {
            base = Ui.tr3(prefs, "Focus aktif: ", "Focus on: ", "Enfoque activo: ")
                    + Apps.labelOf(ctx, active);
        } else if (prefs.focusServiceOn()) {
            base = Ui.tr3(prefs, "Focus siaga", "Focus standby", "Enfoque en espera");
        } else {
            base = Ui.tr3(prefs, "Focus nonaktif", "Focus off", "Enfoque apagado");
        }
        try {
            long freedMb = Long.parseLong(prefs.getStr("widget_freed_mb", "0"));
            long at = Long.parseLong(prefs.getStr("widget_freed_at", "0"));
            if (freedMb > 0 && System.currentTimeMillis() - at < 24L * 60 * 60 * 1000) {
                base += " • +" + freedMb + " MB "
                        + Ui.tr3(prefs, "bebas terukur", "free measured", "libres medidos");
            }
        } catch (Exception ignored) { }
        return base;
    }
}
