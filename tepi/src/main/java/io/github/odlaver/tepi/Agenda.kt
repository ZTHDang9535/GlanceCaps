package io.github.odlaver.tepi

import android.content.Context
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import org.json.JSONObject
import java.util.concurrent.Executors

// Classes and tasks from every source
class Agenda(private val context: Context, private val prefs: Prefs, private val changed: () -> Unit, private val classSoon: (ClassSlot) -> Unit) {
    val vault = Vault(context)
    val kulia = Kulia(vault)
    private val worker = Executors.newSingleThreadExecutor()
    private val main = Handler(Looper.getMainLooper())
    // Kept across restarts: one alert per class
    private val warned = HashSet<String>(prefs.sp.getStringSet(TOLD, null).orEmpty())
    // Last good classes and tasks by source
    private val kept = HashMap<String, List<ClassSlot>>()
    private val duties = HashMap<String, List<Task>>()
    private var on = false
    private var asked = 0L
    private var classAt = 0L

    @Volatile var slots: List<ClassSlot> = emptyList()
        private set
    @Volatile var tasks: List<Task> = emptyList()
        private set
    @Volatile var error: Int? = null
        private set

    private val loop = Runnable { refresh() }

    // Only while the screen is lit
    private val minute = object : Runnable {
        override fun run() {
            soon()
            if (on && Power.screenOn) main.postDelayed(this, 60_000L)
        }
    }

    fun start() {
        on = true
        if (Power.screenOn) { wake(); return }
        // Dark: one fetch arms the class alarm
        sleep()
        soon()
        if (left() == 0L) refresh()
    }

    fun stop() {
        on = false
        sleep()
        // Alarms outlive the service, not the switch
        if (!prefs.enabled) arm(0)
    }

    // Screen lit: fetch if stale, then repeat
    fun wake() {
        if (!on) return
        main.removeCallbacks(minute)
        main.post(minute)
        again()
    }

    // Screen dark: only the alarm runs
    fun sleep() { main.removeCallbacks(loop); main.removeCallbacks(minute) }

    // From an alarm, before the wakelock drops
    fun now() {
        soon()
        // Last fetch failed, nothing known: ask again
        if (on && error != null && slots.isEmpty()) refresh()
    }

    private fun again() {
        main.removeCallbacks(loop)
        if (on && Power.screenOn) main.postDelayed(loop, left())
    }

    // Until the data counts as stale
    private fun left(): Long {
        val gap = if (error != null) 120_000L else if (Power.low(prefs)) 1_200_000L else 600_000L
        return if (asked == 0L) 0L else (asked + gap - SystemClock.elapsedRealtime()).coerceAtLeast(0)
    }

    val todoistToken get() = vault.get("todoist")
    val notionToken get() = vault.get("notion")
    val icsUrls get() = vault.get("ics")?.split('\n')?.filter { it.isNotBlank() }.orEmpty()
    val any get() = kulia.signedIn || vault.has("todoist") || (vault.has("notion") && prefs.str("notion.source", "").isNotEmpty()) || vault.has("ics")

