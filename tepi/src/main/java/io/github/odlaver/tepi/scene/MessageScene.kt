package io.github.odlaver.tepi.scene

import android.app.Notification
import android.app.PendingIntent
import android.app.RemoteInput
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.RectF
import android.os.Bundle
import io.github.odlaver.tepi.Block
import io.github.odlaver.tepi.Icon
import io.github.odlaver.tepi.Pace
import io.github.odlaver.tepi.R
import io.github.odlaver.tepi.Stay
import io.github.odlaver.tepi.Words
import kotlin.math.max
import kotlin.math.min

class Message(
    val key: String,
    val title: String,
    val text: String,
    val icon: Bitmap?,
    val intent: PendingIntent?,
    val reply: Notification.Action? = null,
    actions: List<Notification.Action> = emptyList(),
    val app: String = "",
    val appIcon: Bitmap? = null,
    val at: Long = System.currentTimeMillis(),
    // Android shows the pop-up itself
    val quiet: Boolean = false,
) : Card() {
    val actions = actions.filter { it.actionIntent != null && !it.title.isNullOrBlank() }.take(2)
    val labels = this.actions.map { it.title.toString() }
}

// Incoming messages as a card, stacked
class MessageScene(host: Host) : Scene(host) {
    override val id = "message"
    override val priority = 90
    override val tabIcon get() = Icon.Chat
    override val tabName get() = R.string.tab_message

    private val queue = ArrayList<Message>()
    private var active: Message? = null
    private var shown = false
    private var replying = false

    // Read elsewhere while on screen
    private var left: String? = null

    // Quiet message opened by the user
    private var held = false
    private val stay = Stay { active?.let { end(it) } }

    private val tmp = RectF()
    private val taps = Taps()
    private val block = Block(2)

    // Line above the title
    private var metaFor: Message? = null
    private var metaAge = 0L
    private var metaText = ""
    private var moreFor = 0
    private var moreText = ""

    fun show(m: Message) {
        if (left == m.key) left = null
        // Same chat: the newer one stays
        queue.removeAll { it.key == m.key || (it.app == m.app && it.title == m.title) }
        queue.add(0, m)
        while (queue.size > MAX) queue.removeAt(queue.size - 1)
        host.refresh()
    }

    // Read elsewhere: waiting ones leave
    fun gone(key: String) {
        if (shown && active?.key == key) left = key
        else if (queue.removeAll { it.key == key }) host.refresh()
    }

    // Newest first, timed from its turn
    private fun lead(): Message? {
        if (!shown) left?.let { k -> left = null; queue.removeAll { it.key == k } }
        // The one being answered never expires
        while (!replying && queue.isNotEmpty() && queue[0].stale()) queue.removeAt(0)
        val m = queue.firstOrNull()
        if (m !== active) {
            active = m
            held = false
            if (shown) m?.look(true)
            arm()
        }
        return m
    }

    private fun arm() {
        val m = active
        if (m == null || replying || held) stay.clear() else stay.set(if (m.quiet) QUIET_MS else SHOW_MS)
    }

    private fun hold(on: Boolean) {
        if (held == on) return
        held = on
        arm()
    }

    private fun end(m: Message) {
        queue.remove(m)
        host.refresh()
    }

    override fun live() = lead() != null
    override fun card() = active?.quiet != true
    override fun dismiss() { active?.let { end(it) } }
    override fun touched() = arm()
    override fun pace(panel: Boolean) = if (panel) Pace.Minute else Pace.Still

    override fun seen(on: Boolean) {
        shown = on
        active?.look(on)
        stay.seen(on)
    }

    // Locked: only the app may be named
    private fun masked(m: Message) = host.locked && m.app.isNotEmpty()
    private fun face(m: Message) = if (masked(m)) m.appIcon else m.icon

    // Quiet: avatar left, app right
    override fun drawCompact(c: Canvas, left: RectF, right: RectF, a: Float) {
        hold(false)
        val m = active ?: return
        val s = min(left.height(), ui.dp(22f))
        tmp.set(left.left, left.centerY() - s / 2, left.left + s, left.centerY() + s / 2)
        ui.art(c, face(m), tmp, a, 0.5f)
        if (!m.quiet || m.appIcon == null || m.appIcon === face(m)) return
        val b = min(right.height(), ui.dp(18f))
        tmp.set(right.right - b, right.centerY() - b / 2, right.right, right.centerY() + b / 2)
        ui.art(c, m.appIcon, tmp, a, 0.5f)
    }

    override fun drawBubble(c: Canvas, r: RectF, a: Float) {
        hold(false)
        val m = active ?: return
        tmp.set(r)
        tmp.inset(r.width() * 0.22f, r.height() * 0.22f)
        ui.art(c, face(m), tmp, a, 0.5f)
    }

    private fun body(m: Message, w: Float) = block.of(m.text, ui.bodyInk, w.toInt())

    override fun panelHeight(w: Float): Float {
        val m = active ?: return 0f
        if (masked(m)) return ui.dp(40f)
        val textH = if (m.text.isEmpty()) 0f else body(m, w - ui.dp(40f) - ui.s12).height.toFloat()
        val h = max(ui.dp(40f), ui.dp(14f) + ui.title.fontSpacing + textH)
        return if (m.reply == null && m.labels.isEmpty()) h else h + ui.s12 + ui.dp(32f)
    }

