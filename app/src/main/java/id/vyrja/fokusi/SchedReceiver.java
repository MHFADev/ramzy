package id.vyrja.fokusi;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;

/** Penerima alarm internal Ramzy (exported=false di manifest). */
public class SchedReceiver extends BroadcastReceiver {
    @Override public void onReceive(Context ctx, Intent intent) {
        if (intent == null || intent.getAction() == null) return;
        String action = intent.getAction();
        Prefs p = new Prefs(ctx);
        try {
            if (Sched.ACT_BOOST_AM.equals(action) || Sched.ACT_BOOST_PM.equals(action)) {
                if (Sched.boostSchedOn(p)) Sched.runScheduledBoost(ctx);
            } else if (Sched.ACT_SESSION_START.equals(action)) {
                if (Sched.windowOn(p)) {
                    int start = Sched.winStartMin(p);
                    int end = Sched.winEndMin(p);
                    int windowMins = end - start;
                    if (windowMins <= 0) windowMins += 1440;
                    int dur = Sched.durMin(p);
                    int mins = dur > 0 ? Math.min(dur, windowMins) : windowMins;
                    Sched.startSession(ctx, mins, true);
                }
            } else if (Sched.ACT_SESSION_END.equals(action)) {
                Sched.endSession(ctx, true);
            } else if (Sched.ACT_SAMPLE.equals(action)) {
                History.sample(ctx);
            }
        } catch (Throwable ignored) { }
        // Pasang ulang jadwal berikutnya (alarm sekali pakai).
        Sched.scheduleAll(ctx);
    }
}