    fun refresh() {
        asked = SystemClock.elapsedRealtime()
        main.removeCallbacks(loop)
        worker.execute {
            val s = ArrayList<ClassSlot>()
            val t = ArrayList<Task>()
            var err: Int? = null
            // Offline keeps the last good data
            fun classes(source: String, got: List<ClassSlot>?) {
                if (got != null) kept[source] = got
                s.addAll(kept[source].orEmpty())
            }
            fun due(source: String, got: List<Task>?) {
                if (got != null) duties[source] = got
                t.addAll(duties[source].orEmpty())
            }
            val urls = icsUrls
            kept.keys.retainAll { it == "kulia" || it in urls }
            if (kulia.signedIn) {
                val (sch, e1) = kulia.schedule()
                classes("kulia", sch)
                val (feed, e2) = kulia.feed()
                due("kulia", feed)
                err = e1 ?: e2
            } else { kept.remove("kulia"); duties.remove("kulia") }
            if (vault.has("todoist")) {
                val got = todoistToken?.let { Todoist(it).tasks() }
                due("todoist", got)
                if (got == null) err = err ?: R.string.src_failed
            } else duties.remove("todoist")
            val ns = prefs.str("notion.source", "")
            if (ns.isNotEmpty() && vault.has("notion")) {
                val got = notionToken?.let { Notion(it).tasks(ns) }
                due("notion", got)
                if (got == null) err = err ?: R.string.src_failed
            } else duties.remove("notion")
            for (u in urls) {
                val got = Ical.fetch(u)
                classes(u, got?.first)
                due(u, got?.second)
                if (got == null) err = err ?: R.string.src_failed
            }
            val now = System.currentTimeMillis()
            val slotsOut = s.filter { it.end >= now }.sortedBy { it.start }
            val tasksOut = t.filter { it.deadline > now - 14 * 86_400_000L }.sortedBy { it.deadline }
            main.post {
                slots = slotsOut
                tasks = tasksOut
                error = err
                changed()
                soon()
                again()
            }
        }
    }

    fun nextClass(): ClassSlot? {
        val now = System.currentTimeMillis()
        return slots.firstOrNull { !it.cancelled && it.end > now }
    }

    fun done(task: Task, ok: (Boolean) -> Unit) {
        worker.execute {
            val res = when (task.source) {
                "kulia" -> kulia.done(task)
                "todoist" -> todoistToken?.let { Todoist(it).close(task) } ?: false
                "notion" -> notionToken?.let { Notion(it).done(task, prefs.str("notion.source", "")) } ?: false
                else -> false
            }
            // Ticked off: no comeback while offline
            if (res) duties[task.source]?.let { d -> duties[task.source] = d.filterNot { it.id == task.id } }
            main.post {
                if (res) { tasks = tasks.filterNot { it.id == task.id && it.source == task.source }; changed() }
                ok(res)
            }
        }
    }

    // Class in 15 minutes: one alert each
    private fun soon() {
        if (!on || !prefs.bool("class.remind", true)) return
        val now = System.currentTimeMillis()
        val ahead = slots.filter { !it.cancelled && it.start >= now }
        for (s in ahead) {
            if (s.start - now > EARLY || !warned.add(tag(s))) continue
            warned.removeAll { (it.substringBefore('@').toLongOrNull() ?: 0L) < now }
            prefs.sp.edit().putStringSet(TOLD, warned).apply()
            classSoon(s)
        }
        // None known: an older alarm stays
        val next = ahead.filter { it.start - EARLY > now }.minByOrNull { it.start } ?: return
        plan(prefs, next)
        arm(next.start - EARLY)
    }

    private fun arm(at: Long) {
        if (at > 0 && at == classAt) return
        classAt = at
        Wake.set(context, Wake.CLASS, at)
    }

    companion object {
        private const val EARLY = 15 * 60_000L
        private const val TOLD = "class.told"
        private const val NEXT = "class.next"

        private fun tag(s: ClassSlot) = "${s.start}@${s.title}"

        // The armed class, for a dead listener
        private fun plan(p: Prefs, s: ClassSlot) = p.set(NEXT, JSONObject().put("start", s.start).put("end", s.end).put("title", s.title)
            .put("room", s.room).put("online", s.online).put("exam", s.exam).toString())

        // Handed out once, before it starts
        fun missed(p: Prefs): ClassSlot? {
            val o = try { JSONObject(p.str(NEXT, "")) } catch (_: Exception) { return null }
            val s = ClassSlot(o.optString("title"), o.optString("room"), o.optLong("start"), o.optLong("end"), o.optBoolean("online"), exam = o.optBoolean("exam"))
            val told = p.sp.getStringSet(TOLD, null).orEmpty()
            if (!p.bool("class.remind", true) || s.start <= System.currentTimeMillis() || tag(s) in told) return null
            p.sp.edit().putStringSet(TOLD, told + tag(s)).apply()
            return s
        }
    }
}
