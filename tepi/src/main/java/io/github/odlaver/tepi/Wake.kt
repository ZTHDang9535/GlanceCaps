package io.github.odlaver.tepi

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.SystemClock

// Handler delays sleep; alarms do not
class Wake : BroadcastReceiver() {
    override fun onReceive(c: Context, i: Intent) {
        val slot = i.getIntExtra(SLOT, 0)
        if (slot == GUARD && Prefs(c).enabled) guard(c)
        val l = Listener.instance
        if (l != null) { if (slot != GUARD) l.woke(); return }
        Missed.tell(c, slot)
        Listener.revive(c)
    }

    companion object {
        const val TIMER = 1
        const val ONCE = 2
        const val PRAY = 3
        const val CLASS = 4
        const val GUARD = 5
        private const val GUARD_MS = 600_000L
        private const val SLOT = "slot"

        private fun pi(c: Context, slot: Int, create: Boolean): PendingIntent? = PendingIntent.getBroadcast(
            c, slot, Intent(c, Wake::class.java).putExtra(SLOT, slot),
            PendingIntent.FLAG_IMMUTABLE or if (create) PendingIntent.FLAG_UPDATE_CURRENT else PendingIntent.FLAG_NO_CREATE,
        )

        // Never wakes the phone; revives Tepi
        fun guard(c: Context) {
            val am = c.getSystemService(AlarmManager::class.java) ?: return
            am.setWindow(AlarmManager.ELAPSED_REALTIME, SystemClock.elapsedRealtime() + GUARD_MS, GUARD_MS, pi(c, GUARD, true) ?: return)
        }

        // Zero or past clears the slot
        fun set(c: Context, slot: Int, at: Long) {
            val am = c.getSystemService(AlarmManager::class.java) ?: return
            if (at <= System.currentTimeMillis()) { pi(c, slot, false)?.let { am.cancel(it); it.cancel() }; return }
            val p = pi(c, slot, true) ?: return
            try {
                // Exact needs a grant on Android 12
                if (Build.VERSION.SDK_INT < 31 || am.canScheduleExactAlarms()) am.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, p)
                else am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, p)
            } catch (_: SecurityException) {
                am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, p)
            }
        }
    }
}
