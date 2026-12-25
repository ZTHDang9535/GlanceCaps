package com.robit.id.ui

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.detectDragGestures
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
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.robit.id.R
import com.robit.id.data.ModulePrefs
import kotlin.math.abs

private data class TourSlide(
    val badge: String,
    val title: String,
    val body: String,
    val points: List<String>,
)

private val tourSlides = listOf(
    TourSlide(
        "1 / 6",
        "Selamat Datang di ROBIT Island",
        "ROBIT menggabungkan Xiaomi Super Island / Live Update bawaan sistem dengan kapsul Dynamic Island bergaya Tepi yang mulus di sekitar kamera depan.",
        listOf("Pilih mode Sistem, Tepi Overlay, atau Hybrid", "Animasi spring 60–120Hz tanpa menguras baterai (0 FPS saat diam)", "Mendukung HP, tablet, dan layar lipat (portrait & landscape)")
    ),
    TourSlide(
        "2 / 6",
        "Gaya Kaca & Tema",
        "Sesuaikan tampilan kapsul agar menyatu dengan wallpaper dan tema favoritmu.",
        listOf("Solid Black — AMOLED hitam pekat hemat daya", "Liquid Glass (Kaca Cair) — kilau specular & shimmer halus", "Frosted Glass (Kaca Buram) — transparan lembut dengan aksen album / ROBIT")
    ),
    TourSlide(
        "3 / 6",
        "Izin & Setelan Terbatas",
        "Agar kapsul bisa disentuh di atas status bar dan membaca media/OTP, aktifkan izin yang diperlukan.",
        listOf("Tampil di atas aplikasi lain (fallback overlay)", "Layanan Aksesibilitas (status bar, layar kunci & proteksi aplikasi bank otomatis)", "Android 13–16: Info Aplikasi → ⋮ → Izinkan setelan terbatas")
    ),
    TourSlide(
        "4 / 6",
        "Latihan Gestur Langsung",
        "Coba langsung keempat gestur utama pada kapsul latihan di bawah ini!",
        emptyList()
    ),
    TourSlide(
        "5 / 6",
        "Musik, Lirik Layar Kunci & OTP",
        "Kontrol musik, lihat lirik tersinkronisasi dari LRCLIB, dan salin kode OTP sekali ketuk.",
        listOf("Lirik Layar Kunci (default OFF) otomatis menghindari kartu notifikasi", "Kode OTP dideteksi otomatis & disembunyikan saat layar terkunci", "Terjemahan cepat: varian Lite (Intent) & Full (ML Kit on-device)")
    ),
    TourSlide(
        "6 / 6",
        "Rak File, Asisten ROBIT & Diagnostik",
        "Semua alat praktis berkumpul di satu kapsul dan mudah diperiksa kapan saja.",
        listOf("Rak Transfer File: pantau progres, Batal, dan Ulangi", "Integrasi Desktop opsional via pairing QR", "Gunakan menu Periksa ROBIT jika island tersembunyi atau butuh izin")
    ),
)

