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
                if (svc != null) return svc.exec(cmd);
            } catch (Throwable ignored) { }
            return null;
        }
        return null;
    }

    // UserService Shizuku (pengganti resmi newProcess yang dihapus di API 13).
    private static IPrivService privService;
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
                }
            };
            try {
                Shizuku.UserServiceArgs args = new Shizuku.UserServiceArgs(
                        new ComponentName(ctx.getPackageName(), PrivService.class.getName()))
                        .daemon(false)
                        .processNameSuffix("priv")
                        .debuggable(false)
                        .version(2);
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
        public boolean trimmedCaches;
        public boolean killedAll;
        public boolean cooledStandby;
        public boolean droppedKernelCaches;
        public String modeLabel;
    }

    /**
     * Boost & Pendingin Dual-Engine (100% berjalan di Root, Shizuku/ADB, maupun Non-Root murni):
     * - Root: force-stop + am kill-all + pm trim-caches + standby rare + drop_caches kernel
     * - Shizuku / ADB: force-stop + am kill-all + pm trim-caches + idle-maintenance + standby rare & appops
     * - Non-Root murni: 2-pass killBackgroundProcesses + bersihkan cache internal + GC + Cool Mode
     */
    public static BoostReport deepBoostAndCool(Context ctx, List<String> targets, boolean coolMode) {
        BoostReport rep = new BoostReport();
        List<String> safe = new ArrayList<>();
        if (targets != null) {
            for (String p : targets) {
                if (p != null && SAFE_PKG.matcher(p).matches() && !isProtectedPkg(ctx, p)) {
                    safe.add(p);
                }
            }
        }
        if (fullControl(ctx)) {
            rep.modeLabel = hasRoot() ? "Root" : "Shizuku / ADB";
            int stoppedCount = 0;
            // Batch per 18 aplikasi agar cepat & tidak pernah timeout di HP dengan banyak aplikasi.
            for (int i = 0; i < safe.size(); i += 18) {
                int end = Math.min(safe.size(), i + 18);
                StringBuilder batch = new StringBuilder();
                for (int j = i; j < end; j++) {
                    String p = safe.get(j);
                    batch.append("am send-trim-memory ").append(p).append(" COMPLETE 2>/dev/null; ");
                    batch.append("am force-stop --user 0 ").append(p).append(" 2>/dev/null; ");
                }
                batch.append("echo RAMZY_BATCH_OK");
                String bout = shell(ctx, batch.toString(), 12);
                if (bout != null && bout.contains("RAMZY_BATCH_OK")) {
                    stoppedCount += (end - i);
                }
            }
            StringBuilder post = new StringBuilder();
            post.append("am kill-all 2>/dev/null; ");
            post.append("pm trim-caches 4096M 2>/dev/null; ");
            post.append("cmd activity idle-maintenance 2>/dev/null; ");
            if (coolMode) {
                int cap = 0;
                for (String p : safe) {
                    post.append("am set-standby-bucket ").append(p).append(" rare 2>/dev/null; ");
                    post.append("cmd appops set ").append(p).append(" RUN_IN_BACKGROUND ignore 2>/dev/null; ");
                    if (++cap >= 25) break;
                }
                post.append("cmd power set-adaptive-power-saver-enabled true 2>/dev/null; ");
                post.append("cmd deviceidle step 2>/dev/null; ");
            }
            if (hasRoot()) {
                post.append("sync; echo 3 > /proc/sys/vm/drop_caches 2>/dev/null && echo RAMZY_DROPPED; ");
            }
            post.append("echo RAMZY_BOOST_OK");
            String out = shell(ctx, post.toString(), 20);
            if (stoppedCount > 0 || (out != null && out.contains("RAMZY_BOOST_OK"))) {
                rep.stopped = stoppedCount > 0 ? stoppedCount : safe.size();
                rep.trimmedCaches = true;
                rep.killedAll = true;
                rep.cooledStandby = coolMode;
                rep.droppedKernelCaches = out != null && out.contains("RAMZY_DROPPED");
                return rep;
            }
        }

        // Fallback Non-Root murni (tetap bekerja tanpa Shizuku & tanpa Root)
        rep.modeLabel = "Non-Root";
        ActivityManager am = (ActivityManager) ctx.getSystemService(Context.ACTIVITY_SERVICE);
        if (am != null) {
            for (String p : safe) {
                try { am.killBackgroundProcesses(p); } catch (Exception ignored) {}
            }
            try {
                List<ActivityManager.RunningAppProcessInfo> procs = am.getRunningAppProcesses();
                if (procs != null) {
                    for (ActivityManager.RunningAppProcessInfo pi : procs) {
                        if (pi.importance > ActivityManager.RunningAppProcessInfo.IMPORTANCE_VISIBLE && pi.pkgList != null) {
                            for (String pkg : pi.pkgList) {
                                if (!isProtectedPkg(ctx, pkg)) {
                                    try { am.killBackgroundProcesses(pkg); } catch (Exception ignored) {}
                                }
                            }
                        }
                    }
                }
            } catch (Exception ignored) {}
            try { Thread.sleep(250); } catch (InterruptedException ignored) {}
            for (String p : safe) {
                try { am.killBackgroundProcesses(p); } catch (Exception ignored) {}
            }
            rep.stopped = safe.size();
        }
        try {
            Tools.deleteRec(ctx.getCacheDir());
            if (ctx.getExternalCacheDir() != null) Tools.deleteRec(ctx.getExternalCacheDir());
            rep.trimmedCaches = true;
        } catch (Exception ignored) {}
        try {
            System.gc();
            Runtime.getRuntime().runFinalization();
        } catch (Exception ignored) {}
        rep.cooledStandby = coolMode;
        return rep;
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
            for (int i = 0; i < safe.size(); i += 18) {
                int end = Math.min(safe.size(), i + 18);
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
            if (done > 0) return done;
        }
        ActivityManager am = (ActivityManager) ctx.getSystemService(Context.ACTIVITY_SERVICE);
        if (am != null) {
            for (String p : safe) {
                try { am.killBackgroundProcesses(p); } catch (Exception ignored) {}
            }
        }
        return safe.size();
    }

    /** Bekukan aplikasi (pm disable-user): tidak bisa jalan sampai dicairkan. */
    public static boolean freeze(Context ctx, String pkg, boolean freeze) {
        if (!fullControl(ctx) || pkg == null || !SAFE_PKG.matcher(pkg).matches()) return false;
        String cmd = freeze
                ? "am force-stop " + pkg + "; pm disable-user --user 0 " + pkg + "; echo RAMZY_OK"
                : "pm enable " + pkg + "; echo RAMZY_OK";
        String out = shell(ctx, cmd, 20);
        return out != null && out.contains("RAMZY_OK");
    }

    /** Pangkas cache semua aplikasi (pm trim-caches). */
    public static boolean trimCaches(Context ctx) {
        if (!fullControl(ctx)) return false;
        String out = shell(ctx, "pm trim-caches 999999999999; echo RAMZY_OK", 30);
        return out != null && out.contains("RAMZY_OK");
    }

    /** Turunkan standby bucket (profil Ekstrem): batasi wakeup background. */
    public static void restrictStandby(Context ctx, List<String> pkgs) {
        if (!fullControl(ctx) || pkgs.isEmpty()) return;
        StringBuilder cmd = new StringBuilder();
        for (String pkg : pkgs) {
            if (SAFE_PKG.matcher(pkg).matches()) {
                cmd.append("cmd activity set-standby-bucket ").append(pkg).append(" restricted; ");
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
            return false;
        }
        shell(ctx, "am force-stop --user 0 " + pkg + "; cmd activity force-stop " + pkg, 15);
        for (int attempt = 0; attempt < 3; attempt++) {
            try { Thread.sleep(700); } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            }
            String pids = shell(ctx, "pidof " + pkg + "; ps -A -o PID,NAME | grep " + pkg, 10);
            if (pids == null || pids.trim().isEmpty()) return true;
            // Masih hidup: bunuh PID + force-stop lagi + batasi standby.
            StringBuilder cmd = new StringBuilder();
            for (String pid : pids.trim().split("\\s+")) {
                if (pid.matches("[0-9]+")) cmd.append("kill -9 ").append(pid).append("; ");
            }
            cmd.append("am force-stop --user 0 ").append(pkg).append("; cmd activity force-stop ").append(pkg).append("; ");
            cmd.append("cmd activity set-standby-bucket ").append(pkg).append(" restricted");
            shell(ctx, cmd.toString(), 15);
        }
        String pids = shell(ctx, "pidof " + pkg + "; ps -A -o PID,NAME | grep " + pkg, 10);
        return pids == null || pids.trim().isEmpty();
    }

    /** Batasi aplikasi agar tidak menyala ulang di background. */
    public static void restrictBackground(Context ctx, String pkg) {
        if (!fullControl(ctx) || pkg == null || !SAFE_PKG.matcher(pkg).matches()) return;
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
        return out != null && (out.contains("Success") || out.contains("RAMZY_DONE"));
    }

    public static boolean restoreForUser(Context ctx, String pkg) {
        if (!fullControl(ctx) || pkg == null || !SAFE_PKG.matcher(pkg).matches()) return false;
        String out = shell(ctx, "cmd package install-existing --user 0 " + pkg
                + "; pm enable " + pkg + "; echo RAMZY_DONE", 30);
        return out != null && out.contains("RAMZY_DONE");
    }

    /** Hapus PERMANEN aplikasi sistem (root saja): backup APK ke
     *  /sdcard/RamzyBackup, remount, hapus folder APK, uninstall.
     *  Tanpa root Android melarang menghapus partisi sistem. */
    public static boolean permanentDeleteRoot(Context ctx, String pkg, String sourceDir) {
        if (!Boolean.TRUE.equals(rootCached) || pkg == null
                || !SAFE_PKG.matcher(pkg).matches() || isProtectedPkg(ctx, pkg)
                || sourceDir == null || !sourceDir.startsWith("/")) return false;
        String dir = sourceDir.substring(0, sourceDir.lastIndexOf('/'));
        String cmd = "mkdir -p /sdcard/RamzyBackup; cp " + sourceDir
                + " /sdcard/RamzyBackup/" + pkg + ".apk; "
                + "mount -o remount,rw /; mount -o remount,rw /system; "
                + "mount -o remount,rw /product; mount -o remount,rw /vendor; "
                + "am force-stop --user 0 " + pkg + "; "
                + "rm -rf " + dir + "; pm uninstall --user 0 " + pkg
                + "; echo RAMZY_PERM_DONE";
        String out = shell(ctx, cmd, 60);
        return out != null && out.contains("RAMZY_PERM_DONE");
    }

    public static boolean hasRootNow() { return Boolean.TRUE.equals(rootCached); }

    public static String androidVersion() {
        return "Android " + Build.VERSION.RELEASE + " (API " + Build.VERSION.SDK_INT + ")";
    }

    // ---------- USB & Wireless Debugging + Mode Tanpa Wi-Fi ----------

    public static boolean isUsbAdbEnabled(Context ctx) {
        try {
            return android.provider.Settings.Global.getInt(
                    ctx.getContentResolver(), android.provider.Settings.Global.ADB_ENABLED, 0) == 1;
        } catch (Throwable t) { return false; }
    }

    public static boolean isWirelessAdbEnabled(Context ctx) {
        try {
            return android.provider.Settings.Global.getInt(
                    ctx.getContentResolver(), "adb_wifi_enabled", 0) == 1;
        } catch (Throwable t) { return false; }
    }

    public static String adbStartCommand(Context ctx) {
        String pkg = shizukuPackage(ctx);
        if (pkg == null) pkg = PKG_SHIZUKU;
        return "adb shell sh /sdcard/Android/data/" + pkg + "/start.sh";
    }

    public static boolean enablePersistentWirelessAdb(Context ctx) {
        if (!fullControl(ctx)) return false;
        String out = shell(ctx,
                "setprop persist.adb.tcp.port 5555; "
                        + "settings put global adb_wifi_enabled 1; "
                        + "echo RAMZY_OK", 15);
        return out != null && out.contains("RAMZY_OK");
    }

    // ---------- System Tweaks Selevel Root (Shell UID 2000 / su) ----------

    public static float getAnimScale(Context ctx) {
        try {
            return android.provider.Settings.Global.getFloat(
                    ctx.getContentResolver(),
                    android.provider.Settings.Global.WINDOW_ANIMATION_SCALE, 1f);
        } catch (Throwable t) { return 1f; }
    }

    public static boolean setAnimScale(Context ctx, float scale) {
        if (!fullControl(ctx)) return false;
        String s = String.valueOf(scale);
        String out = shell(ctx,
                "settings put global window_animation_scale " + s + "; "
                        + "settings put global transition_animation_scale " + s + "; "
                        + "settings put global animator_duration_scale " + s + "; "
                        + "echo RAMZY_OK", 15);
        return out != null && out.contains("RAMZY_OK");
    }

    public static boolean setFixedPerformanceMode(Context ctx, boolean on) {
        if (!fullControl(ctx) || Build.VERSION.SDK_INT < 30) return false;
        String out = shell(ctx,
                "cmd power set-fixed-performance-mode-enabled " + (on ? "true" : "false")
                        + "; echo RAMZY_OK", 15);
        return out != null && out.contains("RAMZY_OK");
    }

    public static boolean setCachedAppsFreezer(Context ctx, boolean on) {
        if (!fullControl(ctx)) return false;
        String out = shell(ctx,
                "settings put global cached_apps_freezer " + (on ? "enabled" : "disabled")
                        + "; echo RAMZY_OK", 15);
        return out != null && out.contains("RAMZY_OK");
    }

    public static boolean forceDeepDoze(Context ctx) {
        if (!fullControl(ctx)) return false;
        String out = shell(ctx, "dumpsys deviceidle force-idle; echo RAMZY_OK", 15);
        return out != null && out.contains("RAMZY_OK");
    }

    public static int compileSpeedProfileBatch(Context ctx, List<String> pkgs) {
        if (!fullControl(ctx) || pkgs == null || pkgs.isEmpty()) return 0;
        StringBuilder cmd = new StringBuilder();
        int count = 0;
        for (String p : pkgs) {
            if (p != null && SAFE_PKG.matcher(p).matches()) {
                cmd.append("cmd package compile -m speed-profile -f ").append(p).append("; ");
                count++;
            }
            if (count >= 12) break;
        }
        if (count == 0) return 0;
        cmd.append("echo RAMZY_OK");
        String out = shell(ctx, cmd.toString(), 45);
        return (out != null && out.contains("RAMZY_OK")) ? count : 0;
    }

    public static final class KernelTelemetry {
        public float batteryTempC = -1f;
        public int voltageMv = -1;
        public String thermalStatus = "—";
        public long zramOrigBytes = -1;
        public long zramCompBytes = -1;
    }

    public static KernelTelemetry readKernelTelemetry(Context ctx) {
        KernelTelemetry kt = new KernelTelemetry();
        if (!fullControl(ctx)) return kt;
        String out = shell(ctx,
                "dumpsys battery | grep -E 'temperature|voltage'; "
                        + "echo '---TH---'; dumpsys thermalservice | grep -iE 'Thermal Status|CurrentStatus' | head -n 3; "
                        + "echo '---ZR---'; cat /sys/block/zram0/mm_stat 2>/dev/null", 12);
        if (out == null) return kt;
        String sec = "BAT";
        for (String line : out.split("\n")) {
            String t = line.trim();
            if ("---TH---".equals(t)) { sec = "TH"; continue; }
            if ("---ZR---".equals(t)) { sec = "ZR"; continue; }
            if ("BAT".equals(sec)) {
                if (t.startsWith("temperature:")) {
                    try { kt.batteryTempC = Integer.parseInt(t.replaceAll("[^0-9-]", "")) / 10f; }
                    catch (Exception ignored) {}
                } else if (t.startsWith("voltage:")) {
                    try { kt.voltageMv = Integer.parseInt(t.replaceAll("[^0-9]", "")); }
                    catch (Exception ignored) {}
                }
            } else if ("TH".equals(sec)) {
                if (!t.isEmpty() && "—".equals(kt.thermalStatus)) {
                    kt.thermalStatus = t.replaceFirst(".*:\\s*", "");
                }
            } else if ("ZR".equals(sec) && !t.isEmpty()) {
                String[] parts = t.split("\\s+");
                if (parts.length >= 2) {
                    try {
                        kt.zramOrigBytes = Long.parseLong(parts[0]);
                        kt.zramCompBytes = Long.parseLong(parts[1]);
                    } catch (Exception ignored) {}
                }
            }
        }
        return kt;
    }
}
