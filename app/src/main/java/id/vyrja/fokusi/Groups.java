package id.vyrja.fokusi;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.List;

/** Grup Bekukan (v4.18.0, analisis 3.4): grup bernama berisi paket aplikasi. */
public final class Groups {
    private Groups() {}

    public static final class Group {
        public String name;
        public List<String> pkgs = new ArrayList<>();
    }

    public static List<Group> load(Prefs p) {
        List<Group> out = new ArrayList<>();
        try {
            JSONArray arr = new JSONArray(p.getStr("freeze_groups", "[]"));
            for (int i = 0; i < arr.length(); i++) {
                JSONObject o = arr.optJSONObject(i);
                if (o == null) continue;
                Group g = new Group();
                g.name = o.optString("name", "");
                JSONArray pkgs = o.optJSONArray("pkgs");
                if (pkgs != null) {
                    for (int j = 0; j < pkgs.length(); j++) {
                        String s = pkgs.optString(j, "");
                        if (!s.isEmpty()) g.pkgs.add(s);
                    }
                }
                if (!g.name.isEmpty()) out.add(g);
            }
        } catch (Throwable ignored) { }
        return out;
    }

    public static void save(Prefs p, List<Group> groups) {
        try {
            JSONArray arr = new JSONArray();
            for (Group g : groups) {
                JSONObject o = new JSONObject();
                o.put("name", g.name);
                JSONArray pkgs = new JSONArray();
                for (String s : g.pkgs) pkgs.put(s);
                o.put("pkgs", pkgs);
                arr.put(o);
            }
            p.setStr("freeze_groups", arr.toString());
        } catch (Throwable ignored) { }
    }

    /** Aplikasi chat/alarm/kalender: peringatkan sebelum dibekukan. */
    public static boolean isSensitive(String pkg, String label) {
        String s = (pkg + " " + (label == null ? "" : label)).toLowerCase(java.util.Locale.ROOT);
        String[] keys = {"whatsapp", "telegram", "messenger", "instagram", "discord",
                "signal", "line", "viber", "wechat", "alarm", "clock", "calendar",
                "kalender", "jam", "gmail", "outlook", "bank", "wallet", "dana", "ovo",
                "gopay", "shopee", "tokopedia"};
        for (String k : keys) if (s.contains(k)) return true;
        return false;
    }
}
