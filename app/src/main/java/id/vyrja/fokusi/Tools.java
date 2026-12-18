package id.vyrja.fokusi;

import java.io.*;
import java.net.*;
import java.security.MessageDigest;
import java.text.SimpleDateFormat;
import java.util.*;
import java.util.concurrent.*;
import java.util.zip.*;

/** Logika File Manager premium + alat jaringan Ramzy (semua lokal). */
public final class Tools {
    private Tools() {}

    // ---------- Berkas ----------
    public static String fmtSize(long b) {
        if (b < 1024) return b + " B";
        String[] u = {"KB","MB","GB","TB"}; double v = b;
        int i = -1; while (v >= 1024 && i < 3) { v /= 1024; i++; }
        return String.format(Locale.US, "%.1f %s", v, u[i]);
    }
    public static String fmtDate(long t) {
        return new SimpleDateFormat("dd MMM yyyy HH:mm", Locale.forLanguageTag("id")).format(new Date(t));
    }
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
    public static boolean isText(File f) {
        return Arrays.asList("txt","md","log","json","xml","csv","ini","cfg","properties","java","kt","py","js","html","css","sh").contains(ext(f));
    }
    public static boolean isImage(File f) {
        return Arrays.asList("jpg","jpeg","png","gif","webp","bmp","heic").contains(ext(f));
    }
    public static boolean isVideo(File f) {
        return Arrays.asList("mp4","mkv","webm","avi","mov","3gp","flv","m4v").contains(ext(f));
    }
    public static boolean isAudio(File f) {
        return Arrays.asList("mp3","wav","ogg","flac","m4a","aac","opus").contains(ext(f));
    }
    public static boolean isDocument(File f) {
        return Arrays.asList("pdf","doc","docx","xls","xlsx","ppt","pptx","txt","md","csv","json","xml","log").contains(ext(f));
    }
    public static boolean isArchive(File f) {
        return Arrays.asList("zip","rar","7z","tar","gz","bz2","xz").contains(ext(f));
    }
    public static boolean isApk(File f) {
        return "apk".equals(ext(f));
    }
    public static boolean isTrashFile(File f) {
        String e = ext(f);
        return Arrays.asList("tmp","temp","bak","chk","dmp","log").contains(e);
    }
    public static long dirSize(File f) {
        long s = 0; int visited = 0;
        ArrayDeque<File> stack = new ArrayDeque<>(); stack.push(f);
        while (!stack.isEmpty() && visited < 20000) {
            File c = stack.pop(); visited++;
            if (c.isFile()) s += c.length();
            else { File[] k = c.listFiles(); if (k != null) for (File x : k) stack.push(x); }
        }
        return s;
    }
    public static boolean deleteRec(File f) {
        if (f.isDirectory()) { File[] k = f.listFiles(); if (k != null) for (File c : k) deleteRec(c); }
        return f.delete();
    }
    public static void copyRec(File src, File dst) throws IOException {
        if (src.isDirectory()) {
            if (!dst.exists() && !dst.mkdirs()) throw new IOException("Gagal membuat folder");
            File[] k = src.listFiles();
            if (k != null) for (File c : k) copyRec(c, new File(dst, c.getName()));
        } else {
            try (InputStream in = new FileInputStream(src); OutputStream out = new FileOutputStream(dst)) {
                byte[] buf = new byte[65536]; int n;
                while ((n = in.read(buf)) > 0) out.write(buf, 0, n);
            }
        }
    }
    public static File unique(File dir, String name) {
        File f = new File(dir, name);
        if (!f.exists()) return f;
        int dot = name.lastIndexOf('.');
        String base = dot > 0 ? name.substring(0, dot) : name;
        String suf = dot > 0 ? name.substring(dot) : "";
        for (int i = 1; ; i++) {
            f = new File(dir, base + " (" + i + ")" + suf);
            if (!f.exists()) return f;
        }
    }
    public static void zipFiles(List<File> files, File outZip) throws IOException {
        try (ZipOutputStream z = new ZipOutputStream(new BufferedOutputStream(new FileOutputStream(outZip)))) {
            for (File f : files) zipAdd(z, f, f.getName());
        }
    }
    private static void zipAdd(ZipOutputStream z, File f, String name) throws IOException {
        if (f.isDirectory()) {
            File[] k = f.listFiles();
            if (k == null || k.length == 0) { z.putNextEntry(new ZipEntry(name + "/")); z.closeEntry(); return; }
            for (File c : k) zipAdd(z, c, name + "/" + c.getName());
        } else {
            z.putNextEntry(new ZipEntry(name));
            try (InputStream in = new FileInputStream(f)) {
                byte[] buf = new byte[65536]; int n;
                while ((n = in.read(buf)) > 0) z.write(buf, 0, n);
            }
            z.closeEntry();
        }
    }
    public static int unzip(File zip, File destDir) throws IOException {
        if (!destDir.exists()) destDir.mkdirs();
        String canon = destDir.getCanonicalPath();
        int count = 0;
        try (ZipInputStream z = new ZipInputStream(new BufferedInputStream(new FileInputStream(zip)))) {
            ZipEntry e; byte[] buf = new byte[65536];
            while ((e = z.getNextEntry()) != null) {
                File out = new File(destDir, e.getName());
                if (!out.getCanonicalPath().startsWith(canon)) continue; // anti zip-slip
                if (e.isDirectory()) { out.mkdirs(); continue; }
                if (out.getParentFile() != null) out.getParentFile().mkdirs();
                try (OutputStream os = new FileOutputStream(out)) {
                    int n; while ((n = z.read(buf)) > 0) os.write(buf, 0, n);
                }
                count++;
            }
        }
        return count;
    }
    public static List<String> zipList(File zip, int max) throws IOException {
        List<String> out = new ArrayList<>();
        try (ZipFile z = new ZipFile(zip)) {
            Enumeration<? extends ZipEntry> en = z.entries();
            while (en.hasMoreElements() && out.size() < max) {
                ZipEntry e = en.nextElement();
                out.add(e.getName() + (e.isDirectory() ? "" : "  (" + fmtSize(e.getSize()) + ")"));
            }
        }
        return out;
    }
    public static String sha256(File f) throws Exception {
        MessageDigest md = MessageDigest.getInstance("SHA-256");
        try (InputStream in = new FileInputStream(f)) {
            byte[] buf = new byte[65536]; int n;
            while ((n = in.read(buf)) > 0) md.update(buf, 0, n);
        }
        StringBuilder sb = new StringBuilder();
        for (byte b : md.digest()) sb.append(String.format("%02x", b));
        return sb.toString();
    }
    public static String readText(File f, int maxBytes) throws IOException {
        try (InputStream in = new FileInputStream(f)) {
            ByteArrayOutputStream bos = new ByteArrayOutputStream();
            byte[] buf = new byte[8192]; int n, total = 0;
            while ((n = in.read(buf)) > 0 && total < maxBytes) { bos.write(buf, 0, n); total += n; }
            return bos.toString("UTF-8");
        }
    }
    /** Cari rekursif nama berkas (dibatasi agar tidak membebani). */
    public static List<File> search(File root, String q, int max) {
        List<File> out = new ArrayList<>();
        ArrayDeque<File> stack = new ArrayDeque<>(); stack.push(root);
        String needle = q.toLowerCase(Locale.ROOT); int visited = 0;
        while (!stack.isEmpty() && out.size() < max && visited < 8000) {
            File d = stack.pop(); visited++;
            File[] k = d.listFiles(); if (k == null) continue;
            for (File c : k) {
                if (c.getName().toLowerCase(Locale.ROOT).contains(needle)) out.add(c);
                if (c.isDirectory() && !c.getName().startsWith(".")) stack.push(c);
                if (out.size() >= max) break;
            }
        }
        return out;
    }
    /** Berkas terbesar rekursif. */
    public static List<File> largest(File root, int max) {
        List<File> all = new ArrayList<>();
        ArrayDeque<File> stack = new ArrayDeque<>(); stack.push(root); int visited = 0;
        while (!stack.isEmpty() && visited < 12000) {
            File d = stack.pop(); visited++;
            File[] k = d.listFiles(); if (k == null) continue;
            for (File c : k) {
                if (c.isDirectory()) { if (!c.getName().startsWith(".")) stack.push(c); }
                else if (c.length() > 1024 * 1024) all.add(c);
            }
        }
        all.sort((a, b) -> Long.compare(b.length(), a.length()));
        return all.size() > max ? all.subList(0, max) : all;
    }

