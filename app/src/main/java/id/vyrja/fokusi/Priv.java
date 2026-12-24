package id.vyrja.fokusi;

import android.app.ActivityManager;
import android.content.ComponentName;
import android.content.Context;
import android.content.ServiceConnection;
import android.content.pm.PackageManager;
import android.os.Build;
import android.os.IBinder;

import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.regex.Pattern;

import rikka.shizuku.Shizuku;

/**
 * Lapisan akses istimewa.
 * Urutan: Root (su) -> Shizuku / Shizuku+ (binder shell) -> fallback terbatas
 * (killBackgroundProcesses). Mendeteksi KEDUA varian Shizuku:
 *  - moe.shizuku.privileged.api (Shizuku standar / drop-in)
 *  - af.shizuku.plus.api        (Shizuku+)
 */
public final class Priv {
    public static final String PKG_SHIZUKU = "moe.shizuku.privileged.api";
    public static final String PKG_SHIZUKU_PLUS = "af.shizuku.plus.api";

    public enum Mode { ROOT, SHIZUKU, SHIZUKU_PLUS, SHIZUKU_NEXT, LIMITED, NONE }

    /** Izin API Shizuku; pemilik izin ini = paket Shizuku yang aktif,
     *  apa pun nama paketnya (termasuk Stealth Mode Shizuku-Next). */
    public static final String SHIZUKU_PERMISSION = "moe.shizuku.manager.permission.API_V23";

    /** Paket Shizuku yang benar-benar aktif di perangkat (universal). */
    public static String shizukuPackage(Context ctx) {
        try {
            android.content.pm.PermissionInfo pi = ctx.getPackageManager()
                    .getPermissionInfo(SHIZUKU_PERMISSION, 0);
            if (pi != null && pi.packageName != null) return pi.packageName;
        } catch (Exception ignored) { }
        if (isInstalled(ctx, PKG_SHIZUKU_PLUS)) return PKG_SHIZUKU_PLUS;
        if (isInstalled(ctx, PKG_SHIZUKU)) return PKG_SHIZUKU;
        return null;
    }

    /** Nama varian Shizuku terdeteksi: standar, Plus, atau Next (stealth). */
    public static String shizukuVariant(Context ctx) {
        String pkg = shizukuPackage(ctx);
        if (pkg == null) return null;
        if (PKG_SHIZUKU_PLUS.equals(pkg)) return "Shizuku+";
        if (PKG_SHIZUKU.equals(pkg)) return "Shizuku";
        return "Shizuku-Next";
    }

    private static final Pattern SAFE_PKG = Pattern.compile("^[a-zA-Z0-9._]+$");
    private static Boolean rootCached = null;

    private Priv() {}

    // ---------- Deteksi ----------

    public static boolean isInstalled(Context ctx, String pkg) {
        try {
            ctx.getPackageManager().getPackageInfo(pkg, 0);
            return true;
        } catch (Exception e) {
            return false;
        }
    }

    public static boolean shizukuBinderAlive() {
        try { return Shizuku.pingBinder(); } catch (Throwable t) { return false; }
    }

    public static boolean shizukuGranted() {
        try {
            return !Shizuku.isPreV11()
                    && Shizuku.checkSelfPermission() == PackageManager.PERMISSION_GRANTED;
        } catch (Throwable t) { return false; }
    }

    public static void requestShizuku(int code) {
        try { Shizuku.requestPermission(code); } catch (Throwable ignored) {}
    }

    /** Cek root (bisa memicu prompt Magisk) — panggil dari thread latar. */
    public static boolean hasRoot() { return hasRoot(false); }
    public static synchronized boolean hasRoot(boolean forceRecheck) {
        if (rootCached != null && !forceRecheck) return rootCached;
        boolean ok = false;
        try {
            Process p = new ProcessBuilder("su", "-c", "id").redirectErrorStream(true).start();
            String out = readAll(p, 8);
            ok = out.contains("uid=0");
        } catch (Exception ignored) { }
        rootCached = ok;
        return ok;
    }

