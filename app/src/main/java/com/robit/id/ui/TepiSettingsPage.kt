package com.robit.id.ui

import android.content.Intent
import android.provider.Settings
import android.widget.Toast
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
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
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
import com.robit.id.overlay.tepi.TepiDesktopBridge
import com.robit.id.overlay.tepi.TepiMediaState
import com.robit.id.overlay.tepi.TepiShelfStore
import com.robit.id.overlay.tepi.TepiStateHub
import com.robit.id.overlay.tepi.TepiTransferStatus
import com.robit.id.overlay.tepi.TepiTranslator
import kotlinx.coroutines.delay
import kotlin.math.roundToInt

@Composable
private fun TepiPreviewCard(
    mode: TepiCapsuleMode,
    onModeChange: (TepiCapsuleMode) -> Unit,
    material: String,
    theme: String,
    accentMode: String,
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
    realOverlayActive: Boolean,
) {
    val dark = when (theme) {
        "light" -> false
        "dark" -> true
        else -> appDark()
    }
    val liquid = material == "liquid"
    val frost = material == "frost"

    val bodyColors = if (dark) {
        when {
            liquid -> listOf(Color(0xFF12182A).copy(opacity * 0.85f), Color(0xFF080A14).copy(opacity * 0.92f))
            frost -> listOf(Color(0xFF1A2030).copy(opacity * 0.78f), Color(0xFF0E121E).copy(opacity * 0.86f))
            else -> listOf(Color(0xFF06080E), Color(0xFF06080E))
        }
    } else {
        when {
            liquid -> listOf(Color(0xFFF8FAFF).copy(opacity * 0.88f), Color(0xFFE0E8F6).copy(opacity * 0.94f))
            frost -> listOf(Color(0xFFEEF2F8).copy(opacity * 0.80f), Color(0xFFE2E8F0).copy(opacity * 0.88f))
            else -> listOf(Color.White, Color(0xFFF8FAFC))
        }
    }
    val fg = if (dark) Color.White else Color(0xFF0F172A)
    val subFg = if (dark) Color(0xFFCBD5E1) else Color(0xFF475569)
    val rimColors = when {
        accentMode == "mono" -> if (dark) listOf(Color.White.copy(0.6f), Color.White.copy(0.25f)) else listOf(Color(0xFF0F172A).copy(0.45f), Color(0xFF334155).copy(0.2f))
        mode == TepiCapsuleMode.COLLAPSED -> listOf(Color.White.copy(0.35f), Color.White.copy(0.18f))
        else -> listOf(Color(0xFF22D3EE), Color(0xFF6366F1), Color(0xFFA855F7))
    }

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
        targetValue = if (mode == TepiCapsuleMode.EXPANDED) cornerRadius.dp else targetH / 2f,
        animationSpec = spring(dampingRatio = 0.78f, stiffness = 420f),
        label = "tepiPrevR"
    )

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(28.dp))
            .background(Brush.verticalGradient(listOf(Color(0xFF0F172A), Color(0xFF1E293B))))
            .padding(14.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(148.dp)
                .clip(RoundedCornerShape(20.dp))
                .background(Brush.linearGradient(listOf(Color(0xFF1D4ED8), Color(0xFF4F46E5), Color(0xFF7E22CE)))),
            contentAlignment = Alignment.TopCenter
        ) {
            Row(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 10.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text("09:41", color = Color.White.copy(alpha = 0.85f), fontSize = 11.sp, fontWeight = FontWeight.SemiBold)
                Text(if (realOverlayActive) "LIVE" else "PREVIEW", color = Color.White.copy(alpha = 0.85f), fontSize = 10.sp, fontWeight = FontWeight.Bold)
            }

            Box(
                modifier = Modifier
                    .padding(top = 12.dp)
                    .size(16.dp)
                    .clip(CircleShape)
                    .background(Color.Black.copy(alpha = 0.5f))
                    .border(1.dp, Color.White.copy(alpha = 0.25f), CircleShape)
            )

            Box(
                modifier = Modifier
                    .offset(x = (offsetX * 0.5f).dp, y = (offsetY * 0.65f).dp)
                    .width(targetW)
                    .height(targetH)
                    .clip(RoundedCornerShape(targetR))
                    .background(Brush.verticalGradient(bodyColors))
                    .border(if (mode == TepiCapsuleMode.COLLAPSED) 1.dp else 1.5.dp, Brush.linearGradient(rimColors), RoundedCornerShape(targetR))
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
                            Box(Modifier.size(4.5.dp).clip(CircleShape).background(if (accentMode == "mono") fg else Color(0xFF38BDF8)))
                            Box(Modifier.size(4.5.dp).clip(CircleShape).background(if (accentMode == "mono") subFg else Color(0xFFA855F7)))
                        }
                    }
                    TepiCapsuleMode.COMPACT -> Row(
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Box(Modifier.size(18.dp).clip(RoundedCornerShape(6.dp)).background(Brush.linearGradient(listOf(Color(0xFF06B6D4), Color(0xFFA855F7)))))
                        Text("ROBIT", color = fg, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                        Row(horizontalArrangement = Arrangement.spacedBy(2.dp), verticalAlignment = Alignment.CenterVertically) {
                            listOf(6, 12, 16, 10, 5).forEach { h ->
                                Box(Modifier.width(2.5.dp).height(h.dp).clip(CircleShape).background(Brush.verticalGradient(listOf(Color(0xFF22D3EE), Color(0xFFA855F7)))))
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
                                Box(Modifier.size(36.dp).clip(RoundedCornerShape(10.dp)).background(Brush.linearGradient(listOf(Color(0xFF06B6D4), Color(0xFFA855F7)))))
                                Column {
                                    Text("Sedang Diputar", color = fg, fontSize = 13.sp, fontWeight = FontWeight.Bold)
                                    Text("${material.replaceFirstChar { it.uppercase() }} • ${if (dark) "Dark" else "Light"}", color = subFg, fontSize = 11.sp)
                                }
                            }
                        }
                        Box(Modifier.fillMaxWidth().height(4.dp).clip(CircleShape).background(fg.copy(alpha = 0.2f))) {
                            Box(Modifier.fillMaxWidth(0.58f).height(4.dp).clip(CircleShape).background(Brush.horizontalGradient(listOf(Color(0xFF22D3EE), Color(0xFFA855F7)))))
                        }
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly) {
                            Text("◀◀", color = fg.copy(0.85f), fontSize = 12.sp, fontWeight = FontWeight.Bold)
                            Text("❚❚", color = if (accentMode == "mono") fg else Color(0xFF38BDF8), fontSize = 13.sp, fontWeight = FontWeight.Bold)
                            Text("▶▶", color = fg.copy(0.85f), fontSize = 12.sp, fontWeight = FontWeight.Bold)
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
private fun ChipRow(options: List<Pair<String, String>>, selected: String, onSelect: (String) -> Unit) {
    val cs = MaterialTheme.colorScheme
    Row(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 18.dp, vertical = 10.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        options.forEach { (key, label) ->
            val active = selected == key
            Box(
                modifier = Modifier
                    .weight(1f)
                    .clip(RoundedCornerShape(14.dp))
                    .background(if (active) cs.primary else cs.surfaceVariant)
                    .clickable { onSelect(key) }
                    .padding(vertical = 8.dp),
                contentAlignment = Alignment.Center
            ) {
                Text(label, fontSize = 12.sp, fontWeight = if (active) FontWeight.Bold else FontWeight.Normal, color = if (active) cs.onPrimary else cs.onSurfaceVariant)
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
    Column(modifier = Modifier.fillMaxWidth().padding(horizontal = 18.dp, vertical = 6.dp)) {
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
            Text(title, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium)
            Text(valueText, style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
        }
        RobitSlider(value = value, onValueChange = onChange, valueRange = range, modifier = Modifier.fillMaxWidth())
    }
}

@Composable
fun TepiSettingsPage(
    prefs: ModulePrefs,
    onChanged: () -> Unit,
    onOpenDiagnostics: () -> Unit = {},
    onOpenTour: () -> Unit = {},
    onBack: () -> Unit,
) {
    val ctx = LocalContext.current
    val view = LocalView.current
    val cs = MaterialTheme.colorScheme
    val runtime by TepiStateHub.status.collectAsState()
    val shelfItems by TepiStateHub.shelf.collectAsState()

    var previewMode by remember { mutableStateOf(TepiCapsuleMode.COMPACT) }
    var syncRealIsland by remember { mutableStateOf(false) }

    var tepiEnabled by remember { mutableStateOf(prefs.tepiEnabled) }
    var islandMode by remember { mutableStateOf(prefs.islandMode) }
    var modeMenuOpen by remember { mutableStateOf(false) }

    var material by remember { mutableStateOf(prefs.tepiMaterial) }
    var theme by remember { mutableStateOf(prefs.tepiTheme) }
    var accentMode by remember { mutableStateOf(prefs.tepiAccentMode) }

    var offsetX by remember { mutableFloatStateOf(prefs.tepiOffsetX) }
    var offsetY by remember { mutableFloatStateOf(prefs.tepiOffsetY) }
    var idleW by remember { mutableFloatStateOf(prefs.tepiIdleWidth) }
    var idleH by remember { mutableFloatStateOf(prefs.tepiIdleHeight) }
    var compactW by remember { mutableFloatStateOf(prefs.tepiCompactWidth) }
    var expandedW by remember { mutableFloatStateOf(prefs.tepiExpandedWidth) }
    var cornerR by remember { mutableFloatStateOf(prefs.tepiCornerRadius) }
    var opacity by remember { mutableFloatStateOf(prefs.tepiOpacity) }

    var alwaysVisible by remember { mutableStateOf(prefs.tepiAlwaysVisible) }
    var hideFullscreen by remember { mutableStateOf(prefs.tepiHideFullscreen) }
    var hideLandscape by remember { mutableStateOf(prefs.tepiHideLandscape) }

    var showMedia by remember { mutableStateOf(prefs.tepiShowMedia) }
    var showVis by remember { mutableStateOf(prefs.tepiShowVisualizer) }
    var showNotif by remember { mutableStateOf(prefs.tepiShowNotifications) }
    var showOtp by remember { mutableStateOf(prefs.tepiShowOtp) }
    var showSys by remember { mutableStateOf(prefs.tepiShowSystemEvents) }
    var showEyes by remember { mutableStateOf(prefs.tepiShowIdleEyes) }
    var lyricsOnline by remember { mutableStateOf(prefs.tepiLyricsOnline) }
    var lockLyrics by remember { mutableStateOf(prefs.tepiLockLyricsEnabled) }
    var lockLyricsSize by remember { mutableFloatStateOf(prefs.tepiLockLyricsSizeSp) }
    var lockLyricsPos by remember { mutableStateOf(prefs.tepiLockLyricsPos) }
    var shelfEnabled by remember { mutableStateOf(prefs.tepiShelfEnabled) }
    var desktopEnabled by remember { mutableStateOf(prefs.tepiDesktopEnabled) }
    var pairUri by remember { mutableStateOf("") }
    var desktopHost by remember { mutableStateOf(prefs.tepiDesktopHost) }
    var desktopCode by remember { mutableStateOf(prefs.tepiDesktopCode) }
    var quickTranslate by remember { mutableStateOf(prefs.tepiQuickTranslate) }
    var bankProtect by remember { mutableStateOf(prefs.tepiBankProtect) }

    var overlayOk by remember { mutableStateOf(Settings.canDrawOverlays(ctx)) }
    var accessOk by remember { mutableStateOf(TepiAccessibilityService.isConnected()) }
    var notifAccessOk by remember { mutableStateOf(NotificationManagerCompat.getEnabledListenerPackages(ctx).contains(ctx.packageName)) }

    LaunchedEffect(Unit) {
        while (true) {
            overlayOk = Settings.canDrawOverlays(ctx)
            accessOk = TepiAccessibilityService.isConnected()
            notifAccessOk = NotificationManagerCompat.getEnabledListenerPackages(ctx).contains(ctx.packageName)
            delay(1500L)
        }
    }

    // Live preview on real top-of-screen overlay island when enabled
    LaunchedEffect(syncRealIsland, previewMode) {
        TepiStateHub.setLivePreviewMode(if (syncRealIsland) previewMode else null)
    }
    DisposableEffect(Unit) {
        onDispose { TepiStateHub.setLivePreviewMode(null) }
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
            material = material,
            theme = theme,
            accentMode = accentMode,
            offsetX = offsetX,
            offsetY = offsetY,
            idleW = idleW,
            idleH = idleH,
            compactW = compactW,
            compactH = prefs.tepiCompactHeight,
            expandedW = expandedW,
            cornerRadius = cornerR,
            opacity = opacity,
            showIdleEyes = showEyes,
            realOverlayActive = syncRealIsland && runtime.running,
        )

        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedButton(modifier = Modifier.weight(1f), onClick = onOpenDiagnostics) {
                Text("Periksa ROBIT", fontSize = 12.sp)
            }
            OutlinedButton(modifier = Modifier.weight(1f), onClick = onOpenTour) {
                Text("Tur 6 Halaman", fontSize = 12.sp)
            }
        }

        GroupLabel("Mode Tampilan & Pratinjau Langsung")
        Group {
            RowItem(R.drawable.ic_bolt, "Display Mode", modeLabel, onClick = { modeMenuOpen = true }) {
                Box {
                    DropdownTrigger(modeLabel, true) { modeMenuOpen = true }
                    OptionMenu(
                        expanded = modeMenuOpen,
                        onDismiss = { modeMenuOpen = false },
                        options = modeOptions,
                        selected = islandMode,
                        onSelect = { key ->
                            islandMode = key; prefs.islandMode = key
                            if (key == "tepi" || key == "hybrid") { tepiEnabled = true; prefs.tepiEnabled = true }
                            modeMenuOpen = false; Haptics.tick(view); pushConfig()
                        }
                    )
                }
            }
            RowDivider()
            RowItem(R.drawable.ic_pin, "Aktifkan Tepi-Style Overlay", if (runtime.running) "Berjalan (${runtime.windowKind})" else "Nonaktif") {
                HSwitch(tepiEnabled) {
                    tepiEnabled = it; prefs.tepiEnabled = it
                    if (it) TepiStateHub.hideTemporarily(0L)
                    pushConfig()
                }
            }
            RowDivider()
            RowItem(null, "Pratinjau di Island Asli", "Tampilkan langsung di atas layar saat kalibrasi") {
                HSwitch(syncRealIsland) {
                    syncRealIsland = it
                    if (it && !tepiEnabled) { tepiEnabled = true; prefs.tepiEnabled = true; pushConfig() }
                }
            }
        }

        GroupLabel("Gaya Kaca, Tema & Aksen")
        Group {
            Text("Material Kapsul", style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium, modifier = Modifier.padding(start = 18.dp, top = 12.dp))
            ChipRow(
                listOf("solid" to "Solid Black", "liquid" to "Liquid Glass", "frost" to "Frosted Glass"),
                material
            ) { material = it; prefs.tepiMaterial = it; Haptics.tick(view); pushConfig() }
            RowDivider()
            Text("Tema Kapsul", style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium, modifier = Modifier.padding(start = 18.dp, top = 10.dp))
            ChipRow(
                listOf("dark" to "Dark", "light" to "Light", "system" to "Ikut Sistem"),
                theme
            ) { theme = it; prefs.tepiTheme = it; Haptics.tick(view); pushConfig() }
            RowDivider()
            Text("Warna Aksen", style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium, modifier = Modifier.padding(start = 18.dp, top = 10.dp))
            ChipRow(
                listOf("robit" to "ROBIT", "album" to "Sampul Lagu", "mono" to "Monokrom"),
                accentMode
            ) { accentMode = it; prefs.tepiAccentMode = it; Haptics.tick(view); pushConfig() }
        }

        GroupLabel("Perilaku Layar & Orientasi")
        Group {
            RowItem(null, "Always Visible", "Island tetap tampil selama sakelar sembunyi tidak aktif") {
                HSwitch(alwaysVisible) { alwaysVisible = it; prefs.tepiAlwaysVisible = it; pushConfig() }
            }
            RowDivider()
            RowItem(null, "Auto-hide Fullscreen Video", "Sembunyikan otomatis saat video/game layar penuh") {
                HSwitch(hideFullscreen) { hideFullscreen = it; prefs.tepiHideFullscreen = it; pushConfig() }
            }
            RowDivider()
            RowItem(null, "Sembunyikan saat Lanskap", "Matikan untuk dukungan penuh portrait & landscape") {
                HSwitch(hideLandscape) { hideLandscape = it; prefs.tepiHideLandscape = it; pushConfig() }
            }
        }

        GroupLabel("Musik & Lirik")
        Group {
            RowItem(null, "Kontrol Media & Visualizer", "Sampul album, tombol putar & gelombang audio") {
                HSwitch(showMedia && showVis) { showMedia = it; showVis = it; prefs.tepiShowMedia = it; prefs.tepiShowVisualizer = it; pushConfig() }
            }
            RowDivider()
            RowItem(null, "Lirik Tersinkron (LRCLIB)", "Tampilkan 2 baris lirik di kartu musik") {
                HSwitch(lyricsOnline) { lyricsOnline = it; prefs.tepiLyricsOnline = it; pushConfig() }
            }
            RowDivider()
            RowItem(null, "Lirik di Layar Kunci", "Tampil besar di ruang kosong layar kunci (default OFF)") {
                HSwitch(lockLyrics) { lockLyrics = it; prefs.tepiLockLyricsEnabled = it; pushConfig() }
            }
            if (lockLyrics) {
                RowDivider()
                CalibrationSliderRow("Ukuran Huruf Lirik", "${lockLyricsSize.roundToInt()} sp", lockLyricsSize, 16f..34f) {
                    lockLyricsSize = it; prefs.tepiLockLyricsSizeSp = it; pushConfig()
                }
                RowDivider()
                Text("Posisi Lirik Layar Kunci", style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium, modifier = Modifier.padding(start = 18.dp, top = 8.dp))
                ChipRow(
                    listOf("top" to "Atas", "middle" to "Tengah", "bottom" to "Bawah"),
                    lockLyricsPos
                ) { lockLyricsPos = it; prefs.tepiLockLyricsPos = it; pushConfig() }
            }
        }

        GroupLabel("Rak Transfer File (Shelf)")
        Group {
            RowItem(null, "Aktifkan Rak di Island", "Menampilkan file masuk/keluar, progres, Batal & Ulangi") {
                HSwitch(shelfEnabled) { shelfEnabled = it; prefs.tepiShelfEnabled = it; pushConfig() }
            }
            if (shelfItems.isNotEmpty()) {
                RowDivider()
                Column(Modifier.padding(horizontal = 18.dp, vertical = 10.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    shelfItems.take(3).forEach { item ->
                        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                Text("${if (item.incoming) "↓" else "↑"} ${item.title}", style = MaterialTheme.typography.bodySmall, fontWeight = FontWeight.SemiBold)
                                Text("${item.progress}%", style = MaterialTheme.typography.labelSmall, color = cs.primary)
                            }
                            LinearProgressIndicator(progress = { item.progress / 100f }, modifier = Modifier.fillMaxWidth().height(4.dp).clip(CircleShape))
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                if (item.status == TepiTransferStatus.TRANSFERRING) {
                                    OutlinedButton(onClick = { TepiShelfStore.cancel(item.id) }) { Text("Batal", fontSize = 11.sp) }
                                } else if (item.status == TepiTransferStatus.CANCELLED || item.status == TepiTransferStatus.FAILED) {
                                    OutlinedButton(onClick = { TepiShelfStore.retry(item.id) }) { Text("Ulangi", fontSize = 11.sp) }
                                }
                            }
                        }
                    }
                }
            }
            RowDivider()
            Box(Modifier.padding(horizontal = 18.dp, vertical = 10.dp)) {
                OutlinedButton(modifier = Modifier.fillMaxWidth(), onClick = { TepiShelfStore.enqueueDemoTransfer() }) {
                    Text("Simulasi Transfer Rak")
                }
            }
        }

        GroupLabel("Integrasi Laptop (Opsional)")
        Group {
            RowItem(null, "Jembatan Desktop", if (TepiDesktopBridge.isPaired(ctx)) "Terhubung ke $desktopHost" else "Nonaktif (opsional)") {
                HSwitch(desktopEnabled) { desktopEnabled = it; prefs.tepiDesktopEnabled = it; pushConfig() }
            }
            if (desktopEnabled) {
                RowDivider()
                Column(Modifier.padding(horizontal = 18.dp, vertical = 10.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = pairUri,
                        onValueChange = { pairUri = it },
                        label = { Text("Tempel URI QR (robit://pair?host=...&code=...)") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                        Button(
                            modifier = Modifier.weight(1f),
                            onClick = {
                                val parsed = TepiDesktopBridge.parseQrUri(pairUri)
                                if (parsed != null) {
                                    TepiDesktopBridge.savePairing(ctx, parsed)
                                    desktopHost = parsed.host
                                    desktopCode = parsed.code
                                    Toast.makeText(ctx, "Dipasangkan ke ${parsed.host}", Toast.LENGTH_SHORT).show()
                                } else {
                                    Toast.makeText(ctx, "Format URI QR tidak valid", Toast.LENGTH_SHORT).show()
                                }
                            }
                        ) { Text("Pasangkan", fontSize = 12.sp) }
                        OutlinedButton(
                            modifier = Modifier.weight(1f),
                            onClick = {
                                TepiDesktopBridge.unpair(ctx)
                                desktopEnabled = false; desktopHost = ""; desktopCode = ""
                            }
                        ) { Text("Putuskan", fontSize = 12.sp) }
                    }
                    if (desktopCode.isNotBlank()) {
                        Text("Terhubung: $desktopHost • Kode: ${desktopCode.take(4)}••••", style = MaterialTheme.typography.bodySmall, color = cs.onSurfaceVariant)
                    }
                }
            }
        }

        GroupLabel("Notifikasi, OTP & Terjemahan")
        Group {
            RowItem(null, "Notifikasi & Panggilan", "Pratinjau pesan, timer/alarm, dan panggilan") {
                HSwitch(showNotif) { showNotif = it; prefs.tepiShowNotifications = it; pushConfig() }
            }
            RowDivider()
            RowItem(null, "Deteksi OTP Otomatis", "Tombol Salin Kode (disembunyikan di layar kunci)") {
                HSwitch(showOtp) { showOtp = it; prefs.tepiShowOtp = it; pushConfig() }
            }
            RowDivider()
            RowItem(null, "Cerminkan Modul ROBIT", "Charging, suhu, konektivitas & cuaca") {
                HSwitch(showSys) { showSys = it; prefs.tepiShowSystemEvents = it; pushConfig() }
            }
            RowDivider()
            RowItem(null, "Mata ROBIT saat Idle", "Titik cyan & ungu kecil pada kapsul diam") {
                HSwitch(showEyes) { showEyes = it; prefs.tepiShowIdleEyes = it; pushConfig() }
            }
            RowDivider()
            RowItem(null, "Terjemahan Cepat", "Varian aktif: ${TepiTranslator.label}") {
                HSwitch(quickTranslate) { quickTranslate = it; prefs.tepiQuickTranslate = it; pushConfig() }
            }
            RowDivider()
            RowItem(null, "Proteksi Aplikasi Bank", "Jeda aksesibilitas otomatis saat aplikasi bank dibuka") {
                HSwitch(bankProtect) { bankProtect = it; prefs.tepiBankProtect = it; pushConfig() }
            }
        }

        GroupLabel("Kalibrasi Posisi & Ukuran")
        Group {
            CalibrationSliderRow("Offset X", "${offsetX.roundToInt()} dp", offsetX, -60f..60f) { offsetX = it; prefs.tepiOffsetX = it; pushConfig() }
            RowDivider()
            CalibrationSliderRow("Offset Y (dari atas)", "${offsetY.roundToInt()} dp", offsetY, 0f..48f) { offsetY = it; prefs.tepiOffsetY = it; pushConfig() }
            RowDivider()
            CalibrationSliderRow("Lebar Idle", "${idleW.roundToInt()} dp", idleW, 44f..140f) { idleW = it; prefs.tepiIdleWidth = it; pushConfig() }
            RowDivider()
            CalibrationSliderRow("Tinggi Idle", "${idleH.roundToInt()} dp", idleH, 18f..42f) { idleH = it; prefs.tepiIdleHeight = it; pushConfig() }
            RowDivider()
            CalibrationSliderRow("Lebar Kompak", "${compactW.roundToInt()} dp", compactW, 130f..280f) { compactW = it; prefs.tepiCompactWidth = it; pushConfig() }
            RowDivider()
            CalibrationSliderRow("Lebar Ekspansi", "${expandedW.roundToInt()} dp", expandedW, 260f..380f) { expandedW = it; prefs.tepiExpandedWidth = it; pushConfig() }
            RowDivider()
            CalibrationSliderRow("Radius Sudut", "${cornerR.roundToInt()} dp", cornerR, 12f..40f) { cornerR = it; prefs.tepiCornerRadius = it; pushConfig() }
            RowDivider()
            CalibrationSliderRow("Opasitas Kapsul", "${(opacity * 100).roundToInt()}%", opacity, 0.65f..1f) { opacity = it; prefs.tepiOpacity = it; pushConfig() }
            RowDivider()
            Box(Modifier.padding(horizontal = 18.dp, vertical = 10.dp)) {
                OutlinedButton(
                    modifier = Modifier.fillMaxWidth(),
                    onClick = {
                        prefs.resetTepiCalibration()
                        offsetX = prefs.tepiOffsetX; offsetY = prefs.tepiOffsetY
                        idleW = prefs.tepiIdleWidth; idleH = prefs.tepiIdleHeight
                        compactW = prefs.tepiCompactWidth; expandedW = prefs.tepiExpandedWidth
                        cornerR = prefs.tepiCornerRadius; opacity = prefs.tepiOpacity
                        Haptics.confirm(view); pushConfig()
                    }
                ) { Text("Reset Default (Redmi Note 13 Pro 4G)") }
            }
        }

        GroupLabel("Izin & Uji Coba")
        Group {
            RowItem(
                if (overlayOk) R.drawable.ic_check_circle else R.drawable.ic_error,
                "Display over other apps",
                if (overlayOk) "Diizinkan" else "Belum diizinkan",
                onClick = { TepiAccessibilityService.openOverlaySettings(ctx) }
            )
            RowDivider()
            RowItem(
                if (accessOk) R.drawable.ic_check_circle else R.drawable.ic_error,
                "Accessibility Service",
                if (accessOk) "Terhubung" else "Opsional (Android 13–16: Izinkan setelan terbatas)",
                onClick = { TepiAccessibilityService.openSettings(ctx) }
            )
            RowDivider()
            RowItem(
                if (notifAccessOk) R.drawable.ic_check_circle else R.drawable.ic_error,
                "Notification Access",
                if (notifAccessOk) "Terhubung" else "Belum aktif",
                onClick = {
                    try { ctx.startActivity(Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) } catch (_: Throwable) { }
                }
            )
            RowDivider()
            Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(
                    modifier = Modifier.fillMaxWidth(),
                    colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF0E7490)),
                    onClick = { RobitAssistantHook.showReply("ROBIT Asisten", "Halo! Kapsul Tepi v2.6.1 siap dipakai.") }
                ) { Text("Uji Hook Asisten ROBIT") }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                    OutlinedButton(modifier = Modifier.weight(1f), onClick = {
                        TepiStateHub.updateMedia(TepiMediaState(title = "ROBIT Sample Beat", artist = "Dynamic Audio", durationMs = 180_000L, positionMs = 64_000L, playing = true))
                    }) { Text("Uji Media", fontSize = 12.sp) }
                    OutlinedButton(modifier = Modifier.weight(1f), onClick = {
                        TepiStateHub.postAlert(TepiAlertState(key = "test_otp", pkg = ctx.packageName, appLabel = "Bank Demo", title = "Verifikasi Login", text = "Kode OTP kamu adalah 482913. Jangan bagikan.", otpCode = "482913"))
                    }) { Text("Uji OTP", fontSize = 12.sp) }
                }
            }
        }
    }
}
