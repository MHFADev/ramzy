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
 * Widget beranda Ramzy — SATU gaya untuk semua ukuran (banana krem/hitam/
 * kuning #FFC400, sudut membulat, Plus Jakarta Sans):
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

    private void runWidgetBoost(final Context ctx) {
        final Prefs prefs = new Prefs(ctx);
        if (prefs.get("widget_boosting", false)) return;
        prefs.set("widget_boosting", true);
        updateAll(ctx);
        Toast.makeText(ctx, Ui.tr3(prefs, "Ramzy: membersihkan RAM...",
                "Ramzy: freeing RAM...", "Ramzy: liberando RAM..."), Toast.LENGTH_SHORT).show();
        final PendingResult pending = goAsync();
        new Thread(() -> {
            String msg;
            try {
                boolean cool = prefs.coolMode();
                BoostEngine.Result res = BoostEngine.run(ctx, prefs, null, cool,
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
            new android.os.Handler(android.os.Looper.getMainLooper()).post(() -> {
                Toast.makeText(ctx, toastMsg, Toast.LENGTH_LONG).show();
                updateAll(ctx);
                pending.finish();
            });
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
        Ram r = Ram.read(ctx);
        RemoteViews v = new RemoteViews(ctx.getPackageName(),
                compact ? R.layout.widget_ramzy_compact : R.layout.widget_ramzy);

        v.setTextViewText(R.id.widget_percent, r.percent + "%");
        v.setProgressBar(R.id.widget_bar, 100, r.percent, false);

        boolean boosting = prefs.get("widget_boosting", false);
        v.setTextViewText(R.id.widget_boost, boosting
                ? Ui.tr3(prefs, "Membersihkan...", "Boosting...", "Optimizando...")
                : "Boost");
        v.setBoolean(R.id.widget_boost, "setEnabled", !boosting);

        if (!compact) {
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
