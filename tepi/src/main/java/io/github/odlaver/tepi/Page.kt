package io.github.odlaver.tepi

import android.animation.ObjectAnimator
import android.app.Activity
import android.app.Dialog
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.content.res.ColorStateList
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Rect
import android.graphics.Typeface
import android.graphics.drawable.ColorDrawable
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.RippleDrawable
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.text.TextUtils
import android.transition.ChangeBounds
import android.transition.Fade
import android.transition.TransitionManager
import android.transition.TransitionSet
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.ViewGroup.LayoutParams.MATCH_PARENT
import android.view.ViewGroup.LayoutParams.WRAP_CONTENT
import android.view.Window
import android.view.WindowInsets
import android.view.WindowManager
import android.view.accessibility.AccessibilityNodeInfo
import android.view.inputmethod.EditorInfo
import android.widget.EditText
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.SeekBar
import android.widget.TextView

// Shared layout kit for every settings page
@Suppress("DEPRECATION")
abstract class Page : Activity() {
    protected lateinit var prefs: Prefs
    protected var ink = 0
    protected var paper = 0
    protected var sub = 0
    protected var fill = 0
    protected var card = 0
    protected lateinit var col: LinearLayout
    private lateinit var lane: Lane
    private var dialog: Dialog? = null
    // The next group follows a heading
    private var titled = false
    // Notes up here belong to the title
    private var early = false
    // Android unlocks only after refusing once
    private var asked = false

    protected val still get() = prefs.calm

