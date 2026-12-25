package io.github.odlaver.tepi

import android.annotation.SuppressLint
import android.content.Context
import android.content.res.Configuration
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Matrix
import android.graphics.Outline
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.text.TextPaint
import android.text.TextUtils
import android.view.View
import android.view.ViewOutlineProvider
import kotlin.math.min

// Tappable colour, ringed when chosen
@SuppressLint("ViewConstructor")
class Swatch(context: Context, private val ink: Int, private val card: Int, tones: IntArray, private val icon: Icon? = null) : View(context) {
    private val d = resources.displayMetrics.density
    private val p = Paint(Paint.ANTI_ALIAS_FLAG)

    var tones = tones
        set(v) { field = v; invalidate() }

    override fun onDraw(c: Canvas) {
        val cx = width / 2f
        val cy = height / 2f
        val r = 16 * d
        p.style = Paint.Style.FILL
        // Two tones share one circle
        tones.forEachIndexed { i, t ->
            p.color = t
            c.drawArc(cx - r, cy - r, cx + r, cy + r, 135f + 180 * i, if (tones.size == 1) 360f else 180f, true, p)
        }
        p.style = Paint.Style.STROKE
        p.strokeWidth = d
        p.color = Color.argb(128, Color.red(ink), Color.green(ink), Color.blue(ink))
        c.drawCircle(cx, cy, r, p)
        if (icon != null) Icons.draw(c, icon, cx, cy, 16 * d, if (Color.luminance(tones[0]) < 0.3f) Color.WHITE else Color.BLACK)
        if (!isSelected) return
        p.strokeWidth = 2 * d
        p.color = ink
        c.drawCircle(cx, cy, 20 * d, p)
        p.style = Paint.Style.FILL
        p.color = card
        c.drawCircle(cx + 13 * d, cy + 13 * d, 9 * d, p)
        p.color = ink
        c.drawCircle(cx + 13 * d, cy + 13 * d, 7.5f * d, p)
        Icons.draw(c, Icon.Check, cx + 13 * d, cy + 13 * d, 10 * d, card)
    }
}

// Quiet screen behind every picture
object Wall {
    fun night(c: Context) = (c.resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK) == Configuration.UI_MODE_NIGHT_YES
    fun back(night: Boolean) = if (night) Color.rgb(66, 66, 73) else Color.rgb(212, 212, 218)
    fun text(night: Boolean) = if (night) Color.rgb(104, 104, 113) else Color.rgb(240, 240, 244)
}

// Phone top that follows the look settings
@SuppressLint("ViewConstructor")
class LookShot(context: Context, private val prefs: Prefs, private val kind: String, private val cover: Bitmap? = null, private val lens: Boolean = true) : View(context) {
    private val ui = Ui(context)
    private val glass = Glass(ui, prefs).apply { shut = kind !in MATERIALS && Oem.island(context) }
    private val d = resources.displayMetrics.density
    private val night = Wall.night(context)
    private val phone = resources.configuration.smallestScreenWidthDp * d
    private val big = resources.configuration.smallestScreenWidthDp >= Screen.BIG_DP
    private val p = Paint(Paint.ANTI_ALIAS_FLAG)
    private val words = TextPaint(Paint.ANTI_ALIAS_FLAG).apply { textSize = min(ui.sp(12f), 18 * d); color = if (night) Color.WHITE else Color.rgb(12, 12, 14) }
    private val name = when (kind) { REST -> context.getString(R.string.shot_rest); OPEN -> context.getString(R.string.shot_open); else -> null }
    private val path = Path()
    private val inner = Path()
    private val pen = PathPen(path)
    private val innerPen = PathPen(inner)
    private val box = RectF()
    private val r = RectF()
    private val m = Matrix()

    // Soft cover, once per light or dark
    private val soaked = arrayOfNulls<Bitmap>(2)

    // Clear strip under the name
    private var foot = 0f

    var dark = true
        private set

    init {
        clipToOutline = true
        outlineProvider = object : ViewOutlineProvider() {
            override fun getOutline(v: View, o: Outline) = o.setRoundRect(0, 0, v.width, v.height, (if (name != null) 20 else 9) * d)
        }
        importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO
        fit()
    }

    // Same colour rules as the island
    fun fit() {
        val skin = Skin(prefs, night, if (kind in MATERIALS) kind else prefs.material)
        dark = skin.dark
        ui.coverArt = cover
        skin.dress(ui, glass)
        val side = if (dark) 1 else 0
        if (kind == OPEN) glass.backdrop(cover?.takeIf { glass.thick || prefs.accent == "cover" }?.let { art -> soaked[side] ?: Glass.soften(art, dark).also { soaked[side] = it } })
        invalidate()
    }

