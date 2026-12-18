<p align="center">
  <img src="docs/banner.png" alt="TV Tools: atur aplikasi Android TV dari HP kamu" width="100%">
</p>

<p align="center">
  <img alt="Android 9+" src="https://img.shields.io/badge/Android-9%2B-3DDC84?logo=android&logoColor=white">
  <img alt="Kotlin" src="https://img.shields.io/badge/Kotlin-Jetpack%20Compose-7F52FF?logo=kotlin&logoColor=white">
  <img alt="Lisensi MIT" src="https://img.shields.io/badge/Lisensi-MIT-2F5BEA">
  <img alt="Tanpa analitik" src="https://img.shields.io/badge/Analitik-tidak%20ada-16A34A">
</p>

# TV Tools

**Pasang APK dan hapus aplikasi di Android TV langsung dari HP, lewat Wi-Fi. Tanpa laptop, tanpa kabel.**

*Install and uninstall apps on your Android TV straight from your phone over Wi-Fi (ADB). No laptop, no cable.*

TV Tools adalah aplikasi Android kecil yang berbicara ADB dengan TV di jaringan yang sama. Aplikasi ini dibuat sebagai **pendamping** [cleanyourtv-app](https://github.com/udhaykumarbala/cleanyourtv-app): aplikasi itu mengurus debloat dan restore, sedangkan TV Tools mengisi dua hal yang tidak ada di sana, yaitu **memasang APK dari penyimpanan HP** dan **menghapus aplikasi pilihan sendiri**.

## Fitur

| | |
|---|---|
| **Hubungkan** | Masukkan IP TV, tekan Hubungkan, lalu izinkan di layar TV. IP terakhir diingat. |
| **Install APK** | Pilih beberapa file APK dari penyimpanan HP, atau pilih satu folder sekali saja. Semua `.apk` di folder itu tampil sebagai daftar centang dan bisa dipasang sekaligus. |
| **Uninstall** | Muat daftar aplikasi dari TV, centang, lalu hapus dengan konfirmasi. App sistem disembunyikan kecuali kamu mencentang "App sistem". |
| **Paket dilindungi** | Paket penting seperti Settings, SystemUI, dan Play Store tidak bisa dicentang. |
| **Log langsung** | Setiap langkah dan kode error dari TV tampil di layar, dengan penjelasan singkat untuk error umum. |
| **Mode gelap** | Mengikuti pengaturan HP. |

## Cara kerja

```
HP (TV Tools)  ──Wi-Fi, TCP 5555──▶  TV (adbd)
   │                                   ├─ pm list packages
   │  APK dari penyimpanan HP          ├─ install (stream)
   └─ disalin ke cache, lalu dikirim ──┴─ pm uninstall --user 0
```

- Aplikasi memakai klien ADB sendiri, tanpa perlu `adb` di laptop. Kode ADB-nya diambil dari [cleanyourtv-app](https://github.com/udhaykumarbala/cleanyourtv-app).
- Satu-satunya koneksi jaringan adalah ke alamat IP TV yang kamu ketik. Tidak ada server, akun, atau analitik. Izin `INTERNET` hanya dipakai untuk membuka koneksi ke TV itu.
- Kunci ADB dibuat sekali dan disimpan di penyimpanan privat aplikasi. TV akan menampilkan sidik jarinya saat meminta izin.

## Mulai cepat

### 1. Siapkan TV
1. Aktifkan **Developer options**, lalu **ADB debugging** / **Network debugging**. Biasanya: Settings > About > tekan *Build* tujuh kali.
2. Catat alamat IP TV (Settings > Network).
3. Pastikan HP dan TV ada di **Wi-Fi yang sama**.

### 2. Pasang aplikasi di HP
Unduh `app-debug.apk` dari artifact **tvtools-apk** di tab *Actions*, atau build sendiri (lihat di bawah).

> **Penting untuk pengguna di Indonesia, Brasil, Singapura, dan Thailand.**
> Sejak 30 September 2026, Android mulai menerapkan *developer verification* di perangkat bersertifikasi. TV Tools belum terdaftar sebagai milik developer terverifikasi, jadi pemasangan manual dari file APK bisa diblokir. Dua cara yang masih bisa dipakai:
>
> - **ADB dari laptop:** `adb install -r app-debug.apk` (USB debugging aktif).
> - **Alur lanjutan Android:** Developer options > **Apps from unverified developers** > nyalakan **Allow apps from unverified developers**, lalu autentikasi dengan kunci layar. Ada masa tunggu 24 jam, dan menunya muncul bertahap sesuai pembaruan sistem HP.
>
> Detail dan jadwalnya bisa berubah. Lihat [Android developer verification](https://developer.android.com/developer-verification/guides).

### 3. Pakai
1. Buka TV Tools, isi IP TV, tekan **Hubungkan**.
2. Pertama kali, pilih **Izinkan** di layar TV dan centang "Selalu izinkan".
3. Tab **Install APK**: pilih file atau folder, centang, lalu **Pasang terpilih**.
4. Tab **Uninstall**: **Muat daftar**, centang, lalu **Hapus terpilih**.

## Build sendiri

**Android Studio:** buka folder proyek, tunggu Gradle sync, lalu jalankan `.\gradlew.bat assembleDebug` di Terminal (Linux/macOS: `./gradlew assembleDebug`). Hasilnya ada di `app/build/outputs/apk/debug/app-debug.apk`.

**GitHub Actions (tanpa Android Studio):** unggah proyek ke repository GitHub. Workflow `Build APK` jalan otomatis dan menghasilkan artifact `tvtools-apk`.

Kebutuhan: JDK 21 dan Android SDK (compileSdk 37). Aplikasi berjalan di **Android 9 (API 28)** ke atas.

## Struktur proyek

```
app/            Aplikasi Android (Jetpack Compose, Material 3)
adb/wire        Protokol ADB (dari cleanyourtv-app, berbasis dadb)
adb/session     Sesi ADB: exec, install, koneksi
core/model      Tipe data bersama
build-logic/    Plugin konvensi Gradle
```

## Catatan dan batasan

- **Status:** proyek pribadi. Pemasangan APK dan pemuatan daftar aplikasi sudah dicoba di Xiaomi Mi Box 3 (Android 9). Fitur hapus belum banyak diuji di perangkat lain, jadi **gunakan dengan hati-hati**.
- **Belum didukung:** file `.apks` / `.xapk` (split APK), dan TV yang hanya punya *Wireless debugging* dengan kode pairing (harus lewat port 5555).
- **Menghapus aplikasi** memakai `pm uninstall --user 0`. Untuk app sistem, ini hanya menghapus untuk pengguna utama, dan bisa dikembalikan dengan:
  ```
  adb shell cmd package install-existing <nama.paket>
  ```
  Aplikasi yang kamu pasang sendiri dihapus sepenuhnya dan tidak bisa dikembalikan dengan perintah itu.
- Daftar paket yang dilindungi tidak lengkap. Jangan menghapus app sistem kalau kamu tidak yakin fungsinya.
- Untuk debloat otomatis berdasarkan daftar komunitas, dan restore dengan snapshot, pakai [cleanyourtv-app](https://github.com/udhaykumarbala/cleanyourtv-app).

## Kredit dan lisensi

- Klien ADB (`adb/`, `core/model`) berasal dari [cleanyourtv-app](https://github.com/udhaykumarbala/cleanyourtv-app) (lisensi MIT), yang sebagian berbasis [dadb](https://github.com/mobile-dev-inc/dadb) (Apache 2.0).
- Proyek ini tidak berafiliasi resmi dengan Clean Your TV maupun cleanyourtv-app.
- Lisensi: [MIT](LICENSE). Pemberitahuan pihak ketiga ada di [THIRD-PARTY-NOTICES](THIRD-PARTY-NOTICES) dan `adb/wire/NOTICE`.

Gunakan hanya pada perangkat milikmu sendiri.
