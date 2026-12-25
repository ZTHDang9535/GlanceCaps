<p align="center">
  <img src="docs/icon.png" width="112" alt="Logo ROBIT" />
</p>

<h1 align="center">ROBIT</h1>
<p align="center"><em>2-in-1 Dynamic Island untuk Android: <strong>HyperIsland</strong>, <strong>Android Live Update</strong>, dan <strong>Tepi Island</strong> dalam satu aplikasi.</em></p>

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

## Fitur Utama

- **3 Mode Island** lewat bar mengambang di halaman **Modul**: **Xiaomi HyperIsland**, **Android Island (Live Update)**, dan **Tepi Island asli v2.6.1** (2-in-1 tertanam sebagai modul `:tepi`).
- **Modul Lengkap:** Pengisian daya, suhu baterai, langkah harian, konektivitas (Wi-Fi, Bluetooth, Mode Pesawat, **Hotspot** jumlah pengguna & MB), cuaca, Matchday, panggilan, RAM, lirik musik, notifikasi, dan Pinned Island.
- **Tepi Island Asli:** 9 tab lengkap (Beranda, Musik & Lirik, Rak, Kontrol, Timer, Agenda, Ibadah, Catatan, Agen), gaya kaca *Liquid / Frosted*, lirik layar kunci, dan tur 6 halaman.
- **Gaya Antarmuka:** Pilihan **Material 3** atau **Miuix / HyperOS 3.3** (palet OLED, kartu 20dp, dan tab bar kapsul mengambang) + dukungan penuh **Bahasa Indonesia**.
- **Updater Otomatis:** Notifikasi & unduh/pasang pembaruan langsung di dalam aplikasi tanpa browser.

## Instalasi

Unduh file **`.apk` langsung** dari [Releases Terbaru](https://github.com/nurzenzayn-bot/ROBIT/releases/latest):
- **`ROBIT-v*-lite-release.apk`** — Ringan & universal.
- **`ROBIT-v*-full-release.apk`** — Lengkap (`arm64-v8a` + terjemahan *on-device* ML Kit).

Aktifkan izin notifikasi/pulau (dan **Autostart** di Xiaomi) serta izin overlay/aksesibilitas jika menggunakan **Tepi Island**.

## Versi Terbaru

| Versi | Tanggal | Ringkasan |
|---|---|---|
| **`v1.0.10`** *(terbaru)* | 2026-12-25 | Tambah **Miuix Glass (HyperOS 4)**, modul setara GlanceCaps v1.3.0 (**Lock screen island**, **Privacy indicators**, **Downloads**, **Mirror notifications**), dan **Setup guide** khusus ROBIT |

<details>
<summary>Lihat versi sebelumnya (v1.0.1 – v1.0.9)</summary>

| Versi | Tanggal | Commit | Ringkasan |
|---|---|---|---|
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
