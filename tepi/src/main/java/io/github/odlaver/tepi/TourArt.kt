package io.github.odlaver.tepi

import android.annotation.SuppressLint
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.res.Configuration
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.DashPathEffect
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.Typeface
import android.os.BatteryManager
import android.text.TextPaint
import android.util.DisplayMetrics
import android.view.Choreographer
import android.view.View
import android.view.accessibility.AccessibilityManager
import io.github.odlaver.tepi.scene.Action
import io.github.odlaver.tepi.scene.HomeScene
import io.github.odlaver.tepi.scene.Host
import io.github.odlaver.tepi.scene.MenuScene
import io.github.odlaver.tepi.scene.Scene
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin

// Phone top, its island, and a finger
class TourArt(context: Context) : View(context) {
    // What the island looks like
    enum class Pose(val w: Float, val h: Float, val neck: Float = w) {
        Awake(EYED, PILL), Asleep(EYED, PILL), Pill(IDLE, PILL), Ring(HOLE, HOLE), Gone(HOLE, HOLE),
        Song(WINGS, PILL), Lyric(248f, 64f, WINGS), Timer(WINGS, PILL),
        Message(PANEL, 158f), Code(PANEL, 153f), Prayer(PANEL, 105f), Drink(PANEL, 153f),
        Home(PANEL, 217f), Menu(PANEL, 217f),
    }

    private class Cue(val wait: Long, val run: () -> Unit)

    // A tab seen only on the bar
    private class Leaf(host: Host, tab: Tab) : Scene(host) {
        override val id = tab.id
        override fun live() = false
        override fun drawCompact(c: Canvas, left: RectF, right: RectF, a: Float) = Unit
        override fun panelHeight(w: Float) = 0f
        override fun drawPanel(c: Canvas, r: RectF, a: Float) = Unit
    }

    private val prefs = Prefs(context)

    // Chips changing alone interrupt a screen reader
    private val quiet get() = prefs.calm || context.getSystemService(AccessibilityManager::class.java)?.isTouchExplorationEnabled == true

    // One unit per dp, scaled together
    private val ui = Ui(context.createConfigurationContext(Configuration(resources.configuration).apply { fontScale = 1f; densityDpi = DisplayMetrics.DENSITY_DEFAULT }))

    // Real pages with nothing behind them
    private val host = object : Host {
        override val ui get() = this@TourArt.ui
        override val ctx: Context = context
        override val locked = false
        override val room = 400f
        override fun refresh() = Unit
        override fun expand(scene: Scene) = Unit
        override fun collapse() = Unit
        override fun open(i: Intent) = Unit
        override fun send(p: PendingIntent) = Unit
        override fun haptic() = Unit
        override fun input(hint: String, initial: String, done: (String) -> Unit) = Unit
    }
    private val home = HomeScene(host) { listOf(act(context.getString(R.string.t_focus_n, 25), Icon.Timer, true), act(R.string.note_new, Icon.Note)) }
    private val menu = MenuScene(host) {
        listOf(act(R.string.t_timer, Icon.Timer), act(R.string.note_new, Icon.Note), act(R.string.suruh, Icon.Keys), act(R.string.home, Icon.Home), act(R.string.hide_hour, Icon.Hide), act(R.string.settings, Icon.Gear))
    }
    private val bar = TabBar(ui) { context.getString(it) }
    private var tabs: List<Scene> = emptyList()
    private var nearby = ""

    private val wide = Spring(IDLE, 0.1f)
    private val neck = Spring(IDLE, 0.1f)
    private val tall = Spring(PILL, 0.1f)
    private val split = Spring(TOP, 0.1f)
    private val mix = Spring(1f, 0.004f, 420f, 41f)
    private val lid = Spring(1f, 0.004f, 2200f, 90f)
    private val slide = Spring(0f, 0.002f)
    private val fx = Spring(0f, 0.1f)
    private val fy = Spring(0f, 0.1f)
    private val fa = Spring(0f, 0.004f, 420f, 41f)
    private val fp = Spring(0f, 0.004f, 700f, 48f)
    private val springs = arrayOf(wide, neck, tall, split, mix, lid, slide, fx, fy, fa, fp)

    private var from = Pose.Pill
    private var to = Pose.Pill
    private var low = LEAST
    private var still: Step? = null
    private var again: (() -> Unit)? = null
    private var holding = false
    private var held = 0f
    private var dance = 0f
    private var count = 272L

