package com.robit.id.timer

import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.SystemClock
import com.robit.id.data.ModulePrefs
import com.robit.id.island.IslandIcons
import com.robit.id.island.IslandPoster
import com.robit.id.island.RobitNotifications
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.util.Locale

enum class TimerMode { TIMER, STOPWATCH, POMODORO }

enum class PomodoroPhase { FOCUS, BREAK }

data class TimerSnapshot(
    val active: Boolean = false,
    val running: Boolean = false,
    val mode: TimerMode = TimerMode.TIMER,
    val pomodoroPhase: PomodoroPhase = PomodoroPhase.FOCUS,
    val durationMs: Long = 5 * 60_000L,
    val remainingMs: Long = 5 * 60_000L,
    val elapsedMs: Long = 0L,
    val finished: Boolean = false,
)

/**
 * Timestamp-based Timer / Stopwatch / Pomodoro controller.
 * Uses SystemClock.elapsedRealtime() so it never drifts and avoids tight polling loops.
 */
object TimerController {
    private var mode = TimerMode.TIMER
    private var active = false
    private var running = false
    private var finished = false
    private var pomodoroPhase = PomodoroPhase.FOCUS
    private var durationMs = 5 * 60_000L
    private var targetElapsed = 0L
    private var pausedRemainingMs = 5 * 60_000L
    private var startElapsed = 0L
    private var pausedElapsedMs = 0L

    private val _state = MutableStateFlow(TimerSnapshot())
    val state: StateFlow<TimerSnapshot> = _state.asStateFlow()

    fun snapshot(): TimerSnapshot {
        val now = SystemClock.elapsedRealtime()
        return when (mode) {
            TimerMode.STOPWATCH -> {
                val e = if (running) (now - startElapsed).coerceAtLeast(0L) else pausedElapsedMs
                TimerSnapshot(active, running, mode, pomodoroPhase, 0L, 0L, e, false)
            }
            TimerMode.TIMER, TimerMode.POMODORO -> {
                val r = if (running) (targetElapsed - now).coerceAtLeast(0L) else pausedRemainingMs
                TimerSnapshot(active, running, mode, pomodoroPhase, durationMs, r, durationMs - r, finished)
            }
        }
    }

    private fun emit(ctx: Context?) {
        val snap = snapshot()
        _state.value = snap
        if (ctx != null) postOrCancel(ctx, snap)
    }

    fun startTimer(ctx: Context, minutes: Int) {
        val p = ModulePrefs(ctx)
        if (!p.timerEnabled) return
        val ms = minutes.coerceIn(1, 240) * 60_000L
        mode = TimerMode.TIMER
        durationMs = ms
        pausedRemainingMs = ms
        targetElapsed = SystemClock.elapsedRealtime() + ms
        active = true
        running = true
        finished = false
        emit(ctx)
    }

    fun startStopwatch(ctx: Context) {
        val p = ModulePrefs(ctx)
        if (!p.timerEnabled) return
        mode = TimerMode.STOPWATCH
        pausedElapsedMs = 0L
        startElapsed = SystemClock.elapsedRealtime()
        active = true
        running = true
        finished = false
        emit(ctx)
    }

    fun startPomodoro(ctx: Context, focusMin: Int? = null, breakMin: Int? = null) {
        val p = ModulePrefs(ctx)
        if (!p.timerEnabled) return
        val fMin = (focusMin ?: p.timerPomodoroFocusMin).coerceIn(5, 90)
        if (focusMin != null) p.timerPomodoroFocusMin = fMin
        if (breakMin != null) p.timerPomodoroBreakMin = breakMin.coerceIn(1, 30)
        mode = TimerMode.POMODORO
        pomodoroPhase = PomodoroPhase.FOCUS
        val ms = fMin * 60_000L
        durationMs = ms
        pausedRemainingMs = ms
        targetElapsed = SystemClock.elapsedRealtime() + ms
        active = true
        running = true
        finished = false
        emit(ctx)
    }

    fun togglePause(ctx: Context) {
        if (!active) return
        val now = SystemClock.elapsedRealtime()
        if (finished) {
            reset(ctx)
            return
        }
        if (running) {
            when (mode) {
                TimerMode.STOPWATCH -> pausedElapsedMs = (now - startElapsed).coerceAtLeast(0L)
                else -> pausedRemainingMs = (targetElapsed - now).coerceAtLeast(0L)
            }
            running = false
        } else {
            when (mode) {
                TimerMode.STOPWATCH -> startElapsed = now - pausedElapsedMs
                else -> targetElapsed = now + pausedRemainingMs
            }
            running = true
        }
        emit(ctx)
    }

