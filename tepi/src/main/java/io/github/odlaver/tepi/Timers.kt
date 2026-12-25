package io.github.odlaver.tepi

import android.os.Handler
import android.os.Looper

// Focus, break, countdown, stopwatch; port of src/Timers.cs
class Timers(private val prefs: Prefs, private val ended: (Kind) -> Unit, private val changed: () -> Unit, private val alarm: (Long) -> Unit = {}) {
    enum class Kind { Focus, Break, Countdown, Stopwatch }

    private val main = Handler(Looper.getMainLooper())
    var kind: Kind? = null
        private set
    private var startAt = 0L
    private var endAt = 0L
    var paused = false
        private set
    private var pausedValue = 0L
    var totalMs = 0L
        private set
    val laps = ArrayList<Long>()

    // Keeps counting past the laps kept
    var lapCount = 0
        private set
    // Ran out while the service was down
    private var late: Kind? = null

    private val ring = Runnable { finish() }

    init {
        restore()
    }

    val active get() = kind != null

    fun focus(minutes: Int) = start(Kind.Focus, minutes * 60_000L)
    fun countdown(minutes: Int) = start(Kind.Countdown, minutes * 60_000L)
    fun countdownMs(ms: Long) = start(Kind.Countdown, ms)

    fun stopwatch() {
        stop(notify = false)
        kind = Kind.Stopwatch
        startAt = now()
        paused = false
        save()
        changed()
    }

    private fun start(k: Kind, ms: Long) {
        stop(notify = false)
        kind = k
        totalMs = ms
        startAt = now()
        endAt = startAt + ms
        paused = false
        arm()
        save()
        changed()
    }

    // Left for countdowns, elapsed for stopwatch
    fun shownMs(): Long {
        val k = kind ?: return 0
        return if (k == Kind.Stopwatch) elapsed() else remaining()
    }

    fun remaining() = if (paused) pausedValue else (endAt - now()).coerceAtLeast(0)
    fun elapsed() = if (paused) pausedValue else now() - startAt

    fun fraction(): Float {
        val k = kind ?: return 0f
        if (k == Kind.Stopwatch) return (elapsed() % 60_000L) / 60_000f
        return if (totalMs <= 0) 0f else 1f - remaining().toFloat() / totalMs
    }

    fun togglePause() {
        val k = kind ?: return
        if (!paused) {
            pausedValue = if (k == Kind.Stopwatch) elapsed() else remaining()
            paused = true
            main.removeCallbacks(ring)
            alarm(0)
        } else {
            if (k == Kind.Stopwatch) startAt = now() - pausedValue
            else { endAt = now() + pausedValue; arm() }
            paused = false
        }
        save()
        changed()
    }

    fun plusMinute() {
        val k = kind ?: return
        if (k == Kind.Stopwatch) return
        if (paused) pausedValue += 60_000L else { endAt += 60_000L; arm() }
        totalMs += 60_000L
        save()
        changed()
    }

    fun lap() {
        if (kind != Kind.Stopwatch) return
        laps.add(0, elapsed())
        lapCount++
        while (laps.size > 20) laps.removeAt(laps.size - 1)
        changed()
    }

    fun stop(notify: Boolean = true) {
        main.removeCallbacks(ring)
        alarm(0)
        kind = null
        paused = false
        laps.clear()
        lapCount = 0
        save()
        if (notify) changed()
    }

    private fun arm() {
        main.removeCallbacks(ring)
        main.postDelayed(ring, (endAt - now()).coerceAtLeast(0))
        alarm(endAt)
    }

    // Alarm woke the phone: maybe ring
    fun due() {
        val k = kind ?: return
        if (k == Kind.Stopwatch || paused || endAt > now()) return
        main.removeCallbacks(ring)
        finish()
    }

    // Focus rolls into break
    private fun finish() {
        val k = kind ?: return
        if (k == Kind.Focus) start(Kind.Break, rest(prefs) * 60_000L)
        else {
            kind = null
            alarm(0)
            save()
            changed()
        }
        ended(k)
    }

    // Once the listener is up, not before
    fun report() {
        val k = late ?: return
        late = null
        ended(k)
    }

    // The alarm outlives the service
    fun quit() = main.removeCallbacks(ring)

    private fun now() = System.currentTimeMillis()

    private fun save() = store(prefs, kind, startAt, endAt, totalMs, paused, pausedValue)

    // Survives a service restart
    private fun restore() {
        late = lapse(prefs)?.first
        val name = prefs.str("timer.kind", "")
        kind = Kind.values().firstOrNull { it.name == name } ?: return
        startAt = prefs.sp.getLong("timer.start", 0)
        endAt = prefs.sp.getLong("timer.end", 0)
        totalMs = prefs.sp.getLong("timer.total", 0)
        paused = prefs.bool("timer.paused", false)
        pausedValue = prefs.sp.getLong("timer.value", 0)
        if (kind != Kind.Stopwatch && !paused) arm()
    }

    companion object {
        fun rest(p: Prefs) = p.int("focus.break", 5).coerceIn(1, 30)

        private fun store(p: Prefs, k: Kind?, start: Long = 0, end: Long = 0, total: Long = 0, paused: Boolean = false, value: Long = 0) {
            p.sp.edit()
                .putString("timer.kind", k?.name ?: "")
                .putLong("timer.start", start)
                .putLong("timer.end", end)
                .putLong("timer.total", total)
                .putBoolean("timer.paused", paused)
                .putLong("timer.value", value)
                .apply()
        }

        // What ran out unseen, plus next alarm
        fun lapse(p: Prefs): Pair<Kind, Long>? {
            val name = p.str("timer.kind", "")
            val k = Kind.values().firstOrNull { it.name == name } ?: return null
            val end = p.sp.getLong("timer.end", 0)
            val now = System.currentTimeMillis()
            if (k == Kind.Stopwatch || p.bool("timer.paused", false) || end > now) return null
            // Break counts from the real focus end
            val brk = if (k == Kind.Focus) rest(p) * 60_000L else 0L
            if (end + brk > now) {
                store(p, Kind.Break, end, end + brk, brk)
                return k to end + brk
            }
            store(p, null)
            return (if (k == Kind.Focus) Kind.Break else k) to 0L
        }
    }
}
