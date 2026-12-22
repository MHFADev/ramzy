package id.vyrja.fokusi;

import android.content.Context;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Set;

/**
 * Satu mesin Boost untuk Dashboard, tile QS, Focus Mode, dan widget beranda.
 *
 * Aturan jujur (v4.17.0):
 * - Target hanya aplikasi non-sistem yang BENAR-BENAR berjalan (bila data RAM
 *   per-proses tersedia), diurutkan dari RAM terbesar, dan tidak pernah
 *   menyentuh daftar perlindungan (whitelist, keyboard, launcher, SMS/dialer
 *   default, keluarga Shizuku, aplikasi foreground/fokus, Ramzy sendiri).
 * - Angka "dibebaskan" adalah selisih availMem terukur sebelum vs sesudah
 *   (Priv.BoostReport.freedBytes), BUKAN jumlah PSS target yang sering
 *   menghitung ganda memori bersama. Statistik memakai angka terukur itu.
 * - Panggil dari thread latar saja (shell + dumpsys).
 */
public final class BoostEngine {
    private BoostEngine() {}

    public static final class Result {
        public Priv.BoostReport report;
        public int targets;
        public Ram before;
        public Ram after;
        /** Selisih availMem terukur; bisa <= 0 bila sistem langsung memakai lagi. */
        public long freedBytes;
    }

    /**
     * @param keepPkg     paket ekstra yang dilindungi (foreground/fokus), boleh null
     * @param coolMode    true = Mode Dingin (standby restricted + appops + hemat daya)
     * @param thresholdKb hanya target dengan RAM >= ini (bila data RAM ada)
     * @param countStats  catat ke statistik + waktu boost terakhir
     */
    public static Result run(Context ctx, Prefs prefs, String keepPkg,
                             boolean coolMode, long thresholdKb, boolean countStats) {
        return run(ctx, prefs, keepPkg, coolMode, thresholdKb, countStats, null);
    }

    /** Varian dengan daftar paket ekstra yang dilindungi (mis. semua aplikasi
     *  fokus selama Sesi Fokus Terjadwal). Perlindungan standar tetap penuh. */
    public static Result run(Context ctx, Prefs prefs, String keepPkg,
                             boolean coolMode, long thresholdKb, boolean countStats,
                             java.util.Set<String> extraKeep) {
        Result res = new Result();
        res.before = Ram.read(ctx);

        List<Apps.App> loaded = Apps.loadAllCached(ctx, false);
        boolean haveRam = Apps.fillRam(ctx, loaded);
        String fg = Apps.foregroundPkg(ctx);
        Set<String> keep = Apps.protectedPkgs(ctx, prefs, keepPkg != null ? keepPkg : fg);
        if (fg != null) keep.add(fg);
        if (keepPkg != null) keep.add(keepPkg);
        if (extraKeep != null) keep.addAll(extraKeep);

        List<Apps.App> hogs = new ArrayList<>();
        for (Apps.App a : loaded) {
            if (a.system || keep.contains(a.pkg)) continue;
            if (haveRam && (!a.running || a.ramKb < thresholdKb)) continue;
            // Tanpa data RAM: hanya aplikasi berikon launcher (jangan sapu
            // komponen latar tak terlihat yang mungkin penting).
            if (!haveRam && !a.hasLauncher) continue;
            hogs.add(a);
        }
        // Terbesar dulu: standby-bucket di Priv menyasar urutan teratas daftar ini.
        Collections.sort(hogs, (x, y) -> Long.compare(y.ramKb, x.ramKb));
        List<String> targets = new ArrayList<>(hogs.size());
        for (Apps.App a : hogs) targets.add(a.pkg);
        res.targets = targets.size();

        res.report = Priv.deepBoostAndCool(ctx, targets, coolMode);
        if (prefs.boostProfile() == 2 && Priv.fullControl(ctx)) {
            Priv.restrictStandby(ctx, targets);
        }
        Apps.invalidateRamCache();

        res.after = Ram.read(ctx);
        res.freedBytes = res.report != null ? res.report.freedBytes
                : res.after.availBytes - res.before.availBytes;
        if (countStats && res.report != null) {
            prefs.addStats(res.report.stopped, Math.max(0L, res.freedBytes / 1024L));
            prefs.setLastBoostAt(System.currentTimeMillis());
        }
        return res;
    }

    /** Teks hasil jujur 3 bahasa: hanya mengklaim MB bila benar-benar terukur. */
    public static String resultText(Prefs prefs, Result res) {
        int stopped = res.report != null ? res.report.stopped : 0;
        StringBuilder sb = new StringBuilder();
        sb.append(stopped).append(Ui.tr3(prefs, " app dihentikan", " apps stopped", " apps detenidas"));
        sb.append(" • RAM ").append(res.before.percent).append("% -> ").append(res.after.percent).append("%");
        if (res.freedBytes > 1024L * 1024L) {
            sb.append(" (+").append(Ram.mb(res.freedBytes / 1024L))
                    .append(Ui.tr3(prefs, " bebas terukur", " free measured", " libres medidos")).append(")");
        } else {
            sb.append(Ui.tr3(prefs, " (selisih kecil, tidak diklaim)",
                    " (small change, not claimed)", " (cambio pequeno, sin reclamar)"));
        }
        return sb.toString();
    }
}
