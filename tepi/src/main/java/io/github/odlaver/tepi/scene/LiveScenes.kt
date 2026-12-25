package io.github.odlaver.tepi.scene

import android.app.Notification
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.RectF
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import io.github.odlaver.tepi.Beat
import io.github.odlaver.tepi.Brief
import io.github.odlaver.tepi.Icon
import io.github.odlaver.tepi.Live
import io.github.odlaver.tepi.LiveItem
import io.github.odlaver.tepi.LiveKind
import io.github.odlaver.tepi.Oem
import io.github.odlaver.tepi.Pace
import io.github.odlaver.tepi.R
import io.github.odlaver.tepi.Secret
import io.github.odlaver.tepi.Ui
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min

private val GREEN = Color.rgb(52, 199, 89)

// Camera gap plus the rounded end
private const val SIDE_DP = 26f

// Outlasts the system's charging pill
private const val RIVAL_MS = 5000L

// Right-aligned, cut only when too long
private fun tail(ui: Ui, c: Canvas, s: String, r: RectF, a: Float) =
    ui.text(c, s, ui.compact, r.right - min(ui.wide(s, ui.compact), r.width()), ui.baseline(ui.compact, r.centerY()), r.width(), a)

// Short pill: charging, ring mode, audio device
class BriefScene(host: Host) : Scene(host) {
    override val id = "brief"
    override val priority = 80
    private val main = Handler(Looper.getMainLooper())
    private var kind: Brief? = null
    private var text = ""
    private val rival = Oem.island(host.ctx)
    private val drop = Runnable { kind = null; host.refresh() }

    fun show(k: Brief, t: String) {
        kind = k
        text = when (k) {
            Brief.Silent -> host.ctx.getString(R.string.b_silent)
            Brief.Vibrate -> host.ctx.getString(R.string.b_vibrate)
            Brief.Ring -> host.ctx.getString(R.string.b_ring)
            Brief.Audio -> t.ifEmpty { host.ctx.getString(R.string.b_audio) }
            else -> t
        }
        main.removeCallbacks(drop)
        main.postDelayed(drop, if (broad) RIVAL_MS else 3200)
        host.refresh()
    }

    override fun live() = kind != null
    override val broad get() = rival && kind == Brief.Charging

    // No panel to swipe to
    override fun tab() = false
    override fun dismiss() { kind = null }
    override fun wing() = (ui.wide(text, ui.compact) + ui.dp(SIDE_DP)).coerceAtMost(ui.dp(120f))
    override val flat get() = true

    override fun drawCompact(c: Canvas, left: RectF, right: RectF, a: Float) {
        val k = kind ?: return
        val s = min(left.height(), ui.dp(20f))
        glyph(c, k, left.left + s / 2, left.centerY(), s, a)
        val p = ui.compact
        val base = p.color
        if (k == Brief.Charging) p.color = GREEN
        tail(ui, c, text, right, a)
        p.color = base
        if (!broad) return
        // The word only when it fits whole
        val word = host.ctx.getString(R.string.b_charge)
        val x = left.left + s + ui.s8
        if (ui.wide(word, p) <= left.right - x) ui.text(c, word, p, x, ui.baseline(p, left.centerY()), left.right - x, a)
    }

    override fun drawBubble(c: Canvas, r: RectF, a: Float) {
        glyph(c, kind ?: return, r.centerX(), r.centerY(), r.width() * 0.5f, a)
    }

    private fun glyph(c: Canvas, k: Brief, cx: Float, cy: Float, s: Float, a: Float) {
        val i = when (k) {
            Brief.Charging, Brief.Unplugged -> Icon.Bolt
            Brief.Silent -> Icon.Mute
            Brief.Vibrate -> Icon.Buzz
            Brief.Ring -> Icon.Bell
            Brief.Audio -> Icon.Headphones
        }
        ui.icon(c, i, cx, cy, s, if (k == Brief.Charging) GREEN else ui.ink, a)
    }

    override fun panelHeight(w: Float) = 0f
    override fun drawPanel(c: Canvas, r: RectF, a: Float) {}
    override fun describe() = text
}

