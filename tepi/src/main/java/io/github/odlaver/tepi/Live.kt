package io.github.odlaver.tepi

import android.app.Notification
import android.app.PendingIntent
import android.content.Context
import android.graphics.Bitmap
import android.graphics.drawable.Icon as Picture
import android.os.Build
import android.provider.Settings
import android.service.notification.StatusBarNotification

enum class LiveKind { Incoming, Call, Progress, Nav, Clock, Promoted }

// What the lock screen may show
enum class Secret { Open, AppOnly, Hidden }

class LiveItem(
    val key: String,
    val kind: LiveKind,
    val pkg: String,
    val title: String,
    val text: String,
    val icon: Bitmap?,
    val progress: Int,
    val max: Int,
    val indeterminate: Boolean,
    val whenMs: Long,
    val countDown: Boolean,
    val intent: PendingIntent?,
    val actions: List<Notification.Action>,
    // Android shows the call itself
    val quiet: Boolean = false,
    // Live Update chip text
    val short: String = "",
    val chrono: Boolean = false,
    val secret: Secret = Secret.Open,
    // "Open" with the app's own name
    val open: String = "",
) {
    // Worked out once, read on every draw
    val labels = actions.map { it.title.toString() }
    val frac = if (max > 0) (progress.toFloat() / max).coerceIn(0f, 1f) else 0f
    val percent = if (max > 0 && !indeterminate) "${(frac * 100).toInt()}%" else ""
}

// Ongoing notifications worth an island activity
class Live(private val context: Context, private val prefs: Prefs, private val iconOf: (Notification, String) -> Bitmap?, private val channel: (String) -> Int?, private val changed: () -> Unit) {
    private val items = LinkedHashMap<String, LiveItem>()

    // Kept per kind until that kind changes
    private val all = arrayOfNulls<List<LiveItem>>(LiveKind.entries.size)
    private val safe = arrayOfNulls<List<LiveItem>>(LiveKind.entries.size)

    // Locked: private items keep only their app
    fun of(kind: LiveKind, locked: Boolean = false): List<LiveItem> {
        val kept = if (locked) safe else all
        return kept[kind.ordinal] ?: items.values.filter { it.kind == kind && !(locked && it.secret == Secret.Hidden) }
            .map { if (locked && it.secret == Secret.AppOnly) masked(it) else it }
            .also { kept[kind.ordinal] = it }
    }

    fun posted(sbn: StatusBarNotification) {
        val item = parse(sbn)
        if (item == null) { removed(sbn.key); return }
        // Updates keep their place in line
        items.put(sbn.key, item)?.let { stale(it) }
        stale(item)
        changed()
    }

    fun removed(key: String) {
        shots.remove(key)
        stale(items.remove(key) ?: return)
        if (items.isEmpty()) apps.clear()
        changed()
    }

    fun clear() {
        items.clear()
        shots.clear()
        apps.clear()
        all.fill(null)
        safe.fill(null)
    }

    private fun stale(it: LiveItem) {
        all[it.kind.ordinal] = null
        safe[it.kind.ordinal] = null
    }

    private fun parse(sbn: StatusBarNotification): LiveItem? {
        val n = sbn.notification
        val x = n.extras
        if (sbn.packageName == context.packageName || x.containsKey(Notification.EXTRA_MEDIA_SESSION)) return null
        val title = x.getCharSequence(Notification.EXTRA_TITLE)?.toString()?.trim().orEmpty()
        val text = (x.getCharSequence(Notification.EXTRA_TEXT) ?: x.getCharSequence(Notification.EXTRA_SUB_TEXT))?.toString()?.trim().orEmpty()
        val chrono = x.getBoolean(Notification.EXTRA_SHOW_CHRONOMETER)
        val max = x.getInt(Notification.EXTRA_PROGRESS_MAX, 0)
        val indet = x.getBoolean(Notification.EXTRA_PROGRESS_INDETERMINATE)
        // CallStyle: 1 incoming, 2 ongoing, 3 screening
        val call = if (Build.VERSION.SDK_INT >= 31) x.getInt(Notification.EXTRA_CALL_TYPE, 0) else 0
        val kind = when {
            n.category == Notification.CATEGORY_CALL -> {
                if (!prefs.bool("act.call", true)) return null
                when {
                    call == 1 || call == 3 -> LiveKind.Incoming
                    call == 2 || chrono -> LiveKind.Call
                    sbn.isOngoing -> LiveKind.Incoming
                    else -> return null
                }
            }
            n.category == Notification.CATEGORY_NAVIGATION -> if (prefs.bool("act.nav", true) && sbn.isOngoing) LiveKind.Nav else return null
            chrono && sbn.isOngoing && (n.category == Notification.CATEGORY_STOPWATCH || n.category == Notification.CATEGORY_ALARM || "clock" in sbn.packageName) ->
                if (prefs.bool("act.progress", true)) LiveKind.Clock else return null
            promoted(n) -> if (prefs.bool("act.live", true)) LiveKind.Promoted else return null
            sbn.isOngoing && (max > 0 || indet) && n.category != Notification.CATEGORY_SERVICE ->
                if (prefs.bool("act.progress", true)) LiveKind.Progress else return null
            else -> return null
        }
        if (kind == LiveKind.Progress && max > 0 && x.getInt(Notification.EXTRA_PROGRESS, 0) >= max) return null
        val countDown = x.getBoolean(Notification.EXTRA_CHRONOMETER_COUNT_DOWN)
        val top = if (kind == LiveKind.Promoted) promotedMax(n, max) else max
        val acts = n.actions?.filter { it.actionIntent != null && !it.title.isNullOrBlank() }.orEmpty()
        return LiveItem(
            sbn.key, kind, sbn.packageName,
            title.ifEmpty { app(sbn.packageName).name }, text,
            icon(sbn),
            x.getInt(Notification.EXTRA_PROGRESS, 0), top, indet,
            // Apps may leave it at zero
            n.`when`.takeIf { it > 0 } ?: sbn.postTime, countDown, n.contentIntent,
            // Only CallStyle puts answer last
            if (kind == LiveKind.Incoming && call == 0) acts.take(2) else acts,
            kind == LiveKind.Incoming && Banners.systemOwns(prefs),
            if (kind == LiveKind.Promoted && Build.VERSION.SDK_INT >= 36) n.shortCriticalText.orEmpty() else "",
            chrono,
            secret(sbn),
            if (kind == LiveKind.Nav) context.getString(R.string.open_app, app(sbn.packageName).name) else "",
        )
    }

