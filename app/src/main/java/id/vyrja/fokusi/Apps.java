package id.vyrja.fokusi;

import android.app.ActivityManager;
import android.app.usage.UsageEvents;
import android.app.usage.UsageStats;
import android.app.usage.UsageStatsManager;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.pm.ApplicationInfo;
import android.content.pm.PackageInfo;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.content.pm.ServiceInfo;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.drawable.BitmapDrawable;
import android.graphics.drawable.Drawable;
import android.os.Build;
import android.provider.Settings;
import android.util.LruCache;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Data aplikasi terpasang, RAM per-proses, heuristik keamanan, deteksi foreground. */
public final class Apps {

    private static final long CACHE_TTL_MS = 60_000L;
    private static final Object CACHE_LOCK = new Object();
    private static List<App> cachedApps = null;
    private static long cachedAtMs = 0L;

    // Cache ikon terbatas BYTES (maks 4 MB), bukan jumlah: ikon launcher
    // full-size (192-512px) tidak lagi menumpuk di RAM Ramzy sendiri.
    // Ikon diturunkan ke maks 128px (cukup untuk baris 42dp di layar padat).
    private static final int ICON_MAX_PX = 128;
    private static final LruCache<String, Drawable> ICON_CACHE =
            new LruCache<String, Drawable>(4 * 1024) {
                @Override protected int sizeOf(String key, Drawable d) {
                    if (d instanceof BitmapDrawable) {
                        Bitmap b = ((BitmapDrawable) d).getBitmap();
                        if (b != null) return Math.max(1, b.getByteCount() / 1024);
                    }
                    return 64;
                }
            };

    /** Lepas sebagian/semua ikon saat sistem menekan memori (onTrimMemory). */
    public static void trimIconCache(int level) {
        if (level >= android.content.ComponentCallbacks2.TRIM_MEMORY_RUNNING_LOW) {
            ICON_CACHE.evictAll();
        } else if (level >= android.content.ComponentCallbacks2.TRIM_MEMORY_RUNNING_MODERATE) {
            ICON_CACHE.trimToSize(2 * 1024);
        }
    }

    private static Drawable downsampleIcon(Context ctx, Drawable d) {
        try {
            int w = d.getIntrinsicWidth(), h = d.getIntrinsicHeight();
            if (w <= 0 || h <= 0) { w = ICON_MAX_PX; h = ICON_MAX_PX; }
            float scale = Math.min(1f, (float) ICON_MAX_PX / Math.max(w, h));
            int tw = Math.max(1, Math.round(w * scale));
            int th = Math.max(1, Math.round(h * scale));
            Bitmap bmp = Bitmap.createBitmap(tw, th, Bitmap.Config.ARGB_8888);
            Canvas canvas = new Canvas(bmp);
            d.setBounds(0, 0, tw, th);
            d.draw(canvas);
            return new BitmapDrawable(ctx.getResources(), bmp);
        } catch (Throwable e) {
            return d;
        }
    }

    public static final class App {
        public String pkg;
        public String label;
        public boolean system;
        public boolean game;
        public boolean hasLauncher;
        public boolean enabled = true;
        public long ramKb = -1;      // -1 = tidak diketahui
        public boolean running;
        public int riskScore;
        public List<String> riskReasons = new ArrayList<>();
        public String installSource;

        public Drawable cachedIcon() {
            return pkg == null ? null : ICON_CACHE.get(pkg);
        }

        public Drawable icon(Context ctx) {
            if (pkg == null) return null;
            Drawable cached = ICON_CACHE.get(pkg);
            if (cached != null) return cached;
            try {
                Drawable d = ctx.getApplicationContext().getPackageManager().getApplicationIcon(pkg);
                if (d != null) {
                    d = downsampleIcon(ctx.getApplicationContext(), d);
                    ICON_CACHE.put(pkg, d);
                }
                return d;
            } catch (Throwable e) {
                return null;
            }
        }

        public App copyMeta() {
            App c = new App();
            c.pkg = this.pkg;
            c.label = this.label;
            c.system = this.system;
            c.game = this.game;
            c.hasLauncher = this.hasLauncher;
            c.enabled = this.enabled;
            c.ramKb = this.ramKb;
            c.running = this.running;
            c.riskScore = this.riskScore;
            if (!this.riskReasons.isEmpty()) c.riskReasons.addAll(this.riskReasons);
            c.installSource = this.installSource;
            return c;
        }

        public boolean suspicious() { return riskScore >= 4; }
    }

    private Apps() {}

    // ---------- Daftar aplikasi (cepat + cache) ----------

    public static void invalidateCache() {
        synchronized (CACHE_LOCK) {
            cachedApps = null;
            cachedAtMs = 0L;
        }
    }

    public static boolean isCacheFresh(long maxAgeMs) {
        synchronized (CACHE_LOCK) {
            return cachedApps != null && (System.currentTimeMillis() - cachedAtMs) < maxAgeMs;
        }
    }