// Dot while camera or mic is busy
class PrivacyScene(host: Host) : Scene(host) {
    override val id = "privacy"
    override val priority = 5
    var cam = false
    var mic = false

    override fun live() = cam || mic
    override fun tab() = false
    override val flat get() = true
    override fun wing() = ui.dp(10f)

    override fun drawCompact(c: Canvas, left: RectF, right: RectF, a: Float) {
        ui.dot(c, right.right - ui.dp(4f), right.centerY(), ui.dp(4f), if (cam) GREEN else MIC, a)
    }

    override fun drawBubble(c: Canvas, r: RectF, a: Float) = ui.dot(c, r.centerX(), r.centerY(), ui.dp(4f), if (cam) GREEN else MIC, a)
    override fun panelHeight(w: Float) = 0f
    override fun drawPanel(c: Canvas, r: RectF, a: Float) {}
    override fun describe() = host.ctx.getString(if (cam) R.string.cd_cam else R.string.cd_mic)

    companion object {
        private val MIC = Color.rgb(255, 159, 10)
    }
}

// Base for activities fed by ongoing notifications
abstract class LiveScene(host: Host, protected val live: Live, private val kind: LiveKind) : Scene(host) {
    protected val tmp = RectF()
    protected val taps = Taps()

    // Taps answer for what the panel drew
    protected var drawn: LiveItem? = null

    override val gapMs get() = 33L
    override val personal get() = live.of(kind, true).isEmpty()
    override fun live() = items().isNotEmpty()

    protected fun items() = live.of(kind, host.locked)
    protected fun item(): LiveItem? = items().lastOrNull()

    // Locked: only the app may be named
    protected fun masked(it: LiveItem) = host.locked && it.secret == Secret.AppOnly

    protected fun begin(): LiveItem? {
        taps.clear()
        return item().also { drawn = it }
    }

    protected fun elapsed(it: LiveItem): Long {
        val now = System.currentTimeMillis()
        return (if (it.countDown) it.whenMs - now else now - it.whenMs).coerceAtLeast(0)
    }

    // A finished countdown stands still
    protected fun ticks(it: LiveItem?) = if (it == null || (it.countDown && elapsed(it) == 0L)) Pace.Still else Pace.Second

    override fun due(panel: Boolean): Long {
        val it = item() ?: return super.due(panel)
        return if (it.countDown) Beat.down(elapsed(it)) else Beat.up(elapsed(it))
    }

    protected fun clockWing(): Float {
        val it = item() ?: return 0f
        return max(ui.wide("00:00", ui.compact), ui.wide(ui.clock(elapsed(it)), ui.compact)) + ui.dp(14f)
    }

    protected fun textWing(s: String) = (ui.wide(s, ui.compact) + ui.dp(SIDE_DP)).coerceIn(ui.dp(40f), ui.dp(110f))

    protected fun icon(c: Canvas, it: LiveItem, r: RectF, a: Float) = ui.art(c, it.icon, r, a, 0.5f)

    protected fun phone(c: Canvas, cx: Float, cy: Float, s: Float, a: Float) = ui.icon(c, Icon.Phone, cx, cy, s, GREEN, a)

    protected fun spin(c: Canvas, cx: Float, cy: Float, r: Float, a: Float) {
        ui.stroke.strokeWidth = ui.dp(3f)
        ui.stroke.color = ui.alpha(ui.ink, a)
        tmp.set(cx - r, cy - r, cx + r, cy + r)
        c.drawArc(tmp, SystemClock.uptimeMillis() % 1200 * 0.3f, 90f, false, ui.stroke)
    }

    // Unknown length: a piece slides along
    protected fun bar(c: Canvas, l: Float, t: Float, r: Float, it: LiveItem, a: Float) {
        val round = ui.dp(2f)
        tmp.set(l, t, r, t + ui.dp(4f))
        ui.fill(c, tmp, round, ui.fillStrong, a)
        if (it.indeterminate) {
            val w = (r - l) * 0.3f
            val at = 0.5f - 0.5f * cos(SystemClock.uptimeMillis() % 1800 / 1800f * 6.2832f)
            tmp.left = l + (r - l - w) * at
            tmp.right = tmp.left + w
        } else tmp.right = l + (r - l) * it.frac
        ui.fill(c, tmp, round, ui.ink, a)
    }

