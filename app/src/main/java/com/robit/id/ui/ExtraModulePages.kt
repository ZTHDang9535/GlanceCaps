package com.robit.id.ui

import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.robit.id.R
import com.robit.id.call.CallAccess
import com.robit.id.data.ModulePrefs
import com.robit.id.prayer.PrayerTimes
import com.robit.id.timer.TimerController
import com.robit.id.timer.TimerMode
import kotlin.math.roundToInt

@Composable
private fun ExtraPageScaffold(title: String, onBack: () -> Unit, content: @Composable ColumnScope.() -> Unit) {
    ScreenFrame(title = title, spacing = 14.dp, onBack = onBack, content = content)
}

@Composable
private fun QuickChip(label: String, active: Boolean, onClick: () -> Unit) {
    val cs = MaterialTheme.colorScheme
    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(14.dp))
            .background(if (active) cs.primary else cs.surfaceContainerHighest)
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 7.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(
            label,
            fontSize = 12.5.sp,
            fontWeight = if (active) FontWeight.SemiBold else FontWeight.Medium,
            color = if (active) cs.onPrimary else cs.onSurface,
            maxLines = 1
        )
    }
}

@Composable
private fun NotificationAccessGroup(purpose: String) {
    val ctx = LocalContext.current
    val view = LocalView.current
    val granted = CallAccess.granted(ctx)
    GroupLabel("Access")
    Group {
        RowItem(
            icon = R.drawable.ic_lock,
            title = "Notification access",
            subtitle = if (granted) "Allowed" else purpose,
            onClick = { Haptics.tick(view); CallAccess.openSettings(ctx) }
        ) {
            Text(if (granted) "Manage" else "Allow", color = MaterialTheme.colorScheme.primary)
        }
    }
}

@Composable
fun LockIslandPage(
    prefs: ModulePrefs,
    onBack: () -> Unit,
    onChanged: () -> Unit,
) {
    val wallpaper = rememberWallpaper()
    ExtraPageScaffold("Lock screen island", onBack) {
        PreviewStage(wallpaper) { LockIslandPreview() }

        GroupLabel("Island")
        Group {
            ToggleRow(
                "Lock screen island",
                "Tampilkan indikator kunci/buka layar di island",
                { prefs.lockIslandEnabled },
                { prefs.lockIslandEnabled = it },
                onChanged
            )
        }

        GroupLabel("Tampilan")
        Group {
            RowItem(
                icon = R.drawable.ic_lock,
                title = "Perilaku otomatis",
                subtitle = "Menampilkan status terkunci/terbuka saat perangkat berubah status layar"
            )
        }

        OtherModules(9)
    }
}

@Composable
fun PrivacyPage(
    prefs: ModulePrefs,
    onBack: () -> Unit,
    onChanged: () -> Unit,
) {
    val wallpaper = rememberWallpaper()
    ExtraPageScaffold("Privacy indicators", onBack) {
        PreviewStage(wallpaper) { PrivacyPreview() }

        GroupLabel("Island")
        Group {
            ToggleRow(
                "Privacy indicators",
                "Titik indikator saat kamera atau mikrofon aktif",
                { prefs.privacyEnabled },
                { prefs.privacyEnabled = it },
                onChanged
            )
        }

        GroupLabel("Indikator")
        Group {
            RowItem(
                icon = R.drawable.ic_check_circle,
                title = "Kamera, Mikrofon & Lokasi",
                subtitle = "Hijau untuk kamera, oranye untuk mikrofon, biru untuk lokasi"
            )
        }

        OtherModules(10)
    }
}

@Composable
fun DownloadsPage(
    prefs: ModulePrefs,
    onBack: () -> Unit,
    onChanged: () -> Unit,
) {
    val wallpaper = rememberWallpaper()
    ExtraPageScaffold("Downloads", onBack) {
        PreviewStage(wallpaper) { DownloadsPreview() }

        GroupLabel("Island")
        Group {
            ToggleRow(
                "Downloads",
                "Tampilkan progres unduhan aktif di island",
                { prefs.downloadsEnabled },
                { prefs.downloadsEnabled = it },
                onChanged
            )
        }

        NotificationAccessGroup("Dibutuhkan untuk membaca progres unduhan")

        GroupLabel("Tampilan")
        Group {
            RowItem(
                icon = R.drawable.ic_download,
                title = "Otomatis hilang",
                subtitle = "Island unduhan tertutup otomatis setelah notifikasi unduhan selesai"
            )
        }

        OtherModules(12)
    }
}

