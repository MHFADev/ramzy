package id.vyrja.fokusi;

import android.content.Context;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.PrintWriter;
import java.io.StringWriter;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;

/**
 * Crash log lokal (v4.18.0, perbaikan 10): stack trace terakhir disimpan di
 * perangkat, bisa dilihat/disalin/dibagikan pengguna. Tidak ada kirim
 * otomatis ke mana pun.
 */
public final class CrashLog {
    private CrashLog() {}

    private static boolean installed = false;

    public static void install(final Context ctx) {
        if (installed) return;
        installed = true;
        final Context app = ctx.getApplicationContext();
        final Thread.UncaughtExceptionHandler prev =
                Thread.getDefaultUncaughtExceptionHandler();
        Thread.setDefaultUncaughtExceptionHandler((thread, error) -> {
            try {
                StringWriter sw = new StringWriter();
                error.printStackTrace(new PrintWriter(sw));
                String stamp = new SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.US)
                        .format(new Date());
                String body = "Ramzy crash " + stamp + "\nThread: "
                        + thread.getName() + "\n\n" + sw;
                if (body.length() > 24_000) body = body.substring(0, 24_000);
                try (FileOutputStream out = new FileOutputStream(file(app), false)) {
                    out.write(body.getBytes("UTF-8"));
                }
            } catch (Throwable ignored) { }
            if (prev != null) prev.uncaughtException(thread, error);
        });
    }

    private static File file(Context ctx) {
        return new File(ctx.getFilesDir(), "crash.txt");
    }

    public static String read(Context ctx) {
        try {
            File f = file(ctx);
            if (!f.exists()) return "";
            byte[] buf = new byte[(int) Math.min(f.length(), 32_768)];
            try (FileInputStream in = new FileInputStream(f)) {
                int n = in.read(buf);
                if (n <= 0) return "";
                return new String(buf, 0, n, "UTF-8");
            }
        } catch (Throwable e) {
            return "";
        }
    }

    public static void clear(Context ctx) {
        try { file(ctx).delete(); } catch (Throwable ignored) { }
    }
}
