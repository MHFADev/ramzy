# Ramzy — RAM Manager & Focus Mode

Ramzy adalah aplikasi Android ringan untuk memantau dan membebaskan RAM,
mengelola aplikasi yang berjalan, dan menjaga sesi fokus/game tetap lega —
dirancang untuk HP dengan RAM terbatas. Tanpa iklan, tanpa tracker, semua
data tetap di perangkat.

- Package: `id.vyrja.fokusi`
- Min. Android: 8.0 (API 26) · Target: Android 15 (API 35)
- Bahasa UI: Bahasa Indonesia, English, Español (mengikuti region perangkat,
  bisa diganti manual)
- Ukuran APK: di bawah 1 MB, tanpa Compose/AndroidX UI/WebView

## Fitur

- **Dashboard** — pemakaian RAM real-time (persen, terpakai, bebas, puncak),
  ring + sparkline RAM, aplikasi latar belakang terboros, Boost satu ketuk.
- **Task Manager** — daftar aplikasi berjalan urut RAM (refresh otomatis
  3 detik), cari/filter, End Task, End All Non-Sistem, whitelist, bekukan
  (freeze) aplikasi.
- **Focus Mode** — pilih aplikasi/game fokus; selama aplikasi itu di depan,
  aplikasi latar belakang lain dibersihkan berkala. Aplikasi fokus yang sedang
  di depan, sistem, keyboard, launcher, SMS/telepon bawaan, Shizuku, dan
  whitelist tidak pernah disentuh. Profil boost Lembut/Normal/Ekstrem,
  kill-on-exit, penghemat bandwidth, kapsul overlay RAM + ping, tile Quick
  Settings "Ramzy Boost".
- **Keamanan** — pemindaian aplikasi mencurigakan (heuristik sideload, tanpa
  ikon launcher, overlay + aksesibilitas, dll.) dan auditor izin privasi
  (kamera, mikrofon, lokasi, overlay, aksesibilitas).
- **Jaringan** — IP lokal/publik, ping, DNS lookup, speedtest, pemindai LAN
  dan port, panduan Wireless Debugging untuk Shizuku.
- **Cas & Panas** — info baterai (level, suhu, tegangan, arus, kesehatan),
  penjaga panas saat mengecas, Smart Guard RAM kritis.
- **Hapus Bawaan HP (debloat)** — hapus aplikasi bawaan semua merek tanpa root
  via Shizuku (`pm uninstall --user 0`, bisa dipulihkan); hapus permanen dari
  partisi sistem khusus root dengan backup APK dulu.
- **Pengaturan** — bahasa, whitelist semua aplikasi terpasang, 6 tema warna,
  mode terang/gelap/sistem, 3 ukuran UI, DPI & rasio layar, cek update.

## Akses istimewa: root / Shizuku / terbatas

Ramzy bekerja dalam tiga tingkat akses, dipilih otomatis dari yang terkuat:

1. **Root** (`su`) — akses penuh, termasuk hapus permanen aplikasi sistem.
2. **Shizuku / Shizuku+ / Shizuku-Next** — tanpa root, lewat UserService
   Shizuku (identitas shell). Ini jalur yang direkomendasikan untuk HP
   non-root: nyalakan Wireless Debugging → buka Shizuku → Pairing/Start →
   beri izin ke Ramzy. Shizuku tidak bisa auto-start setelah restart tanpa
   root, jadi setelah reboot Shizuku perlu dinyalakan lagi.
3. **Terbatas** — tanpa keduanya, Ramzy hanya bisa membunuh proses latar
   belakang biasa (`killBackgroundProcesses`); force-stop penuh tidak
   mungkin di mode ini.

Aplikasi Shizuku yang terdeteksi otomatis masuk whitelist dan tidak akan
pernah dibunuh/dibekukan/dihapus oleh Ramzy.

## Build dari source

Tanpa Gradle. Kebutuhan: JDK 17+, Android SDK (platform `android-35`,
build-tools `35.0.0`), `python3`, `curl`.

```sh
export ANDROID_HOME=/path/ke/Android/Sdk
./build.sh
# hasil: dist/Ramzy-v4.15.3-unsigned.apk
```

`build.sh` mengunduh AAR Shizuku API 13.1.5 (`api`, `provider`, `shared`,
`aidl`) dari Maven Central bila belum ada di `.deps/shizuku/`.

Signing opsional lewat env — tanpa itu APK dihasilkan unsigned (misalnya
untuk F-Droid yang menandatangani sendiri):

```sh
KEYSTORE_PATH=/path/keystore.jks KEYSTORE_PASS=... KEY_ALIAS=... KEY_PASS=... ./build.sh
# hasil: dist/Ramzy-v4.15.3.apk
```

Versi bisa dioverride: `VERSION_CODE=49 VERSION_NAME=4.15.4 ./build.sh`.

## Update & donasi

Ramzy punya pemeriksa update sendiri yang membaca satu file JSON statis
(`update.json` di repo ini) dan membuka halaman rilis GitHub bila ada versi
baru. Semua fitur gratis; donasi sukarela untuk kreator lewat
[Saweria](https://saweria.co/MHFADev).

## Kredit & lisensi

Dibuat oleh **Hilmi (MHFADev)**.

Ramzy dilisensikan di bawah **GNU General Public License v3.0** — lihat
[LICENSE](LICENSE).

Komponen pihak ketiga:

- [Shizuku API](https://github.com/RikkaApps/Shizuku-API) 13.1.5 — MIT License
- Font [Plus Jakarta Sans](https://github.com/tokotype/PlusJakartaSans) —
  SIL Open Font License 1.1
- Ikon/maskot Ramzy — karya kreator, ikut lisensi GPL-3.0 repo ini
