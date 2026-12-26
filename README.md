<p align="center">
  <img src="docs/icon.png" width="112" alt="Logo ROBIT" />
</p>

<h1 align="center">ROBIT</h1>
<p align="center"><em>Dynamic Island untuk Android — tersedia edisi <strong>Lite (khusus HyperOS / HyperIsland)</strong> dan <strong>Full (HyperIsland, Android Live Update &amp; Tepi Island)</strong>.</em></p>

<p align="center">
  <a href="https://github.com/nurzenzayn-bot/ROBIT/releases/latest">
    <img src="https://img.shields.io/github/v/release/nurzenzayn-bot/ROBIT?style=flat-square&label=versi&color=3B82F6" alt="Versi Terbaru" />
  </a>
  <img src="https://img.shields.io/badge/package-com.robit.id-06B6D4?style=flat-square" alt="Package ID" />
  <img src="https://img.shields.io/badge/bahasa-Kotlin-7F52FF?style=flat-square&logo=kotlin&logoColor=white" alt="Kotlin" />
</p>

<p align="center">
  <a href="https://github.com/nurzenzayn-bot/ROBIT/releases/latest">
    <img src="https://img.shields.io/github/v/release/nurzenzayn-bot/ROBIT?style=for-the-badge&logo=github&label=Download%20Release&color=2563EB" alt="Download Release Terbaru" />
  </a>
</p>

## Perbandingan Edisi

| Edisi | Fokus | Engine Island |
|---|---|---|
| **`ROBIT Lite`** *(HyperOS Only)* | Sangat ringan, **khusus antarmuka Xiaomi HyperOS** | **Xiaomi HyperIsland native saja** (tanpa Tepi Island & tanpa Android Island / overlay) |
| **`ROBIT Full`** *(All-in-One)* | Fitur lengkap semua perangkat (`arm64-v8a`) | **Xiaomi HyperIsland**, **Android Island (Live Update)**, & **Tepi Island asli v2.6.1** (+ ML Kit) |

> Kedua edisi memakai `applicationId` yang sama (`com.robit.id`), sehingga saling menggantikan saat dipasang.

## Fitur Utama

- **Modul HyperIsland:** Pengisian daya (Fast Charging, suhu, watt, ETA), suhu baterai, langkah harian, konektivitas (Wi-Fi, Bluetooth, Mode Pesawat, **Hotspot+** dengan jumlah klien & MB), cuaca, Matchday, panggilan, **Downloads**, **Mirror notifications**, **Privacy indicators**, **Lock screen island**, dan Pinned Island.
- **Daily Island:** **Timer / Stopwatch / Pomodoro**, **Navigasi Google Maps** (berbasis notifikasi, tanpa GPS), dan **Jadwal Sholat Offline (Kemenag RI)**.
- **Khusus Edisi Full — Tepi Island Asli (`:tepi`):** 9 tab lengkap (Beranda, Musik & Lirik, Rak, Kontrol, Timer, Agenda, Ibadah, Catatan, Agen), gaya kaca *Liquid / Frosted*, lirik layar kunci, dan tur 6 halaman.
- **Gaya Antarmuka:** Pilihan **Material 3** atau **`Miuix Glass` (HyperOS 4 asli)** + dukungan bahasa **Indonesia (`id`) & English (`en`)**.
- **Updater Otomatis Aman:** Unduh/pasang pembaruan langsung di dalam aplikasi (HTTPS wajib & verifikasi tanda tangan APK).

## Instalasi

