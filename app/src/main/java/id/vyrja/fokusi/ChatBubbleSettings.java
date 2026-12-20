package id.vyrja.fokusi;

import android.content.Context;
import android.content.SharedPreferences;

/** Preferensi Bubble Apps & Smart Chat Bubble terpisah dan super ringan. */
public final class ChatBubbleSettings {
    private static final String PREF = "ramzy_bubble";
    private final SharedPreferences sp;

    public ChatBubbleSettings(Context c) {
        sp = c.getApplicationContext().getSharedPreferences(PREF, Context.MODE_PRIVATE);
    }

    public boolean universalChat() { return sp.getBoolean("universal_chat", false); }
    public void setUniversalChat(boolean v) { sp.edit().putBoolean("universal_chat", v).apply(); }

    public boolean bubbleNotif() { return sp.getBoolean("bubble_notif", false); }
    public void setBubbleNotif(boolean v) { sp.edit().putBoolean("bubble_notif", v).apply(); }

    public boolean anyActive() { return universalChat() || bubbleNotif(); }

    public boolean preview() { return sp.getBoolean("preview", true); }
    public void setPreview(boolean v) { sp.edit().putBoolean("preview", v).apply(); }

    public boolean hideContent() { return sp.getBoolean("hide_content", false); }
    public void setHideContent(boolean v) { sp.edit().putBoolean("hide_content", v).apply(); }

    public boolean excludeGroups() { return sp.getBoolean("exclude_groups", false); }
    public void setExcludeGroups(boolean v) { sp.edit().putBoolean("exclude_groups", v).apply(); }

    public boolean multiWindow() { return sp.getBoolean("multi_window", false); }
    public void setMultiWindow(boolean v) { sp.edit().putBoolean("multi_window", v).apply(); }

    /** Mode super ringan otomatis saat game/app Focus sedang aktif (default ON). */
    public boolean gameSafe() { return sp.getBoolean("game_safe", true); }
    public void setGameSafe(boolean v) { sp.edit().putBoolean("game_safe", v).apply(); }

    /** Auto-hibernate renderer WebView yang diminimalkan saat game fokus / RAM padat. */
    public boolean autoHibernate() { return sp.getBoolean("auto_hibernate", true); }
    public void setAutoHibernate(boolean v) { sp.edit().putBoolean("auto_hibernate", v).apply(); }

    public int winW() { return sp.getInt("win_w", 0); }
    public int winH() { return sp.getInt("win_h", 0); }
    public int winX() { return sp.getInt("win_x", Integer.MIN_VALUE); }
    public int winY() { return sp.getInt("win_y", Integer.MIN_VALUE); }

    public void saveWinBounds(int w, int h, int x, int y) {
        sp.edit().putInt("win_w", w).putInt("win_h", h).putInt("win_x", x).putInt("win_y", y).apply();
    }

    public int previewW() { return sp.getInt("preview_w", 0); }
    public void setPreviewW(int w) { sp.edit().putInt("preview_w", w).apply(); }

    public int stackX() { return sp.getInt("stack_x", Integer.MIN_VALUE); }
    public int stackY() { return sp.getInt("stack_y", Integer.MIN_VALUE); }
    public void saveStackPos(int x, int y) {
        sp.edit().putInt("stack_x", x).putInt("stack_y", y).apply();
    }

    /** Ukuran orb bubble (dp): 44-80, default 60. */
    public int orbSizeDp() {
        return Math.max(44, Math.min(80, sp.getInt("orb_size_dp", 60)));
    }
    public void setOrbSizeDp(int dp) {
        sp.edit().putInt("orb_size_dp", Math.max(44, Math.min(80, dp))).apply();
    }

    /** Posisi orb tunggal (UnifiedBubbleHub): x hanya menandai sisi kiri/kanan. */
    public int orbX() { return sp.getInt("orb_x", Integer.MIN_VALUE); }
    public int orbY() { return sp.getInt("orb_y", Integer.MIN_VALUE); }
    public void saveOrbPos(int x, int y) {
        sp.edit().putInt("orb_x", x).putInt("orb_y", y).apply();
    }
}