    private var cues: List<Cue> = emptyList()
    private var at = 0
    private var left = 0
    private var rest: () -> Unit = {}
    private val next = object : Runnable {
        override fun run() {
            cues[at].run()
            wake()
            at++
            if (at == cues.size) { at = 0; left-- }
            if (left > 0) postDelayed(this, cues[at].wait) else rest()
        }
    }

    private var running = false
    private var last = 0L
    private val frame: Choreographer.FrameCallback = Choreographer.FrameCallback { step(it) }

    private val solid = Paint(Paint.ANTI_ALIAS_FLAG)
    private val line = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeCap = Paint.Cap.ROUND; strokeJoin = Paint.Join.ROUND }
    private val least = 40f * resources.displayMetrics.density
    private val dashes = DashPathEffect(floatArrayOf(5f, 5f), 0f)
    private val clock = TextPaint(Paint.ANTI_ALIAS_FLAG).apply { color = INK; textSize = 64f; typeface = Typeface.create("sans-serif-light", Typeface.NORMAL); fontFeatureSettings = "tnum" }
    private val body = Path()
    private val pen = PathPen(body)
    private val mark = Path()
    private val box = RectF()

    private val level = context.getSystemService(BatteryManager::class.java).getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY).let { if (it in 1..100) it / 100f else 1f }
    private var time = ""
    private var day = ""
    private var prayer = ""
    private var place = ""

    private val name = context.getString(R.string.tour_sample_name)
    private val initial = name.take(1)
    private val words = context.getString(R.string.tour_sample_text)
    private val sung = context.getString(R.string.tour_sample_line)
    private val track = context.getString(R.string.tour_sample_song)
    private val singer = context.getString(R.string.tour_sample_singer)
    private val sender = context.getString(R.string.tour_message) + " · " + context.getString(R.string.just_now)
    private val reply = context.getString(R.string.reply)
    private val code = context.getString(R.string.otp_code, "482913")
    private val drink = context.getString(R.string.n_drink)
    private val glasses = context.getString(R.string.n_drink_count, 0, prefs.int("drink.goal", 8).coerceIn(1, 20))
    private val copy = listOf(act(R.string.copy, Icon.Copy))
    private val drank = listOf(act(R.string.n_drank, Icon.Check), act(R.string.later, null))

    init {
        importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO
        // Small type needs unrounded letter widths
        for (p in arrayOf(ui.title, ui.body, ui.bodyInk, ui.small, ui.label, ui.labelDark, ui.compact, ui.lyric, ui.big, ui.heading)) { p.isSubpixelText = true; p.isLinearText = true }
        // The longest menu name just fits
        ui.label.textScaleX = 0.95f
        // Both list their buttons when measured
        home.panelHeight(X1 - X0)
        menu.panelHeight(X1 - X0)
        press(28f, TourKit.HALO) { replay() }
        read()
        touchable()
    }

    private fun act(label: String, icon: Icon?, first: Boolean = false) = Action(label, first, icon) {}
    private fun act(label: Int, icon: Icon?) = act(context.getString(label), icon)

    // The drawn clock keeps time
    private val minute = object : Runnable {
        override fun run() {
            now()
            invalidate()
            postDelayed(this, Beat.minute())
        }
    }

    private fun now() {
        val now = System.currentTimeMillis()
        // Lock screens leave out AM and PM
        time = Words.time(now, context).trim { !it.isDigit() }
        day = SimpleDateFormat("EEEE, d MMMM", Locale.getDefault()).format(Date(now))
    }

    private fun read() {
        now()
        val city = Prayer.city(prefs.str("pray.city", ""))
        val due = city?.let { Prayer.next(it) }
        prayer = context.getString(R.string.pray_now, Prayer.names[due?.first ?: 4])
        place = if (city != null && due != null) "${city.name} · ${Words.time(due.second, context)}" else ""
        tabs = Tab.order(prefs).filter { it == Tab.Home || Lesson.shown(prefs, it) }.map { if (it == Tab.Home) home else Leaf(host, it) }
        nearby = tabs.getOrNull(1)?.let { context.getString(it.tabName) }.orEmpty()
    }

    fun replay() { again?.invoke() }

    // Tapping replays, so only with a script
    private fun touchable() {
        isClickable = again != null
        isFocusable = again != null
    }

    // Room for the deepest shape to come
    fun stage(deep: Pose) {
        low = max(LEAST, TOP + deep.h + 12f)
        requestLayout()
    }

    // Least height that shows it
    fun need(w: Int) = ((RIM + low) * w / SPAN).toInt()

    // One shape, then stillness
    fun show(p: Pose) {
        script(null)
        morph(p)
        if (p == Pose.Awake && !prefs.calm) play(2, blink(900)) { }
    }

    // At rest, one song, at rest again
    fun visit(p: Pose) {
        if (prefs.calm) { show(p); return }
        script { visit(p) }
        morph(p)
        play(1, listOf(Cue(1200) { morph(Pose.Song) }, Cue(2300) { morph(p) }, Cue(500) { })) { }
    }

    // Examples in turn, twice
    fun examples(list: List<Pose>, told: (Pose?) -> Unit) {
        if (quiet) { script(null); told(list[0]); morph(list[0]); return }
        script { examples(list, told) }
        morph(Pose.Awake)
        val out = ArrayList(blink(700))
        for (p in list) {
            out.add(Cue(if (p == list[0]) 700 else 2300) { told(p); morph(p) })
            if (p == Pose.Timer) repeat(2) { out.add(Cue(1000) { count-- }) }
        }
        out.add(Cue(1000) { told(null); morph(Pose.Awake) })
        play(2, out) { }
    }

    // One gesture, then its still picture
    fun teach(s: Step) {
        if (prefs.calm) { script(null); settle(s); return }
        script { teach(s) }
        morph(if (s == Step.Page || s == Step.Close) Pose.Home else shut())
        play(if (s == Step.Page) 2 else 3, lesson(s, true)) { settle(s) }
    }

    // Every gesture, in practice order
    fun story(list: List<Step>, told: (Step?) -> Unit) {
        if (quiet) { script(null); told(list[0]); settle(list[0]); return }
        script { story(list, told) }
        morph(shut())
        val out = ArrayList<Cue>()
        for (s in list) {
            out.add(Cue(300) { told(s) })
            out.addAll(lesson(s, false))
        }
        out.add(Cue(400) { told(null) })
        play(2, out) { }
    }

    // Nothing moves after this
    fun stop() {
        removeCallbacks(next)
        Choreographer.getInstance().removeFrameCallback(frame)
        running = false
        holding = false
        dance = 0f
        fa.target = 0f
        for (s in springs) s.snap(s.target)
        invalidate()
    }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        minute.run()
    }

    override fun onDetachedFromWindow() {
        removeCallbacks(minute)
        stop()
        super.onDetachedFromWindow()
    }

    // The closed island this phone would show
    private fun shut() = if (prefs.idleEyes) Pose.Awake else Pose.Pill

    // Clears the script, keeps the shape
    private fun script(repeat: (() -> Unit)?) {
        removeCallbacks(next)
        lift()
        still = null
        again = repeat
        lid.target = 1f
        if (slide.target != 0f) slide.snap(0f)
        count = 272L
        read()
        touchable()
        invalidate()
    }

    private fun play(times: Int, list: List<Cue>, then: () -> Unit) {
        cues = list
        at = 0
        left = times
        rest = then
        postDelayed(next, list[0].wait)
    }

    private fun settle(s: Step) {
        still = s
        morph(if (s == Step.Page) Pose.Home else shut())
        slide.target = 0f
        if (!prefs.calm) wake()
        invalidate()
    }

    private fun blink(wait: Long) = listOf(Cue(wait) { lid.target = 0.12f }, Cue(110) { lid.target = 1f })

    // Alone: returns to its own start
    private fun lesson(s: Step, alone: Boolean): List<Cue> = when (s) {
        Step.Open -> listOf(
            Cue(500) { appear(TIP_X, TIP_Y) }, Cue(620) { fp.target = 1f }, Cue(150) { lift(); slide.snap(0f); morph(Pose.Home) },
        ) + if (alone) listOf(Cue(1700) { morph(shut()) }, Cue(500) { }) else listOf(Cue(900) { })
        Step.Page -> swipe(98f, -74f, 1f) + if (alone) swipe(-74f, 98f, 0f) else emptyList()
        Step.Close -> listOf(
            Cue(500) { appear(0f, 178f) }, Cue(450) { fp.target = 1f },
            Cue(170) { drag(0f, 78f); tall.to(140f, MOVE) }, Cue(380) { lift(); morph(shut()) },
        ) + if (alone) listOf(Cue(1400) { morph(Pose.Home) }, Cue(500) { }) else listOf(Cue(900) { })
        Step.Menu -> listOf(
            Cue(500) { appear(TIP_X, TIP_Y) }, Cue(620) { fp.target = 1f; held = 0f; holding = true },
            Cue(560) { morph(Pose.Menu) }, Cue(420) { lift() }, Cue(1700) { morph(shut()) }, Cue(500) { },
        )
    }

    private fun swipe(x0: Float, x1: Float, tab: Float) = listOf(
        Cue(500) { appear(x0, SWIPE_Y) }, Cue(450) { fp.target = 1f },
        Cue(170) { drag(x1, SWIPE_Y); slide.to(tab, MOVE) }, Cue(560) { lift() }, Cue(900) { },
    )

    private fun appear(x: Float, y: Float) {
        fx.snap(x + 34f)
        fy.snap(y + 40f)
        drag(x, y)
        fa.target = 1f
    }

    private fun drag(x: Float, y: Float) {
        fx.to(x, MOVE)
        fy.to(y, MOVE)
    }

    private fun lift() {
        fp.target = 0f
        fa.target = 0f
        holding = false
    }

    private fun morph(p: Pose) {
        if (p != to) {
            from = to
            to = p
            mix.snap(0f)
        }
        val t = if (p.h > tall.value) OPEN else SHUT
        wide.to(p.w, t)
        neck.to(throat(p), t)
        tall.to(p.h, t)
        split.to(if (p.h > PILL) BAR else TOP, t)
        mix.target = 1f
        if (p == Pose.Song || p == Pose.Lyric) dance = 2.2f
        if (prefs.calm) { dance = 0f; for (s in springs) s.snap(s.target); invalidate() } else wake()
    }

    // Panels hang from the closed island
    private fun throat(p: Pose) = if (p.w == PANEL) shut().w else p.neck

    private fun wake() {
        if (running) return
        running = true
        last = 0L
        Choreographer.getInstance().postFrameCallback(frame)
    }

    private fun step(ns: Long) {
        val dt = if (last == 0L) 1f / 60f else ((ns - last) / 1e9f).coerceIn(0f, 0.05f)
        last = ns
        var live = false
        for (s in springs) live = s.step(dt) or live
        if (holding && held < 1f) { held = min(1f, held + dt / 0.5f); live = true }
        if (dance > 0f) { dance = max(0f, dance - dt); live = true }
        invalidate()
        if (live) Choreographer.getInstance().postFrameCallback(frame) else running = false
    }

    override fun onDraw(c: Canvas) {
        // Scaled for where a resize will end
        val k = min(width / SPAN, measuredHeight / (RIM + low))
        // Any shorter is no phone
        if (k <= 0f || measuredHeight < least) return
        c.save()
        c.translate(width / 2f, RIM * k)
        c.scale(k, k)
        phone(c, measuredHeight / k - RIM)
        ghost(c)
        island(c)
        guide(c)
        finger(c)
        c.restore()
    }

    // Only the top; the view crops it
    private fun phone(c: Canvas, end: Float) {
        box.set(-BODY, 0.75f - RIM, BODY, FAR)
        solid.color = Color.BLACK
        c.drawRoundRect(box, 46f, 46f, solid)
        line.color = EDGE
        line.strokeWidth = 1.5f
        c.drawRoundRect(box, 46f, 46f, line)
        box.set(-SCREEN, 0f, SCREEN, FAR)
        solid.color = PLATE
        c.drawRoundRect(box, 38f, 38f, solid)
        // Two quiet hills as wallpaper
        c.save()
        c.clipRect(-SCREEN, 200f, SCREEN, FAR)
        solid.color = Color.rgb(97, 97, 102)
        c.drawCircle(96f, 580f, 260f, solid)
        solid.color = Color.rgb(90, 90, 95)
        c.drawCircle(-80f, 690f, 290f, solid)
        c.restore()
        val x = SCREEN - 30f
        line.color = INK
        line.strokeWidth = 1.3f
        c.drawRoundRect(x - 24f, CY - 6f, x - 2.5f, CY + 6f, 3.6f, 3.6f, line)
        solid.color = INK
        c.drawRoundRect(x - 1.2f, CY - 2f, x + 0.8f, CY + 2f, 1f, 1f, solid)
        c.drawRoundRect(x - 22f, CY - 4f, x - 22f + 17.5f * level, CY + 4f, 2f, 2f, solid)
        // Large clock only where nothing covers it
        val y = max(low + 52f, min(258f, end - 60f))
        if (y > end - 60f) { ui.text(c, time, ui.compact, 30f - SCREEN, ui.baseline(ui.compact, CY), 90f, 1f); return }
        ui.centered(c, day, ui.title, 0f, y - 42f, SCREEN * 2, 1f)
        ui.centered(c, time, clock, 0f, y, SCREEN * 2, 0.75f)
    }

    // The neck ends at the split
    private fun contour(w: Float, n: Float, h: Float, split: Float) {
        body.rewind()
        val t = if (h < PILL) CY - h / 2 else TOP
        // Too short a neck looks boxy
        val flat = split < TOP + 6f
        Contour.outline(pen, -w / 2, t, w / 2, t + h, -n / 2, n / 2, if (flat) t else split, if (flat) 24f else PILL / 2, 24f, 12f, true)
    }

    private fun island(c: Canvas) {
        val h = tall.value
        val n = neck.value
        contour(max(n, wide.value), n, h, split.value)
        val touch = to.h <= PILL && abs(fx.value) < 40f && fy.value < BAR
        val s = if (touch) 1f - 0.05f * fp.value * fa.value.coerceIn(0f, 1f) else 1f
        c.save()
        c.scale(s, s, 0f, CY)
        solid.color = Color.BLACK
        c.drawPath(body, solid)
        val m = mix.value.coerceIn(0f, 1f)
        val p = if (m < 0.5f) from else to
        // Contents fade as the panel shuts
        val a = abs(m * 2 - 1f) * (1f - (p.h - h) / 80f).coerceIn(0f, 1f)
        c.save()
        c.clipPath(body)
        if (a > 0f) paint(c, p, a)
        c.restore()
        lens(c)
        if (from == Pose.Ring && m < 1f) ring(c, 1f - m)
        if (to == Pose.Ring) ring(c, m)
        c.restore()
    }

    private fun lens(c: Canvas) {
        solid.color = Color.rgb(22, 22, 25)
        c.drawCircle(0f, CY, HOLE / 2 - 2f, solid)
        solid.color = Color.rgb(44, 44, 50)
        c.drawCircle(0f, CY, 4f, solid)
    }

    private fun ring(c: Canvas, a: Float) {
        val r = HOLE / 2 + 4f
        line.strokeWidth = 3f
        line.color = ui.alpha(Color.BLACK, 0.55f * a)
        c.drawCircle(0f, CY, r, line)
        line.color = ui.alpha(Color.WHITE, a)
        box.set(-r, CY - r, r, CY + r)
        c.drawArc(box, -90f, 360f * level, false, line)
    }

    private fun paint(c: Canvas, p: Pose, a: Float) {
        when (p) {
            Pose.Awake -> eyes(c, lid.value, a)
            Pose.Asleep -> eyes(c, 0.12f, a)
            Pose.Song -> song(c, a)
            Pose.Lyric -> { song(c, a); ui.centered(c, sung, ui.lyric, 0f, 57f, 224f, a) }
            Pose.Timer -> {
                ui.ring(c, -52f, CY, 9f, 3f, count / 300f, a)
                ui.textEnd(c, ui.clock(count * 1000), ui.compact, 63f, ui.baseline(ui.compact, CY), a)
            }
            Pose.Message -> message(c, a)
            Pose.Code -> card(c, Icon.Check, code, "SMS", copy, a)
            Pose.Prayer -> card(c, Icon.Moon, prayer, place, emptyList(), a)
            Pose.Drink -> card(c, Icon.Drop, drink, glasses, drank, a)
            Pose.Home -> pages(c, a, tall.value)
            Pose.Menu -> { box.set(X0, Y0, X1, Y0 + 148f); menu.drawPanel(c, box, a) }
            else -> Unit
        }
    }

    private fun eyes(c: Canvas, open: Float, a: Float) {
        val h = PILL * 0.42f * open.coerceIn(0.1f, 1f)
        val w = PILL * 0.22f
        val off = HOLE / 2 + (EYED - HOLE) / 2 * 0.55f
        for (i in -1..1 step 2) {
            box.set(i * off - w / 2, CY - h / 2, i * off + w / 2, CY + h / 2)
            ui.fill(c, box, w / 2, INK, a)
        }
    }

    private fun song(c: Canvas, a: Float) {
        box.set(-63f, CY - 11f, -41f, CY + 11f)
        cover(c, a)
        for (i in 0..3) {
            // Settles when the dance ends
            val move = sin((2.2f - dance) * 9f + i * 1.9f) * min(1f, dance * 2)
            val h = 9f + (i % 2) * 4f + 4f * move
            box.set(46f + i * 5f, CY - h / 2, 48.6f + i * 5f, CY + h / 2)
            ui.fill(c, box, 1.3f, INK, a)
        }
    }

    // Sample album art, drawn into the box
    private fun cover(c: Canvas, a: Float) {
        val s = box.width()
        val x = box.centerX()
        val y = box.centerY()
        ui.fill(c, box, s * 0.24f, Color.rgb(214, 214, 219), a)
        ui.dot(c, x, y, s * 0.27f, Color.rgb(58, 58, 64), a)
        ui.dot(c, x, y, s * 0.08f, Color.rgb(214, 214, 219), a)
    }

    private fun message(c: Canvas, a: Float) {
        ui.dot(c, X0 + 20f, Y0 + 20f, 20f, ui.fillStrong, a)
        ui.centered(c, initial, ui.heading, X0 + 20f, Y0 + 20f, 40f, a)
        val x = X0 + 52f
        ui.text(c, sender, ui.small, x, Y0 + 10f, X1 - x, a)
        ui.text(c, name, ui.title, x, Y0 + 27f, X1 - x, a)
        ui.text(c, words, ui.body, x, Y0 + 43f, X1 - x, a)
        box.set(x, Y0 + 57f, x + ui.wide(reply, ui.labelDark) + 48f, Y0 + 89f)
        ui.button(c, box, reply, a, true, Icon.Reply)
    }

    private fun card(c: Canvas, icon: Icon, title: String, detail: String, acts: List<Action>, a: Float) {
        ui.dot(c, X0 + 18f, Y0 + 18f, 18f, ui.fill, a)
        ui.icon(c, icon, X0 + 18f, Y0 + 18f, 19f, INK, a)
        val x = X0 + 48f
        if (detail.isEmpty()) ui.text(c, title, ui.title, x, ui.baseline(ui.title, Y0 + 18f), X1 - x, a)
        else {
            ui.text(c, title, ui.title, x, Y0 + 15f, X1 - x, a)
            ui.text(c, detail, ui.body, x, Y0 + 32f, X1 - x, a)
        }
        val w = (X1 - X0 - 8f * (acts.size - 1)) / max(1, acts.size)
        for (i in acts.indices) {
            box.set(X0 + i * (w + 8f), Y0 + 48f, X0 + i * (w + 8f) + w, Y0 + 84f)
            ui.button(c, box, acts[i].label, a, i == 0, acts[i].icon)
        }
    }

    // Home and its neighbour, one tab bar
    private fun pages(c: Canvas, a: Float, h: Float) {
        val s = slide.value
        // The arrow needs a dim page
        val dim = if (still == Step.Page) a * 0.18f else a
        val other = tabs.getOrNull(1)
        val low = TOP + h - 12f
        c.save()
        // A growing panel shows no overlap
        if (other != null) c.clipRect(-PANEL / 2, 0f, PANEL / 2, low - ui.tap)
        c.translate(-s * PANEL, 0f)
        box.set(X0, Y0, X1, Y0 + 100f)
        home.drawPanel(c, box, dim)
        c.translate(PANEL, 0f)
        if (other != null) beside(c, other, dim)
        c.restore()
        if (other == null) return
        box.set(8f - PANEL / 2, low - ui.tap, PANEL / 2 - 8f, low)
        bar.draw(c, tabs, box, home, other, s, a)
    }

    private fun beside(c: Canvas, s: Scene, a: Float) {
        if (s.id == Tab.Music.id) { player(c, a); return }
        ui.icon(c, s.tabIcon, X0 + 9f, Y0 + 9f, 16f, ui.sub, a)
        ui.text(c, nearby, ui.label, X0 + 26f, ui.baseline(ui.label, Y0 + 9f), 240f, a)
        box.set(X0, Y0 + 30f, X1, Y0 + 100f)
        ui.fill(c, box, ui.radiusRow, ui.fill, a)
    }

    private fun player(c: Canvas, a: Float) {
        box.set(X0, Y0, X0 + 44f, Y0 + 44f)
        cover(c, a)
        ui.text(c, track, ui.title, X0 + 56f, Y0 + 19f, 230f, a)
        ui.text(c, singer, ui.body, X0 + 56f, Y0 + 36f, 230f, a)
        box.set(X0, Y0 + 57f, X1, Y0 + 61f)
        ui.fill(c, box, 2f, ui.fillStrong, a)
        box.right = X0 + 118f
        ui.fill(c, box, 2f, INK, a)
        ui.icon(c, Icon.Prev, -64f, Y0 + 85f, 22f, INK, a)
        ui.icon(c, Icon.Pause, 0f, Y0 + 85f, 26f, INK, a)
        ui.icon(c, Icon.Next, 64f, Y0 + 85f, 22f, INK, a)
    }

    // Before or after, see-through
    private fun ghost(c: Canvas) {
        val p = when (still) { Step.Open, Step.Close -> Pose.Home; Step.Menu -> Pose.Menu; else -> return }
        contour(p.w, throat(p), p.h, BAR)
        solid.color = Color.argb(120, 0, 0, 0)
        c.drawPath(body, solid)
        c.save()
        c.clipPath(body)
        if (still == Step.Open) pages(c, 0.5f, p.h) else if (still == Step.Menu) paint(c, p, 0.5f)
        c.restore()
        line.color = ui.alpha(INK, 0.8f)
        line.strokeWidth = 1.5f
        line.pathEffect = dashes
        c.drawPath(body, line)
        line.pathEffect = null
    }

    // Start, direction, and end of a gesture
    private fun guide(c: Canvas) {
        when (still) {
            Step.Open -> { lead(c); tip(c, 0f, TIP_Y, true) }
            Step.Menu -> { lead(c); tip(c, 0f, TIP_Y, true); arc(c, 0f, TIP_Y, 1f, 1f) }
            Step.Page -> { tip(c, 98f, SWIPE_Y, false); arrow(c, 72f, SWIPE_Y, -44f, SWIPE_Y); tip(c, -74f, SWIPE_Y, true) }
            Step.Close -> { tip(c, 0f, 186f, false); arrow(c, 0f, 160f, 0f, 70f) }
            null -> Unit
        }
    }

    // Bent, so it is no swipe
    private fun lead(c: Canvas) {
        val x = shut().w / 2 + 12f
        mark.rewind()
        mark.moveTo(x, CY)
        mark.lineTo(x + 12f, CY)
        mark.quadTo(x + 26f, CY, x + 26f, CY + 14f)
        mark.lineTo(x + 26f, 56f)
        mark.moveTo(x + 18f, 48f)
        mark.lineTo(x + 26f, 56f)
        mark.lineTo(x + 34f, 48f)
        line.color = INK
        line.strokeWidth = 2.5f
        c.drawPath(mark, line)
    }

    private fun arrow(c: Canvas, x0: Float, y0: Float, x1: Float, y1: Float) {
        val dx = (x1 - x0).compareTo(0f) * 8f
        val dy = (y1 - y0).compareTo(0f) * 8f
        line.color = INK
        line.strokeWidth = 2.5f
        c.drawLine(x0, y0, x1, y1, line)
        mark.rewind()
        mark.moveTo(x1 - dx + dy, y1 - dy + dx)
        mark.lineTo(x1, y1)
        mark.lineTo(x1 - dx - dy, y1 - dy - dx)
        c.drawPath(mark, line)
    }

    private fun tip(c: Canvas, x: Float, y: Float, full: Boolean) {
        if (full) ui.dot(c, x, y, 13f, INK, 1f)
        line.strokeWidth = 2f
        line.color = if (full) Color.BLACK else INK
        c.drawCircle(x, y, 13f, line)
    }

    private fun arc(c: Canvas, x: Float, y: Float, frac: Float, a: Float) {
        line.strokeWidth = 3f
        line.color = ui.alpha(INK, a)
        box.set(x - 21f, y - 21f, x + 21f, y + 21f)
        c.drawArc(box, -90f, 360f * frac, false, line)
    }

    private fun finger(c: Canvas) {
        val a = fa.value.coerceIn(0f, 1f)
        if (a < 0.01f) return
        val r = 15f - 2f * fp.value
        ui.dot(c, fx.value, fy.value, r, INK, a)
        line.strokeWidth = 2f
        line.color = ui.alpha(Color.BLACK, a)
        c.drawCircle(fx.value, fy.value, r, line)
        if (holding) arc(c, fx.value, fy.value, held, a)
    }

    companion object {
        // Phone screen: three to one from black
        val PLATE = Color.rgb(104, 104, 109)
        val INK = Color.rgb(245, 245, 247)
        private val EDGE = Color.rgb(122, 122, 128)

        // Phone body around a 360-wide screen
        private const val SCREEN = 180f
        private const val RIM = 8.5f
        private const val BODY = SCREEN + RIM - 0.75f
        private const val SPAN = (SCREEN + RIM) * 2

        // Shortest crop that reads as a phone
        private const val LEAST = 116f
        private const val FAR = 900f
        private const val TOP = 7f
        private const val PILL = 32f
        private const val CY = TOP + PILL / 2
        private const val HOLE = 22f
        private const val BAR = 44f
        private const val IDLE = 70f
        private const val EYED = 109f
        private const val WINGS = 153f
        private const val PANEL = 328f

        // Panel contents
        private const val X0 = -148f
        private const val X1 = 148f
        private const val Y0 = 60f

        private const val TIP_X = 3f
        private const val TIP_Y = CY + 8f
        private const val SWIPE_Y = Y0 + 48f

        private val OPEN = Tune(300f, 29f)
        private val SHUT = Tune(420f, 41f)
        private val MOVE = Tune(70f, 15f)
    }
}

