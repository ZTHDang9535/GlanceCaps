package io.github.odlaver.tepi.scene

import android.graphics.Canvas
import android.graphics.RectF
import android.text.format.Formatter
import io.github.odlaver.tepi.Icon
import io.github.odlaver.tepi.Move
import io.github.odlaver.tepi.Pace
import io.github.odlaver.tepi.Pc
import io.github.odlaver.tepi.R
import io.github.odlaver.tepi.Shelf
import io.github.odlaver.tepi.ShelfItem
import io.github.odlaver.tepi.Thumbs
import io.github.odlaver.tepi.Words
import io.github.odlaver.tepi.icon
import kotlin.math.abs
import kotlin.math.min

// What the shelf asks of the service
class ShelfActs(
    val pick: (ShelfItem) -> Unit,
    val share: (ShelfItem) -> Unit,
    val push: (ShelfItem) -> Unit,
    val send: () -> Unit,
    val link: () -> Unit,
    val all: () -> Unit,
)

// Files on their way, then arrived
class ShelfScene(host: Host, private val shelf: Shelf, private val pc: Pc, private val acts: ShelfActs) : TabScene(host) {
    override val id = "shelf"
    override val personal = true
    override val priority = 35

    private var from: List<ShelfItem>? = null
    private var lines: List<Line> = emptyList()
    private var linked = false
    private val thumbs = Thumbs(host.ctx, ui.dp(TILE_DP).toInt()) { host.refresh() }

    // Rows that fit now
    private var moving: List<Move> = emptyList()
    private var kept = 0
    private var more = ""
    private var moreFor = 0

    // Amount texts change with every chunk
    private class Told(var at: Long = -1L, var state: Move.State? = null, var text: String = "")
    private val told = HashMap<Move, Told>()

    override fun live() = pc.moves.current != null
    override fun pace(panel: Boolean) = if (live()) Pace.Second else Pace.Still
    override fun due(panel: Boolean): Long {
        val m = pc.moves.current ?: return 1000L
        return if (abs(m.frac - m.drawn) > 0.003f) 33L else 250L
    }

    private fun size(bytes: Long) = Formatter.formatShortFileSize(host.ctx, bytes)

    private fun load() {
        val on = pc.linked
        val list = shelf.all()
        if (list === from && on == linked) return
        from = list
        linked = on
        lines = list.take(ITEMS).map { Line(it.text?.trim()?.take(LONG)?.replace('\n', ' ') ?: it.name ?: "file", shelf.about(it)) }
    }

    private fun plan() {
        load()
        val list = pc.moves.list
        var left = host.room - top - ui.s8 - ui.btnH
        val n = min(min(list.size, MOVES), (left / ui.dp(MOVE_DP)).toInt())
        moving = if (n == list.size) list else list.take(n)
        left -= n * ui.dp(MOVE_DP)
        if (list.size > n) left -= ui.dp(MORE_DP)
        kept = min(lines.size, (left / ui.dp(ITEM_DP)).toInt().coerceAtLeast(if (n == 0) 1 else 0))
        val hidden = list.size - n
        if (hidden != moreFor) { moreFor = hidden; more = host.ctx.resources.getQuantityString(R.plurals.moves_more, hidden, hidden) }
        if (told.size > list.size) told.keys.retainAll(list.toSet())
    }

    private val bare get() = lines.isEmpty() && moving.isEmpty()

    override fun panelHeight(w: Float): Float {
        plan()
        val rows = moving.size * ui.dp(MOVE_DP) + (if (moreFor > 0) ui.dp(MORE_DP) else 0f) + kept * ui.dp(ITEM_DP)
        return top + (if (bare) ui.dp(40f) else rows) + ui.s8 + ui.btnH
    }

