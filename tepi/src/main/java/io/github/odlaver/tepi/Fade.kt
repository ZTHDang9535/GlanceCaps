package io.github.odlaver.tepi

// Timed change that may turn around midway
class Fade(var value: Float) {
    private var from = value
    private var start = 0L
    private var span = 1L

    var target = value
        private set

    fun to(x: Float, ms: Long) {
        if (x == target) return
        from = value
        target = x
        span = ms
        start = 0L
    }

    fun snap(x: Float) {
        value = x
        target = x
    }

    // The clock starts at the first frame
    fun step(ns: Long): Boolean {
        if (value == target) return false
        if (start == 0L) start = ns
        val left = 1f - ((ns - start) / 1e6f / span).coerceIn(0f, 1f)
        value = if (left == 0f) target else from + (target - from) * (1f - left * left)
        return left > 0f
    }
}
