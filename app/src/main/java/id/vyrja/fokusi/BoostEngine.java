package id.vyrja.fokusi;

import android.content.Context;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Set;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * Satu mesin Boost untuk Dashboard, tile QS, Focus Mode, dan widget beranda.
 *
 * Aturan jujur (v4.19.4, fix sisa audit v4.19.3):
 * - DEEP hanya manual atas ketuk pengguna: dashboard, tile QS, widget
 *   (runManual). SEMUA jalur otomatis/berkala/event = RINGAN-NYATA
 *   (runAutoLight): hanya force-stop maks 8 target RSS >= 140MB dari satu
 *   panggilan `ps`, tanpa kill-all/trim-caches/idle-maintenance/standby.
 * - Otomatis fail-closed: fgKnown = foreground terdeteksi SAJA. keepPkg
 *   (mis. paket Ramzy dari Smart Guard/boot-pending) BUKAN bukti
 *   foreground; foreground tidak diketahui = tidak boost.
 * - Semua jalur otomatis melindungi SELURUH focusApps (extraKeep di
 *   mesin ini, bukan hanya sesi/soft focus).
 * - Tanpa data RAM non-Ramzy (Non-Root Android modern hanya melihat
 *   Ramzy sendiri, atau shell gagal) boost manual pun jujur 0 target
 *   berlabel Non-Root/shell gagal — tidak menyapu semua app launcher.
 * - Satu kunci global: boost bersamaan dilewati (skipped), tidak antre basi.
 * - Target hanya aplikasi non-sistem yang BENAR-BENAR berjalan, terurut RAM
 *   terbesar, tidak pernah menyentuh perlindungan (fg, fokus sesuai jalur,
 *   whitelist, system, keyboard, launcher, SMS/dialer, Shizuku, VPN,
 *   accessibility, notification listener, media session aktif, Ramzy).
 * - Angka "dibebaskan" = selisih availMem terukur. Statistik hanya dicatat
 *   bila ada target yang benar-benar dihentikan.
 * - Panggil dari thread latar saja (shell + dumpsys/ps).
 */
public final class BoostEngine {
    private BoostEngine() {}

    /** Threshold minimum boost ringan: RSS melebihkan PSS, jadi tinggi. */
    public static final long LIGHT_MIN_THRESHOLD_KB = 140L * 1024L;
    /** Batas target per boost ringan agar tidak memicu respawn massal. */
    public static final int LIGHT_MAX_TARGETS = 8;

    private static final AtomicBoolean RUNNING = new AtomicBoolean(false);

    public static boolean isRunning() { return RUNNING.get(); }

    public static final class Result {
        public Priv.BoostReport report;
        public int targets;
        public Ram before;
        public Ram after;
        public long freedBytes;
        public boolean skipped;
        public boolean light;
        public boolean haveRam;
        public boolean fgKnown;
    }

    /** Boost MANUAL deep (dashboard/tile/widget atas ketuk pengguna).
     *  Foreground hasil deteksi terbaru tetap dilindungi walau keepPkg null. */
    public static Result runManual(Context ctx, Prefs prefs, String keepPkg,
                                   boolean coolMode, long thresholdKb,
                                   boolean countStats) {
        return runInternal(ctx, prefs, keepPkg, coolMode, thresholdKb,
                countStats, null, false, false);
    }

    /** Boost OTOMATIS ringan-nyata (berkala, Smart Guard, charge guard,
     *  masuk aplikasi fokus, awal/berkala sesi, jadwal, boot, soft focus).
     *  Fail-closed: foreground tak diketahui = 0 target, tanpa statistik. */
    public static Result runAutoLight(Context ctx, Prefs prefs, String keepPkg,
                                      long thresholdKb, boolean countStats,
                                      Set<String> extraKeep) {
        return runInternal(ctx, prefs, keepPkg, false,
                Math.max(thresholdKb, LIGHT_MIN_THRESHOLD_KB),
                countStats, extraKeep, true, true);
    }

