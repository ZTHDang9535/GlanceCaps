package com.robit.id.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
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
    onOpen: (Int) -> Unit,
) {
    val ctx = LocalContext.current
    val view = LocalView.current

    var timerOn by remember { mutableStateOf(prefs.timerEnabled) }
    var mapsOn by remember { mutableStateOf(prefs.mapsNavEnabled) }
    var prayerOn by remember { mutableStateOf(prefs.prayerEnabled) }
    val timerState by TimerController.state.collectAsState()
    val nextPrayer = remember(prefs.prayerCity, prayerOn) { PrayerTimes.nextPrayer(prefs) }

    GroupLabel("Daily Island")
    Group {
        // 1. Timer / Stopwatch / Pomodoro (ID 14)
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
                else -> "Ketuk untuk preset, Stopwatch & Pomodoro"
            },
            onClick = { Haptics.tick(view); onOpen(14) }
        ) {
            HSwitch(timerOn) {
                timerOn = it
                prefs.timerEnabled = it
                if (!it) TimerController.close(ctx)
                onChanged()
            }
        }

        RowDivider()

        // 2. Google Maps Navigation (ID 15)
        RowItem(
            icon = R.drawable.ic_navigation,
            title = "Navigasi Google Maps",
            subtitle = when {
                !mapsOn -> "Off"
                !CallAccess.granted(ctx) -> "Needs notification access"
                else -> "Otomatis tampil saat navigasi aktif"
            },
            onClick = { Haptics.tick(view); onOpen(15) }
        ) {
            HSwitch(mapsOn) {
                mapsOn = it
                prefs.mapsNavEnabled = it
                onChanged()
            }
        }

        RowDivider()

        // 3. Offline Prayer Times (ID 16)
        RowItem(
            icon = R.drawable.ic_mosque,
            title = "Jadwal Sholat (Offline)",
            subtitle = if (!prayerOn) {
                "Off"
            } else {
                val np = nextPrayer
                if (np != null) "${prefs.prayerCity} • Berikutnya: ${np.name} ${np.timeText}" else prefs.prayerCity
            },
            onClick = { Haptics.tick(view); onOpen(16) }
        ) {
            HSwitch(prayerOn) {
                prayerOn = it
                prefs.prayerEnabled = it
                onChanged()
            }
        }
    }
}
