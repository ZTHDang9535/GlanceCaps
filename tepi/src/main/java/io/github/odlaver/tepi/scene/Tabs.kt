package io.github.odlaver.tepi.scene

import android.content.Intent
import android.graphics.Canvas
import android.graphics.RectF
import android.net.Uri
import android.text.StaticLayout
import io.github.odlaver.tepi.Agenda
import io.github.odlaver.tepi.AgentRun
import io.github.odlaver.tepi.Block
import io.github.odlaver.tepi.City
import io.github.odlaver.tepi.ClassSlot
import io.github.odlaver.tepi.Icon
import io.github.odlaver.tepi.Note
import io.github.odlaver.tepi.Notes
import io.github.odlaver.tepi.Pace
import io.github.odlaver.tepi.Pc
import io.github.odlaver.tepi.Prayer
import io.github.odlaver.tepi.R
import io.github.odlaver.tepi.Reminders
import io.github.odlaver.tepi.Task
import io.github.odlaver.tepi.Ui
import io.github.odlaver.tepi.Words
import java.util.Calendar
import kotlin.math.max
import kotlin.math.min

// Tap targets laid while drawing, boxes reused
class Taps {
    private class Spot {
        val box = RectF()
        var id = 0
    }
    private val spots = ArrayList<Spot>()
    private var n = 0

    fun clear() { n = 0 }

    fun add(id: Int, l: Float, t: Float, r: Float, b: Float): RectF {
        if (n == spots.size) spots.add(Spot())
        val s = spots[n++]
        s.id = id
        s.box.set(l, t, r, b)
        return s.box
    }

    // One of several equal buttons
    fun slot(ui: Ui, id: Int, r: RectF, y: Float, i: Int, of: Int): RectF {
        val w = (r.width() - ui.s8 * (of - 1)) / of
        val x = r.left + i * (w + ui.s8)
        return add(id, x, y, x + w, y + ui.btnH)
    }

    // Exact box first, widened ones second
    fun at(ui: Ui, x: Float, y: Float): Int {
        for (i in 0 until n) if (spots[i].box.contains(x, y)) return spots[i].id
        for (i in 0 until n) if (ui.hit(spots[i].box, x, y)) return spots[i].id
        return NONE
    }

    companion object {
        const val NONE = -1
    }
}

// Shared paint, so its alpha returns
fun StaticLayout.drawAt(c: Canvas, x: Float, y: Float, a: Float) {
    val p = paint
    val base = p.alpha
    p.alpha = (base * a).toInt()
    c.save()
    c.translate(x, y)
    draw(c)
    c.restore()
    p.alpha = base
}

private const val LONG = 120
private const val END = 100
private const val ACT = 200

// Always-present tabs: title, list, action row
abstract class TabScene(host: Host) : Scene(host) {
    protected class Line(val title: String, val detail: String = "", val end: String = "")

    protected val taps = Taps()
    protected val tmp = RectF()
    private val note = Block(2)
    protected val top get() = ui.dp(18f) + ui.s12
    protected val rowH get() = ui.tap

    override fun live() = false
    override fun keepOpen() = true
    override fun tab() = true
    override fun drawCompact(c: Canvas, left: RectF, right: RectF, a: Float) {}

    // Rows left after the header and buttons
    protected fun fits(n: Int, used: Float) = min(n, max(1, ((host.room - used) / rowH).toInt()))

    protected fun head(c: Canvas, r: RectF, icon: Icon, title: String, end: String, a: Float): Float {
        ui.icon(c, icon, r.left + ui.dp(9f), r.top + ui.dp(9f), ui.dp(16f), ui.sub, a)
        ui.text(c, title, ui.label, r.left + ui.dp(26f), ui.baseline(ui.label, r.top + ui.dp(9f)), r.width() - ui.dp(120f), a)
        if (end.isNotEmpty()) ui.textEnd(c, end, ui.body, r.right, ui.baseline(ui.body, r.top + ui.dp(9f)), a)
        return r.top + top
    }

