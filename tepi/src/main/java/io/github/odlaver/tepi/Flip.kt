package io.github.odlaver.tepi

import android.animation.ValueAnimator
import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.LayerDrawable
import android.os.Build
import android.view.Gravity
import android.view.HapticFeedbackConstants
import android.view.View
import android.view.ViewGroup
import android.view.accessibility.AccessibilityNodeInfo
import android.view.animation.DecelerateInterpolator
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.SeekBar
import android.widget.Switch
import android.widget.TextView

private fun fade(c: Int, a: Float) = (c and 0xFFFFFF) or ((a * 255).toInt() shl 24)

private fun mix(a: Int, b: Int, k: Float) = Color.argb(
    (Color.alpha(a) * (1 - k) + Color.alpha(b) * k).toInt(),
    (Color.red(a) * (1 - k) + Color.red(b) * k).toInt(),
    (Color.green(a) * (1 - k) + Color.green(b) * k).toInt(),
    (Color.blue(a) * (1 - k) + Color.blue(b) * k).toInt(),
)

private fun View.tick(on: Boolean) = performHapticFeedback(if (Build.VERSION.SDK_INT < 34) HapticFeedbackConstants.VIRTUAL_KEY
    else if (on) HapticFeedbackConstants.TOGGLE_ON else HapticFeedbackConstants.TOGGLE_OFF)

// One switch look on every brand
@SuppressLint("ViewConstructor")
class Flip(context: Context, private val ink: Int, private val paper: Int, start: Boolean, private val still: Boolean = false) : View(context) {
    private val p = Paint(Paint.ANTI_ALIAS_FLAG)
    private val d = resources.displayMetrics.density
    private var at = if (start) 1f else 0f
    private var run: ValueAnimator? = null

    var on = start
        private set

    init { importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO }

    // The whole row acts as switch
    fun drive(row: View, set: (Boolean) -> Unit) {
        row.setOnClickListener {
            flip()
            row.tick(on)
            tell(row)
            set(on)
        }
        row.accessibilityDelegate = object : AccessibilityDelegate() {
            override fun onInitializeAccessibilityNodeInfo(host: View, info: AccessibilityNodeInfo) {
                super.onInitializeAccessibilityNodeInfo(host, info)
                info.className = Switch::class.java.name
                info.isCheckable = true
                @Suppress("DEPRECATION")
                info.isChecked = on
            }
        }
        tell(row)
    }

    private fun tell(row: View) {
        if (Build.VERSION.SDK_INT >= 30) row.stateDescription = context.getString(if (on) R.string.on else R.string.off)
    }

    private fun flip() {
        on = !on
        run?.cancel()
        val to = if (on) 1f else 0f
        if (still) { at = to; invalidate(); return }
        run = ValueAnimator.ofFloat(at, to).apply {
            duration = TIME
            interpolator = DecelerateInterpolator(1.8f)
            addUpdateListener { at = it.animatedValue as Float; invalidate() }
            start()
        }
    }

    override fun onDetachedFromWindow() {
        run?.end()
        super.onDetachedFromWindow()
    }

    override fun onMeasure(w: Int, h: Int) = setMeasuredDimension((44 * d).toInt(), (26 * d).toInt())

    override fun onDraw(c: Canvas) {
        val w = width.toFloat()
        val h = height.toFloat()
        val r = h / 2
        p.style = Paint.Style.FILL
        p.color = fade(ink, 0.12f + 0.88f * at)
        c.drawRoundRect(0f, 0f, w, h, r, r, p)
        if (at < 1f) {
            val half = 0.75f * d
            p.style = Paint.Style.STROKE
            p.strokeWidth = half * 2
            p.color = fade(ink, 0.55f * (1 - at))
            c.drawRoundRect(half, half, w - half, h - half, r - half, r - half, p)
            p.style = Paint.Style.FILL
        }
        // Knob grows as it turns on
        p.color = mix(fade(ink, 0.75f), paper, at)
        c.drawCircle(r + (w - h) * at, r, (7 + 3 * at) * d, p)
    }

