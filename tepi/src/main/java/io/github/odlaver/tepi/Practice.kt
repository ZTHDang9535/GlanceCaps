package io.github.odlaver.tepi

import android.annotation.SuppressLint
import android.app.Activity
import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.os.Bundle
import android.os.SystemClock
import android.provider.Settings
import android.transition.ChangeBounds
import android.transition.Fade
import android.transition.TransitionManager
import android.transition.TransitionSet
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.WindowInsetsController
import android.widget.LinearLayout
import android.widget.ScrollView
import kotlin.math.max
import kotlin.math.min

private const val MATCH = ViewGroup.LayoutParams.MATCH_PARENT
private const val WRAP = ViewGroup.LayoutParams.WRAP_CONTENT

// One gesture and its words
enum class Lesson(val step: Step, val short: Int, val title: Int, val does: Int, val how: Int) {
    Tap(Step.Open, R.string.practice_tap_short, R.string.practice_tap, R.string.practice_tap_does, R.string.practice_tap_how),
    Side(Step.Page, R.string.practice_side_short, R.string.practice_side, R.string.practice_side_does, R.string.practice_side_how),
    Up(Step.Close, R.string.practice_up_short, R.string.practice_up, R.string.practice_up_does, R.string.practice_up_how),
    Hold(Step.Menu, R.string.practice_hold_short, R.string.practice_hold, R.string.practice_hold_does, R.string.practice_hold_how);

    val bit get() = 1 shl ordinal

    companion object {
        const val SEEN = "practice.steps"
        const val DONE = "practice.done"

        // Tabs that can hide do not count
        fun shown(p: Prefs, t: Tab) = Tab.on(p, t) && t != Tab.Home && t != Tab.Agents && (t != Tab.Music || p.music)

        fun all(p: Prefs) = entries.filter { it != Side || Tab.entries.any { t -> shown(p, t) } }
    }
}

// Gesture practice on the real island
class Practice : Activity() {
    private lateinit var prefs: Prefs
    private lateinit var kit: TourKit
    private lateinit var art: TourArt
    private lateinit var spot: Spot
    private lateinit var scroll: ScrollView
    private lateinit var words: LinearLayout
    private lateinit var steps: TourFlow
    private lateinit var todo: List<Lesson>
    private var mask = 0
    private var host: Island? = null
    private var since = 0L
    private var state = ""
    private var taught = ""
    private var asked = ""