    // Two-line row; optional trailing icon button
    protected fun item(c: Canvas, r: RectF, y: Float, l: Line, a: Float, row: Int = Taps.NONE, icon: Icon? = null, act: Int = Taps.NONE) {
        val right = if (icon != null) r.right - ui.dp(32f) - ui.s8 else r.right
        val endW = if (l.end.isNotEmpty()) ui.wide(l.end, ui.body) + ui.s8 else 0f
        ui.text(c, l.title, ui.label, r.left, y + ui.dp(16f), right - r.left - endW, a)
        if (l.detail.isNotEmpty()) ui.text(c, l.detail, ui.body, r.left, y + ui.dp(32f), right - r.left, a)
        if (l.end.isNotEmpty()) ui.textEnd(c, l.end, ui.body, right, y + ui.dp(16f), a)
        if (icon != null) {
            val b = taps.add(act, r.right - ui.dp(32f), y + ui.s4, r.right, y + ui.dp(36f))
            ui.fill(c, b, ui.s16, ui.fill, a)
            ui.icon(c, icon, b.centerX(), b.centerY(), ui.dp(16f), ui.ink, a)
        }
        if (row != Taps.NONE) taps.add(row, r.left, y, right, y + rowH)
    }

    protected fun empty(c: Canvas, r: RectF, y: Float, text: Int, a: Float) =
        note.of(host.ctx.getString(text), ui.body, r.width().toInt()).drawAt(c, r.left, y + ui.s4, a)

    protected fun chip(c: Canvas, r: RectF, y: Float, id: Int, text: Int, icon: Icon, primary: Boolean, a: Float, i: Int = 0, of: Int = 1) =
        ui.button(c, taps.slot(ui, id, r, y, i, of), host.ctx.getString(text), a, primary, icon)

    protected open fun hit(id: Int) {}

    override fun tap(x: Float, y: Float): Boolean {
        val id = taps.at(ui, x, y)
        if (id == Taps.NONE) return false
        host.haptic()
        hit(id)
        host.refresh()
        return true
    }
}

// Today's classes, then tasks
class AgendaTab(host: Host, private val agenda: Agenda, private val connect: () -> Unit) : TabScene(host) {
    override val id = "agenda"
    override val personal = true
    override val priority = 30

    private var slots: List<ClassSlot> = emptyList()
    private var tasks: List<Task> = emptyList()
    private var minute = -1L
    private var linked = false
    private var count = ""

    // First the classes, then the tasks
    private val lines = ArrayList<Line>()
    private var classes = 0

    override fun pace(panel: Boolean) = if (panel) Pace.Minute else Pace.Still
    override fun seen(on: Boolean) { if (!on) minute = -1L }

    // Rebuilt when list or minute changes
    private fun load() {
        val m = System.currentTimeMillis() / 60_000L
        if (agenda.slots === slots && agenda.tasks === tasks && m == minute) return
        slots = agenda.slots
        tasks = agenda.tasks
        minute = m
        linked = slots.isNotEmpty() || tasks.isNotEmpty() || agenda.any
        count = if (tasks.isEmpty()) "" else host.ctx.getString(R.string.tasks_n, tasks.size)
        lines.clear()
        for (s in slots) if (lines.size < 3 && today(s.start)) lines.add(line(s))
        classes = lines.size
        for (t in tasks.take(4)) lines.add(Line(t.title, t.course, whenText(host, t.deadline, t.dateOnly)))
    }

    private fun today(at: Long): Boolean {
        val now = Calendar.getInstance()
        val c = Calendar.getInstance().apply { timeInMillis = at }
        return c.get(Calendar.DAY_OF_YEAR) == now.get(Calendar.DAY_OF_YEAR) && c.get(Calendar.YEAR) == now.get(Calendar.YEAR)
    }

    private fun line(s: ClassSlot): Line {
        val room = if (s.room.isNotEmpty()) s.room else if (s.online) "Online" else ""
        val tag = if (s.cancelled) host.ctx.getString(R.string.cancelled) else if (s.exam) host.ctx.getString(R.string.exam) else ""
        val detail = listOf(Words.time(s.start, host.ctx) + "–" + Words.time(s.end, host.ctx), room, tag).filter { it.isNotEmpty() }.joinToString(" · ")
        return Line(s.title, detail, whenText(host, s.start))
    }

