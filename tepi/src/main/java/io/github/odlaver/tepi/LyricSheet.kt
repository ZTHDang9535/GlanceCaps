package io.github.odlaver.tepi

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Typeface
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.text.Layout
import android.text.StaticLayout
import android.text.TextPaint
import android.text.TextUtils
import java.util.concurrent.Executors
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sqrt

// Previous, current, and following lines
class LyricSheet(context: Context) {
    private val density = context.resources.displayMetrics.density
    // Huge system fonts: one word per row
    private val scale = density * min(context.resources.configuration.fontScale, Ui.MAX_FONT)

    // Rows cut once, off main thread
    private class Cell(val rows: Array<String>, val x: FloatArray, val w: FloatArray, val base: FloatArray, val top: FloatArray, val y: Float, val height: Float)

    private val paint = TextPaint(Paint.ANTI_ALIAS_FLAG or Paint.SUBPIXEL_TEXT_FLAG).apply {
        typeface = if (Build.VERSION.SDK_INT >= 28) Typeface.create(Typeface.DEFAULT, 600, false) else Typeface.DEFAULT
        color = Color.WHITE
    }
    private val dots = Paint(Paint.ANTI_ALIAS_FLAG)
    private val main = Handler(Looper.getMainLooper())
    private var cells: Array<Cell> = emptyArray()
    private var lines: List<LyricLine> = emptyList()
    private var made = 0
    private var gap = 14f * density
    private var rowH = 0f
    private var width = 0
    private var center = false
    private var maxRows = 3
    private var current = -1
    private val scroll = Spring(0f, 0.3f, SCROLL.k, SCROLL.c)
    private val dot = Spring(0f, 0.01f, 900f, 60f)
    private val dim = Spring(1f, 0.004f, 120f, 22f)

    // Shade for text over a wallpaper
    private var cloud: Cloud? = null

    // Layouts are ready to draw
    var onReady: () -> Unit = {}
    val ready get() = cells.isNotEmpty()

    // No springs: minimal motion or system setting
    var still = false

    fun style(sizeSp: Float, gapDp: Float, rows: Int, centered: Boolean, color: Int, shadow: Boolean) {
        val size = sizeSp * scale
        val g = gapDp * density
        paint.color = color
        dots.color = color
        val pale = Color.luminance(color) < 0.3f
        if (shadow) paint.setShadowLayer(10f * density, 0f, 0f, if (pale) Color.argb(128, 255, 255, 255) else Color.argb(102, 0, 0, 0)) else paint.clearShadowLayer()
        if (size == paint.textSize && g == gap && rows == maxRows && centered == center) return
        paint.textSize = size
        gap = g
        maxRows = rows
        center = centered
        rowH = (paint.fontMetrics.descent - paint.fontMetrics.ascent) * SPACING
        build()
    }

    fun shade(color: Int, strength: Float) {
        val c = cloud ?: Cloud(density).also { cloud = it }
        c.tint(color, strength)
    }

    fun width(px: Float) {
        val w = max(1, px.toInt())
        if (w == width) return
        width = w
        build()
    }

    fun song(s: SongLyrics?) {
        lines = s?.lines.orEmpty()
        current = -1
        dim.snap(1f)
        dot.snap(0f)
        build()
    }

    private fun build() {
        val token = ++made
        cells = emptyArray()
        val list = lines
        val w = width
        if (list.isEmpty() || w <= 1 || paint.textSize <= 1f) return
        val p = TextPaint(paint)
        val space = gap
        val rows = maxRows
        val mid = center
        val empty = rowH
        worker.execute {
            var y = 0f
            val out = Array(list.size) { i ->
                cut(list[i].text, p, w, rows, mid, y, empty).also { y += it.height + space }
            }
            main.post {
                if (token != made) return@post
                cells = out
                scroll.snap(goal(current))
                onReady()
            }
        }
    }

    // Same value as the API 29 name
    @SuppressLint("WrongConstant")
    private fun cut(text: String, p: TextPaint, w: Int, rows: Int, mid: Boolean, y: Float, empty: Float): Cell {
        if (text.isBlank()) return Cell(emptyArray(), FloatArray(0), FloatArray(0), FloatArray(0), FloatArray(0), y, empty)
        val sl = StaticLayout.Builder.obtain(text, 0, text.length, p, w)
            .setAlignment(if (mid) Layout.Alignment.ALIGN_CENTER else Layout.Alignment.ALIGN_NORMAL)
            .setLineSpacing(0f, SPACING).setIncludePad(false)
            .setBreakStrategy(Layout.BREAK_STRATEGY_BALANCED)
            .setMaxLines(rows).setEllipsize(TextUtils.TruncateAt.END).build()
        val n = sl.lineCount
        val parts = Array(n) { r ->
            val from = sl.getLineStart(r)
            val lost = sl.getEllipsisCount(r)
            if (lost > 0) text.substring(from, from + sl.getEllipsisStart(r)).trimEnd() + "\u2026" else text.substring(from, sl.getLineVisibleEnd(r))
        }
        return Cell(
            parts, FloatArray(n) { sl.getLineLeft(it) }, FloatArray(n) { p.measureText(parts[it]) },
            FloatArray(n) { sl.getLineBaseline(it).toFloat() }, FloatArray(n) { sl.getLineTop(it).toFloat() }, y, sl.height.toFloat(),
        )
    }

