package io.github.odlaver.tepi.scene

import android.content.Intent
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Typeface
import android.text.StaticLayout
import android.text.TextPaint
import io.github.odlaver.tepi.AgentAsk
import io.github.odlaver.tepi.AgentRun
import io.github.odlaver.tepi.Block
import io.github.odlaver.tepi.Confirm
import io.github.odlaver.tepi.Icon
import io.github.odlaver.tepi.Pc
import io.github.odlaver.tepi.R
import io.github.odlaver.tepi.Request

// Permission request from a laptop agent
class AgentScene(host: Host, private val pc: Pc) : Scene(host) {
    override val id = "agent"
    override val priority = 100
    private val taps = Taps()
    private val tmp = RectF()
    private val mono = TextPaint(Paint.ANTI_ALIAS_FLAG).apply { typeface = Typeface.MONOSPACE }
    private val block = Block(4)

    // Texts of the request on screen
    private var ask: AgentAsk? = null
    private var count = 0
    private var title = ""
    private var meta = ""
    private var flags = ""

    override fun live() = pc.asks.isNotEmpty()
    override fun card() = true

    override fun drawCompact(c: Canvas, left: RectF, right: RectF, a: Float) {}

    private fun load(): AgentAsk? {
        val all = pc.asks
        val it = all.firstOrNull()
        if (it === ask && all.size == count) return it
        ask = it
        count = all.size
        if (it == null) return null
        title = host.ctx.getString(R.string.agent_asks, it.agent, it.tool) + if (count > 1) "  +${count - 1}" else ""
        meta = listOf(it.project, it.note).filter { s -> s.isNotEmpty() }.joinToString(" · ")
        flags = it.flags.joinToString(" · ")
        return it
    }

    // Follows the current theme and font size
    private fun body(ask: AgentAsk, w: Float): StaticLayout {
        mono.color = ui.bodyInk.color
        mono.textSize = ui.sp(11f)
        return block.of(ask.key.ifEmpty { ask.detail }, mono, (w - ui.s24).toInt())
    }

    override fun panelHeight(w: Float): Float {
        val it = load() ?: return 0f
        if (host.locked) return ui.dp(36f)
        return ui.dp(36f) + ui.s12 + body(it, w).height + ui.s20 + (if (flags.isEmpty()) 0f else ui.dp(16f)) + ui.s12 + ui.btnH
    }

    override fun drawPanel(c: Canvas, r: RectF, a: Float) {
        taps.clear()
        val it = load() ?: return
        tmp.set(r.left, r.top, r.left + ui.dp(36f), r.top + ui.dp(36f))
        ui.fill(c, tmp, ui.dp(18f), ui.fill, a)
        ui.icon(c, Icon.Laptop, tmp.centerX(), tmp.centerY(), ui.dp(18f), ui.ink, a)
        val tx = tmp.right + ui.s12
        if (host.locked) {
            ui.text(c, host.ctx.getString(R.string.agent_locked), ui.title, tx, ui.baseline(ui.title, tmp.centerY()), r.right - tx, a)
            return
        }
        ui.text(c, title, ui.title, tx, r.top + ui.dp(15f), r.right - tx, a)
        ui.text(c, meta, ui.body, tx, r.top + ui.dp(32f), r.right - tx, a)
        var y = r.top + ui.dp(36f) + ui.s12
        val l = body(it, r.width())
        tmp.set(r.left, y, r.right, y + l.height + ui.s20)
        ui.fill(c, tmp, ui.dp(10f), ui.fill, a)
        l.drawAt(c, r.left + ui.s12, y + ui.dp(10f), a)
        y = tmp.bottom
        if (flags.isNotEmpty()) { ui.text(c, flags, ui.small, r.left, y + ui.dp(13f), r.width(), a); y += ui.dp(16f) }
        y += ui.s12
        ui.button(c, taps.slot(ui, DENY, r, y, 0, 2), host.ctx.getString(R.string.deny), a, false, Icon.Close)
        // Nobody allows what the card cannot show
        val whole = it.brief && l.getEllipsisCount(l.lineCount - 1) == 0
        val go = taps.slot(ui, if (whole) ALLOW else READ, r, y, 1, 2)
        if (whole) ui.button(c, go, host.ctx.getString(R.string.allow), a, true, Icon.Check)
        else ui.button(c, go, host.ctx.getString(R.string.request_read), a, true, Icon.Eye)
    }

    override fun tap(x: Float, y: Float): Boolean {
        val it = load() ?: return false
        if (host.locked) { host.unlock(); return true }
        val id = taps.at(ui, x, y)
        if (id == Taps.NONE) return false
        host.haptic()
        when (id) {
            DENY -> pc.decide(it.id, "deny")
            READ -> host.open(Intent(host.ctx, Request::class.java).putExtra(Confirm.ID, it.id))
            else -> host.open(Intent(host.ctx, Confirm::class.java).putExtra(Confirm.ID, it.id).putExtra(Confirm.WHAT, it.key).addFlags(Intent.FLAG_ACTIVITY_CLEAR_TASK))
        }
        return true
    }

    // Swipe up: answer at the terminal instead
    override fun dismiss() {}

    override fun describe(): String {
        val it = load() ?: return ""
        return if (host.locked) host.ctx.getString(R.string.agent_locked) else "$title. ${it.key}"
    }

    private companion object {
        const val DENY = 0
        const val ALLOW = 1
        const val READ = 2
    }
}

// Agent sessions on Home
class AgentRow(private val host: Host, private val pc: Pc) : HomeRow {
    private var from: List<AgentRun>? = null
    private var online = false
    private var label = ""
    private var value = ""

    override val spare get() = 1
    override fun personal() = true

    // Only a paired laptop reports sessions
    override fun visible() = pc.runs.isNotEmpty()
    override fun height(w: Float) = host.ui.dp(PAIR)
    override fun draw(c: Canvas, r: RectF, a: Float) {
        val ui = host.ui
        val runs = pc.runs
        if (runs.isEmpty()) return
        if (runs !== from || pc.online != online) {
            from = runs
            online = pc.online
            val busy = runs.firstOrNull { it.state == "working" || it.state == "waiting" } ?: runs.first()
            label = host.ctx.getString(R.string.agents_n, runs.size) + if (online) "" else " · " + host.ctx.getString(R.string.offline)
            value = if (busy.activity.isEmpty()) busy.project else "${busy.project} · ${busy.activity}"
        }
        ui.text(c, label, ui.body, r.left, r.top + ui.dp(12f), r.width(), a)
        ui.text(c, value, ui.label, r.left, r.top + ui.dp(30f), r.width(), a)
    }
}