    override fun panelHeight(w: Float): Float {
        load()
        if (!linked) return top + ui.dp(36f) + ui.s12 + ui.btnH
        return top + max(1, fits(lines.size, top)) * rowH
    }

    override fun drawPanel(c: Canvas, r: RectF, a: Float) {
        load()
        taps.clear()
        var y = head(c, r, Icon.Calendar, host.ctx.getString(R.string.tab_agenda), count, a)
        if (!linked) {
            empty(c, r, y, R.string.agenda_empty, a)
            chip(c, r, y + ui.dp(36f) + ui.s12, END, R.string.connect_now, Icon.Link, true, a)
            return
        }
        if (lines.isEmpty()) { empty(c, r, y, R.string.agenda_clear, a); return }
        for (i in 0 until fits(lines.size, top)) {
            val t = tasks.getOrNull(i - classes)
            item(c, r, y, lines[i], a, if (t?.url != null) i else Taps.NONE, if (t == null || t.readOnly) null else Icon.Check, ACT + i)
            y += rowH
        }
    }

    override fun hit(id: Int) {
        if (id == END) { connect(); host.collapse(); return }
        val t = tasks.getOrNull(id % ACT - classes) ?: return
        if (id >= ACT) { agenda.done(t) { host.refresh() }; return }
        val url = t.url ?: return
        host.open(Intent(Intent.ACTION_VIEW, Uri.parse(url)))
        host.collapse()
    }
}

// Prayer times today and water count
class PrayerTab(host: Host, private val rem: Reminders, private val setup: () -> Unit) : TabScene(host) {
    override val id = "prayer"
    override val priority = 25

    private var city: City? = null
    private var times: LongArray? = null
    private val clocks = Array(6) { "" }
    private var minute = -1L
    private var water = Line("")

    override fun pace(panel: Boolean) = if (panel) Pace.Minute else Pace.Still
    override fun seen(on: Boolean) { minute = -1L }

    override fun panelHeight(w: Float): Float {
        city = if (rem.prayOn) rem.city() else null
        return top + (if (city != null) ui.dp(52f) else ui.dp(36f) + ui.s12 + ui.btnH) + ui.s16 + rowH
    }

    private fun load() {
        val t = city?.let { Prayer.today(it) }
        if (t !== times) {
            times = t
            if (t != null) for (i in t.indices) clocks[i] = Words.time(t[i], host.ctx)
        }
        val m = System.currentTimeMillis() / 60_000L
        if (m == minute) return
        minute = m
        water = Line(host.ctx.getString(R.string.n_drink), host.ctx.getString(R.string.n_drink_count, rem.drinkCount(), rem.drinkGoal()))
    }

    override fun drawPanel(c: Canvas, r: RectF, a: Float) {
        load()
        taps.clear()
        val t = times
        var y = head(c, r, Icon.Moon, host.ctx.getString(R.string.tab_prayer), city?.name.orEmpty(), a)
        if (t != null) {
            // Five times, next one lit
            val next = next(t)
            val w = r.width() / (t.size - 1)
            var x = r.left
            for (i in t.indices) {
                if (i == SUNRISE) continue
                tmp.set(x + ui.dp(2f), y, x + w - ui.dp(2f), y + ui.dp(52f))
                ui.fill(c, tmp, ui.dp(12f), if (i == next) ui.ink else ui.fill, a)
                ui.centered(c, Prayer.names[i], if (i == next) ui.labelDark else ui.body, tmp.centerX(), tmp.top + ui.dp(17f), tmp.width() - ui.s8, a)
                ui.centered(c, clocks[i], if (i == next) ui.labelDark else ui.label, tmp.centerX(), tmp.top + ui.dp(36f), tmp.width() - ui.s8, a)
                x += w
            }
            y += ui.dp(52f)
        } else {
            empty(c, r, y, R.string.prayer_off, a)
            y += ui.dp(36f) + ui.s12
            chip(c, r, y, END, R.string.turn_on, Icon.Moon, true, a)
            y += ui.btnH
        }
        item(c, r, y + ui.s16, water, a, icon = Icon.Plus, act = ACT)
    }