    /** Ringkasan kategori penyimpanan & sampah (dibatasi maks 25.000 entri agar cepat). */
    public static final class StorageStats {
        public long imgBytes, vidBytes, audBytes, docBytes, apkBytes, zipBytes, otherBytes, trashBytes;
        public int imgCount, vidCount, audCount, docCount, apkCount, zipCount, otherCount, trashCount;
        public final List<File> trashFiles = new ArrayList<>();
        public final List<File> emptyDirs = new ArrayList<>();
        public int totalFiles, totalDirs;
        public long totalBytes() {
            return imgBytes + vidBytes + audBytes + docBytes + apkBytes + zipBytes + otherBytes;
        }
    }

    public static StorageStats storageBreakdown(File root) {
        StorageStats st = new StorageStats();
        ArrayDeque<File> stack = new ArrayDeque<>();
        stack.push(root);
        int visited = 0;
        while (!stack.isEmpty() && visited < 25000) {
            File d = stack.pop();
            visited++;
            File[] k = d.listFiles();
            if (k == null) continue;
            if (k.length == 0 && !d.equals(root)) {
                String p = d.getAbsolutePath();
                if (!p.contains("/Android/data") && !p.contains("/Android/obb") && !d.getName().startsWith(".")) {
                    st.emptyDirs.add(d);
                }
                continue;
            }
            for (File c : k) {
                if (c.isDirectory()) {
                    st.totalDirs++;
                    if (!c.getName().startsWith(".") && !c.getName().equals("Android")) stack.push(c);
                } else {
                    st.totalFiles++;
                    long len = c.length();
                    if (isTrashFile(c)) {
                        st.trashBytes += len; st.trashCount++;
                        if (st.trashFiles.size() < 500) st.trashFiles.add(c);
                    }
                    if (isImage(c)) { st.imgBytes += len; st.imgCount++; }
                    else if (isVideo(c)) { st.vidBytes += len; st.vidCount++; }
                    else if (isAudio(c)) { st.audBytes += len; st.audCount++; }
                    else if (isDocument(c)) { st.docBytes += len; st.docCount++; }
                    else if (isApk(c)) { st.apkBytes += len; st.apkCount++; }
                    else if (isArchive(c)) { st.zipBytes += len; st.zipCount++; }
                    else { st.otherBytes += len; st.otherCount++; }
                }
            }
        }
        return st;
    }

