package id.vyrja.fokusi;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.Iterator;
import java.util.Set;

/**
 * Export/import pengaturan (v4.18.0, analisis 3.13): satu berkas JSON via
 * pemilih berkas sistem (SAF), tanpa izin storage luas. Isi divalidasi
 * sebelum diterapkan; kunci sensitif/statistik tidak ikut.
 */
public final class Backup {
    private Backup() {}

    private static final String[] BOOL_KEYS = {
            "glass_style", "auto_kill_bg", "kill_on_exit", "boot_optimize",
            "charge_guard", "auto_restrict", "bandwidth_saver", "overlay",
            "periodic_boost", "auto_boost_critical", "cool_mode",
            "sched_boost_on", "session_window_on", "auto_update_check",
            "session_warn_ack"
    };
    private static final String[] INT_KEYS = {
            "theme_mode", "theme_id", "boost_profile",
            "sched_am_min", "sched_pm_min", "session_start_min",
            "session_end_min", "session_dur_min"
    };
    private static final String[] STR_KEYS = {"lang", "freeze_groups", "user_preset"};

    public static String exportJson(Prefs p) {
        try {
            JSONObject root = new JSONObject();
            root.put("app", "ramzy");
            root.put("backupVersion", 1);
            JSONObject o = new JSONObject();
            o.put("whitelist", new JSONArray(p.whitelist()));
            o.put("focus_apps", new JSONArray(p.focusApps()));
            for (String k : BOOL_KEYS) if (p.all().containsKey(k)) o.put(k, p.get(k, false));
            for (String k : INT_KEYS) if (p.all().containsKey(k)) o.put(k, p.getInt(k, 0));
            for (String k : STR_KEYS) if (p.all().containsKey(k)) o.put(k, p.getStr(k, ""));
            o.put("ui_scale", (double) p.uiScale());
            // Profil per aplikasi fokus
            JSONObject prof = new JSONObject();
            for (String pkg : p.focusApps()) {
                if (Profiles.hasProfile(p, pkg)) {
                    JSONObject po = new JSONObject();
                    po.put("dnd", Profiles.dndOn(p, pkg));
                    po.put("bright", Profiles.brightPct(p, pkg));
                    prof.put(pkg, po);
                }
            }
            o.put("profiles", prof);
            root.put("settings", o);
            return root.toString(2);
        } catch (Throwable e) {
            return null;
        }
    }

    /** @return null bila berhasil, pesan error singkat bila berkas tidak valid. */
    public static String importJson(Prefs p, String text) {
        try {
            if (text == null || text.trim().isEmpty()) return "empty";
            JSONObject root = new JSONObject(text);
            if (!"ramzy".equals(root.optString("app", ""))) return "not-ramzy";
            JSONObject o = root.optJSONObject("settings");
            if (o == null) return "no-settings";
            // Validasi dulu sebelum menyentuh apa pun.
            JSONArray wl = o.optJSONArray("whitelist");
            JSONArray fa = o.optJSONArray("focus_apps");
            if (wl == null && fa == null && o.length() == 0) return "empty-settings";
            if (wl != null) applySet(p, "whitelist", wl);
            if (fa != null) applySet(p, "focus_apps", fa);
            for (String k : BOOL_KEYS) {
                if (o.has(k)) p.set(k, o.optBoolean(k, false));
            }
            for (String k : INT_KEYS) {
                if (o.has(k)) p.setInt(k, o.optInt(k, 0));
            }
            for (String k : STR_KEYS) {
                if (o.has(k)) p.setStr(k, o.optString(k, ""));
            }
            if (o.has("ui_scale")) {
                double s = o.optDouble("ui_scale", 1.0);
                if (s >= 0.7 && s <= 1.4) p.setUiScale((float) s);
            }
            JSONObject prof = o.optJSONObject("profiles");
            if (prof != null) {
                Iterator<String> it = prof.keys();
                while (it.hasNext()) {
                    String pkg = it.next();
                    if (!pkg.matches("[A-Za-z0-9._]+")) continue;
                    JSONObject po = prof.optJSONObject(pkg);
                    if (po == null) continue;
                    Profiles.setDnd(p, pkg, po.optBoolean("dnd", false));
                    Profiles.setBright(p, pkg, po.optInt("bright", -1));
                }
            }
            return null;
        } catch (Throwable e) {
            return "parse";
        }
    }

    private static void applySet(Prefs p, String key, JSONArray arr) {
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < arr.length(); i++) {
            String s = arr.optString(i, "");
            if (!s.matches("[A-Za-z0-9._]+")) continue;
            if (sb.length() > 0) sb.append(',');
            sb.append(s);
        }
        p.setStr(key, sb.toString());
    }
}