    override fun onDraw(c: Canvas) {
        val w = width.toFloat()
        val h = height.toFloat()
        when (kind) {
            REST -> centred(c, w, h, (w / (118 * d)).coerceIn(1f, 1.5f)) { rest(c, prefs.idleShape, prefs.idleEyes, it) }
            // Short cards shrink it above the name
            OPEN -> centred(c, w, h, min(w / phone, (h - FOOT * d) / ((STATUS + 40 + SONG) * d))) { open(c, prefs.panelStyle == "floating", it) }
            ATTACHED, FLOATING -> centred(c, w, h, w / phone) { open(c, kind == FLOATING, it) }
            in MATERIALS -> { back(c, w, h, 0.55f); sample(c, w, h) }
            else -> centred(c, w, h, 0.86f) { rest(c, kind, false, it) }
        }
        if (name != null) c.drawText(TextUtils.ellipsize(name, words, w - 28 * d, TextUtils.TruncateAt.END).toString(), 14 * d, h - 12 * d, words)
    }

    // Whole phone width, zoomed around the camera
    private fun centred(c: Canvas, w: Float, h: Float, k: Float, paint: (Float) -> Unit) {
        // Close-ups keep whole lines in sight
        val near = kind == REST || kind in SHAPES
        foot = if (name == null) 0f else if (near) FOOT * d else FOOT * d / k
        if (near) back(c, w, h, (w / (330 * d)).coerceIn(0.55f, 1f), ((TOP + PILL) * k + 12) * d) else c.drawColor(Wall.back(night))
        c.save()
        c.translate((w - phone * k) / 2, 0f)
        c.scale(k, k)
        if (!near) back(c, phone, h / k, 1f)
        paint(h / k)
        c.restore()
    }

    private fun back(c: Canvas, w: Float, h: Float, k: Float, from: Float = 56 * d * k) {
        p.color = Wall.back(night)
        c.drawRect(0f, 0f, w, h, p)
        p.color = Wall.text(night)
        var y = from
        var i = 0
        while (y + 12 * d * k < h - foot) {
            c.drawRoundRect(24 * d * k, y, w * ENDS[i++ % ENDS.size], y + 12 * d * k, 6 * d * k, 6 * d * k, p)
            y += 27 * d * k
        }
    }

    private fun rest(c: Canvas, shape: String, eyes: Boolean, h: Float) {
        val cx = phone / 2
        val cy = (TOP + PILL / 2) * d
        if (shape == "ring" && lens) {
            val rr = (HOLE / 2 + 4) * d
            // Wider track, so white shows on light
            ui.stroke.strokeWidth = 5 * d
            ui.stroke.color = Color.argb(140, 0, 0, 0)
            c.drawCircle(cx, cy, rr, ui.stroke)
            ui.stroke.strokeWidth = 3 * d
            ui.stroke.color = Color.WHITE
            c.drawArc(cx - rr, cy - rr, cx + rr, cy + rr, -90f, 252f, false, ui.stroke)
        } else if (shape != "hide") {
            val half = idleWidth(eyes) / 2
            box.set(cx - half, cy - PILL / 2 * d, cx + half, cy + PILL / 2 * d)
            shape { pen, i -> Contour.round(pen, box.left + i, box.top + i, box.right - i, box.bottom - i, PILL / 2 * d - i, false) }
            body(c, box.bottom, 0f)
            if (eyes) for (side in -1..1 step 2) {
                val x = cx + side * (HOLE / 2 * d + (half - HOLE / 2 * d) * 0.55f)
                r.set(x - PILL * 0.11f * d, cy - PILL * 0.21f * d, x + PILL * 0.11f * d, cy + PILL * 0.21f * d)
                ui.fill(c, r, r.width() / 2, ui.ink, 1f)
            }
        }
        camera(c, cx, cy)
    }

    private fun open(c: Canvas, floating: Boolean, h: Float) {
        val cx = phone / 2
        val gap = if (floating) 8 * d else 0f
        val split = STATUS * d
        val half = min(phone - 32 * d, (if (big) prefs.widthBigDp else prefs.widthDp) * d) / 2
        val neck = (if (floating) idleWidth(prefs.idleEyes) else 108 * d) / 2
        val rb = ui.radiusPanel
        val smooth = rb >= 16 * d
        box.set(cx - half, TOP * d, cx + half, split + gap + (32 + SONG) * d)
        shape { pen, i ->
            if (floating) {
                Contour.round(pen, cx - neck + i, box.top + i, cx + neck - i, box.top + PILL * d - i, PILL / 2 * d - i, false)
                Contour.round(pen, box.left + i, split + gap + i, box.right - i, box.bottom - i, rb - i, smooth)
            } else Contour.outline(pen, box.left + i, box.top + i, box.right - i, box.bottom - i, cx - neck + i, cx + neck - i, split + i, PILL / 2 * d - i, rb - i, 12 * d + i, smooth)
        }
        if (floating) { r.set(box.left, split + gap, box.right, box.bottom); glass.shadow(c, r, rb, 1f) }
        body(c, split, 1f)
        song(c, box.left + 16 * d, split + gap + 16 * d, box.right - 16 * d)
        camera(c, cx, (TOP + PILL / 2) * d)
    }

