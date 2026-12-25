package io.github.odlaver.tepi

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapShader
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.Typeface
import android.text.TextPaint
import android.text.TextUtils
import android.util.TypedValue
import kotlin.math.max
import kotlin.math.min

// Design tokens and island drawing kit
class Ui(context: Context) {
    private val res = context.resources
    fun dp(v: Float) = TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, v, res.displayMetrics)

    // Row heights are fixed, so growth stops
    fun sp(v: Float) = min(TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_SP, v, res.displayMetrics), dp(v * MAX_FONT))

    // Spacing scale
    val s4 = dp(4f)
    val s8 = dp(8f)
    val s12 = dp(12f)
    val s16 = dp(16f)
    val s20 = dp(20f)
    val s24 = dp(24f)

    // Island frame
    val edge = s16
    val pad = s16
    var panelMax = dp(380f)
    var radiusPanel = dp(24f)
    val radiusRow = dp(14f)
    val radiusButton = dp(12f)
    val btnH = dp(36f)
    val tap = dp(44f)
    val iconS = dp(18f)

    // Tone.Dark from Tepi Windows
    var ink = Color.rgb(245, 245, 247)
    var sub = Color.argb(158, 245, 245, 247)
    var faint = Color.argb(136, 245, 245, 247)
    var fill = Color.argb(28, 255, 255, 255)
    var fillStrong = Color.argb(46, 255, 255, 255)
    var line = Color.argb(23, 255, 255, 255)

    // Island body and highlight colour
    var surface = Color.BLACK
    var accent = ink
    var dark = true
        private set

    // Cover in play, for the cover accent
    var coverArt: Bitmap? = null

    // Most vivid cover colour, readable on surface
    fun coverAccent(): Int? {
        val hsv = coverArt?.let { Tint.vivid(it) } ?: return null
        hsv[1] = hsv[1].coerceAtMost(0.75f)
        hsv[2] = if (dark) hsv[2].coerceAtLeast(0.85f) else hsv[2].coerceAtMost(0.5f)
        return Color.HSVToColor(hsv)
    }

    // Semibold text, bold big numbers
    private val semi: Typeface = if (android.os.Build.VERSION.SDK_INT >= 28) Typeface.create(Typeface.DEFAULT, 600, false) else Typeface.DEFAULT_BOLD

    val title = TextPaint(Paint.ANTI_ALIAS_FLAG).apply { color = ink; textSize = sp(14f); typeface = semi }
    val body = TextPaint(Paint.ANTI_ALIAS_FLAG).apply { color = sub; textSize = sp(12f) }
    val bodyInk = TextPaint(Paint.ANTI_ALIAS_FLAG).apply { color = ink; textSize = sp(12f) }
    val small = TextPaint(Paint.ANTI_ALIAS_FLAG).apply { color = faint; textSize = sp(10f); fontFeatureSettings = "tnum" }
    val label = TextPaint(Paint.ANTI_ALIAS_FLAG).apply { color = ink; textSize = sp(12f); typeface = semi }
    val labelDark = TextPaint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.BLACK; textSize = sp(12f); typeface = semi }
    val tile = TextPaint(Paint.ANTI_ALIAS_FLAG).apply { color = ink; textSize = sp(11f); typeface = semi }
    val tileDark = TextPaint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.BLACK; textSize = sp(11f); typeface = semi }
    val compact = TextPaint(Paint.ANTI_ALIAS_FLAG).apply { color = ink; textSize = sp(12f); typeface = semi; fontFeatureSettings = "tnum" }
    val lyric = TextPaint(Paint.ANTI_ALIAS_FLAG).apply { color = ink; textSize = sp(12.5f); typeface = semi }
    val big = TextPaint(Paint.ANTI_ALIAS_FLAG).apply { color = ink; textSize = sp(26f); typeface = Typeface.DEFAULT_BOLD; fontFeatureSettings = "tnum" }
    val heading = TextPaint(Paint.ANTI_ALIAS_FLAG).apply { color = ink; textSize = sp(16f); typeface = Typeface.DEFAULT_BOLD }

    val solid = Paint(Paint.ANTI_ALIAS_FLAG)
    val stroke = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeCap = Paint.Cap.ROUND }
    private val img = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
    private val shaderM = Matrix()

    // Covers redraw every frame while playing
    private val shaders = object : LinkedHashMap<Bitmap, BitmapShader>(8, 0.75f, true) {
        override fun removeEldestEntry(e: MutableMap.MutableEntry<Bitmap, BitmapShader>) = size > 8
    }
    private val tmp = RectF()

    // Recolour for theme and accent
    fun restyle(dark: Boolean, base: Int, accent: Int, panelWidthDp: Int, radiusDp: Int, worst: Int = base) {
        this.dark = dark
        val t = if (dark) Color.rgb(245, 245, 247) else Color.rgb(20, 20, 22)
        val f = if (dark) Color.WHITE else Color.BLACK
        ink = t
        fill = Color.argb(if (dark) 28 else 20, Color.red(f), Color.green(f), Color.blue(f))
        val card = Tint.mix(worst, f, Color.alpha(fill) / 255f)
        sub = quiet(t, if (dark) 158 else 170, card)
        faint = quiet(t, if (dark) 136 else 152, card)
        fillStrong = Color.argb(if (dark) 46 else 34, Color.red(f), Color.green(f), Color.blue(f))
        line = Color.argb(if (dark) 23 else 26, Color.red(f), Color.green(f), Color.blue(f))
        surface = base
        this.accent = accent
        for (p in arrayOf(title, bodyInk, label, tile, compact, lyric, big, heading)) p.color = ink
        body.color = sub
        small.color = faint
        labelDark.color = surface
        tileDark.color = surface
        panelMax = dp(panelWidthDp.toFloat())
        radiusPanel = dp(radiusDp.toFloat())
    }

    // Faint as asked, never under 4.5:1
    private fun quiet(t: Int, from: Int, on: Int): Int {
        var a = from
        while (a < 255 && Tint.contrast(Tint.mix(on, t, a / 255f), on) < 4.6f) a++
        return Color.argb(a, Color.red(t), Color.green(t), Color.blue(t))
    }

    fun alpha(color: Int, a: Float) = Color.argb((Color.alpha(color) * a).toInt().coerceIn(0, 255), Color.red(color), Color.green(color), Color.blue(color))

    fun fill(c: Canvas, r: RectF, radius: Float, color: Int, a: Float) {
        solid.color = alpha(color, a)
        c.drawRoundRect(r, radius, radius, solid)
    }

    // Measured texts; repeat draws allocate nothing
    private class Run(val src: CharSequence, val p: TextPaint, val size: Float, val full: Float) {
        var cutAt = -1f
        var out = src
        var w = full
    }
    private val runs = arrayOfNulls<Run>(RUNS)
    private var runAt = 0

    private fun run(s: CharSequence, p: TextPaint): Run {
        for (r in runs) if (r != null && r.p === p && r.size == p.textSize && (r.src === s || r.src == s)) return r
        val made = Run(s, p, p.textSize, p.measureText(s, 0, s.length))
        runs[runAt] = made
        runAt = (runAt + 1) % RUNS
        return made
    }

    private fun fit(s: CharSequence, p: TextPaint, width: Float): Run {
        val r = run(s, p)
        if (r.full <= width) {
            r.out = r.src; r.w = r.full; r.cutAt = -1f
        } else if (r.cutAt != width) {
            r.out = TextUtils.ellipsize(s, p, max(0f, width), TextUtils.TruncateAt.END)
            r.w = p.measureText(r.out, 0, r.out.length)
            r.cutAt = width
        }
        return r
    }

    fun wide(s: CharSequence, p: TextPaint) = run(s, p).full

    // Finger-sized target around a smaller shape
    fun hit(r: RectF, x: Float, y: Float): Boolean {
        val gx = max(0f, (tap - r.width()) / 2)
        val gy = max(0f, (tap - r.height()) / 2)
        return x >= r.left - gx && x <= r.right + gx && y >= r.top - gy && y <= r.bottom + gy
    }

    fun text(c: Canvas, s: CharSequence, p: TextPaint, x: Float, baseline: Float, width: Float, a: Float) {
        val t = fit(s, p, width).out
        val base = p.alpha
        p.alpha = (base * a).toInt()
        c.drawText(t, 0, t.length, x, baseline, p)
        p.alpha = base
    }

    // Right-aligned at x
    fun textEnd(c: Canvas, s: CharSequence, p: TextPaint, x: Float, baseline: Float, a: Float) {
        val base = p.alpha
        p.alpha = (base * a).toInt()
        c.drawText(s, 0, s.length, x - wide(s, p), baseline, p)
        p.alpha = base
    }

    // Vertically centred on cy
    fun centered(c: Canvas, s: CharSequence, p: TextPaint, cx: Float, cy: Float, width: Float, a: Float) {
        val f = fit(s, p, width)
        val t = f.out
        val w = f.w
        val base = p.alpha
        p.alpha = (base * a).toInt()
        c.drawText(t, 0, t.length, cx - w / 2, cy - (p.ascent() + p.descent()) / 2, p)
        p.alpha = base
    }

    fun baseline(p: TextPaint, cy: Float) = cy - (p.ascent() + p.descent()) / 2

    fun art(c: Canvas, art: Bitmap?, at: RectF, a: Float, k: Float = 0.24f) {
        val radius = at.width() * k
        if (art == null) {
            fill(c, at, radius, fill, a)
            icon(c, Icon.Play, at.centerX(), at.centerY(), at.width() * 0.5f, sub, a)
            return
        }
        val shader = shaders.getOrPut(art) { BitmapShader(art, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP) }
        val s = max(at.width() / art.width, at.height() / art.height)
        shaderM.setScale(s, s)
        shaderM.postTranslate(at.centerX() - art.width * s / 2, at.centerY() - art.height * s / 2)
        shader.setLocalMatrix(shaderM)
        img.shader = shader
        img.alpha = (255 * a).toInt()
        c.drawRoundRect(at, radius, radius, img)
        img.shader = null
    }

    fun icon(c: Canvas, i: Icon, cx: Float, cy: Float, size: Float, color: Int, a: Float) = Icons.draw(c, i, cx, cy, size, alpha(color, a))

    fun buttonWidth(text: String) = iconS + dp(6f) + wide(text, label) + s16

    // Optional icon, label; primary is filled
    fun button(c: Canvas, r: RectF, text: String, a: Float, primary: Boolean = false, icon: Icon? = null) {
        fill(c, r, radiusButton, if (primary) ink else fill, a)
        val p = if (primary) labelDark else label
        val fg = if (primary) surface else ink
        if (icon == null) { centered(c, text, p, r.centerX(), r.centerY(), r.width() - s16, a); return }
        if (text.isEmpty()) { this.icon(c, icon, r.centerX(), r.centerY(), iconS, fg, a); return }
        val gap = dp(6f)
        val room = r.width() - s16 - iconS - gap
        // Short of room, words win
        if (wide(text, p) > room) { centered(c, text, p, r.centerX(), r.centerY(), r.width() - s16, a); return }
        val f = fit(text, p, room)
        val t = f.out
        val w = iconS + gap + f.w
        val x = r.centerX() - w / 2
        this.icon(c, icon, x + iconS / 2, r.centerY(), iconS, fg, a)
        val base = p.alpha
        p.alpha = (255 * a).toInt()
        c.drawText(t, 0, t.length, x + iconS + gap, baseline(p, r.centerY()), p)
        p.alpha = base
    }

    // Progress ring, frac 0..1 clockwise from top
    fun ring(c: Canvas, cx: Float, cy: Float, radius: Float, width: Float, frac: Float, a: Float) {
        stroke.strokeWidth = width
        stroke.color = alpha(fill, a * 1.6f)
        c.drawCircle(cx, cy, radius, stroke)
        if (frac <= 0f) return
        stroke.color = alpha(accent, a)
        tmp.set(cx - radius, cy - radius, cx + radius, cy + radius)
        c.drawArc(tmp, -90f, 360f * frac.coerceIn(0f, 1f), false, stroke)
    }

    fun dot(c: Canvas, cx: Float, cy: Float, r: Float, color: Int, a: Float) {
        solid.color = alpha(color, a)
        c.drawCircle(cx, cy, r, solid)
    }

    private val clockAt = LongArray(8) { -1L }
    private val clockText = Array(8) { "" }

    fun clock(ms: Long): String {
        val s = (ms / 1000).coerceAtLeast(0)
        val slot = (s % clockAt.size).toInt()
        if (clockAt[slot] == s) return clockText[slot]
        val b = StringBuilder(8)
        if (s >= 3600) { b.append(s / 3600).append(':'); two(b, s / 60 % 60) } else b.append(s / 60)
        b.append(':')
        two(b, s % 60)
        clockAt[slot] = s
        return b.toString().also { clockText[slot] = it }
    }

    private fun two(b: StringBuilder, v: Long) { if (v < 10) b.append('0'); b.append(v) }

    companion object {
        const val MAX_FONT = 1.3f
        private const val RUNS = 64
    }
}
