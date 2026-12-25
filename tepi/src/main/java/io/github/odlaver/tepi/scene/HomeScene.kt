package io.github.odlaver.tepi.scene

import android.graphics.Canvas
import android.graphics.RectF
import io.github.odlaver.tepi.Beat
import io.github.odlaver.tepi.Icon
import io.github.odlaver.tepi.Pace
import io.github.odlaver.tepi.R
import io.github.odlaver.tepi.Words
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import kotlin.math.max
import kotlin.math.min

// One block on Home
interface HomeRow {
    fun visible(): Boolean

    // Hidden on the lock screen
    fun personal() = false

    // Under the clock in two columns
    val lead: Boolean get() = false

    // Drop order when too tall; 0 last
    val spare: Int get() = 0

    fun height(w: Float): Float
    fun draw(c: Canvas, r: RectF, a: Float)
    fun tap(x: Float, y: Float) = false
    fun pace() = Pace.Still
    fun due() = Beat.minute()
}

class Action(val label: String, val primary: Boolean = false, val icon: Icon? = null, val personal: Boolean = false, val run: () -> Unit)

// Opened on demand: camera tap, tile, shortcut
class HomeScene(host: Host, private val actions: () -> List<Action>) : Scene(host) {
    override val id = "home"
    val rows = ArrayList<HomeRow>()

    // Under the clock, and beside it
    private val under = ArrayList<HomeRow>()
    private val aside = ArrayList<HomeRow>()
    private val placed = ArrayList<HomeRow>()
    private val boxes = ArrayList<RectF>()
    private var acts: List<Action> = emptyList()
    private val hits = ArrayList<RectF>()
    private var two = false
    private var stacked = false
    private var planned = 0f

    private val tmp = RectF()
    private val date = SimpleDateFormat("EEEE, d MMMM", Locale.getDefault())
    private var minute = -1L
    private var timeText = ""
    private var dateText = ""
    private var greetText = ""

    override fun live() = false
    override fun drawCompact(c: Canvas, left: RectF, right: RectF, a: Float) {}

    override fun pace(panel: Boolean) = if (soonest() < Long.MAX_VALUE) Pace.Second else Pace.Minute
    override fun due(panel: Boolean) = min(soonest(), Beat.minute())

    private fun soonest(): Long {
        var ms = Long.MAX_VALUE
        for (i in under.indices) if (under[i].pace() == Pace.Second) ms = min(ms, under[i].due())
        for (i in aside.indices) if (aside[i].pace() == Pace.Second) ms = min(ms, aside[i].due())
        return ms
    }

    private fun shows(row: HomeRow) = row.visible() && !(host.locked && row.personal())

    override fun panelWidth(max: Float) =
        if (max - ui.pad * 2 >= ui.dp(TWO_DP) - 1f && rows.any { !it.lead && shows(it) }) max else super.panelWidth(max)

    override fun panelHeight(w: Float): Float {
        acts = actions()
        plan(w)
        planned = w
        return tall(w)
    }

    private fun plan(w: Float) {
        under.clear()
        aside.clear()
        two = w >= ui.dp(TWO_DP) - 1f && rows.any { !it.lead && shows(it) }
        for (row in rows) if (shows(row)) (if (two && !row.lead) aside else under).add(row)
        stacked = two && acts.size > 2 && host.room >= ui.dp(STACK_DP)
        // Dropped rows still have their tab
        while (tall(w) > host.room + 1f) if (!shed(if (two) aside else under)) break
    }

    private fun shed(list: ArrayList<HomeRow>): Boolean {
        var at = -1
        for (i in list.indices) if (!list[i].lead && (at < 0 || list[i].spare >= list[at].spare)) at = i
        if (at < 0) return false
        list.removeAt(at)
        return true
    }

    private fun column(w: Float) = if (two) (w - ui.s16) / 2 else w
    private fun head() = ui.dp(if (two) 66f else 52f)
    private fun stack(list: List<HomeRow>, w: Float): Float {
        var h = 0f
        for (row in list) h += row.height(w - ui.s24) + ui.s20 + ui.s8
        return h
    }

    private fun tall(w: Float): Float {
        val cw = column(w)
        val left = head() + stack(under, cw) + when { acts.isEmpty() -> 0f; stacked -> ui.s12 + ui.btnH * 2 + ui.s8; else -> ui.s12 + ui.btnH }
        return if (two) max(left, stack(aside, cw) - ui.s8) else left
    }

    private fun box(list: ArrayList<RectF>, i: Int): RectF {
        while (list.size <= i) list.add(RectF())
        return list[i]
    }

    private fun greeting() = host.ctx.getString(when (Calendar.getInstance().get(Calendar.HOUR_OF_DAY)) {
        in 4..10 -> R.string.greet_morning
        in 11..14 -> R.string.greet_day
        in 15..17 -> R.string.greet_afternoon
        else -> R.string.greet_night
    })