    companion object {
        const val TIME = 200L
    }
}

// Equal cells, stacked when cramped
open class Cells(context: Context, private val gap: Int = 0) : ViewGroup(context) {
    private val each get() = (0 until childCount).map { getChildAt(it) }
    private var stacked = false

    override fun onMeasure(w: Int, h: Int) {
        val free = MeasureSpec.makeMeasureSpec(0, MeasureSpec.UNSPECIFIED)
        val room = MeasureSpec.getSize(w) - paddingLeft - paddingRight
        val cell = (room - gap * (childCount - 1)) / maxOf(1, childCount)
        stacked = false
        for (v in each) {
            v.measure(free, free)
            if (((v as? Option)?.slim ?: v.measuredWidth) > cell) stacked = true
        }
        val wide = MeasureSpec.makeMeasureSpec(if (stacked) room else cell, MeasureSpec.EXACTLY)
        val word = each.maxOfOrNull { (it as? Option)?.word ?: 0 } ?: 0
        for (v in each) {
            (v as? Option)?.turn(stacked, room - word)
            v.measure(wide, free)
        }
        val tall = each.maxOfOrNull { it.measuredHeight } ?: 0
        if (!stacked) for (v in each) v.measure(wide, MeasureSpec.makeMeasureSpec(tall, MeasureSpec.EXACTLY))
        val sum = if (stacked) each.sumOf { it.measuredHeight } + gap * (childCount - 1) else tall
        setMeasuredDimension(MeasureSpec.getSize(w), sum + paddingTop + paddingBottom)
    }

    override fun onLayout(changed: Boolean, l: Int, t: Int, r: Int, b: Int) {
        var x = paddingLeft
        var y = paddingTop
        for (v in each) {
            val left = if (layoutDirection == LAYOUT_DIRECTION_RTL) width - x - v.measuredWidth else x
            v.layout(left, y, left + v.measuredWidth, y + v.measuredHeight)
            if (stacked) y += v.measuredHeight + gap else x += v.measuredWidth + gap
        }
    }
}

// Equal cells, more rows when cramped
class Grid(context: Context) : ViewGroup(context) {
    private val cell = (44 * resources.displayMetrics.density).toInt()
    private var across = 1

    override fun onMeasure(w: Int, h: Int) {
        val room = MeasureSpec.getSize(w)
        across = maxOf(1, childCount)
        while (across > 1 && across * cell > room) across = (across + 1) / 2
        val one = MeasureSpec.makeMeasureSpec(cell, MeasureSpec.EXACTLY)
        for (i in 0 until childCount) getChildAt(i).measure(one, one)
        val rows = (childCount + across - 1) / across
        setMeasuredDimension(room, rows * cell + (rows - 1) * cell / 4)
    }

    override fun onLayout(changed: Boolean, l: Int, t: Int, r: Int, b: Int) {
        val step = minOf((width - cell) / maxOf(1, across - 1), cell * 2)
        for (i in 0 until childCount) {
            val at = i % across * step
            val x = if (layoutDirection == LAYOUT_DIRECTION_RTL) width - at - cell else at
            val y = i / across * (cell + cell / 4)
            getChildAt(i).layout(x, y, x + cell, y + cell)
        }
    }
}

