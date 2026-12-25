package io.github.odlaver.tepi

enum class Hide { None, Hour, Landscape, Fullscreen, LockOff, LockNeedsAccess, IdleOff }

// Everything that decides whether the island shows
class Look(
    // Wider than tall, rotation ignored
    val landscape: Boolean,
    // True only when a status bar exists
    val fullscreen: Boolean,
    val locked: Boolean,
    // Accessibility window
    val trusted: Boolean,
    val hourLeft: Boolean,
    val hideLandscape: Boolean,
    val hideFullscreen: Boolean,
    val lockOn: Boolean,
    // pill, ring, hide
    val idle: String,
    // Camera on the current top edge
    val lens: Boolean,
)

// No Android here: checked on the JVM
object Show {
    const val URGENT = 95

    fun quiet(s: Look): Hide = when {
        s.locked && !s.trusted -> Hide.LockNeedsAccess
        s.locked && !s.lockOn -> Hide.LockOff
        s.hourLeft -> Hide.Hour
        s.landscape && s.hideLandscape && !s.locked -> Hide.Landscape
        s.fullscreen && s.hideFullscreen && !s.locked -> Hide.Fullscreen
        else -> Hide.None
    }

    fun idle(s: Look): String = when {
        quiet(s) != Hide.None -> "hide"
        s.idle == "hide" -> "hide"
        s.lens -> s.idle
        else -> "pill"
    }

    fun reason(s: Look): Hide = quiet(s).let { if (it == Hide.None && s.idle == "hide") Hide.IdleOff else it }

    // Loud: timers and prayers the user set
    fun passes(why: Hide, priority: Int, loud: Boolean) = when (why) {
        Hide.None, Hide.IdleOff -> true
        Hide.LockNeedsAccess -> false
        Hide.Fullscreen -> loud || priority >= URGENT
        else -> priority >= URGENT
    }
}