    // Android 16 Live Updates
    private fun promoted(n: Notification) = Build.VERSION.SDK_INT >= 36 && n.flags and Notification.FLAG_PROMOTED_ONGOING != 0

    // ProgressStyle keeps max in segments
    private fun promotedMax(n: Notification, max: Int): Int {
        if (max > 0 || Build.VERSION.SDK_INT < 36) return max
        return try {
            (Notification.Builder.recoverBuilder(context, n).style as? Notification.ProgressStyle)?.progressMax ?: 0
        } catch (_: Exception) { 0 }
    }

    // Same icon, several posts a second
    private class Shot(val from: Picture?, val bmp: Bitmap?)
    private val shots = HashMap<String, Shot>()

    // Not recycled: a closing island draws it
    private fun icon(sbn: StatusBarNotification): Bitmap? {
        val from = sbn.notification.getLargeIcon()
        shots[sbn.key]?.let { if (same(it.from, from)) return it.bmp }
        return iconOf(sbn.notification, sbn.packageName).also { shots[sbn.key] = Shot(from, it) }
    }

    // Bitmaps arrive as new copies every time
    private fun same(a: Picture?, b: Picture?) = a === b || a != null && b != null && Build.VERSION.SDK_INT >= 28 && a.type == b.type && when (a.type) {
        Picture.TYPE_RESOURCE -> a.resId == b.resId && a.resPackage == b.resPackage
        Picture.TYPE_URI -> a.uri == b.uri
        else -> false
    }

    // Strictest of app, channel, and phone settings
    fun secret(sbn: StatusBarNotification): Secret {
        val own = sbn.notification.visibility
        val set = channel(sbn.key)
        return when {
            own == Notification.VISIBILITY_SECRET || set == Notification.VISIBILITY_SECRET || !allowed("lock_screen_show_notifications", 1) -> Secret.Hidden
            set == Notification.VISIBILITY_PRIVATE -> Secret.AppOnly
            own == Notification.VISIBILITY_PUBLIC || allowed("lock_screen_allow_private_notifications", 0) -> Secret.Open
            else -> Secret.AppOnly
        }
    }

    private fun allowed(key: String, otherwise: Int) = try {
        Settings.Secure.getInt(context.contentResolver, key, otherwise) == 1
    } catch (_: Exception) { otherwise == 1 }

    // Calls keep answer and decline
    private fun masked(it: LiveItem): LiveItem {
        val a = app(it.pkg)
        return LiveItem(
            it.key, it.kind, it.pkg, a.name, "", a.icon, it.progress, it.max, it.indeterminate, it.whenMs, it.countDown, it.intent,
            if (it.kind == LiveKind.Incoming) it.actions else emptyList(), it.quiet, "", it.chrono, it.secret,
        )
    }

    private class App(val name: String, val icon: Bitmap?)
    private val apps = HashMap<String, App>()

    // Bare notification: falls back to app icon
    private fun app(pkg: String) = apps.getOrPut(pkg) { App(label(pkg), iconOf(Notification(), pkg)) }

    private fun label(pkg: String) = try {
        context.packageManager.getApplicationLabel(context.packageManager.getApplicationInfo(pkg, 0)).toString()
    } catch (_: Exception) { pkg }
}
