package id.vyrja.fokusi;

import android.view.View;
import android.view.ViewGroup;
import android.widget.EditText;
import android.widget.TextView;

import java.util.HashMap;
import java.util.Map;

/**
 * Mesin lokalisasi 3 bahasa (id / en / es) terpusat & cepat (O(1) HashMap).
 * - Ketika pengguna memilih bahasa manual (id / en / es), SELALU ikuti pilihan manual.
 * - Ketika "auto", ikuti region/bahasa perangkat via Ui.appLang(prefs).
 * - Mendukung terjemahan teks tepat, pola dinamis berangka, serta hint EditText.
 */
public final class Lang {
    private static final String[][] ENTRIES = {
        // Navigasi, header & status mode
        {"Beranda", "Home", "Inicio"},
        {"Task", "Tasks", "Tareas"},
        {"Focus", "Focus", "Enfoque"},
        {"Lainnya", "More", "Mas"},
        {"Kontrol Penuh", "Full Control", "Control Total"},
        {"Non-Root", "No Root", "Sin Root"},
        {"Sambungkan Shizuku", "Connect Shizuku", "Conectar Shizuku"},
        {"Belum Cek", "Not Scanned", "Sin revisar"},
        {"Penggunaan RAM", "RAM Usage", "Uso de RAM"},
        {"Mode Terbatas", "Limited Mode", "Modo Limitado"},
        {"Shizuku Aktif", "Shizuku Active", "Shizuku Activo"},
        {"Root Aktif", "Root Active", "Root Activo"},
        {"Muat ulang data", "Refresh data", "Actualizar datos"},
        {"Memuat ulang data...", "Refreshing data...", "Actualizando datos..."},

        // Dashboard
        {"Boost RAM", "Boost RAM", "Optimizar RAM"},
        {"Boost Sekarang", "Boost Now", "Optimizar ahora"},
        {"Optimasi Cepat", "Quick Optimize", "Optimizacion rapida"},
        {"RAM Terpakai", "RAM Used", "RAM usada"},
        {"RAM Bebas", "Free RAM", "RAM libre"},
        {"Total RAM", "Total RAM", "RAM total"},
        {"Bebas", "Free", "Libre"},
        {"Terpakai", "Used", "Usada"},
        {"Suhu", "Temp", "Temp"},
        {"Suhu Baterai", "Battery Temperature", "Temperatura de bateria"},
        {"Baterai", "Battery", "Bateria"},
        {"Status", "Status", "Estado"},
        {"Statistik", "Stats", "Estadisticas"},
        {"Aksi Cepat", "Quick Actions", "Acciones rapidas"},
        {"Dihentikan", "Stopped", "Detenidas"},
        {"Sesi Boost", "Boost Sessions", "Sesiones Boost"},
        {"App Dihentikan", "Apps Stopped", "Apps detenidas"},
        {"RAM Dibebaskan", "RAM Freed", "RAM liberada"},
        {"Riwayat Terakhir", "Last Activity", "Ultima actividad"},
        {"Belum ada riwayat boost", "No boost history yet", "Sin historial de boost"},
        {"Siap digunakan", "Ready to use", "Listo para usar"},
        {"Profil Boost", "Boost Profile", "Perfil de boost"},
        {"Lembut", "Gentle", "Suave"},
        {"Normal", "Balanced", "Normal"},
        {"Ekstrem", "Extreme", "Extremo"},
        {"Mulai Focus", "Start Focus", "Iniciar enfoque"},
        {"Dinginkan", "Cool Down", "Enfriar"},
        {"Dinginkan Sekarang", "Cool Down Now", "Enfriar ahora"},
        {"Trim Cache", "Trim Cache", "Limpiar cache"},
        {"End Task", "End Task", "Finalizar"},
        {"Lihat Semua", "See All", "Ver todo"},
        {"Semua", "All", "Todo"},
        {"Non-Sistem", "User Apps", "No sistema"},
        {"Sistem", "System", "Sistema"},
        {"Dibekukan", "Frozen", "Congeladas"},
        {"Whitelist", "Whitelist", "Lista blanca"},
        {"Terlindungi", "Protected", "Protegida"},

        // Task Manager
        {"Task Manager", "Task Manager", "Gestor de tareas"},
        {"Batasi Background Otomatis", "Auto Restrict Background", "Restringir fondo auto"},
        {"Setelah End Task, aplikasi dibatasi agar tidak menyala ulang sendiri.",
         "After End Task, apps are restricted from restarting on their own.",
         "Tras finalizar, se evita que las apps se reinicien solas."},
        {"Mode terbatas: RAM per-aplikasi & force-stop total butuh Root atau Shizuku/Shizuku+ yang aktif. End Task tetap dicoba via kill background.",
         "Limited mode: per-app RAM & full force-stop require active Root or Shizuku. End Task still tries background kill.",
         "Modo limitado: la RAM por app y el cierre total requieren Root o Shizuku activo."},
        {"Cari aplikasi…", "Search apps...", "Buscar apps..."},
        {"Cari aplikasi...", "Search apps...", "Buscar apps..."},
        {"Cari game atau aplikasi…", "Search games or apps...", "Buscar juegos o apps..."},
        {"Memuat daftar proses…", "Loading process list...", "Cargando procesos..."},
        {"Memuat aplikasi...", "Loading apps...", "Cargando apps..."},
        {"Tidak ada proses di filter ini.", "No processes in this filter.", "No hay procesos en este filtro."},
        {"Coba filter lain, atau tekan Boost RAM di Dashboard.",
         "Try another filter, or tap Boost RAM on Home.",
         "Prueba otro filtro o pulsa Optimizar RAM en Inicio."},
        {"Paksa Berhenti", "Force Stop", "Forzar detencion"},
        {"Bekukan", "Freeze", "Congelar"},
        {"Aktifkan Lagi", "Unfreeze", "Descongelar"},
        {"Buka App", "Open App", "Abrir app"},
        {"Info App", "App Info", "Info de app"},

        // Focus Mode
        {"Focus Mode", "Focus Mode", "Modo enfoque"},
        {"Fokus", "Focus", "Enfoque"},
        {"Mulai Focus Mode", "Start Focus Mode", "Iniciar modo enfoque"},
        {"Berhenti", "Stop", "Detener"},
        {"Hentikan", "Stop", "Detener"},
        {"Mode Dingin (Anti-Panas)", "Cool Mode (Anti-Heat)", "Modo frio (anti-calor)"},
        {"Kurangi polling CPU & batasi background agar HP tetap adem (Non-Root & Shizuku)",
         "Reduce CPU polling & limit background apps to keep your phone cool (No-Root & Shizuku).",
         "Reduce el uso de CPU y fondo para mantener el movil fresco."},
        {"Optimasi Saat HP Menyala", "Optimize on Boot", "Optimizar al iniciar"},
        {"Bersihkan RAM 2 tahap otomatis setelah restart.",
         "Run automatic 2-stage RAM cleanup after restart.",
         "Ejecuta una limpieza de RAM en 2 etapas tras reiniciar."},
        {"Auto-Kill Background", "Auto-Kill Background", "Cerrar fondo auto"},
        {"Hentikan aplikasi non-sistem boros RAM saat fokus aktif.",
         "Stop heavy non-system background apps while Focus is active.",
         "Detiene apps pesadas en segundo plano durante el enfoque."},
        {"Kill App on Exit", "Kill App on Exit", "Cerrar al salir"},
        {"Tutup aplikasi fokus otomatis setelah kamu keluar.",
         "Automatically close the focus app after you leave it.",
         "Cierra automaticamente la app de enfoque al salir."},
        {"Pembersihan Berkala", "Periodic Cleanup", "Limpieza periodica"},
        {"Ulangi pembersihan tiap ±75 detik selama sesi fokus.",
         "Repeat cleanup roughly every 75 seconds during Focus sessions.",
         "Repite la limpieza cada ~75 segundos en sesiones de enfoque."},
        {"Hemat Bandwidth Background", "Background Data Saver", "Ahorro de datos en fondo"},
        {"Batasi jaringan aplikasi lain saat Focus Mode aktif.",
         "Restrict network usage of other apps while Focus Mode is active.",
         "Limita la red de otras apps mientras el modo enfoque esta activo."},
        {"Overlay RAM + Ping", "RAM + Ping Overlay", "Capsula RAM + Ping"},
        {"Kapsul kecil persen RAM & ping melayang di layar.",
         "Small floating capsule showing RAM % and ping on screen.",
         "Pequena capsula flotante con % de RAM y ping."},
        {"Whitelist Otomatis (Chat, Alarm, Musik)",
         "Auto Whitelist (Chat, Alarm, Music)",
         "Lista blanca automatica (Chat, Alarma, Musica)"},
        {"Fokus Saya", "My Focus", "Mi enfoque"},
        {"Game", "Games", "Juegos"},
        {"Aplikasi Biasa", "Regular Apps", "Apps normales"},
        {"Aplikasi Fokus", "Focus Apps", "Apps de enfoque"},

        // Lainnya (Grid 2x2)
        {"Keamanan", "Security", "Seguridad"},
        {"Scan app & audit izin", "Scan apps & permission audit", "Escaneo y permisos"},
        {"Cas & Panas", "Charging & Heat", "Carga y calor"},
        {"Suhu & penjaga baterai", "Temp & battery guard", "Temperatura y bateria"},
        {"Hapus Bawaan HP", "Remove Bloatware", "Quitar bloatware"},
        {"Debloat aman tanpa root", "Safe debloat without root", "Debloat seguro sin root"},
        {"Pengaturan", "Settings", "Ajustes"},
        {"Tema, Update, DPI, Donasi", "Theme, Updates, DPI, Donate", "Tema, Updates, DPI, Donar"},
        {"Smart Guard RAM Kritis", "Critical RAM Smart Guard", "Proteccion RAM critica"},
        {"RAM di atas 85% langsung boost otomatis (cooldown 5 menit).",
         "Auto-boost immediately when RAM exceeds 85% (5 min cooldown).",
         "Optimiza al instante si la RAM supera el 85% (espera 5 min)."},
        {"Penjaga Panas otomatis", "Auto Heat Guard", "Proteccion termica auto"},
        {"Cek suhu tiap menit selama Focus/penjaga aktif; bersihkan background bila >40°C saat ngecas",
         "Check temp every minute while active; clear background if >40C while charging.",
         "Revisa la temperatura cada minuto y limpia el fondo si supera 40C cargando."},
        {"Auto-Kill Mencurigakan", "Auto-Kill Suspicious", "Cerrar sospechosas"},
        {"Langsung hentikan proses mencurigakan setelah pemindaian.",
         "Immediately stop suspicious processes after scanning.",
         "Detiene procesos sospechosos al terminar el escaneo."},
        {"Pindai Sekarang", "Scan Now", "Escanear ahora"},
        {"Hasil Pindai", "Scan Results", "Resultados"},
        {"Temuan", "Findings", "Hallazgos"},
        {"Audit Izin Sensitif", "Sensitive Permission Audit", "Auditoria de permisos"},

        // Pengaturan & Sub-halaman
        {"Tema Tampilan", "Appearance Theme", "Tema"},
        {"Tema & Gaya Tampilan", "Theme & Style", "Tema y estilo"},
        {"Sistem, terang krim, atau gelap hitam logo",
         "System, warm light, or dark obsidian theme",
         "Sistema, claro calido u oscuro"},
        {"Cek Update", "Check Updates", "Buscar actualizaciones"},
        {"Cek Update Sekarang", "Check for Updates Now", "Buscar ahora"},
        {"Versi terpasang, changelog, update tersedia",
         "Installed version, changelog, available updates",
         "Version instalada, cambios y actualizaciones"},
        {"Bahasa", "Language", "Idioma"},
        {"DPI & Rasio Layar", "DPI & Screen Ratio", "DPI y pantalla"},
        {"Template iPhone/Android, manual, rekomendasi aman",
         "iPhone/Android presets, manual, safe recommendations",
         "Plantillas, manual y valores seguros"},
        {"Support Kreator", "Support Creator", "Apoya al creador"},
        {"Donasi sukarela via Saweria untuk mendukung pengembangan Ramzy. Semua fitur tetap 100% gratis.",
         "Voluntary support via Saweria to help keep Ramzy evolving. All features remain 100% free.",
         "Apoyo voluntario por Saweria para seguir mejorando Ramzy. Todo sigue 100% gratis."},
        {"Dukung di Saweria", "Support on Saweria", "Apoyar en Saweria"},
        {"Putar Ulang Intro & Setup Awal", "Replay Intro & Setup", "Repetir intro y configuracion"},
        {"Tentang", "About", "Acerca de"},
        {"Versi", "Version", "Version"},
        {"Izin", "Permissions", "Permisos"},
        {"Akses Penggunaan", "Usage Access", "Acceso de uso"},
        {"Overlay", "Overlay", "Superposicion"},
        {"Notifikasi", "Notifications", "Notificaciones"},
        {"Terang", "Light", "Claro"},
        {"Gelap", "Dark", "Oscuro"},
        {"Otomatis", "Automatic", "Automatico"},
        {"Kecil", "Small", "Pequeno"},
        {"Besar", "Large", "Grande"},
        {"Ukuran Tampilan", "Display Size", "Tamano de pantalla"},
        {"Warna Tema", "Theme Color", "Color del tema"},
        {"Mode Gelap", "Dark Mode", "Modo oscuro"},
        {"Kembali", "Back", "Atras"},
        {"Batal", "Cancel", "Cancelar"},
        {"Simpan", "Save", "Guardar"},
        {"Hapus", "Delete", "Eliminar"},
        {"Buka", "Open", "Abrir"},
        {"Tutup", "Close", "Cerrar"},
        {"Selesai", "Done", "Listo"},
        {"Aktif", "Active", "Activo"},
        {"Nonaktif", "Inactive", "Inactivo"},
        {"Tambah", "Add", "Anadir"},
        {"Ya", "Yes", "Si"},
        {"Muat lagi", "Load more", "Cargar mas"},
    };