    public static Mode mode(Context ctx) {
        if (Boolean.TRUE.equals(rootCached)) return Mode.ROOT;
        if (shizukuBinderAlive() && shizukuGranted()) {
            String variant = shizukuVariant(ctx);
            if ("Shizuku+".equals(variant)) return Mode.SHIZUKU_PLUS;
            if ("Shizuku-Next".equals(variant)) return Mode.SHIZUKU_NEXT;
            return Mode.SHIZUKU;
        }
        if (shizukuPackage(ctx) != null) return Mode.LIMITED;
        return Mode.NONE;
    }

    public static boolean fullControl(Context ctx) {
        Mode m = mode(ctx);
        return m == Mode.ROOT || m == Mode.SHIZUKU || m == Mode.SHIZUKU_PLUS || m == Mode.SHIZUKU_NEXT;
    }

    public static String modeLabel(Context ctx) {
        switch (mode(ctx)) {
            case ROOT: return "Root Aktif";
            case SHIZUKU: return "Shizuku Aktif";
            case SHIZUKU_PLUS: return "Shizuku+ Aktif";
            case SHIZUKU_NEXT: return "Shizuku-Next Aktif";
            case LIMITED: return "Shizuku Belum Siap";
            default: return "Mode Terbatas";
        }
    }

    // ---------- Eksekusi shell istimewa ----------

    /** Jalankan perintah shell via root/Shizuku. Null bila tidak ada akses penuh. */
    public static String shell(Context ctx, String cmd, int timeoutSec) {
        if (Boolean.TRUE.equals(rootCached)) {
            try {
                Process p = new ProcessBuilder("su", "-c", cmd).redirectErrorStream(true).start();
                return readAll(p, timeoutSec);
            } catch (Exception e) { return null; }
        }
        if (shizukuBinderAlive() && shizukuGranted()) {
            try {
                IPrivService svc = ensurePrivService(ctx, timeoutSec);
                if (svc != null) return svc.exec(cmd, timeoutSec);
            } catch (Throwable ignored) { }
            return null;
        }
        return null;
    }

    // UserService Shizuku (pengganti resmi newProcess yang dihapus di API 13).
    private static volatile IPrivService privService;
    private static final Object privLock = new Object();

    private static IPrivService ensurePrivService(Context ctx, int timeoutSec) {
        synchronized (privLock) {
            try {
                if (privService != null && privService.asBinder().pingBinder()) {
                    return privService;
                }
            } catch (Throwable ignored) { }
            privService = null;
            CountDownLatch latch = new CountDownLatch(1);
            ServiceConnection conn = new ServiceConnection() {
                @Override public void onServiceConnected(ComponentName name, IBinder service) {
                    privService = IPrivService.Stub.asInterface(service);
                    latch.countDown();
                }
                @Override public void onServiceDisconnected(ComponentName name) {
                    privService = null;
                    latch.countDown();
                }
                @Override public void onBindingDied(ComponentName name) {
                    privService = null;
                    latch.countDown();
                }
                @Override public void onNullBinding(ComponentName name) {
                    privService = null;
                    latch.countDown();
                }
            };
            try {
                Shizuku.UserServiceArgs args = new Shizuku.UserServiceArgs(
                        new ComponentName(ctx.getPackageName(), PrivService.class.getName()))
                        .daemon(false)
                        .processNameSuffix("priv")
                        .debuggable(false)
                        .version(3);
                Shizuku.bindUserService(args, conn);
                latch.await(Math.min(timeoutSec, 15), TimeUnit.SECONDS);
            } catch (Throwable ignored) { }
            return privService;
        }
    }