Unduh file **`.apk` langsung** dari [Releases Terbaru](https://github.com/nurzenzayn-bot/ROBIT/releases/latest):
- **`ROBIT-v*-lite-release.apk`** — **Khusus HyperOS (Xiaomi HyperIsland)**, paling ringan & tanpa izin overlay.
- **`ROBIT-v*-full-release.apk`** — Lengkap (`arm64-v8a`: HyperIsland + Android Island + Tepi Island + terjemahan ML Kit).

Aktifkan izin notifikasi/pulau (dan **Autostart** di Xiaomi). Untuk edisi **Full**, izinkan overlay/aksesibilitas bila menggunakan **Tepi Island**.

## Versi Terbaru

| Versi | Tanggal | Ringkasan |
|---|---|---|
| **`v1.1.0`** *(terbaru)* | 2026-12-26 | Logo ROBIT baru, perbaikan CI/CD (`paths-ignore`, safe delimiter, sinkronisasi `versionCode`), hapus dead code `TepiTranslator.kt` & duplikasi ML Kit, serta selaraskan `minSdk` `:tepi` |

<details>
<summary>Lihat versi sebelumnya (v1.0.1 – v1.0.16)</summary>

| Versi | Tanggal | Commit | Ringkasan |
|---|---|---|---|
| `v1.0.16` | 2026-12-26 | `532a0f8` | Merge `security-fixes`: hapus tracking keystore & `.kotlin/`, signing via GitHub Secrets, `allowBackup="false"`, dan pengerasan `UpdateChecker.kt` |
| `v1.0.14` | 2026-12-25 | `fb62c2b` | Gunakan library **`miuix-glass` asli** (`0.9.5-rc06`) dari `compose-miuix-ui/miuix` (Gradle 9.9.4, AGP 9.5.3, Kotlin 2.5.0, SDK 37.2) |
| `v1.0.11` | 2026-12-25 | `ed46715` | Modul setara GlanceCaps v1.3.0 (**Lock screen island**, **Privacy indicators**, **Downloads**, **Mirror notifications**) dan **Setup guide** khusus ROBIT |
| `v1.0.9` | 2026-12-25 | `a9727a8` | Tambah opsi **Gaya antarmuka** di Pengaturan → Tampilan: **Material 3** atau **Miuix / HyperOS 3.3** |
| `v1.0.8` | 2026-12-25 | `cadc497` | Hapus baris **Tepi Island** duplikat di Pengaturan, perbaiki teks vertikal **Tur 6 Halaman**, perbaiki judul bahasa, & tambah fitur **Hotspot** (jumlah pengguna & MB) |
| `v1.0.7` | 2026-12-25 | `3b85032` | Hapus engine Tepi lama & tombol perantara; tab **Tepi Island** langsung membuka aplikasi Tepi asli |
| `v1.0.6` | 2026-12-25 | `699b504` | Tanam **Tepi untuk Android v2.6.1** sebagai modul `:tepi` (2-in-1) & bar overlay mengambang 3 tombol |
| `v1.0.5` | 2026-12-25 | `6b3f100` | Bahasa Indonesia penuh (`Id.kt`), tambah **Tepi Island**, hapus **Hybrid** & verifikasi `IREADTHETERMS` |
| `v1.0.4` | 2026-12-25 | `9b734e1` | Rilis otomatis `.apk` langsung ke GitHub Releases & timeline versi mulai `v1.0.1` |
| `v1.0.3` | 2026-12-25 | `23c6e4a` | Perbaikan CI HTTP 429 Maven Central dengan Google mirror & retry otomatis |
| `v1.0.2` | 2026-12-25 | `e9718ce` | Fitur lengkap Tepi v2.6.1, varian Lite & Full, updater in-app & build Release |
| `v1.0.1` | 2026-12-25 | `a1231fc` | Rebrand penuh ke **ROBIT** (`com.robit.id`), logo & keystore baru |

</details>

## Sumber Asli & Lisensi

- **Upstream Fork:** [GlanceCaps](https://github.com/ZTHDang9535/GlanceCaps) oleh **ZTHDang9535**.
- **Modul `:tepi` (Lisensi MIT):** Berbasis [Tepi untuk Android](https://github.com/odlaver/tepi-android) — `Copyright (c) 2026 R. Revaldo Vabiansyah (odlaver), https://github.com/odlaver/tepi-android` (lihat [LICENSE](LICENSE) dan [THIRD_PARTY_NOTICES.md](THIRD_PARTY_NOTICES.md)).
- **UI HyperOS 4:** [Miuix (`miuix-ui`, `miuix-blur`, `miuix-glass`)](https://github.com/compose-miuix-ui/miuix) (Apache 2.0).
