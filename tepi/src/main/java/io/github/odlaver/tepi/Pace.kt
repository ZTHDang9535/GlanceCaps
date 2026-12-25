package io.github.odlaver.tepi

import android.os.Handler

// How often a shown scene changes
enum class Pace { Still, Minute, Second, Frame }

// One timer for everything on screen
class Beat(private val main: Handler, private val wait: () -> Long, private val draw: () -> Unit) {
    private val run = Runnable { draw(); arm() }

    fun arm() {
        main.removeCallbacks(run)
        val ms = wait()
        if (ms >= 0) main.postDelayed(run, ms)
    }

    fun stop() = main.removeCallbacks(run)

    companion object {
        // Land just after the digit flips
        private const val PAST = 3L

        fun minute() = 60_000L - System.currentTimeMillis() % 60_000L + PAST
        fun up(ms: Long) = 1000L - Math.floorMod(ms, 1000L) + PAST
        fun down(ms: Long) = Math.floorMod(ms, 1000L) + PAST
    }
}