    // First line waits one slot below
    private fun goal(i: Int) = if (i < 0) -(rowH + gap) else cells.getOrNull(min(i, cells.size - 1))?.y ?: 0f

    fun line(i: Int, jump: Boolean) {
        current = i
        dim.snap(1f)
        dot.snap(0f)
        if (cells.isEmpty()) return
        if (jump || still) scroll.snap(goal(i)) else scroll.to(goal(i), SCROLL)
    }

    // Gap dots, or a held line dimming
    fun stage(n: Int) {
        val quiet = lines.getOrNull(current)?.text?.isEmpty() == true
        if (quiet) dot.target = n.toFloat() else dim.target = if (n > 0) HELD else 1f
        if (still) { dot.snap(dot.target); dim.snap(dim.target) }
    }

    fun step(dt: Float): Boolean {
        var moving = scroll.step(dt)
        moving = dot.step(dt) or moving
        return dim.step(dt) or moving
    }

    // Passed line, current, and next two
    fun height(limit: Float) = min(limit, (rowH + gap) * 4 + rowH * 2)

    // Two rows of the current line
    val least get() = rowH * 3.05f

    // Low boxes skip the passed line
    fun lead(h: Float) = if (h < (rowH + gap) * 3 + rowH) rowH * 0.65f else rowH + gap

    fun draw(c: Canvas, box: RectF, a: Float, lead: Float = rowH + gap) {
        if (cells.isEmpty() || a <= 0.01f) return
        cloud?.let {
            it.start(box)
            paint(c, box, a, lead, it)
            it.draw(c, a)
        }
        paint(c, box, a, lead, null)
    }

    private fun paint(c: Canvas, box: RectF, a: Float, lead: Float, under: Cloud?) {
        val n = cells.size
        val at = place()
        val top0 = box.top + lead - scroll.value
        for (i in max(0, floor(at).toInt() - 1)..min(n - 1, ceil(at).toInt() + 2)) {
            val cell = cells[i]
            var s = strength(i - at)
            if (i == current) s = min(s, if (s > HELD) mix(HELD, s, (dim.value - HELD) / (1f - HELD)) else s)
            if (s <= 0.01f) continue
            val top = top0 + cell.y
            // After the last line nothing is coming
            if (cell.rows.isEmpty()) { if (i < n - 1) gapDots(c, box, top, s * a, under); continue }
            // Half a line reads as a mistake
            val whole = mix(1f, ((box.bottom - top - cell.height) * 2 / rowH + 1f).coerceIn(0f, 1f), i - at)
            for (r in cell.rows.indices) {
                val y = top + cell.top[r]
                // Rows fade by position, no mask
                val k = s * whole * ((y - box.top) / rowH + 0.35f).coerceIn(0f, 1f) * ((box.bottom - y - rowH) / rowH + 0.6f).coerceIn(0f, 1f)
                if (k <= 0.01f) continue
                val x = box.left + cell.x[r]
                if (under != null) { under.row(x, x + cell.w[r], y, y + rowH, sqrt(k)); continue }
                val base = paint.alpha
                paint.alpha = (base * k * a).toInt()
                c.drawText(cell.rows[r], x, top + cell.base[r], paint)
                paint.alpha = base
            }
        }
    }

    private fun gapDots(c: Canvas, box: RectF, top: Float, a: Float, under: Cloud?) {
        val r = rowH * 0.13f
        val step = r * 3.6f
        val x0 = if (center) box.left + width / 2f - step else box.left + r
        if (under != null) { under.row(x0 - r, x0 + step * 2 + r, top, top + rowH, sqrt(a)); return }
        val base = dots.alpha
        for (i in 0..2) {
            val lit = (dot.value - i + 1f).coerceIn(0f, 1f)
            dots.alpha = (base * a * mix(0.3f, 1f, lit)).toInt()
            c.drawCircle(x0 + i * step, top + rowH / 2, r, dots)
        }
        dots.alpha = base
    }

    // Scroll position in fractional lines
    private fun place(): Float {
        val v = scroll.value
        if (v <= 0f) return v / (rowH + gap)
        var lo = 0
        var hi = cells.size - 1
        while (lo < hi) { val mid = (lo + hi + 1) ushr 1; if (cells[mid].y <= v) lo = mid else hi = mid - 1 }
        return lo + ((v - cells[lo].y) / (cells[lo].height + gap)).coerceIn(0f, 1f)
    }

    // Distance from the current line to brightness
    private fun strength(d: Float) = when {
        d <= -2f -> 0f
        d < -1f -> mix(0f, PAST, d + 2f)
        d < 0f -> mix(PAST, 1f, d + 1f)
        d < 1f -> mix(1f, SOON, d)
        d < 2f -> mix(SOON, LATER, d - 1f)
        d < 3f -> mix(LATER, 0f, d - 2f)
        else -> 0f
    }

    companion object {
        val SCROLL = Tune(170f, 26f)
        private const val SPACING = 1.18f
        private const val PAST = 0.30f
        private const val SOON = 0.62f
        private const val LATER = 0.38f
        private const val HELD = 0.38f
        private val worker = Executors.newSingleThreadExecutor()

        private fun mix(a: Float, b: Float, k: Float) = a + (b - a) * k.coerceIn(0f, 1f)
    }
}