    /** Hapus berkas temp & folder kosong secara aman. */
    public static int cleanJunk(StorageStats st) {
        int removed = 0;
        for (File f : st.trashFiles) if (f.exists() && f.delete()) removed++;
        for (File d : st.emptyDirs) if (d.exists() && d.isDirectory()) {
            String[] k = d.list();
            if (k != null && k.length == 0 && d.delete()) removed++;
        }
        return removed;
    }

    /** Hitung MD5, SHA-1, dan SHA-256 dalam satu kali baca stream. */
    public static String[] hashes(File f) throws Exception {
        MessageDigest md5 = MessageDigest.getInstance("MD5");
        MessageDigest sha1 = MessageDigest.getInstance("SHA-1");
        MessageDigest sha256 = MessageDigest.getInstance("SHA-256");
        try (InputStream in = new BufferedInputStream(new FileInputStream(f))) {
            byte[] buf = new byte[65536]; int n;
            while ((n = in.read(buf)) > 0) {
                md5.update(buf, 0, n);
                sha1.update(buf, 0, n);
                sha256.update(buf, 0, n);
            }
        }
        return new String[]{hex(md5.digest()), hex(sha1.digest()), hex(sha256.digest())};
    }
    private static String hex(byte[] bytes) {
        StringBuilder sb = new StringBuilder(bytes.length * 2);
        for (byte b : bytes) sb.append(String.format("%02x", b));
        return sb.toString();
    }

