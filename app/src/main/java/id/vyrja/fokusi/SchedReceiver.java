package id.vyrja.fokusi;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;

/** Penerima alarm internal Ramzy (exported=false di manifest).
 *  Kerja berat (boost/sampling IO) SINKRON di thread latar goAsync ini:
 *  runScheduledBoost/startSessionSync selesai dulu, baru finish() di
 *  finally (v4.19.4 — dulu keduanya spawn thread sendiri sehingga
 *  finish() bisa jalan sebelum boost selesai dan proses dibunuh). */
public class SchedReceiver extends BroadcastReceiver {
    @Override public void onReceive(Context ctx, Intent intent) {
        if (intent == null || intent.getAction() == null) return;
        final String action = intent.getAction();
        final Context app = ctx.getApplicationContext();
        final PendingResult pending = goAsync();
        new Thread(() -> {
            try {
                Prefs p = new Prefs(app);
                if (Sched.ACT_BOOST_AM.equals(action) || Sched.ACT_BOOST_PM.equals(action)) {
                    if (Sched.boostSchedOn(p)) Sched.runScheduledBoost(app);
                } else if (Sched.ACT_SESSION_START.equals(action)) {
                    if (Sched.windowOn(p)) {
                        int start = Sched.winStartMin(p);
                        int end = Sched.winEndMin(p);
                        int windowMins = end - start;
                        if (windowMins <= 0) windowMins += 1440;
                        int dur = Sched.durMin(p);
                        int mins = dur > 0 ? Math.min(dur, windowMins) : windowMins;
                        Sched.startSessionSync(app, mins, true);
                    }
                } else if (Sched.ACT_SESSION_END.equals(action)) {
                    Sched.endSession(app, true);
                } else if (Sched.ACT_SAMPLE.equals(action)) {
                    History.sample(app);
                }
            } catch (Throwable ignored) {
            } finally {
                try { Sched.scheduleAll(app); } catch (Throwable ignored) { }
                pending.finish();
            }
        }, "ramzy-sched-receiver").start();
    }
}