@Composable
fun MirrorPage(
    prefs: ModulePrefs,
    onBack: () -> Unit,
    onChanged: () -> Unit,
) {
    val wallpaper = rememberWallpaper()
    var rev by remember { mutableIntStateOf(0) }
    val bump: () -> Unit = { rev++; onChanged() }

    ExtraPageScaffold("Mirror notifications", onBack) {
        PreviewStage(wallpaper) { MirrorPreview(prefs, rev) }

        GroupLabel("Island")
        Group {
            ToggleRow(
                "Mirror notifications",
                "Cerminkan pesan chat masuk ke island",
                { prefs.mirrorEnabled },
                { prefs.mirrorEnabled = it },
                bump
            )
        }

        NotificationAccessGroup("Dibutuhkan untuk membaca notifikasi pesan masuk")

        GroupLabel("Tampilan")
        Group {
            ToggleRow(
                "Icon-only mode",
                "Sembunyikan isi pesan di island untuk privasi",
                { prefs.mirrorIconOnly },
                { prefs.mirrorIconOnly = it },
                bump
            )
        }

        OtherModules(13)
    }
}

@Composable
fun TimerPage(
    prefs: ModulePrefs,
    onBack: () -> Unit,
    onChanged: () -> Unit,
) {
    val ctx = LocalContext.current
    val view = LocalView.current
    val wallpaper = rememberWallpaper()
    val timerState by TimerController.state.collectAsState()
    var focusMin by remember { mutableIntStateOf(prefs.timerPomodoroFocusMin) }
    var breakMin by remember { mutableIntStateOf(prefs.timerPomodoroBreakMin) }

    ExtraPageScaffold("Timer & Pomodoro", onBack) {
        PreviewStage(wallpaper) { TimerPreview() }

        GroupLabel("Island")
        Group {
            ToggleRow(
                "Timer & Pomodoro",
                "Timer, Stopwatch, dan Pomodoro berbasis timestamp hemat baterai",
                { prefs.timerEnabled },
                {
                    prefs.timerEnabled = it
                    if (!it) TimerController.close(ctx)
                },
                onChanged
            )
        }

        GroupLabel("Kontrol Cepat")
        Group {
            Column(
                modifier = Modifier.fillMaxWidth().padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                if (timerState.active) {
                    val t = if (timerState.mode == TimerMode.STOPWATCH) {
                        TimerController.formatMs(timerState.elapsedMs)
                    } else {
                        TimerController.formatMs(timerState.remainingMs)
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            if (timerState.running) "Aktif • $t" else "Dijeda • $t",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.primary
                        )
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            QuickChip(if (timerState.running) "Jeda" else "Lanjut", active = true) {
                                Haptics.tick(view)
                                TimerController.togglePause(ctx)
                                onChanged()
                            }
                            QuickChip("Reset", active = false) {
                                Haptics.tick(view)
                                TimerController.reset(ctx)
                            }
                            QuickChip("Tutup", active = false) {
                                Haptics.tick(view)
                                TimerController.close(ctx)
                                onChanged()
                            }
                        }
                    }
                }
                Row(
                    modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    listOf(1, 5, 10, 15, 25, 30).forEach { m ->
                        QuickChip("${m}m", active = false) {
                            Haptics.tick(view)
                            TimerController.startTimer(ctx, m)
                            onChanged()
                        }
                    }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    QuickChip("Stopwatch", active = false) {
                        Haptics.tick(view)
                        TimerController.startStopwatch(ctx)
                        onChanged()
                    }
                    QuickChip("Pomodoro", active = false) {
                        Haptics.tick(view)
                        TimerController.startPomodoro(ctx)
                        onChanged()
                    }
                }
            }
        }

        GroupLabel("Pomodoro")
        Group {
            Column(Modifier.padding(horizontal = 18.dp, vertical = 12.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("Durasi fokus", style = MaterialTheme.typography.bodyLarge)
                    Text("$focusMin mnt", style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.primary)
                }
                RobitSlider(
                    value = focusMin.toFloat(),
                    onValueChange = { v ->
                        val n = (v / 5f).roundToInt() * 5
                        if (n != focusMin && n in 10..60) {
                            focusMin = n
                            prefs.timerPomodoroFocusMin = n
                            Haptics.tick(view)
                        }
                    },
                    valueRange = 10f..60f,
                    steps = 9
                )
            }
            RowDivider()
            Column(Modifier.padding(horizontal = 18.dp, vertical = 12.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("Durasi istirahat", style = MaterialTheme.typography.bodyLarge)
                    Text("$breakMin mnt", style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.primary)
                }
                RobitSlider(
                    value = breakMin.toFloat(),
                    onValueChange = { v ->
                        val n = v.roundToInt().coerceIn(1, 20)
                        if (n != breakMin) {
                            breakMin = n
                            prefs.timerPomodoroBreakMin = n
                            Haptics.tick(view)
                        }
                    },
                    valueRange = 1f..20f,
                    steps = 18
                )
            }
        }

        OtherModules(14)
    }
}

