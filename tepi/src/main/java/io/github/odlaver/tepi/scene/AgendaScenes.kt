package io.github.odlaver.tepi.scene

import android.content.Intent
import android.graphics.Canvas
import android.graphics.RectF
import android.net.Uri
import io.github.odlaver.tepi.Agenda
import io.github.odlaver.tepi.ClassSlot
import io.github.odlaver.tepi.Icon
import io.github.odlaver.tepi.Pace
import io.github.odlaver.tepi.R
import io.github.odlaver.tepi.Task
import io.github.odlaver.tepi.Words
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import kotlin.math.max
import kotlin.math.min

// "in 25 min", "Tomorrow 08:00", "Mon 13:00"
fun whenText(host: Host, at: Long, dateOnly: Boolean = false): String {
    val hm = Words.time(at, host.ctx)
    val now = System.currentTimeMillis()
    // Rounded up, like a countdown
    val mins = (at - now + 59_999L) / 60_000L
    val c = Calendar.getInstance().apply { timeInMillis = at }
    val today = Calendar.getInstance()
    val days = ((c.apply { set(Calendar.HOUR_OF_DAY, 0); set(Calendar.MINUTE, 0) }.timeInMillis -
        today.apply { set(Calendar.HOUR_OF_DAY, 0); set(Calendar.MINUTE, 0); set(Calendar.SECOND, 0); set(Calendar.MILLISECOND, 0) }.timeInMillis) / 86_400_000L).toInt()
    return when {
        at < now && !dateOnly -> host.ctx.getString(R.string.overdue)
        days < 0 -> host.ctx.getString(R.string.overdue)
        mins in 0..59 && !dateOnly -> host.ctx.getString(R.string.in_m, mins)
        days == 0 -> if (dateOnly) host.ctx.getString(R.string.today) else hm
        days == 1 -> host.ctx.getString(R.string.tomorrow) + if (dateOnly) "" else " $hm"
        else -> SimpleDateFormat(if (dateOnly) "EEE d MMM" else "EEE", Locale.getDefault()).format(Date(at)) + if (dateOnly) "" else " $hm"
    }
}

class ClassRow(private val host: Host, private val agenda: Agenda) : HomeRow {
    private var slots: List<ClassSlot> = emptyList()
    private var minute = -1L
    private var next: ClassSlot? = null
    private var label = ""
    private var value = ""
    private var due = ""

    // Texts hold for a minute
    private fun load(): ClassSlot? {
        val m = System.currentTimeMillis() / 60_000L
        if (agenda.slots === slots && m == minute) return next
        slots = agenda.slots
        minute = m
        val s = agenda.nextClass()
        next = s
        if (s == null) return null
        label = host.ctx.getString(if (s.exam) R.string.next_exam else R.string.next_class)
        value = s.title + if (s.room.isNotEmpty()) " · ${s.room}" else if (s.online) " · Online" else ""
        due = whenText(host, s.start)
        return s
    }

    override fun personal() = true
    override fun visible() = load() != null
    override fun height(w: Float) = host.ui.dp(PAIR)
    override fun draw(c: Canvas, r: RectF, a: Float) {
        val ui = host.ui
        load() ?: return
        ui.text(c, label, ui.body, r.left, r.top + ui.dp(12f), r.width() - ui.dp(90f), a)
        ui.textEnd(c, due, ui.body, r.right, r.top + ui.dp(12f), a)
        ui.text(c, value, ui.label, r.left, r.top + ui.dp(30f), r.width(), a)
    }
    override fun tap(x: Float, y: Float): Boolean {
        val s = load() ?: return false
        val url = s.url ?: if (s.source == "kulia") "https://kulia.live/jadwal" else return false
        host.open(Intent(Intent.ACTION_VIEW, Uri.parse(url)))
        host.collapse()
        return true
    }
}

// Tasks with due texts, kept a minute
private class Dues(private val host: Host, private val agenda: Agenda, private val most: Int) {
    private var minute = -1L
    var tasks: List<Task> = emptyList()
        private set
    var head = ""
        private set
    val ends = ArrayList<String>()

