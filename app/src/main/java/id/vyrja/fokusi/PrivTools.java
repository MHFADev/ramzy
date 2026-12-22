package id.vyrja.fokusi;

import android.content.Context;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;

/**
 * Alat power user via shell Shizuku/root yang sudah ada (v4.18.0):
 * standby bucket + AppOps per aplikasi (analisis 3.5), cabut izin (3.6),
 * dan "Pulihkan semua efek Ramzy" (perbaikan 3). Setiap perubahan yang
 * dibuat lewat sini dicatat agar bisa dibalikkan satu per satu.
 */
public final class PrivTools {
    private PrivTools() {}

    public static final String[] BUCKETS = {
            "active", "working_set", "frequent", "rare", "restricted"
    };

    private static boolean safePkg(String pkg) {
        return pkg != null && pkg.matches("[A-Za-z0-9._]+");
    }

    // ---------- Catatan perubahan ----------
    public static final class Change {
        public String pkg;
        public String type;   // bucket | appops | revoke
        public String detail; // nilai/op/izin
        public long at;
    }

    public static List<Change> changes(Prefs p) {
        List<Change> out = new ArrayList<>();
        try {
            JSONArray arr = new JSONArray(p.getStr("priv_changes", "[]"));
            for (int i = 0; i < arr.length(); i++) {
                JSONObject o = arr.optJSONObject(i);
                if (o == null) continue;
                Change c = new Change();
                c.pkg = o.optString("pkg", "");
                c.type = o.optString("type", "");
                c.detail = o.optString("detail", "");
                c.at = o.optLong("at", 0);
                if (!c.pkg.isEmpty()) out.add(c);
            }
        } catch (Throwable ignored) { }
        return out;
    }

    private static void record(Prefs p, String pkg, String type, String detail) {
        List<Change> list = changes(p);
        // Satu entri terbaru per (pkg,type,detail-prefix) agar daftar tidak meledak.
        list.removeIf(c -> c.pkg.equals(pkg) && c.type.equals(type)
                && (type.equals("bucket") || c.detail.startsWith(detail.split(":")[0])));
        Change c = new Change();
        c.pkg = pkg;
        c.type = type;
        c.detail = detail;
        c.at = System.currentTimeMillis();
        list.add(c);
        saveChanges(p, list);
    }

    private static void saveChanges(Prefs p, List<Change> list) {
        try {
            JSONArray arr = new JSONArray();
            for (Change c : list) {
                JSONObject o = new JSONObject();
                o.put("pkg", c.pkg);
                o.put("type", c.type);
                o.put("detail", c.detail);
                o.put("at", c.at);
                arr.put(o);
            }
            p.setStr("priv_changes", arr.toString());
        } catch (Throwable ignored) { }
    }

    // ---------- Bucket & AppOps ----------
    public static boolean setBucket(Context ctx, Prefs p, String pkg, String bucket) {
        if (!Priv.fullControl(ctx) || !safePkg(pkg)
                || Priv.isProtectedPkg(ctx, pkg)) return false;
        boolean known = false;
        for (String b : BUCKETS) if (b.equals(bucket)) known = true;
        if (!known) return false;
        String out = Priv.shell(ctx,
                "cmd activity set-standby-bucket " + pkg + " " + bucket
                        + "; echo RAMZY_OK", 15);
        boolean ok = out != null && out.contains("RAMZY_OK");
        if (ok) record(p, pkg, "bucket", bucket);
        return ok;
    }

    public static String getBucket(Context ctx, String pkg) {
        if (!Priv.fullControl(ctx) || !safePkg(pkg)) return "";
        String out = Priv.shell(ctx,
                "cmd activity get-standby-bucket " + pkg, 10);
        return out == null ? "" : out.trim();
    }

