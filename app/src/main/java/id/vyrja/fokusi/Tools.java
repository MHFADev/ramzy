package id.vyrja.fokusi;

import java.io.File;
import java.util.Locale;

/** Util berkas kecil yang masih dipakai: hapus rekursif cache & mime APK update. */
public final class Tools {
    private Tools() {}

    public static String ext(File f) {
        String n = f.getName().toLowerCase(Locale.ROOT);
        int i = n.lastIndexOf('.'); return i < 0 ? "" : n.substring(i + 1);
    }

    public static String mime(File f) {
        String e = ext(f);
        switch (e) {
            case "jpg": case "jpeg": case "png": case "gif": case "webp": case "bmp": return "image/*";
            case "mp4": case "mkv": case "webm": case "avi": case "mov": return "video/*";
            case "mp3": case "wav": case "ogg": case "flac": case "m4a": return "audio/*";
            case "pdf": return "application/pdf";
            case "apk": return "application/vnd.android.package-archive";
            case "zip": case "rar": case "7z": case "tar": case "gz": return "application/zip";
            case "txt": case "md": case "log": case "json": case "xml": case "csv": return "text/plain";
            default: return "*/*";
        }
    }

    public static boolean deleteRec(File f) {
        if (f == null) return false;
        if (f.isDirectory()) { File[] k = f.listFiles(); if (k != null) for (File c : k) deleteRec(c); }
        return f.delete();
    }
}
