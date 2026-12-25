package io.github.odlaver.tepi.scene

import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.graphics.Canvas
import android.graphics.RectF
import io.github.odlaver.tepi.Beat
import io.github.odlaver.tepi.Icon
import io.github.odlaver.tepi.Pace
import io.github.odlaver.tepi.R
import io.github.odlaver.tepi.Tab
import io.github.odlaver.tepi.Ui
import kotlin.math.min

// What scenes may ask of the island
interface Host {
    val ui: Ui
    val ctx: Context

    // Phone is on the lock screen
    val locked: Boolean

    // Tallest panel content that fits
    val room: Float
    fun refresh()
    fun expand(scene: Scene)
    fun collapse()
    fun open(i: Intent)
    fun send(p: PendingIntent)
    fun haptic()

    // Slider crossed a step
    fun tick() = Unit
    fun input(hint: String, initial: String = "", done: (String) -> Unit)

    // Re-read colours, e.g. cover accent
    fun restyle() = Unit

    // Ask Android for the unlock screen
    fun unlock() = Unit
}

// One activity the island can show
abstract class Scene(protected val host: Host) {
    protected val ui get() = host.ui

    abstract val id: String
    open val priority = 0

    // User-set: rings through fullscreen apps
    open val loud get() = false

    // On the tab bar
    open val tabIcon: Icon get() = Tab.of(id)?.icon ?: Icon.Bell
    open val tabName: Int get() = Tab.of(id)?.short ?: R.string.tab_now

    // Shown without being opened
    abstract fun live(): Boolean

    // Auto-opened card instead of compact
    open fun card() = false

    // Panel stays open while not live
    open fun keepOpen() = false

    // A swipe page while open
    open fun tab() = live() && !card()

    // Only a pill or dot, no panel
    open val flat get() = false

    // Wide enough for the system's charging pill
    open val broad get() = false

    // Personal content: hidden on the lock screen
    open val personal = false

    // Compact: zones beside the camera
    open fun wing() = 0f
    abstract fun drawCompact(c: Canvas, left: RectF, right: RectF, a: Float)

    // Optional row below the status bar
    open fun rowWidth() = 0f
    open fun drawRow(c: Canvas, r: RectF, a: Float) {}

    // Picture that travels into the panel
    var flying = false
    open fun hero(panel: Boolean, zone: RectF, out: RectF) = false
    open fun drawHero(c: Canvas, at: RectF, a: Float) {}

    // Small circle when second in line
    open fun drawBubble(c: Canvas, r: RectF, a: Float) {}

    // Widest this panel wants to be
    open fun panelWidth(max: Float) = min(max, ui.dp(NARROW_DP))
    abstract fun panelHeight(w: Float): Float
    abstract fun drawPanel(c: Canvas, r: RectF, a: Float)

    // True when handled
    open fun tap(x: Float, y: Float) = false
    open fun tapCompact() = false

    // Takes sideways drags on a slider
    open fun grab(x: Float, y: Float) = false
    open fun drag(x: Float) {}
    open fun drop(keep: Boolean) {}

    // A finger landed on the island
    open fun touched() {}

    open fun dismiss() {}

    // Shown or taken off by the island
    open fun seen(on: Boolean) {}

    // Only a bubble beside the island
    var small = false
        set(v) { if (field != v) { field = v; sized() } }
    protected open fun sized() {}

    // How often it changes while shown
    open fun pace(panel: Boolean) = Pace.Still

    // Milliseconds until the shown second changes
    open fun due(panel: Boolean) = Beat.up(System.currentTimeMillis())

    // Rest between frames at Pace.Frame
    open val gapMs get() = 16L

    // Per-frame animation; true while moving
    open fun step(dt: Float) = false

    open fun describe() = ""

    companion object {
        // Two-line cards look empty beyond this
        const val NARROW_DP = 420f
    }
}
