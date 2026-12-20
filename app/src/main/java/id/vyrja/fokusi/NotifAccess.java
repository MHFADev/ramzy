package id.vyrja.fokusi;

import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.provider.Settings;
import android.text.TextUtils;

/** Helper cek & buka pengaturan Akses Notifikasi untuk Smart Chat Bubble. */
public final class NotifAccess {
    private NotifAccess() { }

    public static boolean isEnabled(Context ctx) {
        try {
            String flat = Settings.Secure.getString(
                    ctx.getContentResolver(), "enabled_notification_listeners");
            if (TextUtils.isEmpty(flat)) return false;
            ComponentName target = new ComponentName(ctx, ChatNotificationListener.class);
            String full = target.flattenToString();
            String shortName = target.flattenToShortString();
            String[] parts = flat.split(":");
            for (int i = 0; i < parts.length; i++) {
                String p = parts[i];
                if (full.equalsIgnoreCase(p) || shortName.equalsIgnoreCase(p)) return true;
                ComponentName cn = ComponentName.unflattenFromString(p);
                if (cn != null && ctx.getPackageName().equals(cn.getPackageName())
                        && ChatNotificationListener.class.getName().equals(cn.getClassName())) {
                    return true;
                }
            }
        } catch (Throwable ignored) { }
        return false;
    }

    public static void openSettings(Context ctx) {
        try {
            Intent i = new Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS);
            i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            ctx.startActivity(i);
        } catch (Throwable t) {
            try {
                Intent fallback = new Intent(Settings.ACTION_SETTINGS);
                fallback.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                ctx.startActivity(fallback);
            } catch (Throwable ignored) { }
        }
    }
}
