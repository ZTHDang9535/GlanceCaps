package io.github.odlaver.tepi

import android.graphics.Bitmap
import android.graphics.BitmapShader
import android.graphics.BlurMaskFilter
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Path
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.Shader
import android.os.Build
import kotlin.math.PI
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin

// What the island is made of
class Glass(private val ui: Ui, private val prefs: Prefs) {
    // Solid beside the camera
    var shut = false
    private val body = Paint(Paint.ANTI_ALIAS_FLAG)
    private val lid = Paint(Paint.ANTI_ALIAS_FLAG)
    private val veil = Paint(Paint.ANTI_ALIAS_FLAG)
    private val cover = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
    private val sheen = Paint(Paint.ANTI_ALIAS_FLAG)
    private val bounce = Paint(Paint.ANTI_ALIAS_FLAG)
    private val sweep = Paint(Paint.ANTI_ALIAS_FLAG)
    private val pool = Paint(Paint.ANTI_ALIAS_FLAG)
    private val rim = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE }
    private val lip = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE }
    private val glow = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE }
    private val m = Matrix()
    private var liquid = false
    private var frost = false
    private var solid = 255
    private var dense = 255
    private var backdrop: Bitmap? = null
    private var poolOf = 0
    private var tintOf = 0
    // Paths take over when it cannot compile
    private val shader = if (Build.VERSION.SDK_INT >= 33) try { GlassShader() } catch (_: RuntimeException) { null } else null

    // Second edge inside the first
    val thick get() = liquid || frost

    // Hardware canvas only
    fun quick(c: Canvas) = if (c.isHardwareAccelerated) shader else null

    // Compiles unseen, before the first opening
    private var warm = false
    fun warm(c: Canvas) {
        if (warm) return
        warm = true
        quick(c)?.let { it.outline(0f, 0f, 1f, 1f, 0f, 1f, 0f, 0f, 0f, 0f, false); it.draw(c, RectF(0f, 0f, 1f, 1f), 0f, 0f, 0f) }
    }

    // Open panels are denser than pills
    fun style(dark: Boolean, base: Int, material: String, panel: Float) {
        liquid = material == "liquid"
        frost = material == "frost"
        solid = prefs.opacity * 255 / 100
        dense = max(solid, (panel * 255).toInt())
        val high = if (thick) shade(base, if (dark) 0.04f else 0.02f) else base
        val deep = if (thick) shade(base, if (dark) 0f else -0.02f) else base
        body.color = base
        body.shader = if (thick) LinearGradient(0f, 0f, 0f, 1f, high, deep, Shader.TileMode.CLAMP) else null
        lid.shader = LinearGradient(0f, 0f, 0f, 1f, high, clear(high, 0f), Shader.TileMode.CLAMP)
        veil.shader = LinearGradient(0f, 0f, 0f, 1f, intArrayOf(base, clear(base, VEIL)), floatArrayOf(0f, 1f), Shader.TileMode.CLAMP)
        // Top light, faint bounce at the bottom
        hiA = if (dark) SHEEN else 150
        lowA = if (dark) 16 else 60
        sweepA = if (dark) 44 else 120
        val hi = Color.argb(hiA, 255, 255, 255)
        val low = Color.argb(lowA, 255, 255, 255)
        sheen.shader = if (liquid) LinearGradient(0f, 0f, 0f, 1f, hi, clear(hi, 0f), Shader.TileMode.CLAMP) else null
        bounce.shader = if (liquid) LinearGradient(0f, 0f, 0f, 1f, clear(low, 0f), low, Shader.TileMode.CLAMP) else null
        sweep.shader = LinearGradient(0f, 0f, 1f, 0.35f, intArrayOf(Color.TRANSPARENT, Color.argb(sweepA, 255, 255, 255), Color.TRANSPARENT),
            null, Shader.TileMode.CLAMP)
        rim.strokeWidth = ui.dp(1f)
        // Edge light: bright corner, quiet sides
        val stops = if (dark) intArrayOf(Color.argb(170, 255, 255, 255), Color.argb(16, 255, 255, 255), Color.argb(16, 255, 255, 255), Color.argb(80, 255, 255, 255))
        else intArrayOf(Color.argb(240, 255, 255, 255), Color.argb(28, 0, 0, 0), Color.argb(28, 0, 0, 0), Color.argb(170, 255, 255, 255))
        rim.shader = if (liquid) LinearGradient(0f, 0f, 1f, 1f, stops, floatArrayOf(0f, 0.32f, 0.7f, 1f), Shader.TileMode.CLAMP) else null
        glow.strokeWidth = ui.dp(4f)
        glow.shader = rim.shader
        rim.color = if (dark) Color.argb(if (frost) 40 else 46, 255, 255, 255) else Color.argb(36, 0, 0, 0)
        lip.strokeWidth = ui.dp(0.5f)
        lip.color = if (dark) Color.argb(26, 255, 255, 255) else Color.argb(64, 255, 255, 255)
        poolOf = 0
        tintOf = 0
        shader?.let {
            it.tones(high, deep, base)
            it.lines(ui.dp(0.5f), ui.dp(2f), ui.dp(1.5f), ui.dp(0.25f))
            if (!liquid) stops.fill(rim.color or (255 shl 24))
            it.rim(FloatArray(4) { i -> Color.alpha(stops[i]) / 255f }, FloatArray(4) { i -> Color.alpha(stops[i]) * Color.red(stops[i]) / 65025f })
        }
    }

    // Light strengths, 0..255
    private var hiA = 0
    private var lowA = 0
    private var sweepA = 0

    // Small blurred cover behind the music panel
    fun backdrop(b: Bitmap?) {
        if (b === backdrop) return
        backdrop = b
        cover.shader = b?.let { BitmapShader(it, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP) }
        shader?.cover(b)
    }

    // Same layers as draw, in one pass
    fun pour(c: Canvas, s: GlassShader, now: RectF, top: Float, a: Float, open: Float, music: Float, edged: Boolean) {
        val w = max(1f, now.width())
        val h = max(1f, now.height())
        val art = backdrop
        if (art != null) s.art(now.centerX(), now.centerY(), art.width / max(w, h), art.width / 2f, top, now.bottom - top)
        if (tintOf != ui.accent) { tintOf = ui.accent; s.accent(ui.accent) }
        if (liquid) s.light(min(h * 0.42f, ui.dp(72f)), hiA / 255f * a * (1f - (1f - LIT) * open), min(h * 0.22f, ui.dp(40f)), lowA / 255f * a)
        else s.light(1f, 0f, 1f, 0f)
        val band = w * 0.45f
        s.sweep(now.left - band + (w + band) * open, band, if (liquid && open > 0.02f && open < 0.98f) sweepA / 255f * a * sin(PI * open).toFloat() else 0f)
        s.edges(if (thick || edged) rim.alpha / 255f * a else 0f, if (liquid) GLOW / 255f * a else 0f, if (thick) lip.alpha / 255f * a else 0f)
        s.lid(if (shut) top else -1e5f, ui.s16, a)
        s.draw(c, now, (solid + (dense - solid) * open) / 255f * a, if (art != null) a * music else 0f, if (thick) POOL * a * music else 0f)
    }

    // open runs from compact to full panel
    fun draw(c: Canvas, shape: Path, inner: Path, now: RectF, top: Float, a: Float, open: Float, music: Float, edged: Boolean, rest: Float) {
        val w = max(1f, now.width())
        val h = max(1f, now.height())
        body.shader?.let { m.setScale(1f, h); m.postTranslate(0f, now.top); it.setLocalMatrix(m) }
        body.alpha = ((solid + (dense - solid) * open) * a).toInt()
        c.drawPath(shape, body)
        if (shut) {
            m.setScale(1f, ui.s16); m.postTranslate(0f, top)
            lid.shader.setLocalMatrix(m)
            lid.alpha = (255 * a).toInt()
            c.drawPath(shape, lid)
        }
        val art = backdrop
        if (art != null && music > 0.01f) {
            val s = max(w, h) / art.width
            m.setScale(s, s)
            m.postTranslate(now.centerX() - art.width * s / 2, now.centerY() - art.height * s / 2)
            cover.shader.setLocalMatrix(m)
            cover.alpha = (255 * a * music).toInt()
            c.drawPath(shape, cover)
            // Full colour at the camera, thinner below
            m.setScale(1f, max(1f, now.bottom - top)); m.postTranslate(0f, top)
            veil.shader.setLocalMatrix(m)
            veil.alpha = (255 * a * music).toInt()
            c.drawPath(shape, veil)
        }
        if (thick && music > 0.01f) {
            if (poolOf != ui.accent) {
                poolOf = ui.accent
                pool.shader = LinearGradient(0f, 0f, 0f, 1f, intArrayOf(clear(ui.accent, 0f), clear(ui.accent, 0f), clear(ui.accent, POOL)), floatArrayOf(0f, 0.66f, 1f), Shader.TileMode.CLAMP)
            }
            m.setScale(1f, h); m.postTranslate(0f, now.top)
            pool.shader.setLocalMatrix(m)
            pool.alpha = (255 * a * music).toInt()
            c.drawPath(shape, pool)
        }
        if (liquid) {
            val lit = min(h * 0.42f, ui.dp(72f))
            light(c, shape, now, sheen, now.top, lit, a * (1f - (1f - LIT) * open))
            val low = min(h * 0.22f, ui.dp(40f))
            light(c, shape, now, bounce, now.bottom - low, low, a)
        }
        // One pass of light while opening
        if (liquid && open > 0.02f && open < 0.98f) {
            val band = w * 0.45f
            m.setScale(band, band)
            m.postTranslate(now.left - band + (w + band) * open, now.top)
            sweep.shader.setLocalMatrix(m)
            sweep.alpha = (255 * a * sin(PI * open).toFloat()).toInt()
            c.drawPath(shape, sweep)
        }
        if (!thick && !edged) return
        rim.shader?.let { m.setScale(w, h); m.postTranslate(now.left, now.top); it.setLocalMatrix(m) }
        // Inner half of the stroke, once settled
        if (liquid && rest > 0f) {
            c.save()
            c.clipPath(shape)
            glow.alpha = (GLOW * a * rest).toInt()
            c.drawPath(shape, glow)
            c.restore()
        }
        val line = rim.alpha
        rim.alpha = (line * a).toInt()
        c.drawPath(shape, rim)
        rim.alpha = line
        if (thick && rest > 0f) {
            val edge = lip.alpha
            lip.alpha = (edge * a * rest).toInt()
            c.drawPath(inner, lip)
            lip.alpha = edge
        }
    }

    // Fills only the lit strip
    private fun light(c: Canvas, shape: Path, now: RectF, p: Paint, y: Float, tall: Float, a: Float) {
        m.setScale(1f, max(1f, tall)); m.postTranslate(0f, y)
        p.shader.setLocalMatrix(m)
        p.alpha = (255 * a).toInt()
        c.save()
        c.clipRect(floor(now.left) - 1f, floor(y), ceil(now.right) + 1f, ceil(y + tall))
        c.drawPath(shape, p)
        c.restore()
    }

    // Floating card only; one bitmap per radius
    private var shadow: Bitmap? = null
    private var shadowOf = 0f
    private val shadowPaint = Paint(Paint.FILTER_BITMAP_FLAG)
    private val src = Rect()
    private val dst = RectF()

    fun shadow(c: Canvas, card: RectF, radius: Float, a: Float) {
        val blur = ui.dp(14f)
        val r = min(radius, min(card.width(), card.height()) / 2)
        if (shadow == null || shadowOf != radius) { shadow = cast(radius, blur); shadowOf = radius }
        val bmp = shadow ?: return
        if (r < radius) return
        val cut = (blur * 2 + radius).toInt()
        val drop = ui.dp(4f)
        shadowPaint.alpha = (255 * a).toInt()
        val x0 = card.left - blur * 2; val x1 = card.right + blur * 2
        val y0 = card.top - blur * 2 + drop; val y1 = card.bottom + blur * 2 + drop
        for (iy in 0..2) for (ix in 0..2) {
            src.set(slice(ix, cut, bmp.width), slice(iy, cut, bmp.height), slice(ix + 1, cut, bmp.width), slice(iy + 1, cut, bmp.height))
            dst.set(edge(ix, x0, x1, cut), edge(iy, y0, y1, cut), edge(ix + 1, x0, x1, cut), edge(iy + 1, y0, y1, cut))
            c.drawBitmap(bmp, src, dst, shadowPaint)
        }
    }

    private fun slice(i: Int, cut: Int, side: Int) = when (i) { 0 -> 0; 1 -> cut; 2 -> side - cut; else -> side }
    private fun edge(i: Int, a: Float, b: Float, cut: Int) = when (i) { 0 -> a; 1 -> a + cut; 2 -> b - cut; else -> b }

    private fun cast(radius: Float, blur: Float): Bitmap {
        val pad = blur * 2
        val side = (pad * 2 + radius * 2).toInt() + 4
        val out = Bitmap.createBitmap(side, side, Bitmap.Config.ALPHA_8)
        val p = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.argb(90, 0, 0, 0); maskFilter = BlurMaskFilter(blur, BlurMaskFilter.Blur.NORMAL) }
        Canvas(out).drawRoundRect(pad, pad, side - pad, side - pad, radius, radius, p)
        return out
    }

    companion object {
        // Top light, dimmer on open panels
        private const val SHEEN = 52
        private const val LIT = 0.45f
        private const val VEIL = 0.72f
        private const val POOL = 0.14f
        private const val GLOW = 90
        private const val TINY = 24

        // Where small text has the least contrast
        fun worst(dark: Boolean, base: Int, material: String, panel: Float): Int {
            val thick = material == "liquid" || material == "frost"
            val edge = if (thick) shade(base, if (dark) 0.04f else -0.02f) else base
            val seen = Tint.mix(if (dark) Color.WHITE else Color.BLACK, edge, panel)
            return if (dark && material == "liquid") Tint.mix(seen, Color.WHITE, SHEEN * LIT / 255f) else seen
        }

        private fun clear(c: Int, a: Float) = Color.argb((255 * a).toInt(), Color.red(c), Color.green(c), Color.blue(c))

        private fun shade(c: Int, by: Float): Int {
            fun one(v: Int) = (v + 255 * by).toInt().coerceIn(0, 255)
            return Color.rgb(one(Color.red(c)), one(Color.green(c)), one(Color.blue(c)))
        }

        // Tiny, blurred, within readable brightness
        fun soften(art: Bitmap, dark: Boolean): Bitmap? {
            val small = try { Bitmap.createScaledBitmap(art, TINY, TINY, true) } catch (_: Exception) { return null }
            val px = IntArray(TINY * TINY)
            small.getPixels(px, 0, TINY, 0, 0, TINY, TINY)
            val tmp = IntArray(px.size)
            repeat(3) { smear(px, tmp, 1, TINY); smear(tmp, px, TINY, 1) }
            val hsv = FloatArray(3)
            for (i in px.indices) {
                Color.colorToHSV(px[i], hsv)
                if (dark) hsv[2] = min(0.5f, hsv[2] * 0.7f) else { hsv[1] *= 0.5f; hsv[2] = max(0.85f, hsv[2]) }
                px[i] = Color.HSVToColor(hsv)
            }
            return Bitmap.createBitmap(px, TINY, TINY, Bitmap.Config.ARGB_8888)
        }

        // Box blur along one axis, radius 2
        private fun smear(from: IntArray, to: IntArray, step: Int, across: Int) {
            for (row in 0 until TINY) for (i in 0 until TINY) {
                var rr = 0; var gg = 0; var bb = 0
                for (d in -2..2) {
                    val c = from[row * across + (i + d).coerceIn(0, TINY - 1) * step]
                    rr += Color.red(c); gg += Color.green(c); bb += Color.blue(c)
                }
                to[row * across + i * step] = Color.rgb(rr / 5, gg / 5, bb / 5)
            }
        }
    }
}