    private static Result runInternal(Context ctx, Prefs prefs, String keepPkg,
                                      boolean coolMode, long thresholdKb,
                                      boolean countStats, Set<String> extraKeep,
                                      boolean light, boolean automatic) {
        Result res = new Result();
        res.light = light;
        res.before = Ram.read(ctx);
        res.after = res.before;
        if (!RUNNING.compareAndSet(false, true)) {
            res.skipped = true;
            res.report = emptyReport(prefs,
                    "Boost lain sedang jalan, dilewati",
                    "Another boost is running, skipped",
                    "Otro boost en curso, omitido");
            return res;
        }
        try {
            String fg = Apps.foregroundPkg(ctx);
            // KRITIS fail-closed (v4.19.4): keepPkg bukan bukti foreground.
            res.fgKnown = fg != null;
            if (automatic && !res.fgKnown) {
                res.report = emptyReport(prefs,
                        "Foreground tidak diketahui, boost otomatis dilewati",
                        "Foreground unknown, auto boost skipped",
                        "Primer plano desconocido, boost auto omitido");
                return res;
            }
            List<Apps.App> loaded = Apps.loadAllCached(ctx, false, 300_000L);
            res.haveRam = light ? Apps.fillRamLight(ctx, loaded)
                    : Apps.fillRam(ctx, loaded);
            Set<String> keep = Apps.protectedPkgs(ctx, prefs,
                    keepPkg != null ? keepPkg : fg);
            if (fg != null) keep.add(fg);
            if (keepPkg != null) keep.add(keepPkg);
            if (extraKeep != null) keep.addAll(extraKeep);
            // SEMUA jalur otomatis melindungi seluruh focusApps (v4.19.4),
            // apa pun extraKeep yang dioper pemanggil. Manual deep tidak.
            if (automatic && prefs != null) keep.addAll(prefs.focusApps());

            List<Apps.App> hogs = new ArrayList<>();
            for (Apps.App a : loaded) {
                if (a.system || keep.contains(a.pkg)) continue;
                // Tanpa data RAM non-Ramzy: 0 target di SEMUA mode.
                // Dulu manual Non-Root menyapu semua app launcher dan
                // mengklaimnya dihentikan — menyesatkan (v4.19.4).
                if (!res.haveRam) continue;
                if (!a.running || a.ramKb < thresholdKb) continue;
                hogs.add(a);
            }
            Collections.sort(hogs, (x, y) -> Long.compare(y.ramKb, x.ramKb));
            if (light && hogs.size() > LIGHT_MAX_TARGETS) {
                hogs = new ArrayList<>(hogs.subList(0, LIGHT_MAX_TARGETS));
            }
            List<String> targets = new ArrayList<>(hogs.size());
            for (Apps.App a : hogs) targets.add(a.pkg);
            res.targets = targets.size();

            if (targets.isEmpty()) {
                boolean noShell = !Priv.fullControl(ctx);
                boolean noRamData = !res.haveRam;
                res.report = emptyReport(prefs,
                        noRamData && noShell
                                ? "Non-Root: RAM per-app tak terlihat, 0 target"
                                : noRamData
                                ? "Shell gagal/data RAM kosong, 0 target"
                                : "Tidak ada target di atas ambang, 0 dihentikan",
                        noRamData && noShell
                                ? "Non-Root: per-app RAM not visible, 0 targets"
                                : noRamData
                                ? "Shell failed/no RAM data, 0 targets"
                                : "No target above threshold, 0 stopped",
                        noRamData && noShell
                                ? "Sin root: RAM por app no visible, 0 objetivos"
                                : noRamData
                                ? "Shell fallo/sin datos RAM, 0 objetivos"
                                : "Sin objetivo sobre el umbral, 0 detenidas");
                res.after = Ram.read(ctx);
                res.freedBytes = 0L;
                return res;
            }

            res.report = light ? Priv.lightBoost(ctx, targets)
                    : Priv.deepBoostAndCool(ctx, targets, coolMode);
            if (!light && prefs.boostProfile() == 2 && Priv.fullControl(ctx)) {
                Priv.restrictStandby(ctx, targets);
            }
            Apps.invalidateRamCache();

            res.after = Ram.read(ctx);
            res.freedBytes = res.report != null ? res.report.freedBytes
                    : res.after.availBytes - res.before.availBytes;
            if (countStats && res.report != null && res.report.stopped > 0) {
                prefs.addStats(res.report.stopped,
                        Math.max(0L, res.freedBytes / 1024L));
                prefs.setLastBoostAt(System.currentTimeMillis());
            }
            return res;
        } finally {
            RUNNING.set(false);
        }
    }

    private static Priv.BoostReport emptyReport(Prefs prefs,
                                                String id, String en, String es) {
        Priv.BoostReport rep = new Priv.BoostReport();
        rep.stopped = 0;
        rep.modeLabel = Ui.tr3(prefs, id, en, es);
        return rep;
    }

    /** Teks hasil jujur 3 bahasa: MB hanya bila terukur; perkiraan disebut. */
    public static String resultText(Prefs prefs, Result res) {
        if (res == null) return "";
        if (res.skipped) {
            return Ui.tr3(prefs, "Boost lain sedang jalan, dilewati",
                    "Another boost is running, skipped",
                    "Otro boost en curso, omitido");
        }
        int stopped = res.report != null ? res.report.stopped : 0;
        StringBuilder sb = new StringBuilder();
        sb.append(stopped).append(Ui.tr3(prefs, " app dihentikan",
                " apps stopped", " apps detenidas"));
        if (res.report != null && stopped > 0) {
            sb.append(res.report.verified
                    ? Ui.tr3(prefs, " (terverifikasi)", " (verified)", " (verificado)")
                    : Ui.tr3(prefs, " (perkiraan)", " (estimate)", " (estimacion)"));
        }
        // Label jujur tampil juga saat target ada tapi shell gagal
        // (stopped=0), bukan hanya saat 0 target (v4.19.4).
        if (stopped == 0 && res.report != null && res.report.modeLabel != null
                && !res.report.modeLabel.isEmpty()) {
            sb.append(" • ").append(res.report.modeLabel);
        }
        sb.append(" • RAM ").append(res.before.percent).append("% -> ")
                .append(res.after.percent).append("%");
        if (res.freedBytes > 1024L * 1024L) {
            sb.append(" (+").append(Ram.mb(res.freedBytes / 1024L))
                    .append(Ui.tr3(prefs, " bebas terukur", " free measured",
                            " libres medidos")).append(")");
        } else {
            sb.append(Ui.tr3(prefs, " (selisih kecil, tidak diklaim)",
                    " (small change, not claimed)",
                    " (cambio pequeno, sin reclamar)"));
        }
        return sb.toString();
    }
}
