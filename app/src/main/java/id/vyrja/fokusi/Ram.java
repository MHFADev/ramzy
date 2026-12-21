package id.vyrja.fokusi;

import android.app.ActivityManager;
import android.content.Context;

import java.io.BufferedReader;
import java.io.FileReader;
import java.util.Locale;

/** Pembacaan RAM sistem: ActivityManager + verifikasi /proc/meminfo. */
public final class Ram {
    public long totalBytes;
    public long availBytes;
    public long usedBytes;
    public long cachedBytes;
    public long reclaimableBytes;
    public long zramTotalBytes;
    public long zramUsedBytes;
    public int percent;
    public boolean lowMemory;

    public static Ram read(Context ctx) {
        Ram r = new Ram();
        ActivityManager am = (ActivityManager) ctx.getSystemService(Context.ACTIVITY_SERVICE);
        ActivityManager.MemoryInfo mi = new ActivityManager.MemoryInfo();
        if (am != null) am.getMemoryInfo(mi);
        r.totalBytes = mi.totalMem;
        r.availBytes = mi.availMem;
        r.lowMemory = mi.lowMemory;

        // Verifikasi / silang dengan /proc/meminfo lengkap (MemTotal, MemAvailable, Cached, ZRAM).
        long[] proc = readProcMeminfo();
        if (proc[0] > 0) r.totalBytes = proc[0];
        if (proc[1] > 0) r.availBytes = proc[1];
        r.cachedBytes = proc[2];
        r.reclaimableBytes = proc[3];
        r.zramTotalBytes = proc[4];
        r.zramUsedBytes = Math.max(0L, proc[4] - proc[5]);

        if (r.totalBytes <= 0) r.totalBytes = 1;
        if (r.availBytes < 0) r.availBytes = 0;
        if (r.availBytes > r.totalBytes) r.availBytes = r.totalBytes;
        r.usedBytes = r.totalBytes - r.availBytes;
        r.percent = (int) Math.round(r.usedBytes * 100.0 / r.totalBytes);
        return r;
    }

    /** @return {MemTotal, MemAvailable, Cached+Buffers, SReclaimable, SwapTotal, SwapFree} dalam bytes. */
    static long[] readProcMeminfo() {
        long total = 0, avail = 0, cached = 0, buffers = 0, sreclaim = 0, swapTot = 0, swapFree = 0;
        try (BufferedReader br = new BufferedReader(new FileReader("/proc/meminfo"))) {
            String line;
            int found = 0;
            while ((line = br.readLine()) != null && found < 7) {
                if (line.startsWith("MemTotal:")) { total = parseKb(line); found++; }
                else if (line.startsWith("MemAvailable:")) { avail = parseKb(line); found++; }
                else if (line.startsWith("Cached:")) { cached = parseKb(line); found++; }
                else if (line.startsWith("Buffers:")) { buffers = parseKb(line); found++; }
                else if (line.startsWith("SReclaimable:")) { sreclaim = parseKb(line); found++; }
                else if (line.startsWith("SwapTotal:")) { swapTot = parseKb(line); found++; }
                else if (line.startsWith("SwapFree:")) { swapFree = parseKb(line); found++; }
            }
        } catch (Exception ignored) { }
        return new long[]{
                total * 1024L, avail * 1024L,
                (cached + buffers) * 1024L, sreclaim * 1024L,
                swapTot * 1024L, swapFree * 1024L
        };
    }

    private static long parseKb(String line) {
        // Pindai digit manual: tanpa regex/split (dipanggil tiap refresh RAM).
        long v = 0;
        boolean any = false;
        for (int i = 0; i < line.length(); i++) {
            char c = line.charAt(i);
            if (c >= '0' && c <= '9') { v = v * 10 + (c - '0'); any = true; }
            else if (any) break;
        }
        return any ? v : 0;
    }

    public static String gb(long bytes) {
        return String.format(Locale.US, "%.2f GB", bytes / 1073741824.0);
    }

    public static String mb(long kb) {
        if (kb < 0) return "—";
        if (kb >= 1024 * 1024) return String.format(Locale.US, "%.2f GB", kb / 1048576.0);
        return String.format(Locale.US, "%,d MB", Math.round(kb / 1024.0));
    }

    public String statusWord() {
        if (percent >= 85) return "Kritis";
        if (percent >= 70) return "Padat";
        if (percent >= 50) return "Normal";
        return "Lega";
    }
}