    // Icon, name, detail, value on the right
    protected fun head(c: Canvas, r: RectF, it: LiveItem, detail: String, end: String, endW: Float, a: Float) {
        tmp.set(r.left, r.top, r.left + ui.dp(40f), r.top + ui.dp(40f))
        icon(c, it, tmp, a)
        val tx = tmp.right + ui.s12
        val y = if (detail.isEmpty()) ui.baseline(ui.title, tmp.centerY()) else r.top + ui.dp(17f)
        ui.text(c, it.title, ui.title, tx, y, r.right - tx - endW, a)
        if (end.isNotEmpty()) ui.textEnd(c, end, ui.label, r.right, y, a)
        if (detail.isNotEmpty()) ui.text(c, detail, ui.body, tx, r.top + ui.dp(34f), r.right - tx, a)
    }

    // The app's own actions
    protected fun buttons(c: Canvas, r: RectF, y: Float, it: LiveItem, most: Int, a: Float, lastFilled: Boolean = false, of: Int = min(most, it.labels.size)) {
        val n = min(most, it.labels.size)
        for (i in 0 until n) ui.button(c, taps.slot(ui, i, r, y, i, of), it.labels[i], a, lastFilled && i == n - 1)
    }

    override fun drawBubble(c: Canvas, r: RectF, a: Float) {
        val it = item() ?: return
        tmp.set(r)
        tmp.inset(r.width() * 0.22f, r.height() * 0.22f)
        icon(c, it, tmp, a)
    }

    override fun tap(x: Float, y: Float): Boolean {
        val it = drawn ?: return false
        val act = it.actions.getOrNull(taps.at(ui, x, y))
        if (act == null) { go(it); host.collapse() } else { host.haptic(); fire(act) }
        return true
    }

    override fun tapCompact(): Boolean {
        val it = item() ?: return false
        if (panelHeight(0f) > 0f) return false
        go(it)
        return true
    }

    // Call screens show above the lock themselves
    protected fun go(it: LiveItem) {
        it.intent?.let { p -> host.send(p) }
        if (host.locked && kind != LiveKind.Incoming && kind != LiveKind.Call) host.unlock()
    }

    // Some actions need an unlocked phone
    protected fun fire(act: Notification.Action) {
        if (host.locked && Build.VERSION.SDK_INT >= 31 && act.isAuthenticationRequired) host.unlock() else host.send(act.actionIntent)
    }
}

class IncomingScene(host: Host, live: Live) : LiveScene(host, live, LiveKind.Incoming) {
    override val id = "incoming"
    override val tabIcon get() = Icon.Phone
    override val tabName get() = R.string.tab_call
    override val priority = 96
    override fun card() = item()?.quiet != true
    override fun wing() = textWing(item()?.title.orEmpty())

    // Quiet: phone glyph and caller
    override fun drawCompact(c: Canvas, left: RectF, right: RectF, a: Float) {
        val it = item() ?: return
        val s = min(left.height(), ui.dp(20f))
        phone(c, left.left + s / 2, left.centerY(), s, a)
        tail(ui, c, it.title, right, a)
    }

    override fun drawBubble(c: Canvas, r: RectF, a: Float) = phone(c, r.centerX(), r.centerY(), r.width() * 0.5f, a)
    override fun panelHeight(w: Float) = ui.dp(40f) + if (item()?.labels.isNullOrEmpty()) 0f else ui.s12 + ui.btnH

    override fun drawPanel(c: Canvas, r: RectF, a: Float) {
        val it = begin() ?: return
        head(c, r, it, it.text.ifEmpty { host.ctx.getString(R.string.call_incoming) }, "", 0f, a)
        // The last one answers
        buttons(c, r, r.top + ui.dp(40f) + ui.s12, it, 3, a, lastFilled = true)
    }