    private static String readAll(Process p, int timeoutSec) {
        StringBuilder sb = new StringBuilder();
        Thread reader = new Thread(() -> {
            try (BufferedReader br = new BufferedReader(new InputStreamReader(p.getInputStream()))) {
                String line;
                while ((line = br.readLine()) != null) sb.append(line).append('\n');
            } catch (Exception ignored) { }
        });
        reader.setDaemon(true);
        reader.start();
        try {
            if (!p.waitFor(timeoutSec, TimeUnit.SECONDS)) {
                try { p.destroy(); } catch (Exception ignored) {}
            }
            reader.join(1500);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
        return sb.toString();
    }

    public static final class BoostReport {
        public int stopped;
        public int retried;          // target bandel yang di-retry sekali (terverifikasi pidof)
        public int restricted;       // target yang di-standby-bucket-kan
        public int shellCalls;       // jumlah panggilan shell/binder yang dipakai
        public boolean trimmedCaches;
        public boolean killedAll;
        public boolean cooledStandby;
        public boolean droppedKernelCaches;
        public long beforeAvailBytes;
        public long afterAvailBytes;
        /** Selisih availMem terukur (after-before); boleh negatif, jangan dikarang. */
        public long freedBytes;
        public String modeLabel;
        /** true bila stopped terverifikasi pidof; false = perkiraan jujur. */
        public boolean verified;
    }

    /**
     * Boost terukur (v4.17.0), urutan pintar dalam sesedikit mungkin panggilan shell:
     * 1) ukur availMem sebelum;
     * 2) SATU skrip shell per 40 target: send-trim-memory + force-stop
     *    (target diasumsikan terurut RAM terbesar dari BoostEngine);
     * 3) satu skrip penutup: kill-all + trim-caches + idle-maintenance +
     *    standby-bucket untuk hog teratas (rare; restricted + appops bila
     *    Mode Dingin) + drop_caches khusus root;
     * 4) verifikasi pidof target: yang masih hidup di-retry SEKALI
     *    (force-stop + standby restricted) dalam satu skrip;
     * 5) ukur availMem sesudah -> freedBytes jujur.
     * Tanpa akses penuh: killBackgroundProcesses HANYA target yang lolos
     * perlindungan (tidak menyapu proses lain), dua pass.
     */
    public static BoostReport deepBoostAndCool(Context ctx, List<String> targets, boolean coolMode) {
        BoostReport rep = new BoostReport();
        rep.beforeAvailBytes = Ram.read(ctx).availBytes;
        List<String> safe = new ArrayList<>();
        if (targets != null) {
            for (String p : targets) {
                if (p != null && SAFE_PKG.matcher(p).matches() && !isProtectedPkg(ctx, p)
                        && !safe.contains(p)) {
                    safe.add(p);
                }
            }
        }
        if (fullControl(ctx)) {
            rep.modeLabel = hasRoot() ? "Root" : "Shizuku / ADB";
            int stoppedCount = 0;
            for (int i = 0; i < safe.size(); i += 40) {
                int end = Math.min(safe.size(), i + 40);
                StringBuilder batch = new StringBuilder();
                for (int j = i; j < end; j++) {
                    String p = safe.get(j);
                    batch.append("am send-trim-memory ").append(p).append(" COMPLETE 2>/dev/null; ");
                    batch.append("am force-stop --user 0 ").append(p).append(" 2>/dev/null; ");
                }
                batch.append("echo RAMZY_BATCH_OK");
                rep.shellCalls++;
                String bout = shell(ctx, batch.toString(), 15);
                if (bout != null && bout.contains("RAMZY_BATCH_OK")) {
                    stoppedCount += (end - i);
                }
            }
            StringBuilder post = new StringBuilder();
            post.append("am kill-all 2>/dev/null; ");
            post.append("pm trim-caches 4096M 2>/dev/null; ");
            post.append("cmd activity idle-maintenance 2>/dev/null; ");
            // Hog teratas (urutan RAM terbesar) dibatasi bangun di background.
            int hogCap = coolMode ? 25 : 15;
            int hogs = 0;
            for (String p : safe) {
                if (hogs >= hogCap) break;
                post.append("am set-standby-bucket ").append(p)
                        .append(coolMode ? " restricted" : " rare").append(" 2>/dev/null; ");
                if (coolMode) {
                    post.append("cmd appops set ").append(p)
                            .append(" RUN_IN_BACKGROUND ignore 2>/dev/null; ");
                }
                hogs++;
            }
            rep.restricted = hogs;
            if (coolMode) {
                post.append("cmd power set-adaptive-power-saver-enabled true 2>/dev/null; ");
                post.append("cmd deviceidle step 2>/dev/null; ");
            }
            if (hasRoot()) {
                post.append("sync; echo 3 > /proc/sys/vm/drop_caches 2>/dev/null && echo RAMZY_DROPPED; ");
            }
            post.append("echo RAMZY_BOOST_OK");
            rep.shellCalls++;
            String out = shell(ctx, post.toString(), 20);
            boolean ok = out != null && out.contains("RAMZY_BOOST_OK");
            if (stoppedCount > 0 || ok) {
                rep.stopped = stoppedCount;
                rep.trimmedCaches = ok;
                rep.killedAll = ok;
                rep.cooledStandby = hogs > 0;
                rep.droppedKernelCaches = out != null && out.contains("RAMZY_DROPPED");
                rep.retried = retryStubbornOnce(ctx, safe, rep);
                finishMeasure(ctx, rep);
                return rep;
            }
            // Shell ada tapi SEMUA batch+penutup gagal: label jujur
            // shell gagal, stopped 0 — jangan menyamar jadi Non-Root
            // dan mengklaim target dihentikan via killBackground (v4.19.4).
            rep.modeLabel = "Shell gagal / shell failed";
            rep.stopped = 0;
            rep.verified = false;
            finishMeasure(ctx, rep);
            return rep;
        }

        // Fallback Non-Root: HANYA target terpilih (whitelist/keyboard/launcher/
        // foreground sudah disaring pemanggil). Versi lama menyapu semua proses
        // latar tanpa cek whitelist — itu dicabut.
        rep.modeLabel = "Non-Root";
        ActivityManager am = (ActivityManager) ctx.getSystemService(Context.ACTIVITY_SERVICE);
        if (am != null) {
            for (String p : safe) {
                try { am.killBackgroundProcesses(p); } catch (Exception ignored) {}
            }
            try { Thread.sleep(250); } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            }
            for (String p : safe) {
                try { am.killBackgroundProcesses(p); } catch (Exception ignored) {}
            }
            rep.stopped = safe.size();
            rep.verified = false; // killBackgroundProcesses tak terverifikasi
        }
        try {
            Tools.deleteRec(ctx.getCacheDir());
            if (ctx.getExternalCacheDir() != null) Tools.deleteRec(ctx.getExternalCacheDir());
            rep.trimmedCaches = true;
        } catch (Exception ignored) {}
        rep.cooledStandby = false;
        finishMeasure(ctx, rep);
        return rep;
    }

