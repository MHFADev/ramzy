package id.vyrja.fokusi;

import android.app.AlarmManager;
import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;
import android.os.Build;

import java.util.Calendar;

/**
 * Penjadwalan hemat baterai (v4.18.0): Jadwal Boost pagi/malam, Sesi Fokus
 * Terjadwal (durasi + jendela jam), dan sampling riwayat per jam.
 * Semua alarm INEXACT (setWindow 10 menit / inexact repeating) — tidak ada
 * izin exact alarm baru. Jadwal dipasang ulang saat boot dan tiap alarm bunyi.
 */
public final class Sched {
    private Sched() {}

    public static final String ACT_BOOST_AM = "id.vyrja.fokusi.SCHED_BOOST_AM";
    public static final String ACT_BOOST_PM = "id.vyrja.fokusi.SCHED_BOOST_PM";
    public static final String ACT_SESSION_START = "id.vyrja.fokusi.SESSION_START";
    public static final String ACT_SESSION_END = "id.vyrja.fokusi.SESSION_END";
    public static final String ACT_SAMPLE = "id.vyrja.fokusi.HISTORY_SAMPLE";

    private static final String CHANNEL = "ramzy_sched";
    public static final int NOTIF_BOOST = 4301;
    public static final int NOTIF_SESSION = 4302;

    // ---- Kunci prefs ----
    // sched_boost_on, sched_am_min (menit dari tengah malam), sched_pm_min
    // session_warn_ack, session_dur_min, session_window_on,
    // session_start_min, session_end_min, session_active_until (epoch ms)

    public static boolean boostSchedOn(Prefs p) { return p.get("sched_boost_on", false); }
    public static int amMin(Prefs p) { return p.getInt("sched_am_min", 6 * 60 + 30); }
    public static int pmMin(Prefs p) { return p.getInt("sched_pm_min", 22 * 60); }
    public static boolean windowOn(Prefs p) { return p.get("session_window_on", false); }
    public static int winStartMin(Prefs p) { return p.getInt("session_start_min", 7 * 60); }
    public static int winEndMin(Prefs p) { return p.getInt("session_end_min", 9 * 60); }
    public static int durMin(Prefs p) { return p.getInt("session_dur_min", 60); }
    public static long sessionUntil(Prefs p) { return p.getLong("session_active_until", 0L); }
    public static boolean sessionActive(Prefs p) {
        return sessionUntil(p) > System.currentTimeMillis();
    }

    public static String fmtMin(int min) {
        int m = ((min % 1440) + 1440) % 1440;
        return String.format(java.util.Locale.US, "%02d:%02d", m / 60, m % 60);
    }

    private static PendingIntent pi(Context ctx, String action, int code) {
        Intent i = new Intent(ctx, SchedReceiver.class).setAction(action);
        int flags = PendingIntent.FLAG_UPDATE_CURRENT
                | (Build.VERSION.SDK_INT >= 23 ? PendingIntent.FLAG_IMMUTABLE : 0);
        return PendingIntent.getBroadcast(ctx, code, i, flags);
    }

    /** Alarm inexact berikutnya pada jam-menit tertentu (hari ini atau besok). */
    private static long nextAt(int minOfDay) {
        Calendar c = Calendar.getInstance();
        c.set(Calendar.HOUR_OF_DAY, (minOfDay / 60) % 24);
        c.set(Calendar.MINUTE, minOfDay % 60);
        c.set(Calendar.SECOND, 0);
        c.set(Calendar.MILLISECOND, 0);
        if (c.getTimeInMillis() <= System.currentTimeMillis()) {
            c.add(Calendar.DAY_OF_YEAR, 1);
        }
        return c.getTimeInMillis();
    }

    private static void setWindow(Context ctx, long atMs, PendingIntent intent) {
        try {
            AlarmManager am = (AlarmManager) ctx.getSystemService(Context.ALARM_SERVICE);
            if (am == null) return;
            // Jendela 10 menit = inexact, hemat baterai, tanpa izin exact alarm.
            am.setWindow(AlarmManager.RTC_WAKEUP, atMs, 10 * 60_000L, intent);
        } catch (Throwable ignored) { }
    }

    private static void cancel(Context ctx, String action, int code) {
        try {
            AlarmManager am = (AlarmManager) ctx.getSystemService(Context.ALARM_SERVICE);
            if (am != null) am.cancel(pi(ctx, action, code));
        } catch (Throwable ignored) { }
    }

