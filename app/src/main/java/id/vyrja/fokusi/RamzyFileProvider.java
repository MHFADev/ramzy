package id.vyrja.fokusi;

import android.content.ContentProvider;
import android.content.ContentValues;
import android.database.Cursor;
import android.database.MatrixCursor;
import android.net.Uri;
import android.os.ParcelFileDescriptor;
import android.provider.OpenableColumns;
import android.webkit.MimeTypeMap;

import java.io.File;
import java.io.FileNotFoundException;

/**
 * ContentProvider ringan tanpa AndroidX untuk membuka & membagikan berkas
 * secara aman di Android 7–15 tanpa FileUriExposedException.
 */
public class RamzyFileProvider extends ContentProvider {
    public static final String AUTHORITY = "id.vyrja.fokusi.files";

    public static Uri uriFor(File f) {
        return new Uri.Builder()
                .scheme("content")
                .authority(AUTHORITY)
                .path(f.getAbsolutePath())
                .build();
    }

    private File fileFromUri(Uri uri) {
        // Kunci keras: hanya berkas di filesDir/updates (APK update),
        // canonical path menolak traversal ".." keluar folder itu.
        try {
            String p = uri.getPath();
            if (p == null || getContext() == null) return null;
            File base = new File(getContext().getFilesDir(), "updates").getCanonicalFile();
            File f = new File(p).getCanonicalFile();
            if (!f.getPath().startsWith(base.getPath() + File.separator)) return null;
            return f;
        } catch (Exception e) { return null; }
    }

    @Override public boolean onCreate() { return true; }

    @Override
    public Cursor query(Uri uri, String[] projection, String selection, String[] selectionArgs, String sortOrder) {
        File f = fileFromUri(uri);
        String[] cols = projection != null ? projection
                : new String[]{OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE};
        MatrixCursor mc = new MatrixCursor(cols, 1);
        if (f != null && f.exists()) {
            Object[] row = new Object[cols.length];
            for (int i = 0; i < cols.length; i++) {
                if (OpenableColumns.DISPLAY_NAME.equals(cols[i])) row[i] = f.getName();
                else if (OpenableColumns.SIZE.equals(cols[i])) row[i] = f.length();
            }
            mc.addRow(row);
        }
        return mc;
    }

    @Override
    public String getType(Uri uri) {
        File f = fileFromUri(uri);
        if (f == null) return "*/*";
        String ext = Tools.ext(f);
        String mime = MimeTypeMap.getSingleton().getMimeTypeFromExtension(ext);
        return mime != null ? mime : Tools.mime(f);
    }

    @Override
    public ParcelFileDescriptor openFile(Uri uri, String mode) throws FileNotFoundException {
        File f = fileFromUri(uri);
        if (f == null || !f.exists()) throw new FileNotFoundException("Berkas tidak ditemukan");
        int m = ParcelFileDescriptor.MODE_READ_ONLY; // read-only selalu
        return ParcelFileDescriptor.open(f, m);
    }

    @Override public Uri insert(Uri uri, ContentValues values) { return null; }
    @Override public int delete(Uri uri, String selection, String[] selectionArgs) { return 0; }
    @Override public int update(Uri uri, ContentValues values, String selection, String[] selectionArgs) { return 0; }
}