    override fun drawPanel(c: Canvas, r: RectF, a: Float) {
        plan()
        taps.clear()
        val state = if (!linked) "" else host.ctx.getString(if (pc.online) R.string.laptop_here else R.string.laptop_away)
        var y = head(c, r, Icon.Shelf, host.ctx.getString(R.string.shelf), state, a)
        if (bare) { empty(c, r, y, if (linked) R.string.shelf_none else R.string.shelf_none_alone, a); y += ui.dp(40f) }
        for (i in moving.indices) { move(c, r, y, moving[i], i, a); y += ui.dp(MOVE_DP) }
        if (moreFor > 0) { ui.text(c, more, ui.body, r.left + ui.dp(TILE_DP) + ui.s12, y + ui.dp(12f), r.width(), a); y += ui.dp(MORE_DP) }
        for (i in 0 until kept) { row(c, r, y, i, a); y += ui.dp(ITEM_DP) }
        y += ui.s8
        if (linked) chip(c, r, y, SEND, R.string.shelf_send, Icon.Send, true, a, 0, 2)
        else chip(c, r, y, LINK, R.string.shelf_link, Icon.Laptop, true, a, 0, 2)
        chip(c, r, y, ALL, R.string.see_all, Icon.Tasks, false, a, 1, 2)
    }

    private fun tile(c: Canvas, r: RectF, y: Float, icon: Icon, item: ShelfItem?, a: Float) {
        val s = ui.dp(TILE_DP)
        tmp.set(r.left, y + ui.s4, r.left + s, y + ui.s4 + s)
        val pic = item?.let { thumbs.of(it, shelf.uriOf(it)) }
        if (pic != null) { ui.art(c, pic, tmp, a, 0.27f); return }
        ui.fill(c, tmp, ui.dp(10f), ui.fill, a)
        ui.icon(c, icon, tmp.centerX(), tmp.centerY(), ui.dp(18f), ui.ink, a)
    }

    // Round button; i counts from the right
    private fun end(c: Canvas, r: RectF, y: Float, i: Int, icon: Icon, id: Int, a: Float) {
        val d = ui.dp(34f)
        val x = r.right - i * (d + ui.s8)
        val b = taps.add(id, x - d, y + ui.dp(6f), x, y + ui.dp(6f) + d)
        ui.fill(c, b, d / 2, ui.fill, a)
        ui.icon(c, icon, b.centerX(), b.centerY(), ui.dp(16f), ui.ink, a)
    }

    private fun words(c: Canvas, r: RectF, y: Float, title: String, detail: String, ends: Int, a: Float) {
        val x = r.left + ui.dp(TILE_DP) + ui.s12
        val w = r.right - x - ends * ui.dp(42f)
        ui.text(c, title, ui.label, x, y + ui.dp(18f), w, a)
        ui.text(c, detail, ui.body, x, y + ui.dp(34f), w, a)
    }

    private fun row(c: Canvas, r: RectF, y: Float, i: Int, a: Float) {
        val it = from!![i]
        tile(c, r, y, it.icon(), it, a)
        var ends = 0
        when {
            it.isText -> end(c, r, y, ends++, Icon.Copy, ACT * i, a)
            it.opens -> {
                end(c, r, y, ends++, Icon.Share, ACT * i + 1, a)
                if (linked && it.way != ShelfItem.IN) end(c, r, y, ends++, Icon.Send, ACT * i + 2, a)
            }
        }
        words(c, r, y, lines[i].title, lines[i].detail, ends, a)
        if (it.opens || it.isText) taps.add(ACT * i, r.left, y, r.right - ends * ui.dp(42f), y + ui.dp(ITEM_DP))
    }

