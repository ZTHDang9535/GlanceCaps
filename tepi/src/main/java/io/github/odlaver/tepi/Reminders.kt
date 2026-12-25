package io.github.odlaver.tepi

import android.content.Context
import android.os.Handler
import android.os.Looper
import android.os.PowerManager
import android.os.SystemClock
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

enum class Nudge { Drink, Eyes, Stretch }

// Prayer and wellbeing nudges; port of src/Reminders.cs
class Reminders(private val context: Context, private val prefs: Prefs, private val prayAlert: (Int, Long, Boolean) -> Unit, private val nudge: (Nudge) -> Unit) {
    private val main = Handler(Looper.getMainLooper())
    private val power = context.getSystemService(PowerManager::class.java)
    private var on = false
    private var lastDrink = System.currentTimeMillis()
    private var lastEyes = System.currentTimeMillis()
    private var lastStretch = System.currentTimeMillis()
    private var snoozeUntil = 0L
    private var offSince = 0L
    var quiet: () -> Boolean = { false }

    // One-off reminders from Suruh Tepi
    var due: (String, Long) -> Unit = { _, _ -> }
    private val onceRun = Runnable { check() }

    // Only while the screen is lit
    private val tick = object : Runnable {
        override fun run() {
            check()
            if (on && Power.screenOn) main.postDelayed(this, if (Power.low(prefs)) 60_000L else 30_000L)
        }
    }

    fun start() {
        on = true
        armOnce()
        if (Power.screenOn) wake() else { sleep(); main.post(onceRun) }
    }

    fun stop() {
        on = false
        main.removeCallbacks(tick); main.removeCallbacks(onceRun)
        // Alarms outlive the service, not the switch
        if (!prefs.enabled) { Wake.set(context, Wake.ONCE, 0); armPray(0) }
    }

    // Screen lit: catch up, then keep checking
    fun wake() {
        if (!on) return
        // Five minutes dark resets eyes and stretch
        if (offSince > 0 && SystemClock.elapsedRealtime() - offSince > 300_000L) {
            lastEyes = System.currentTimeMillis()
            lastStretch = lastEyes
        }
        offSince = 0
        main.removeCallbacks(tick)
        main.post(tick)
    }

    // Switch changed: count from now
    fun replan() {
        lastDrink = System.currentTimeMillis()
        lastEyes = lastDrink
        lastStretch = lastDrink
        wake()
    }

    // Screen dark: only alarms run
    fun sleep() {
        main.removeCallbacks(tick)
        if (offSince == 0L) offSince = SystemClock.elapsedRealtime()
    }

    // From an alarm: before the wakelock drops
    fun now() { if (on) check() }

    fun once(at: Long, text: String) {
        save(prefs, (onces(prefs) + (at to text)).sortedBy { it.first }.take(50))
        armOnce()
    }

    // Exact wake for the next one
    private fun armOnce() {
        main.removeCallbacks(onceRun)
        val next = onces(prefs).minOfOrNull { it.first }
        Wake.set(context, Wake.ONCE, next ?: 0)
        if (next == null) return
        main.postDelayed(onceRun, (next - System.currentTimeMillis()).coerceAtLeast(0) + 50)
    }

    private fun fireOnces(now: Long) {
        val (ready, later) = onces(prefs).partition { it.first <= now }
        if (ready.isEmpty()) return
        save(prefs, later)
        for ((at, t) in ready) due(t, at)
        armOnce()
    }

    val prayOn get() = prefs.bool("pray", false) && city() != null
    fun city() = Prayer.city(prefs.str("pray.city", ""))

    fun snooze(minutes: Int) { snoozeUntil = System.currentTimeMillis() + minutes * 60_000L }

    fun drank() {
        val key = today()
        val n = if (prefs.str("drink.day", "") == key) prefs.int("drink.count", 0) else 0
        prefs.set("drink.day", key)
        prefs.set("drink.count", n + 1)
        lastDrink = System.currentTimeMillis()
    }

    fun drinkCount() = if (prefs.str("drink.day", "") == today()) prefs.int("drink.count", 0) else 0
    fun drinkGoal() = prefs.int("drink.goal", 8).coerceIn(1, 20)

    private fun today() = SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date())

    private fun check() {
        val now = System.currentTimeMillis()
        fireOnces(now)
        armPray(prayers(prefs, now, prayAlert))
        // Nudges need someone looking
        if (!power.isInteractive || now < snoozeUntil || quiet()) return
        val hour = Calendar.getInstance().get(Calendar.HOUR_OF_DAY)
        if (prefs.bool("drink", false) && hour in 7..21 && drinkCount() < drinkGoal() &&
            now - lastDrink >= prefs.int("drink.every", 60).coerceAtLeast(15) * 60_000L) {
            lastDrink = now; nudge(Nudge.Drink); return
        }
        if (prefs.bool("eyes", false) && now - lastEyes >= 20 * 60_000L) { lastEyes = now; nudge(Nudge.Eyes); return }
        if (prefs.bool("stretch", false) && now - lastStretch >= prefs.int("stretch.every", 60).coerceAtLeast(30) * 60_000L) {
            lastStretch = now; nudge(Nudge.Stretch)
        }
    }

    // Alarm is set again only on change
    private var prayAt = -1L
    private fun armPray(at: Long) {
        if (at == prayAt) return
        prayAt = at
        Wake.set(context, Wake.PRAY, at)
    }

    companion object {
        fun onces(p: Prefs): List<Pair<Long, String>> {
            val arr = try { org.json.JSONArray(p.str("once", "[]")) } catch (_: Exception) { org.json.JSONArray() }
            return (0 until arr.length()).mapNotNull { i -> arr.optJSONObject(i)?.let { it.optLong("at") to it.optString("t") } }
        }

        fun save(p: Prefs, list: List<Pair<Long, String>>) {
            val arr = org.json.JSONArray()
            for ((at, t) in list) arr.put(org.json.JSONObject().put("at", at).put("t", t))
            p.set("once", arr.toString())
        }

        // Tells what is due, returns next wake
        fun prayers(p: Prefs, now: Long, tell: (Int, Long, Boolean) -> Unit): Long {
            val c = Prayer.city(p.str("pray.city", ""))
            if (c == null || !p.bool("pray", false)) return 0L
            val cal = Calendar.getInstance().apply { timeInMillis = now }
            val times = Prayer.forDay(cal, c)
            val before = p.int("pray.before", 10).coerceAtLeast(0) * 60_000L
            // Last step told: 2i notice, 2i+1 time
            val day = "${cal.get(Calendar.YEAR)}.${cal.get(Calendar.DAY_OF_YEAR)} ${c.name} "
            val told = p.str("pray.told", "").substringAfter(day, "").toIntOrNull() ?: -1
            var next = Long.MAX_VALUE
            for (i in 0 until 6) {
                if (i == 1) continue
                val at = times[i]
                val step = when (now) {
                    // No notice in the last minute
                    in at - before until at - 60_000L -> 2 * i
                    in at until at + 600_000L -> 2 * i + 1
                    else -> -1
                }
                if (step > told) {
                    p.set("pray.told", day + step)
                    tell(i, at, step % 2 == 1)
                }
                if (at - before > now) next = minOf(next, at - before)
                if (at > now) next = minOf(next, at)
            }
            // Past Isya: wake after midnight for tomorrow
            if (next == Long.MAX_VALUE) next = cal.apply {
                add(Calendar.DAY_OF_YEAR, 1); set(Calendar.HOUR_OF_DAY, 0); set(Calendar.MINUTE, 1); set(Calendar.SECOND, 0)
            }.timeInMillis
            return next
        }
    }
}
