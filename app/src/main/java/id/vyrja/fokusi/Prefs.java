package id.vyrja.fokusi;

import android.content.Context;
import android.content.SharedPreferences;

import java.util.HashSet;
import java.util.Set;

/** Penyimpanan lokal ringan: daftar fokus, whitelist, toggle, log terakhir. */
public final class Prefs {
    public boolean get(String key, boolean def) { return sp.getBoolean(key, def); }
    public int getInt(String key, int def) { return sp.getInt(key, def); }
    public void setInt(String key, int v) { sp.edit().putInt(key, v).apply(); }
    public long getLong(String key, long def) { return sp.getLong(key, def); }
    public void setLong(String key, long v) { sp.edit().putLong(key, v).apply(); }
    public float getFloat(String key, float def) { return sp.getFloat(key, def); }
    public void setFloat(String key, float v) { sp.edit().putFloat(key, v).apply(); }
    public void remove(String key) { sp.edit().remove(key).apply(); }
    public java.util.Map<String, ?> all() { return sp.getAll(); }
    public String getStr(String key, String def) { return sp.getString(key, def); }
    public void setStr(String key, String v) { sp.edit().putString(key, v).apply(); }
    private final SharedPreferences sp;

    public Prefs(Context c) {
        sp = c.getSharedPreferences("fokusi", Context.MODE_PRIVATE);
    }

    private Set<String> getSet(String key) {
        String raw = sp.getString(key, "");
        Set<String> out = new HashSet<>();
        if (raw != null && !raw.isEmpty()) {
            for (String s : raw.split(",")) if (!s.isEmpty()) out.add(s);
        }
        return out;
    }

    private void putSet(String key, Set<String> set) {
        StringBuilder sb = new StringBuilder();
        for (String s : set) {
            if (sb.length() > 0) sb.append(',');
            sb.append(s);
        }
        sp.edit().putString(key, sb.toString()).apply();
    }

    public Set<String> focusApps() { return getSet("focus_apps"); }
    public Set<String> whitelist() { return getSet("whitelist"); }

    public boolean toggleFocus(String pkg) {
        Set<String> s = focusApps();
        boolean added = !s.contains(pkg);
        if (added) s.add(pkg); else s.remove(pkg);
        putSet("focus_apps", s);
        return added;
    }

    public boolean toggleWhitelist(String pkg) {
        Set<String> s = whitelist();
        boolean added = !s.contains(pkg);
        if (added) s.add(pkg); else s.remove(pkg);
        putSet("whitelist", s);
        return added;
    }

    public boolean autoKillBg() { return sp.getBoolean("auto_kill_bg", true); }
    public boolean killOnExit() { return sp.getBoolean("kill_on_exit", false); }
    /** Optimasi RAM otomatis setelah HP menyala ulang (default aktif). */
    public boolean bootOptimize() { return sp.getBoolean("boot_optimize", true); }
    public void setBootOptimize(boolean v) { sp.edit().putBoolean("boot_optimize", v).apply(); }

    public boolean bootPending() { return sp.getBoolean("boot_pending", false); }
    public void setBootPending(boolean v) { sp.edit().putBoolean("boot_pending", v).apply(); }

    /** Tema: 0 ikuti sistem, 1 terang, 2 gelap. */
    public int themeMode() { return sp.getInt("theme_mode", 0); }
    public void setThemeMode(int v) { sp.edit().putInt("theme_mode", v).apply(); }

