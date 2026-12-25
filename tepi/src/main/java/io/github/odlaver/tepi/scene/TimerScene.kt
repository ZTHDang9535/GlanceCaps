package io.github.odlaver.tepi.scene

import android.graphics.Canvas
import android.graphics.RectF
import android.os.SystemClock
import io.github.odlaver.tepi.Beat
import io.github.odlaver.tepi.Icon
import io.github.odlaver.tepi.Pace
import io.github.odlaver.tepi.R
import io.github.odlaver.tepi.Stay
import io.github.odlaver.tepi.Timers
import kotlin.math.max
import kotlin.math.min

// Running timer, or a picker when idle
class TimerScene(host: Host, private val timers: Timers) : Scene(host) {
    override val id = "timer"
    override val priority = 50
    private val taps = Taps()

    private val picks by lazy {
        arrayOf(
            host.ctx.getString(R.string.t_focus_n, 25), host.ctx.getString(R.string.t_focus_n, 50), host.ctx.getString(R.string.t_stopwatch),
            host.ctx.getString(R.string.t_min_n, 5), host.ctx.getString(R.string.t_min_n, 10), host.ctx.getString(R.string.t_min_n, 15),
        )
    }

    // Built once per timer and per lap
    private var pausedKind: Timers.Kind? = null
    private var pausedText = ""
    private val lapText = Array(LAPS) { "" }
    private var lapsFor = -1

    override fun live() = timers.active
    override fun keepOpen() = true
    override fun tab() = true
    override fun pace(panel: Boolean) = if (timers.active && !timers.paused) Pace.Second else Pace.Still
    override fun due(panel: Boolean): Long {
        val ms = timers.shownMs()
        return if (timers.kind == Timers.Kind.Stopwatch) Beat.up(ms) else if (ms > 0) Beat.down(ms) else 1000L
    }

    fun label(): String = host.ctx.getString(when (timers.kind) {
        Timers.Kind.Focus -> R.string.t_focus
        Timers.Kind.Break -> R.string.t_break
        Timers.Kind.Countdown -> R.string.t_timer
        Timers.Kind.Stopwatch -> R.string.t_stopwatch
        null -> R.string.t_timer
    })

    private fun heading(): String {
        if (!timers.paused) return label()
        if (pausedKind != timers.kind) {
            pausedKind = timers.kind
            pausedText = label() + " · " + host.ctx.getString(R.string.t_paused)
        }
        return pausedText
    }

    override fun wing() = max(ui.wide("00:00", ui.compact), ui.wide(ui.clock(timers.shownMs()), ui.compact)) + ui.dp(30f)

    override fun drawCompact(c: Canvas, left: RectF, right: RectF, a: Float) {
        val s = min(left.height(), ui.dp(22f))
        ui.ring(c, left.left + s / 2, left.centerY(), s / 2 - ui.dp(1.5f), ui.dp(3f), timers.fraction(), a)
        val p = ui.compact
        val base = p.color
        if (timers.paused) p.color = ui.sub
        ui.textEnd(c, ui.clock(timers.shownMs()), p, right.right, ui.baseline(p, right.centerY()), a)
        p.color = base
    }

    override fun drawBubble(c: Canvas, r: RectF, a: Float) {
        ui.ring(c, r.centerX(), r.centerY(), r.width() * 0.28f, ui.dp(3f), timers.fraction(), a)
    }

    private fun dial() = ui.dp(18f) + ui.s8 + ui.dp(100f) + ui.s12 + ui.btnH

    // Newest laps, as many as fit
    private fun laps(): Int {
        if (timers.kind != Timers.Kind.Stopwatch) return 0
        return min(min(LAPS, timers.laps.size), max(0, ((host.room - dial() - ui.s8) / ui.dp(20f)).toInt()))
    }

    override fun panelHeight(w: Float): Float {
        if (!timers.active) return ui.dp(18f) + ui.s8 + ui.btnH * 2 + ui.s8
        val n = laps()
        return dial() + if (n > 0) ui.s8 + n * ui.dp(20f) else 0f
    }

