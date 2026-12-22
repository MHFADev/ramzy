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
        // Sampling riwayat per jam (inexact repeating, ringan).
        try {
            AlarmManager am = (AlarmManager) ctx.getSystemService(Context.ALARM_SERVICE);
            if (am != null) {
                am.setInexactRepeating(AlarmManager.RTC,
                        System.currentTimeMillis() + 15 * 60_000L,
                        AlarmManager.INTERVAL_HOUR, pi(ctx, ACT_SAMPLE, 15));
            }
        } catch (Throwable ignored) { }
    }

    /**
     * Mulai Sesi Fokus sekarang selama minutes menit. Aplikasi lain yang
     * terbuka ditutup lewat BoostEngine dengan perlindungan penuh (aplikasi
     * fokus + whitelist + keyboard/launcher/Shizuku/foreground aman).
     * Panggil dari thread mana pun; boost jalan di thread latar.
     */
    public static void startSession(final Context ctx, int minutes, boolean scheduled) {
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
                        "Aplikasi lain ditutup. Sesi berakhir " + fmtClock(until) + " (" + mins + " menit).",
                        "Other apps are closed. Session ends " + fmtClock(until) + " (" + mins + " min).",
                        "Otras apps se cierran. Termina " + fmtClock(until) + " (" + mins + " min)."));
        new Thread(() -> {
            try {
                BoostEngine.run(app, p, null, p.coolMode(),
                        p.boostThresholdKb(), true, p.focusApps());
                RamzyWidgetProvider.updateAll(app);
            } catch (Throwable ignored) { }
        }, "ramzy-session").start();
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

    /** Boost terjadwal: mesin yang sama, hasil terukur jujur via notifikasi. */
    public static void runScheduledBoost(final Context ctx) {
        final Context app = ctx.getApplicationContext();
        new Thread(() -> {
            try {
                Prefs p = new Prefs(app);
                BoostEngine.Result res = BoostEngine.run(app, p, null,
                        p.coolMode(), p.boostThresholdKb(), true);
                String text = BoostEngine.resultText(p, res);
                p.setLastLog(Ui.tr3(p, "Jadwal Boost: ", "Scheduled Boost: ", "Boost programado: ") + text);
                notify(app, NOTIF_BOOST,
                        Ui.tr3(p, "Jadwal Boost selesai", "Scheduled Boost done", "Boost programado listo"),
                        text);
                RamzyWidgetProvider.updateAll(app);
            } catch (Throwable ignored) { }
        }, "ramzy-sched-boost").start();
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