// Short choices with a sliding thumb
@SuppressLint("ViewConstructor")
class Segments(context: Context, labels: List<String>, private var at: Int, private val ink: Int, private val paper: Int, track: Int, private val still: Boolean, set: (Int) -> Unit) : Cells(context) {
    private val p = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = ink }
    private val d = resources.displayMetrics.density
    private val from = RectF()
    private val now = RectF()
    private var was = at
    private var k = 1f
    private var run: ValueAnimator? = null

    init {
        background = GradientDrawable().apply { setColor(track); cornerRadius = 12 * d }
        labels.forEachIndexed { i, s ->
            addView(TextView(context).apply {
                text = s
                textSize = 14f
                gravity = Gravity.CENTER
                minHeight = (44 * d).toInt()
                setPadding((8 * d).toInt(), (6 * d).toInt(), (8 * d).toInt(), (6 * d).toInt())
                radio(12f, ink) { if (i != at) { go(i); tick(true); set(i) } }
            })
        }
        dress()
    }

    private fun go(i: Int) {
        from.set(now)
        was = at
        at = i
        run?.cancel()
        k = if (still) 1f else 0f
        dress()
        if (!still) run = ValueAnimator.ofFloat(0f, 1f).apply {
            duration = 180
            interpolator = DecelerateInterpolator(1.8f)
            addUpdateListener { k = it.animatedValue as Float; paint() }
            start()
        }
    }

    private fun dress() {
        for (i in 0 until childCount) getChildAt(i).let { it.isSelected = i == at; it.ring(12f, if (i == at) paper else ink) }
        paint()
    }

    private fun paint() {
        for (i in 0 until childCount) (getChildAt(i) as TextView).setTextColor(mix(ink, paper, if (i == at) k else if (i == was) 1 - k else 0f))
        invalidate()
    }

    override fun onDetachedFromWindow() {
        run?.end()
        super.onDetachedFromWindow()
    }

    override fun onDraw(c: Canvas) {
        val v = getChildAt(at)
        val pad = 3 * d
        now.set(v.left + pad, v.top + pad, v.right - pad, v.bottom - pad)
        if (k < 1f) now.set(from.left + (now.left - from.left) * k, from.top + (now.top - from.top) * k, from.right + (now.right - from.right) * k, from.bottom + (now.bottom - from.bottom) * k)
        c.drawRoundRect(now, 9 * d, 9 * d, p)
    }
}

// Picture and name, checked when chosen
@SuppressLint("ViewConstructor")
class Option(context: Context, shot: View, label: String, private val ink: Int, paper: Int, private val fill: Int) : LinearLayout(context) {
    private val d = resources.displayMetrics.density
    private val stage = FrameLayout(context)
    private val name = TextView(context).apply { text = label; textSize = 14f; setTextColor(ink) }
    // Ringed, stays visible on any picture
    private val mark = View(context).apply {
        val ring = GradientDrawable().apply { shape = GradientDrawable.OVAL; setColor(paper) }
        background = LayerDrawable(arrayOf(ring, IconDrawable(Icon.Check, paper, 0, ink, 9 * d))).apply { (2 * d).toInt().let { setLayerInset(1, it, it, it, it) } }
    }
    private val bold = Paint(name.paint).apply { typeface = Typeface.DEFAULT_BOLD }
    private var flat = false
    private var pic = LayoutParams.MATCH_PARENT

    // Narrowest width that fits the bold name
    val slim = (bold.measureText(label) + 10 * d).toInt()

    // Same for its longest word, when stacked
    val word = (label.split(' ').maxOf { bold.measureText(it) } + 40 * d).toInt()