// One resting shape, small and still
@SuppressLint("ViewConstructor")
class TourShape(context: Context, private val key: String) : View(context) {
    private val d = resources.displayMetrics.density
    private val solid = Paint(Paint.ANTI_ALIAS_FLAG)
    private val line = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeCap = Paint.Cap.ROUND; color = TourArt.INK }

    override fun onDraw(c: Canvas) {
        val w = width.toFloat()
        val h = height.toFloat()
        solid.color = TourArt.PLATE
        c.drawRoundRect(0f, 0f, w, h, 16 * d, 16 * d, solid)
        solid.color = Color.BLACK
        if (key == "pill") c.drawRoundRect(w / 2 - 25 * d, h / 2 - 11.5f * d, w / 2 + 25 * d, h / 2 + 11.5f * d, 11.5f * d, 11.5f * d, solid)
        c.drawCircle(w / 2, h / 2, 8 * d, solid)
        solid.color = Color.rgb(44, 44, 50)
        c.drawCircle(w / 2, h / 2, 3 * d, solid)
        if (key == "ring") {
            line.strokeWidth = 3 * d
            val r = 12.5f * d
            c.drawArc(w / 2 - r, h / 2 - r, w / 2 + r, h / 2 + r, -90f, 270f, false, line)
        }
        if (!isSelected) return
        line.strokeWidth = 2 * d
        c.drawRoundRect(d, d, w - d, h - d, 15 * d, 15 * d, line)
        solid.color = TourArt.INK
        c.drawCircle(w - 18 * d, h - 18 * d, 9 * d, solid)
        Icons.draw(c, Icon.Check, w - 18 * d, h - 18 * d, 12 * d, Color.BLACK)
    }
}