    protected fun dp(v: Float) = TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, v, resources.displayMetrics)
    protected fun dpi(v: Float) = dp(v).toInt()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        asked = savedInstanceState?.getBoolean(ASKED) == true
        prefs = Prefs(this)
        ink = getColor(R.color.text)
        paper = getColor(R.color.bg)
        val light = Color.luminance(paper) > 0.5f
        sub = withAlpha(ink, 158)
        fill = withAlpha(ink, if (light) 14 else 26)
        card = if (light) Color.WHITE else Color.rgb(22, 22, 24)
        // Edge-to-edge needs Android 11
        if (Build.VERSION.SDK_INT >= 30) window.setDecorFitsSystemWindows(false)
        window.setSoftInputMode(window.attributes.softInputMode and WindowManager.LayoutParams.SOFT_INPUT_MASK_STATE or WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE)
        col = Column(this, dpi(20f), dpi(MAX_W)).apply { setPadding(0, dpi(12f), 0, dpi(40f)) }
        lane = Lane(this).apply { id = android.R.id.list; addView(col) }
        val root = LinearLayout(this)
        // Old Android focuses fields by itself
        if (Build.VERSION.SDK_INT < 28) root.isFocusableInTouchMode = true
        // Insets here keep fields above keyboard
        root.setOnApplyWindowInsetsListener { v, insets ->
            if (Build.VERSION.SDK_INT >= 30) {
                val bars = insets.getInsets(WindowInsets.Type.systemBars() or WindowInsets.Type.displayCutout() or WindowInsets.Type.ime())
                v.setPadding(bars.left, bars.top, bars.right, bars.bottom)
            } else {
                v.setPadding(insets.systemWindowInsetLeft, insets.systemWindowInsetTop, insets.systemWindowInsetRight, insets.systemWindowInsetBottom)
            }
            insets
        }
        if (wide) aside()?.let { root.addView(it, LinearLayout.LayoutParams(0, MATCH_PARENT, 1f).apply { setMargins(dpi(20f), dpi(12f), 0, dpi(20f)) }) }
        root.addView(lane, LinearLayout.LayoutParams(0, MATCH_PARENT, 1f))
        setContentView(root)
        // Android 8.0 ignores the theme's flag
        if (Build.VERSION.SDK_INT < 27 && light) window.decorView.apply { systemUiVisibility = systemUiVisibility or View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR }
        build()
        if (savedInstanceState == null) intent.getStringExtra(AT)?.let { lane.post { seek(it) } }
    }

    override fun onSaveInstanceState(out: Bundle) {
        super.onSaveInstanceState(out)
        out.putBoolean(ASKED, asked)
    }

    protected abstract fun build()

    // Left half of wide screens
    protected open fun aside(): View? = null

    protected val wide get() = resources.configuration.run { screenWidthDp >= 600 && screenWidthDp > screenHeightDp }

    // Large font or a tiny screen
    protected val tight get() = resources.configuration.run { fontScale > 1.15f || screenWidthDp < 340 }

    // Kept clear for the island's lyric row
    protected val brow get() = if (!wide && Listener.connected && prefs.enabled && prefs.lyrics) dpi(24f) else 0

    // Stays on top while the rows scroll
    protected fun pin(v: View) {
        v.setBackgroundColor(paper)
        v.outlineProvider = null
        v.translationZ = 1f
        col.addView(v, LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT))
        lane.brow = brow
        lane.paint.color = paper
        lane.lid = v
    }

    override fun onResume() {
        super.onResume()
        // Access may have just been given
        Listener.instance?.ensureIsland()
    }

    override fun onDestroy() {
        dialog?.dismiss()
        super.onDestroy()
    }

    // New rows, same place and focus
    protected fun rebuild() {
        val all = lane.parent as ViewGroup
        val y = lane.scrollY
        val typed = all.findFocus()?.tag
        val heard = heard(all)?.tag
        lane.descendantFocusability = ViewGroup.FOCUS_BLOCK_DESCENDANTS
        col.removeAllViews()
        build()
        lane.descendantFocusability = ViewGroup.FOCUS_AFTER_DESCENDANTS
        if (lane.isLaidOut) lane.scrollTo(0, y)
        if (typed != null || heard != null) lane.post {
            typed?.let { all.findViewWithTag<View>(it)?.requestFocus() }
            heard?.let { all.findViewWithTag<View>(it)?.performAccessibilityAction(AccessibilityNodeInfo.ACTION_ACCESSIBILITY_FOCUS, null) }
        }
    }

    // Where TalkBack stands
    private fun heard(v: View): View? {
        if (v.isAccessibilityFocused) return v
        if (v is ViewGroup) for (i in 0 until v.childCount) heard(v.getChildAt(i))?.let { return it }
        return null
    }

    // Lets a flipped switch settle first
    protected fun soon(ms: Long = Flip.TIME + 20) = col.postDelayed({ if (!isDestroyed) rebuild() }, ms)

    // Hidden rows fall back to parents
    private fun seek(key: String) {
        val row = generateSequence(key) { it.substringBeforeLast('.', "").ifEmpty { null } }
            .firstNotNullOfOrNull { col.findViewWithTag<View>(it)?.takeIf { v -> v.isShown } } ?: return
        val r = Rect(0, 0, row.width, row.height)
        lane.offsetDescendantRectToMyCoords(row, r)
        lane.scrollTo(0, r.top - (lane.lid?.height ?: 0) - lane.height / 5)
        row.performAccessibilityAction(AccessibilityNodeInfo.ACTION_ACCESSIBILITY_FOCUS, null)
        val lamp = ColorDrawable(withAlpha(ink, 38)).apply { setBounds(0, 0, row.width, row.height) }
        row.overlay.add(lamp)
        if (!still) ObjectAnimator.ofInt(lamp, "alpha", 255, 0).apply { startDelay = 900; duration = 900 }.start()
        row.postDelayed({ row.overlay.remove(lamp) }, 1900)
    }

    // Back control, then the page title
    protected fun header(title: String) {
        // TalkBack names the page by this
        setTitle(title)
        // Low screens keep both on one line
        val low = resources.configuration.screenHeightDp < 480
        val box = LinearLayout(this).apply { orientation = if (low) LinearLayout.HORIZONTAL else LinearLayout.VERTICAL; gravity = Gravity.CENTER_VERTICAL }
        box.addView(tool(Icon.Up, getString(R.string.back)) { finish() }.apply { rotation = -90f }, LinearLayout.LayoutParams(dpi(48f), dpi(48f)).apply { marginStart = -dpi(13f) })
        box.addView(heading(text(title, 28f, ink, bold = true)).apply { letterSpacing = -0.01f }, LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT).apply { if (!low) topMargin = dpi(4f) })
        col.addView(box, LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT))
        early = true
    }

    protected fun label(s: String) {
        col.addView(heading(text(s, 13f, sub)).apply { setPadding(dpi(16f), dpi(28f), dpi(16f), dpi(8f)) })
        titled = true
        early = false
    }

    protected fun heading(v: TextView) = v.apply { if (Build.VERSION.SDK_INT >= 28) isAccessibilityHeading = true }

    protected fun note(s: String) = col.addView(small(s).apply { dpi(if (early) 0f else 16f).let { setPadding(it, dpi(8f), it, 0) } })

    protected fun group(): LinearLayout = LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL
        background = GradientDrawable().apply { setColor(card); cornerRadius = dp(20f) }
        clipToOutline = true
        col.addView(this, LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT).apply { if (!titled && col.childCount > 0) topMargin = dpi(16f) })
        titled = false
        early = false
    }

    protected fun line(g: LinearLayout, inset: Float = 16f) {
        if (g.childCount > 0 || g is Under) g.addView(View(this).apply { setBackgroundColor(withAlpha(ink, 24)) },
            LinearLayout.LayoutParams(MATCH_PARENT, maxOf(1, dpi(0.5f))).apply { marginStart = dpi(inset) })
    }

    // Rows that belong to the switch above
    protected fun under(g: LinearLayout, on: Boolean): LinearLayout = Under(this).apply {
        visibility = if (on) View.VISIBLE else View.GONE
        g.addView(this, LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT))
    }

    protected fun reveal(v: View, on: Boolean) {
        if (!still) TransitionManager.beginDelayedTransition(col, TransitionSet().addTransition(ChangeBounds()).addTransition(Fade()).setDuration(180))
        v.visibility = if (on) View.VISIBLE else View.GONE
    }

    private fun shell(g: LinearLayout, lead: View?, body: View, tall: Boolean, key: String) = LinearLayout(this).apply {
        gravity = Gravity.CENTER_VERTICAL
        tag = key
        minimumHeight = dpi(if (tall) 64f else 56f)
        setPadding(dpi(16f), dpi(11f), dpi(16f), dpi(11f))
        // Beside the first lines, not the middle
        if (lead != null) addView(lead, LinearLayout.LayoutParams(dpi(34f), dpi(34f)).apply { marginEnd = dpi(14f); if (tall) { gravity = Gravity.TOP; topMargin = dpi(3f) } })
        addView(body, LinearLayout.LayoutParams(0, WRAP_CONTENT, 1f))
        g.addView(this)
    }

    private fun column() = LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL
        gravity = Gravity.CENTER_VERTICAL
        minimumHeight = dpi(34f)
    }

    // drop moves the side below text
    protected fun row(g: LinearLayout, title: String, detail: String? = null, trailing: View? = null, icon: Icon? = null,
        lead: View? = icon?.let { glyph(it) }, key: String = title, drop: Boolean = false, go: Boolean = true, onClick: (() -> Unit)? = null): LinearLayout {
        line(g, if (lead != null) 64f else 16f)
        val tall = !detail.isNullOrEmpty()
        // A rebuild gives focus back by tag
        if (trailing?.isClickable == true) trailing.tag = "$key/act"
        // Several rows can say Allow
        if (trailing is TextView && trailing.isClickable) trailing.contentDescription = if (title.contains(trailing.text)) title else "${trailing.text}, $title"
        val value = tall && trailing is TextView && !trailing.isClickable
        // A plain status shares the title line
        val state = value && onClick == null
        val texts = column().apply { addView(if (state) head(title, trailing!!) else text(title, 16f, ink)) }
        // Large text: value under its title
        val under = value && !state && tight
        if (under) texts.addView(trailing)
        if (!detail.isNullOrEmpty()) texts.addView(small(detail).apply { setPadding(0, dpi(2f), 0, 0) })
        val box = shell(g, lead, if (state || under || trailing == null) texts else Beside(this, dpi(12f), tight || drop).apply { addView(texts); addView(trailing) }, tall, key)
        if (onClick != null) {
            if (go && (trailing == null || trailing is TextView)) box.addView(arrow())
            box.background = ripple(null)
            box.press(18f, ink, onClick)
        }
        return box
    }

    private fun head(title: String, end: View, extra: View? = null) = LinearLayout(this).apply {
        gravity = Gravity.CENTER_VERTICAL
        addView(text(title, 16f, ink), LinearLayout.LayoutParams(0, WRAP_CONTENT, 1f))
        if (extra != null) addView(extra)
        addView(end, LinearLayout.LayoutParams(WRAP_CONTENT, WRAP_CONTENT).apply { marginStart = dpi(12f) })
    }

    private fun arrow() = mark(Icon.Chevron).apply { layoutParams = LinearLayout.LayoutParams(dpi(16f), dpi(16f)).apply { marginStart = dpi(12f) } }

    // Small sign at row end
    protected fun mark(icon: Icon, size: Float = 16f) = View(this).apply {
        background = IconDrawable(icon, sub, dpi(size))
        layoutParams = ViewGroup.LayoutParams(dpi(size), dpi(size))
    }

    // The whole row is the switch
    protected fun toggle(g: LinearLayout, title: String, detail: String?, on: Boolean, icon: Icon? = null, lead: View? = icon?.let { glyph(it) }, key: String = title, extra: View? = null, set: (Boolean) -> Unit) {
        line(g, if (lead != null) 64f else 16f)
        val flip = Flip(this, ink, paper, on, still)
        val body = column().apply { addView(head(title, flip, extra.takeIf { !tight })) }
        // Icons line up with the title
        if (extra != null && tight) body.addView(extra, LinearLayout.LayoutParams(WRAP_CONTENT, WRAP_CONTENT).apply { marginStart = -dpi(11f) })
        if (!detail.isNullOrEmpty()) body.addView(small(detail).apply { setPadding(0, dpi(3f), 0, 0) })
        val box = shell(g, lead, body, !detail.isNullOrEmpty(), key)
        box.clipChildren = false
        box.background = ripple(null)
        box.press(18f, ink) { }
        flip.drive(box, set)
    }

    // Switch with its own options right below
    protected fun nest(title: String, detail: String, on: Boolean, key: String, set: (Boolean) -> Unit, rows: (LinearLayout) -> Unit) {
        val g = group()
        lateinit var more: LinearLayout
        toggle(g, title, detail, on, key = key) { reveal(more, it); set(it) }
        more = under(g, on)
        rows(more)
    }

    // Up to three options, else dialog
    protected fun <T> choice(g: LinearLayout, title: String, options: List<Pair<T, String>>, current: T, detail: String? = null, key: String = title, set: (T) -> Unit): LinearLayout {
        var at = options.indexOfFirst { it.first == current }
        if (options.size <= 3) return block(g, title, detail, key).apply {
            addView(Segments(context, options.map { it.second }, at.coerceAtLeast(0), ink, paper, fill, still) { set(options[it].first) }
                .apply { for (i in options.indices) getChildAt(i).tag = "$key/$i" })
        }
        val value = text(options.getOrNull(at)?.second ?: getString(R.string.choose), 14f, sub)
        return row(g, title, detail, value, key = key) {
            pick(title, options.map { it.second }, at) { i -> at = i; value.text = options[i].second; set(options[i].first) }
        }.apply { getChildAt(childCount - 1).rotation = 90f }
    }

    // Options whose shape can be drawn
    protected fun <T> tiles(g: LinearLayout, title: String, options: List<Triple<T, String, View>>, current: T, detail: String? = null, key: String = title, set: (T) -> Unit) {
        val cells = Cells(this, dpi(10f))
        for ((value, name, shot) in options) cells.addView(Option(this, shot, name, ink, paper, fill).apply {
            isSelected = value == current
            radio(14f, ink) {
                if (isSelected) return@radio
                for (i in 0 until cells.childCount) cells.getChildAt(i).let { it.isSelected = it === this }
                set(value)
            }
        })
        block(g, title, detail, key).addView(cells)
    }

    // Title above a full-width control
    protected fun block(g: LinearLayout, title: String, detail: String? = null, key: String = title): LinearLayout {
        line(g)
        val box = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            tag = key
            setPadding(dpi(16f), dpi(14f), dpi(16f), dpi(16f))
            addView(text(title, 16f, ink))
        }
        if (!detail.isNullOrEmpty()) box.addView(small(detail).apply { setPadding(0, dpi(2f), 0, 0) })
        box.addView(View(this), LinearLayout.LayoutParams(1, dpi(10f)))
        g.addView(box)
        return box
    }

    protected fun slider(g: LinearLayout, title: String, min: Int, max: Int, value: Int, fmt: (Int) -> String, key: String = title, detail: String? = null, settled: () -> Unit = {}, changed: (Int) -> Unit): Bar {
        line(g)
        val shown = text(fmt(value), 14f, sub).apply { fontFeatureSettings = "tnum"; importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO }
        val name = text(title, 16f, ink).apply { importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO }
        // Dragging must never move the bar
        val top = if (tight && fmt(max).length > 5) column().apply { addView(name); addView(shown) } else LinearLayout(this).apply {
            gravity = Gravity.CENTER_VERTICAL
            addView(name, LinearLayout.LayoutParams(0, WRAP_CONTENT, 1f).apply { marginEnd = dpi(12f) })
            addView(shown)
        }
        val bar = Bar(this, ink, card).apply {
            this.min = min
            this.max = max
            progress = value
            keyProgressIncrement = maxOf(1, (max - min) / 20)
        }
        fun tell(v: Int) {
            shown.text = fmt(v)
            bar.contentDescription = if (Build.VERSION.SDK_INT >= 30) title else "$title, ${fmt(v)}"
            if (Build.VERSION.SDK_INT >= 30) bar.stateDescription = fmt(v)
        }
        tell(value)
        bar.setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
            private var held = false
            override fun onProgressChanged(s: SeekBar, p: Int, fromUser: Boolean) { tell(p); if (fromUser) { changed(p); if (!held) settled() } }
            override fun onStartTrackingTouch(s: SeekBar) { held = true }
            override fun onStopTrackingTouch(s: SeekBar) { held = false; settled() }
        })
        g.addView(LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            tag = key
            setPadding(dpi(16f), dpi(14f), dpi(16f), dpi(4f))
            addView(top)
            if (detail != null) addView(small(detail).apply { setPadding(0, dpi(2f), 0, 0) })
            addView(bar)
        })
        return bar
    }

    // Ink-filled button
    protected fun button(label: String, primary: Boolean = true, icon: Icon? = null, onClick: () -> Unit): TextView = text(label, 14f, if (primary) paper else ink, bold = true).apply {
        gravity = Gravity.CENTER
        minHeight = dpi(44f)
        minWidth = dpi(64f)
        setPadding(dpi(16f), dpi(8f), dpi(16f), dpi(8f))
        if (icon != null) {
            setCompoundDrawablesRelative(IconDrawable(icon, if (primary) paper else ink, dpi(16f)).apply { setBounds(0, 0, dpi(16f), dpi(16f)) }, null, null, null)
            compoundDrawablePadding = dpi(8f)
        }
        background = ripple(GradientDrawable().apply { setColor(if (primary) ink else fill); cornerRadius = dp(12f) })
        press(12f, if (primary) paper else ink, onClick)
    }

    // Icon-only button, always with a name
    protected fun tool(icon: Icon, name: String, onClick: () -> Unit) = ImageView(this).apply {
        setImageDrawable(IconDrawable(icon, ink, dpi(22f)))
        scaleType = ImageView.ScaleType.CENTER
        contentDescription = name
        minimumWidth = dpi(44f)
        minimumHeight = dpi(44f)
        background = ripple(null, 24f)
        press(24f, ink, onClick)
    }

    // Icon on a small rounded tile
    protected fun glyph(icon: Icon) = View(this).apply { background = IconDrawable(icon, ink, dpi(34f), fill, dp(10f)) }

    protected fun field(hint: String, secret: Boolean = false, value: String = "") = EditText(this).apply {
        // Same id after rotation keeps the text
        id = hint.hashCode() and 0xFFFFFF or 1
        this.hint = hint
        setText(value)
        textSize = 16f
        setTextColor(ink)
        setHintTextColor(sub)
        setSingleLine()
        ellipsize = TextUtils.TruncateAt.END
        minHeight = dpi(48f)
        inputType = android.text.InputType.TYPE_CLASS_TEXT or if (secret) android.text.InputType.TYPE_TEXT_VARIATION_PASSWORD else android.text.InputType.TYPE_TEXT_VARIATION_URI
        // Secrets stay out of saved state
        isSaveEnabled = !secret
        typeface = Typeface.DEFAULT
        fun edge(w: Float, c: Int) = GradientDrawable().apply { setColor(fill); setStroke(dpi(w), c); cornerRadius = dp(12f) }
        background = android.graphics.drawable.StateListDrawable().apply {
            addState(intArrayOf(android.R.attr.state_focused), edge(2f, ink))
            addState(intArrayOf(), edge(1f, withAlpha(ink, 128)))
        }
        setPadding(dpi(14f), dpi(10f), dpi(14f), dpi(10f))
    }

    // Keyboard action does what the button does
    protected fun EditText.enter(act: () -> Unit) = apply {
        imeOptions = EditorInfo.IME_ACTION_GO
        setOnEditorActionListener { _, _, e -> if (e == null || e.action == android.view.KeyEvent.ACTION_DOWN) act(); true }
    }

    // Name that stays while typing
    protected fun named(name: String, f: EditText) = LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL
        addView(small(name).apply { labelFor = f.id; setPadding(0, 0, 0, dpi(6f)) })
        addView(f, LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT))
    }

    // Fields and buttons inside a group
    protected fun form(g: LinearLayout, vararg views: View) = LinearLayout(this).apply {
        line(g)
        orientation = LinearLayout.VERTICAL
        setPadding(dpi(16f), dpi(14f), dpi(16f), dpi(16f))
        views.forEachIndexed { i, v -> addView(v, LinearLayout.LayoutParams(if (v is TextView && v !is EditText) WRAP_CONTENT else MATCH_PARENT, WRAP_CONTENT).apply { if (i > 0) topMargin = dpi(12f) }) }
        g.addView(this)
    }

    // The button says what it is doing
    protected fun <T> busy(b: TextView, doing: String, job: () -> T, done: (T) -> Unit) {
        val was = b.text
        val name = b.contentDescription
        b.accessibilityLiveRegion = View.ACCESSIBILITY_LIVE_REGION_POLITE
        b.contentDescription = null
        b.text = doing
        b.isEnabled = false
        work(job) { b.text = was; b.contentDescription = name; b.isEnabled = true; done(it) }
    }

    // Error beside the field it is about
    protected fun problem() = small("").apply {
        setTextColor(ink)
        visibility = View.GONE
        accessibilityLiveRegion = View.ACCESSIBILITY_LIVE_REGION_POLITE
        setCompoundDrawablesRelative(IconDrawable(Icon.Info, ink, dpi(16f)).apply { setBounds(0, 0, dpi(16f), dpi(16f)) }, null, null, null)
        compoundDrawablePadding = dpi(8f)
    }

    protected fun TextView.say(what: String?) { text = what; visibility = if (what == null) View.GONE else View.VISIBLE }

    // Green when it runs, hollow when not
    protected fun lamp(on: Boolean, dark: Boolean = card != Color.WHITE) = View(this).apply {
        background = GradientDrawable().apply {
            shape = GradientDrawable.OVAL
            if (!on) setStroke(dpi(1.5f), if (dark) withAlpha(Color.WHITE, 160) else sub)
            else setColor(if (dark) Color.rgb(52, 199, 89) else Color.rgb(36, 138, 61))
        }
        layoutParams = LinearLayout.LayoutParams(dpi(8f), dpi(8f))
    }

    // Dialog in the page style
    protected fun sheet(title: String, detail: String? = null, rows: (LinearLayout, Cells, Dialog) -> Unit) {
        val d = Dialog(this)
        d.requestWindowFeature(Window.FEATURE_NO_TITLE)
        d.setTitle(title)
        val box = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = GradientDrawable().apply { setColor(if (card == Color.WHITE) card else Color.rgb(34, 34, 37)); cornerRadius = dp(28f) }
            clipToOutline = true
            setPadding(0, dpi(22f), 0, dpi(14f))
            addView(heading(text(title, 20f, ink, bold = true)).apply { setPadding(dpi(24f), 0, dpi(24f), dpi(8f)) })
        }
        val list = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        if (detail != null) list.addView(small(detail).apply { setPadding(dpi(24f), 0, dpi(24f), dpi(8f)) })
        box.addView(ScrollView(this).apply { addView(list) }, LinearLayout.LayoutParams(MATCH_PARENT, 0, 1f))
        // Buttons stay put while the rest scrolls
        val foot = Cells(this, dpi(10f)).apply { setPadding(dpi(24f), dpi(12f), dpi(24f), dpi(10f)) }
        rows(list, foot, d)
        if (foot.childCount > 0) box.addView(foot)
        d.setContentView(box)
        d.window?.apply {
            setBackgroundDrawable(ColorDrawable(Color.TRANSPARENT))
            setLayout(minOf(resources.displayMetrics.widthPixels - dpi(32f), dpi(420f)), WRAP_CONTENT)
            if (still) setWindowAnimations(0)
        }
        dialog = d
        d.show()
    }

    // One option from a longer list
    protected fun pick(title: String, names: List<String>, at: Int, set: (Int) -> Unit) = sheet(title) { list, _, d ->
        names.forEachIndexed { i, name ->
            list.addView(LinearLayout(this).apply {
                gravity = Gravity.CENTER_VERTICAL
                minimumHeight = dpi(52f)
                setPadding(dpi(24f), dpi(8f), dpi(24f), dpi(8f))
                isSelected = i == at
                background = ripple(null)
                addView(text(name, 16f, ink, bold = i == at), LinearLayout.LayoutParams(0, WRAP_CONTENT, 1f))
                if (i == at) addView(View(context).apply { background = IconDrawable(Icon.Check, ink, dpi(20f)) }, LinearLayout.LayoutParams(dpi(20f), dpi(20f)))
                radio(8f, ink) { d.dismiss(); set(i) }
            })
        }
        list.post { list.getChildAt(at)?.let { (list.parent as ScrollView).scrollTo(0, it.top - it.height * 2) } }
    }

    // One question, two named answers
    protected fun confirm(title: String, detail: String, yes: String, act: () -> Unit) = sheet(title, detail) { _, foot, d ->
        foot.addView(button(getString(R.string.cancel), false) { d.dismiss() })
        foot.addView(button(yes) { d.dismiss(); act() })
    }

    protected fun grant(one: Grant) {
        asked = asked || one.gated
        one.ask()
    }

    protected fun grant(id: String) = grant(Grants.all(this).first { it.id == id })

    // One unlock covers every locked permission
    protected fun restricted(g: LinearLayout, some: List<Grant>) {
        if (asked && some.any { it.gated }) row(g, getString(R.string.restricted_title), getString(R.string.restricted), button(getString(R.string.app_info), false) { Grants.open(this) { Oem.appInfo(this) } }, Icon.Lock, drop = true)
    }

    // A setting that waits for one permission
    protected fun needs(g: LinearLayout, id: String, title: Int, detail: Int, key: String = getString(title), icon: Icon? = null, first: Boolean = false) {
        val one = Grants.all(this).first { it.id == id }
        row(g, getString(title), getString(detail), button(getString(one.act), first) { grant(one) }, icon, key = key)
        restricted(g, listOf(one))
    }

    // Background job, result on main thread
    protected fun <T> work(job: () -> T, done: (T) -> Unit) {
        Thread { val r = job(); runOnUiThread { if (!isFinishing && !isDestroyed) done(r) } }.start()
    }

    protected fun web(url: String) = try {
        startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)))
    } catch (_: ActivityNotFoundException) { toast(getString(R.string.no_browser)) }

    protected fun visit(page: Class<*>, mode: String? = null) = startActivity(Intent(this, page).putExtra(Section.MODE, mode))

    protected fun hasCutout(): Boolean = when {
        Build.VERSION.SDK_INT >= 29 -> windowManager.defaultDisplay.cutout?.boundingRectTop?.isEmpty == false
        Build.VERSION.SDK_INT >= 28 -> window.decorView.rootWindowInsets?.displayCutout != null
        else -> false
    }

    protected fun toast(msg: String) = android.widget.Toast.makeText(this, msg, android.widget.Toast.LENGTH_SHORT).show()

    protected fun addButton(view: View, top: Float = 16f) {
        col.addView(view, LinearLayout.LayoutParams(WRAP_CONTENT, WRAP_CONTENT).apply { topMargin = dpi(top) })
    }

    protected fun ripple(content: GradientDrawable?, radius: Float = 0f) = RippleDrawable(ColorStateList.valueOf(withAlpha(ink, 40)), content,
        content ?: GradientDrawable().apply { setColor(Color.WHITE); cornerRadius = dp(radius) })

    protected fun text(s: String, size: Float, color: Int, bold: Boolean = false) = TextView(this).apply {
        text = s
        textSize = size
        setTextColor(color)
        if (bold) typeface = Typeface.DEFAULT_BOLD
    }

    protected fun small(s: String) = text(s, 13f, sub).apply { setLineSpacing(0f, 1.1f) }

    protected fun withAlpha(c: Int, a: Int) = Color.argb(a, Color.red(c), Color.green(c), Color.blue(c))

    protected fun changed() = Listener.instance?.prefsChanged()

    // Lighter refresh, previews on the island
    protected fun looked(key: String? = null) {
        val host = Listener.instance ?: return
        host.lookChanged()
        val row = key?.let { col.findViewWithTag<View>(it) } ?: return
        // The touched row stays below it
        row.post {
            val at = IntArray(2)
            lane.getLocationOnScreen(at)
            // Too tall: its end stays visible
            val to = minOf((host.island?.panelEnd ?: 0f) + dpi(12f), (at[1] + lane.height - row.height).toFloat())
            row.getLocationOnScreen(at)
            val by = (at[1] - to).toInt()
            if (by < 0) if (still) lane.scrollBy(0, by) else lane.smoothScrollBy(0, by)
        }
    }

    companion object {
        // Row to scroll to
        const val AT = "at"
        private const val ASKED = "asked"
        private const val MAX_W = 600f
    }
}