    // "now", "3 min", "09:41"
    private fun meta(m: Message): String {
        val age = (System.currentTimeMillis() - m.at) / 60_000L
        if (m === metaFor && age == metaAge) return metaText
        metaFor = m
        metaAge = age
        val ago = when {
            age < 1 -> host.ctx.getString(R.string.just_now)
            age < 60 -> host.ctx.getString(R.string.mins_ago, age)
            else -> Words.time(m.at, host.ctx)
        }
        metaText = if (m.app.isEmpty()) ago else "${m.app} · $ago"
        return metaText
    }

    // Messages waiting behind this one
    private fun more(): String {
        val n = queue.size - 1
        if (n != moreFor) {
            moreFor = n
            moreText = if (n > 0) host.ctx.getString(R.string.n_more, n) else ""
        }
        return moreText
    }

    override fun drawPanel(c: Canvas, r: RectF, a: Float) {
        taps.clear()
        val m = active ?: return
        if (m.quiet) hold(true)
        val icon = ui.dp(40f)
        tmp.set(r.left, r.top, r.left + icon, r.top + icon)
        ui.art(c, face(m), tmp, a, 0.5f)
        // App badge, only on a person's avatar
        if (m.appIcon != null && m.appIcon !== face(m)) {
            val bs = ui.dp(16f)
            val bx = tmp.right - bs + ui.dp(3f)
            val by = tmp.bottom - bs + ui.dp(3f)
            ui.dot(c, bx + bs / 2, by + bs / 2, bs / 2 + ui.dp(2f), ui.surface, a)
            tmp.set(bx, by, bx + bs, by + bs)
            ui.art(c, m.appIcon, tmp, a, 0.5f)
        }
        val tx = r.left + icon + ui.s12
        val tw = r.right - tx
        // App and time, others counted right
        val more = more()
        ui.text(c, meta(m), ui.small, tx, r.top + ui.dp(10f), tw - (if (more.isEmpty()) 0f else ui.wide(more, ui.small) + ui.s8), a)
        if (more.isNotEmpty()) ui.textEnd(c, more, ui.small, r.right, r.top + ui.dp(10f), a)
        val top = r.top + ui.dp(14f)
        if (masked(m)) {
            ui.text(c, host.ctx.getString(R.string.new_message), ui.title, tx, top - ui.title.ascent(), tw, a)
            taps.add(BODY, r.left, r.top, r.right, r.top + icon)
            return
        }
        ui.text(c, m.title, ui.title, tx, top - ui.title.ascent(), tw, a)
        var bottom = top + ui.title.fontSpacing
        if (m.text.isNotEmpty()) {
            val l = body(m, tw)
            l.drawAt(c, tx, bottom, a)
            bottom += l.height
        }
        bottom = max(r.top + icon, bottom)
        taps.add(BODY, r.left, r.top, r.right, bottom)
        val y = bottom + ui.s12
        var x = tx
        if (m.reply != null) x = chip(c, x, y, r.right, REPLY, host.ctx.getString(R.string.reply), true, a)
        for (i in m.labels.indices) x = chip(c, x, y, r.right, i, m.labels[i], false, a)
    }

    // Returns where the next one starts
    private fun chip(c: Canvas, x: Float, y: Float, right: Float, id: Int, text: String, primary: Boolean, a: Float): Float {
        val w = ui.wide(text, if (primary) ui.labelDark else ui.label) + ui.s24 + if (primary) ui.iconS + ui.dp(6f) else 0f
        if (x + w > right) return x
        ui.button(c, taps.add(id, x, y, x + w, y + ui.dp(32f)), text, a, primary, if (primary) Icon.Reply else null)
        return x + w + ui.s8
    }

    override fun tap(x: Float, y: Float): Boolean {
        val m = active ?: return false
        val id = taps.at(ui, x, y)
        if (id == Taps.NONE) return false
        if (id == BODY) {
            m.intent?.let { host.send(it) }
            if (host.locked) host.unlock()
            end(m)
            return true
        }
        host.haptic()
        if (id == REPLY) { m.reply?.let { reply(m, it) }; return true }
        m.actions.getOrNull(id)?.let { host.send(it.actionIntent) }
        end(m)
        return true
    }

    private fun reply(m: Message, action: Notification.Action) {
        replying = true
        arm()
        host.input(host.ctx.getString(R.string.reply_to, m.title)) { text ->
            replying = false
            if (text.isNotBlank()) {
                val inputs = action.remoteInputs ?: emptyArray()
                val data = Bundle()
                for (ri in inputs) data.putCharSequence(ri.resultKey, text)
                val intent = Intent()
                RemoteInput.addResultsToIntent(inputs, intent, data)
                try { action.actionIntent.send(host.ctx, 0, intent) } catch (_: Exception) { }
                // A newer message may be in front
                queue.remove(m)
            }
            arm()
            host.refresh()
        }
    }

    override fun describe(): String {
        val m = active ?: return ""
        if (masked(m)) return "${m.app}. ${host.ctx.getString(R.string.new_message)}"
        return if (m.text.isEmpty()) m.title else "${m.title}. ${m.text}"
    }

    private companion object {
        const val SHOW_MS = 5500L
        const val QUIET_MS = 4000L
        const val MAX = 5
        const val REPLY = 100
        const val BODY = 101
    }
}
