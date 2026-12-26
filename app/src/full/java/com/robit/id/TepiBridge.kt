package com.robit.id

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.Settings
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.robit.id.ui.Group
import com.robit.id.ui.GroupLabel
import com.robit.id.ui.HSwitch
import com.robit.id.ui.Haptics
import com.robit.id.ui.RowDivider
import com.robit.id.ui.RowItem
import com.robit.id.ui.Text
import io.github.odlaver.tepi.Access as TepiAccess
import io.github.odlaver.tepi.Check as TepiCheck
import io.github.odlaver.tepi.Listener as TepiListener
import io.github.odlaver.tepi.MainActivity as TepiMainActivity
import io.github.odlaver.tepi.Prefs as TepiPrefs
import io.github.odlaver.tepi.Tour as TepiTour
import kotlinx.coroutines.delay

/**
 * Full-flavor bridge exposing the embedded `:tepi` (Tepi for Android) engine.
 */
object TepiBridge {
    const val AVAILABLE: Boolean = true

    fun openMain(ctx: Context) = start(ctx, TepiMainActivity::class.java)
    fun openCheck(ctx: Context) = start(ctx, TepiCheck::class.java)
    fun openTour(ctx: Context) = start(ctx, TepiTour::class.java)

    private fun start(ctx: Context, cls: Class<*>) {
        try {
            ctx.startActivity(Intent(ctx, cls).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        } catch (_: Throwable) { }
    }

    @Composable
    fun EmbeddedPanel() {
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
                    onClick = { Haptics.tick(view); openMain(ctx) }
                )
                RowDivider()
                RowItem(
                    icon = R.drawable.ic_help,
                    title = "Periksa Tepi",
                    subtitle = "Diagnostik izin & alasan jika island tersembunyi",
                    onClick = { Haptics.tick(view); openCheck(ctx) }
                )
                RowDivider()
                RowItem(
                    icon = R.drawable.ic_rocket,
                    title = "Tur 6 Halaman & Gestur",
                    subtitle = "Latihan gestur langsung pada Tepi Island",
                    onClick = { Haptics.tick(view); openTour(ctx) }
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
}