    /** Ambil daftar aplikasi dari cache bila masih segar, jika tidak muat ulang. */
    public static List<App> loadAllCached(Context ctx, boolean forceRefresh) {
        return loadAllCached(ctx, forceRefresh, CACHE_TTL_MS);
    }

    /** Varian TTL khusus: jalur boost memakai 5 menit agar tidak memuat
     *  ulang daftar aplikasi penuh tiap boost berkala (v4.19.2). */
    public static List<App> loadAllCached(Context ctx, boolean forceRefresh, long ttlMs) {
        long now = System.currentTimeMillis();
        synchronized (CACHE_LOCK) {
            if (!forceRefresh && cachedApps != null && (now - cachedAtMs) < ttlMs) {
                List<App> copy = new ArrayList<>(cachedApps.size());
                for (App a : cachedApps) copy.add(a.copyMeta());
                return copy;
            }
        }
        List<App> fresh = loadAll(ctx);
        synchronized (CACHE_LOCK) {
            cachedApps = fresh;
            cachedAtMs = System.currentTimeMillis();
            List<App> copy = new ArrayList<>(fresh.size());
            for (App a : fresh) copy.add(a.copyMeta());
            return copy;
        }
    }

    /**
     * Muat semua aplikasi terpasang dengan hanya 2 panggilan IPC utama:
     * 1) queryIntentActivities(LAUNCHER) -> HashSet O(1)
     * 2) getInstalledApplications(0) tanpa GET_META_DATA yang boros RAM.
     */
    public static List<App> loadAll(Context ctx) {
        PackageManager pm = ctx.getPackageManager();
        Set<String> launchers = new HashSet<>();
        try {
            Intent main = new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER);
            List<ResolveInfo> ris = pm.queryIntentActivities(main, 0);
            if (ris != null) {
                for (ResolveInfo ri : ris) {
                    if (ri != null && ri.activityInfo != null && ri.activityInfo.packageName != null) {
                        launchers.add(ri.activityInfo.packageName);
                    }
                }
            }
        } catch (Throwable ignored) { }

        List<ApplicationInfo> infos;
        try {
            infos = pm.getInstalledApplications(0);
        } catch (Throwable e) {
            return new ArrayList<>();
        }
        if (infos == null) return new ArrayList<>();

