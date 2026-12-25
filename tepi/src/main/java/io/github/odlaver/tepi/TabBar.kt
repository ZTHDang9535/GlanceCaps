package io.github.odlaver.tepi

import android.graphics.Canvas
import android.graphics.RectF
import io.github.odlaver.tepi.scene.Scene
import kotlin.math.max
import kotlin.math.min

// Foot icons; the open one is named
class TabBar(private val ui: Ui, private val word: (Int) -> String) {
    private val names = HashMap<Int, String>()
    private val left = FloatArray(MOST + 1)
    private val mark = RectF()
    private val area = RectF()
    private var shift = 0f
    private var shown: List<Scene> = emptyList()

    private fun name(s: Scene) = names.getOrPut(s.tabName) { word(s.tabName) }
    private fun extra(s: Scene) = ui.wide(name(s), ui.label) + ui.dp(10f)

    // How much of each cell is open
    private fun share(s: Scene, from: Scene?, to: Scene?, q: Float) = if (from === to) (if (s === to) 1f else 0f) else when {
        s === to -> q
        s === from -> 1f - q
        else -> 0f
    }

    // Cells, then a centring scroll
    private fun lay(list: List<Scene>, r: RectF, from: Scene?, to: Scene?, q: Float) {
        shown = list
        area.set(r)
        val n = min(list.size, MOST)
        // Widest name decides, so cells never shift
        var wide = 0f
        for (i in 0 until n) wide = max(wide, extra(list[i]))
        val cell = ((r.width() - wide) / max(1, n)).coerceIn(ui.tap, ui.dp(56f))
        var x = 0f
        for (i in 0 until n) {
            left[i] = x
            x += cell + extra(list[i]) * share(list[i], from, to, q)
        }
        left[n] = x
        val over = x - r.width()
        shift = if (over <= 0f) -over / 2 else -(mix(centre(list, from, n), centre(list, to, n), q) - r.width() / 2).coerceIn(0f, over)
    }

    private fun centre(list: List<Scene>, s: Scene?, n: Int): Float {
        val i = if (s == null) -1 else list.indexOf(s)
        return if (i < 0 || i >= n) 0f else (left[i] + left[i + 1]) / 2
    }

    fun draw(c: Canvas, list: List<Scene>, r: RectF, from: Scene?, to: Scene?, k: Float, a: Float) {
        val q = k.coerceIn(0f, 1f)
        lay(list, r, from, to, q)
        val n = min(list.size, MOST)
        val i = list.indexOf(from)
        val j = list.indexOf(to)
        c.save()
        c.clipRect(r)
        c.translate(r.left + shift, 0f)
        if (j in 0 until n) {
            val o = if (i in 0 until n) i else j
            mark.set(mix(left[o], left[j], q) + ui.dp(1f), r.top + ui.s4, mix(left[o + 1], left[j + 1], q) - ui.dp(1f), r.bottom - ui.s4)
            ui.fill(c, mark, ui.radiusButton, ui.fillStrong, a)
        }
        for (t in 0 until n) {
            val s = list[t]
            val w = share(s, from, to, q)
            val cell = left[t + 1] - left[t] - extra(s) * w
            val x = left[t] + cell / 2
            val near = edge(x + shift, -shift) * edge(r.width() - x - shift, left[n] + shift - r.width()) * a
            if (near <= 0.01f) continue
            ui.icon(c, s.tabIcon, x, r.centerY(), ui.dp(20f), Tint.blend(ui.sub, ui.ink, w), near)
            val seen = (w - 0.5f) * 2f
            if (seen > 0f) ui.text(c, name(s), ui.label, x + ui.dp(16f), ui.baseline(ui.label, r.centerY()), extra(s), seen * a)
        }
        c.restore()
    }

    // Icons thin out towards hidden tabs
    private fun edge(x: Float, hidden: Float): Float {
        val ramp = ui.dp(28f)
        val some = (hidden / ramp).coerceIn(0f, 1f)
        return 1f - some * (1f - (x / ramp).coerceIn(0f, 1f))
    }

    fun holds(y: Float) = shown.isNotEmpty() && y >= area.top - ui.s4 && y <= area.bottom + ui.s12

    fun at(x: Float): Scene? {
        val p = x - area.left - shift
        for (i in 0 until min(shown.size, MOST)) if (p >= left[i] && p < left[i + 1]) return shown[i]
        return null
    }

    private fun mix(a: Float, b: Float, k: Float) = a + (b - a) * k

    private companion object {
        const val MOST = 14
    }
}