    override fun describe() = item()?.let { "${host.ctx.getString(R.string.call_incoming)}: ${it.title}" } ?: ""
}

class CallScene(host: Host, live: Live) : LiveScene(host, live, LiveKind.Call) {
    override val id = "call"
    override val tabIcon get() = Icon.Phone
    override val tabName get() = R.string.tab_call
    override val priority = 60
    override fun pace(panel: Boolean) = ticks(item())
    override fun wing() = clockWing()

    override fun drawCompact(c: Canvas, left: RectF, right: RectF, a: Float) {
        val it = item() ?: return
        val s = min(left.height(), ui.dp(20f))
        phone(c, left.left + s / 2, left.centerY(), s, a)
        val p = ui.compact
        val base = p.color
        p.color = GREEN
        ui.textEnd(c, ui.clock(elapsed(it)), p, right.right, ui.baseline(p, right.centerY()), a)
        p.color = base
    }

    override fun drawBubble(c: Canvas, r: RectF, a: Float) = phone(c, r.centerX(), r.centerY(), r.width() * 0.5f, a)
    override fun panelHeight(w: Float) = ui.dp(40f) + if (item()?.labels.isNullOrEmpty()) 0f else ui.s12 + ui.btnH

    override fun drawPanel(c: Canvas, r: RectF, a: Float) {
        val it = begin() ?: return
        head(c, r, it, it.text, ui.clock(elapsed(it)), ui.dp(70f), a)
        buttons(c, r, r.top + ui.dp(40f) + ui.s12, it, 3, a)
    }

    override fun describe() = item()?.let { "${it.title} ${ui.clock(elapsed(it))}" } ?: ""
}

class ProgressScene(host: Host, live: Live) : LiveScene(host, live, LiveKind.Progress) {
    override val id = "progress"
    override val tabIcon get() = Icon.Download
    override val tabName get() = R.string.tab_progress
    override val priority = 30
    private val rows = ArrayList<LiveItem>()

    override fun pace(panel: Boolean): Pace {
        val all = items()
        for (i in all.size - 1 downTo all.size - (if (panel) count() else min(1, all.size))) if (all[i].indeterminate) return Pace.Frame
        return Pace.Still
    }

    // Newest first, as many as fit
    private fun count() = min(items().size, ((host.room + ui.s8) / ui.dp(48f)).toInt().coerceIn(1, 3))

    override fun drawCompact(c: Canvas, left: RectF, right: RectF, a: Float) {
        val it = item() ?: return
        val s = min(left.height(), ui.dp(24f))
        tmp.set(left.left, left.centerY() - s / 2, left.left + s, left.centerY() + s / 2)
        icon(c, it, tmp, a)
        val r = s / 2 - ui.dp(2f)
        gauge(c, it, right.right - r - ui.dp(2f), right.centerY(), r, a)
    }

    override fun drawBubble(c: Canvas, r: RectF, a: Float) {
        val it = item() ?: return
        gauge(c, it, r.centerX(), r.centerY(), r.width() * 0.28f, a)
    }

    private fun gauge(c: Canvas, it: LiveItem, cx: Float, cy: Float, r: Float, a: Float) =
        if (it.indeterminate) spin(c, cx, cy, r, a) else ui.ring(c, cx, cy, r, ui.dp(3f), it.frac, a)

    override fun panelHeight(w: Float): Float {
        val n = count()
        if (n == 0) return 0f
        return n * ui.dp(48f) - ui.s8 + (if (more()) ui.s4 else 0f) + if (solo()) ui.s12 + ui.btnH else 0f
    }

    // One process has room for more
    private fun more() = items().singleOrNull()?.text?.isNotEmpty() == true
    private fun solo() = items().singleOrNull()?.labels?.isNotEmpty() == true

