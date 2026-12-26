package com.robit.id.ui

import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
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

@Composable
fun DailyModulesSection(
    prefs: ModulePrefs,
    onChanged: () -> Unit,
) {
    val ctx = LocalContext.current
    val view = LocalView.current
    val cs = MaterialTheme.colorScheme

    var timerOn by remember { mutableStateOf(prefs.timerEnabled) }
    var mapsOn by remember { mutableStateOf(prefs.mapsNavEnabled) }
    var prayerOn by remember { mutableStateOf(prefs.prayerEnabled) }
    var prayerCity by remember { mutableStateOf(prefs.prayerCity) }
    var prayerRemind by remember { mutableIntStateOf(prefs.prayerRemindMin) }
    val timerState by TimerController.state.collectAsState()

    val schedule = remember(prayerCity, prayerOn) { PrayerTimes.todaySchedule(prefs) }
    val nextPrayer = remember(prayerCity, prayerOn) { PrayerTimes.nextPrayer(prefs) }

    GroupLabel("Daily Island")
    Group {
        // 1. Timer / Stopwatch / Pomodoro
        RowItem(
            icon = R.drawable.ic_timer,
            title = "Timer & Pomodoro",
            subtitle = when {
                !timerOn -> "Off"
                timerState.active -> {
                    val t = if (timerState.mode == TimerMode.STOPWATCH) {
                        TimerController.formatMs(timerState.elapsedMs)
                    } else {
                        TimerController.formatMs(timerState.remainingMs)
                    }
                    if (timerState.running) "Aktif • $t" else "Dijeda • $t"
                }
                else -> "Siap (Timer, Stopwatch, Pomodoro)"
            }
        ) {
            HSwitch(timerOn) {
                timerOn = it
                prefs.timerEnabled = it
                if (!it) TimerController.close(ctx)
                onChanged()
            }
        }
        if (timerOn) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 10.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                if (timerState.active) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        ChipBtn(if (timerState.running) "Jeda" else "Lanjut", active = true) {
                            Haptics.tick(view)
                            TimerController.togglePause(ctx)
                            onChanged()
                        }
                        ChipBtn("Reset", active = false) {
                            Haptics.tick(view)
                            TimerController.reset(ctx)
                        }
                        ChipBtn("Tutup", active = false) {
                            Haptics.tick(view)
                            TimerController.close(ctx)
                            onChanged()
                        }
                    }
                }
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    listOf(1, 5, 10, 15, 25, 30).forEach { m ->
                        ChipBtn("${m}m", active = false) {
                            Haptics.tick(view)
                            TimerController.startTimer(ctx, m)
                            onChanged()
                        }
                    }
                    ChipBtn("Stopwatch", active = false) {
                        Haptics.tick(view)
                        TimerController.startStopwatch(ctx)
                        onChanged()
                    }
                    ChipBtn("Pomodoro", active = false) {
                        Haptics.tick(view)
                        TimerController.startPomodoro(ctx)
                        onChanged()
                    }
                }
            }
        }

        RowDivider()

        // 2. Google Maps Navigation
        RowItem(
            icon = R.drawable.ic_navigation,
            title = "Navigasi Google Maps",
            subtitle = when {
                !mapsOn -> "Off"
                !CallAccess.granted(ctx) -> "Needs notification access"
                else -> "Otomatis tampil saat navigasi aktif"
            }
        ) {
            HSwitch(mapsOn) {
                mapsOn = it
                prefs.mapsNavEnabled = it
                onChanged()
            }
        }

        RowDivider()

        // 3. Offline Prayer Times (Kemenag RI)
        RowItem(
            icon = R.drawable.ic_mosque,
            title = "Jadwal Sholat (Offline)",
            subtitle = if (!prayerOn) {
                "Off"
            } else {
                val np = nextPrayer
                if (np != null) "$prayerCity • Berikutnya: ${np.name} ${np.timeText}" else prayerCity
            }
        ) {
            HSwitch(prayerOn) {
                prayerOn = it
                prefs.prayerEnabled = it
                onChanged()
            }
        }
        if (prayerOn) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 10.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                // Today's 5 prayer times compact row
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    schedule.prayers.forEach { entry ->
                        val isNext = entry.name == nextPrayer?.name
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            Text(
                                entry.name,
                                fontSize = 10.5.sp,
                                color = if (isNext) cs.primary else cs.onSurfaceVariant,
                                fontWeight = if (isNext) FontWeight.Bold else FontWeight.Normal
                            )
                            Text(
                                entry.timeText,
                                fontSize = 12.sp,
                                color = if (isNext) cs.primary else cs.onSurface,
                                fontWeight = if (isNext) FontWeight.Bold else FontWeight.Medium
                            )
                        }
                    }
                }

                // Reminder window before Adzan
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        "Tampilkan sebelum adzan",
                        fontSize = 12.sp,
                        color = cs.onSurfaceVariant
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        listOf(10, 15, 30).forEach { mins ->
                            ChipBtn("${mins}m", active = prayerRemind == mins) {
                                Haptics.tick(view)
                                prayerRemind = mins
                                prefs.prayerRemindMin = mins
                                onChanged()
                            }
                        }
                    }
                }

                // City presets + one-shot location button
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    PrayerTimes.CITIES.forEach { c ->
                        ChipBtn(c.name, active = prayerCity == c.name) {
                            Haptics.tick(view)
                            prayerCity = c.name
                            prefs.prayerCity = c.name
                            prefs.prayerLat = c.lat.toFloat()
                            prefs.prayerLon = c.lon.toFloat()
                            onChanged()
                        }
                    }
                    TextButton(onClick = {
                        Haptics.tick(view)
                        val ok = PrayerTimes.tryApplyLastKnownLocation(ctx, prefs)
                        if (ok) {
                            prayerCity = prefs.prayerCity
                            onChanged()
                            Toast.makeText(ctx, "Lokasi diperbarui", Toast.LENGTH_SHORT).show()
                        } else {
                            Toast.makeText(ctx, "Izin lokasi diperlukan", Toast.LENGTH_SHORT).show()
                        }
                    }) {
                        Text("Lokasi", fontSize = 12.sp)
                    }
                }
            }
        }
    }
}

@Composable
private fun ChipBtn(label: String, active: Boolean, onClick: () -> Unit) {
    val cs = MaterialTheme.colorScheme
    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(14.dp))
            .background(if (active) cs.primary else cs.surfaceContainerHighest)
            .clickable(onClick = onClick)
            .padding(horizontal = 11.dp, vertical = 6.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(
            label,
            fontSize = 12.sp,
            fontWeight = if (active) FontWeight.SemiBold else FontWeight.Medium,
            color = if (active) cs.onPrimary else cs.onSurface
        )
    }
}