    override fun drawPanel(c: Canvas, r: RectF, a: Float) {
        taps.clear()
        if (!timers.active) { picker(c, r, a); return }
        head(c, r, heading(), a)
        val cy = r.top + ui.dp(18f) + ui.s8 + ui.dp(50f)
        ui.ring(c, r.centerX(), cy, ui.dp(46f), ui.dp(5f), timers.fraction(), a)
        ui.centered(c, ui.clock(timers.shownMs()), ui.big, r.centerX(), cy, ui.dp(86f), a)
        val y = cy + ui.dp(50f) + ui.s12
        val counting = timers.kind == Timers.Kind.Stopwatch
        chip(c, r, y, 0, if (timers.paused) R.string.t_resume else R.string.t_pause, if (timers.paused) Icon.Play else Icon.Pause, a)
        chip(c, r, y, 1, if (counting) R.string.t_lap else R.string.t_plus, if (counting) Icon.Flag else Icon.Plus, a)
        chip(c, r, y, 2, R.string.t_stop, Icon.Stop, a)
        val n = laps()
        if (n == 0) return
        val all = timers.laps
        if (lapsFor != timers.lapCount) {
            lapsFor = timers.lapCount
            for (i in 0 until min(LAPS, all.size)) lapText[i] = host.ctx.getString(R.string.t_lap_n, lapsFor - i)
        }
        var ly = y + ui.btnH + ui.s8 + ui.dp(14f)
        for (i in 0 until n) {
            ui.text(c, lapText[i], ui.body, r.left, ly, r.width() / 2, a)
            ui.textEnd(c, ui.clock(all[i]), ui.bodyInk, r.right, ly, a)
            ly += ui.dp(20f)
        }
    }

    // First one filled
    private fun chip(c: Canvas, r: RectF, y: Float, i: Int, text: Int, icon: Icon, a: Float) =
        ui.button(c, taps.slot(ui, PAUSE + i, r, y, i, 3), host.ctx.getString(text), a, i == 0, icon)

    // Same header as the other tabs
    private fun head(c: Canvas, r: RectF, s: String, a: Float) {
        ui.icon(c, Icon.Timer, r.left + ui.dp(9f), r.top + ui.dp(9f), ui.dp(16f), ui.sub, a)
        ui.text(c, s, ui.label, r.left + ui.dp(26f), ui.baseline(ui.label, r.top + ui.dp(9f)), r.width() - ui.dp(26f), a)
    }

    private fun picker(c: Canvas, r: RectF, a: Float) {
        head(c, r, host.ctx.getString(R.string.t_timer), a)
        val y = r.top + ui.dp(18f) + ui.s8
        for (i in picks.indices) {
            val b = taps.slot(ui, i, r, y + i / 3 * (ui.btnH + ui.s8), i % 3, 3)
            ui.button(c, b, picks[i], a, i == 0, if (i == 0) Icon.Timer else null)
        }
    }

    override fun tap(x: Float, y: Float): Boolean {
        val id = taps.at(ui, x, y)
        if (id == Taps.NONE) return false
        host.haptic()
        when (id) {
            0 -> timers.focus(25)
            1 -> timers.focus(50)
            2 -> timers.stopwatch()
            3 -> timers.countdown(5)
            4 -> timers.countdown(10)
            5 -> timers.countdown(15)
            PAUSE -> timers.togglePause()
            PAUSE + 1 -> if (timers.kind == Timers.Kind.Stopwatch) timers.lap() else timers.plusMinute()
            else -> timers.stop()
        }
        host.refresh()
        return true
    }

    override fun describe() = if (timers.active) "${label()} ${ui.clock(timers.shownMs())}" else ""

    private companion object {
        const val LAPS = 3
        const val PAUSE = 10
    }
}

// A card that waits for its turn
open class Card {
    val since = SystemClock.elapsedRealtime()
    private var seen = false
    private var gone = 0L

    fun look(on: Boolean) {
        if (on) seen = true
        gone = if (on || !seen) 0L else SystemClock.elapsedRealtime()
    }

    // Unseen news, or seen a while ago
    fun stale(): Boolean {
        val now = SystemClock.elapsedRealtime()
        return if (seen) gone > 0 && now - gone > SEEN_MS else now - since > LATE_MS
    }

    private companion object {
        const val LATE_MS = 15 * 60_000L
        const val SEEN_MS = 60_000L
    }
}