    /** op: RUN_IN_BACKGROUND / WAKE_LOCK; mode: ignore / allow / default. */
    public static boolean setAppOp(Context ctx, Prefs p, String pkg, String op, String mode) {
        if (!Priv.fullControl(ctx) || !safePkg(pkg)
                || Priv.isProtectedPkg(ctx, pkg)) return false;
        if (!op.equals("RUN_IN_BACKGROUND") && !op.equals("RUN_ANY_IN_BACKGROUND")
                && !op.equals("WAKE_LOCK")) return false;
        if (!mode.equals("ignore") && !mode.equals("allow")
                && !mode.equals("default")) return false;
        String out = Priv.shell(ctx,
                "cmd appops set " + pkg + " " + op + " " + mode + "; echo RAMZY_OK", 15);
        boolean ok = out != null && out.contains("RAMZY_OK");
        if (ok) record(p, pkg, "appops", op + ":" + mode);
        return ok;
    }

    public static boolean revokePermission(Context ctx, Prefs p, String pkg, String perm) {
        if (!Priv.fullControl(ctx) || !safePkg(pkg)
                || Priv.isProtectedPkg(ctx, pkg)) return false;
        if (perm == null || !perm.matches("[A-Za-z0-9._]+")) return false;
        String out = Priv.shell(ctx,
                "pm revoke " + pkg + " " + perm + "; echo RAMZY_OK", 15);
        boolean ok = out != null && out.contains("RAMZY_OK");
        if (ok) record(p, pkg, "revoke", perm);
        return ok;
    }

    /** Balikkan satu aplikasi ke bucket aktif + appops default. */
    public static boolean restoreApp(Context ctx, Prefs p, String pkg) {
        if (!Priv.fullControl(ctx) || !safePkg(pkg)) return false;
        String out = Priv.shell(ctx,
                "cmd activity set-standby-bucket " + pkg + " active; "
                        + "cmd appops set " + pkg + " RUN_IN_BACKGROUND default; "
                        + "cmd appops set " + pkg + " RUN_ANY_IN_BACKGROUND default; "
                        + "cmd appops set " + pkg + " WAKE_LOCK default; echo RAMZY_OK", 20);
        boolean ok = out != null && out.contains("RAMZY_OK");
        if (ok) {
            List<Change> list = changes(p);
            list.removeIf(c -> c.pkg.equals(pkg)
                    && (c.type.equals("bucket") || c.type.equals("appops")));
            saveChanges(p, list);
        }
        return ok;
    }

    /**
     * Pulihkan SEMUA efek persisten Ramzy: bucket semua aplikasi non-sistem
     * berikon kembali aktif, appops latar kembali default, restrict-background
     * jaringan dimatikan, profil DND/kecerahan dikembalikan, catatan dibersihkan.
     * Thread latar saja. @return jumlah aplikasi yang diproses.
     */
    public static int restoreAllEffects(Context ctx, Prefs p) {
        Profiles.restoreAll(ctx);
        if (!Priv.fullControl(ctx)) return 0;
        List<Apps.App> apps = Apps.loadAllCached(ctx, false);
        Set<String> keep = Apps.protectedPkgs(ctx, p, null);
        StringBuilder cmd = new StringBuilder();
        int n = 0;
        for (Apps.App a : apps) {
            if (a.system || !a.hasLauncher || keep.contains(a.pkg)
                    || !safePkg(a.pkg)) continue;
            cmd.append("cmd activity set-standby-bucket ").append(a.pkg).append(" active; ");
            cmd.append("cmd appops set ").append(a.pkg).append(" RUN_IN_BACKGROUND default; ");
            cmd.append("cmd appops set ").append(a.pkg).append(" RUN_ANY_IN_BACKGROUND default; ");
            n++;
            if (n % 25 == 0) {
                Priv.shell(ctx, cmd.toString(), 30);
                cmd.setLength(0);
            }
        }
        if (cmd.length() > 0) Priv.shell(ctx, cmd.toString(), 30);
        Priv.setRestrictBackgroundNetwork(ctx, false);
        saveChanges(p, new ArrayList<>());
        return n;
    }
}
