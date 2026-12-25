package io.github.odlaver.tepi

import android.content.Context
import android.content.SharedPreferences

class Prefs(context: Context) {
    val sp: SharedPreferences = context.getSharedPreferences("tepi", Context.MODE_PRIVATE)

    // Hand-edited imports may hold other types
    private inline fun <T> read(def: T, get: () -> T): T = try { get() } catch (_: ClassCastException) { def }

    fun bool(key: String, def: Boolean) = read(def) { sp.getBoolean(key, def) }
    fun set(key: String, v: Boolean) = sp.edit().putBoolean(key, v).apply()
    fun int(key: String, def: Int) = read(def) { sp.getInt(key, def) }
    fun set(key: String, v: Int) = sp.edit().putInt(key, v).apply()
    fun str(key: String, def: String) = read(def) { sp.getString(key, def) ?: def }
    fun set(key: String, v: String) = sp.edit().putString(key, v).apply()

    // Master switch: island and every feature
    var enabled: Boolean
        get() = bool("enabled", true)
        set(v) = set("enabled", v)

    var music: Boolean
        get() = bool("music", true)
        set(v) = set("music", v)

    var lyrics: Boolean
        get() = bool("lyrics", true)
        set(v) = set("lyrics", v)

    var lyricsOnline: Boolean
        get() = bool("lyrics.online", true)
        set(v) = set("lyrics.online", v)

    var notifs: Boolean
        get() = bool("notifs", true)
        set(v) = set("notifs", v)

    var notifContent: Boolean
        get() = bool("notifs.content", true)
        set(v) = set("notifs.content", v)

    // Tap the camera to open Home
    var cameraTap: Boolean
        get() = bool("camera.tap", true)
        set(v) = set("camera.tap", v)

    // Island shift in dp, down positive
    var offsetDp: Int
        get() = int("offset", 0)
        set(v) = set("offset", v)

    // Look: idle shape, motion, material
    var idleShape: String
        get() = str("look.idle", "pill")
        set(v) = set("look.idle", v)

    var idleEyes: Boolean
        get() = bool("look.eyes", false)
        set(v) = set("look.eyes", v)

    var motion: String
        get() = str("look.motion", "spring")
        set(v) = set("look.motion", v)

    var material: String
        get() = str("look.material", "solid")
        set(v) = set("look.material", v)

    // short, always, still
    var musicBars: String
        get() = str("music.bars", "short")
        set(v) = set("music.bars", v)

    // Percent, 60 to 100
    var opacity: Int
        get() = int("look.opacity", 100).coerceIn(60, 100)
        set(v) = set("look.opacity", v)

    var theme: String
        get() = str("look.theme", "dark")
        set(v) = set("look.theme", v)

    var accent: String
        get() = str("look.accent", "mono")
        set(v) = set("look.accent", v)

    // Free colours: accent and island body
    var accentColor: Int
        get() = int("look.accent.color", android.graphics.Color.rgb(100, 170, 255))
        set(v) = set("look.accent.color", v)

    var tint: String
        get() = str("look.tint", "auto")
        set(v) = set("look.tint", v)

    var tintColor: Int
        get() = int("look.tint.color", android.graphics.Color.rgb(28, 28, 30))
        set(v) = set("look.tint.color", v)

    var outline: Boolean
        get() = bool("look.outline", false)
        set(v) = set("look.outline", v)

    var radiusDp: Int
        get() = int("look.radius", 24)
        set(v) = set("look.radius", v)

    var widthDp: Int
        get() = int("look.width", 380)
        set(v) = set("look.width", v)

    // Tablets and open foldables
    var widthBigDp: Int
        get() = int("look.width.big", 640).coerceIn(BIG_MIN, BIG_MAX)
        set(v) = set("look.width.big", v)

    var panelStyle: String
        get() = str("look.panel", "attached")
        set(v) = set("look.panel", v)

    // Follow the camera, or screen centre
    var anchor: String
        get() = str("look.anchor", "camera")
        set(v) = set("look.anchor", v)

    // Calibration, half-dp steps
    var calX: Int
        get() = int("cal.x", 0)
        set(v) = set("cal.x", v)

    var calY: Int
        get() = if (sp.contains("cal.y")) int("cal.y", 0) else offsetDp * 2
        set(v) = set("cal.y", v)

    var calSize: Int
        get() = int("cal.size", 0)
        set(v) = set("cal.size", v)

    // Per screen; natural one keeps old values
    fun cal(key: String, at: String, natural: Boolean): Int {
        if (sp.contains(key + at)) return int(key + at, 0)
        if (!natural) return 0
        return if (key == "cal.y") calY else int(key, 0)
    }

    var closeSec: Int
        get() = int("look.close", 9)
        set(v) = set("look.close", v)

    var hideLandscape: Boolean
        get() = bool("hide.landscape", false)
        set(v) = set("hide.landscape", v)

    var hideFullscreen: Boolean
        get() = bool("hide.fullscreen", true)
        set(v) = set("hide.fullscreen", v)

    // Wall clock, so sleep counts too
    var hiddenUntil: Long
        get() = sp.getLong("hide.until", 0L)
        set(v) = sp.edit().putLong("hide.until", v).apply()

    // Clock set back: never hide longer
    fun hourLeft(): Long {
        val until = hiddenUntil
        if (until == 0L) return 0L
        val left = until - System.currentTimeMillis()
        if (left > HOUR) { hiddenUntil = System.currentTimeMillis() + HOUR; return HOUR }
        return left.coerceAtLeast(0L)
    }

    // Lyrics over the lock screen
    var lockLyrics: Boolean
        get() = bool("lock.lyrics", false)
        set(v) = set("lock.lyrics", v)

    var lockMode: String
        get() = str("lock.mode", "auto")
        set(v) = set("lock.mode", v)

    var lockSize: Int
        get() = int("lock.size", 1).coerceIn(0, 2)
        set(v) = set("lock.size", v)

    var lockAlign: String
        get() = str("lock.align", "left")
        set(v) = set("lock.align", v)

    var lockCover: Boolean
        get() = bool("lock.cover", true)
        set(v) = set("lock.cover", v)

    var lockAwake: String
        get() = str("lock.awake", "off")
        set(v) = set("lock.awake", v)

    var lockLive: Boolean
        get() = bool("lock.live", false)
        set(v) = set("lock.live", v)

    // Percent of free band, 100 is low
    fun lockY(landscape: Boolean) = int(if (landscape) "lock.y.l" else "lock.y", 100).coerceIn(0, 100)
    fun setLockY(landscape: Boolean, v: Int) = set(if (landscape) "lock.y.l" else "lock.y", v)

    // Low-power: auto, on, off
    var lowPower: String
        get() = str("power.low", Power.AUTO)
        set(v) = set("power.low", v)

    // No flourishes: chosen, low power, or system-wide
    val calm get() = motion == "min" || Power.low(this) || !android.animation.ValueAnimator.areAnimatorsEnabled()

    // Lyrics unless low-power trims them
    val lyricsActive get() = lyrics && !Power.low(this)

    companion object {
        const val HOUR = 3_600_000L
        const val BIG_MIN = 360
        const val BIG_MAX = 760
        const val OFFSET_MIN = -8
        const val OFFSET_MAX = 24
        const val CAL_X = 80
        const val CAL_Y_MIN = -16
        const val CAL_Y_MAX = 48
        const val CAL_SIZE_MIN = -12
        const val CAL_SIZE_MAX = 24
    }
}
