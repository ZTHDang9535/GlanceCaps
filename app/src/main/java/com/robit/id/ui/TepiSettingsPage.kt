package com.robit.id.ui

import android.content.Intent
import android.provider.Settings
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.spring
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
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.app.NotificationManagerCompat
import com.robit.id.R
import com.robit.id.data.ModulePrefs
import com.robit.id.overlay.tepi.RobitAssistantHook
import com.robit.id.overlay.tepi.TepiAccessibilityService
import com.robit.id.overlay.tepi.TepiAlertState
import com.robit.id.overlay.tepi.TepiCapsuleMode
import com.robit.id.overlay.tepi.TepiController
import com.robit.id.overlay.tepi.TepiMediaState
import com.robit.id.overlay.tepi.TepiStateHub
import kotlinx.coroutines.delay
import kotlin.math.roundToInt

@Composable
private fun TepiPreviewCard(
    mode: TepiCapsuleMode,
    onModeChange: (TepiCapsuleMode) -> Unit,
    offsetX: Float,
    offsetY: Float,
    idleW: Float,
    idleH: Float,
    compactW: Float,
    compactH: Float,
    expandedW: Float,
    cornerRadius: Float,
    opacity: Float,
    showIdleEyes: Boolean,
) {
    val targetW by animateDpAsState(
        targetValue = when (mode) {
            TepiCapsuleMode.COLLAPSED -> idleW.dp
            TepiCapsuleMode.COMPACT -> compactW.dp.coerceAtMost(260.dp)
            TepiCapsuleMode.EXPANDED -> (expandedW * 0.86f).dp.coerceIn(220.dp, 300.dp)
        },
        animationSpec = spring(dampingRatio = 0.72f, stiffness = 380f),
        label = "tepiPrevW"
    )
    val targetH by animateDpAsState(
        targetValue = when (mode) {
            TepiCapsuleMode.COLLAPSED -> idleH.dp
            TepiCapsuleMode.COMPACT -> compactH.dp
            TepiCapsuleMode.EXPANDED -> 108.dp
        },
        animationSpec = spring(dampingRatio = 0.72f, stiffness = 380f),
        label = "tepiPrevH"
    )
    val targetR by animateDpAsState(
        targetValue = when (mode) {
            TepiCapsuleMode.EXPANDED -> cornerRadius.dp
            else -> targetH / 2f
        },
        animationSpec = spring(dampingRatio = 0.78f, stiffness = 420f),
        label = "tepiPrevR"
    )

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(28.dp))
            .background(
                Brush.verticalGradient(
                    listOf(Color(0xFF0F172A), Color(0xFF1E293B))
                )
            )
            .padding(14.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        // Simulated phone top edge + punch-hole camera
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(148.dp)
                .clip(RoundedCornerShape(20.dp))
                .background(
                    Brush.linearGradient(
                        listOf(Color(0xFF1D4ED8), Color(0xFF4F46E5), Color(0xFF7E22CE))
                    )
                ),
            contentAlignment = Alignment.TopCenter
        ) {
            // Simulated status bar time / icons
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 10.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text("09:41", color = Color.White.copy(alpha = 0.85f), fontSize = 11.sp, fontWeight = FontWeight.SemiBold)
                Text("5G  88%", color = Color.White.copy(alpha = 0.85f), fontSize = 11.sp)
            }

            // Punch-hole camera indicator
            Box(
                modifier = Modifier
                    .padding(top = 12.dp)
                    .size(16.dp)
                    .clip(CircleShape)
                    .background(Color.Black.copy(alpha = 0.5f))
                    .border(1.dp, Color.White.copy(alpha = 0.25f), CircleShape)
            )

            // Live calibrated capsule preview
            Box(
                modifier = Modifier
                    .offset(x = (offsetX * 0.5f).dp, y = (offsetY * 0.65f).dp)
                    .width(targetW)
                    .height(targetH)
                    .clip(RoundedCornerShape(targetR))
                    .background(Color(0xFF080A12).copy(alpha = opacity.coerceIn(0.6f, 1f)))
                    .border(
                        width = if (mode == TepiCapsuleMode.COLLAPSED) 1.dp else 1.5.dp,
                        brush = Brush.linearGradient(
                            if (mode == TepiCapsuleMode.COLLAPSED) listOf(Color.White.copy(0.28f), Color.White.copy(0.18f))
                            else listOf(Color(0xFF22D3EE), Color(0xFF6366F1), Color(0xFFA855F7))
                        ),
                        shape = RoundedCornerShape(targetR)
                    )
                    .clickable {
                        onModeChange(
                            when (mode) {
                                TepiCapsuleMode.COLLAPSED -> TepiCapsuleMode.COMPACT
                                TepiCapsuleMode.COMPACT -> TepiCapsuleMode.EXPANDED
                                TepiCapsuleMode.EXPANDED -> TepiCapsuleMode.COLLAPSED
                            }
                        )
                    },
                contentAlignment = Alignment.Center
            ) {
                when (mode) {
                    TepiCapsuleMode.COLLAPSED -> if (showIdleEyes) {
                        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                            Box(Modifier.size(4.5.dp).clip(CircleShape).background(Color(0xFF38BDF8)))
                            Box(Modifier.size(4.5.dp).clip(CircleShape).background(Color(0xFFA855F7)))
                        }
                    }
                    TepiCapsuleMode.COMPACT -> Row(
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Box(
                            Modifier.size(18.dp).clip(RoundedCornerShape(6.dp))
                                .background(Brush.linearGradient(listOf(Color(0xFF06B6D4), Color(0xFFA855F7))))
                        )
                        Text("ROBIT", color = Color.White, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                        Row(horizontalArrangement = Arrangement.spacedBy(2.dp), verticalAlignment = Alignment.CenterVertically) {
                            listOf(6, 12, 16, 10, 5).forEach { h ->
                                Box(
                                    Modifier.width(2.5.dp).height(h.dp).clip(CircleShape)
                                        .background(Brush.verticalGradient(listOf(Color(0xFF22D3EE), Color(0xFFA855F7))))
                                )
                            }
                        }
                    }
                    TepiCapsuleMode.EXPANDED -> Column(
                        modifier = Modifier.fillMaxWidth().padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                Box(
                                    Modifier.size(36.dp).clip(RoundedCornerShape(10.dp))
                                        .background(Brush.linearGradient(listOf(Color(0xFF06B6D4), Color(0xFFA855F7))))
                                )
                                Column {
                                    Text("Sedang Diputar", color = Color.White, fontSize = 13.sp, fontWeight = FontWeight.Bold)
                                    Text("ROBIT Media • Pratinjau", color = Color(0xFFCBD5E1), fontSize = 11.sp)
                                }
                            }
                            Row(horizontalArrangement = Arrangement.spacedBy(2.dp), verticalAlignment = Alignment.CenterVertically) {
                                listOf(8, 16, 12, 18, 7).forEach { h ->
                                    Box(
                                        Modifier.width(3.dp).height(h.dp).clip(CircleShape)
                                            .background(Brush.verticalGradient(listOf(Color(0xFF22D3EE), Color(0xFFA855F7))))
                                    )
                                }
                            }
                        }
                        Box(
                            Modifier.fillMaxWidth().height(4.dp).clip(CircleShape).background(Color.White.copy(alpha = 0.2f))
                        ) {
                            Box(
                                Modifier.fillMaxWidth(0.58f).height(4.dp).clip(CircleShape)
                                    .background(Brush.horizontalGradient(listOf(Color(0xFF22D3EE), Color(0xFFA855F7))))
                            )
                        }
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceEvenly
                        ) {
                            Text("◀◀", color = Color.White.copy(0.85f), fontSize = 12.sp, fontWeight = FontWeight.Bold)
                            Text("❚❚", color = Color(0xFF38BDF8), fontSize = 13.sp, fontWeight = FontWeight.Bold)
                            Text("▶▶", color = Color.White.copy(0.85f), fontSize = 12.sp, fontWeight = FontWeight.Bold)
                        }
                    }
                }
            }
        }

        Spacer(Modifier.height(10.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            listOf(
                TepiCapsuleMode.COLLAPSED to "Idle",
                TepiCapsuleMode.COMPACT to "Kompak",
                TepiCapsuleMode.EXPANDED to "Lebar"
            ).forEach { (m, label) ->
                val active = mode == m
                Box(
                    modifier = Modifier
                        .clip(CircleShape)
                        .background(if (active) Color(0xFF2563EB) else Color.White.copy(alpha = 0.12f))
                        .clickable { onModeChange(m) }
                        .padding(horizontal = 14.dp, vertical = 6.dp)
                ) {
                    Text(label, color = Color.White, fontSize = 12.sp, fontWeight = if (active) FontWeight.Bold else FontWeight.Normal)
                }
            }
        }
    }
}

