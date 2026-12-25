package io.github.odlaver.tepi

import android.os.Handler
import android.os.Looper
import android.os.SystemClock

// Card age, counted while visible
class Stay(private val done: () -> Unit) {
    private val main = Handler(Looper.getMainLooper())
    private var left = 0L
    private var since = 0L
    private var seen = false
    private val fire = Runnable { left = 0; since = 0; done() }

    fun set(ms: Long) {
        clear()
        left = ms
        if (seen) go()
    }

    fun clear() {
        main.removeCallbacks(fire)
        left = 0
        since = 0
    }

    fun seen(on: Boolean) {
        if (on == seen) return
        seen = on
        if (on) { if (left > 0) go(); return }
        main.removeCallbacks(fire)
        // Coming back, it gets a readable moment
        if (since > 0) left = (left - (SystemClock.uptimeMillis() - since)).coerceAtLeast(1500L)
        since = 0
    }

    private fun go() {
        since = SystemClock.uptimeMillis()
        main.postDelayed(fire, left)
    }
}