private class Under(context: Context) : LinearLayout(context) {
    init { orientation = VERTICAL }
}

// Readable width, centred on wide screens
private class Column(context: Context, private val side: Int, private val most: Int) : LinearLayout(context) {
    init {
        orientation = VERTICAL
        // Back ripple reaches into the margin
        clipChildren = false
        clipToPadding = false
    }

    override fun onMeasure(w: Int, h: Int) {
        val pad = side + maxOf(0, (MeasureSpec.getSize(w) - side * 2 - most) / 2)
        if (paddingLeft != pad) setPadding(pad, paddingTop, pad, paddingBottom)
        super.onMeasure(w, h)
    }
}

// Scroller with one pinned child
private class Lane(context: Context) : ScrollView(context) {
    var lid: View? = null
    var brow = 0
    val paint = Paint()

    private fun stick() { lid?.let { it.translationY = maxOf(0, scrollY + brow - it.top).toFloat() } }

    // Rows stay hidden above the pinned child
    override fun dispatchDraw(c: Canvas) {
        super.dispatchDraw(c)
        val from = maxOf(scrollY, lid?.top ?: return)
        if (from < scrollY + brow) c.drawRect(0f, from.toFloat(), width.toFloat(), (scrollY + brow).toFloat(), paint)
    }

    override fun onScrollChanged(x: Int, y: Int, oldX: Int, oldY: Int) {
        super.onScrollChanged(x, y, oldX, oldY)
        stick()
    }

