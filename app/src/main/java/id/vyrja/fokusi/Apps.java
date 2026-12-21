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
        long now = System.currentTimeMillis();
        synchronized (CACHE_LOCK) {
            if (!forceRefresh && cachedApps != null && (now - cachedAtMs) < CACHE_TTL_MS) {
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
     * @return true bila data RAM per-aplikasi berhasil diisi.
     */
    // Cache hasil dumpsys meminfo 4 detik: refresh Task 4 detik + Boost yang
    // berdekatan tidak memanggil dumpsys berulang (binder + parsing mahal).
    private static Map<String, Long> ramCache = null;
    private static long ramCacheAtMs = 0L;

    public static void invalidateRamCache() {
        synchronized (CACHE_LOCK) { ramCache = null; ramCacheAtMs = 0L; }
    }

    public static boolean fillRam(Context ctx, List<App> apps) {
        if (apps == null || apps.isEmpty()) return false;
        Map<String, Long> mem = null;
        synchronized (CACHE_LOCK) {
            if (ramCache != null && System.currentTimeMillis() - ramCacheAtMs < 4000L) {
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
        for (App a : apps) {
            Long kb = mem.get(a.pkg);
            if (kb != null) {
                a.ramKb = kb;
                a.running = true;
            } else {
                a.ramKb = -1;
                a.running = false;
            }
        }
        return true;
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

    /** Paket aplikasi yang sedang di foreground (null bila tidak diketahui). */
    public static String foregroundPkg(Context ctx) {
        try {
            UsageStatsManager usm = (UsageStatsManager) ctx.getSystemService(Context.USAGE_STATS_SERVICE);
            if (usm == null) return null;
            long now = System.currentTimeMillis();
            UsageEvents events = usm.queryEvents(now - 30_000, now);
            if (events == null) return null;
            UsageEvents.Event e = new UsageEvents.Event();
            String last = null;
            long lastTs = 0;
            while (events.hasNextEvent()) {
                events.getNextEvent(e);
                if ((e.getEventType() == UsageEvents.Event.MOVE_TO_FOREGROUND
                        || e.getEventType() == 7 /* ACTIVITY_RESUMED */)
                        && e.getTimeStamp() >= lastTs) {
                    lastTs = e.getTimeStamp();
                    last = e.getPackageName();
                }
            }
            return last;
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

        return keep;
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