    fun reset(ctx: Context) {
        if (!active) return
        val now = SystemClock.elapsedRealtime()
        finished = false
        when (mode) {
            TimerMode.STOPWATCH -> {
                pausedElapsedMs = 0L
                startElapsed = now
            }
            TimerMode.TIMER -> {
                pausedRemainingMs = durationMs
                targetElapsed = now + durationMs
            }
            TimerMode.POMODORO -> {
                val p = ModulePrefs(ctx)
                val ms = (if (pomodoroPhase == PomodoroPhase.FOCUS) p.timerPomodoroFocusMin else p.timerPomodoroBreakMin)
                    .coerceIn(1, 90) * 60_000L
                durationMs = ms
                pausedRemainingMs = ms
                targetElapsed = now + ms
            }
        }
        emit(ctx)
    }

    fun close(ctx: Context) {
        active = false
        running = false
        finished = false
        emit(ctx)
    }

    fun isActive(): Boolean = active

    fun isRunning(): Boolean = active && running

    /** Called periodically by RobitService (at most 1x/sec when screen on & running). */
    fun tick(ctx: Context) {
        if (!active) return
        val snap = snapshot()
        if (running && mode != TimerMode.STOPWATCH && snap.remainingMs <= 0L) {
            if (mode == TimerMode.POMODORO) {
                val p = ModulePrefs(ctx)
                pomodoroPhase = if (pomodoroPhase == PomodoroPhase.FOCUS) PomodoroPhase.BREAK else PomodoroPhase.FOCUS
                val nextMin = if (pomodoroPhase == PomodoroPhase.FOCUS) p.timerPomodoroFocusMin else p.timerPomodoroBreakMin
                val ms = nextMin.coerceIn(1, 90) * 60_000L
                durationMs = ms
                pausedRemainingMs = ms
                targetElapsed = SystemClock.elapsedRealtime() + ms
                finished = false
                running = true
            } else {
                running = false
                finished = true
                pausedRemainingMs = 0L
            }
        }
        emit(ctx)
    }

    fun formatMs(ms: Long): String {
        val totalSec = (ms.coerceAtLeast(0L) + 500L) / 1000L
        val h = totalSec / 3600L
        val m = (totalSec % 3600L) / 60L
        val s = totalSec % 60L
        return if (h > 0L) String.format(Locale.US, "%d:%02d:%02d", h, m, s)
        else String.format(Locale.US, "%02d:%02d", m, s)
    }

    private fun actionIntent(ctx: Context, action: String, reqCode: Int): PendingIntent =
        PendingIntent.getBroadcast(
            ctx,
            reqCode,
            Intent(ctx, TimerActionReceiver::class.java).setAction(action),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

    private fun postOrCancel(ctx: Context, snap: TimerSnapshot) {
        val nm = ctx.getSystemService(NotificationManager::class.java) ?: return
        val p = ModulePrefs(ctx)
        if (!snap.active || !p.timerEnabled || p.islandMode == "tepi") {
            try { nm.cancel(RobitNotifications.ID_TIMER) } catch (_: Throwable) { }
            return
        }
        val title = when (snap.mode) {
            TimerMode.STOPWATCH -> "Stopwatch"
            TimerMode.POMODORO -> if (snap.pomodoroPhase == PomodoroPhase.FOCUS) "Pomodoro • Fokus" else "Pomodoro • Istirahat"
            TimerMode.TIMER -> if (snap.finished) "Timer Selesai" else "Timer"
        }
        val timeText = when (snap.mode) {
            TimerMode.STOPWATCH -> formatMs(snap.elapsedMs)
            else -> if (snap.finished) "00:00" else formatMs(snap.remainingMs)
        }
        val progress = when {
            snap.mode == TimerMode.STOPWATCH || snap.durationMs <= 0L -> null
            snap.finished -> 100
            else -> (((snap.durationMs - snap.remainingMs) * 100L) / snap.durationMs).toInt().coerceIn(0, 100)
        }
        val accent = when {
            snap.finished -> "#22C55E"
            snap.mode == TimerMode.POMODORO && snap.pomodoroPhase == PomodoroPhase.BREAK -> "#06B6D4"
            snap.mode == TimerMode.POMODORO -> "#EF4444"
            else -> "#F59E0B"
        }
        val toggleLabel = if (snap.running) "Jeda" else "Lanjut"
        RobitNotifications.ensureChannels(ctx)
        val n = RobitNotifications.simpleIsland(
            ctx = ctx,
            title = title,
            subtitle = timeText,
            accentHex = accent,
            progress = progress,
            contentIntent = null,
            iconKind = IslandIcons.Kind.TIMER,
            smallIconRes = com.robit.id.R.drawable.ic_timer,
            actions = listOf(
                Triple(toggleLabel, com.robit.id.R.drawable.ic_timer, actionIntent(ctx, TimerActionReceiver.ACTION_TOGGLE, 901)),
                Triple("Reset", com.robit.id.R.drawable.ic_timer, actionIntent(ctx, TimerActionReceiver.ACTION_RESET, 902)),
                Triple("Tutup", com.robit.id.R.drawable.ic_close, actionIntent(ctx, TimerActionReceiver.ACTION_CLOSE, 903)),
            ),
            picKey = RobitNotifications.PIC_TIMER,
            business = "robit_timer"
        )
        IslandPoster.post(ctx, RobitNotifications.ID_TIMER, n)
    }
}