    private static final String[][] PHRASES = {
        {" • Shizuku Aktif", " • Shizuku Active", " • Shizuku Activo"},
        {" • Root Aktif", " • Root Active", " • Root Activo"},
        {" • Mode Terbatas", " • Limited Mode", " • Modo Limitado"},
        {" • Non-Root", " • No Root", " • Sin Root"},
        {" proses • diurutkan dari RAM terbesar", " processes • sorted by highest RAM", " procesos • ordenados por RAM"},
        {" proses • RAM per-proses belum tersedia", " processes • per-app RAM unavailable", " procesos • RAM por app no disponible"},
        {" lainnya. Pakai pencarian untuk mempersempit.", " more. Use search to narrow down.", " mas. Usa la busqueda para filtrar."},
        {"Tidak ada aplikasi yang cocok.", "No matching apps found.", "No se encontraron apps."},
        {"masuk whitelist (aman dari boost).", "added to whitelist (safe from boost).", "en lista blanca (protegida)."},
        {"keluar dari whitelist.", "removed from whitelist.", "quitada de la lista blanca."},
        {"aplikasi penting masuk whitelist (aman dari boost).", "essential apps whitelisted.", "apps esenciales protegidas."},
        {"Semua aplikasi penting sudah di whitelist.", "All essential apps are already whitelisted.", "Todas las apps esenciales ya estan protegidas."},
        {"Ubah DPI butuh Root atau Shizuku aktif.", "Changing DPI requires active Root or Shizuku.", "Cambiar DPI requiere Root o Shizuku activo."},
        {"Mengembalikan layar ke bawaan...", "Resetting display to default...", "Restableciendo pantalla..."},
        {"Berhasil. Kalau terasa aneh, tekan Reset ya.", "Done! Tap Reset if anything looks off.", "Listo. Pulsa Restablecer si algo se ve raro."},
        {"Gagal mengubah DPI dari shell.", "Failed to apply DPI from shell.", "No se pudo aplicar el DPI."},
        {"RAM kritis", "Critical RAM", "RAM critica"},
        {"boost otomatis", "auto boost", "boost automatico"},
        {"Shizuku terhubung. Kontrol penuh siap!", "Shizuku connected. Full control ready!", "Shizuku conectado. Control total listo."},
        {"Izin Shizuku ditolak.", "Shizuku permission denied.", "Permiso de Shizuku denegado."},
    };