// Generic card: prayer, nudges, timer end, class
class Alert(
    val key: String,
    val title: String,
    val body: String,
    val icon: Icon = Icon.Bell,
    val actions: List<Action> = emptyList(),
    val ms: Long = 6000,
    val onTap: (() -> Unit)? = null,
    // Lock screen title; null shows everything
    val short: String? = null,
) : Card()

class AlertScene(host: Host) : Scene(host) {
    override val id = "alert"
    override val priority = 85
    override val loud get() = active?.let { rings(it) } == true
    private val queue = ArrayList<Alert>()
    private var active: Alert? = null
    private var shown = false
    private val stay = Stay { active?.let { end(it) } }
    private val taps = Taps()
    private val tmp = RectF()

    fun show(al: Alert) {
        queue.removeAll { it.key == al.key }
        queue.add(al)
        // The card on screen stays
        if (queue.size > MAX) queue.filterNot { shown && it === active }.minByOrNull { it.since }?.let { queue.remove(it) }
        host.refresh()
    }

    private fun rings(al: Alert) = al.key == "timer" || al.key == "pray"

    private fun end(al: Alert) {
        queue.remove(al)
        host.refresh()
    }

    // Front card, timed from its turn
    private fun lead(): Alert? {
        while (queue.isNotEmpty() && queue[0].stale()) queue.removeAt(0)
        // Only ringing cards pass in fullscreen
        if (!shown && queue.size > 1 && !rings(queue[0])) {
            val at = queue.indexOfFirst { rings(it) }
            if (at > 0) queue.add(0, queue.removeAt(at))
        }
        val al = queue.firstOrNull()
        if (al !== active) {
            active = al
            if (al == null) stay.clear() else { if (shown) al.look(true); stay.set(al.ms) }
        }
        return al
    }

    override fun live() = lead() != null
    override fun card() = true
    override fun dismiss() { active?.let { end(it) } }
    override fun touched() { active?.let { stay.set(it.ms) } }

    override fun seen(on: Boolean) {
        shown = on
        active?.look(on)
        stay.seen(on)
        // A ringing card behind may still pass
        if (!on && !loud && queue.any { rings(it) }) host.refresh()
    }

    override fun drawCompact(c: Canvas, left: RectF, right: RectF, a: Float) {}

    // On screen now, with its full text
    fun up(al: Alert) = shown && active === al && brief(al) == null

    // What the lock screen may read
    private fun brief(al: Alert) = if (host.locked) al.short else null

    override fun panelHeight(w: Float): Float {
        val al = active ?: return 0f
        return ui.dp(36f) + if (al.actions.isEmpty() || brief(al) != null) 0f else ui.s12 + ui.btnH
    }

    override fun drawPanel(c: Canvas, r: RectF, a: Float) {
        taps.clear()
        val al = active ?: return
        val icon = ui.dp(36f)
        tmp.set(r.left, r.top, r.left + icon, r.top + icon)
        ui.fill(c, tmp, icon / 2, ui.fill, a)
        ui.icon(c, al.icon, tmp.centerX(), tmp.centerY(), ui.dp(18f), ui.ink, a)
        val tx = r.left + icon + ui.s12
        val brief = brief(al)
        if (brief != null || al.body.isEmpty()) {
            ui.text(c, brief ?: al.title, ui.title, tx, ui.baseline(ui.title, r.top + icon / 2), r.right - tx, a)
        } else {
            ui.text(c, al.title, ui.title, tx, r.top + ui.dp(15f), r.right - tx, a)
            ui.text(c, al.body, ui.body, tx, r.top + ui.dp(32f), r.right - tx, a)
        }
        if (brief != null) return
        for (i in al.actions.indices) {
            val act = al.actions[i]
            ui.button(c, taps.slot(ui, i, r, r.top + icon + ui.s12, i, al.actions.size), act.label, a, act.primary, act.icon)
        }
    }

    override fun tap(x: Float, y: Float): Boolean {
        val al = active ?: return false
        if (brief(al) != null) { host.unlock(); return true }
        val act = al.actions.getOrNull(taps.at(ui, x, y))
        if (act != null) { host.haptic(); act.run() } else al.onTap?.invoke() ?: return false
        end(al)
        return true
    }

    override fun describe(): String {
        val al = active ?: return ""
        return brief(al) ?: if (al.body.isEmpty()) al.title else "${al.title}. ${al.body}"
    }

    private companion object {
        const val MAX = 5
    }
}