        List<App> out = new ArrayList<>(infos.size());
        for (ApplicationInfo ai : infos) {
            if (ai == null || ai.packageName == null) continue;
            App a = new App();
            a.pkg = ai.packageName;
            try {
                CharSequence lbl = ai.loadLabel(pm);
                a.label = (lbl != null && lbl.length() > 0) ? lbl.toString() : ai.packageName;
            } catch (Throwable ignored) {
                a.label = ai.packageName;
            }
            a.system = (ai.flags & (ApplicationInfo.FLAG_SYSTEM
                    | ApplicationInfo.FLAG_UPDATED_SYSTEM_APP)) != 0;
            a.game = ai.category == ApplicationInfo.CATEGORY_GAME
                    || (Build.VERSION.SDK_INT < 26 && (ai.flags & ApplicationInfo.FLAG_IS_GAME) != 0);
            a.hasLauncher = launchers.contains(ai.packageName);
            a.enabled = ai.enabled;
            out.add(a);
        }
        return out;
    }

    public static Map<String, App> byPkg(List<App> apps) {
        Map<String, App> m = new HashMap<>();
        for (App a : apps) m.put(a.pkg, a);
        return m;
    }

    // ---------- RAM per aplikasi (dumpsys meminfo ringkas + fallback aman) ----------

    private static final Pattern PSS_LINE =
            Pattern.compile("^\\s*([0-9,]+)K:\\s+(\\S+)\\s+\\(pid\\s+\\d+");

    /**
     * Parse bagian "Total PSS by process:" dari `dumpsys meminfo`.
     * Proses turunan (pkg:remote) diagregasi ke paket induknya.
     */
    public static Map<String, Long> parseMeminfo(String dumpsys) {
        Map<String, Long> map = new HashMap<>();
        if (dumpsys == null || dumpsys.isEmpty()) return map;
        boolean inSection = false;
        int parsed = 0;
        // Iterasi baris tanpa split(): tidak mengalokasikan array ribuan String.
        int pos = 0;
        while (pos < dumpsys.length()) {
            int nl = dumpsys.indexOf('\n', pos);
            String line = nl < 0 ? dumpsys.substring(pos) : dumpsys.substring(pos, nl);
            pos = nl < 0 ? dumpsys.length() : nl + 1;
            if (line.contains("Total PSS by process:")) {
                inSection = true;
                continue;
            }
            if (inSection) {
                if (line.trim().isEmpty()) break;
                Matcher m = PSS_LINE.matcher(line);
                if (m.find()) {
                    try {
                        long kb = Long.parseLong(m.group(1).replace(",", ""));
                        String proc = m.group(2);
                        String pkg = proc.contains(":") ? proc.substring(0, proc.indexOf(':')) : proc;
                        Long prev = map.get(pkg);
                        map.put(pkg, (prev == null ? 0L : prev) + kb);
                        parsed++;
                    } catch (NumberFormatException ignored) { }
                }
                if (parsed > 1000) break;
            }
        }
        return map;
    }

    /**
     * Isi ramKb/running secara ringan & aman:
     * - Dengan Shizuku/Root: saring hanya bagian "Total PSS by process:" lewat sed
     *   agar output shell hanya beberapa KB (bukan megabytes) dan timeout 10 detik.
     * - Tanpa akses penuh: fallback ringan via ActivityManager.
     * @return true HANYA bila ada data proses NON-Ramzy (v4.19.4). Di
     *         Android modern Non-Root hanya melihat Ramzy sendiri; itu
     *         bukan data RAM per-app dan tidak boleh jadi haveRam=true
     *         (boost manual dulu menyapu semua app launcher karenanya).
     */
    // Cache hasil dumpsys meminfo 20 detik (v4.19.3): refresh Task 4 detik
    // tidak lagi memanggil dumpsys tiap tick; boost meng-invalidate cache.
    private static Map<String, Long> ramCache = null;
    private static long ramCacheAtMs = 0L;
    // Cache keep-set shell (media playing + VPN aktif) 20 detik (v4.19.4).
    private static Set<String> shellKeepCache = null;
    private static long shellKeepCacheAtMs = 0L;

    public static void invalidateRamCache() {
        synchronized (CACHE_LOCK) {
            ramCache = null; ramCacheAtMs = 0L;
            lightRamCache = null; lightRamCacheAtMs = 0L;
            shellKeepCache = null; shellKeepCacheAtMs = 0L;
        }
    }

    public static boolean fillRam(Context ctx, List<App> apps) {
        if (apps == null || apps.isEmpty()) return false;
        Map<String, Long> mem = null;
        synchronized (CACHE_LOCK) {
            if (ramCache != null && System.currentTimeMillis() - ramCacheAtMs < 20_000L) {
                mem = new HashMap<>(ramCache);
            }
        }
        if (mem == null) {
            mem = fillRamUncached(ctx);
            if (!mem.isEmpty()) {
                synchronized (CACHE_LOCK) {
                    ramCache = new HashMap<>(mem);
                    ramCacheAtMs = System.currentTimeMillis();
                }
            }
        }
        if (mem.isEmpty()) return false;
        String self = ctx.getPackageName();
        boolean anyNonSelf = false;
        for (App a : apps) {
            Long kb = mem.get(a.pkg);
            if (kb != null) {
                a.ramKb = kb;
                a.running = true;
                if (!a.pkg.equals(self)) anyNonSelf = true;
            } else {
                a.ramKb = -1;
                a.running = false;
            }
        }
        return anyNonSelf;
    }

    // Cache ps ringan 10 detik: Smart Guard/charge/berkala yang berdekatan
    // tidak memanggil shell berulang; BoostEngine meng-invalidate sesudah boost.
    private static Map<String, Long> lightRamCache = null;
    private static long lightRamCacheAtMs = 0L;

    /**
     * Parse output `ps -A -o RSS,NAME` (toybox Android): baris header
     * "RSS NAME", lalu "<rssKb> <processName>". Proses turunan pkg:remote
     * diagregasi ke paket induk. Nama tanpa titik (kernel/init/shell) dibuang.
     * RSS melebihkan PSS (memori bersama dihitung penuh), jadi pemanggil
     * WAJIB memakai threshold tinggi (>=140MB di BoostEngine).
     */
    public static Map<String, Long> parsePsRss(String psOut) {
        Map<String, Long> map = new HashMap<>();
        if (psOut == null || psOut.isEmpty()) return map;
        int pos = 0;
        while (pos < psOut.length()) {
            int nl = psOut.indexOf('\n', pos);
            String line = nl < 0 ? psOut.substring(pos) : psOut.substring(pos, nl);
            pos = nl < 0 ? psOut.length() : nl + 1;
            String t = line.trim();
            if (t.isEmpty()) continue;
            int sp = t.indexOf(' ');
            if (sp <= 0) continue;
            String rssStr = t.substring(0, sp).trim();
            String name = t.substring(sp + 1).trim();
            int sp2 = name.indexOf(' ');
            if (sp2 > 0) name = name.substring(0, sp2);
            if (name.isEmpty() || name.startsWith("[")) continue;
            long rssKb;
            try { rssKb = Long.parseLong(rssStr); }
            catch (NumberFormatException e) { continue; } // header RSS
            if (rssKb <= 0) continue;
            String pkg = name.contains(":") ? name.substring(0, name.indexOf(':')) : name;
            if (!pkg.contains(".")) continue;
            Long prev = map.get(pkg);
            map.put(pkg, (prev == null ? 0L : prev) + rssKb);
        }
        return map;
    }

    /**
     * Isi RAM per aplikasi untuk boost RINGAN (v4.19.3): SATU panggilan shell
     * murah `ps -A -o RSS,NAME` via Shizuku/root. Cara lama
     * getRunningAppProcesses di Android 15 hanya melihat proses Ramzy
     * sendiri sehingga target selalu 0 (no-op). Tanpa Shizuku/root fungsi
     * ini jujur mengembalikan false (0 target) — tidak menebak.
     * @return true hanya bila ada data proses NON-Ramzy yang dikenal.
     */
    public static boolean fillRamLight(Context ctx, List<App> apps) {
        if (apps == null || apps.isEmpty()) return false;
        for (App a : apps) { a.ramKb = -1; a.running = false; }
        if (!Priv.fullControl(ctx)) return false;
        Map<String, Long> mem = null;
        synchronized (CACHE_LOCK) {
            if (lightRamCache != null
                    && System.currentTimeMillis() - lightRamCacheAtMs < 10_000L) {
                mem = new HashMap<>(lightRamCache);
            }
        }
        if (mem == null) {
            String out = Priv.shell(ctx, "ps -A -o RSS,NAME 2>/dev/null", 6);
            mem = parsePsRss(out);
            if (!mem.isEmpty()) {
                synchronized (CACHE_LOCK) {
                    lightRamCache = new HashMap<>(mem);
                    lightRamCacheAtMs = System.currentTimeMillis();
                }
            }
        }
        if (mem.isEmpty()) return false;
        String self = ctx.getPackageName();
        boolean anyNonSelf = false;
        for (App a : apps) {
            Long kb = mem.get(a.pkg);
            if (kb != null) {
                a.ramKb = kb;
                a.running = true;
                if (!a.pkg.equals(self)) anyNonSelf = true;
            }
        }
        return anyNonSelf;
    }

    private static Map<String, Long> fillRamUncached(Context ctx) {
        Map<String, Long> mem = new HashMap<>();
        if (Priv.fullControl(ctx)) {
            String out = Priv.shell(ctx,
                    "dumpsys meminfo 2>/dev/null | sed -n '/Total PSS by process:/,/^$/p'", 10);
            if (out != null && !out.isEmpty()) {
                mem = parseMeminfo(out);
            }
        }
        if (mem.isEmpty()) {
            // Fallback cepat & aman untuk Non-Root (hanya proses yang terlihat OS).
            try {
                ActivityManager am = (ActivityManager) ctx.getSystemService(Context.ACTIVITY_SERVICE);
                if (am != null) {
                    List<ActivityManager.RunningAppProcessInfo> procs = am.getRunningAppProcesses();
                    if (procs != null && !procs.isEmpty()) {
                        int count = Math.min(procs.size(), 60);
                        int[] pids = new int[count];
                        for (int i = 0; i < count; i++) pids[i] = procs.get(i).pid;
                        android.os.Debug.MemoryInfo[] mis = am.getProcessMemoryInfo(pids);
                        if (mis != null) {
                            for (int i = 0; i < count && i < mis.length; i++) {
                                long kb = mis[i] != null ? mis[i].getTotalPss() : 0L;
                                String[] pkgs = procs.get(i).pkgList;
                                if (pkgs != null && kb > 0) {
                                    for (String p : pkgs) {
                                        Long prev = mem.get(p);
                                        mem.put(p, (prev == null ? 0L : prev) + kb);
                                    }
                                }
                            }
                        }
                    }
                }
            } catch (Throwable ignored) { }
        }
        return mem;
    }

    public static void sortByRam(List<App> apps) {
        Collections.sort(apps, new Comparator<App>() {
            @Override public int compare(App x, App y) {
                if (x.ramKb != y.ramKb) return Long.compare(y.ramKb, x.ramKb);
                return x.label.compareToIgnoreCase(y.label);
            }
        });
    }

    // ---------- Heuristik keamanan ----------

    private static final Set<String> TRUSTED_STORES = new HashSet<>();
    static {
        TRUSTED_STORES.add("com.android.vending");            // Play Store
        TRUSTED_STORES.add("com.sec.android.app.samsungapps");
        TRUSTED_STORES.add("com.xiaomi.mipicks");
        TRUSTED_STORES.add("com.huawei.appmarket");
        TRUSTED_STORES.add("com.oppo.market");
        TRUSTED_STORES.add("com.bbk.appstore");
        TRUSTED_STORES.add("com.amazon.venezia");
        TRUSTED_STORES.add("org.fdroid.fdroid");               // F-Droid
        TRUSTED_STORES.add("com.aurora.store");                // Aurora Store
        TRUSTED_STORES.add("dev.imranr.obtainium");            // Obtainium
        TRUSTED_STORES.add("com.looker.droidify");             // Droid-ify
        TRUSTED_STORES.add("org.gdroid.gdroid");
    }

    /** Skor risiko aplikasi non-sistem. Berat: thread latar. */
    public static void scoreRisk(Context ctx, App a) {
        a.riskScore = 0;
        a.riskReasons.clear();
        if (a.system || a.pkg.equals(ctx.getPackageName())
                || a.pkg.equals(Priv.PKG_SHIZUKU) || a.pkg.equals(Priv.PKG_SHIZUKU_PLUS)
                || Priv.isProtectedPkg(ctx, a.pkg)) return;
        PackageManager pm = ctx.getPackageManager();

        // Sumber instalasi
        String src = null;
        try {
            if (Build.VERSION.SDK_INT >= 30) {
                src = pm.getInstallSourceInfo(a.pkg).getInstallingPackageName();
            } else {
                src = pm.getInstallerPackageName(a.pkg);
            }
        } catch (Exception ignored) { }
        a.installSource = src;
        if (src == null || !TRUSTED_STORES.contains(src)) {
            a.riskScore += 2;
            a.riskReasons.add("Sideloaded / di luar toko resmi");
        }

        if (!a.hasLauncher) {
            a.riskScore += 2;
            a.riskReasons.add("Tanpa ikon launcher (tersembunyi)");
        }

        Set<String> perms = new HashSet<>();
        boolean accessibility = false;
        try {
            PackageInfo pi = pm.getPackageInfo(a.pkg,
                    PackageManager.GET_PERMISSIONS | PackageManager.GET_SERVICES);
            if (pi.requestedPermissions != null) {
                Collections.addAll(perms, pi.requestedPermissions);
            }
            if (pi.services != null) {
                for (ServiceInfo si : pi.services) {
                    if ("android.permission.BIND_ACCESSIBILITY_SERVICE".equals(si.permission)) {
                        accessibility = true;
                        break;
                    }
                }
            }
        } catch (Exception ignored) { }

        boolean overlay = perms.contains("android.permission.SYSTEM_ALERT_WINDOW");
        if (overlay && accessibility) {
            a.riskScore += 3;
            a.riskReasons.add("Overlay + Accessibility (kombinasi berisiko)");
        } else if (accessibility) {
            a.riskScore += 1;
            a.riskReasons.add("Meminta Accessibility Service");
        } else if (overlay) {
            a.riskScore += 1;
            a.riskReasons.add("Bisa tampil di atas aplikasi lain");
        }
        if (perms.contains("android.permission.REQUEST_INSTALL_PACKAGES")) {
            a.riskScore += 1;
            a.riskReasons.add("Bisa menginstal aplikasi lain");
        }
        if ((perms.contains("android.permission.READ_SMS")
                || perms.contains("android.permission.READ_CALL_LOG"))
                && perms.contains("android.permission.INTERNET")) {
            a.riskScore += 1;
            a.riskReasons.add("Akses SMS/log panggilan + internet");
        }
        if (a.running && !a.hasLauncher && a.ramKb > 250 * 1024) {
            a.riskScore += 2;
            a.riskReasons.add("Berjalan diam-diam, RAM besar (" + Ram.mb(a.ramKb) + ")");
        } else if (a.running && a.ramKb > 500 * 1024) {
            a.riskScore += 1;
            a.riskReasons.add("Konsumsi RAM sangat besar di background");
        }
    }

    // ---------- Foreground & perlindungan ----------

    public static boolean hasUsageAccess(Context ctx) {
        try {
            UsageStatsManager usm = (UsageStatsManager) ctx.getSystemService(Context.USAGE_STATS_SERVICE);
            if (usm == null) return false;
            long now = System.currentTimeMillis();
            List<UsageStats> stats = usm.queryUsageStats(
                    UsageStatsManager.INTERVAL_DAILY, now - 60_000, now);
            return stats != null && !stats.isEmpty();
        } catch (Exception e) { return false; }
    }

    /**
     * Paket aplikasi yang sedang di foreground (null bila tidak diketahui).
     * Jendela query 30 menit: ambil resume TERAKHIR yang belum diikuti
     * pause/stop/background untuk paket yang sama.
     * v4.19.4 (KRITIS fallback basi):
     * - Type 7 USER_INTERACTION dan 8 SHORTCUT_INVOCATION BUKAN
     *   resume/pause (dulu diperlakukan begitu: shortcut app latar bisa
     *   dianggap foreground, interaksi bisa menandai pause palsu).
     * - Fallback getLastTimeUsed HANYA untuk paket yang TIDAK punya
     *   event pause/background/stop di jendela ini. Paket yang sudah
     *   pause tidak boleh bangkit lagi jadi "foreground" dari statistik
     *   basi — itu membuat boost otomatis fail-open ke app yang salah.
     * Pemanggil otomatis WAJIB fail-closed bila hasilnya null.
     */
    public static String foregroundPkg(Context ctx) {
        try {
            UsageStatsManager usm = (UsageStatsManager) ctx.getSystemService(Context.USAGE_STATS_SERVICE);
            if (usm == null) return null;
            long now = System.currentTimeMillis();
            long from = now - 30 * 60_000L;
            Map<String, Long> resumedAt = new HashMap<>();
            Map<String, Long> pausedAt = new HashMap<>();
            UsageEvents events = usm.queryEvents(from, now);
            if (events != null) {
                UsageEvents.Event e = new UsageEvents.Event();
                while (events.hasNextEvent()) {
                    events.getNextEvent(e);
                    String pkg = e.getPackageName();
                    if (pkg == null) continue;
                    int type = e.getEventType();
                    long ts = e.getTimeStamp();
                    // ACTIVITY_RESUMED == MOVE_TO_FOREGROUND (1),
                    // ACTIVITY_PAUSED == MOVE_TO_BACKGROUND (2).
                    // Per-CLASS (v4.19.5): splash pause -> main resume ->
                    // splash stop tidak boleh membuang paket; yang pause
                    // hanya activity itu, main tetap foreground.
                    String cls = e.getClassName();
                    String key = pkg + "/" + (cls == null ? "" : cls);
                    if (type == UsageEvents.Event.ACTIVITY_RESUMED) {
                        Long prev = resumedAt.get(key);
                        if (prev == null || ts > prev) resumedAt.put(key, ts);
                    } else if (type == UsageEvents.Event.ACTIVITY_PAUSED
                            || type == UsageEvents.Event.ACTIVITY_STOPPED) {
                        Long prev = pausedAt.get(key);
                        if (prev == null || ts > prev) pausedAt.put(key, ts);
                        Long prevPkg = pausedAt.get(pkg);
                        if (prevPkg == null || ts > prevPkg) pausedAt.put(pkg, ts);
                    }
                    // Type lain (7 USER_INTERACTION, 8 SHORTCUT_INVOCATION,
                    // dsb) sengaja diabaikan: bukan bukti fg/bg.
                }
                String best = null;
                long bestTs = 0;
                for (Map.Entry<String, Long> en : resumedAt.entrySet()) {
                    Long paused = pausedAt.get(en.getKey());
                    if (paused != null && paused >= en.getValue()) continue;
                    if (en.getValue() > bestTs) {
                        bestTs = en.getValue();
                        String key = en.getKey();
                        int slash = key.indexOf('/');
                        best = slash > 0 ? key.substring(0, slash) : key;
                    }
                }
                if (best != null) return best;
            }
            // Fallback statistik: hanya paket tanpa pause sama sekali di
            // jendela ini dan lastTimeUsed di dalam jendela.
            List<UsageStats> stats = usm.queryUsageStats(
                    UsageStatsManager.INTERVAL_DAILY, from, now);
            if (stats != null) {
                String best = null;
                long bestTs = 0;
                for (UsageStats u : stats) {
                    if (u == null || u.getPackageName() == null) continue;
                    if (pausedAt.containsKey(u.getPackageName())) continue;
                    long ts = u.getLastTimeUsed();
                    if (ts >= from && ts > bestTs) {
                        bestTs = ts;
                        best = u.getPackageName();
                    }
                }
                return best;
            }
            return null;
        } catch (Exception e) { return null; }
    }

    /**
     * Paket yang TIDAK BOLEH disentuh saat boost/fokus:
     * Ramzy sendiri, Shizuku/Shizuku+/Shizuku-Next, keyboard aktif, launcher aktif,
     * SMS/dialer default, whitelist pengguna, dan aplikasi foreground aktif.
     */
    public static Set<String> protectedPkgs(Context ctx, Prefs prefs, String activeFocusPkg) {
        Set<String> keep = new HashSet<>();
        keep.add(ctx.getPackageName());
        keep.add(Priv.PKG_SHIZUKU);
        String shizukuPkg = Priv.shizukuPackage(ctx);
        if (shizukuPkg != null) keep.add(shizukuPkg);
        keep.add(Priv.PKG_SHIZUKU_PLUS);
        if (prefs != null) keep.addAll(prefs.whitelist());
        if (activeFocusPkg != null) keep.add(activeFocusPkg);

        try {
            String ime = Settings.Secure.getString(ctx.getContentResolver(),
                    Settings.Secure.DEFAULT_INPUT_METHOD);
            if (ime != null && ime.contains("/")) keep.add(ime.substring(0, ime.indexOf('/')));
        } catch (Exception ignored) { }

        try {
            Intent home = new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME);
            ResolveInfo ri = ctx.getPackageManager().resolveActivity(home, PackageManager.MATCH_DEFAULT_ONLY);
            if (ri != null && ri.activityInfo != null) keep.add(ri.activityInfo.packageName);
        } catch (Exception ignored) { }

        try {
            String sms = android.provider.Telephony.Sms.getDefaultSmsPackage(ctx);
            if (sms != null) keep.add(sms);
        } catch (Exception ignored) { }
        try {
            android.telecom.TelecomManager tm = (android.telecom.TelecomManager)
                    ctx.getSystemService(Context.TELECOM_SERVICE);
            if (tm != null && tm.getDefaultDialerPackage() != null) {
                keep.add(tm.getDefaultDialerPackage());
            }
        } catch (Exception ignored) { }

        // VPN always-on: jangan putus tunnel pengguna.
        try {
            String vpn = Settings.Secure.getString(ctx.getContentResolver(),
                    "always_on_vpn_app");
            if (vpn != null && !vpn.isEmpty()) keep.add(vpn);
        } catch (Exception ignored) { }
        // VPN yang SEDANG aktif (bukan hanya always-on) via
        // ConnectivityManager TRANSPORT_VPN -> ownerUid -> paket.
        addActiveVpnPkgs(ctx, keep);

        // Accessibility aktif + notification listener aktif: layanan yang
        // sedang dipakai pengguna, jangan dimatikan boost.
        addComponentPkgs(keep, Settings.Secure.getString(ctx.getContentResolver(),
                Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES));
        addComponentPkgs(keep, Settings.Secure.getString(ctx.getContentResolver(),
                "enabled_notification_listeners"));

        // Sesi media aktif via listener (bila izin ada; ditolak = diam).
        try {
            android.media.session.MediaSessionManager msm =
                    (android.media.session.MediaSessionManager)
                            ctx.getSystemService(Context.MEDIA_SESSION_SERVICE);
            if (msm != null) {
                List<android.media.session.MediaController> sessions =
                        msm.getActiveSessions(null);
                if (sessions != null) {
                    for (android.media.session.MediaController mc : sessions) {
                        if (mc != null && mc.getPackageName() != null) {
                            keep.add(mc.getPackageName());
                        }
                    }
                }
            }
        } catch (Throwable ignored) { }

        // Keep-set nyata via shell (v4.19.4): media PLAYING dari
        // `dumpsys media_session` + VPN aktif dari `dumpsys connectivity`
        // saat fullControl. getActiveSessions(null) di atas biasanya
        // ditolak tanpa akses notification listener, jadi shell inilah
        // jalur nyatanya. Gagal deteksi = diam aman (set kosong).
        keep.addAll(shellKeepPkgs(ctx));

        return keep;
    }

    /** VPN aktif via ConnectivityManager (TRANSPORT_VPN). Tanpa izin
     *  ACCESS_NETWORK_STATE sebagian OEM melempar SecurityException:
     *  ditangkap diam, jalur shell di shellKeepPkgs yang menutupinya. */
    private static void addActiveVpnPkgs(Context ctx, Set<String> keep) {
        try {
            android.net.ConnectivityManager cm = (android.net.ConnectivityManager)
                    ctx.getSystemService(Context.CONNECTIVITY_SERVICE);
            if (cm == null) return;
            android.net.Network[] nets = cm.getAllNetworks();
            if (nets == null) return;
            for (android.net.Network n : nets) {
                try {
                    android.net.NetworkCapabilities caps =
                            cm.getNetworkCapabilities(n);
                    if (caps == null || !caps.hasTransport(
                            android.net.NetworkCapabilities.TRANSPORT_VPN)) {
                        continue;
                    }
                    if (Build.VERSION.SDK_INT >= 29) {
                        int uid = caps.getOwnerUid();
                        if (uid > 0) {
                            String[] pkgs = ctx.getPackageManager()
                                    .getPackagesForUid(uid);
                            if (pkgs != null) {
                                for (String p : pkgs) {
                                    if (p != null) keep.add(p);
                                }
                            }
                        }
                    }
                } catch (Throwable ignored) { }
            }
        } catch (Throwable ignored) { }
    }

    private static final Pattern MEDIA_PKG_LINE =
            Pattern.compile("(?:^|\\s)package=([a-zA-Z][a-zA-Z0-9_]*(?:\\.[a-zA-Z0-9_]+)+)");
    private static final Pattern MEDIA_SESSION_RECORD =
            Pattern.compile("SessionRecord\\{[^}]*?\\s([a-zA-Z][a-zA-Z0-9_]*(?:\\.[a-zA-Z0-9_]+)+)/");
    private static final Pattern VPN_OWNER_UID =
            Pattern.compile("(?i)ownerUid[:=]\\s*(\\d+)");
    private static final Pattern VPN_PKG_LINE =
            Pattern.compile("(?i)(?:vpnPackage|package)=([a-zA-Z][a-zA-Z0-9_]*(?:\\.[a-zA-Z0-9_]+)+)");

    /** Parse paket sesi media yang PLAYING (PlaybackState state=3)
     *  dari output `dumpsys media_session` (sudah disaring grep). */
    static Set<String> parsePlayingMediaPkgs(String dumpsys) {
        Set<String> out = new HashSet<>();
        if (dumpsys == null || dumpsys.isEmpty()) return out;
        String current = null;
        int pos = 0;
        while (pos < dumpsys.length()) {
            int nl = dumpsys.indexOf('\n', pos);
            String line = nl < 0 ? dumpsys.substring(pos) : dumpsys.substring(pos, nl);
            pos = nl < 0 ? dumpsys.length() : nl + 1;
            Matcher rec = MEDIA_SESSION_RECORD.matcher(line);
            if (rec.find()) current = rec.group(1);
            Matcher pm = MEDIA_PKG_LINE.matcher(line);
            if (pm.find()) current = pm.group(1);
            if (current != null && line.contains("PlaybackState")
                    && (line.contains("state=3,") || line.contains("state=3}")
                            || line.contains("state=PLAYING"))) {
                out.add(current);
            }
        }
        return out;
    }

    /** Parse ownerUid/paket VPN aktif dari `dumpsys connectivity`
     *  (baris VPN CONNECTED / Transports: VPN). Diam bila tak ketemu. */
    static Set<String> parseVpnPkgs(Context ctx, String dumpsys) {
        Set<String> out = new HashSet<>();
        if (dumpsys == null || dumpsys.isEmpty()) return out;
        int pos = 0;
        while (pos < dumpsys.length()) {
            int nl = dumpsys.indexOf('\n', pos);
            String line = nl < 0 ? dumpsys.substring(pos) : dumpsys.substring(pos, nl);
            pos = nl < 0 ? dumpsys.length() : nl + 1;
            String low = line.toLowerCase(java.util.Locale.ROOT);
            if (!low.contains("vpn")) continue;
            if (!low.contains("connected") && !low.contains("transports: vpn")
                    && !low.contains("type: vpn")) continue;
            Matcher pm = VPN_PKG_LINE.matcher(line);
            if (pm.find()) out.add(pm.group(1));
            Matcher um = VPN_OWNER_UID.matcher(line);
            if (um.find()) {
                try {
                    int uid = Integer.parseInt(um.group(1));
                    if (uid > 0 && ctx != null) {
                        String[] pkgs = ctx.getPackageManager()
                                .getPackagesForUid(uid);
                        if (pkgs != null) {
                            for (String p : pkgs) if (p != null) out.add(p);
                        }
                    }
                } catch (Throwable ignored) { }
            }
        }
        return out;
    }

    /**
     * Keep-set shell: media playing + VPN aktif, SATU panggilan shell,
     * cache 20 detik. Hanya saat fullControl dan TIDAK di main thread
     * (protectedPkgs juga dipanggil UI untuk daftar; di UI dipakai cache
     * terakhir saja — boost nyata selalu di thread latar dan me-refresh).
     * Gagal apa pun = set kosong/diam, tidak pernah melempar.
     */
    private static Set<String> shellKeepPkgs(Context ctx) {
        synchronized (CACHE_LOCK) {
            if (shellKeepCache != null
                    && System.currentTimeMillis() - shellKeepCacheAtMs < 20_000L) {
                return new HashSet<>(shellKeepCache);
            }
        }
        boolean mainThread = android.os.Looper.myLooper()
                == android.os.Looper.getMainLooper();
        if (mainThread || !Priv.fullControl(ctx)) {
            synchronized (CACHE_LOCK) {
                return shellKeepCache != null
                        ? new HashSet<>(shellKeepCache) : new HashSet<>();
            }
        }
        Set<String> found = new HashSet<>();
        try {
            String out = Priv.shell(ctx,
                    "dumpsys media_session 2>/dev/null"
                            + " | grep -E 'package=|PlaybackState|SessionRecord'"
                            + " | head -n 160; echo RAMZY_MEDIA_END;"
                            + " dumpsys connectivity 2>/dev/null"
                            + " | grep -i vpn | head -n 80; echo RAMZY_VPN_END",
                    8);
            if (out != null && !out.isEmpty()) {
                int split = out.indexOf("RAMZY_MEDIA_END");
                String media = split >= 0 ? out.substring(0, split) : out;
                String vpn = split >= 0 ? out.substring(split) : "";
                found.addAll(parsePlayingMediaPkgs(media));
                found.addAll(parseVpnPkgs(ctx, vpn));
            }
        } catch (Throwable ignored) { }
        synchronized (CACHE_LOCK) {
            shellKeepCache = new HashSet<>(found);
            shellKeepCacheAtMs = System.currentTimeMillis();
        }
        return found;
    }

    /** Parse daftar komponen "pkg/cls:pkg2/cls2" dari Settings.Secure. */
    private static void addComponentPkgs(Set<String> keep, String raw) {
        try {
            if (raw == null || raw.isEmpty()) return;
            for (String part : raw.split(":")) {
                String p = part.trim();
                int slash = p.indexOf('/');
                if (slash > 0) keep.add(p.substring(0, slash));
                else if (p.contains(".")) keep.add(p);
            }
        } catch (Exception ignored) { }
    }

    public static String labelOf(Context ctx, String pkg) {
        if (pkg == null) return "";
        synchronized (CACHE_LOCK) {
            if (cachedApps != null) {
                for (App a : cachedApps) {
                    if (pkg.equals(a.pkg)) return a.label;
                }
            }
        }
        try {
            ApplicationInfo ai = ctx.getPackageManager().getApplicationInfo(pkg, 0);
            CharSequence l = ai.loadLabel(ctx.getPackageManager());
            return l != null ? l.toString() : pkg;
        } catch (Exception e) { return pkg; }
    }

    public static boolean isSystem(Context ctx, String pkg) {
        try {
            ApplicationInfo ai = ctx.getPackageManager().getApplicationInfo(pkg, 0);
            return (ai.flags & (ApplicationInfo.FLAG_SYSTEM
                    | ApplicationInfo.FLAG_UPDATED_SYSTEM_APP)) != 0;
        } catch (Exception e) { return true; }
    }

    public static ComponentName component(String flat) {
        return ComponentName.unflattenFromString(flat == null ? "" : flat);
    }
}
