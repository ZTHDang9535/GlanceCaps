package com.robit.id.lyrics

/**
 * A single timestamped lyric line from LRC format.
 */
data class LrcLine(
    val timeMs: Long,
    val text: String,
)

/**
 * Parses standard LRC synced lyrics `[mm:ss.xx]` or `[mm:ss.xxx]` into sorted [LrcLine]s.
 */
object LrcParser {
    private val LINE_REGEX = Regex("""\[(\d{1,2}):(\d{2})(?:[.:](\d{1,3}))?]""")

    fun parse(lrc: String?): List<LrcLine> {
        if (lrc.isNullOrBlank()) return emptyList()
        val out = ArrayList<LrcLine>()
        for (raw in lrc.lineSequence()) {
            val matches = LINE_REGEX.findAll(raw).toList()
            if (matches.isEmpty()) continue
            val text = raw.replace(LINE_REGEX, "").trim()
            if (text.isEmpty()) continue
            for (m in matches) {
                val min = m.groupValues[1].toLongOrNull() ?: continue
                val sec = m.groupValues[2].toLongOrNull() ?: continue
                val fracRaw = m.groupValues[3]
                val ms = when (fracRaw.length) {
                    0 -> 0L
                    1 -> (fracRaw.toLongOrNull() ?: 0L) * 100L
                    2 -> (fracRaw.toLongOrNull() ?: 0L) * 10L
                    else -> fracRaw.take(3).toLongOrNull() ?: 0L
                }
                val timeMs = min * 60_000L + sec * 1_000L + ms
                out.add(LrcLine(timeMs, text))
            }
        }
        return out.sortedBy { it.timeMs }
    }

    /**
     * Returns the active lyric line at [posMs], or null if before the first line.
     */
    fun currentLineAt(lines: List<LrcLine>, posMs: Long): LrcLine? {
        if (lines.isEmpty()) return null
        var idx = -1
        var lo = 0
        var hi = lines.size - 1
        while (lo <= hi) {
            val mid = (lo + hi) ushr 1
            if (lines[mid].timeMs <= posMs) {
                idx = mid
                lo = mid + 1
            } else {
                hi = mid - 1
            }
        }
        return if (idx >= 0) lines[idx] else null
    }

    /**
     * Returns the next lyric line strictly after [posMs], or null if at/past the last line.
     */
    fun nextLineAfter(lines: List<LrcLine>, posMs: Long): LrcLine? {
        if (lines.isEmpty()) return null
        var lo = 0
        var hi = lines.size - 1
        var ans = -1
        while (lo <= hi) {
            val mid = (lo + hi) ushr 1
            if (lines[mid].timeMs > posMs) {
                ans = mid
                hi = mid - 1
            } else {
                lo = mid + 1
            }
        }
        return if (ans >= 0) lines[ans] else null
    }
}