@Composable
fun MapsNavPage(
    prefs: ModulePrefs,
    onBack: () -> Unit,
    onChanged: () -> Unit,
) {
    val wallpaper = rememberWallpaper()
    ExtraPageScaffold("Navigasi Google Maps", onBack) {
        PreviewStage(wallpaper) { MapsNavPreview() }

        GroupLabel("Island")
        Group {
            ToggleRow(
                "Navigasi Google Maps",
                "Tampilkan belokan & ETA saat navigasi aktif",
                { prefs.mapsNavEnabled },
                { prefs.mapsNavEnabled = it },
                onChanged
            )
        }

        NotificationAccessGroup("Dibutuhkan untuk membaca notifikasi Google Maps (tanpa GPS)")

        GroupLabel("Tampilan")
        Group {
            RowItem(
                icon = R.drawable.ic_navigation,
                title = "Hemat baterai",
                subtitle = "Data arah & ETA diambil langsung dari notifikasi navigasi Google Maps yang aktif tanpa meminta GPS kontinu."
            )
        }

        OtherModules(15)
    }
}

@Composable
fun PrayerPage(
    prefs: ModulePrefs,
    onBack: () -> Unit,
    onChanged: () -> Unit,
) {
    val ctx = LocalContext.current
    val view = LocalView.current
    val wallpaper = rememberWallpaper()
    var rev by remember { mutableIntStateOf(0) }
    var prayerCity by remember { mutableStateOf(prefs.prayerCity) }
    var prayerRemind by remember { mutableIntStateOf(prefs.prayerRemindMin) }
    val schedule = remember(prayerCity, rev) { PrayerTimes.todaySchedule(prefs) }
    val nextPrayer = remember(prayerCity, rev) { PrayerTimes.nextPrayer(prefs) }
    val bump: () -> Unit = { rev++; onChanged() }

    ExtraPageScaffold("Jadwal Sholat (Offline)", onBack) {
        PreviewStage(wallpaper) { PrayerPreview(prefs, rev) }

        GroupLabel("Island")
        Group {
            ToggleRow(
                "Jadwal Sholat (Offline)",
                "Perhitungan Kemenag RI offline tanpa internet",
                { prefs.prayerEnabled },
                { prefs.prayerEnabled = it },
                bump
            )
        }

        GroupLabel("Lokasi")
        Group {
            Column(
                modifier = Modifier.fillMaxWidth().padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("Kota aktif: $prayerCity", style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.Medium)
                    TextButton(onClick = {
                        Haptics.tick(view)
                        val ok = PrayerTimes.tryApplyLastKnownLocation(ctx, prefs)
                        if (ok) {
                            prayerCity = prefs.prayerCity
                            bump()
                            Toast.makeText(ctx, "Lokasi diperbarui", Toast.LENGTH_SHORT).show()
                        } else {
                            Toast.makeText(ctx, "Izin lokasi diperlukan", Toast.LENGTH_SHORT).show()
                        }
                    }) {
                        Text("Gunakan lokasi saat ini", fontSize = 12.sp)
                    }
                }
                Row(
                    modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    PrayerTimes.CITIES.forEach { c ->
                        QuickChip(c.name, active = prayerCity == c.name) {
                            Haptics.tick(view)
                            prayerCity = c.name
                            prefs.prayerCity = c.name
                            prefs.prayerLat = c.lat.toFloat()
                            prefs.prayerLon = c.lon.toFloat()
                            bump()
                        }
                    }
                }
            }
        }

        GroupLabel("Pengingat")
        Group {
            SegmentedControl(
                options = listOf("10 mnt", "15 mnt", "30 mnt"),
                selected = when (prayerRemind) {
                    10 -> 0
                    30 -> 2
                    else -> 1
                },
                onSelect = { idx ->
                    val mins = when (idx) {
                        0 -> 10
                        2 -> 30
                        else -> 15
                    }
                    prayerRemind = mins
                    prefs.prayerRemindMin = mins
                    bump()
                },
                title = "Tampilkan hitung mundur sebelum adzan"
            )
        }

        GroupLabel("Jadwal Hari Ini")
        Group {
            schedule.prayers.forEachIndexed { idx, entry ->
                if (idx > 0) RowDivider()
                val isNext = entry.name == nextPrayer?.name
                RowItem(
                    icon = if (isNext) R.drawable.ic_mosque else null,
                    title = entry.name,
                    subtitle = if (isNext) "Berikutnya" else null
                ) {
                    Text(
                        entry.timeText,
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = if (isNext) FontWeight.Bold else FontWeight.Medium,
                        color = if (isNext) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface
                    )
                }
            }
        }

        OtherModules(16)
    }
}

