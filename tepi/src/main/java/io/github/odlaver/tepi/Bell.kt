package io.github.odlaver.tepi

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.media.AudioAttributes
import android.media.RingtoneManager
import android.os.Build
import android.os.VibrationEffect
import android.os.Vibrator

// Chime and buzz, unless Do Not Disturb
object Bell {
    // Zero stayMs keeps the entry
    fun tell(c: Context, title: String, body: String, stayMs: Long, secret: Boolean = false, tag: String = "$title $body") {
        // Android 17 mutes background sound
        if (Build.VERSION.SDK_INT >= 37 && UpdateCheck.canNotify(c)) { post(c, true, title, body, stayMs, secret, tag); return }
        ring(c)
        if (stayMs == 0L) post(c, false, title, body, 0L, secret, tag)
    }

    // Entry without a sound
    fun note(c: Context, title: String, body: String, stayMs: Long = 0L, secret: Boolean = false, tag: String = "$title $body") =
        post(c, false, title, body, stayMs, secret, tag)

    private fun ring(c: Context) {
        val nm = c.getSystemService(NotificationManager::class.java)
        if (nm.currentInterruptionFilter > NotificationManager.INTERRUPTION_FILTER_ALL) return
        try {
            RingtoneManager.getRingtone(c, chime())?.apply {
                audioAttributes = SOUND
                play()
            }
        } catch (_: Exception) { }
        try { c.getSystemService(Vibrator::class.java)?.vibrate(VibrationEffect.createWaveform(BUZZ, -1)) } catch (_: Exception) { }
    }

    private fun post(c: Context, loud: Boolean, title: String, body: String, stayMs: Long, secret: Boolean, tag: String) {
        if (!UpdateCheck.canNotify(c)) return
        val nm = c.getSystemService(NotificationManager::class.java) ?: return
        val ch = if (loud) NotificationChannel("remind_sound", c.getString(R.string.remind_sound), NotificationManager.IMPORTANCE_DEFAULT).apply {
            setSound(chime(), SOUND)
            vibrationPattern = BUZZ
        } else NotificationChannel("remind", c.getString(R.string.remind_channel), NotificationManager.IMPORTANCE_LOW)
        nm.createNotificationChannel(ch)
        val open = PendingIntent.getActivity(c, 0, Intent(c, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE)
        val b = Notification.Builder(c, ch.id).setSmallIcon(R.drawable.ic_mark).setContentTitle(title)
            .setContentText(body.ifEmpty { null }).setContentIntent(open).setAutoCancel(true)
        if (stayMs > 0) b.setTimeoutAfter(stayMs)
        if (secret) b.setVisibility(Notification.VISIBILITY_PRIVATE).setPublicVersion(
            Notification.Builder(c, ch.id).setSmallIcon(R.drawable.ic_mark).setContentTitle(c.getString(R.string.s_reminder)).build())
        // Tags keep entries apart
        try { nm.notify(tag, ID, b.build()) } catch (_: Exception) { }
    }

    private fun chime() = RingtoneManager.getDefaultUri(RingtoneManager.TYPE_NOTIFICATION)

    private const val ID = 8
    private val BUZZ = longArrayOf(0, 60, 80, 60)
    private val SOUND = AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_NOTIFICATION_EVENT).build()
}