    private static String quickHeadTailHash(File f) throws Exception {
        long len = f.length();
        if (len <= 131072) return sha256(f);
        MessageDigest md = MessageDigest.getInstance("SHA-256");
        byte[] buf = new byte[65536];
        try (RandomAccessFile raf = new RandomAccessFile(f, "r")) {
            raf.readFully(buf); md.update(buf);
            raf.seek(len - 65536);
            raf.readFully(buf); md.update(buf);
        }
        return hex(md.digest());
    }

    /** Deteksi berkas duplikat (kelompok ukuran sama -> pre-hash 128KB -> SHA-256 penuh). */
    public static List<List<File>> findDuplicates(File root) {
        Map<Long, List<File>> bySize = new HashMap<>();
        ArrayDeque<File> stack = new ArrayDeque<>();
        stack.push(root);
        int visited = 0;
        while (!stack.isEmpty() && visited < 15000) {
            File d = stack.pop(); visited++;
            File[] k = d.listFiles(); if (k == null) continue;
            for (File c : k) {
                if (c.isDirectory()) {
                    if (!c.getName().startsWith(".") && !c.getName().equals("Android")) stack.push(c);
                } else if (c.length() >= 1024) {
                    bySize.computeIfAbsent(c.length(), x -> new ArrayList<>()).add(c);
                }
            }
        }
        List<List<File>> dupes = new ArrayList<>();
        for (List<File> sameSize : bySize.values()) {
            if (sameSize.size() < 2) continue;
            Map<String, List<File>> byQuick = new HashMap<>();
            for (File f : sameSize) {
                try {
                    byQuick.computeIfAbsent(quickHeadTailHash(f), x -> new ArrayList<>()).add(f);
                } catch (Exception ignored) {}
            }
            for (List<File> sameQuick : byQuick.values()) {
                if (sameQuick.size() < 2) continue;
                Map<String, List<File>> byFull = new HashMap<>();
                for (File f : sameQuick) {
                    try {
                        byFull.computeIfAbsent(f.length() <= 131072 ? "same" : sha256(f), x -> new ArrayList<>()).add(f);
                    } catch (Exception ignored) {}
                }
                for (List<File> g : byFull.values()) {
                    if (g.size() >= 2) {
                        g.sort(Comparator.comparingLong(File::lastModified));
                        dupes.add(g);
                    }
                }
            }
        }
        dupes.sort((a, b) -> Long.compare(
                (long) (b.size() - 1) * b.get(0).length(),
                (long) (a.size() - 1) * a.get(0).length()));
        return dupes.size() > 60 ? dupes.subList(0, 60) : dupes;
    }

    /** Ganti nama massal mempertahankan ekstensi asli. */
    public static int batchRename(List<File> files, String prefix, int startNum) {
        int ok = 0; int num = startNum;
        for (File f : files) {
            if (!f.exists() || f.getParentFile() == null) continue;
            String e = (!f.isDirectory() && !ext(f).isEmpty()) ? "." + ext(f) : "";
            String targetName = prefix + String.format(Locale.US, "%02d", num++) + e;
            File dst = unique(f.getParentFile(), targetName);
            if (f.renameTo(dst)) ok++;
        }
        return ok;
    }

    /** Entri ZIP terstruktur untuk penjelajah ZIP tanpa ekstrak penuh. */
    public static final class ZipEntryInfo {
        public final String name;
        public final long size;
        public final long compressedSize;
        public final boolean isDir;
        public final long time;
        public ZipEntryInfo(String name, long size, long compressedSize, boolean isDir, long time) {
            this.name = name; this.size = size; this.compressedSize = compressedSize;
            this.isDir = isDir; this.time = time;
        }
    }

    public static List<ZipEntryInfo> zipEntries(File zip, int max) throws IOException {
        List<ZipEntryInfo> out = new ArrayList<>();
        try (ZipFile z = new ZipFile(zip)) {
            Enumeration<? extends ZipEntry> en = z.entries();
            while (en.hasMoreElements() && out.size() < max) {
                ZipEntry e = en.nextElement();
                out.add(new ZipEntryInfo(e.getName(), e.getSize(), e.getCompressedSize(), e.isDirectory(), e.getTime()));
            }
        }
        out.sort((a, b) -> {
            if (a.isDir != b.isDir) return a.isDir ? -1 : 1;
            return a.name.compareToIgnoreCase(b.name);
        });
        return out;
    }