    fun load(): List<Task> {
        val m = System.currentTimeMillis() / 60_000L
        if (agenda.tasks === tasks && m == minute) return tasks
        tasks = agenda.tasks
        minute = m
        head = host.ctx.getString(R.string.tasks_n, tasks.size)
        ends.clear()
        for (t in tasks.take(most)) ends.add(whenText(host, t.deadline, t.dateOnly))
        return tasks
    }
}

class TaskRow(private val host: Host, private val agenda: Agenda, private val scene: Scene) : HomeRow {
    private val dues = Dues(host, agenda, 3)

    override val spare get() = 1
    override fun personal() = true
    override fun visible() = agenda.tasks.isNotEmpty()
    override fun height(w: Float) = host.ui.dp(12f) + host.ui.dp(4f) + host.ui.dp(18f) * min(3, agenda.tasks.size)
    override fun draw(c: Canvas, r: RectF, a: Float) {
        val ui = host.ui
        val tasks = dues.load()
        ui.text(c, dues.head, ui.body, r.left, r.top + ui.dp(12f), r.width(), a)
        var y = r.top + ui.dp(16f)
        for (i in dues.ends.indices) {
            ui.text(c, tasks[i].title, ui.label, r.left, y + ui.dp(14f), r.width() - ui.dp(96f), a)
            ui.textEnd(c, dues.ends[i], ui.body, r.right, y + ui.dp(14f), a)
            y += ui.dp(18f)
        }
    }
    override fun tap(x: Float, y: Float): Boolean { host.expand(scene); return true }
}

// Task list with done and open
class TasksScene(host: Host, private val agenda: Agenda) : Scene(host) {
    override val id = "tasks"
    private val taps = Taps()
    private val tmp = RectF()
    private val dues = Dues(host, agenda, 6)
    private val top get() = ui.dp(18f) + ui.s8

    override fun live() = false
    override fun keepOpen() = true
    override fun tab() = false
    override val personal = true
    override val priority = 20
    override fun pace(panel: Boolean) = if (panel) Pace.Minute else Pace.Still
    override fun drawCompact(c: Canvas, left: RectF, right: RectF, a: Float) {}

    private fun shown() = min(dues.ends.size, max(1, ((host.room - top) / ui.tap).toInt()))

    override fun panelHeight(w: Float): Float {
        dues.load()
        return top + max(1, shown()) * ui.tap
    }

    override fun drawPanel(c: Canvas, r: RectF, a: Float) {
        val tasks = dues.load()
        taps.clear()
        ui.text(c, dues.head, ui.label, r.left, ui.baseline(ui.label, r.top + ui.dp(9f)), r.width(), a)
        var y = r.top + top
        if (tasks.isEmpty()) { ui.text(c, host.ctx.getString(R.string.tasks_empty), ui.body, r.left, y + ui.dp(18f), r.width(), a); return }
        for (i in 0 until shown()) {
            val t = tasks[i]
            val tx = r.left + ui.dp(32f) + ui.s12
            if (t.readOnly) ui.icon(c, Icon.Book, r.left + ui.s16, y + ui.s16, ui.dp(16f), ui.faint, a)
            else {
                tmp.set(taps.add(DONE + i, r.left, y, r.left + ui.dp(32f), y + ui.dp(32f)))
                ui.fill(c, tmp, ui.dp(16f), ui.fill, a)
                ui.icon(c, Icon.Check, tmp.centerX(), tmp.centerY(), ui.dp(16f), ui.sub, a)
            }
            ui.text(c, t.title, ui.label, tx, y + ui.dp(14f), r.right - tx - ui.dp(90f), a)
            ui.text(c, t.course, ui.body, tx, y + ui.dp(30f), r.right - tx - ui.dp(90f), a)
            ui.textEnd(c, dues.ends[i], ui.body, r.right, y + ui.dp(14f), a)
            if (t.url != null) taps.add(i, tx, y, r.right, y + ui.tap)
            y += ui.tap
        }
    }

    override fun tap(x: Float, y: Float): Boolean {
        val id = taps.at(ui, x, y)
        val t = dues.tasks.getOrNull(id % DONE) ?: return false
        host.haptic()
        if (id >= DONE) { agenda.done(t) { host.refresh() }; return true }
        t.url?.let { host.open(Intent(Intent.ACTION_VIEW, Uri.parse(it))) }
        host.collapse()
        return true
    }

    private companion object {
        const val DONE = 100
    }
}
