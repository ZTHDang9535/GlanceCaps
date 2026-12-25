package io.github.odlaver.tepi

import android.annotation.SuppressLint
import android.annotation.TargetApi
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.graphics.Bitmap
import android.graphics.drawable.Icon
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.SystemClock

// Lyrics as a silent lock screen notification
class LyricNote(private val context: Context, private val media: Media, private val prefs: Prefs, private val verse: Verse, private val moved: () -> Unit) : Verse.Reader {
    private val nm = context.getSystemService(NotificationManager::class.java)
    private val main = Handler(Looper.getMainLooper())
    private val latch = Latch(context) { update() }
    private val send = Runnable { post() }

    // Song the user dismissed
    private var quiet: String? = null
    var up = false
        private set
    private var shown = false
    private var sentAt = 0L
    private var cover: Icon? = null
    private var coverOf: Bitmap? = null

    private val stopper = object : BroadcastReceiver() {
        override fun onReceive(c: Context, i: Intent) {
            quiet = media.track?.key
            update()
        }
    }
    private val stopIntent get() = PendingIntent.getBroadcast(context, ID, Intent(STOP).setPackage(context.packageName), PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)

    // The flag exists from Android 13
    @SuppressLint("UnspecifiedRegisterReceiverFlag")
    fun start() {
        nm.createNotificationChannel(NotificationChannel(CHANNEL, context.getString(R.string.lock_lyrics), NotificationManager.IMPORTANCE_DEFAULT).apply {
            setSound(null, null)
            enableVibration(false)
            setShowBadge(false)
            lockscreenVisibility = Notification.VISIBILITY_PUBLIC
        })
        val f = IntentFilter(STOP)
        if (Build.VERSION.SDK_INT >= 33) context.registerReceiver(stopper, f, Context.RECEIVER_NOT_EXPORTED) else context.registerReceiver(stopper, f)
        latch.start()
        verse.add(this)
        update()
    }

    fun stop() {
        latch.stop()
        verse.remove(this)
        try { context.unregisterReceiver(stopper) } catch (_: Exception) { }
        up = false
        clear()
    }

    // Every event ends here
    fun update() {
        val tr = media.track
        if (tr?.key != quiet) quiet = null
        val on = latch.lit && latch.locked && tr != null && media.playing && quiet == null && verse.synced &&
            prefs.lyricsActive && prefs.music && AppFilter.allowed(prefs, tr.pkg) && prefs.hourLeft() == 0L
        if (on != up) { up = on; verse.pace(); moved() }
        // Kept while dark, ended by unlocking
        if (on) soon() else if (latch.lit || !media.playing) clear() else main.removeCallbacks(send)
    }

    override fun reading() = up
    override fun song(s: SongLyrics?) = update()
    override fun line(i: Int, jump: Boolean) = soon()

    // Quick lines share one post
    private fun soon() {
        main.removeCallbacks(send)
        val wait = sentAt + APART_MS - SystemClock.uptimeMillis()
        if (wait <= 0) post() else main.postDelayed(send, wait)
    }

    private fun clear() {
        main.removeCallbacks(send)
        if (!shown) return
        shown = false
        nm.cancel(ID)
    }

    private fun post() {
        val tr = media.track ?: return
        if (!up) return
        val after = verse.text(verse.index + 1)
        val now = verse.text().let { if (it.isNullOrEmpty()) if (verse.index < 0 || after == null) tr.title else "\u2026" else it }
        val next = after.orEmpty()
        val live = prefs.lockLive && Build.VERSION.SDK_INT >= 36 && allowed()
        var n = build(tr, now, next, live, false)
        // Android 16 first wanted colour here
        if (live && !ready(n)) n = build(tr, now, next, true, true)
        try { nm.notify(ID, n) } catch (_: Exception) { return }
        shown = true
        sentAt = SystemClock.uptimeMillis()
    }

    private fun build(tr: Track, now: String, next: String, live: Boolean, tinted: Boolean): Notification {
        val b = Notification.Builder(context, CHANNEL)
            .setSmallIcon(R.drawable.ic_mark)
            .setContentTitle(now)
            .setContentText(next)
            .setSubText(tr.title)
            .setStyle(Notification.BigTextStyle().bigText(next))
            .setLargeIcon(art(tr.art))
            .setVisibility(Notification.VISIBILITY_PUBLIC)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setShowWhen(false)
            .setDeleteIntent(stopIntent)
            .addAction(Notification.Action.Builder(null as Icon?, context.getString(R.string.lock_stop), stopIntent).build())
        if (live) b.extras.putBoolean("android.requestPromotedOngoing", true)
        if (tinted) b.setColorized(true).setColor(android.graphics.Color.BLACK)
        return b.build()
    }

    @TargetApi(36)
    private fun allowed() = try { nm.canPostPromotedNotifications() } catch (_: Throwable) { false }

    @TargetApi(36)
    private fun ready(n: Notification) = try { n.hasPromotableCharacteristics() } catch (_: Throwable) { true }

    // One icon object per song
    private fun art(b: Bitmap?): Icon? {
        if (b === coverOf) return cover
        coverOf = b
        cover = b?.let { Icon.createWithBitmap(Bitmap.createScaledBitmap(it, SIDE, SIDE, true)) }
        return cover
    }

    companion object {
        const val CHANNEL = "lyrics"
        const val ID = 21
        private const val STOP = "io.github.odlaver.tepi.LYRICS_STOP"
        private const val APART_MS = 1000L
        private const val SIDE = 128
    }
}