    public int themeId() { return sp.getInt("theme_id", 0); }
    public void setThemeId(int v) { sp.edit().putInt("theme_id", v).apply(); }
    public boolean glassStyle() { return sp.getBoolean("glass_style", false); }
    public void setGlassStyle(boolean v) { sp.edit().putBoolean("glass_style", v).apply(); }
    public boolean onboardingDone() { return sp.getBoolean("onboarding_done", false); }
    public void setOnboardingDone(boolean v) { sp.edit().putBoolean("onboarding_done", v).apply(); }
    public String userPreset() { return sp.getString("user_preset", "balanced"); }
    public void setUserPreset(String v) { sp.edit().putString("user_preset", v).apply(); }
    public float uiScale() { return sp.getFloat("ui_scale", 1f); }
    public void setUiScale(float v) { sp.edit().putFloat("ui_scale", v).apply(); }
    public boolean chargeGuard() { return sp.getBoolean("charge_guard", true); }
    public void setChargeGuard(boolean v) { sp.edit().putBoolean("charge_guard", v).apply(); }
    public boolean autoRestrict() { return sp.getBoolean("auto_restrict", true); }
    public void setAutoRestrict(boolean v) { sp.edit().putBoolean("auto_restrict", v).apply(); }
    public boolean bandwidthSaver() { return sp.getBoolean("bandwidth_saver", false); }
    public void setBandwidthSaver(boolean v) { sp.edit().putBoolean("bandwidth_saver", v).apply(); }
    public boolean overlay() { return sp.getBoolean("overlay", false); }
    public boolean autoKillSuspicious() { return sp.getBoolean("auto_kill_suspicious", false); }
    public boolean periodicBoost() { return sp.getBoolean("periodic_boost", true); }
    public int lastSeenVersion() { return sp.getInt("last_seen_version", 0); }
    public void setLastSeenVersion(int v) { sp.edit().putInt("last_seen_version", v).apply(); }
    public boolean autoBoostCritical() { return sp.getBoolean("auto_boost_critical", true); }
    public void setAutoBoostCritical(boolean v) { set("auto_boost_critical", v); }
    public boolean focusServiceOn() { return sp.getBoolean("focus_service_on", false); }

    public void set(String key, boolean v) { sp.edit().putBoolean(key, v).apply(); }
    public void setFocusServiceOn(boolean v) { set("focus_service_on", v); }

    public String lastLog() { return sp.getString("last_log", ""); }
    public void setLastLog(String s) { sp.edit().putString("last_log", s).apply(); }

    public String activeFocus() { return sp.getString("active_focus", ""); }
    public void setActiveFocus(String s) { sp.edit().putString("active_focus", s == null ? "" : s).apply(); }

    /** Profil boost: 0 Lembut, 1 Normal, 2 Ekstrem. */
    public int boostProfile() { return sp.getInt("boost_profile", 1); }
    public void setBoostProfile(int v) { sp.edit().putInt("boost_profile", v).apply(); }
    public long boostThresholdKb() {
        switch (boostProfile()) {
            case 0: return 80 * 1024;
            case 2: return 0;
            default: return 20 * 1024;
        }
    }
    public String boostProfileName() {
        switch (boostProfile()) {
            case 0: return "Lembut";
            case 2: return "Ekstrem";
            default: return "Normal";
        }
    }

    public int statBoosts() { return sp.getInt("stat_boosts", 0); }
    public int statKilled() { return sp.getInt("stat_killed", 0); }
    public long statFreedKb() { return sp.getLong("stat_freed_kb", 0); }
    private static final Object STAT_LOCK = new Object();

    /** Statistik atomik antar-instance/thread dalam proses (v4.19.3). */
    public void addStats(int killed, long freedKb) {
        synchronized (STAT_LOCK) {
            sp.edit()
                    .putInt("stat_boosts", statBoosts() + 1)
                    .putInt("stat_killed", statKilled() + killed)
                    .putLong("stat_freed_kb", statFreedKb() + Math.max(0, freedKb))
                    .commit();
        }
    }


    public boolean coolMode() { return sp.getBoolean("cool_mode", false); }
    public void setCoolMode(boolean v) { sp.edit().putBoolean("cool_mode", v).apply(); }

    public long lastBoostAt() { return sp.getLong("last_boost_at", 0); }
    public void setLastBoostAt(long t) {
        synchronized (STAT_LOCK) {
            sp.edit().putLong("last_boost_at", t).apply();
        }
    }
}