@Composable
fun TepiTourScreen(
    prefs: ModulePrefs,
    onBack: () -> Unit,
) {
    val view = LocalView.current
    val cs = MaterialTheme.colorScheme
    var step by remember { mutableIntStateOf(0) }

    // Interactive gesture practice state (page 4)
    var didTap by remember { mutableStateOf(false) }
    var didHold by remember { mutableStateOf(false) }
    var didSwipeSide by remember { mutableStateOf(false) }
    var didSwipeUp by remember { mutableStateOf(false) }
    var practiceExpanded by remember { mutableStateOf(false) }
    var dragX by remember { mutableFloatStateOf(0f) }
    var dragY by remember { mutableFloatStateOf(0f) }

    val capsuleW by animateDpAsState(if (practiceExpanded) 250.dp else 156.dp, spring(0.7f, 380f), label = "tourW")
    val capsuleH by animateDpAsState(if (practiceExpanded) 74.dp else 38.dp, spring(0.7f, 380f), label = "tourH")

    val slide = tourSlides[step]

    ScreenFrame(title = "Tur ROBIT (${step + 1}/6)", spacing = 14.dp, onBack = onBack) {
        // Progress dots
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(6.dp, Alignment.CenterHorizontally)
        ) {
            tourSlides.indices.forEach { i ->
                Box(
                    Modifier
                        .height(6.dp)
                        .width(if (i == step) 24.dp else 8.dp)
                        .clip(CircleShape)
                        .background(if (i == step) cs.primary else cs.outlineVariant)
                )
            }
        }

        AnimatedContent(targetState = step, label = "tourSlide") { idx ->
            val s = tourSlides[idx]
            Group {
                Column(
                    modifier = Modifier.fillMaxWidth().padding(20.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .clip(CircleShape)
                            .background(cs.primaryContainer)
                            .padding(horizontal = 12.dp, vertical = 4.dp)
                    ) {
                        Text(s.badge, style = MaterialTheme.typography.labelMedium, color = cs.onPrimaryContainer, fontWeight = FontWeight.Bold)
                    }
                    Text(s.title, style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
                    Text(s.body, style = MaterialTheme.typography.bodyMedium, color = cs.onSurfaceVariant)

                    if (idx == 3) {
                        // Live interactive gesture practice capsule
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(132.dp)
                                .clip(RoundedCornerShape(22.dp))
                                .background(Brush.linearGradient(listOf(Color(0xFF0F172A), Color(0xFF1E3A8A)))),
                            contentAlignment = Alignment.Center
                        ) {
                            @OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)
                            Box(
                                modifier = Modifier
                                    .width(capsuleW)
                                    .height(capsuleH)
                                    .clip(RoundedCornerShape(24.dp))
                                    .background(Color(0xFF080A12))
                                    .border(1.5.dp, Brush.linearGradient(listOf(Color(0xFF22D3EE), Color(0xFFA855F7))), RoundedCornerShape(24.dp))
                                    .combinedClickable(
                                        onClick = {
                                            didTap = true
                                            practiceExpanded = !practiceExpanded
                                            Haptics.tick(view)
                                        },
                                        onLongClick = {
                                            didHold = true
                                            Haptics.confirm(view)
                                        }
                                    )
                                    .pointerInput(Unit) {
                                        detectDragGestures(
                                            onDragStart = { dragX = 0f; dragY = 0f },
                                            onDrag = { _, amt -> dragX += amt.x; dragY += amt.y },
                                            onDragEnd = {
                                                if (abs(dragX) > abs(dragY) && abs(dragX) > 45f) {
                                                    didSwipeSide = true
                                                    Haptics.tick(view)
                                                } else if (dragY < -40f) {
                                                    didSwipeUp = true
                                                    practiceExpanded = false
                                                    Haptics.tick(view)
                                                }
                                            }
                                        )
                                    },
                                contentAlignment = Alignment.Center
                            ) {
                                Text(
                                    if (practiceExpanded) "Coba geser atas / tahan!" else "Ketuk, tahan, atau geser",
                                    color = Color.White,
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    textAlign = TextAlign.Center
                                )
                            }
                        }
                        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            GestureCheck("Ketuk untuk ekspansi / tutup", didTap)
                            GestureCheck("Tahan untuk membuka menu cepat", didHold)
                            GestureCheck("Geser kiri / kanan untuk ganti kartu", didSwipeSide)
                            GestureCheck("Geser ke atas untuk menutup / buang", didSwipeUp)
                        }
                    } else {
                        s.points.forEach { pt ->
                            Row(verticalAlignment = Alignment.Top, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                Icon(painterResource(R.drawable.ic_check_circle), contentDescription = null, tint = Color(0xFF06B6D4), modifier = Modifier.padding(top = 2.dp).size(16.dp))
                                Text(pt, style = MaterialTheme.typography.bodyMedium)
                            }
                        }
                    }
                }
            }
        }

        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            if (step > 0) {
                OutlinedButton(
                    modifier = Modifier.weight(1f),
                    onClick = { step--; Haptics.tick(view) }
                ) { Text("Sebelumnya") }
            }
            Button(
                modifier = Modifier.weight(1f),
                onClick = {
                    Haptics.tick(view)
                    if (step < tourSlides.lastIndex) step++
                    else {
                        prefs.tepiTourDone = true
                        onBack()
                    }
                }
            ) {
                Text(if (step < tourSlides.lastIndex) "Lanjut" else "Selesai")
            }
        }
    }
}

@Composable
private fun GestureCheck(label: String, done: Boolean) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Icon(
            painterResource(if (done) R.drawable.ic_check_circle else R.drawable.ic_help),
            contentDescription = null,
            tint = if (done) Color(0xFF34C759) else MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.size(18.dp)
        )
        Text(
            label,
            style = MaterialTheme.typography.bodySmall,
            color = if (done) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant,
            fontWeight = if (done) FontWeight.SemiBold else FontWeight.Normal
        )
    }
}