    override fun onLayout(changed: Boolean, l: Int, t: Int, r: Int, b: Int) {
        super.onLayout(changed, l, t, r, b)
        stick()
    }

    // Focused rows stop below it
    override fun computeScrollDeltaToGetChildRectOnScreen(rect: Rect): Int {
        lid?.let { rect.top -= it.height + brow }
        return super.computeScrollDeltaToGetChildRectOnScreen(rect)
    }
}

// Side view drops below when tight
private class Beside(context: Context, private val gap: Int, private val tight: Boolean) : ViewGroup(context) {
    private var below = false

    override fun onMeasure(w: Int, h: Int) {
        val width = MeasureSpec.getSize(w)
        val free = MeasureSpec.makeMeasureSpec(0, MeasureSpec.UNSPECIFIED)
        val texts = getChildAt(0) as ViewGroup
        val title = texts.getChildAt(0) as TextView
        val side = getChildAt(1)
        val size = side.layoutParams.width
        side.measure(MeasureSpec.makeMeasureSpec(if (size > 0) size else width, if (size > 0) MeasureSpec.EXACTLY else MeasureSpec.AT_MOST),
            if (size > 0) MeasureSpec.makeMeasureSpec(side.layoutParams.height, MeasureSpec.EXACTLY) else free)
        texts.measure(MeasureSpec.makeMeasureSpec(width, MeasureSpec.EXACTLY), free)
        val full = texts.measuredHeight
        val lines = title.lineCount
        val room = width - side.measuredWidth - gap
        // Buttons in one group line up
        below = room < width * 2 / 5 || tight && side is TextView && side.isClickable
        if (!below) {
            texts.measure(MeasureSpec.makeMeasureSpec(room, MeasureSpec.EXACTLY), free)
            // Values never wrap the title
            below = side is TextView && !side.isClickable && title.lineCount > lines
        }
        if (below) texts.measure(MeasureSpec.makeMeasureSpec(width, MeasureSpec.EXACTLY), free)
        setMeasuredDimension(width, if (below) full + drop() + side.measuredHeight else maxOf(texts.measuredHeight, side.measuredHeight))
    }

    private fun drop() = if (getChildAt(1).isClickable) gap else 0

    override fun onLayout(changed: Boolean, l: Int, t: Int, r: Int, b: Int) {
        val texts = getChildAt(0)
        val side = getChildAt(1)
        val back = layoutDirection == LAYOUT_DIRECTION_RTL
        val tall = b - t
        val y = if (below) 0 else (tall - texts.measuredHeight) / 2
        val x = if (back) width - texts.measuredWidth else 0
        texts.layout(x, y, x + texts.measuredWidth, y + texts.measuredHeight)
        val sx = if (below == back) width - side.measuredWidth else 0
        val sy = if (below) texts.measuredHeight + drop() else (tall - side.measuredHeight) / 2
        side.layout(sx, sy, sx + side.measuredWidth, sy + side.measuredHeight)
    }
}
