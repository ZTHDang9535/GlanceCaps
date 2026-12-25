/*
 * Adapted from Tepi untuk Android (https://github.com/odlaver/tepi-android)
 * Copyright (c) 2026 R. Revaldo Vabiansyah (odlaver)
 * Licensed under the MIT License.
 */
package com.robit.id.ui

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Intent
import android.os.Build
import android.os.PowerManager
import android.provider.Settings
import android.widget.Toast
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.app.NotificationManagerCompat
import com.robit.id.BuildConfig
import com.robit.id.R
import com.robit.id.data.ModulePrefs
import com.robit.id.overlay.tepi.TepiAccessibilityService
import com.robit.id.overlay.tepi.TepiController
import com.robit.id.overlay.tepi.TepiHideReason
import com.robit.id.overlay.tepi.TepiStateHub
import com.robit.id.overlay.tepi.TepiTranslator
import kotlinx.coroutines.delay

@Composable
private fun DiagRow(
    title: String,
    value: String,
    ok: Boolean?,
    actionLabel: String? = null,
    onAction: (() -> Unit)? = null,
) {
    val cs = MaterialTheme.colorScheme
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 18.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        val (icon, tint) = when (ok) {
            true -> R.drawable.ic_check_circle to Color(0xFF34C759)
            false -> R.drawable.ic_error to cs.error
            null -> R.drawable.ic_help to cs.primary
        }
        Icon(painterResource(icon), contentDescription = null, tint = tint, modifier = Modifier.size(22.dp))
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold)
            Text(value, style = MaterialTheme.typography.bodySmall, color = cs.onSurfaceVariant)
        }
        if (actionLabel != null && onAction != null) {
            Spacer(Modifier.width(8.dp))
            OutlinedButton(onClick = onAction) {
                Text(actionLabel, fontSize = 11.5.sp)
            }
        }
    }
}

private fun reasonText(r: TepiHideReason, bankName: String): String = when (r) {
    TepiHideReason.NONE -> "Tampil normal"
    TepiHideReason.DISABLED -> "Sakelar overlay nonaktif"
    TepiHideReason.NO_PERMISSION -> "Izin overlay / aksesibilitas belum diberikan"
    TepiHideReason.HOUR -> "Sedang disembunyikan sementara (1 jam)"
    TepiHideReason.LANDSCAPE -> "Disembunyikan karena layar lanskap"
    TepiHideReason.FULLSCREEN -> "Disembunyikan otomatis saat layar penuh / video"
    TepiHideReason.BANK_PAUSED -> if (bankName.isNotBlank()) "Dijeda otomatis karena aplikasi bank ($bankName)" else "Dijeda karena Mode Bank"
    TepiHideReason.NOT_ALWAYS_VISIBLE -> "Idle (mode Always Visible mati)"
}

