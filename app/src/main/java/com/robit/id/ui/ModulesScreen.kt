package com.robit.id.ui

import android.content.Intent
import android.net.Uri
import android.provider.Settings
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.robit.id.R
import com.robit.id.battery.BatterySnapshot
import com.robit.id.battery.fmt1
import com.robit.id.battery.formatTemp
import com.robit.id.call.CallAccess
import com.robit.id.call.CallTracker
import com.robit.id.data.ModulePrefs
import com.robit.id.island.IslandSupport
import com.robit.id.island.IslandText
import com.robit.id.island.LiveUpdates
import com.robit.id.island.RobitNotifications
import com.robit.id.steps.StepReading
import io.github.odlaver.tepi.Access as TepiAccess
import io.github.odlaver.tepi.Check as TepiCheck
import io.github.odlaver.tepi.Listener as TepiListener
import io.github.odlaver.tepi.MainActivity as TepiMainActivity
import io.github.odlaver.tepi.Prefs as TepiPrefs
import io.github.odlaver.tepi.Tour as TepiTour
import kotlinx.coroutines.delay

@Composable
private fun IslandEngineFloatingBar(
    selectedTab: Int,
    onSelect: (Int) -> Unit,
) {
    val cs = MaterialTheme.colorScheme
    val items = listOf(
        Triple(0, "Xiaomi\nHyperIsland", R.drawable.ic_bolt),
        Triple(1, "Android\nIsland", R.drawable.ic_grid_view),
        Triple(2, "Tepi\nIsland", R.drawable.ic_pin),
    )

    val glass = isGlass()
    val barMod = if (glass) {
        Modifier
            .fillMaxWidth()
            .miuixGlassSurface(shape = RoundedCornerShape(28.dp), dark = appDark(), elevated = true)
    } else {
        Modifier
            .fillMaxWidth()
            .shadow(10.dp, RoundedCornerShape(28.dp), ambientColor = Color.Black.copy(0.28f), spotColor = Color.Black.copy(0.32f))
            .clip(RoundedCornerShape(28.dp))
            .background(cs.surfaceContainerHigh.copy(alpha = 0.96f))
            .border(1.dp, cs.outlineVariant.copy(alpha = 0.45f), RoundedCornerShape(28.dp))
    }

    Box(modifier = barMod) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(5.dp),
            horizontalArrangement = Arrangement.spacedBy(4.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            items.forEach { (idx, label, icon) ->
                val active = selectedTab == idx
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .clip(RoundedCornerShape(23.dp))
                        .background(
                            if (active) Brush.linearGradient(
                                when (idx) {
                                    0 -> listOf(Color(0xFFF97316), Color(0xFFEA580C))
                                    1 -> listOf(Color(0xFF2563EB), Color(0xFF1D4ED8))
                                    else -> listOf(Color(0xFF06B6D4), Color(0xFF8B5CF6))
                                }
                            ) else Brush.linearGradient(listOf(Color.Transparent, Color.Transparent))
                        )
                        .clickable { onSelect(idx) }
                        .padding(horizontal = 6.dp, vertical = 10.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(3.dp)
                    ) {
                        Icon(
                            painterResource(icon),
                            contentDescription = null,
                            tint = if (active) Color.White else cs.onSurfaceVariant,
                            modifier = Modifier.size(18.dp)
                        )
                        Text(
                            label,
                            fontSize = 11.sp,
                            lineHeight = 13.sp,
                            fontWeight = if (active) FontWeight.Bold else FontWeight.Medium,
                            color = if (active) Color.White else cs.onSurfaceVariant,
                            textAlign = TextAlign.Center,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun EmbeddedTepiPanel() {
    val ctx = LocalContext.current
    val view = LocalView.current
    val cs = MaterialTheme.colorScheme
    val tepiPrefs = remember { TepiPrefs(ctx) }

    var tepiOn by remember { mutableStateOf(tepiPrefs.enabled) }
    var overlayOk by remember { mutableStateOf(Settings.canDrawOverlays(ctx)) }
    var accessOk by remember { mutableStateOf(TepiAccess.instance != null) }
    var listenerOk by remember { mutableStateOf(TepiListener.hasAccess(ctx)) }

    LaunchedEffect(Unit) {
        while (true) {
            tepiOn = tepiPrefs.enabled
            overlayOk = Settings.canDrawOverlays(ctx)
            accessOk = TepiAccess.instance != null
            listenerOk = TepiListener.hasAccess(ctx)
            delay(1200L)
        }
    }

    val openTepi: (Class<*>) -> Unit = { cls ->
        Haptics.tick(view)
        try {
            ctx.startActivity(Intent(ctx, cls).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        } catch (_: Throwable) { }
    }

    Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
        GroupLabel("Tepi Island")
        Group {
            RowItem(
                icon = R.drawable.ic_pin,
                title = "Aktifkan Tepi Island",
                subtitle = if (tepiOn) "Engine Tepi asli sedang aktif" else "Ketuk untuk menghidupkan Tepi Island",
            ) {
                HSwitch(tepiOn) { checked ->
                    tepiOn = checked
                    tepiPrefs.enabled = checked
                    TepiListener.instance?.applyEnabled()
                    if (checked) TepiListener.revive(ctx)
                }
            }
            RowDivider()
            RowItem(
                icon = R.drawable.ic_tune,
                title = "Pengaturan Lengkap Tepi",
                subtitle = "Tampilan kaca, lirik layar kunci, Rak, agenda, ibadah & lainnya",
                onClick = { openTepi(TepiMainActivity::class.java) }
            )
            RowDivider()
            RowItem(
                icon = R.drawable.ic_help,
                title = "Periksa Tepi",
                subtitle = "Diagnostik izin & alasan jika island tersembunyi",
                onClick = { openTepi(TepiCheck::class.java) }
            )
            RowDivider()
            RowItem(
                icon = R.drawable.ic_rocket,
                title = "Tur 6 Halaman & Gestur",
                subtitle = "Latihan gestur langsung pada Tepi Island",
                onClick = { openTepi(TepiTour::class.java) }
            )
        }

        GroupLabel("Status Izin Tepi")
        Group {
            RowItem(
                icon = if (overlayOk) R.drawable.ic_check_circle else R.drawable.ic_error,
                title = "Tampil di atas aplikasi lain",
                subtitle = if (overlayOk) "Diizinkan" else "Belum diizinkan — ketuk untuk membuka",
                onClick = {
                    try {
                        ctx.startActivity(
                            Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:${ctx.packageName}"))
                                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                        )
                    } catch (_: Throwable) { }
                }
            )
            RowDivider()
            RowItem(
                icon = if (listenerOk) R.drawable.ic_check_circle else R.drawable.ic_error,
                title = "Akses Notifikasi (Tepi)",
                subtitle = if (listenerOk) "Terhubung — musik, lirik, OTP & notifikasi aktif" else "Belum aktif — ketuk untuk mengizinkan",
                onClick = {
                    try {
                        ctx.startActivity(Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                    } catch (_: Throwable) { }
                }
            )
            RowDivider()
            RowItem(
                icon = if (accessOk) R.drawable.ic_check_circle else R.drawable.ic_error,
                title = "Aksesibilitas (Tepi)",
                subtitle = if (accessOk) "Terhubung — tampil di atas status bar & layar kunci" else "Opsional — direkomendasikan untuk lirik layar kunci",
                onClick = { TepiAccess.openSettings(ctx) }
            )
        }

        GroupLabel("Fitur di Dalam Tepi Island")
        Group {
            Column(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 18.dp, vertical = 14.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Text(
                    "• 9 Tab lengkap: Beranda, Musik & Lirik, Rak, Kontrol, Timer, Agenda, Ibadah, Catatan, Agen\n" +
                        "• Gaya pekat, Liquid Glass (Kaca Cair), & Frosted Glass (Kaca Buram)\n" +
                        "• Lirik tersinkron LRCLIB & Lirik Layar Kunci asli\n" +
                        "• Penyelaras kamera (per 0.5 dp), mode hemat, & proteksi aplikasi bank\n" +
                        "• Semua pengaturan tersimpan terpisah agar tidak bentrok dengan Xiaomi/Android Island",
                    style = MaterialTheme.typography.bodySmall,
                    color = cs.onSurfaceVariant,
                    lineHeight = 19.sp
                )
                Spacer(Modifier.height(2.dp))
                Text(
                    "Sumber: Tepi untuk Android oleh R. Revaldo Vabiansyah (odlaver) — Lisensi MIT.",
                    style = MaterialTheme.typography.labelSmall,
                    color = cs.primary
                )
            }
        }
    }
}

@Composable
fun ModulesScreen(
    s: BatterySnapshot,
    steps: StepReading?,
    prefs: ModulePrefs,
    onChanged: () -> Unit,
    onStepsToggled: (Boolean) -> Unit,
    onConnToggled: (Boolean) -> Unit,
    onMatchToggled: (Boolean) -> Unit,
    onWeatherToggled: (Boolean) -> Unit,
    onOpen: (Int) -> Unit,
) {
    val view = LocalView.current
    val ctx = LocalContext.current
    val cs = MaterialTheme.colorScheme

    var engineTab by remember {
        mutableIntStateOf(
            when (prefs.islandMode) {
                "tepi" -> 2
                "live" -> 1
                else -> 0
            }
        )
    }

    var callOn by remember { mutableStateOf(prefs.callEnabled) }
    var chargingOn by remember { mutableStateOf(prefs.chargingEnabled) }
    var tempOn by remember { mutableStateOf(prefs.tempEnabled) }
    var stepsOn by remember { mutableStateOf(prefs.stepsEnabled) }
    var connOn by remember { mutableStateOf(prefs.connEnabled) }
    var matchOn by remember { mutableStateOf(prefs.matchEnabled) }
    var weatherOn by remember { mutableStateOf(prefs.weatherEnabled) }
    var pinnedOn by remember { mutableStateOf(prefs.pinnedEnabled) }
    var lockIslandOn by remember { mutableStateOf(prefs.lockIslandEnabled) }
    var privacyOn by remember { mutableStateOf(prefs.privacyEnabled) }
    var downloadsOn by remember { mutableStateOf(prefs.downloadsEnabled) }
    var mirrorOn by remember { mutableStateOf(prefs.mirrorEnabled) }
    var mirrorIconOnly by remember { mutableStateOf(prefs.mirrorIconOnly) }

    val chargingLine = when {
        !chargingOn -> "Off"
        s.charging -> "${fmt1(s.watts)} W  -  ${s.level}%"
        else -> "Waiting for charger"
    }
    val tempLine = when {
        !tempOn -> "Off"
        else -> formatTemp(s.tempC, prefs.tempUseF) + if (prefs.tempMerge) "  -  Merged" else "  -  Separate"
    }
    val stepsLine = when {
        !stepsOn -> "Off"
        steps != null -> "${IslandText.count(steps.steps)} / ${IslandText.count(prefs.stepGoal)}"
        else -> "Permission required"
    }

    val connLine = if (!connOn) "Off" else listOfNotNull(
        "Wi-Fi".takeIf { prefs.connWifi },
        "Bluetooth".takeIf { prefs.connBluetooth },
        "Airplane".takeIf { prefs.connAirplane },
        "Hotspot".takeIf { prefs.connHotspot }
    ).joinToString("  -  ").ifEmpty { "No events selected" }

    ScreenFrame(title = "Modules", subtitle = "Enhanced HyperIsland & live info modules.", spacing = 14.dp) {
        // Floating 3-button overlay bar: 1. Xiaomi HyperIsland, 2. Android Island, 3. Tepi Island
        IslandEngineFloatingBar(selectedTab = engineTab) { idx ->
            Haptics.tick(view)
            engineTab = idx
            when (idx) {
                0 -> {
                    prefs.islandMode = "hyper"
                    prefs.tepiEnabled = false
                    onChanged()
                }
                1 -> {
                    prefs.islandMode = "live"
                    prefs.tepiEnabled = false
                    onChanged()
                }
                2 -> {
                    prefs.islandMode = "tepi"
                    prefs.tepiEnabled = false
                    onChanged()
                    try {
                        ctx.startActivity(
                            Intent(ctx, TepiMainActivity::class.java)
                                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                        )
                    } catch (_: Throwable) { }
                }
            }
        }

        AnimatedContent(
            targetState = engineTab,
            transitionSpec = { fadeIn() togetherWith fadeOut() },
            label = "engineTab"
        ) { tab ->
            if (tab == 2) {
                EmbeddedTepiPanel()
            } else {
                val isHyperTab = tab == 0
                val supported = if (isHyperTab) RobitNotifications.isXiaomiFamily() else LiveUpdates.supported()
                Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
                    // Compact engine status banner
                    Surface(
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(18.dp),
                        color = if (supported) cs.primaryContainer.copy(alpha = 0.55f) else cs.surfaceContainerHigh
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Column(Modifier.weight(1f)) {
                                Text(
                                    if (isHyperTab) "Mode: Xiaomi HyperIsland" else "Mode: Android Island (Live Update)",
                                    fontSize = 13.5.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = cs.onSurface
                                )
                                Text(
                                    when {
                                        isHyperTab && supported -> "Menggunakan Xiaomi Super Island native"
                                        isHyperTab -> "Khusus perangkat Xiaomi HyperOS 3.3+"
                                        supported -> "Menggunakan chip bilah status Android 16+"
                                        else -> "Android 15 ke bawah memakai notifikasi standar"
                                    },
                                    fontSize = 11.5.sp,
                                    color = cs.onSurfaceVariant
                                )
                            }
                            if (isHyperTab) {
                                OutlinedButton(onClick = { IslandSupport.openNotificationSettings(ctx) }) {
                                    Text("Izin", fontSize = 11.5.sp)
                                }
                            }
                        }
                    }

                    GroupLabel("Device")
                    Group {
                        RowItem(
                            icon = R.drawable.ic_bolt,
                            title = "Charging",
                            subtitle = chargingLine,
                            onClick = { Haptics.tick(view); onOpen(1) }
                        ) {
                            HSwitch(chargingOn) {
                                chargingOn = it
                                prefs.chargingEnabled = it
                                onChanged()
                            }
                        }
                        RowDivider()
                        RowItem(
                            icon = R.drawable.ic_thermostat,
                            title = "Temperature",
                            subtitle = tempLine,
                            onClick = { Haptics.tick(view); onOpen(2) }
                        ) {
                            HSwitch(tempOn) {
                                tempOn = it
                                prefs.tempEnabled = it
                                onChanged()
                            }
                        }
                        RowDivider()
                        RowItem(
                            icon = R.drawable.ic_wifi_on,
                            title = "Connectivity",
                            subtitle = connLine,
                            onClick = { Haptics.tick(view); onOpen(4) }
                        ) {
                            HSwitch(connOn) {
                                connOn = it
                                prefs.connEnabled = it
                                onConnToggled(it)
                            }
                        }
                    }

                    GroupLabel("Live info")
                    Group {
                        RowItem(
                            icon = R.drawable.ic_directions_walk,
                            title = "Steps",
                            subtitle = stepsLine,
                            onClick = { Haptics.tick(view); onOpen(3) }
                        ) {
                            HSwitch(stepsOn) {
                                stepsOn = it
                                prefs.stepsEnabled = it
                                onStepsToggled(it)
                            }
                        }
                        RowDivider()
                        RowItem(
                            icon = R.drawable.ic_wx_partly,
                            title = "Weather",
                            subtitle = if (!weatherOn) "Off" else if (prefs.weatherCity.isBlank()) "Pick a city" else prefs.weatherCity.substringBefore(","),
                            onClick = { Haptics.tick(view); onOpen(6) }
                        ) {
                            HSwitch(weatherOn) {
                                weatherOn = it
                                prefs.weatherEnabled = it
                                onWeatherToggled(it)
                            }
                        }
                        RowDivider()
                        RowItem(
                            icon = R.drawable.ic_soccer,
                            title = "Matchday",
                            subtitle = if (!matchOn) "Off" else if (prefs.matchLabel.isBlank()) "Pick a match" else prefs.matchLabel,
                            onClick = { Haptics.tick(view); onOpen(5) }
                        ) {
                            HSwitch(matchOn) {
                                matchOn = it
                                prefs.matchEnabled = it
                                onMatchToggled(it)
                            }
                        }
                    }

                    if (isHyperTab) {
                        GroupLabel("Always on and calls")
                        Group {
                            RowItem(
                                icon = R.drawable.ic_pin,
                                title = "Pinned Island",
                                subtitle = if (!pinnedOn) "Off" else "Always on",
                                onClick = { Haptics.tick(view); onOpen(7) }
                            ) {
                                HSwitch(pinnedOn) {
                                    pinnedOn = it
                                    prefs.pinnedEnabled = it
                                    onChanged()
                                }
                            }
                            RowDivider()
                            RowItem(
                                icon = R.drawable.ic_call,
                                title = "Calls",
                                subtitle = when {
                                    !callOn -> "Off"
                                    !CallAccess.granted(ctx) -> "Needs notification access"
                                    else -> "Any call app"
                                },
                                onClick = { Haptics.tick(view); onOpen(8) }
                            ) {
                                HSwitch(callOn) {
                                    callOn = it
                                    prefs.callEnabled = it
                                    if (!it) CallTracker.end(ctx)
                                    onChanged()
                                }
                            }
                        }
                    } else {
                        GroupLabel("Calls")
                        Group {
                            RowItem(
                                icon = R.drawable.ic_call,
                                title = "Calls",
                                subtitle = when {
                                    !callOn -> "Off"
                                    !CallAccess.granted(ctx) -> "Needs notification access"
                                    else -> "Any call app"
                                },
                                onClick = { Haptics.tick(view); onOpen(8) }
                            ) {
                                HSwitch(callOn) {
                                    callOn = it
                                    prefs.callEnabled = it
                                    if (!it) CallTracker.end(ctx)
                                    onChanged()
                                }
                            }
                        }
                    }

                    GroupLabel("Sub-modules")
                    Group {
                        RowItem(
                            icon = R.drawable.ic_lock,
                            title = "Lock screen island",
                            subtitle = if (lockIslandOn) "Indikator kunci/buka layar aktif" else "Off",
                        ) {
                            HSwitch(lockIslandOn) {
                                lockIslandOn = it
                                prefs.lockIslandEnabled = it
                                onChanged()
                            }
                        }
                        RowDivider()
                        RowItem(
                            icon = R.drawable.ic_check_circle,
                            title = "Privacy indicators",
                            subtitle = if (privacyOn) "Titik hijau kamera & kuning mikrofon" else "Off",
                        ) {
                            HSwitch(privacyOn) {
                                privacyOn = it
                                prefs.privacyEnabled = it
                                onChanged()
                            }
                        }
                    }

                    GroupLabel("Downloads & Mirror")
                    Group {
                        RowItem(
                            icon = R.drawable.ic_download,
                            title = "Downloads",
                            subtitle = if (downloadsOn) "Tampilkan progres unduhan di island" else "Off",
                        ) {
                            HSwitch(downloadsOn) {
                                downloadsOn = it
                                prefs.downloadsEnabled = it
                                onChanged()
                            }
                        }
                        RowDivider()
                        RowItem(
                            icon = R.drawable.ic_bolt,
                            title = "Mirror notifications",
                            subtitle = when {
                                !mirrorOn -> "Off"
                                !CallAccess.granted(ctx) -> "Needs notification access"
                                mirrorIconOnly -> "Mode ikon saja"
                                else -> "Cerminkan pesan chat ke island"
                            },
                        ) {
                            HSwitch(mirrorOn) {
                                mirrorOn = it
                                prefs.mirrorEnabled = it
                                onChanged()
                            }
                        }
                        if (mirrorOn) {
                            RowDivider()
                            RowItem(
                                icon = null,
                                title = "Icon-only mode",
                                subtitle = "Sembunyikan isi pesan di island",
                            ) {
                                HSwitch(mirrorIconOnly) {
                                    mirrorIconOnly = it
                                    prefs.mirrorIconOnly = it
                                    onChanged()
                                }
                            }
                        }
                    }

                    DailyModulesSection(prefs = prefs, onChanged = onChanged)
                }
            }
        }
    }
}
