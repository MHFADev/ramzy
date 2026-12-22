package id.vyrja.fokusi;

import android.app.usage.UsageStats;
import android.app.usage.UsageStatsManager;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.os.BatteryManager;
import android.os.PowerManager;
import android.view.View;

import org.json.JSONObject;

import java.io.BufferedReader;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.InputStreamReader;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Riwayat ringan per jam (v4.18.0, analisis 3.1): RAM persen, RAM bebas,
 * suhu baterai, aplikasi foreground. Disimpan lokal ringkas 7 hari.
 * Sampling berhenti dari kerja berat saat layar mati (hanya baca angka
 * murah). Peringkat per aplikasi dari UsageStats (waktu foreground nyata);
 * baterai per aplikasi ditampilkan sebagai PERKIRAAN, bukan presisi palsu.
 */
public final class History {
    private History() {}

    public static final class Sample {
        public long t;
        public int ramPct;
        public long availMb;
        public float tempC;
        public String fg = "";
    }

    public static final class AppUse {
        public String pkg;
        public String label;
        public long fgMs;
        public long lastUsed;
        public long ramKb = -1;
    }

    private static File file(Context ctx) {
        return new File(ctx.getFilesDir(), "history.jsonl");
    }

    /** Dipanggil alarm per jam + saat Ramzy dibuka. Ringan, aman di thread mana pun. */
    public static void sample(Context ctx) {
        try {
            Context app = ctx.getApplicationContext();
            Prefs p = new Prefs(app);
            long now = System.currentTimeMillis();
            // Maks 1 sampel per 50 menit agar file tetap kecil.
            if (now - p.getLong("hist_last_sample", 0L) < 50 * 60_000L) return;
            p.setLong("hist_last_sample", now);
            Ram r = Ram.read(app);
            float temp = -1f;
            try {
                Intent bat = app.registerReceiver(null,
                        new IntentFilter(Intent.ACTION_BATTERY_CHANGED));
                if (bat != null) temp = bat.getIntExtra(BatteryManager.EXTRA_TEMPERATURE, -10) / 10f;
            } catch (Throwable ignored) { }
            String fg = "";
            try {
                PowerManager pm = (PowerManager) app.getSystemService(Context.POWER_SERVICE);
                // Layar mati: jangan query UsageStats (kerja berat), cukup angka murah.
                if (pm != null && pm.isInteractive()) {
                    String f = Apps.foregroundPkg(app);
                    if (f != null) fg = f;
                }
            } catch (Throwable ignored) { }
            JSONObject o = new JSONObject();
            o.put("t", now);
            o.put("pct", r.percent);
            o.put("availMb", r.availBytes / 1048576L);
            o.put("temp", temp);
            o.put("fg", fg);
            File f = file(app);
            try (FileOutputStream out = new FileOutputStream(f, true)) {
                out.write((o.toString() + "\n").getBytes("UTF-8"));
            }
            prune(app);
        } catch (Throwable ignored) { }
    }

    private static void prune(Context ctx) {
        try {
            File f = file(ctx);
            if (!f.exists() || f.length() < 64 * 1024) return;
            long cutoff = System.currentTimeMillis() - 7L * 24 * 3600_000L;
            List<Sample> all = readAll(ctx);
            StringBuilder sb = new StringBuilder();
            for (Sample s : all) {
                if (s.t < cutoff) continue;
                JSONObject o = new JSONObject();
                o.put("t", s.t);
                o.put("pct", s.ramPct);
                o.put("availMb", s.availMb);
                o.put("temp", s.tempC);
                o.put("fg", s.fg);
                sb.append(o.toString()).append('\n');
            }
            try (FileOutputStream out = new FileOutputStream(f, false)) {
                out.write(sb.toString().getBytes("UTF-8"));
            }
        } catch (Throwable ignored) { }
    }

    public static List<Sample> readAll(Context ctx) {
        List<Sample> out = new ArrayList<>();
        try {
            File f = file(ctx);
            if (!f.exists()) return out;
            try (BufferedReader br = new BufferedReader(new InputStreamReader(
                    new FileInputStream(f), "UTF-8"))) {
                String line;
                while ((line = br.readLine()) != null) {
                    if (line.trim().isEmpty()) continue;
                    try {
                        JSONObject o = new JSONObject(line);
                        Sample s = new Sample();
                        s.t = o.optLong("t");
                        s.ramPct = o.optInt("pct");
                        s.availMb = o.optLong("availMb");
                        s.tempC = (float) o.optDouble("temp", -1);
                        s.fg = o.optString("fg", "");
                        if (s.t > 0) out.add(s);
                    } catch (Throwable ignored) { }
                }
            }
        } catch (Throwable ignored) { }
        Collections.sort(out, Comparator.comparingLong(s -> s.t));
        return out;
    }