    // The island may be rebuilt anytime
    private val poll = object : Runnable {
        override fun run() {
            follow()
            if (state != read()) fill()
            words.postDelayed(this, 1000)
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        prefs = Prefs(this)
        kit = TourKit(this, getColor(R.color.text), getColor(R.color.bg))
        kit.behind()
        todo = Lesson.all(prefs)
        val old = prefs.int(Lesson.SEEN, 0)
        mask = savedInstanceState?.getInt("mask") ?: if (todo.all { old and it.bit != 0 }) 0 else old
        asked = savedInstanceState?.getString("asked").orEmpty()
        art = TourArt(this)
        spot = Spot(this, kit)
        words = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        steps = TourFlow(this, kit.px(14f))
        val sheet = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            val r = kit.dp(28f)
            background = GradientDrawable().apply { setColor(kit.paper); cornerRadii = floatArrayOf(r, r, r, r, 0f, 0f, 0f, 0f) }
            addView(top())
            if (!kit.wide) addView(steps, LinearLayout.LayoutParams(MATCH, WRAP).apply { bottomMargin = kit.px(14f) })
            if (kit.wide) {
                scroll = kit.scroll(words)
                addView(LinearLayout(context).apply {
                    addView(art, LinearLayout.LayoutParams(0, MATCH, 0.46f))
                    addView(scroll, LinearLayout.LayoutParams(0, MATCH, 0.54f).apply { marginStart = kit.px(32f) })
                }, LinearLayout.LayoutParams(MATCH, 0, 1f))
            } else {
                // The picture takes what the words leave
                scroll = kit.scroll(LinearLayout(context).apply {
                    orientation = LinearLayout.VERTICAL
                    addView(art, LinearLayout.LayoutParams(MATCH, kit.px(88f), 1f).apply { bottomMargin = kit.px(16f) })
                    addView(words)
                })
                scroll.isFillViewport = true
                addView(scroll, LinearLayout.LayoutParams(MATCH, 0, 1f))
            }
        }
        kit.inset(sheet, 960f, 6f, 12f, bars = false)
        setContentView(LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(TourArt.PLATE)
            // The open island covers the upper part
            val conf = resources.configuration
            val up = if (conf.screenHeightDp < 480) 0.3f else if (conf.screenHeightDp < 700 || conf.fontScale >= 1.5f) 0.36f else 0.45f
            addView(spot, LinearLayout.LayoutParams(MATCH, 0, up))
            addView(sheet, LinearLayout.LayoutParams(MATCH, 0, 1f - up))
        })
        dim()
    }

    private fun top() = LinearLayout(this).apply {
        gravity = Gravity.CENTER_VERTICAL
        val title = kit.title(getString(R.string.practice), 16f)
        if (kit.wide) {
            addView(title)
            addView(steps, LinearLayout.LayoutParams(0, WRAP, 1f).apply { marginStart = kit.px(28f); marginEnd = kit.px(12f) })
        } else addView(title, LinearLayout.LayoutParams(0, WRAP, 1f))
        addView(kit.plain(getString(R.string.practice_leave)) { finish() }, LinearLayout.LayoutParams(WRAP, WRAP).apply { marginEnd = -kit.px(12f) })
    }

    // Grey behind the clock needs white icons
    @Suppress("DEPRECATION")
    private fun dim() {
        val light = Color.luminance(kit.paper) > 0.5f
        val v = window.decorView
        v.systemUiVisibility = v.systemUiVisibility and View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR.inv() or if (light) View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR else 0
        if (Build.VERSION.SDK_INT < 30) return
        // The controller overrides both theme flags
        val low = WindowInsetsController.APPEARANCE_LIGHT_NAVIGATION_BARS
        window.insetsController?.setSystemBarsAppearance(if (light) low else 0, low or WindowInsetsController.APPEARANCE_LIGHT_STATUS_BARS)
    }

    override fun onSaveInstanceState(out: Bundle) {
        super.onSaveInstanceState(out)
        out.putInt("mask", mask)
        out.putString("asked", asked)
    }

    override fun onResume() {
        super.onResume()
        since = SystemClock.elapsedRealtime()
        if (!Listener.connected) Listener.revive(this)
        Listener.instance?.ensureIsland()
        follow()
        fill()
        words.postDelayed(poll, 1000)
    }

    override fun onPause() {
        words.removeCallbacks(poll)
        TransitionManager.endTransitions(scroll)
        host?.onStep = null
        if (host === Listener.instance?.island) { host?.collapse(); host?.prefsChanged() }
        host = null
        art.stop()
        taught = ""
        super.onPause()
    }

    private fun follow() {
        val isl = Listener.instance?.island
        if (isl === host) return
        host?.onStep = null
        host = isl
        isl?.onStep = { got(it) }
        // A hidden island shows its pill now
        isl?.prefsChanged()
    }

    private fun read() = "${snag(this, waited())?.title} ${Access.instance != null} $mask"

    private fun waited() = SystemClock.elapsedRealtime() - since

    // Out of order counts just the same
    private fun got(s: Step) {
        val x = todo.firstOrNull { it.step == s && mask and it.bit == 0 } ?: return
        mask = mask or x.bit
        prefs.set(Lesson.SEEN, prefs.int(Lesson.SEEN, 0) or mask)
        if (todo.all { mask and it.bit != 0 }) prefs.set(Lesson.DONE, true)
        Buzz.tap(words)
        fill()
        scroll.scrollTo(0, 0)
    }

    private fun fill() {
        state = read()
        TransitionManager.endTransitions(scroll)
        // Old and new words would overlap
        if (!prefs.calm) TransitionManager.beginDelayedTransition(scroll, TransitionSet().addTransition(ChangeBounds()).addTransition(Fade(Fade.IN)).setDuration(180))
        words.removeAllViews()
        val stop = snag(this, waited())
        val now = todo.firstOrNull { mask and it.bit == 0 }
        spot.point(stop == null && now != null)
        // While blocked, the button needs room first
        if (!kit.wide) art.layoutParams = art.layoutParams.apply { height = if (stop == null) kit.px(88f) else 0 }
        steps.visibility = if (stop == null) View.VISIBLE else if (kit.wide) View.INVISIBLE else View.GONE
        when {
            stop != null -> stuck(stop)
            now == null -> over()
            else -> lesson(now)
        }
        if (stop == null) tally(now)
    }

    private fun head(title: String, body: String, end: View? = null) {
        words.addView(LinearLayout(this).apply {
            gravity = Gravity.CENTER_VERTICAL
            addView(kit.title(title, 24f), LinearLayout.LayoutParams(0, WRAP, 1f))
            if (end != null) addView(end, LinearLayout.LayoutParams(kit.px(44f), kit.px(44f)).apply { marginStart = kit.px(12f) })
        })
        add(kit.text(body, 16f, kit.sub), 6f)
        kit.name(scroll, title)
    }

    private fun add(v: View, gap: Float) = words.addView(v, LinearLayout.LayoutParams(MATCH, WRAP).apply { topMargin = kit.px(gap) })

    // The drawing restarts only for something new
    private fun draw(what: String, deep: TourArt.Pose, start: () -> Unit) {
        if (taught == what) return
        taught = what
        art.stage(deep)
        start()
    }

    private fun lesson(x: Lesson) {
        head(getString(x.title), getString(x.how), if (prefs.calm) null else kit.tool(Icon.Retry, getString(R.string.practice_replay)) { art.replay() })
        draw(x.name, TourArt.Pose.Home) { art.teach(x.step) }
        if (Access.instance != null) return
        // Camera taps get lost under the bar
        val row = TourFlow(this, kit.px(8f))
        if (x == Lesson.Tap) {
            add(kit.text(getString(R.string.practice_access), 13f, kit.sub), 10f)
            row.addView(kit.button(getString(R.string.practice_access_on), false) { Access.openSettings(this) })
        }
        if (x == Lesson.Hold) add(kit.text(getString(R.string.practice_hold_open), 13f, kit.sub), 10f)
        row.addView(kit.button(getString(R.string.practice_open), false) { if (Listener.instance?.command(Open.HOME) == true) got(Step.Open) })
        add(row, 12f)
    }

    private fun over() {
        head(getString(R.string.practice_end), getString(R.string.practice_end_sub))
        draw("end", TourArt.Pose.Awake) { art.show(TourArt.Pose.Awake) }
        add(TourFlow(this, kit.px(8f), true).apply {
            addView(kit.button(getString(R.string.practice_again), false) { mask = 0; fill() })
            addView(kit.button(getString(R.string.practice_done), true) { finish() })
        }, 16f)
    }

    private fun stuck(s: Snag) {
        head(s.title, s.why)
        draw("stuck", TourArt.Pose.Asleep) { art.show(TourArt.Pose.Asleep) }
        // Android 13 refused it once already
        val hit = s.gated && asked == s.title
        if (hit) add(kit.text(getString(R.string.restricted), 13f, kit.sub), 10f)
        add(TourFlow(this, kit.px(8f), true).apply {
            addView(kit.button(s.act, !hit) { asked = s.title; s.fix() })
            if (hit) addView(kit.button(getString(R.string.app_info), true) { Oem.appInfo(this@Practice) })
        }, 16f)
    }

    private fun tally(now: Lesson?) {
        steps.removeAllViews()
        val conf = resources.configuration
        val size = kit.px(20f * min(1.5f, conf.fontScale))
        // Tight rows name only the current
        val tight = kit.large || conf.screenWidthDp < 340
        for ((i, x) in todo.withIndex()) {
            val did = mask and x.bit != 0
            steps.addView(LinearLayout(this).apply {
                gravity = Gravity.CENTER_VERTICAL
                contentDescription = getString(if (did) R.string.practice_was else if (x == now) R.string.practice_now else R.string.practice_later, getString(x.title))
                addView(Mark(context, kit, if (did) "" else "${i + 1}", did || x == now), LinearLayout.LayoutParams(size, size))
                if (!tight || x == now) addView(kit.text(getString(x.short), 13f, if (did || x == now) kit.ink else kit.sub, bold = x == now).apply {
                    setPadding(kit.px(6f), 0, 0, 0)
                    importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
                })
            })
        }
    }

    // Step number, or a check once done
    @SuppressLint("ViewConstructor")
    private class Mark(context: Context, private val kit: TourKit, private val number: String, private val full: Boolean) : View(context) {
        private val p = Paint(Paint.ANTI_ALIAS_FLAG).apply { textAlign = Paint.Align.CENTER; typeface = Typeface.DEFAULT_BOLD }

        override fun onDraw(c: Canvas) {
            val r = width / 2f
            p.color = if (full) kit.ink else kit.sub
            if (!full) { p.style = Paint.Style.STROKE; p.strokeWidth = kit.dp(1.5f) }
            c.drawCircle(r, r, if (full) r else r - kit.dp(0.75f), p)
            p.style = Paint.Style.FILL
            p.textSize = r * 1.2f
            if (full) p.color = kit.paper
            if (number.isEmpty()) Icons.draw(c, Icon.Check, r, r, r * 1.3f, kit.paper)
            else c.drawText(number, r, r - (p.ascent() + p.descent()) / 2, p)
        }
    }

    // Where the island sits, drawn faintly
    @SuppressLint("ViewConstructor")
    private class Spot(context: Context, private val kit: TourKit) : View(context) {
        private val p = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeCap = Paint.Cap.ROUND; strokeJoin = Paint.Join.ROUND; color = Color.argb(190, 255, 255, 255) }
        private val loc = IntArray(2)
        private val box = RectF()
        private val hole = RectF()
        private var arrow = false

        fun point(on: Boolean) {
            arrow = on
            invalidate()
        }

        override fun onDraw(c: Canvas) {
            getLocationOnScreen(loc)
            val rest = Listener.instance?.island?.scr?.rest?.takeUnless { it.isEmpty }
            val lens = kit.lens()
            val mid = loc[0] + width / 2f
            if (lens != null) hole.set(lens) else hole.set(mid - kit.dp(12f), kit.dp(12f), mid + kit.dp(12f), kit.dp(36f))
            if (rest != null) box.set(rest) else {
                val h = hole.height() / 2 + kit.dp(5f)
                box.set(hole.centerX() - h * 2.2f, hole.centerY() - h, hole.centerX() + h * 2.2f, hole.centerY() + h)
            }
            hole.offset(-loc[0].toFloat(), -loc[1].toFloat())
            box.offset(-loc[0].toFloat(), -loc[1].toFloat())
            p.strokeWidth = kit.dp(1.5f)
            if (lens != null) c.drawOval(hole, p)
            // Clear of the pill and edge
            val air = max(kit.dp(3f), min(kit.dp(8f), box.top - kit.dp(1f)))
            box.inset(-air, -air)
            c.drawRoundRect(box, box.height() / 2, box.height() / 2, p)
            if (!arrow) return
            p.strokeWidth = kit.dp(2.5f)
            val x = box.centerX()
            val y = max(box.bottom + kit.dp(16f), kit.dp(64f))
            c.drawLine(x, y, x, y + kit.dp(34f), p)
            c.drawLine(x, y, x - kit.dp(9f), y + kit.dp(9f), p)
            c.drawLine(x, y, x + kit.dp(9f), y + kit.dp(9f), p)
        }
    }
}

