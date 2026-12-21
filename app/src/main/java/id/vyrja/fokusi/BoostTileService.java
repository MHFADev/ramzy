package id.vyrja.fokusi;

import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.service.quicksettings.Tile;
import android.service.quicksettings.TileService;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * Tile Quick Settings Ramzy:
 * - Boost RAM sekali ketuk dari panel notifikasi (AMAN: hormati whitelist,
 *   aplikasi foreground, keyboard, launcher, dan keluarga Shizuku).
 * - Menampilkan status RAM (%) secara langsung di subtitle tile.
 */
public class BoostTileService extends TileService {
    private static final ExecutorService WORKER = Executors.newSingleThreadExecutor();
    private static final AtomicBoolean BUSY = new AtomicBoolean(false);
    private final Handler main = new Handler(Looper.getMainLooper());

    @Override public void onStartListening() {
        Tile t = getQsTile();
        if (t == null) return;
        Prefs prefs = new Prefs(this);
        t.setState(BUSY.get() ? Tile.STATE_ACTIVE : Tile.STATE_INACTIVE);
        t.setLabel(Ui.tr3(prefs, "Ramzy Boost", "Ramzy Boost", "Ramzy Boost"));
        if (Build.VERSION.SDK_INT >= 29) {
            Ram r = Ram.read(this);
            t.setSubtitle(r != null ? ("RAM " + r.percent + "%") : "");
        }
        t.updateTile();
    }

    @Override public void onClick() {
        if (!BUSY.compareAndSet(false, true)) return;
        final Prefs prefs = new Prefs(this);
        Tile t = getQsTile();
        if (t != null) {
            t.setState(Tile.STATE_ACTIVE);
            if (Build.VERSION.SDK_INT >= 29) {
                t.setSubtitle(Ui.tr3(prefs, "Membersihkan...", "Boosting...", "Optimizando..."));
            }
            t.updateTile();
        }
        WORKER.execute(() -> {
            // Mesin yang sama dengan Dashboard/widget: perlindungan penuh,
            // target terurut RAM terbesar, angka bebas terukur availMem.
            BoostEngine.Result res = null;
            try {
                res = BoostEngine.run(this, prefs, null, prefs.coolMode(),
                        prefs.boostThresholdKb(), true);
            } catch (Throwable ignored) { }
            final Ram before = res != null ? res.before : null;
            final Ram after = res != null ? res.after : Ram.read(this);
            final String log = "Quick Tile: " + (res != null
                    ? BoostEngine.resultText(prefs, res) : "RAM " + after.percent + "%");
            prefs.setLastLog(log);
            RamzyWidgetProvider.updateAll(this);

            main.post(() -> {
                BUSY.set(false);
                Tile tt = getQsTile();
                if (tt != null) {
                    tt.setState(Tile.STATE_INACTIVE);
                    if (Build.VERSION.SDK_INT >= 29 && after != null) {
                        tt.setSubtitle(before != null
                                ? (before.percent + "% -> " + after.percent + "%")
                                : ("RAM " + after.percent + "%"));
                    }
                    tt.updateTile();
                }
            });
        });
    }
}