    private fun move(c: Canvas, r: RectF, y: Float, m: Move, i: Int, a: Float) {
        tile(c, r, y, if (m.sending) Icon.Up else Icon.Down, null, a)
        var ends = 0
        end(c, r, y, ends++, Icon.Close, MOVE + ACT * i, a)
        if (m.state == Move.State.Failed && m.again != null) end(c, r, y, ends++, Icon.Retry, MOVE + ACT * i + 1, a)
        words(c, r, y, m.name, amount(m), ends, a)
        if (m.state == Move.State.Failed) return
        m.drawn += (m.frac - m.drawn) * 0.25f
        val x = r.left + ui.dp(TILE_DP) + ui.s12
        // Waiting: the bar keeps its place, greyed
        bar(c, x, y + ui.dp(44f), r.right - ends * ui.dp(42f), m.drawn, if (m.busy) ui.accent else ui.sub, a)
    }

    private fun bar(c: Canvas, l: Float, t: Float, r: Float, k: Float, color: Int, a: Float) {
        val h = ui.dp(4f)
        tmp.set(l, t, r, t + h)
        ui.fill(c, tmp, h / 2, ui.fillStrong, a)
        if (k <= 0.005f) return
        tmp.right = l + ((r - l) * k).coerceAtLeast(h)
        ui.fill(c, tmp, h / 2, color, a)
    }

    private fun amount(m: Move): String {
        val t = told.getOrPut(m) { Told() }
        if (t.state == m.state && t.at == m.sent) return t.text
        t.state = m.state
        t.at = m.sent
        t.text = when (m.state) {
            Move.State.Running -> host.ctx.getString(R.string.move_amount, size(m.sent), size(m.size))
            Move.State.Queued -> host.ctx.getString(R.string.move_queued, size(m.size))
            Move.State.Paused -> host.ctx.getString(R.string.move_paused)
            Move.State.Failed -> host.ctx.getString(m.why)
        }
        return t.text
    }

    override fun wing() = ui.dp(34f)

    override fun drawCompact(c: Canvas, left: RectF, right: RectF, a: Float) {
        val m = pc.moves.current ?: return
        val s = min(left.height(), ui.dp(20f))
        ui.icon(c, if (m.sending) Icon.Up else Icon.Down, left.left + s / 2, left.centerY(), s, ui.ink, a)
        val d = min(right.height(), ui.dp(22f)) / 2 - ui.dp(1.5f)
        gauge(c, m, right.right - d - ui.dp(1.5f), right.centerY(), d, a)
    }

    override fun drawBubble(c: Canvas, r: RectF, a: Float) {
        gauge(c, pc.moves.current ?: return, r.centerX(), r.centerY(), r.width() * 0.28f, a)
    }

    private fun gauge(c: Canvas, m: Move, cx: Float, cy: Float, d: Float, a: Float) {
        m.drawn += (m.frac - m.drawn) * 0.35f
        ui.ring(c, cx, cy, d, ui.dp(3f), m.drawn, a)
    }

    override fun hit(id: Int) {
        when (id) {
            SEND -> { acts.send(); host.collapse() }
            LINK -> { acts.link(); host.collapse() }
            ALL -> { acts.all(); host.collapse() }
            else -> if (id >= MOVE) {
                val m = moving.getOrNull((id - MOVE) / ACT) ?: return
                if (id % ACT == 0) pc.moves.drop(m) else m.again?.invoke()
            } else {
                val item = from?.getOrNull(id / ACT) ?: return
                when (id % ACT) { 0 -> acts.pick(item); 1 -> acts.share(item); else -> acts.push(item) }
            }
        }
    }

    override fun describe(): String {
        val m = pc.moves.current ?: return host.ctx.getString(R.string.shelf)
        return host.ctx.getString(if (m.sending) R.string.move_sending else R.string.move_receiving, m.name, (m.frac * 100).toInt())
    }

    private companion object {
        const val LONG = 120
        const val TILE_DP = 38f
        const val ITEM_DP = 48f
        const val MOVE_DP = 58f
        const val MORE_DP = 20f
        const val ITEMS = 4
        const val MOVES = 3
        const val ACT = 10
        const val MOVE = 1000
        const val SEND = 2000
        const val LINK = 2001
        const val ALL = 2002
    }
}