    // After Isya it is Subuh again
    private fun next(t: LongArray): Int {
        val now = System.currentTimeMillis()
        for (i in t.indices) if (i != SUNRISE && t[i] > now) return i
        return 0
    }

    override fun hit(id: Int) {
        if (id == END) { setup(); host.collapse(); return }
        rem.drank()
        minute = -1L
    }

    private companion object {
        const val SUNRISE = 1
    }
}

class NotesTab(host: Host, private val notes: Notes, private val add: () -> Unit, private val all: () -> Unit) : TabScene(host) {
    override val id = "notes"
    override val personal = true
    override val priority = 15

    private var from: List<Note>? = null
    private var lines: List<Line> = emptyList()
    private var count = ""

    private fun load() {
        val list = notes.all()
        if (list === from) return
        from = list
        count = if (list.isEmpty()) "" else list.size.toString()
        lines = list.take(3).map { n ->
            val first = n.text.lineSequence().first()
            val rest = n.text.removePrefix(first).trim().take(LONG).replace('\n', ' ')
            Line(first.take(LONG), rest.ifEmpty { if (n.pinned) host.ctx.getString(R.string.note_pinned) else Words.stamp(host.ctx, n.at) })
        }
    }

    private fun shown() = fits(lines.size, top + ui.s8 + ui.btnH)

    override fun panelHeight(w: Float): Float {
        load()
        return top + max(1, shown()) * rowH + ui.s8 + ui.btnH
    }

    override fun drawPanel(c: Canvas, r: RectF, a: Float) {
        load()
        taps.clear()
        var y = head(c, r, Icon.Note, host.ctx.getString(R.string.notes), count, a)
        if (lines.isEmpty()) { empty(c, r, y, R.string.notes_empty, a); y += rowH }
        for (i in 0 until shown()) { item(c, r, y, lines[i], a, row = i); y += rowH }
        chip(c, r, y + ui.s8, END, R.string.note_new, Icon.Plus, true, a, 0, 2)
        chip(c, r, y + ui.s8, END + 1, R.string.see_all, Icon.Tasks, false, a, 1, 2)
    }

    override fun hit(id: Int) {
        if (id == END) { add(); return }
        all()
        host.collapse()
    }
}

// Agent sessions on the laptop
class AgentsTab(host: Host, private val pc: Pc) : TabScene(host) {
    override val id = "agents"
    override val personal = true
    override val priority = 12

    private var from: List<AgentRun>? = null
    private var lines: List<Line> = emptyList()

    // Key check is slow: once per laptop
    private var known = ""
    override fun tab(): Boolean {
        val at = pc.host
        if (at != known && pc.paired) known = at
        return at.isNotEmpty() && at == known
    }

    private fun load() {
        val runs = pc.runs
        if (runs === from) return
        from = runs
        lines = runs.take(4).map {
            Line(it.project, it.activity, host.ctx.getString(when (it.state) {
                "working" -> R.string.st_working
                "waiting" -> R.string.st_waiting
                "done" -> R.string.st_done
                else -> R.string.st_ready
            }))
        }
    }

    override fun panelHeight(w: Float): Float {
        load()
        return top + max(1, fits(lines.size, top)) * rowH
    }

    override fun drawPanel(c: Canvas, r: RectF, a: Float) {
        load()
        taps.clear()
        var y = head(c, r, Icon.Laptop, host.ctx.getString(R.string.tab_agents_short),
            host.ctx.getString(if (pc.online) R.string.laptop_here else R.string.laptop_away), a)
        if (lines.isEmpty()) { empty(c, r, y, R.string.agents_idle, a); return }
        for (i in 0 until fits(lines.size, top)) { item(c, r, y, lines[i], a); y += rowH }
    }
}