    private fun idleWidth(eyes: Boolean) = PILL * d * if (eyes) 3.4f else 2.2f

    private inline fun shape(build: (Pen, Float) -> Unit) {
        path.rewind()
        inner.rewind()
        build(pen, 0f)
        build(innerPen, 1.5f * d)
    }

    private fun body(c: Canvas, top: Float, open: Float) = glass.draw(c, path, inner, box, top, 1f, open, open, prefs.outline || !lens, 1f)

    // Song panel without words
    private fun song(c: Canvas, l: Float, t: Float, end: Float) {
        r.set(l, t, l + 52 * d, t + 52 * d)
        if (cover != null) ui.art(c, cover, r, 1f) else {
            ui.fill(c, r, 13 * d, ui.fillStrong, 1f)
            ui.icon(c, Icon.Music, r.centerX(), r.centerY(), 24 * d, ui.ink, 1f)
        }
        val x = l + 66 * d
        val room = end - 40 * d - x
        r.set(x, t + 9 * d, x + room * 0.86f, t + 20 * d)
        ui.fill(c, r, 6 * d, ui.ink, 1f)
        r.set(x, t + 30 * d, x + room * 0.56f, t + 39 * d)
        ui.fill(c, r, 5 * d, ui.sub, 1f)
        for (i in 0..3) {
            val half = BARS[i] * d / 2
            r.set(end - (25 - i * 7) * d, t + 25 * d - half, end - (21 - i * 7) * d, t + 25 * d + half)
            ui.fill(c, r, 2 * d, ui.accent, 1f)
        }
        val y = t + 68 * d
        r.set(l, y, end, y + 5 * d)
        ui.fill(c, r, 3 * d, ui.fillStrong, 1f)
        r.right = l + (end - l) * 0.42f
        ui.fill(c, r, 3 * d, ui.accent, 1f)
        val cx = (l + end) / 2
        ui.icon(c, Icon.Prev, cx - 56 * d, y + 28 * d, 24 * d, ui.ink, 1f)
        ui.icon(c, Icon.Pause, cx, y + 28 * d, 30 * d, ui.ink, 1f)
        ui.icon(c, Icon.Next, cx + 56 * d, y + 28 * d, 24 * d, ui.ink, 1f)
    }

    // Material sample, glass stays see-through
    private fun sample(c: Canvas, w: Float, h: Float) {
        box.set(w / 2 - 28 * d, h / 2 - 20 * d, w / 2 + 28 * d, h / 2 + 20 * d)
        shape { pen, i -> Contour.round(pen, box.left + i, box.top + i, box.right - i, box.bottom - i, 13 * d - i, true) }
        if (glass.thick) c.saveLayerAlpha(0f, 0f, w, h, 176)
        glass.draw(c, path, inner, box, box.top, 1f, 0f, 0f, false, 1f)
        if (glass.thick) c.restore()
    }

    private fun camera(c: Canvas, cx: Float, cy: Float) {
        if (!lens) return
        for ((size, tone) in LENS) { p.color = tone; c.drawCircle(cx, cy, size * d, p) }
    }

    companion object {
        const val REST = "rest"
        const val OPEN = "open"
        const val ATTACHED = "attached"
        const val FLOATING = "floating"
        private val MATERIALS = setOf("solid", "liquid", "frost")
        private val SHAPES = setOf("pill", "ring", "hide")
        private const val HOLE = 20f
        private const val PILL = 30f
        private const val TOP = 6f
        private const val STATUS = 42f
        private const val SONG = 112f
        private const val FOOT = 34f
        private val ENDS = floatArrayOf(0.86f, 0.62f, 0.78f, 0.5f)
        private val BARS = floatArrayOf(10f, 20f, 14f, 8f)
        private val LENS = arrayOf(HOLE / 2 to Color.rgb(6, 6, 8), 5f to Color.rgb(36, 36, 44), 2.8f to Color.rgb(6, 6, 8))
    }
}