    override fun drawPanel(c: Canvas, r: RectF, a: Float) {
        taps.clear()
        rows.clear()
        val all = items()
        var y = r.top
        for (i in 0 until count()) {
            val it = all[all.size - 1 - i]
            tmp.set(r.left, y, r.left + ui.dp(32f), y + ui.dp(32f))
            icon(c, it, tmp, a)
            val tx = tmp.right + ui.s12
            ui.text(c, it.title, ui.label, tx, y + ui.dp(14f), r.right - tx - ui.dp(48f), a)
            if (it.percent.isNotEmpty()) ui.textEnd(c, it.percent, ui.small, r.right, y + ui.dp(14f), a)
            bar(c, tx, y + ui.dp(22f), r.right, it, a)
            taps.add(ROW + i, r.left, y, r.right, y + ui.dp(40f))
            rows.add(it)
            y += ui.dp(48f)
        }
        val one = rows.singleOrNull() ?: return
        if (more()) { ui.text(c, one.text, ui.body, r.left + ui.dp(32f) + ui.s12, r.top + ui.dp(42f), r.width() - ui.dp(44f), a); y += ui.s4 }
        if (solo()) buttons(c, r, y - ui.s8 + ui.s12, one, 3, a)
    }

    override fun tap(x: Float, y: Float): Boolean {
        val id = taps.at(ui, x, y)
        val row = rows.getOrNull(id - ROW)
        val act = rows.singleOrNull()?.actions?.getOrNull(id)
        if (row == null && act == null) return false
        host.haptic()
        if (row != null) go(row) else fire(act!!)
        return true
    }

    private companion object {
        const val ROW = 10
    }

    override fun describe() = item()?.let { "${it.title} ${it.percent}".trim() } ?: ""
}

class NavScene(host: Host, live: Live) : LiveScene(host, live, LiveKind.Nav) {
    override val id = "nav"
    override val tabIcon get() = Icon.Nav
    override val tabName get() = R.string.act_nav
    override val priority = 55
    override fun wing() = textWing(item()?.title.orEmpty())

    override fun drawCompact(c: Canvas, left: RectF, right: RectF, a: Float) {
        val it = item() ?: return
        val s = min(left.height(), ui.dp(24f))
        tmp.set(left.left, left.centerY() - s / 2, left.left + s, left.centerY() + s / 2)
        ui.art(c, it.icon, tmp, a, 0.2f)
        tail(ui, c, it.title, right, a)
    }

    override fun panelHeight(w: Float): Float {
        val it = item() ?: return 0f
        return ui.dp(44f) + if (masked(it)) 0f else ui.s12 + ui.btnH
    }

    override fun drawPanel(c: Canvas, r: RectF, a: Float) {
        val it = begin() ?: return
        tmp.set(r.left, r.top, r.left + ui.dp(44f), r.top + ui.dp(44f))
        ui.art(c, it.icon, tmp, a, 0.2f)
        val tx = tmp.right + ui.s12
        val top = if (it.text.isEmpty()) ui.baseline(ui.heading, tmp.centerY()) else r.top + ui.dp(20f)
        ui.text(c, it.title, ui.heading, tx, top, r.right - tx, a)
        if (it.text.isNotEmpty()) ui.text(c, it.text, ui.body, tx, r.top + ui.dp(38f), r.right - tx, a)
        if (masked(it)) return
        val row = r.top + ui.dp(44f) + ui.s12
        val n = 1 + min(1, it.labels.size)
        buttons(c, r, row, it, n - 1, a, of = n)
        ui.button(c, taps.slot(ui, OPEN, r, row, n - 1, n), it.open, a, true)
    }

    override fun tap(x: Float, y: Float): Boolean {
        val it = drawn ?: return false
        val id = taps.at(ui, x, y)
        val act = it.actions.getOrNull(id)
        if (id == Taps.NONE && !masked(it)) return false
        host.haptic()
        if (act != null) { fire(act); return true }
        go(it)
        host.collapse()
        return true
    }

    private companion object {
        const val OPEN = 10
    }

    override fun describe() = item()?.let { if (it.text.isEmpty()) it.title else "${it.title}. ${it.text}" } ?: ""
}

class ClockScene(host: Host, live: Live) : LiveScene(host, live, LiveKind.Clock) {
    override val id = "clock"
    override val priority = 45
    override fun tab() = false
    override val flat get() = true
    override fun pace(panel: Boolean) = if (panel) Pace.Still else ticks(item())
    override fun wing() = clockWing()

