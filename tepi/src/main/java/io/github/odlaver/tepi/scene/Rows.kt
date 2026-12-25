package io.github.odlaver.tepi.scene

import android.graphics.Canvas
import android.graphics.RectF
import io.github.odlaver.tepi.Note
import io.github.odlaver.tepi.Notes
import io.github.odlaver.tepi.Pace
import io.github.odlaver.tepi.Prayer
import io.github.odlaver.tepi.R
import io.github.odlaver.tepi.Reminders
import io.github.odlaver.tepi.Shelf
import io.github.odlaver.tepi.ShelfItem
import io.github.odlaver.tepi.Timers
import io.github.odlaver.tepi.Ui
import io.github.odlaver.tepi.Words

// Even space above and below
internal const val PAIR = 34f

// Two-line row: label above, value below
private fun pair(ui: Ui, c: Canvas, r: RectF, label: String, value: String, a: Float, end: String? = null) {
    val w = r.width() - (if (end != null) ui.dp(90f) else 0f)
    ui.text(c, label, ui.body, r.left, r.top + ui.dp(12f), w, a)
    ui.text(c, value, ui.label, r.left, r.top + ui.dp(30f), w, a)
    if (end != null) ui.textEnd(c, end, ui.body, r.right, r.top + ui.dp(30f), a)
}

class PrayerRow(private val host: Host, private val rem: Reminders) : HomeRow {
    private var minute = -1L
    private var city = ""
    private var label = ""
    private var value = ""
    private var left = ""

    override fun visible() = rem.prayOn
    override fun height(w: Float) = host.ui.dp(PAIR)
    override fun draw(c: Canvas, r: RectF, a: Float) {
        val at = rem.city() ?: return
        val now = System.currentTimeMillis() / 60_000L
        // Sun times cost trigonometry: once a minute
        if (now != minute || at.name != city) {
            minute = now
            city = at.name
            val (i, t) = Prayer.next(at)
            val mins = ((t - System.currentTimeMillis() + 59_999L) / 60_000L).coerceAtLeast(1)
            label = host.ctx.getString(R.string.next_prayer, city)
            value = "${Prayer.names[i]} ${Words.time(t, host.ctx)}"
            left = if (mins >= 60) host.ctx.getString(R.string.in_hm, mins / 60, mins % 60) else host.ctx.getString(R.string.in_m, mins)
        }
        pair(host.ui, c, r, label, value, a, left)
    }
}

class TimerRow(private val host: Host, private val timers: Timers, private val scene: TimerScene) : HomeRow {
    override fun visible() = timers.active
    override fun height(w: Float) = host.ui.dp(PAIR)
    override fun pace() = if (timers.active && !timers.paused) Pace.Second else Pace.Still
    override fun due() = scene.due(true)
    override fun draw(c: Canvas, r: RectF, a: Float) = pair(host.ui, c, r, scene.label(), host.ui.clock(timers.shownMs()), a)
    override fun tap(x: Float, y: Float): Boolean { host.expand(scene); return true }
}

class NoteRow(private val host: Host, private val notes: Notes, private val openAll: () -> Unit) : HomeRow {
    private var from: Note? = null
    private var flat = ""

    override val spare get() = 2
    override fun personal() = true
    override fun visible() = notes.all().isNotEmpty()
    override fun height(w: Float) = host.ui.dp(PAIR)
    override fun draw(c: Canvas, r: RectF, a: Float) {
        val n = notes.all().firstOrNull() ?: return
        if (n !== from) { from = n; flat = n.text.replace('\n', ' ') }
        pair(host.ui, c, r, host.ctx.getString(if (n.pinned) R.string.note_pinned else R.string.note_latest), flat, a)
    }
    override fun tap(x: Float, y: Float): Boolean { openAll(); host.collapse(); return true }
}

// Up to three shelf items as chips
class ShelfRow(private val host: Host, private val shelf: Shelf, private val picked: (ShelfItem) -> Unit) : HomeRow {
    private var from: List<ShelfItem>? = null
    private var items: List<ShelfItem> = emptyList()
    private var names: List<String> = emptyList()
    private val boxes = Array(MAX) { RectF() }

    // Bare records open nothing
    private fun load() {
        val all = shelf.all()
        if (all === from) return
        from = all
        items = all.filter { it.isText || it.opens }.take(MAX)
        names = items.map { it.text?.take(80)?.replace('\n', ' ') ?: it.name ?: "file" }
    }

    override val spare get() = 3
    override fun personal() = true
    override fun visible(): Boolean { load(); return items.isNotEmpty() }
    override fun height(w: Float) = host.ui.dp(12f) + host.ui.s8 + host.ui.btnH
    override fun draw(c: Canvas, r: RectF, a: Float) {
        val ui = host.ui
        load()
        ui.text(c, host.ctx.getString(R.string.shelf), ui.body, r.left, r.top + ui.dp(12f), r.width(), a)
        if (names.isEmpty()) return
        val bw = (r.width() - ui.s8 * (names.size - 1)) / names.size
        val y = r.top + ui.dp(12f) + ui.s8
        for (i in names.indices) {
            val b = boxes[i]
            val x = r.left + i * (bw + ui.s8)
            b.set(x, y, x + bw, y + ui.btnH)
            ui.fill(c, b, ui.radiusButton, ui.fillStrong, a)
            ui.centered(c, names[i], ui.bodyInk, b.centerX(), b.centerY(), b.width() - ui.s16, a)
        }
    }
    override fun tap(x: Float, y: Float): Boolean {
        for (i in names.indices) if (host.ui.hit(boxes[i], x, y)) { host.haptic(); picked(items[i]); return true }
        return false
    }

    private companion object {
        const val MAX = 3
    }
}