// What stops the island, and a fix
class Snag(val title: String, val why: String, val act: String, val gated: Boolean = false, val fix: () -> Unit)

fun snag(a: Activity, waited: Long): Snag? {
    val prefs = Prefs(a)
    val live = Listener.instance
    val isl = live?.island
    fun grant(id: String, title: Int, why: Int): Snag {
        val g = Grants.all(a).first { it.id == id }
        return Snag(a.getString(title), a.getString(why), a.getString(R.string.tour_allow), g.gated, g.ask)
    }
    fun make(title: Int, why: String, act: Int, fix: () -> Unit) = Snag(a.getString(title), why, a.getString(act), fix = fix)
    return when {
        !prefs.enabled -> make(R.string.snag_off, a.getString(R.string.snag_off_sub), R.string.snag_off_fix) {
            prefs.enabled = true
            live?.applyEnabled() ?: Listener.revive(a)
        }
        !Settings.canDrawOverlays(a) && Access.instance == null -> grant("overlay", R.string.snag_overlay, R.string.snag_overlay_sub)
        !Listener.hasAccess(a) -> grant("listener", R.string.snag_listener, R.string.snag_listener_sub)
        live == null || !Listener.connected -> if (waited > 5000 && Oem.hasAutostart && Oem.autostart(a) != true)
            Snag(a.getString(R.string.snag_held, Oem.name), a.getString(R.string.snag_held_sub), a.getString(R.string.snag_held_fix)) { Oem.openAutostart(a) }
            else make(R.string.snag_cut, a.getString(R.string.snag_cut_sub), R.string.snag_cut_fix) { Listener.revive(a) }
        isl == null -> make(R.string.snag_window, Listener.refused?.let { a.getString(R.string.snag_window_sub, it) } ?: a.getString(R.string.snag_cut_sub), R.string.snag_window_fix) { live.rehost() }
        isl.reason == Hide.Hour -> make(R.string.snag_hour, a.getString(R.string.snag_hour_sub, ((prefs.hourLeft() + 59_999) / 60_000).toInt().coerceAtLeast(1)), R.string.snag_hour_fix) { isl.hideHour(false) }
        isl.reason == Hide.Landscape -> make(R.string.snag_wide, a.getString(R.string.snag_wide_sub), R.string.snag_wide_fix) {
            prefs.hideLandscape = false
            live.prefsChanged()
        }
        a is Practice && !prefs.cameraTap -> make(R.string.snag_tap, a.getString(R.string.snag_tap_sub), R.string.snag_tap_fix) {
            prefs.cameraTap = true
            live.prefsChanged()
        }
        else -> null
    }
}
