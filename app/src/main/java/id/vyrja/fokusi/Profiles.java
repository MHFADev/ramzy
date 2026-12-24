package id.vyrja.fokusi;

import android.app.NotificationManager;
import android.content.Context;
import android.provider.Settings;

/**
 * Profil otomatis per aplikasi fokus (v4.18.0, analisis 3.2): DND dan
 * kecerahan diterapkan saat aplikasi fokus tampil, dikembalikan persis
 * seperti semula saat keluar. Keadaan sebelum disimpan di prefs agar bisa
 * dipulihkan walau service mati / HP restart.
 *
 * Jalur tanpa izin baru: DND via NotificationManager bila akses kebijakan
 * diberikan, selain itu via shell Shizuku/root (cmd notification). Kecerahan
 * via Settings.System bila WRITE_SETTINGS diizinkan, selain itu shell
 * (settings put system). Bila keduanya tidak bisa, UI menjelaskan.
 */
public final class Profiles {
    private Profiles() {}

    public static boolean dndOn(Prefs p, String pkg) {
        return p.get("profile_dnd_" + pkg, false);
    }
    public static void setDnd(Prefs p, String pkg, boolean v) {
        p.set("profile_dnd_" + pkg, v);
    }
    /** -1 = mati, selain itu persen kecerahan 10..100. */
    public static int brightPct(Prefs p, String pkg) {
        return p.getInt("profile_bright_" + pkg, -1);
    }
    public static void setBright(Prefs p, String pkg, int pct) {
        p.setInt("profile_bright_" + pkg, pct);
    }
    public static boolean hasProfile(Prefs p, String pkg) {
        return dndOn(p, pkg) || brightPct(p, pkg) >= 0;
    }

    public static boolean canDnd(Context ctx) {
        try {
            NotificationManager nm = (NotificationManager)
                    ctx.getSystemService(Context.NOTIFICATION_SERVICE);
            if (nm != null && nm.isNotificationPolicyAccessGranted()) return true;
        } catch (Throwable ignored) { }
        return Priv.fullControl(ctx);
    }

    public static boolean canBright(Context ctx) {
        try {
            if (Settings.System.canWrite(ctx)) return true;
        } catch (Throwable ignored) { }
        return Priv.fullControl(ctx);
    }

    private static volatile String lastFg = null;

    /** Dipanggil FocusService tiap foreground berubah. Thread latar. */
    public static void onForeground(Context ctx, Prefs p, String fg) {
        // Early-return bila foreground sama dengan tick sebelumnya (v4.19.2):
        // tidak parse focusApps/prefs berulang tiap tick.
        if (fg != null && fg.equals(lastFg)) return;
        lastFg = fg;
        try {
            String active = p.getStr("profile_active_pkg", "");
            boolean fgHas = fg != null && p.focusApps().contains(fg) && hasProfile(p, fg);
            if (fgHas && !fg.equals(active)) {
                if (!active.isEmpty()) restore(ctx, p);
                apply(ctx, p, fg);
            } else if (!fgHas && !active.isEmpty()
                    && fg != null && !fg.equals(ctx.getPackageName())) {
                restore(ctx, p);
            }
        } catch (Throwable ignored) { }
    }

    private static void apply(Context ctx, Prefs p, String pkg) {
        // Simpan keadaan sebelum SEKALI (jangan timpa dengan keadaan profil).
        if (p.getStr("profile_active_pkg", "").isEmpty()) {
            try {
                NotificationManager nm = (NotificationManager)
                        ctx.getSystemService(Context.NOTIFICATION_SERVICE);
                int filter = nm != null ? nm.getCurrentInterruptionFilter()
                        : NotificationManager.INTERRUPTION_FILTER_ALL;
                p.setInt("profile_prev_filter", filter);
            } catch (Throwable ignored) { }
            try {
                int mode = Settings.System.getInt(ctx.getContentResolver(),
                        Settings.System.SCREEN_BRIGHTNESS_MODE,
                        Settings.System.SCREEN_BRIGHTNESS_MODE_AUTOMATIC);
                int val = Settings.System.getInt(ctx.getContentResolver(),
                        Settings.System.SCREEN_BRIGHTNESS, 128);
                p.setInt("profile_prev_bright_mode", mode);
                p.setInt("profile_prev_bright", val);
            } catch (Throwable ignored) { }
        }
        p.setStr("profile_active_pkg", pkg);
        if (dndOn(p, pkg)) setDndNow(ctx, true);
        int pct = brightPct(p, pkg);
        if (pct >= 0) setBrightNow(ctx, pct);
    }