@Composable
fun TepiDiagnosticsPage(
    prefs: ModulePrefs,
    onBack: () -> Unit,
) {
    val ctx = LocalContext.current
    val view = LocalView.current
    val status by TepiStateHub.status.collectAsState()

    var overlayOk by remember { mutableStateOf(Settings.canDrawOverlays(ctx)) }
    var accessOk by remember { mutableStateOf(TepiAccessibilityService.isConnected()) }
    var notifOk by remember { mutableStateOf(NotificationManagerCompat.getEnabledListenerPackages(ctx).contains(ctx.packageName)) }
    var batteryFree by remember { mutableStateOf(true) }

    LaunchedEffect(Unit) {
        while (true) {
            overlayOk = Settings.canDrawOverlays(ctx)
            accessOk = TepiAccessibilityService.isConnected()
            notifOk = NotificationManagerCompat.getEnabledListenerPackages(ctx).contains(ctx.packageName)
            val pm = ctx.getSystemService(PowerManager::class.java)
            batteryFree = pm?.isIgnoringBatteryOptimizations(ctx.packageName) ?: true
            delay(1500L)
        }
    }

    val islandSummary = when {
        !prefs.tepiActive() -> "Nonaktif"
        !overlayOk && !accessOk -> "Izin overlay belum aktif"
        !status.running -> "Belum berjalan (tekan Muat Ulang)"
        else -> reasonText(status.hideReason, status.bankAppName)
    }

    val report = remember(status, overlayOk, accessOk, notifOk, batteryFree) {
        buildString {
            appendLine("ROBIT ${BuildConfig.VERSION_NAME} (${BuildConfig.FLAVOR}) • ${Build.MANUFACTURER} ${Build.MODEL}")
            appendLine("Android ${Build.VERSION.RELEASE} (SDK ${Build.VERSION.SDK_INT})")
            appendLine("Status Island: $islandSummary")
            appendLine("Jenis Jendela: ${status.windowKind}")
            appendLine("Gaya Kaca: ${prefs.tepiMaterial} | Tema: ${prefs.tepiTheme} | Aksen: ${prefs.tepiAccentMode}")
            appendLine("Always Visible: ${prefs.tepiAlwaysVisible} | Hide Fullscreen: ${prefs.tepiHideFullscreen} | Hide Landscape: ${prefs.tepiHideLandscape}")
            appendLine("Izin Overlay: $overlayOk | Aksesibilitas: $accessOk | Akses Notifikasi: $notifOk | Bebas Baterai: $batteryFree")
            appendLine("Lirik Layar Kunci: ${prefs.tepiLockLyricsEnabled} (aktif: ${status.lockLyricsActive})")
            appendLine("Translator: ${TepiTranslator.label}")
        }
    }

    ScreenFrame(title = "Periksa ROBIT", spacing = 14.dp, onBack = onBack) {
        GroupLabel("Status Saat Ini")
        Group {
            DiagRow(
                title = "Status Island",
                value = islandSummary,
                ok = status.running && status.hideReason == TepiHideReason.NONE,
                actionLabel = when {
                    !prefs.tepiActive() -> "Aktifkan"
                    status.hideReason == TepiHideReason.HOUR -> "Tampilkan"
                    !status.running -> "Muat Ulang"
                    else -> null
                },
                onAction = {
                    when {
                        !prefs.tepiActive() -> { prefs.tepiEnabled = true; TepiController.sync(ctx) }
                        status.hideReason == TepiHideReason.HOUR -> TepiStateHub.hideTemporarily(0L)
                        else -> TepiController.sync(ctx)
                    }
                    Haptics.tick(view)
                }
            )
            RowDivider()
            DiagRow(
                title = "Posisi Jendela",
                value = when (status.windowKind) {
                    "accessibility" -> "Di atas status bar & layar kunci (Aksesibilitas)"
                    "overlay" -> "Di bawah status bar (Overlay Aplikasi)"
                    else -> "Belum terpasang"
                },
                ok = status.windowKind != "none",
                actionLabel = if (!accessOk) "Tingkatkan" else null,
                onAction = { TepiAccessibilityService.openSettings(ctx) }
            )
            RowDivider()
            DiagRow(
                title = "Orientasi & Fullscreen",
                value = "Lanskap: ${if (status.isLandscape) "Ya" else "Tidak"} • Fullscreen: ${if (status.isFullscreen) "Ya" else "Tidak"}",
                ok = null
            )
        }

        GroupLabel("Izin & Setelan Terbatas")
        Group {
            DiagRow(
                title = "Tampil di atas aplikasi lain",
                value = if (overlayOk) "Diizinkan" else "Belum diizinkan",
                ok = overlayOk,
                actionLabel = if (!overlayOk) "Izinkan" else "Buka",
                onAction = { TepiAccessibilityService.openOverlaySettings(ctx) }
            )
            RowDivider()
            DiagRow(
                title = "Layanan Aksesibilitas",
                value = when {
                    accessOk -> "Terhubung"
                    TepiAccessibilityService.isBankPaused(ctx) -> "Dijeda otomatis karena Mode Bank"
                    else -> "Belum aktif (direkomendasikan untuk status bar & lirik layar kunci)"
                },
                ok = accessOk,
                actionLabel = if (!accessOk) "Aktifkan" else "Atur",
                onAction = { TepiAccessibilityService.openSettings(ctx) }
            )
            RowDivider()
            DiagRow(
                title = "Akses Notifikasi",
                value = if (notifOk) "Terhubung" else "Belum aktif (diperlukan untuk musik, lirik & OTP)",
                ok = notifOk,
                actionLabel = if (!notifOk) "Izinkan" else "Buka",
                onAction = {
                    try {
                        ctx.startActivity(Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                    } catch (_: Throwable) { }
                }
            )
            RowDivider()
            DiagRow(
                title = "Pembatasan Baterai",
                value = if (batteryFree) "Tidak dibatasi (aman di latar belakang)" else "Dibatasi sistem — berisiko dihentikan HyperOS",
                ok = batteryFree,
                actionLabel = if (!batteryFree) "Atur" else null,
                onAction = {
                    try {
                        ctx.startActivity(Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                    } catch (_: Throwable) { }
                }
            )
            RowDivider()
            DiagRow(
                title = "Setelan Terbatas (Android 13–16)",
                value = "Jika sakelar Aksesibilitas/Notifikasi terkunci, buka Info Aplikasi → ⋮ → Izinkan setelan terbatas.",
                ok = null,
                actionLabel = "Info App",
                onAction = { TepiAccessibilityService.openAppDetails(ctx) }
            )
        }

        GroupLabel("Info Perangkat & Varian")
        Group {
            Column(Modifier.padding(horizontal = 18.dp, vertical = 12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text("ROBIT v${BuildConfig.VERSION_NAME} • Varian ${BuildConfig.FLAVOR.uppercase()}", style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold)
                Text("${Build.MANUFACTURER} ${Build.MODEL} • Android ${Build.VERSION.RELEASE} (API ${Build.VERSION.SDK_INT})", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Text("Terjemahan: ${TepiTranslator.label}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }

        Button(
            modifier = Modifier.fillMaxWidth(),
            onClick = {
                val cm = ctx.getSystemService(ClipboardManager::class.java)
                cm?.setPrimaryClip(ClipData.newPlainText("ROBIT Diagnostic", report))
                Haptics.confirm(view)
                Toast.makeText(ctx, "Laporan diagnostik disalin", Toast.LENGTH_SHORT).show()
            }
        ) {
            Text("Salin Laporan Diagnostik")
        }
    }
}