    /** Pasang ulang semua jadwal dari prefs. Aman dipanggil berkali-kali. */
    public static void scheduleAll(Context ctx) {
        Prefs p = new Prefs(ctx);
        if (boostSchedOn(p)) {
            setWindow(ctx, nextAt(amMin(p)), pi(ctx, ACT_BOOST_AM, 11));
            setWindow(ctx, nextAt(pmMin(p)), pi(ctx, ACT_BOOST_PM, 12));
        } else {
            cancel(ctx, ACT_BOOST_AM, 11);
            cancel(ctx, ACT_BOOST_PM, 12);
        }
        if (windowOn(p)) {
            setWindow(ctx, nextAt(winStartMin(p)), pi(ctx, ACT_SESSION_START, 13));
        } else {
            cancel(ctx, ACT_SESSION_START, 13);
        }
        long until = sessionUntil(p);
        if (until > System.currentTimeMillis()) {
            setWindow(ctx, until, pi(ctx, ACT_SESSION_END, 14));
        }
        // Sampling riwayat per jam: HANYA bila halaman Riwayat pernah dibuka
        // (v4.19.2). Sebelumnya alarm selalu terpasang selamanya walau fitur
        // tidak pernah dipakai. Flag belum ada = alarm lama dibatalkan.
        // Migrasi flag riwayat dari data lama (v4.19.3): pengguna lama yang
        // sudah punya sampel/file riwayat tetap dapat sampling per jam.
        if (!p.get("history_page_opened", false)
                && (p.getLong("hist_last_sample", 0L) > 0L
                    || new java.io.File(ctx.getFilesDir(), "history.jsonl").exists())) {
            p.set("history_page_opened", true);
        }
        if (p.get("history_page_opened", false)) {
            try {
                AlarmManager am = (AlarmManager) ctx.getSystemService(Context.ALARM_SERVICE);
                if (am != null) {
                    am.setInexactRepeating(AlarmManager.RTC,
                            System.currentTimeMillis() + 15 * 60_000L,
                            AlarmManager.INTERVAL_HOUR, pi(ctx, ACT_SAMPLE, 15));
                }
            } catch (Throwable ignored) { }
        } else {
            cancel(ctx, ACT_SAMPLE, 15);
        }
    }

    /**
     * Mulai Sesi Fokus sekarang selama minutes menit. Boost awal sesi =
     * otomatis RINGAN: maks 8 app latar >=140MB, aplikasi fokus +
     * whitelist + perlindungan lain aman, fail-closed fg tak diketahui.
     * Varian ini (UI) menjalankan boost di thread latar.
     */
    public static void startSession(Context ctx, int minutes, boolean scheduled) {
        startSessionInternal(ctx, minutes, scheduled, false);
    }

    /** Varian SINKRON untuk SchedReceiver: boost awal selesai sebelum
     *  goAsync().finish() dipanggil (v4.19.4). WAJIB thread latar. */
    public static void startSessionSync(Context ctx, int minutes, boolean scheduled) {
        startSessionInternal(ctx, minutes, scheduled, true);
    }

    private static void startSessionInternal(final Context ctx, int minutes,
                                             boolean scheduled, boolean syncBoost) {
        final Context app = ctx.getApplicationContext();
        final Prefs p = new Prefs(app);
        final int mins = Math.max(5, Math.min(12 * 60, minutes));
        long until = System.currentTimeMillis() + mins * 60_000L;
        p.setLong("session_active_until", until);
        setWindow(app, until, pi(app, ACT_SESSION_END, 14));
        // FocusService menjaga sesi (boost berkala + profil) selama aktif.
        try { FocusService.start(app, null); } catch (Throwable ignored) { }
        notify(app, NOTIF_SESSION,
                Ui.tr3(p, "Sesi Fokus dimulai", "Focus Session started", "Sesion de enfoque iniciada"),
                Ui.tr3(p,
                        "Aplikasi fokus dilindungi; boost ringan maks 8 app latar >=140MB. Sesi berakhir " + fmtClock(until) + " (" + mins + " menit).",
                        "Focus apps are protected; light boost stops up to 8 background apps >=140MB. Session ends " + fmtClock(until) + " (" + mins + " min).",
                        "Apps de enfoque protegidas; boost ligero detiene hasta 8 apps de fondo >=140MB. Termina " + fmtClock(until) + " (" + mins + " min)."));
        Runnable boost = () -> {
            try {
                String fg = Apps.foregroundPkg(app);
                if (fg != null) {
                    BoostEngine.runAutoLight(app, p, fg,
                            p.boostThresholdKb(), true, p.focusApps());
                }
                RamzyWidgetProvider.updateAll(app);
            } catch (Throwable ignored) { }
        };
        if (syncBoost) boost.run();
        else new Thread(boost, "ramzy-session").start();
    }

