package id.vyrja.fokusi;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.os.Build;

/**
 * Setelah HP menyala ulang, Ramzy langsung jalan dan mengoptimasi RAM.
 * Momen setelah restart adalah yang paling lag (semua aplikasi autostart
 * berebut RAM), jadi pembersihan dilakukan dua tahap oleh FocusService.
 */
public class BootReceiver extends BroadcastReceiver {
    @Override public void onReceive(Context ctx, Intent intent) {
        if (intent == null) return;
        String action = intent.getAction();
        if (!Intent.ACTION_BOOT_COMPLETED.equals(action)
                && !"android.intent.action.QUICKBOOT_POWERON".equals(action)
                && !"com.htc.intent.action.QUICKBOOT_POWERON".equals(action)) {
            return;
        }
        Prefs prefs = new Prefs(ctx);
        // Jadwal + sesi + profil selalu dipulihkan setelah restart.
        // restoreAll bisa shell: thread latar + goAsync (v4.19.3).
        Sched.scheduleAll(ctx);
        final PendingResult pending = goAsync();
        final Context appCtx = ctx.getApplicationContext();
        new Thread(() -> {
            try { Profiles.restoreAll(appCtx); } catch (Throwable ignored) { }
            pending.finish();
        }, "ramzy-boot-restore").start();
        if (Sched.sessionActive(prefs)) {
            try { FocusService.start(ctx, null); } catch (Throwable ignored) { }
        }
        if (!prefs.bootOptimize() && !prefs.focusServiceOn()) return;
        // Shizuku tidak ikut menyala setelah restart; tandai pending agar
        // optimasi penuh dijalankan begitu Shizuku/root siap.
        if (prefs.bootOptimize()) prefs.setBootPending(true);
        Intent i = new Intent(ctx, FocusService.class)
                .setAction(FocusService.ACTION_BOOT_OPTIMIZE);
        try {
            if (Build.VERSION.SDK_INT >= 26) ctx.startForegroundService(i);
            else ctx.startService(i);
        } catch (Exception ignored) {
            // Beberapa OEM membatasi autostart; pengguna bisa mengizinkan
            // "Autostart" untuk Ramzy di pengaturan baterai/aplikasi.
        }
    }
}