// Gesture sign; the dot is a finger
@SuppressLint("ViewConstructor")
class TourMove(context: Context, private val step: Step, private val ink: Int) : View(context) {
    private val p = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = ink; strokeWidth = 2f; strokeCap = Paint.Cap.ROUND; strokeJoin = Paint.Join.ROUND }
    private val path = Path()

    override fun onDraw(c: Canvas) {
        c.scale(width / 24f, height / 24f)
        path.rewind()
        val (y, r) = if (step == Step.Close) 19f to 3.5f else 12f to if (step == Step.Page) 3.5f else 4.5f
        p.style = Paint.Style.FILL
        c.drawCircle(12f, y, r, p)
        p.style = Paint.Style.STROKE
        when (step) {
            Step.Open -> c.drawCircle(12f, 12f, 9f, p)
            Step.Menu -> c.drawArc(3f, 3f, 21f, 21f, -90f, 270f, false, p)
            Step.Page -> { bend(5f, 8f, 1.5f, 12f, 5f, 16f); bend(19f, 8f, 22.5f, 12f, 19f, 16f) }
            Step.Close -> { bend(7.5f, 7f, 12f, 2.5f, 16.5f, 7f); path.moveTo(12f, 3f); path.lineTo(12f, 11.5f) }
        }
        c.drawPath(path, p)
    }

    private fun bend(x0: Float, y0: Float, x1: Float, y1: Float, x2: Float, y2: Float) {
        path.moveTo(x0, y0)
        path.lineTo(x1, y1)
        path.lineTo(x2, y2)
    }
}
