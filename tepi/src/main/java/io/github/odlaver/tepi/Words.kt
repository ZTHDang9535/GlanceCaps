package io.github.odlaver.tepi

import android.content.Context
import android.text.format.DateFormat
import android.text.format.DateUtils
import java.util.Date

// Same texts for cards and notifications
object Words {
    fun timer(c: Context, k: Timers.Kind, total: Long = 0L): Pair<String, String> = when (k) {
        Timers.Kind.Focus -> c.getString(R.string.t_focus_done) to c.getString(R.string.t_break_now, Timers.rest(Prefs(c)))
        Timers.Kind.Break -> c.getString(R.string.t_break_done) to c.getString(R.string.t_again)
        else -> c.getString(R.string.t_done) to when {
            total <= 0L -> ""
            total % 60_000L == 0L -> c.getString(R.string.t_min_n, total / 60_000L)
            else -> "%d:%02d".format(total / 60_000L, total / 1000L % 60L)
        }
    }

    // Minutes really left; alarms may run late
    fun prayer(c: Context, i: Int, at: Long, now: Boolean): Pair<String, String> {
        val name = Prayer.names[i]
        val left = ((at - System.currentTimeMillis() + 59_999) / 60_000).toInt()
        val title = if (now) c.getString(R.string.pray_now, name) else c.getString(R.string.pray_soon, name, left)
        return title to listOf(Prefs(c).str("pray.city", ""), time(at, c)).filter { it.isNotEmpty() }.joinToString(" · ")
    }

    fun lesson(c: Context, s: ClassSlot): Pair<String, String> =
        c.getString(if (s.exam) R.string.exam_soon else R.string.class_soon, s.title) to
            listOf(time(s.start, c), s.room.ifEmpty { if (s.online) "Online" else "" }).filter { it.isNotEmpty() }.joinToString(" · ")

    // Time today, date before that
    fun stamp(c: Context, at: Long): String = DateUtils.formatDateTime(c, at,
        if (DateUtils.isToday(at)) DateUtils.FORMAT_SHOW_TIME else DateUtils.FORMAT_SHOW_DATE or DateUtils.FORMAT_ABBREV_MONTH or DateUtils.FORMAT_NO_YEAR)

    // Follows the 12 or 24 hour setting
    fun time(at: Long, c: Context? = Listener.instance): String =
        (if (c != null) DateFormat.getTimeFormat(c) else java.text.DateFormat.getTimeInstance(java.text.DateFormat.SHORT)).format(Date(at))
}