@Composable
fun LyricsPage(
    prefs: ModulePrefs,
    onBack: () -> Unit,
    onChanged: () -> Unit,
) {
    val ctx = LocalContext.current
    val view = LocalView.current
    val wallpaper = rememberWallpaper()
    var rev by remember { mutableIntStateOf(0) }
    var enabled by remember { mutableStateOf(prefs.lyricsEnabled) }
    var granted by remember { mutableStateOf(CallAccess.granted(ctx)) }
    val bump = { rev++; onChanged() }

    LaunchedEffect(Unit) {
        while (true) {
            granted = CallAccess.granted(ctx)
            kotlinx.coroutines.delay(1500L)
        }
    }

    ExtraPageScaffold("Lirik Lagu (HyperIsland)", onBack) {
        PreviewStage(wallpaper) { LyricsPreview(prefs, rev) }

        GroupLabel("Pengaturan")
        Group {
            RowItem(
                icon = R.drawable.ic_music_note,
                title = "Tampilkan lirik di Island",
                subtitle = "Ambil lirik tersinkronisasi (LRC) otomatis via LRCLIB"
            ) {
                HSwitch(enabled) {
                    enabled = it
                    prefs.lyricsEnabled = it
                    if (!it) com.robit.id.lyrics.LyricsController.clear(ctx)
                    bump()
                }
            }
            RowDivider()
            RowItem(
                icon = R.drawable.ic_lock,
                title = "Akses Notifikasi",
                subtitle = if (granted) "Aktif — dapat membaca lagu yang sedang diputar" else "Diperlukan untuk mendeteksi lagu aktif",
                onClick = { Haptics.tick(view); CallAccess.openSettings(ctx) }
            ) {
                Text(if (granted) "Kelola" else "Izinkan", color = MaterialTheme.colorScheme.primary)
            }
        }

        GroupLabel("Hemat Baterai")
        Group {
            RowItem(
                icon = R.drawable.ic_bolt,
                title = "Jadwal tepat per baris lirik",
                subtitle = "Tidak memakai loop polling. Berhenti otomatis saat musik dijeda atau layar mati."
            )
            RowDivider()
            RowItem(
                icon = R.drawable.ic_language,
                title = "Cache lokal HTTPS",
                subtitle = "Lirik diambil 1x per lagu dari lrclib.net (HTTPS) lalu disimpan di cache."
            )
        }

        OtherModules(17)
    }
}