    public static byte[] readZipEntryBytes(File zip, String entryName, int maxBytes) throws IOException {
        try (ZipFile z = new ZipFile(zip)) {
            ZipEntry e = z.getEntry(entryName);
            if (e == null) throw new IOException("Entri tidak ditemukan");
            try (InputStream in = z.getInputStream(e); ByteArrayOutputStream bos = new ByteArrayOutputStream()) {
                byte[] buf = new byte[16384]; int n, total = 0;
                while ((n = in.read(buf)) > 0 && total < maxBytes) {
                    int take = Math.min(n, maxBytes - total);
                    bos.write(buf, 0, take);
                    total += take;
                }
                return bos.toByteArray();
            }
        }
    }

    public static File extractSingleZipEntry(File zip, String entryName, File destDir) throws IOException {
        if (!destDir.exists()) destDir.mkdirs();
        String canon = destDir.getCanonicalPath();
        String baseName = new File(entryName).getName();
        if (baseName.isEmpty()) throw new IOException("Bukan berkas");
        File out = unique(destDir, baseName);
        if (!out.getCanonicalPath().startsWith(canon)) throw new IOException("Path tidak aman");
        try (ZipFile z = new ZipFile(zip)) {
            ZipEntry e = z.getEntry(entryName);
            if (e == null) throw new IOException("Entri tidak ditemukan");
            try (InputStream in = z.getInputStream(e); OutputStream os = new FileOutputStream(out)) {
                byte[] buf = new byte[65536]; int n;
                while ((n = in.read(buf)) > 0) os.write(buf, 0, n);
            }
        }
        return out;
    }

    /** Deteksi tipe asli berkas dari Magic Bytes (header biner), bukan dari ekstensi. */
    public static String[] detectMagicType(File f) throws IOException {
        byte[] head = new byte[32];
        int read = 0;
        try (InputStream in = new FileInputStream(f)) {
            while (read < head.length) {
                int n = in.read(head, read, head.length - read);
                if (n <= 0) break;
                read += n;
            }
        }
        StringBuilder hx = new StringBuilder();
        for (int i = 0; i < Math.min(read, 12); i++) {
            if (i > 0) hx.append(' ');
            hx.append(String.format("%02X", head[i] & 0xFF));
        }
        String type = "Biner / Tidak Dikenal";
        if (read == 0) type = "Berkas Kosong (0 byte)";
        else if (starts(head, read, 0x50, 0x4B, 0x03, 0x04) || starts(head, read, 0x50, 0x4B, 0x05, 0x06))
            type = "Arsip ZIP / APK / DOCX / JAR (PK)";
        else if (starts(head, read, 0x52, 0x61, 0x72, 0x21)) type = "Arsip RAR";
        else if (starts(head, read, 0x37, 0x7A, 0xBC, 0xAF, 0x27, 0x1C)) type = "Arsip 7-Zip (.7z)";
        else if (starts(head, read, 0x1F, 0x8B)) type = "Arsip GZIP (.gz)";
        else if (starts(head, read, 0x89, 0x50, 0x4E, 0x47)) type = "Gambar PNG";
        else if (starts(head, read, 0xFF, 0xD8, 0xFF)) type = "Gambar JPEG";
        else if (starts(head, read, 0x47, 0x49, 0x46, 0x38)) type = "Gambar GIF";
        else if (starts(head, read, 0x52, 0x49, 0x46, 0x46)) {
            String tag = read >= 12 ? new String(head, 8, 4) : "";
            type = "WEBP".equals(tag) ? "Gambar WebP" : ("WAVE".equals(tag) ? "Audio WAV" : "Container RIFF");
        }
        else if (starts(head, read, 0x25, 0x50, 0x44, 0x46)) type = "Dokumen PDF";
        else if (starts(head, read, 0x7F, 0x45, 0x4C, 0x46)) type = "ELF Native Binary (.so / Linux Exec)";
        else if (starts(head, read, 0x64, 0x65, 0x78, 0x0A)) type = "Android DEX Bytecode";
        else if (starts(head, read, 0x49, 0x44, 0x33) || starts(head, read, 0xFF, 0xFB)) type = "Audio MP3";
        else if (read >= 12 && head[4] == 'f' && head[5] == 't' && head[6] == 'y' && head[7] == 'p')
            type = "Media MP4 / M4A / HEIC (ISO BMFF)";
        else if (starts(head, read, 0x4F, 0x67, 0x67, 0x53)) type = "Audio/Video OGG";
        else if (starts(head, read, 0x66, 0x4C, 0x61, 0x43)) type = "Audio FLAC";
        else if (starts(head, read, 0x53, 0x51, 0x4C, 0x69, 0x74, 0x65)) type = "Database SQLite 3";
        else {
            boolean ascii = true;
            for (int i = 0; i < read; i++) {
                int b = head[i] & 0xFF;
                if (b < 9 || (b > 13 && b < 32) || b == 127) { ascii = false; break; }
            }
            if (ascii) type = "Teks / Script / JSON / XML (Plain UTF-8/ASCII)";
        }
        return new String[]{type, hx.toString()};
    }
    private static boolean starts(byte[] b, int len, int... sig) {
        if (len < sig.length) return false;
        for (int i = 0; i < sig.length; i++) if ((b[i] & 0xFF) != sig[i]) return false;
        return true;
    }

