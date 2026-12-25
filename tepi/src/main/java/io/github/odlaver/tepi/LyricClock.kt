package io.github.odlaver.tepi

import kotlin.math.ceil
import kotlin.math.max
import kotlin.math.min

// Wakes per lyric line, not per frame
class LyricClock(
    private val pos: () -> Long,
    private val speed: () -> Float,
    private val post: (Runnable, Long) -> Unit,
    private val cancel: (Runnable) -> Unit,
) {
    private var lines: List<LyricLine> = emptyList()
    private var running = false
    private var last = -1L
    private val next = Runnable { arm() }

    var index = -1
        private set

    // Gap thirds, or 1 to dim
    var stage = 0
        private set

    // Second value: the listener skipped there
    var onLine: (Int, Boolean) -> Unit = { _, _ -> }
    var onStage: (Int) -> Unit = {}

    fun set(song: SongLyrics?) {
        lines = song?.lines.orEmpty()
        index = -1
        stage = 0
        last = -1
        arm()
    }

    // Called again on every player update
    fun playing(on: Boolean) {
        running = on
        last = -1
        arm()
    }

    private fun arm() {
        cancel(next)
        if (lines.isEmpty()) return
        val now = pos()
        val i = SongLyrics.at(lines, now + LEAD)
        if (i != index) {
            val jump = skipped(index, i)
            index = i
            stage = 0
            onLine(i, jump)
        }
        val to = lines.getOrNull(index + 1)
        var edge = to?.atMs ?: Long.MAX_VALUE
        val cur = lines.getOrNull(index)
        if (cur != null) {
            val span = (to?.atMs ?: Long.MAX_VALUE) - cur.atMs
            val into = now + LEAD - cur.atMs
            var s = 0
            if (cur.text.isEmpty()) {
                if (to != null && span >= DOTS_MS) {
                    s = (into * 3 / span).toInt().coerceIn(0, 2)
                    if (s < 2) edge = min(edge, cur.atMs + span * (s + 1) / 3 + 1)
                }
            } else if (span >= HOLD_MS) {
                if (into >= DIM_MS) s = 1 else edge = min(edge, cur.atMs + DIM_MS)
            }
            if (s != stage) { stage = s; onStage(s) }
        }
        val rate = speed()
        if (!running || rate <= 0f || edge == Long.MAX_VALUE) return
        var wait = max(MIN_MS, ceil((edge - LEAD - now) / rate.toDouble()).toLong())
        // Player stuck at the end: stop hurrying
        if (now == last) wait = max(wait, STUCK_MS)
        last = now
        post(next, wait)
    }

    // Same timestamps are not a skip
    private fun skipped(from: Int, to: Int): Boolean {
        if (to < from) return true
        return to > from + 1 && lines[to].atMs - lines[from + 1].atMs > SAME_MS
    }

    companion object {
        // Moves early, lands on the first word
        const val LEAD = 220L
        private const val MIN_MS = 16L
        private const val STUCK_MS = 1000L
        private const val SAME_MS = 400L
        private const val DOTS_MS = 1500L
        private const val HOLD_MS = 12_000L
        private const val DIM_MS = 8000L
    }
}