    /** Kembalikan DND + kecerahan ke keadaan sebelum profil. */
    public static void restore(Context ctx, Prefs p) {
        try {
            String active = p.getStr("profile_active_pkg", "");
            if (active.isEmpty()) return;
            p.setStr("profile_active_pkg", "");
            int prevFilter = p.getInt("profile_prev_filter",
                    NotificationManager.INTERRUPTION_FILTER_ALL);
            boolean dndWasOn = prevFilter != NotificationManager.INTERRUPTION_FILTER_ALL
                    && prevFilter != NotificationManager.INTERRUPTION_FILTER_UNKNOWN;
            setDndNow(ctx, dndWasOn);
            int mode = p.getInt("profile_prev_bright_mode",
                    Settings.System.SCREEN_BRIGHTNESS_MODE_AUTOMATIC);
            int val = p.getInt("profile_prev_bright", 128);
            setBrightRaw(ctx, mode, val);
        } catch (Throwable ignored) { }
    }

    public static void restoreAll(Context ctx) {
        lastFg = null;
        restore(ctx, new Prefs(ctx));
    }

    /**
     * Profil diubah saat aplikasi fokusnya sedang aktif di layar (v4.19.3):
     * terapkan ulang sekarang juga, jangan tunggu keluar-masuk aplikasi.
     * Panggil dari thread latar (bisa shell).
     */
    public static void reapplyIfActive(Context ctx, Prefs p, String pkg) {
        try {
            if (pkg == null) return;
            String active = p.getStr("profile_active_pkg", "");
            String fg = Apps.foregroundPkg(ctx);
            boolean onScreen = pkg.equals(active) || pkg.equals(fg);
            if (!onScreen || !p.focusApps().contains(pkg)) return;
            lastFg = null;
            if (!hasProfile(p, pkg)) {
                if (pkg.equals(active)) restore(ctx, p);
                return;
            }
            if (!pkg.equals(active)) {
                if (!active.isEmpty()) restore(ctx, p);
                apply(ctx, p, pkg);
            } else {
                // Sudah aktif: sesuaikan DND/kecerahan dengan nilai baru.
                setDndNow(ctx, dndOn(p, pkg));
                int pct = brightPct(p, pkg);
                if (pct >= 0) {
                    setBrightNow(ctx, pct);
                } else {
                    int mode = p.getInt("profile_prev_bright_mode",
                            Settings.System.SCREEN_BRIGHTNESS_MODE_AUTOMATIC);
                    int val = p.getInt("profile_prev_bright", 128);
                    setBrightRaw(ctx, mode, val);
                }
            }
            lastFg = fg;
        } catch (Throwable ignored) { }
    }

    private static void setDndNow(Context ctx, boolean on) {
        try {
            NotificationManager nm = (NotificationManager)
                    ctx.getSystemService(Context.NOTIFICATION_SERVICE);
            if (nm != null && nm.isNotificationPolicyAccessGranted()) {
                nm.setInterruptionFilter(on
                        ? NotificationManager.INTERRUPTION_FILTER_PRIORITY
                        : NotificationManager.INTERRUPTION_FILTER_ALL);
                return;
            }
        } catch (Throwable ignored) { }
        if (Priv.fullControl(ctx)) {
            Priv.shell(ctx, on ? "cmd notification set_dnd priority"
                    : "cmd notification set_dnd off", 10);
        }
    }

    private static void setBrightNow(Context ctx, int pct) {
        int val = Math.max(10, Math.min(255, Math.round(pct / 100f * 255f)));
        setBrightRaw(ctx, Settings.System.SCREEN_BRIGHTNESS_MODE_MANUAL, val);
    }

    private static void setBrightRaw(Context ctx, int mode, int val) {
        try {
            if (Settings.System.canWrite(ctx)) {
                Settings.System.putInt(ctx.getContentResolver(),
                        Settings.System.SCREEN_BRIGHTNESS_MODE, mode);
                Settings.System.putInt(ctx.getContentResolver(),
                        Settings.System.SCREEN_BRIGHTNESS, val);
                return;
            }
        } catch (Throwable ignored) { }
        if (Priv.fullControl(ctx)) {
            Priv.shell(ctx, "settings put system screen_brightness_mode " + mode
                    + "; settings put system screen_brightness " + val, 10);
        }
    }
}
