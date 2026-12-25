package io.github.odlaver.tepi.scene

import android.content.ClipData
import android.content.ClipboardManager
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import android.os.Handler
import android.os.Looper
import android.text.StaticLayout
import android.text.TextPaint
import io.github.odlaver.tepi.Block
import io.github.odlaver.tepi.Icon
import io.github.odlaver.tepi.R

// Translation result as a card
class TranslateScene(host: Host) : Scene(host) {
    override val id = "translate"
    override val personal = true
    override val priority = 88
    private val main = Handler(Looper.getMainLooper())
    private var head = ""
    private var result: String? = null
    private val taps = Taps()
    private val paint = TextPaint(Paint.ANTI_ALIAS_FLAG)
    private val block = Block(8)
    private val end = Runnable { result = null; host.refresh() }

    fun show(src: String, out: String, langs: String) {
        head = "$langs · ${src.take(120).replace('\n', ' ')}"
        result = out
        main.removeCallbacks(end)
        main.postDelayed(end, 25_000)
        host.refresh()
    }

    override fun live() = result != null
    override fun card() = true
    override fun dismiss() { result = null }
    override fun drawCompact(c: Canvas, left: RectF, right: RectF, a: Float) {}

    // Follows the current theme and font size
    private fun body(s: String, w: Float): StaticLayout {
        paint.color = ui.bodyInk.color
        paint.textSize = ui.sp(13f)
        return block.of(s, paint, w.toInt())
    }

    override fun panelHeight(w: Float): Float {
        val out = result ?: return 0f
        return ui.dp(18f) + ui.s8 + body(out, w).height + ui.s12 + ui.btnH
    }

    override fun drawPanel(c: Canvas, r: RectF, a: Float) {
        taps.clear()
        val out = result ?: return
        ui.icon(c, Icon.Globe, r.left + ui.dp(9f), r.top + ui.dp(9f), ui.dp(16f), ui.sub, a)
        ui.text(c, head, ui.body, r.left + ui.dp(24f), r.top + ui.dp(13f), r.width() - ui.dp(24f), a)
        val l = body(out, r.width())
        val top = r.top + ui.dp(18f) + ui.s8
        l.drawAt(c, r.left, top, a)
        val y = top + l.height + ui.s12
        ui.button(c, taps.slot(ui, COPY, r, y, 0, 2), host.ctx.getString(R.string.copy), a, true, Icon.Copy)
        ui.button(c, taps.slot(ui, CLOSE, r, y, 1, 2), host.ctx.getString(R.string.close), a, false, Icon.Close)
    }

    override fun tap(x: Float, y: Float): Boolean {
        val id = taps.at(ui, x, y)
        if (id == Taps.NONE) return false
        host.haptic()
        if (id == COPY) host.ctx.getSystemService(ClipboardManager::class.java).setPrimaryClip(ClipData.newPlainText("Tepi", result.orEmpty()))
        result = null
        host.refresh()
        return true
    }

    override fun describe() = result.orEmpty()

    private companion object {
        const val COPY = 0
        const val CLOSE = 1
    }
}
