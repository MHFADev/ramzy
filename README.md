# Ramzy — RAM Manager & Focus Mode

Versi basis: **v4.19.5 (versionCode 65)** — belum publish, menunggu audit independen.

Aplikasi Android ultra-ringan (APK ±70 KB, UI vektor murni tanpa WebView/Compose)
untuk monitor RAM real-time, task manager ala Windows, detektor proses
mencurigakan, dan Focus Mode game booster.

Dibangun dari `Prd_Ram_Manager_Focus_Mode.md` + `Design.md` (Playful Bento &
Soft Friendly Light). Aset visual berupa SVG terstruktur di `assets/svg/`,
diterjemahkan ke Canvas/VectorDrawable di dalam aplikasi.

## Fitur
- **Dashboard** — RAM real-time (ActivityManager + /proc/meminfo), bento
  ringkasan, quick action Boost/Focus/Scan/Overlay, sparkline riwayat,
  banner status Root/Shizuku/Shizuku+, kartu izin.
- **Task Manager** — proses terurut RAM terbesar (dumpsys meminfo), label
  Sistem/Non-Sistem, End Task per aplikasi, End All Non-System, whitelist
  (bintang), pencarian & filter. Proses sistem terkunci.
- **Focus Mode** — daftar fokus (Game / Aplikasi Biasa / Fokus Saya),
  tombol Fokuskan + Buka (▶). Saat aplikasi fokus tampil di layar,
  aplikasi latar besar di-force-stop ringan berkala (maks 8, RSS >=140MB
  via `ps` Shizuku/root, tiap 5 menit). Deep boost (kill-all/trim-caches)
  hanya manual dashboard/tile/widget; semua jalur otomatis ringan dan
  fail-closed bila foreground tidak diketahui (keepPkg bukan bukti
  foreground; fallback statistik basi untuk app yang sudah pause ditolak).
  **Semua jalur otomatis melindungi seluruh aplikasi fokus**, media yang
  sedang diputar (`dumpsys media_session` saat Shizuku/root), dan VPN
  aktif (ConnectivityManager/shell). Sistem, keyboard, launcher,
  SMS/telepon bawaan, Shizuku/Shizuku+, Ramzy, dan whitelist tidak disentuh.
  Non-Root jujur 0 target bila RAM per-app tak terlihat.
  Opsi: Auto-Kill Background, Kill App on Exit, Pembersihan Berkala,
  Overlay kapsul RAM (bisa digeser).
- **Security** — heuristik lokal (sideloaded, ikon tersembunyi, overlay +
  accessibility, install-packages, SMS+internet, background boros RAM),
  skor risiko, Kill / Info Aplikasi, Auto-Kill Mencurigakan.

## Akses
1. **Root** (`su`) — kontrol penuh.
2. **Shizuku / Shizuku+** (non-root) — terdeteksi dua-duanya
   (`moe.shizuku.privileged.api` & `af.shizuku.plus.api`); shell berjalan
   lewat UserService resmi Shizuku API 13 (`PrivService`, uid shell).
3. **Terbatas** — tanpa keduanya, End Task jatuh ke killBackgroundProcesses.

Izin sekali atur: Usage Access (deteksi foreground), Overlay (opsional),
Notifikasi (status Focus Mode). Semua data lokal, tanpa server.

## Build (di VM, tanpa Gradle/GitHub Actions)
Toolchain: Temurin JDK 17 + Android SDK platform 35/build-tools 35 di
`~/workspace/tools/android/` (diunduh langsung; sdkmanager tidak bisa lewat
proxy VM). Pipeline `build.sh`:
aapt2 → aidl → javac → d8 → zipalign → apksigner.
Keystore rilis TIDAK ikut di zip ini dan password-nya tidak ditulis di repo.
Build resmi bertanda tangan hanya oleh vyrja cats (signing sama, install timpa).

```bash
KEYSTORE_PASS=... ./build.sh   # hasil: dist/Ramzy-v4.19.5.apk (build.sh sanitasi env)
```

Tes parser: `tests/TestParser.java` (7 tes, lulus).

## Catatan QA
- APK terverifikasi apksigner (v2+v3), minSdk 26, targetSdk 35.
- Belum diuji di perangkat fisik — laporan error dari pengguna adalah
  sumber kebenaran berikutnya.
- Skill "Unlimited SVG" (Baidu) adalah model image-to-SVG 6,67 GB yang
  butuh GPU NVIDIA; tidak bisa jalan di VM ini. Aset dibuat sebagai SVG
  terstruktur yang digambar tangan dengan semangat yang sama.
