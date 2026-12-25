package io.github.odlaver.tepi

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import java.nio.ByteBuffer
import kotlin.math.ceil
import kotlin.math.exp
import kotlin.math.max
import kotlin.math.min

// Blurred shade behind rows of text
class Cloud(private val density: Float) {
    private val paint = Paint(Paint.FILTER_BITMAP_FLAG or Paint.DITHER_FLAG)
    private val cell = CELL_DP * density
    private val area = RectF()
    private var depth = 0f
    private var nx = 0
    private var ny = 0
    private var sum = FloatArray(0)
    private var pass = FloatArray(0)
    private var bitmap: Bitmap? = null
    private var bytes: ByteBuffer? = null

    fun tint(color: Int, strength: Float) {
        paint.color = color
        depth = strength
    }

    fun start(box: RectF) {
        val pad = PAD_DP * density
        area.set(box.left - pad, box.top - pad, box.right + pad, box.bottom + pad)
        val w = ceil(area.width() / cell).toInt().coerceIn(1, MOST)
        val h = ceil(area.height() / cell).toInt().coerceIn(1, MOST)
        if (w != nx || h != ny) {
            nx = w
            ny = h
            sum = FloatArray(w * h)
            pass = FloatArray(w * h)
            bitmap = Bitmap.createBitmap(w, h, Bitmap.Config.ALPHA_8).also { bytes = ByteBuffer.allocate(it.byteCount) }
        }
        sum.fill(0f)
    }

    // Share of every cell the row covers
    fun row(x0: Float, x1: Float, y0: Float, y1: Float, k: Float) {
        val more = REACH_DP * density
        val l = (x0 - more - area.left) / cell
        val r = (x1 + more - area.left) / cell
        val t = (y0 - area.top) / cell
        val b = (y1 - area.top) / cell
        for (y in max(0, t.toInt())..min(ny - 1, b.toInt())) {
            val fy = min(b, y + 1f) - max(t, y.toFloat())
            if (fy <= 0f) continue
            for (x in max(0, l.toInt())..min(nx - 1, r.toInt())) sum[y * nx + x] += max(0f, min(r, x + 1f) - max(l, x.toFloat())) * fy * k
        }
    }

    fun draw(c: Canvas, a: Float) {
        val map = bitmap ?: return
        val out = bytes ?: return
        blur()
        for (y in 0 until ny) for (x in 0 until nx) {
            // Long tails, and no flat edge
            val v = 1f - min(1f, sum[y * nx + x])
            out.put(y * map.rowBytes + x, ((1f - v * v * v) * 255f).toInt().toByte())
        }
        out.rewind()
        map.copyPixelsFromBuffer(out)
        paint.alpha = (255 * depth * a).toInt()
        area.right = area.left + nx * cell
        area.bottom = area.top + ny * cell
        c.drawBitmap(map, null, area, paint)
    }

    private fun blur() {
        for (y in 0 until ny) for (x in 0 until nx) {
            var v = 0f
            for (i in -TAPS..TAPS) { val at = x + i; if (at in 0 until nx) v += sum[y * nx + at] * KERNEL[i + TAPS] }
            pass[y * nx + x] = v
        }
        for (y in 0 until ny) for (x in 0 until nx) {
            var v = 0f
            for (i in -TAPS..TAPS) { val at = y + i; if (at in 0 until ny) v += pass[at * nx + x] * KERNEL[i + TAPS] }
            sum[y * nx + x] = v
        }
    }

    private companion object {
        const val CELL_DP = 12f
        const val PAD_DP = 52f
        const val REACH_DP = 14f
        const val MOST = 160
        const val TAPS = 4
        val KERNEL = FloatArray(TAPS * 2 + 1) { exp(-(it - TAPS) * (it - TAPS) / (2f * 1.45f * 1.45f)) }.also { k ->
            val all = k.sum()
            for (i in k.indices) k[i] /= all
        }
    }
}