    public static void endSession(Context ctx, boolean notifyUser) {
        Context app = ctx.getApplicationContext();
        Prefs p = new Prefs(app);
        boolean was = sessionActive(p);
        p.setLong("session_active_until", 0L);
        cancel(app, ACT_SESSION_END, 14);
        if (notifyUser && was) {
            notify(app, NOTIF_SESSION,
                    Ui.tr3(p, "Sesi Fokus selesai", "Focus Session finished", "Sesion de enfoque terminada"),
                    Ui.tr3(p, "HP kembali normal. Aplikasi bisa dibuka lagi.",
                            "Your phone is back to normal. Apps can open again.",
                            "Tu telefono vuelve a la normalidad. Las apps pueden abrirse."));
        }
        RamzyWidgetProvider.updateAll(app);
    }

    /** Boost terjadwal SINKRON (v4.19.4): selesai sebelum pemanggil
     *  (thread goAsync SchedReceiver) memanggil finish(). WAJIB thread
     *  latar. Hasil terukur jujur via notifikasi hanya bila stopped>0. */
    public static void runScheduledBoost(final Context ctx) {
        final Context app = ctx.getApplicationContext();
        try {
            Prefs p = new Prefs(app);
            // Jadwal = otomatis: RINGAN, lindungi semua focusApps,
            // fail-closed fg tak diketahui (keepPkg bukan bukti fg).
            String fg = Apps.foregroundPkg(app);
            BoostEngine.Result res = BoostEngine.runAutoLight(app, p, fg,
                    p.boostThresholdKb(), true, p.focusApps());
            String text = BoostEngine.resultText(p, res);
            p.setLastLog(Ui.tr3(p, "Jadwal Boost: ", "Scheduled Boost: ", "Boost programado: ") + text);
            if (!res.skipped && res.report != null && res.report.stopped > 0) {
                notify(app, NOTIF_BOOST,
                        Ui.tr3(p, "Jadwal Boost selesai", "Scheduled Boost done", "Boost programado listo"),
                        text);
            }
            RamzyWidgetProvider.updateAll(app);
        } catch (Throwable ignored) { }
    }

    public static String fmtClock(long epochMs) {
        Calendar c = Calendar.getInstance();
        c.setTimeInMillis(epochMs);
        return String.format(java.util.Locale.US, "%02d:%02d",
                c.get(Calendar.HOUR_OF_DAY), c.get(Calendar.MINUTE));
    }

    public static void notify(Context ctx, int id, String title, String text) {
        try {
            NotificationManager nm = (NotificationManager)
                    ctx.getSystemService(Context.NOTIFICATION_SERVICE);
            if (nm == null) return;
            if (Build.VERSION.SDK_INT >= 26) {
                NotificationChannel ch = new NotificationChannel(CHANNEL,
                        "Ramzy Jadwal & Sesi", NotificationManager.IMPORTANCE_DEFAULT);
                nm.createNotificationChannel(ch);
            }
            Intent open = new Intent(ctx, MainActivity.class)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_SINGLE_TOP);
            int flags = PendingIntent.FLAG_UPDATE_CURRENT
                    | (Build.VERSION.SDK_INT >= 23 ? PendingIntent.FLAG_IMMUTABLE : 0);
            PendingIntent content = PendingIntent.getActivity(ctx, id, open, flags);
            Notification.Builder b = Build.VERSION.SDK_INT >= 26
                    ? new Notification.Builder(ctx, CHANNEL)
                    : new Notification.Builder(ctx);
            b.setSmallIcon(R.mipmap.ic_launcher)
                    .setContentTitle(title)
                    .setContentText(text)
                    .setStyle(new Notification.BigTextStyle().bigText(text))
                    .setContentIntent(content)
                    .setAutoCancel(true);
            nm.notify(id, b.build());
        } catch (Throwable ignored) { }
    }
}