    override fun drawPanel(c: Canvas, r: RectF, a: Float) {
        if (kotlin.math.abs(planned - r.width()) > 1f) { plan(r.width()); planned = r.width() }
        val m = System.currentTimeMillis() / 60_000L
        if (m != minute) {
            minute = m
            val now = Date()
            timeText = Words.time(now.time, host.ctx); dateText = date.format(now); greetText = greeting()
        }
        val cw = column(r.width())
        ui.text(c, greetText, ui.body, r.left, r.top + ui.dp(12f), cw, a)
        ui.text(c, timeText, ui.big, r.left, r.top + ui.dp(44f), cw, a)
        if (two) ui.text(c, dateText, ui.body, r.left, r.top + ui.dp(62f), cw, a)
        else ui.textEnd(c, dateText, ui.body, r.right, r.top + ui.dp(44f), a)
        placed.clear()
        val y = list(c, under, r.left, r.top + head() + ui.s8, cw, a)
        if (two) list(c, aside, r.left + cw + ui.s16, r.top, cw, a)
        if (acts.isNotEmpty()) buttons(c, r.left, y + ui.s4, cw, a)
    }

    // Returns where the next block may start
    private fun list(c: Canvas, rows: List<HomeRow>, x: Float, top: Float, w: Float, a: Float): Float {
        var y = top
        for (row in rows) {
            val h = row.height(w - ui.s24) + ui.s20
            val box = box(boxes, placed.size)
            box.set(x, y, x + w, y + h)
            ui.fill(c, box, ui.radiusRow, ui.fill, a)
            tmp.set(box.left + ui.s12, box.top + ui.dp(10f), box.right - ui.s12, box.bottom - ui.dp(10f))
            row.draw(c, tmp, a)
            placed.add(row)
            y += h + ui.s8
        }
        return y
    }

    // First action leads: own line, or longest
    private fun buttons(c: Canvas, x: Float, top: Float, w: Float, a: Float) {
        val gap = ui.s8
        val n = if (stacked) acts.size - 1 else acts.size
        val even = (w - gap * (n - 1)) / n
        // Labels too long: the rest are icons
        val tight = !stacked && acts.any { ui.buttonWidth(it.label) > even } && acts.all { it.icon != null }
        val step = if (tight) ui.dp(48f) + gap else even + gap
        val lead = w - step * (n - 1)
        for (i in acts.indices) {
            val solo = stacked && i == 0
            val y = if (stacked && !solo) top + ui.btnH + gap else top
            val left = when { i == 0 -> x; stacked -> x + (i - 1) * step; else -> x + lead + gap + (i - 1) * step }
            val b = box(hits, i)
            b.set(left, y, left + if (solo) w else if (i == 0) lead else step - gap, y + ui.btnH)
            ui.button(c, b, if (tight && i > 0) "" else acts[i].label, a, acts[i].primary, acts[i].icon)
        }
    }

    override fun tap(x: Float, y: Float): Boolean {
        for (i in acts.indices) if (i < hits.size && ui.hit(hits[i], x, y)) { host.haptic(); acts[i].run(); return true }
        for (i in placed.indices) if (boxes[i].contains(x, y)) return placed[i].tap(x, y)
        return false
    }

    private companion object {
        const val TWO_DP = 520f
        const val STACK_DP = 236f
    }
}

// Quick actions from a long press
class MenuScene(host: Host, private val items: () -> List<Action>) : Scene(host) {
    override val id = "menu"
    private val boxes = ArrayList<RectF>()

    // Fresh when opened, then reused while drawing
    private var list: List<Action> = emptyList()

    override fun live() = false
    override fun drawCompact(c: Canvas, left: RectF, right: RectF, a: Float) {}

    override fun panelHeight(w: Float): Float {
        list = items()
        val rows = (list.size + 1) / 2
        return max(0, rows) * ui.tap + max(0, rows - 1) * ui.s8
    }

    override fun drawPanel(c: Canvas, r: RectF, a: Float) {
        val gap = ui.s8
        val bw = (r.width() - gap) / 2
        for (i in list.indices) {
            if (boxes.size <= i) boxes.add(RectF())
            val x = r.left + i % 2 * (bw + gap)
            val y = r.top + i / 2 * (ui.tap + gap)
            val full = i == list.size - 1 && list.size % 2 == 1
            boxes[i].set(x, y, if (full) r.right else x + bw, y + ui.tap)
            ui.button(c, boxes[i], list[i].label, a, list[i].primary, list[i].icon)
        }
    }

    override fun tap(x: Float, y: Float): Boolean {
        for (i in list.indices) if (i < boxes.size && boxes[i].contains(x, y)) { host.haptic(); host.collapse(); list[i].run(); return true }
        return false
    }
}