    /** Hex + ASCII dump ringkas (8 byte/baris agar muat rapi di layar HP). */
    public static String hexDump(File f, long offset, int maxBytes) throws IOException {
        byte[] buf = new byte[maxBytes];
        int n = 0;
        try (RandomAccessFile raf = new RandomAccessFile(f, "r")) {
            if (offset > 0) raf.seek(offset);
            while (n < maxBytes) {
                int r = raf.read(buf, n, maxBytes - n);
                if (r <= 0) break;
                n += r;
            }
        }
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < n; i += 8) {
            sb.append(String.format(Locale.US, "%06X: ", offset + i));
            StringBuilder asc = new StringBuilder();
            for (int j = 0; j < 8; j++) {
                if (i + j < n) {
                    int v = buf[i + j] & 0xFF;
                    sb.append(String.format(Locale.US, "%02X ", v));
                    asc.append(v >= 32 && v < 127 ? (char) v : '.');
                } else {
                    sb.append("   ");
                }
            }
            sb.append(' ').append(asc).append('\n');
        }
        return sb.toString();
    }

    /** Pencari teks di dalam isi berkas (Grep) di folder aktif. */
    public static final class GrepHit {
        public final File file;
        public final int line;
        public final String preview;
        public GrepHit(File file, int line, String preview) {
            this.file = file; this.line = line; this.preview = preview;
        }
    }
    public static List<GrepHit> grepContent(File root, String query, int maxHits) {
        List<GrepHit> hits = new ArrayList<>();
        String needle = query.toLowerCase(Locale.ROOT);
        ArrayDeque<File> stack = new ArrayDeque<>();
        stack.push(root);
        int visited = 0;
        while (!stack.isEmpty() && hits.size() < maxHits && visited < 4000) {
            File d = stack.pop(); visited++;
            File[] k = d.listFiles(); if (k == null) continue;
            for (File c : k) {
                if (c.isDirectory()) {
                    if (!c.getName().startsWith(".") && !c.getName().equals("Android")) stack.push(c);
                } else if (isText(c) && c.length() > 0 && c.length() <= 1_500_000) {
                    try (BufferedReader br = new BufferedReader(new InputStreamReader(new FileInputStream(c), "UTF-8"))) {
                        String ln; int num = 0;
                        while ((ln = br.readLine()) != null) {
                            num++;
                            if (ln.toLowerCase(Locale.ROOT).contains(needle)) {
                                String trim = ln.trim();
                                if (trim.length() > 90) trim = trim.substring(0, 90) + "...";
                                hits.add(new GrepHit(c, num, trim));
                                break;
                            }
                        }
                    } catch (Exception ignored) {}
                }
                if (hits.size() >= maxHits) break;
            }
        }
        return hits;
    }

    /** Bandingkan 2 berkas (ukuran, SHA-256, dan diff baris jika keduanya teks). */
    public static String compareFiles(File a, File b) throws Exception {
        String hA = sha256(a), hB = sha256(b);
        boolean same = hA.equals(hB);
        StringBuilder sb = new StringBuilder();
        sb.append("File A: ").append(a.getName()).append(" (").append(fmtSize(a.length())).append(")\n");
        sb.append("File B: ").append(b.getName()).append(" (").append(fmtSize(b.length())).append(")\n");
        sb.append("Status: ").append(same ? "IDENTIK (SHA-256 sama persis)" : "BERBEDA").append("\n");
        sb.append("Selisih ukuran: ").append(fmtSize(Math.abs(a.length() - b.length()))).append("\n");
        if (!same && isText(a) && isText(b) && a.length() <= 512_000 && b.length() <= 512_000) {
            String[] la = readText(a, 512_000).split("\r?\n", -1);
            String[] lb = readText(b, 512_000).split("\r?\n", -1);
            int maxL = Math.max(la.length, lb.length), shown = 0;
            sb.append("\nPerbedaan baris:\n");
            for (int i = 0; i < maxL && shown < 40; i++) {
                String s1 = i < la.length ? la[i] : "<EOF>";
                String s2 = i < lb.length ? lb[i] : "<EOF>";
                if (!s1.equals(s2)) {
                    sb.append("L").append(i + 1).append(" A: ").append(s1).append("\n");
                    sb.append("L").append(i + 1).append(" B: ").append(s2).append("\n");
                    shown++;
                }
            }
            if (shown == 0) sb.append("(Perbedaan hanya di line-ending CRLF/LF)");
        }
        return sb.toString();
    }

    /** Hapus aman (Shredder): timpa isi berkas dengan byte acak + nol sebelum dihapus. */
    public static boolean secureShred(File f) {
        if (!f.exists() || !f.isFile()) return false;
        long len = f.length();
        try (RandomAccessFile raf = new RandomAccessFile(f, "rw")) {
            byte[] buf = new byte[65536];
            new java.security.SecureRandom().nextBytes(buf);
            raf.seek(0);
            long rem = len;
            while (rem > 0) {
                int w = (int) Math.min(buf.length, rem);
                raf.write(buf, 0, w);
                rem -= w;
            }
            Arrays.fill(buf, (byte) 0);
            raf.seek(0);
            rem = len;
            while (rem > 0) {
                int w = (int) Math.min(buf.length, rem);
                raf.write(buf, 0, w);
                rem -= w;
            }
            raf.getFD().sync();
        } catch (Exception ignored) {}
        File tmp = new File(f.getParentFile(), "shred_" + System.nanoTime() + ".tmp");
        if (f.renameTo(tmp)) return tmp.delete();
        return f.delete();
    }

    /** Pecah berkas besar menjadi beberapa bagian .part001, .part002, ... */
    public static int splitFile(File f, long chunkBytes) throws IOException {
        if (chunkBytes < 1024) throw new IOException("Ukuran bagian minimal 1 KB");
        int part = 1;
        byte[] buf = new byte[65536];
        try (InputStream in = new BufferedInputStream(new FileInputStream(f))) {
            while (true) {
                File out = new File(f.getParentFile(), f.getName() + String.format(Locale.US, ".part%03d", part));
                long written = 0;
                int first = in.read(buf, 0, (int) Math.min(buf.length, chunkBytes));
                if (first <= 0) break;
                try (OutputStream os = new BufferedOutputStream(new FileOutputStream(out))) {
                    os.write(buf, 0, first);
                    written += first;
                    while (written < chunkBytes) {
                        int r = in.read(buf, 0, (int) Math.min(buf.length, chunkBytes - written));
                        if (r <= 0) break;
                        os.write(buf, 0, r);
                        written += r;
                    }
                }
                part++;
            }
        }
        return part - 1;
    }

    /** Gabungkan kembali berkas .part001, .part002, ... menjadi berkas utuh. */
    public static File joinParts(File firstPart) throws IOException {
        String name = firstPart.getName();
        String base = name.replaceAll("\\.part\\d+$", "");
        File out = unique(firstPart.getParentFile(), base);
        byte[] buf = new byte[65536];
        try (OutputStream os = new BufferedOutputStream(new FileOutputStream(out))) {
            for (int part = 1; ; part++) {
                File p = new File(firstPart.getParentFile(), base + String.format(Locale.US, ".part%03d", part));
                if (!p.exists()) break;
                try (InputStream in = new BufferedInputStream(new FileInputStream(p))) {
                    int n;
                    while ((n = in.read(buf)) > 0) os.write(buf, 0, n);
                }
            }
        }
        return out;
    }

    // ---------- Jaringan ----------
    public static long pingMs(String host, int timeoutMs) {
        try {
            InetAddress a = InetAddress.getByName(host);
            long t0 = System.nanoTime();
            boolean ok = a.isReachable(timeoutMs);
            if (!ok) { // fallback TCP 443/80
                for (int port : new int[]{443, 80, 53}) {
                    try (Socket s = new Socket()) {
                        t0 = System.nanoTime();
                        s.connect(new InetSocketAddress(a, port), timeoutMs);
                        return (System.nanoTime() - t0) / 1_000_000;
                    } catch (Exception ignored) { }
                }
                return -1;
            }
            return (System.nanoTime() - t0) / 1_000_000;
        } catch (Exception e) { return -1; }
    }
    public static List<String> dnsLookup(String host) {
        List<String> out = new ArrayList<>();
        try {
            for (InetAddress a : InetAddress.getAllByName(host)) out.add(a.getHostAddress());
        } catch (Exception e) { out.add("Gagal: " + e.getMessage()); }
        return out;
    }
    public static boolean portOpen(String host, int port, int timeoutMs) {
        try (Socket s = new Socket()) {
            s.connect(new InetSocketAddress(host, port), timeoutMs);
            return true;
        } catch (Exception e) { return false; }
    }
    /** Pindai subnet /24 lokal: host hidup + hostname. */
    public static List<String> scanLan(String localIp) throws Exception {
        String prefix = localIp.substring(0, localIp.lastIndexOf('.') + 1);
        ExecutorService pool = Executors.newFixedThreadPool(32);
        List<Future<String>> futs = new ArrayList<>();
        for (int i = 1; i < 255; i++) {
            final String ip = prefix + i;
            futs.add(pool.submit(() -> {
                try {
                    InetAddress a = InetAddress.getByName(ip);
                    if (a.isReachable(400)) {
                        String name = a.getCanonicalHostName();
                        return ip + (name.equals(ip) ? "" : "  •  " + name)
                                + (ip.equals(localIp) ? "  (HP ini)" : "");
                    }
                } catch (Exception ignored) { }
                return null;
            }));
        }
        List<String> out = new ArrayList<>();
        for (Future<String> f : futs) { String r = f.get(); if (r != null) out.add(r); }
        pool.shutdownNow();
        out.sort(Comparator.comparingInt(s -> Integer.parseInt(s.split("\\.")[3].split(" ")[0])));
        return out;
    }
    /** Speedtest unduh dari endpoint Cloudflare (publik), hasil Mbps. */
    public static double speedTestMbps(int seconds) throws Exception {
        long bytesWanted = 25L * 1024 * 1024;
        URL url = new URL("https://speed.cloudflare.com/__down?bytes=" + bytesWanted);
        HttpURLConnection c = (HttpURLConnection) url.openConnection();
        c.setConnectTimeout(8000); c.setReadTimeout(15000);
        c.setRequestProperty("User-Agent", "Ramzy/3.0");
        long total = 0; long t0 = System.nanoTime();
        try (InputStream in = c.getInputStream()) {
            byte[] buf = new byte[65536]; int n;
            while ((n = in.read(buf)) > 0) {
                total += n;
                if ((System.nanoTime() - t0) / 1e9 >= seconds) break;
            }
        }
        double sec = (System.nanoTime() - t0) / 1e9;
        return sec <= 0 ? 0 : (total * 8.0 / 1e6) / sec;
    }
    public static String publicIp() {
        for (String u : new String[]{"https://api.ipify.org", "https://ifconfig.me/ip"}) {
            try {
                HttpURLConnection c = (HttpURLConnection) new URL(u).openConnection();
                c.setConnectTimeout(6000); c.setReadTimeout(6000);
                try (BufferedReader r = new BufferedReader(new InputStreamReader(c.getInputStream()))) {
                    String s = r.readLine(); if (s != null && !s.trim().isEmpty()) return s.trim();
                }
            } catch (Exception ignored) { }
        }
        return "tidak terdeteksi";
    }
}