    init {
        shot.importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS
        stage.addView(shot, FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT))
        // Below the island in every picture
        stage.addView(mark, FrameLayout.LayoutParams((22 * d).toInt(), (22 * d).toInt(), Gravity.BOTTOM or Gravity.END).apply { setMargins(0, 0, (4 * d).toInt(), (4 * d).toInt()) })
        addView(stage)
        addView(name)
        lay()
        isSelected = false
    }

    // Name beside the picture when stacked
    fun turn(to: Boolean, left: Int) {
        val wide = if (to) left.coerceIn((64 * d).toInt(), (112 * d).toInt()) else LayoutParams.MATCH_PARENT
        if (flat == to && pic == wide) return
        flat = to
        pic = wide
        lay()
    }

    private fun lay() {
        orientation = if (flat) HORIZONTAL else VERTICAL
        gravity = if (flat) Gravity.CENTER_VERTICAL else Gravity.TOP
        name.gravity = if (flat) Gravity.START else Gravity.CENTER_HORIZONTAL
        val x = (if (flat) 14 else 4) * d
        name.setPadding(x.toInt(), (9 * d).toInt(), x.toInt(), (10 * d).toInt())
        // Room for the chosen ring around it
        val gap = (5 * d).toInt()
        stage.layoutParams = LayoutParams(pic, (68 * d).toInt()).apply { setMargins(gap, gap, gap, if (flat) gap else 0) }
        name.layoutParams = LayoutParams(if (flat) LayoutParams.WRAP_CONTENT else LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT)
    }

    override fun setSelected(on: Boolean) {
        super.setSelected(on)
        background = GradientDrawable().apply { setColor(fill); cornerRadius = 14 * d; if (on) setStroke((2 * d).toInt(), ink) }
        mark.visibility = if (on) VISIBLE else INVISIBLE
        name.typeface = if (on) Typeface.DEFAULT_BOLD else Typeface.DEFAULT
    }
}

// Slider drawn the same on every brand
@SuppressLint("ViewConstructor", "AppCompatCustomView")
class Bar(context: Context, private val ink: Int, private val under: Int) : SeekBar(context) {
    private val p = Paint(Paint.ANTI_ALIAS_FLAG)
    private val d = resources.displayMetrics.density

    // Colours along the track, for the picker
    var tint: IntArray? = null
        set(v) { field = v; band = null; invalidate() }
    private var band: Shader? = null

    init {
        progressDrawable = null
        thumb = null
        background = null
        defaultFocusHighlightEnabled = false
        setPadding((11 * d).toInt(), 0, (11 * d).toInt(), 0)
    }

    override fun onMeasure(w: Int, h: Int) = setMeasuredDimension(MeasureSpec.getSize(w), (44 * d).toInt())

    override fun onSizeChanged(w: Int, h: Int, oldW: Int, oldH: Int) {
        super.onSizeChanged(w, h, oldW, oldH)
        band = null
    }

    override fun onDraw(c: Canvas) {
        val cy = height / 2f
        val span = (width - paddingLeft - paddingRight).toFloat()
        val back = layoutDirection == LAYOUT_DIRECTION_RTL
        fun spot(v: Int) = ((v - min) / maxOf(1, max - min).toFloat()).let { paddingLeft + span * if (back) 1 - it else it }
        val x = spot(progress)
        val edge = if (back) width.toFloat() else 0f
        // Signed values fill from zero
        val zero = if (min < 0 && max > 0) spot(0) else edge
        val tones = tint
        if (tones == null) {
            line(c, 0f, width.toFloat(), cy, fade(ink, 0.16f))
            line(c, minOf(zero, x), maxOf(zero, x), cy, ink)
            // End of the range
            p.color = ink
            c.drawCircle(if (back) 3 * d else width - 3 * d, cy, 1.5f * d, p)
        } else {
            p.shader = band ?: LinearGradient(paddingLeft.toFloat(), 0f, paddingLeft + span, 0f, tones, null, Shader.TileMode.CLAMP).also { band = it }
            c.drawRoundRect(0f, cy - 6 * d, width.toFloat(), cy + 6 * d, 6 * d, 6 * d, p)
            p.shader = null
        }
        p.color = under
        c.drawCircle(x, cy, 14 * d, p)
        p.color = ink
        c.drawCircle(x, cy, 11 * d, p)
        if (isFocused) {
            p.style = Paint.Style.STROKE
            p.strokeWidth = 2 * d
            c.drawCircle(x, cy, 16 * d, p)
            p.style = Paint.Style.FILL
        }
    }

    private fun line(c: Canvas, l: Float, r: Float, cy: Float, color: Int) {
        p.color = color
        c.drawRoundRect(l, cy - 3 * d, r, cy + 3 * d, 3 * d, 3 * d, p)
    }
}