@Composable
private fun CalibrationSliderRow(
    title: String,
    valueText: String,
    value: Float,
    range: ClosedFloatingPointRange<Float>,
    onChange: (Float) -> Unit,
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 18.dp, vertical = 8.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(title, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium)
            Text(valueText, style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
        }
        RobitSlider(
            value = value,
            onValueChange = onChange,
            valueRange = range,
            modifier = Modifier.fillMaxWidth()
        )
    }
}

@Composable
private fun TepiPermRow(
    title: String,
    detail: String,
    ok: Boolean,
    buttonText: String,
    onClick: () -> Unit,
) {
    val cs = MaterialTheme.colorScheme
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 18.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(
            painterResource(if (ok) R.drawable.ic_check_circle else R.drawable.ic_error),
            contentDescription = null,
            tint = if (ok) Color(0xFF34C759) else cs.error,
            modifier = Modifier.size(24.dp)
        )
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.Medium)
            Text(detail, style = MaterialTheme.typography.bodySmall, color = cs.onSurfaceVariant)
        }
        Spacer(Modifier.width(8.dp))
        OutlinedButton(onClick = onClick) {
            Text(buttonText, fontSize = 12.sp)
        }
    }
}

@Composable
fun TepiSettingsPage(
    prefs: ModulePrefs,
    onChanged: () -> Unit,
    onBack: () -> Unit,
) {
    val ctx = LocalContext.current
    val view = LocalView.current
    val cs = MaterialTheme.colorScheme
    val runtime by TepiStateHub.status.collectAsState()

    var previewMode by remember { mutableStateOf(TepiCapsuleMode.COMPACT) }
    var tepiEnabled by remember { mutableStateOf(prefs.tepiEnabled) }
    var islandMode by remember { mutableStateOf(prefs.islandMode) }
    var modeMenuOpen by remember { mutableStateOf(false) }

    var offsetX by remember { mutableFloatStateOf(prefs.tepiOffsetX) }
    var offsetY by remember { mutableFloatStateOf(prefs.tepiOffsetY) }
    var idleW by remember { mutableFloatStateOf(prefs.tepiIdleWidth) }
    var idleH by remember { mutableFloatStateOf(prefs.tepiIdleHeight) }
    var compactW by remember { mutableFloatStateOf(prefs.tepiCompactWidth) }
    var compactH by remember { mutableFloatStateOf(prefs.tepiCompactHeight) }
    var expandedW by remember { mutableFloatStateOf(prefs.tepiExpandedWidth) }
    var cornerR by remember { mutableFloatStateOf(prefs.tepiCornerRadius) }
    var opacity by remember { mutableFloatStateOf(prefs.tepiOpacity) }

    var showMedia by remember { mutableStateOf(prefs.tepiShowMedia) }
    var showVis by remember { mutableStateOf(prefs.tepiShowVisualizer) }
    var showNotif by remember { mutableStateOf(prefs.tepiShowNotifications) }
    var showSys by remember { mutableStateOf(prefs.tepiShowSystemEvents) }
    var showEyes by remember { mutableStateOf(prefs.tepiShowIdleEyes) }
    var quickTranslate by remember { mutableStateOf(prefs.tepiQuickTranslate) }
    var bankProtect by remember { mutableStateOf(prefs.tepiBankProtect) }
    var hideLandscape by remember { mutableStateOf(prefs.tepiHideLandscape) }

    var overlayOk by remember { mutableStateOf(Settings.canDrawOverlays(ctx)) }
    var accessOk by remember { mutableStateOf(TepiAccessibilityService.isConnected()) }
    var notifAccessOk by remember {
        mutableStateOf(NotificationManagerCompat.getEnabledListenerPackages(ctx).contains(ctx.packageName))
    }

    // Refresh permission states periodically while user visits Settings
    LaunchedEffect(Unit) {
        while (true) {
            overlayOk = Settings.canDrawOverlays(ctx)
            accessOk = TepiAccessibilityService.isConnected()
            notifAccessOk = NotificationManagerCompat.getEnabledListenerPackages(ctx).contains(ctx.packageName)
            delay(1500L)
        }
    }

    fun pushConfig() {
        TepiController.sync(ctx)
        onChanged()
    }

    val modeOptions = listOf(
        MenuOption("auto", "Auto (System Island)"),
        MenuOption("hyper", "Xiaomi Super Island"),
        MenuOption("live", "Android 16 Live Update"),
        MenuOption("tepi", "Tepi Overlay Saja"),
        MenuOption("hybrid", "Hybrid (Sistem + Tepi)"),
    )
    val modeLabel = modeOptions.firstOrNull { it.key == islandMode }?.label ?: "Auto"

    ScreenFrame(title = "ROBIT Island Style (Tepi)", spacing = 14.dp, onBack = onBack) {
        TepiPreviewCard(
            mode = previewMode,
            onModeChange = { previewMode = it; Haptics.tick(view) },
            offsetX = offsetX,
            offsetY = offsetY,
            idleW = idleW,
            idleH = idleH,
            compactW = compactW,
            compactH = compactH,
            expandedW = expandedW,
            cornerRadius = cornerR,
            opacity = opacity,
            showIdleEyes = showEyes,
        )

        GroupLabel("Mode Tampilan Hibrida")
        Group {
            RowItem(
                icon = R.drawable.ic_bolt,
                title = "Display Mode",
                subtitle = "Pilih engine bawaan sistem, kapsul Tepi, atau keduanya",
                onClick = { Haptics.tick(view); modeMenuOpen = true }
            ) {
                Box {
                    DropdownTrigger(modeLabel, true) { modeMenuOpen = true }
                    OptionMenu(
                        expanded = modeMenuOpen,
                        onDismiss = { modeMenuOpen = false },
                        options = modeOptions,
                        selected = islandMode,
                        onSelect = { key ->
                            islandMode = key
                            prefs.islandMode = key
                            if (key == "tepi" || key == "hybrid") {
                                tepiEnabled = true
                                prefs.tepiEnabled = true
                            }
                            modeMenuOpen = false
                            Haptics.tick(view)
                            pushConfig()
                        }
                    )
                }
            }
            RowDivider()
            RowItem(
                icon = R.drawable.ic_pin,
                title = "Aktifkan Tepi-Style Overlay",
                subtitle = if (runtime.running) {
                    "Aktif via ${if (runtime.windowKind == "accessibility") "Aksesibilitas (di atas status bar)" else "Overlay Aplikasi"}"
                } else {
                    "Kapsul melayang di sekitar punch-hole kamera"
                },
            ) {
                HSwitch(tepiEnabled) {
                    tepiEnabled = it
                    prefs.tepiEnabled = it
                    if (it) TepiStateHub.hideTemporarily(0L)
                    pushConfig()
                }
            }
        }

        GroupLabel("Panduan Izin")
        Group {
            TepiPermRow(
                title = "Tampil di atas aplikasi lain",
                detail = if (overlayOk) "Diizinkan (fallback overlay aktif)" else "Diperlukan agar kapsul selalu tampil",
                ok = overlayOk,
                buttonText = if (overlayOk) "Buka" else "Izinkan",
                onClick = { TepiAccessibilityService.openOverlaySettings(ctx) }
            )
            RowDivider()
            TepiPermRow(
                title = "Layanan Aksesibilitas",
                detail = when {
                    accessOk -> "Terhubung (tampil di atas status bar & layar kunci)"
                    TepiAccessibilityService.isBankPaused(ctx) -> "Dijeda otomatis karena Mode Bank"
                    else -> "Opsional: direkomendasikan agar bisa disentuh di status bar"
                },
                ok = accessOk,
                buttonText = if (accessOk) "Atur" else "Aktifkan",
                onClick = { TepiAccessibilityService.openSettings(ctx) }
            )
            RowDivider()
            TepiPermRow(
                title = "Akses Notifikasi",
                detail = if (notifAccessOk) "Terhubung (media & pratinjau notifikasi aktif)" else "Diperlukan untuk musik, lirik & notifikasi",
                ok = notifAccessOk,
                buttonText = if (notifAccessOk) "Buka" else "Izinkan",
                onClick = {
                    try {
                        ctx.startActivity(Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                    } catch (_: Throwable) { }
                }
            )
            RowDivider()
            Column(Modifier.padding(horizontal = 18.dp, vertical = 12.dp)) {
                Text(
                    "Catatan Android 13–16: Jika Aksesibilitas atau Akses Notifikasi terkunci, buka Info Aplikasi → tombol ⋮ (kanan atas) → pilih \"Izinkan setelan terbatas\" (Allow restricted settings).",
                    style = MaterialTheme.typography.bodySmall,
                    color = cs.onSurfaceVariant
                )
                Spacer(Modifier.height(8.dp))
                OutlinedButton(onClick = { TepiAccessibilityService.openAppDetails(ctx) }) {
                    Text("Buka Info Aplikasi")
                }
            }
        }

        GroupLabel("Kalibrasi Posisi & Ukuran")
        Group {
            CalibrationSliderRow("Offset X", "${offsetX.roundToInt()} dp", offsetX, -60f..60f) {
                offsetX = it; prefs.tepiOffsetX = it; pushConfig()
            }
            RowDivider()
            CalibrationSliderRow("Offset Y (dari atas)", "${offsetY.roundToInt()} dp", offsetY, 0f..48f) {
                offsetY = it; prefs.tepiOffsetY = it; pushConfig()
            }
            RowDivider()
            CalibrationSliderRow("Lebar Idle", "${idleW.roundToInt()} dp", idleW, 44f..140f) {
                idleW = it; prefs.tepiIdleWidth = it; pushConfig()
            }
            RowDivider()
            CalibrationSliderRow("Tinggi Idle", "${idleH.roundToInt()} dp", idleH, 18f..42f) {
                idleH = it; prefs.tepiIdleHeight = it; pushConfig()
            }
            RowDivider()
            CalibrationSliderRow("Lebar Kompak", "${compactW.roundToInt()} dp", compactW, 130f..280f) {
                compactW = it; prefs.tepiCompactWidth = it; pushConfig()
            }
            RowDivider()
            CalibrationSliderRow("Lebar Ekspansi", "${expandedW.roundToInt()} dp", expandedW, 260f..380f) {
                expandedW = it; prefs.tepiExpandedWidth = it; pushConfig()
            }
            RowDivider()
            CalibrationSliderRow("Radius Sudut", "${cornerR.roundToInt()} dp", cornerR, 12f..40f) {
                cornerR = it; prefs.tepiCornerRadius = it; pushConfig()
            }
            RowDivider()
            CalibrationSliderRow("Opasitas Kapsul", "${(opacity * 100).roundToInt()}%", opacity, 0.65f..1f) {
                opacity = it; prefs.tepiOpacity = it; pushConfig()
            }
            RowDivider()
            Box(Modifier.padding(horizontal = 18.dp, vertical = 10.dp)) {
                OutlinedButton(
                    modifier = Modifier.fillMaxWidth(),
                    onClick = {
                        prefs.resetTepiCalibration()
                        offsetX = prefs.tepiOffsetX
                        offsetY = prefs.tepiOffsetY
                        idleW = prefs.tepiIdleWidth
                        idleH = prefs.tepiIdleHeight
                        compactW = prefs.tepiCompactWidth
                        compactH = prefs.tepiCompactHeight
                        expandedW = prefs.tepiExpandedWidth
                        cornerR = prefs.tepiCornerRadius
                        opacity = prefs.tepiOpacity
                        Haptics.confirm(view)
                        pushConfig()
                    }
                ) {
                    Text("Reset Default (Redmi Note 13 Pro 4G)")
                }
            }
        }

        GroupLabel("Fitur Kapsul Tepi")
        Group {
            RowItem(null, "Kontrol Media", "Sampul album, play/pause/next di kapsul") {
                HSwitch(showMedia) { showMedia = it; prefs.tepiShowMedia = it; pushConfig() }
            }
            RowDivider()
            RowItem(null, "Audio Visualizer", "Animasi gelombang warna ROBIT saat musik diputar") {
                HSwitch(showVis) { showVis = it; prefs.tepiShowVisualizer = it; pushConfig() }
            }
            RowDivider()
            RowItem(null, "Notifikasi & Panggilan", "Pratinjau pesan, timer/alarm, dan panggilan") {
                HSwitch(showNotif) { showNotif = it; prefs.tepiShowNotifications = it; pushConfig() }
            }
            RowDivider()
            RowItem(null, "Cerminkan Modul ROBIT", "Charging, suhu, langkah, konektivitas & cuaca") {
                HSwitch(showSys) { showSys = it; prefs.tepiShowSystemEvents = it; pushConfig() }
            }
            RowDivider()
            RowItem(null, "Mata ROBIT saat Idle", "Titik cyan & ungu kecil pada kapsul diam") {
                HSwitch(showEyes) { showEyes = it; prefs.tepiShowIdleEyes = it; pushConfig() }
            }
            RowDivider()
            RowItem(null, "Quick Translate (Ringan)", "Tombol aksi cepat untuk menerjemahkan teks clipboard") {
                HSwitch(quickTranslate) { quickTranslate = it; prefs.tepiQuickTranslate = it; pushConfig() }
            }
            RowDivider()
            RowItem(null, "Proteksi Aplikasi Bank", "Jeda aksesibilitas otomatis saat aplikasi bank dibuka") {
                HSwitch(bankProtect) { bankProtect = it; prefs.tepiBankProtect = it; pushConfig() }
            }
            RowDivider()
            RowItem(null, "Sembunyikan saat Lanskap", "Menghindari gangguan saat menonton video atau game") {
                HSwitch(hideLandscape) { hideLandscape = it; prefs.tepiHideLandscape = it; pushConfig() }
            }
        }

        GroupLabel("Uji Coba Cepat")
        Group {
            Column(
                modifier = Modifier.fillMaxWidth().padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Button(
                    modifier = Modifier.fillMaxWidth(),
                    colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF0E7490)),
                    onClick = {
                        Haptics.tick(view)
                        RobitAssistantHook.showReply("ROBIT Asisten", "Halo! Kapsul Tepi siap menerima perintah.")
                    }
                ) {
                    Text("Uji Hook Asisten ROBIT")
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                    OutlinedButton(
                        modifier = Modifier.weight(1f),
                        onClick = {
                            Haptics.tick(view)
                            TepiStateHub.updateMedia(
                                TepiMediaState(
                                    title = "ROBIT Sample Beat",
                                    artist = "Dynamic Audio",
                                    durationMs = 180_000L,
                                    positionMs = 64_000L,
                                    playing = true,
                                )
                            )
                        }
                    ) { Text("Uji Media", fontSize = 12.sp) }
                    OutlinedButton(
                        modifier = Modifier.weight(1f),
                        onClick = {
                            Haptics.tick(view)
                            TepiStateHub.postAlert(
                                TepiAlertState(
                                    key = "test_notif",
                                    pkg = ctx.packageName,
                                    appLabel = "ROBIT",
                                    title = "Notifikasi Contoh",
                                    text = "Geser untuk ganti kartu, tahan untuk menu cepat.",
                                )
                            )
                        }
                    ) { Text("Uji Notif", fontSize = 12.sp) }
                }
            }
        }
    }
}