    /**
     * Boost RINGAN untuk SEMUA jalur otomatis (v4.19.3): HANYA force-stop
     * maks 8 target terpilih + verifikasi pidof satu panggilan. Tanpa
     * kill-all, trim-caches, idle-maintenance, standby-bucket.
     * Label jujur: shell gagal = bukan label Shizuku; stopped terverifikasi
     * pidof bila cek berhasil, selain itu perkiraan (verified=false).
     */
    public static BoostReport lightBoost(Context ctx, List<String> targets) {
        BoostReport rep = new BoostReport();
        rep.beforeAvailBytes = Ram.read(ctx).availBytes;
        List<String> safe = new ArrayList<>();
        if (targets != null) {
            for (String p : targets) {
                if (p != null && SAFE_PKG.matcher(p).matches() && !isProtectedPkg(ctx, p)
                        && !safe.contains(p)) {
                    safe.add(p);
                }
            }
        }
        if (safe.isEmpty()) {
            rep.modeLabel = "0 target";
            rep.afterAvailBytes = Ram.read(ctx).availBytes;
            rep.freedBytes = 0L;
            return rep;
        }
        if (fullControl(ctx)) {
            StringBuilder batch = new StringBuilder();
            for (String p : safe) {
                batch.append("am force-stop --user 0 ").append(p)
                        .append(" 2>/dev/null; ");
            }
            batch.append("echo RAMZY_LIGHT_OK");
            rep.shellCalls++;
            String out = shell(ctx, batch.toString(), 12);
            if (out == null || !out.contains("RAMZY_LIGHT_OK")) {
                rep.modeLabel = "Shell gagal / shell failed";
                rep.stopped = 0;
                rep.verified = false;
            } else {
                rep.modeLabel = hasRoot() ? "Root" : "Shizuku / ADB";
                try { Thread.sleep(250); } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                }
                List<String> alive = aliveTargets(ctx, safe, safe.size(), rep);
                if (alive != null) {
                    rep.stopped = Math.max(0, safe.size() - alive.size());
                    rep.verified = true;
                } else {
                    rep.stopped = safe.size();
                    rep.verified = false;
                }
            }
        } else {
            rep.modeLabel = "Non-Root";
            ActivityManager am = (ActivityManager) ctx.getSystemService(Context.ACTIVITY_SERVICE);
            if (am != null) {
                for (String p : safe) {
                    try { am.killBackgroundProcesses(p); } catch (Exception ignored) { }
                }
                rep.stopped = safe.size();
                rep.verified = false;
            }
        }
        rep.afterAvailBytes = Ram.read(ctx).availBytes;
        rep.freedBytes = rep.afterAvailBytes - rep.beforeAvailBytes;
        return rep;
    }

    /** Tunggu sebentar lalu ukur availMem sesudah; freedBytes = selisih nyata. */
    private static void finishMeasure(Context ctx, BoostReport rep) {
        try { Thread.sleep(500); } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
        rep.afterAvailBytes = Ram.read(ctx).availBytes;
        rep.freedBytes = rep.afterAvailBytes - rep.beforeAvailBytes;
    }

    /**
     * Target yang prosesnya MASIH hidup, termasuk proses turunan
     * pkg:remote/:push/dsb (v4.19.4 — `pidof pkg` saja melewatkan
     * proses turunan sehingga stopped terverifikasi bisa bohong).
     * Satu panggilan `ps -A -o NAME`, dicocokkan di Java:
     * nama == pkg atau diawali "pkg:". Null bila cek shell gagal.
     */
    private static List<String> aliveTargets(Context ctx, List<String> safe,
                                             int cap, BoostReport rep) {
        if (rep != null) rep.shellCalls++;
        String out = shell(ctx, "ps -A -o NAME 2>/dev/null; echo RAMZY_CHECK_OK", 12);
        if (out == null || !out.contains("RAMZY_CHECK_OK")) return null;
        List<String> alive = new ArrayList<>();
        int n = Math.min(safe.size(), cap);
        for (String line : out.split("\n")) {
            String name = line.trim();
            int sp = name.indexOf(' ');
            if (sp > 0) name = name.substring(0, sp);
            if (name.isEmpty() || "NAME".equals(name)
                    || "RAMZY_CHECK_OK".equals(name)) continue;
            for (int i = 0; i < n; i++) {
                String p = safe.get(i);
                if ((name.equals(p) || name.startsWith(p + ":"))
                        && !alive.contains(p)) {
                    alive.add(p);
                }
            }
        }
        return alive;
    }

    /**
     * Verifikasi target benar-benar mati (termasuk pkg:remote); yang masih
     * hidup (dinyalakan ulang push service dll) di-force-stop + standby
     * restricted SEKALI lagi. @return jumlah yang di-retry.
     */
    private static int retryStubbornOnce(Context ctx, List<String> safe, BoostReport rep) {
        if (safe.isEmpty()) return 0;
        try { Thread.sleep(350); } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
        int cap = Math.min(safe.size(), 60);
        List<String> aliveFirst = aliveTargets(ctx, safe, cap, rep);
        if (aliveFirst == null) return 0;
        List<String> stubborn = new ArrayList<>();
        for (String p : aliveFirst) {
            if (SAFE_PKG.matcher(p).matches() && !isProtectedPkg(ctx, p)) {
                stubborn.add(p);
            }
        }
        if (stubborn.isEmpty()) {
            // Semua target tercek (cap 60) benar-benar mati.
            if (safe.size() <= cap) {
                rep.stopped = safe.size();
                rep.verified = true;
            }
            return 0;
        }
        StringBuilder retry = new StringBuilder();
        for (String p : stubborn) {
            retry.append("am force-stop --user 0 ").append(p).append(" 2>/dev/null; ");
            retry.append("cmd activity set-standby-bucket ").append(p).append(" restricted 2>/dev/null; ");
        }
        retry.append("echo RAMZY_RETRY_OK");
        rep.shellCalls++;
        shell(ctx, retry.toString(), 15);
        // Cek ulang sekali: stopped = terverifikasi mati, bukan asumsi batch.
        try { Thread.sleep(300); } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
        List<String> aliveAfter = aliveTargets(ctx, safe, cap, rep);
        if (aliveAfter != null && safe.size() <= cap) {
            rep.stopped = Math.max(0, safe.size() - aliveAfter.size());
            rep.verified = true;
        }
        return stubborn.size();
    }

    // ---------- End Task ----------

    /**
     * Hentikan aplikasi secara total. Dengan akses penuh memakai
     * `am force-stop` (batch satu shell); tanpa akses penuh jatuh ke
     * killBackgroundProcesses (hanya proses latar, bisa hidup lagi).
     * @return jumlah paket yang dieksekusi
     */
    public static boolean isProtectedPkg(Context ctx, String pkg) {
        if (pkg == null) return true;
        if (pkg.equals(ctx.getPackageName())) return true;
        if (PKG_SHIZUKU.equals(pkg) || PKG_SHIZUKU_PLUS.equals(pkg)) return true;
        String sp = shizukuPackage(ctx);
        return sp != null && sp.equals(pkg);
    }

    public static int forceStop(Context ctx, List<String> pkgs) {
        List<String> safe = new ArrayList<>();
        for (String p : pkgs) {
            if (p != null && SAFE_PKG.matcher(p).matches() && !isProtectedPkg(ctx, p)) {
                safe.add(p);
            }
        }
        if (safe.isEmpty()) return 0;

        if (fullControl(ctx)) {
            int done = 0;
            for (int i = 0; i < safe.size(); i += 40) {
                int end = Math.min(safe.size(), i + 40);
                StringBuilder cmd = new StringBuilder();
                for (int j = i; j < end; j++) {
                    String p = safe.get(j);
                    cmd.append("am send-trim-memory ").append(p).append(" COMPLETE 2>/dev/null; ");
                    cmd.append("am force-stop --user 0 ").append(p).append(" 2>/dev/null; ");
                }
                cmd.append("echo FOKUSI_DONE");
                String out = shell(ctx, cmd.toString(), 12);
                if (out != null && out.contains("FOKUSI_DONE")) done += (end - i);
            }
            if (done > 0) {
                Apps.invalidateRamCache();
                return done;
            }
        }
        ActivityManager am = (ActivityManager) ctx.getSystemService(Context.ACTIVITY_SERVICE);
        if (am != null) {
            for (String p : safe) {
                try { am.killBackgroundProcesses(p); } catch (Exception ignored) {}
            }
        }
        Apps.invalidateRamCache();
        return safe.size();
    }

    /** Bekukan aplikasi (pm disable-user): tidak bisa jalan sampai dicairkan. */
    public static boolean freeze(Context ctx, String pkg, boolean freeze) {
        if (!fullControl(ctx) || pkg == null || !SAFE_PKG.matcher(pkg).matches()) return false;
        if (freeze && isProtectedPkg(ctx, pkg)) return false;
        String cmd = freeze
                ? "am force-stop " + pkg + "; pm disable-user --user 0 " + pkg + "; echo RAMZY_OK"
                : "pm enable " + pkg + "; echo RAMZY_OK";
        String out = shell(ctx, cmd, 20);
        return out != null && out.contains("RAMZY_OK");
    }

    /** Pangkas cache semua aplikasi (pm trim-caches). */
    public static boolean trimCaches(Context ctx) {
        if (!fullControl(ctx)) return false;
        String out = shell(ctx, "pm trim-caches 4294967296; echo RAMZY_OK", 30);
        return out != null && out.contains("RAMZY_OK");
    }

    /** Turunkan standby bucket (profil Ekstrem): batasi wakeup background. */
    public static void restrictStandby(Context ctx, List<String> pkgs) {
        if (!fullControl(ctx) || pkgs == null || pkgs.isEmpty()) return;
        StringBuilder cmd = new StringBuilder();
        int n = 0;
        for (String pkg : pkgs) {
            if (n >= 40) break;
            if (pkg != null && SAFE_PKG.matcher(pkg).matches() && !isProtectedPkg(ctx, pkg)) {
                cmd.append("cmd activity set-standby-bucket ").append(pkg).append(" restricted; ");
                n++;
            }
        }
        if (cmd.length() > 0) shell(ctx, cmd.toString(), 30);
    }

    /**
     * End Task yang benar-benar tuntas: force-stop, tunggu, verifikasi
     * prosesnya mati (pidof), dan bila masih hidup (dinyalakan ulang oleh
     * push service dsb) bunuh PID-nya + force-stop sekali lagi.
     * @return true bila proses benar-benar sudah tidak berjalan.
     */
    public static boolean forceStopVerified(Context ctx, String pkg) {
        if (pkg == null || !SAFE_PKG.matcher(pkg).matches() || isProtectedPkg(ctx, pkg)) return false;
        if (!fullControl(ctx)) {
            ActivityManager am = (ActivityManager) ctx.getSystemService(Context.ACTIVITY_SERVICE);
            if (am != null) am.killBackgroundProcesses(pkg);
            Apps.invalidateRamCache();
            return false;
        }
        shell(ctx, "am force-stop --user 0 " + pkg + "; cmd activity force-stop " + pkg, 15);
        for (int attempt = 0; attempt < 3; attempt++) {
            try { Thread.sleep(700); } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            }
            String pids = shell(ctx, "pidof " + pkg + "; ps -A -o PID,NAME | awk '$2==\"" + pkg + "\" || $2 ~ /^" + pkg.replace(".", "\\.") + ":/ {print $1}'", 10);
            if (pids == null || pids.trim().isEmpty()) {
                // End Task: cache dumpsys/ps basi harus dibuang agar
                // daftar Task tidak menampilkan app mati sebagai hidup.
                Apps.invalidateRamCache();
                return true;
            }
            // Masih hidup: bunuh PID + force-stop lagi + batasi standby.
            StringBuilder cmd = new StringBuilder();
            for (String pid : pids.trim().split("\\s+")) {
                if (pid.matches("[0-9]+")) cmd.append("kill -9 ").append(pid).append("; ");
            }
            cmd.append("am force-stop --user 0 ").append(pkg).append("; cmd activity force-stop ").append(pkg).append("; ");
            cmd.append("cmd activity set-standby-bucket ").append(pkg).append(" restricted");
            shell(ctx, cmd.toString(), 15);
        }
        String pids = shell(ctx, "pidof " + pkg + "; ps -A -o PID,NAME | awk '$2==\"" + pkg + "\" || $2 ~ /^" + pkg.replace(".", "\\.") + ":/ {print $1}'", 10);
        Apps.invalidateRamCache();
        return pids == null || pids.trim().isEmpty();
    }

    /** Batasi aplikasi agar tidak menyala ulang di background. */
    public static void restrictBackground(Context ctx, String pkg) {
        if (!fullControl(ctx) || pkg == null || !SAFE_PKG.matcher(pkg).matches()
                || isProtectedPkg(ctx, pkg)) return;
        shell(ctx, "cmd activity set-standby-bucket " + pkg + " restricted; "
                + "cmd appops set " + pkg + " RUN_IN_BACKGROUND ignore; "
                + "cmd appops set " + pkg + " RUN_ANY_IN_BACKGROUND ignore", 20);
    }

    /** Hemat bandwidth: batasi jaringan background semua aplikasi lain. */
    public static boolean setRestrictBackgroundNetwork(Context ctx, boolean on) {
        if (!fullControl(ctx)) return false;
        String out = shell(ctx, "cmd netpolicy set restrict-background "
                + (on ? "true" : "false") + "; echo RAMZY_OK", 20);
        return out != null && out.contains("RAMZY_OK");
    }

    /** Hapus paksa aplikasi bawaan untuk user ini (tanpa root via Shizuku,
     *  atau root). APK sistem tetap di partisi, bisa dipulihkan. */
    public static boolean uninstallForUser(Context ctx, String pkg) {
        if (!fullControl(ctx) || pkg == null || !SAFE_PKG.matcher(pkg).matches()
                || isProtectedPkg(ctx, pkg)) return false;
        String out = shell(ctx, "pm uninstall --user 0 " + pkg + "; echo RAMZY_DONE", 30);
        return out != null && out.contains("Success");
    }

    public static boolean restoreForUser(Context ctx, String pkg) {
        if (!fullControl(ctx) || pkg == null || !SAFE_PKG.matcher(pkg).matches()) return false;
        String out = shell(ctx, "cmd package install-existing --user 0 " + pkg
                + "; pm enable " + pkg + "; echo RAMZY_DONE", 30);
        return out != null && (out.contains("Success") || out.contains("installed for user"));
    }

    /** Hapus PERMANEN aplikasi sistem (root saja): backup APK ke
     *  /sdcard/RamzyBackup, remount, hapus folder APK, uninstall.
     *  Tanpa root Android melarang menghapus partisi sistem. */
    public static boolean permanentDeleteRoot(Context ctx, String pkg, String sourceDir) {
        if (!Boolean.TRUE.equals(rootCached) || pkg == null
                || !SAFE_PKG.matcher(pkg).matches() || isProtectedPkg(ctx, pkg)
                || sourceDir == null || !sourceDir.startsWith("/")) return false;
        // Kunci keras: hanya APK di subfolder partisi sistem, path bersih
        // tanpa spasi/metachar, kedalaman cukup agar rm -rf tidak menyapu
        // folder induk bersama (mis. /system/app).
        if (!sourceDir.matches("^/(system|product|vendor|system_ext|odm)/[A-Za-z0-9._/-]+\\.apk$")) return false;
        String dir = sourceDir.substring(0, sourceDir.lastIndexOf('/'));
        String[] parts = dir.split("/");
        if (parts.length < 4) return false; // minimal /system/app/<Folder>
        String backup = "/sdcard/RamzyBackup/" + pkg + ".apk";
        String cmd = "mkdir -p /sdcard/RamzyBackup && cp '" + sourceDir + "' '" + backup
                + "' && test -s '" + backup + "' || exit 1; "
                + "mount -o remount,rw / 2>/dev/null; mount -o remount,rw /system 2>/dev/null; "
                + "mount -o remount,rw /product 2>/dev/null; mount -o remount,rw /vendor 2>/dev/null; "
                + "am force-stop --user 0 " + pkg + "; "
                + "rm -rf '" + dir + "'; pm uninstall --user 0 " + pkg + "; "
                + "mount -o remount,ro /system 2>/dev/null; mount -o remount,ro /product 2>/dev/null; "
                + "mount -o remount,ro /vendor 2>/dev/null; mount -o remount,ro / 2>/dev/null; "
                + "test ! -e '" + sourceDir + "' && echo RAMZY_PERM_DONE";
        String out = shell(ctx, cmd, 60);
        return out != null && out.contains("RAMZY_PERM_DONE");
    }

    public static boolean hasRootNow() { return Boolean.TRUE.equals(rootCached); }

    public static String androidVersion() {
        return "Android " + Build.VERSION.RELEASE + " (API " + Build.VERSION.SDK_INT + ")";
    }
}