    override fun drawCompact(c: Canvas, left: RectF, right: RectF, a: Float) {
        val it = item() ?: return
        val s = min(left.height(), ui.dp(22f))
        tmp.set(left.left, left.centerY() - s / 2, left.left + s, left.centerY() + s / 2)
        icon(c, it, tmp, a)
        ui.textEnd(c, ui.clock(elapsed(it)), ui.compact, right.right, ui.baseline(ui.compact, right.centerY()), a)
    }

    override fun panelHeight(w: Float) = 0f
    override fun drawPanel(c: Canvas, r: RectF, a: Float) {}
    override fun describe() = item()?.let { "${it.title} ${ui.clock(elapsed(it))}" } ?: ""
}

// Android 16 Live Updates from any app
class PromotedScene(host: Host, live: Live) : LiveScene(host, live, LiveKind.Promoted) {
    override val id = "promoted"
    override val priority = 50

    override fun pace(panel: Boolean): Pace {
        val it = item() ?: return Pace.Still
        return when {
            it.indeterminate && (panel || chip(it).isEmpty()) -> Pace.Frame
            clocked(it) -> ticks(it)
            else -> Pace.Still
        }
    }

    private fun clocked(it: LiveItem) = it.short.isEmpty() && it.chrono

    // Chip text, then clock, then percent
    private fun chip(it: LiveItem): String = when {
        it.short.isNotEmpty() -> it.short
        it.chrono -> ui.clock(elapsed(it))
        else -> it.percent
    }

    override fun wing(): Float {
        val it = item() ?: return 0f
        if (clocked(it)) return clockWing()
        val t = chip(it)
        return if (t.isEmpty()) ui.dp(28f) else textWing(t)
    }

    override fun drawCompact(c: Canvas, left: RectF, right: RectF, a: Float) {
        val it = item() ?: return
        val s = min(left.height(), ui.dp(22f))
        tmp.set(left.left, left.centerY() - s / 2, left.left + s, left.centerY() + s / 2)
        icon(c, it, tmp, a)
        val t = chip(it)
        val r = s / 2 - ui.dp(2f)
        if (clocked(it)) ui.textEnd(c, t, ui.compact, right.right, ui.baseline(ui.compact, right.centerY()), a)
        else if (t.isNotEmpty()) tail(ui, c, t, right, a)
        else if (it.indeterminate) spin(c, right.right - r - ui.dp(2f), right.centerY(), r, a)
    }

    override fun drawBubble(c: Canvas, r: RectF, a: Float) {
        val it = item() ?: return
        if (it.percent.isEmpty()) super.drawBubble(c, r, a)
        else ui.ring(c, r.centerX(), r.centerY(), r.width() * 0.28f, ui.dp(3f), it.frac, a)
    }

    private fun barred(it: LiveItem) = it.max > 0 || it.indeterminate

    override fun panelHeight(w: Float): Float {
        val it = item() ?: return 0f
        var h = ui.dp(40f)
        if (barred(it)) h += ui.s12 + ui.dp(4f)
        if (it.labels.isNotEmpty()) h += ui.s12 + ui.btnH
        return h
    }

    override fun drawPanel(c: Canvas, r: RectF, a: Float) {
        val it = begin() ?: return
        val t = chip(it)
        // Running digits must not push the title
        val tw = when { t.isEmpty() -> 0f; clocked(it) -> ui.dp(70f); else -> ui.wide(t, ui.label) + ui.s8 }
        head(c, r, it, it.text, t, tw, a)
        var y = r.top + ui.dp(40f)
        if (barred(it)) {
            y += ui.s12
            bar(c, r.left, y, r.right, it, a)
            y += ui.dp(4f)
        }
        buttons(c, r, y + ui.s12, it, 2, a)
    }

    override fun describe() = item()?.let { listOf(it.title, it.text, chip(it)).filter { s -> s.isNotEmpty() }.joinToString(". ") } ?: ""
}
