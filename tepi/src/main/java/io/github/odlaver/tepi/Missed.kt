package io.github.odlaver.tepi

import android.content.Context

// Alarm fired while the listener is down
object Missed {
    fun tell(c: Context, slot: Int) {
        val p = Prefs(c)
        if (!p.enabled) return
        val now = System.currentTimeMillis()
        when (slot) {
            Wake.TIMER -> {
                val (k, next) = Timers.lapse(p) ?: return
                Wake.set(c, Wake.TIMER, next)
                val (title, body) = Words.timer(c, k)
                Bell.tell(c, title, body, 0L, tag = "timer")
            }
            Wake.ONCE -> {
                val (ready, later) = Reminders.onces(p).partition { it.first <= now }
                Reminders.save(p, later)
                Wake.set(c, Wake.ONCE, later.minOfOrNull { it.first } ?: 0L)
                // One chime, however many are due
                ready.forEachIndexed { i, (at, text) ->
                    if (i == 0) Bell.tell(c, text, Words.time(at, c), 0L, secret = true)
                    else Bell.note(c, text, Words.time(at, c), secret = true)
                }
            }
            Wake.PRAY -> Wake.set(c, Wake.PRAY, Reminders.prayers(p, now) { i, at, due ->
                val (title, body) = Words.prayer(c, i, at, due)
                // Early notice is silent, gone on time
                if (due) Bell.tell(c, title, body, 0L, tag = "pray") else Bell.note(c, title, body, at - now, tag = "pray")
            })
            Wake.CLASS -> {
                val (title, body) = Words.lesson(c, Agenda.missed(p) ?: return)
                Bell.tell(c, title, body, 0L, secret = true)
            }
        }
    }
}
