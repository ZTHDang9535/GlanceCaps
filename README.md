<p align="center">
  <img src="docs/icon.png" width="128" alt="Logo ROBIT" />
</p>

<h1 align="center">ROBIT</h1>
<p align="center"><em>Versi yang disempurnakan dari HyperIsland Xiaomi, dengan fitur lebih lengkap untuk informasi instan di layar.</em></p>

<p align="center">
  <a href="https://github.com/nurzenzayn-bot/ROBIT/releases/latest">
    <img src="https://img.shields.io/github/v/release/nurzenzayn-bot/ROBIT?style=flat-square&label=versi&color=3B82F6" alt="Versi Terbaru" />
  </a>
  <img src="https://img.shields.io/badge/bahasa-Kotlin-7F52FF?style=flat-square&logo=kotlin&logoColor=white" alt="Kotlin" />
  <img src="https://img.shields.io/badge/package-com.robit.id-06B6D4?style=flat-square" alt="Package ID" />
  <img src="https://img.shields.io/github/stars/nurzenzayn-bot/ROBIT?style=flat-square" alt="Stars" />
  <img src="https://img.shields.io/github/forks/nurzenzayn-bot/ROBIT?style=flat-square" alt="Forks" />
</p>

<p align="center">
  <a href="https://github.com/nurzenzayn-bot/ROBIT/releases/latest">
    <img src="https://img.shields.io/github/v/release/nurzenzayn-bot/ROBIT?style=for-the-badge&logo=github&label=Download%20Release&color=2563EB" alt="Download Release Terbaru" />
  </a>
</p>

## Tentang ROBIT

**ROBIT** (`com.robit.id`) menampilkan informasi penting langsung di bagian atas layar sehingga kamu bisa memantau status perangkat tanpa perlu membuka aplikasi satu per satu. Dirancang agar menyatu dengan tampilan sistem dan terasa natural saat digunakan sehari-hari.

Aplikasi ini dioptimalkan untuk perangkat Xiaomi dengan **HyperOS 3.3 ke atas** menggunakan dukungan **HyperIsland**. Pada perangkat Android lainnya, ROBIT otomatis menggunakan notifikasi **Android 16 Live Update** (atau notifikasi standar) sebagai alternatif.