    /** Peringkat aplikasi 7 hari: waktu foreground nyata dari UsageStats. */
    public static List<AppUse> ranking(Context ctx, List<Apps.App> apps) {
        Map<String, AppUse> map = new HashMap<>();
        try {
            UsageStatsManager usm = (UsageStatsManager)
                    ctx.getSystemService(Context.USAGE_STATS_SERVICE);
            if (usm != null) {
                long now = System.currentTimeMillis();
                List<UsageStats> stats = usm.queryUsageStats(
                        UsageStatsManager.INTERVAL_DAILY, now - 7L * 24 * 3600_000L, now);
                if (stats != null) {
                    for (UsageStats u : stats) {
                        if (u.getTotalTimeInForeground() <= 0) continue;
                        AppUse a = map.get(u.getPackageName());
                        if (a == null) {
                            a = new AppUse();
                            a.pkg = u.getPackageName();
                            map.put(a.pkg, a);
                        }
                        a.fgMs += u.getTotalTimeInForeground();
                        a.lastUsed = Math.max(a.lastUsed, u.getLastTimeUsed());
                    }
                }
            }
        } catch (Throwable ignored) { }
        Map<String, Apps.App> byPkg = Apps.byPkg(apps);
        List<AppUse> out = new ArrayList<>();
        for (AppUse a : map.values()) {
            Apps.App meta = byPkg.get(a.pkg);
            if (meta != null && meta.system) continue;
            if (a.pkg.equals(ctx.getPackageName())) continue;
            a.label = meta != null ? meta.label : Apps.labelOf(ctx, a.pkg);
            a.ramKb = meta != null ? meta.ramKb : -1;
            out.add(a);
        }
        Collections.sort(out, (x, y) -> Long.compare(y.fgMs, x.fgMs));
        return out;
    }

    /** Grafik garis canvas sederhana: RAM % (kuning) + suhu (merah) 24 jam. */
    public static final class ChartView extends View {
        private List<Sample> data = new ArrayList<>();
        private final Paint line = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint grid = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint text = new Paint(Paint.ANTI_ALIAS_FLAG);

        public ChartView(Context c) {
            super(c);
            setMinimumHeight(Ui.dp(c, 150));
            setContentDescription("Grafik RAM dan suhu 24 jam");
        }

        public void setData(List<Sample> samples) {
            long cutoff = System.currentTimeMillis() - 24L * 3600_000L;
            data = new ArrayList<>();
            for (Sample s : samples) if (s.t >= cutoff) data.add(s);
            invalidate();
        }

        @Override protected void onDraw(Canvas canvas) {
            super.onDraw(canvas);
            float w = getWidth(), h = getHeight();
            float padL = Ui.dp(getContext(), 34), padR = Ui.dp(getContext(), 10);
            float padT = Ui.dp(getContext(), 12), padB = Ui.dp(getContext(), 22);
            float cw = Math.max(1f, w - padL - padR);
            float ch = Math.max(1f, h - padT - padB);
            grid.setColor(Ui.HAIRLINE);
            grid.setStrokeWidth(1f);
            text.setColor(Ui.SUB);
            text.setTextSize(Ui.dp(getContext(), 10));
            text.setTypeface(Ui.font(getContext(), 500));
            for (int i = 0; i <= 4; i++) {
                float y = padT + ch * i / 4f;
                canvas.drawLine(padL, y, padL + cw, y, grid);
                canvas.drawText(String.valueOf(100 - i * 25), Ui.dp(getContext(), 4),
                        y + Ui.dp(getContext(), 3), text);
            }
            if (data.size() < 2) {
                text.setColor(Ui.SUB);
                text.setTextSize(Ui.dp(getContext(), 12));
                String msg = Ui.tr3(new Prefs(getContext()),
                        "Data grafik terkumpul per jam. Buka lagi nanti ya.",
                        "Chart data collects hourly. Check back later.",
                        "Los datos se recogen cada hora. Vuelve luego.");
                canvas.drawText(msg, padL + Ui.dp(getContext(), 6),
                        padT + ch / 2f, text);
                return;
            }
            long t0 = data.get(0).t;
            long t1 = Math.max(t0 + 1, data.get(data.size() - 1).t);
            // RAM %
            drawSeries(canvas, padL, padT, cw, ch, t0, t1, Ui.YELLOW, true);
            // Suhu diskala 20-50C ke 0-100
            drawSeries(canvas, padL, padT, cw, ch, t0, t1, Ui.RED, false);
            text.setColor(Ui.SUB);
            text.setTextSize(Ui.dp(getContext(), 10));
            canvas.drawText(Sched.fmtClock(t0), padL, h - Ui.dp(getContext(), 6), text);
            String end = Sched.fmtClock(t1);
            canvas.drawText(end, padL + cw - text.measureText(end),
                    h - Ui.dp(getContext(), 6), text);
        }

        private void drawSeries(Canvas canvas, float padL, float padT, float cw, float ch,
                                long t0, long t1, int color, boolean ram) {
            Path path = new Path();
            boolean started = false;
            for (Sample s : data) {
                float v;
                if (ram) {
                    v = Math.max(0, Math.min(100, s.ramPct));
                } else {
                    if (s.tempC < 0) continue;
                    v = Math.max(0f, Math.min(100f, (s.tempC - 20f) / 30f * 100f));
                }
                float x = padL + cw * (s.t - t0) / (float) (t1 - t0);
                float y = padT + ch * (1f - v / 100f);
                if (!started) { path.moveTo(x, y); started = true; }
                else path.lineTo(x, y);
            }
            if (!started) return;
            line.setStyle(Paint.Style.STROKE);
            line.setStrokeWidth(Ui.dp(getContext(), 2.2f));
            line.setStrokeCap(Paint.Cap.ROUND);
            line.setStrokeJoin(Paint.Join.ROUND);
            line.setColor(color);
            canvas.drawPath(path, line);
        }
    }
}