    private static final Map<String, String[]> EXACT_MAP = new HashMap<>();

    static {
        for (String[] row : ENTRIES) {
            EXACT_MAP.put(row[0], row);
        }
    }

    private Lang() {}

    public static String tr(Prefs prefs, String raw) {
        if (raw == null || raw.isEmpty()) return raw;
        String lang = Ui.appLang(prefs);
        if ("id".equals(lang)) return raw;
        int col = "es".equals(lang) ? 2 : 1;

        String trimmed = raw.trim();
        String[] exact = EXACT_MAP.get(trimmed);
        if (exact != null) return exact[col];

        // Pola dinamis berangka / berparameter
        if (trimmed.startsWith("Aplikasi Fokus (")) {
            return trimmed.replace("Aplikasi Fokus (", "es".equals(lang) ? "Apps de enfoque (" : "Focus Apps (");
        }
        if (trimmed.startsWith("Muat lagi (")) {
            return trimmed.replace("Muat lagi (", "es".equals(lang) ? "Cargar mas (" : "Load more (");
        }
        if (trimmed.startsWith("Terapkan ") && trimmed.endsWith("?")) {
            return trimmed.replace("Terapkan ", "es".equals(lang) ? "Aplicar " : "Apply ");
        }
        if (trimmed.startsWith("Menerapkan DPI ")) {
            return trimmed.replace("Menerapkan DPI ", "es".equals(lang) ? "Aplicando DPI " : "Applying DPI ");
        }
        if (trimmed.startsWith("…dan ")) {
            String out = trimmed.replace("…dan ", "es".equals(lang) ? "...y " : "...and ");
            return applyPhrases(out, col);
        }
        return applyPhrases(raw, col);
    }

    private static String applyPhrases(String s, int col) {
        String out = s;
        for (String[] p : PHRASES) {
            if (out.contains(p[0])) {
                out = out.replace(p[0], p[col]);
            }
        }
        return out;
    }

    /** Terjemahkan seluruh TextView & hint EditText dalam sebuah pohon View. */
    public static void translateTree(Prefs prefs, View v) {
        if (v == null || "id".equals(Ui.appLang(prefs))) return;
        if (v instanceof EditText) {
            EditText et = (EditText) v;
            CharSequence h = et.getHint();
            if (h != null && h.length() > 0) {
                String t = h.toString();
                String nt = tr(prefs, t);
                if (!nt.equals(t)) et.setHint(nt);
            }
        }
        if (v instanceof TextView) {
            TextView tv = (TextView) v;
            CharSequence cs = tv.getText();
            if (cs != null && cs.length() > 0) {
                String t = cs.toString();
                String nt = tr(prefs, t);
                if (!nt.equals(t)) tv.setText(nt);
            }
        }
        if (v instanceof ViewGroup) {
            ViewGroup g = (ViewGroup) v;
            for (int i = 0; i < g.getChildCount(); i++) {
                translateTree(prefs, g.getChildAt(i));
            }
        }
    }
}