> **Catatan:** Repositori ini merupakan hasil *fork* dan pengembangan lanjutan dari proyek sumber terbuka [GlanceCaps](https://github.com/ZTHDang9535/GlanceCaps) oleh **ZTHDang9535**. Identitas aplikasi, nama paket (`com.robit.id`), ikon, struktur internal, serta dokumentasi telah diperbarui untuk proyek ROBIT.

## Modul & Fitur

| Modul | Fungsi |
|---|---|
| **Pengisian Daya (Charging)** | Menampilkan daya pengisian (Watt), persentase baterai, dan estimasi waktu hingga penuh |
| **Suhu (Temperature)** | Menampilkan suhu baterai, dapat digabungkan dengan pulau pengisian daya |
| **Langkah (Steps)** | Menghitung jumlah langkah harian dengan progres target dan opsi tampilan |
| **Konektivitas (Connectivity)** | Notifikasi cepat saat Wi-Fi, Bluetooth, atau mode Pesawat berubah |
| **Matchday** | Skor langsung untuk pertandingan pilihan dari berbagai liga |
| **Cuaca (Weather)** | Kondisi cuaca saat ini, suhu, dan peringatan cuaca untuk kota pilihan |
| **Panggilan (Calls)** | Mengubah notifikasi panggilan dari berbagai aplikasi menjadi pulau gaya Mi Dialer |
| **Pinned Island** | Pulau permanen di layar untuk kustomisasi homescreen, termasuk sub-modul **Lock screen island** dan **Privacy indicators** |
| **RAM** | Menampilkan penggunaan memori perangkat |
| **Lirik Musik (Music Lyrics)** | Menampilkan lirik saat musik diputar dari berbagai sumber |
| **Notifikasi** | Mencerminkan notifikasi chat/aplikasi ke pulau (termasuk mode ikon saja) serta pulau unduhan |

### Sub-modul Pinned Island

- **Pinned island:** pulau yang selalu tampil dengan pengaturan teks, ikon, warna, dan garis tepi.
- **Lock screen island:** ikon gembok di layar kunci yang berubah menjadi terbuka saat perangkat dibuka. Pada mode pemindaian wajah, animasi menyesuaikan proses unlock.
- **Privacy indicators:** titik hijau saat kamera digunakan dan titik kuning saat mikrofon digunakan, dengan pengaturan posisi, warna, dan ukuran.

## Tangkapan Layar

<p align="center">
  <img src="docs/screenshots/modules.jpg" width="220" alt="Daftar Modul" />
  <img src="docs/screenshots/charging-page.jpg" width="220" alt="Pengaturan Pengisian Daya" />
  <img src="docs/screenshots/settings.jpg" width="220" alt="Pengaturan" />
  <img src="docs/screenshots/pinned-island.jpg" width="220" alt="Pinned Island" />
</p>

<p align="center">
  <img src="docs/screenshots/lock-screen-island.jpg" width="220" alt="Lock screen island" />
  <img src="docs/screenshots/privacy-indicators.jpg" width="220" alt="Indikator privasi" />
  <img src="docs/screenshots/mirror-notifications.jpg" width="220" alt="Mirror notifikasi" />
  <img src="docs/screenshots/steps-page.jpg" width="220" alt="Langkah" />
</p>

<p align="center">
  <img src="docs/screenshots/weather-page.jpg" width="220" alt="Cuaca" />
  <img src="docs/screenshots/calls-page.jpg" width="220" alt="Panggilan" />
  <img src="docs/screenshots/downloads-page.jpg" width="220" alt="Unduhan" />
</p>

<p align="center">
  <img src="docs/screenshots/island-charging-fast.png" width="420" alt="Pulau pengisian cepat" />
  <img src="docs/screenshots/island-steps-expanded.png" width="420" alt="Pulau langkah diperluas" />
</p>

<p align="center">
  <img src="docs/screenshots/island-weather.png" width="420" alt="Pulau cuaca" />
  <img src="docs/screenshots/island-weather-expanded.png" width="420" alt="Pulau cuaca diperluas" />
</p>

## Cara Instalasi & Pembaruan

1. Klik tombol **Download Release** di atas (atau buka halaman [Releases Terbaru](https://github.com/nurzenzayn-bot/ROBIT/releases/latest)) untuk mengunduh file **`.apk` langsung (bukan `.zip`)**:
   - **`ROBIT-v*-lite-release.apk`** — Varian ringan & universal.
   - **`ROBIT-v*-full-release.apk`** — Varian lengkap (`arm64-v8a` + terjemahan *on-device* ML Kit).
2. Instal APK (aktifkan izin instalasi dari sumber tidak dikenal jika diminta).
3. Buka **ROBIT** dan masuk ke **Settings → Periksa ROBIT** / **Status** untuk melihat izin yang perlu diaktifkan.
4. Di perangkat Xiaomi, aktifkan izin notifikasi/pulau dan nyalakan **Autostart** agar HyperOS tidak menghentikan layanan di latar belakang.
5. **Update di Dalam Aplikasi:** setiap ada rilis baru di GitHub, **ROBIT** akan memunculkan notifikasi dan pembaruan dapat diunduh serta dipasang langsung lewat **Settings → Pembaruan** tanpa membuka browser.

> Karena ROBIT menggunakan `applicationId` `com.robit.id`, aplikasi ini dapat terinstal secara terpisah dari aplikasi sumber aslinya.

## Timeline Versi Otomatis

Penomoran versi **ROBIT** dinaikkan otomatis oleh GitHub Actions mulai dari commit pertama **`v1.0.1`** setiap kali ada perubahan di branch `main`. Riwayat lengkap terbaru selalu dibuat otomatis pada setiap halaman [Releases](https://github.com/nurzenzayn-bot/ROBIT/releases).

| Versi | Tanggal | Commit | Ringkasan |
|---|---|---|---|
| **`v1.0.9`** *(terbaru)* | 2026-12-25 | *latest* | Tambah opsi **Gaya antarmuka** di Pengaturan → Tampilan: **Material 3** atau **Miuix / HyperOS 3.3** (palet OLED/soft-gray, aksen biru HyperOS, kartu 20dp berbatas tipis, sakelar pill, & tab bar kapsul mengambang) |
| `v1.0.8` | 2026-12-25 | `cadc497` | Hapus baris **Tepi Island** duplikat di Pengaturan, perbaiki teks vertikal pada baris **Tur 6 Halaman**, perbaiki judul bahasa *"Now speaks Vietnamese"*, dan tambah fitur **Hotspot** (jumlah pengguna & pemakaian data MB) di modul Konektivitas |
| `v1.0.7` | 2026-12-25 | `3b85032` | Hapus engine Tepi lama & tombol perantara; tekan tab **Tepi Island** langsung membuka aplikasi/pengaturan Tepi asli |
| `v1.0.6` | 2026-12-25 | `699b504` | Tanam aplikasi asli **Tepi untuk Android v2.6.1** sebagai modul Gradle `:tepi` (2-in-1 di dalam ROBIT) + bar overlay mengambang 3 tombol di halaman Modul (**Xiaomi HyperIsland**, **Android Island**, **Tepi Island**) |
| `v1.0.5` | 2026-12-25 | `6b3f100` | Bahasa Indonesia penuh (`Id.kt`), tambah **Tepi Island** di pilihan island, hapus **Hybrid**, dan hapus verifikasi kode `IREADTHETERMS` |
| `v1.0.4` | 2026-12-25 | `9b734e1` | Rilis otomatis `.apk` langsung ke GitHub Releases (bukan `.zip`), penomoran versi & timeline otomatis mulai `v1.0.1` |
| `v1.0.3` | 2026-12-25 | `23c6e4a` | Perbaikan CI HTTP 429 Maven Central dengan Google mirror & retry otomatis |
| `v1.0.2` | 2026-12-25 | `e9718ce` | Fitur lengkap Tepi v2.6.1 (kaca Liquid/Frosted, lirik layar kunci, Rak, OTP, desktop opsional, Periksa ROBIT, tur 6 halaman, varian Lite & Full), updater in-app & build Release |
| `v1.0.1` | 2026-12-25 | `a1231fc` | Rebrand penuh ke **ROBIT** (`com.robit.id`), logo baru, keystore baru, dan integrasi awal Tepi-style overlay engine |

## Dukungan Sistem Operasi

| Sistem Operasi | Status |
|---|---|
| HyperOS 3.3+ | Didukung penuh (direkomendasikan untuk pengalaman native terbaik) |
| ColorOS 16 | Didukung (telah diuji pada versi sumber) |
| OneUI 8 | Belum didukung secara native (gunakan mode Custom Island) |
| PixelUI 16 | Belum didukung secara native (gunakan mode Custom Island) |
| XOS, HiOS, OriginOS, Android 15 ke bawah | Belum didukung secara native (gunakan mode Custom Island) |

## Catatan Pengaturan

- **Tampilan:** pilih gaya Miuix atau Material You, serta opsi gaya glass (memerlukan **Advanced textures** aktif dan Android 13 ke atas).
- **Layanan Aksesibilitas:** indikator buka kunci layar (mode pemindaian wajah) dan indikator privasi pada perangkat tanpa Super Island memerlukan izin layanan aksesibilitas.

## API Key

Sebagian besar sumber data dapat digunakan tanpa API key. Beberapa penyedia opsional membutuhkan kunci sendiri:

- **AccuWeather, OpenWeatherMap, WeatherAPI.com:** masukkan API key pada kolom di bawah pemilih sumber cuaca.
- **API-Football (Matchday):** masukkan API key gratis dari `api-football.com`.

Seluruh API key hanya disimpan secara lokal di perangkat dan hanya dikirim ke layanan terkait.

## Batasan

- **Padding pulau di HyperOS:** aturan padding Xiaomi dapat berbeda di tiap perangkat. Jika tampilan kurang pas, sesuaikan nilai padding di pengaturan masing-masing modul.
- **Ketersediaan sumber data gratis:** beberapa sumber gratis dapat berubah atau tidak tersedia sewaktu-waktu. Jika data cuaca atau skor tidak muncul, coba ganti sumber lain.
- **Cakupan Matchday** bervariasi tergantung liga dan sumber. API-Football memiliki cakupan paling lengkap.
- **Peringatan cuaca** bersumber dari feed global sehingga beberapa peringatan lokal mungkin tidak muncul.
- **Indikator lokasi:** Android membatasi aplikasi dalam membaca aplikasi mana yang menggunakan lokasi, sehingga indikator privasi hanya mendukung kamera dan mikrofon.
- **Custom Island:** layanan aksesibilitas Android memiliki keterbatasan sehingga beberapa tampilan mungkin belum sempurna.

**Mode Tampilan Hibrida & Fitur `Tepi` v2.6.1**
- **System Island Mode:** menggunakan API bawaan **Xiaomi Super Island** (HyperOS 3.3+) atau **Android 16 Live Updates**.
- **Custom Capsule Mode (`Tepi`-Style Overlay):**
  - **Gaya Kaca & Tema:** mendukung **Solid Black**, **Liquid Glass (Kaca Cair)**, dan **Frosted Glass (Kaca Buram)** dengan tema **Dark / Light / Ikut Sistem** serta aksen **ROBIT / Sampul Lagu / Monokrom** dan **pratinjau langsung di island asli**.
  - **Perilaku Layar & Orientasi:** mendukung **portrait & landscape** (HP, tablet, foldable), mode **Always Visible**, serta **auto-hide otomatis** saat video/game *fullscreen*.
  - **Musik & Lirik Layar Kunci:** kontrol media + visualizer 5-bar + lirik tersinkron dari **LRCLIB**, serta toggle **Lirik di Layar Kunci** (default: `OFF`) yang menghindari area kartu notifikasi.
  - **OTP Aman:** deteksi otomatis kode verifikasi 4–8 digit dengan tombol **Salin Kode** (otomatis disembunyikan saat layar terkunci).
  - **Rak Transfer File (*Shelf*) & Desktop Opsional:** tampilan progres file masuk/keluar dengan tombol **Batal** dan **Ulangi**, ditambah jembatan laptop opsional via pairing QR (`robit://pair?...`).
  - **Varian Terjemahan:** varian **`lite`** (ringan, universal, delegasi `ACTION_TRANSLATE`) dan varian **`full`** (`arm64-v8a`, terjemahan *on-device* dengan **ML Kit Translate**).
  - **Diagnostik & UX:** menu **Periksa ROBIT** (laporan alasan island tersembunyi, *Restricted Settings*, baterai, & salin laporan), pengaturan **berkelompok dengan kolom pencarian & ringkasan status**, serta **tur interaktif 6 halaman** untuk latihan gestur langsung.
  - **Hook Asisten ROBIT:** `RobitAssistantHook` untuk menampilkan animasi & respons asisten langsung di kapsul.

## Sumber Asli & Kredit

**Sumber Utama (Upstream Fork)**
- [GlanceCaps](https://github.com/ZTHDang9535/GlanceCaps) oleh **ZTHDang9535** — basis proyek sumber terbuka yang menjadi landasan pengembangan **ROBIT**.

**Porting Overlay Kapsul (Lisensi MIT)**
> Berbasis [Tepi untuk Android](https://github.com/odlaver/tepi-android) buatan R. Revaldo Vabiansyah ([@odlaver](https://github.com/odlaver)).

Modul `com.robit.id.overlay.tepi` mengadaptasi fisika *spring*, manajemen *Accessibility Overlay*, proteksi aplikasi bank, monitor *MediaSession*, dan interaksi gestur dari **Tepi untuk Android** (`Copyright (c) 2026 R. Revaldo Vabiansyah (odlaver), https://github.com/odlaver/tepi-android`, lisensi MIT — lihat [LICENSE](LICENSE)).

**Ikon**
- [Material Symbols](https://github.com/google/material-design-icons) oleh Google (Apache 2.0)
- [Material Design Icons](https://github.com/Templarian/MaterialDesign) oleh Pictogrammers (Apache 2.0)

**UI & Pustaka**
- [Miuix](https://github.com/compose-miuix-ui/miuix) (Apache 2.0)
- [Haze](https://github.com/chrisbanes/haze) oleh Chris Banes (Apache 2.0)
- [Jetpack Compose](https://developer.android.com/jetpack/compose), Material 3, dan AndroidX (Apache 2.0)
- [kotlinx.coroutines](https://github.com/Kotlin/kotlinx.coroutines) (Apache 2.0)
- [Health Connect client](https://developer.android.com/health-and-fitness/health-connect) (Apache 2.0)

**Sumber Data**
- [Open-Meteo](https://open-meteo.com), [MET Norway](https://api.met.no), [wttr.in](https://wttr.in)
- [GDACS](https://www.gdacs.org), [USGS Earthquake Hazards](https://earthquake.usgs.gov), [US National Weather Service](https://www.weather.gov)
- [API-Football](https://www.api-football.com), [TheSportsDB](https://www.thesportsdb.com), [ESPN](https://www.espn.com), dan [SofaScore](https://www.sofascore.com)

**Referensi Teknis**
- [HyperIsland-ToolKit](https://github.com/D4vidDf/HyperIsland-ToolKit) oleh D4vidDf (Apache 2.0)

Lihat [THIRD_PARTY_NOTICES.md](THIRD_PARTY_NOTICES.md) untuk rincian pemberitahuan pihak ketiga.
