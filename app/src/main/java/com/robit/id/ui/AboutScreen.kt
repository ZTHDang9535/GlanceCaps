package com.robit.id.ui

import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.Image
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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.robit.id.R
import com.robit.id.update.UpdateChecker

private const val REPO_URL = "https://github.com/nurzenzayn-bot/ROBIT"
private const val RELEASES_URL = "https://github.com/nurzenzayn-bot/ROBIT/releases"
private const val UPSTREAM_URL = "https://github.com/ZTHDang9535/GlanceCaps"
private const val TEPI_URL = "https://github.com/odlaver/tepi-android"
private const val TOOLKIT_URL = "https://github.com/D4vidDf/HyperIsland-ToolKit"
private const val MIUIX_URL = "https://github.com/compose-miuix-ui/miuix"

private fun openUrl(ctx: android.content.Context, url: String) {
    try {
        ctx.startActivity(
            Intent(Intent.ACTION_VIEW, Uri.parse(url)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        )
    } catch (_: Exception) {
    }
}

@Composable
private fun AboutLinkRow(
    title: String,
    subtitle: String,
    badge: String,
    tileColor: Color,
    onClick: () -> Unit,
) {
    val cs = MaterialTheme.colorScheme
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .clickable(onClick = onClick)
            .padding(vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            modifier = Modifier
                .size(40.dp)
                .clip(RoundedCornerShape(12.dp))
                .background(tileColor),
            contentAlignment = Alignment.Center
        ) {
            Text(badge, fontSize = 14.sp, fontWeight = FontWeight.Bold, color = Color.White)
        }
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f)) {
            Text(title, fontSize = 16.sp, fontWeight = FontWeight.Medium, color = cs.onSurface)
            Text(subtitle, fontSize = 13.sp, color = cs.onSurfaceVariant)
        }
        Icon(
            painterResource(R.drawable.ic_chevron_right),
            contentDescription = null,
            tint = cs.onSurfaceVariant,
            modifier = Modifier.size(20.dp)
        )
    }
}

@Composable
fun AboutScreen() {
    val cs = MaterialTheme.colorScheme
    val ctx = LocalContext.current
    val view = LocalView.current
    val version = remember { UpdateChecker.currentVersion(ctx) }

    ScreenFrame(title = "Tentang", spacing = 0.dp) {
        Column(
            modifier = Modifier.fillMaxWidth(),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Spacer(Modifier.height(12.dp))

            Image(
                painter = painterResource(R.drawable.robit_logo),
                contentDescription = "Logo ROBIT",
                contentScale = ContentScale.Crop,
                modifier = Modifier
                    .size(124.dp)
                    .clip(RoundedCornerShape(28.dp))
                    .border(2.dp, cs.primary.copy(alpha = 0.55f), RoundedCornerShape(28.dp))
            )

            Spacer(Modifier.height(16.dp))
            Text("ROBIT", style = MaterialTheme.typography.headlineLarge, fontWeight = FontWeight.Bold)
            if (version.isNotBlank()) {
                Spacer(Modifier.height(4.dp))
                Box(
                    modifier = Modifier
                        .clip(CircleShape)
                        .background(cs.primaryContainer)
                        .padding(horizontal = 12.dp, vertical = 4.dp)
                ) {
                    Text(
                        "v$version",
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.SemiBold,
                        color = cs.onPrimaryContainer
                    )
                }
            }
            Spacer(Modifier.height(12.dp))
            Text(
                "Pengembangan lanjutan dari konsep HyperIsland untuk Android & Xiaomi HyperOS dengan berbagai modul informasi instan.",
                style = MaterialTheme.typography.bodyMedium,
                color = cs.onSurfaceVariant,
                textAlign = TextAlign.Center,
                modifier = Modifier.padding(horizontal = 12.dp)
            )

            Spacer(Modifier.height(24.dp))

            SectionCard("Proyek", Modifier.fillMaxWidth()) {
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    AboutLinkRow(
                        title = "Repositori GitHub",
                        subtitle = "nurzenzayn-bot/ROBIT",
                        badge = "GH",
                        tileColor = Color(0xFF1F2328),
                        onClick = { Haptics.tick(view); openUrl(ctx, REPO_URL) }
                    )
                    AboutLinkRow(
                        title = "Rilis & Pembaruan",
                        subtitle = "Unduh versi terbaru dari GitHub Releases",
                        badge = "v+",
                        tileColor = Color(0xFF2563EB),
                        onClick = { Haptics.tick(view); openUrl(ctx, RELEASES_URL) }
                    )
                }
            }

            Spacer(Modifier.height(16.dp))

            SectionCard("Sumber Asli & Atribusi", Modifier.fillMaxWidth()) {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(
                        "ROBIT merupakan hasil fork dan pengembangan lanjutan dari proyek sumber terbuka berikut:",
                        style = MaterialTheme.typography.bodySmall,
                        color = cs.onSurfaceVariant
                    )
                    Spacer(Modifier.height(2.dp))
                    AboutLinkRow(
                        title = "GlanceCaps (Sumber Asli)",
                        subtitle = "ZTHDang9535/GlanceCaps di GitHub",
                        badge = "SRC",
                        tileColor = Color(0xFF0E7490),
                        onClick = { Haptics.tick(view); openUrl(ctx, UPSTREAM_URL) }
                    )
                    if (com.robit.id.TepiBridge.AVAILABLE) {
                        AboutLinkRow(
                            title = "Tepi untuk Android",
                            subtitle = "R. Revaldo Vabiansyah (odlaver) • Lisensi MIT",
                            badge = "MIT",
                            tileColor = Color(0xFF0284C7),
                            onClick = { Haptics.tick(view); openUrl(ctx, TEPI_URL) }
                        )
                    }
                    AboutLinkRow(
                        title = "HyperIsland-ToolKit",
                        subtitle = "Referensi struktur pulau • D4vidDf (Apache 2.0)",
                        badge = "HI",
                        tileColor = Color(0xFF4F46E5),
                        onClick = { Haptics.tick(view); openUrl(ctx, TOOLKIT_URL) }
                    )
                    AboutLinkRow(
                        title = "Miuix",
                        subtitle = "Referensi komponen UI & feedback (Apache 2.0)",
                        badge = "UI",
                        tileColor = Color(0xFF6D28D9),
                        onClick = { Haptics.tick(view); openUrl(ctx, MIUIX_URL) }
                    )
                }
            }

            Spacer(Modifier.height(28.dp))
            Text(
                "ROBIT • com.robit.id",
                style = MaterialTheme.typography.labelLarge,
                color = cs.onSurfaceVariant,
                textAlign = TextAlign.Center
            )
            Spacer(Modifier.height(8.dp))
        }
    }
}
