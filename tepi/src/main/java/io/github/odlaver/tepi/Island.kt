package io.github.odlaver.tepi

import android.animation.ValueAnimator
import android.annotation.SuppressLint
import android.app.ActivityOptions
import android.app.KeyguardManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.res.Configuration
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Path
import android.graphics.PixelFormat
import android.graphics.RectF
import android.hardware.display.DisplayManager
import android.os.BatteryManager
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.provider.Settings
import android.view.Choreographer
import android.view.Display
import android.view.Gravity
import android.view.MotionEvent
import android.view.VelocityTracker
import android.view.View
import android.view.WindowInsets
import android.view.WindowManager
import io.github.odlaver.tepi.scene.Action
import io.github.odlaver.tepi.scene.HomeRow
import io.github.odlaver.tepi.scene.HomeScene
import io.github.odlaver.tepi.scene.Host
import io.github.odlaver.tepi.scene.MenuScene
import io.github.odlaver.tepi.scene.Message
import io.github.odlaver.tepi.scene.MessageScene
import io.github.odlaver.tepi.scene.MusicRow
import io.github.odlaver.tepi.scene.MusicScene
import io.github.odlaver.tepi.scene.Scene
import io.github.odlaver.tepi.scene.WriteScene
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min

// Overlay around the front camera; hosts scenes
@SuppressLint("ViewConstructor")
class Island(
    context: Context,
    probeCtx: Context?,
    private val display: Display,
    private val type: Int,
    media: Media,
    private val prefs: Prefs,
    verse: Verse,
) : View(context), Host {
    private enum class Kind { Hidden, Compact, Panel }

    private enum class Drag { None, Open, Close, Page, Slide, Spent }

    // One shape the island can rest in
    private class Aim {
        val box = RectF()
        var neck = 0f
        var split = 0f
        var rt = 0f
        var rb = 0f
        var gap = 0f
    }

    override val ui = Ui(context)
    override val ctx: Context get() = context
    private val wm = context.getSystemService(WindowManager::class.java)
    private val keyguard = context.getSystemService(KeyguardManager::class.java)
    private val main = Handler(Looper.getMainLooper())
    val scr = Screen(this, display, ui, prefs)
    private val glass = Glass(ui, prefs)

    // Accessibility window: above bar and lock
    val trusted get() = type == WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY

    override var locked = keyguard.isKeyguardLocked
        private set

    // Why nothing shows, for Periksa Tepi
    var reason = Hide.None
        private set

    // Last hide outside the lock screen
    var lastHide = Hide.None
        private set
    var lastHideAt = 0L
        private set
    private var quiet = Hide.None
    private var idle = "pill"

    // Locking changes what may be shown
    private var dark = !Power.screenOn
    private var listening = false
    private val again = Runnable { refresh() }
    private val lockWatch = object : BroadcastReceiver() {
        override fun onReceive(c: Context, i: Intent) {
            dark = i.action == Intent.ACTION_SCREEN_OFF
            // Always-on displays may keep the last frame
            visibility = if (dark) INVISIBLE else VISIBLE
            if (dark) { opened = null; input?.close(); awake = false; let() } else askBars()
            refresh()
            // Some phones lock and unlock late
            if (!dark) main.postDelayed(again, 400)
        }
    }

    // Scenes
    val music = MusicScene(this, media, prefs, verse)
    val messages = MessageScene(this)
    val home = HomeScene(this) { homeActions() }
    private val menu = MenuScene(this) { menuItems() }
    private val write = WriteScene(this) { input?.reveal(it, now.bottom) }
    private val scenes = arrayListOf<Scene>(messages, music)
    val menuExtras = ArrayList<() -> Action?>()
    val homeExtras = ArrayList<() -> Action?>()

    // First long hide explains itself once
    var onFullHint: () -> Unit = {}

    // Panel opened or closed
    var onPanel: () -> Unit = {}
    private var wasPanel = false
    private val panelTold = Runnable { onPanel() }
    val panelUp get() = kind == Kind.Panel

    // Practice follows gestures; the island stays
    var onStep: ((Step) -> Unit)? = null
        set(v) { field = v; if (v == null) armClose() else main.removeCallbacks(closePanel); refresh() }

    private val baseFlags = WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
        WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or
        WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS or
        WindowManager.LayoutParams.FLAG_WATCH_OUTSIDE_TOUCH or
        WindowManager.LayoutParams.FLAG_HARDWARE_ACCELERATED
    private val lp = WindowManager.LayoutParams(
        1, 1, type, baseFlags or WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE, PixelFormat.TRANSLUCENT,
    ).apply {
        gravity = Gravity.TOP or Gravity.LEFT
        title = "Tepi"
        if (Build.VERSION.SDK_INT >= 30) layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS
        else if (Build.VERSION.SDK_INT >= 28) layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
        if (Build.VERSION.SDK_INT >= 30) fitInsetsTypes = 0
        steady()
    }
    private var attached = false
    private var input: Input? = null

    // Shape, screen px
    private val l = Spring(0f, 0.3f)
    private val t = Spring(0f, 0.3f)
    private val r = Spring(0f, 0.3f)
    private val b = Spring(0f, 0.3f)
    private val rad = Spring(0f, 0.3f)
    private val neck = Spring(0f, 0.3f)
    private val split = Spring(0f, 0.3f)
    private val radB = Spring(0f, 0.3f)
    private val gap = Spring(0f, 0.3f)
    private val bubbleK = Spring(0f, 0.004f, 420f, 30f)
    private val contentA = Spring(0f, 0.004f, 520f, 46f)
    private val bodyA = Spring(1f, 0.004f, 700f, 53f)
    private val lid = Spring(1f, 0.01f, 900f, 50f)
    private val press = Spring(1f, 0.001f, 900f, 48f)
    private val slide = Spring(0f, 0.3f)
    private val turnK = Spring(1f, 0.004f)
    private val coverK = Spring(0f, 0.004f, 420f, 41f)
    private val shaped = arrayOf(l, t, r, b, rad, neck, split, radB, gap)
    private val extras = arrayOf(bubbleK, contentA, lid, press, slide, turnK, coverK)
    private val shapeKey = FloatArray(shaped.size + 1) { Float.NaN }
    private val goal = Aim()
    private var rowWide = 0f
    private val from = Aim()
    private val to = Aim()
    private val low = Aim()

    // Vertical edges wait for the horizontal ones
    private var lateTune: Tune? = null
    private var lateAt = 0L
    private var snapNext = false

    // State
    private var kind = Kind.Hidden
    private var primary: Scene? = null
    private var second: Scene? = null
    private var opened: Scene? = null
        set(v) {
            val was = field
            field = v
            // No field without its body
            if (was === write && v !== write) input?.leave()
        }
    private var shownKey = ""
    private var wantedKey = ""
    private var shownScene: Scene? = null
    private var shownKind = Kind.Hidden
    private var adopt = false
    private var fullscreen = false
    private var fullAt = 0L
    private var lastTouch = 0L

    // Pages to swipe, and those still drawn
    private var tabs: List<Scene> = emptyList()
    private var foot: List<Scene> = emptyList()
    private var order: List<Tab> = emptyList()
    private val bar = TabBar(ui) { context.getString(it) }
    private val barBox = RectF()
    private var tabFrom: Scene? = null

    // A message came while a finger pulled
    private var called = false

    // Panel frame kept while its content fades
    private val layout = RectF()
    override var room = 0f
        private set

    private val now = RectF()
    private val bubble = RectF()
    private val shape = Path()
    private val inner = Path()
    private val pen = PathPen(shape)
    private val innerPen = PathPen(inner)
    private val box = RectF()
    private val loc = IntArray(2)
    private val zoneL = RectF()
    private val zoneR = RectF()
    private val content = RectF()

    // Calibration page is open
    var calibrating = false
        set(v) { field = v; refresh(); invalidate() }

    init {
        home.rows.add(MusicRow(this, music, media))
        importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_YES
        isClickable = true
        restyle()
        sort()
    }

    private fun sort() { order = Tab.order(prefs).filter { Tab.on(prefs, it) } }

    fun register(scene: Scene, homeRow: HomeRow? = null) {
        scenes.add(scene)
        if (homeRow != null) home.rows.add(homeRow)
    }

    // Throws when Android refuses the window
    fun attach() {
        if (attached) return
        scr.measure()
        aim(Kind.Hidden, null, false, goal)
        snap(goal)
        place(scr.hole, false)
        visibility = if (dark) INVISIBLE else VISIBLE
        wm.addView(this, lp)
        attached = true
        try {
            val f = IntentFilter().apply {
                addAction(Intent.ACTION_SCREEN_ON); addAction(Intent.ACTION_SCREEN_OFF); addAction(Intent.ACTION_USER_PRESENT)
            }
            if (Build.VERSION.SDK_INT >= 33) context.applicationContext.registerReceiver(lockWatch, f, Context.RECEIVER_NOT_EXPORTED)
            else context.applicationContext.registerReceiver(lockWatch, f)
            listening = true
        } catch (_: Exception) { }
        watchBattery()
        if ((trusted || Build.VERSION.SDK_INT < 30) && Settings.canDrawOverlays(context)) probe?.attach()
        try { displays.registerDisplayListener(turnWatch, main) } catch (_: Exception) { }
        refresh()
    }

    fun detach() {
        music.release()
        if (!attached) return
        attached = false
        input?.close()
        watched()
        beat.stop()
        main.removeCallbacksAndMessages(null)
        Choreographer.getInstance().removeFrameCallback(frame)
        ticking = false
        try { displays.unregisterDisplayListener(turnWatch) } catch (_: Exception) { }
        try { wm.removeView(this) } catch (_: Exception) { }
        if (listening) { try { context.applicationContext.unregisterReceiver(lockWatch) } catch (_: Exception) { }; listening = false }
        probe?.detach()
        unwatchBattery()
    }

    fun show(m: Message) {
        // Android pops quiet ones up itself
        if (!m.quiet) {
            if (quiet == Hide.None && opened != null && opened !== messages && opened !== write && onStep == null) opened = null
            if (led()) called = true
        }
        messages.show(m)
    }

    fun mediaChanged() = music.changed()

    fun prefsChanged() {
        scr.measure()
        restyle()
        sort()
        music.changed()
        if (attached) watchBattery()
        refresh()
    }

    // Look only, and show the result
    fun lookChanged() {
        scr.measure()
        restyle()
        if (opened == null) openHome() else { lastTouch = SystemClock.uptimeMillis(); armClose(); refresh() }
    }

    // Battery for the camera ring
    private var level = -1
    private var charging = false
    private var batteryOn = false
    private val battery = object : BroadcastReceiver() {
        override fun onReceive(c: Context, i: Intent) {
            val at = i.getIntExtra(BatteryManager.EXTRA_LEVEL, -1) * 100 / max(1, i.getIntExtra(BatteryManager.EXTRA_SCALE, 100))
            val ch = i.getIntExtra(BatteryManager.EXTRA_PLUGGED, 0) != 0
            if (at == level && ch == charging) return
            level = at; charging = ch
            if (kind == Kind.Hidden) invalidate()
        }
    }

    // Ring only: battery broadcasts otherwise unneeded
    private fun watchBattery() {
        val want = prefs.idleShape == "ring"
        if (want == batteryOn) return
        if (!want) { unwatchBattery(); return }
        try {
            context.applicationContext.registerReceiver(battery, IntentFilter(Intent.ACTION_BATTERY_CHANGED))?.let { battery.onReceive(context, it) }
            batteryOn = true
        } catch (_: Exception) { }
    }

    private fun unwatchBattery() {
        if (!batteryOn) return
        try { context.applicationContext.unregisterReceiver(battery) } catch (_: Exception) { }
        batteryOn = false
    }

    // Theme, material, and accent into Ui
    override fun restyle() {
        val night = (resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK) == Configuration.UI_MODE_NIGHT_YES
        Skin(prefs, night).dress(ui, glass)
        input?.paint()
        backdrop()
        shapeKey[0] = Float.NaN
        invalidate()
    }

    // Plain black stays plain
    private var softOf: android.graphics.Bitmap? = null
    private var softDark = false
    private fun backdrop() {
        val art = if (glass.thick || prefs.accent == "cover") ui.coverArt else null
        if (art === softOf && softDark == ui.dark) return
        softOf = art
        softDark = ui.dark
        if (art == null) { glass.backdrop(null); return }
        val dark = ui.dark
        Thread {
            val soft = Glass.soften(art, dark)
            main.post { if (softOf === art && softDark == dark) { glass.backdrop(soft); invalidate() } }
        }.start()
    }

    // Screen stays lit until turned off
    var awake = false
        set(v) { field = v; refresh() }

    fun openHome() = expand(home)

    // Bottom of the open panel
    val panelEnd get() = if (kind == Kind.Panel) goal.box.bottom else 0f

    // Host
    override fun expand(scene: Scene) {
        // Already open: slide over to that tab
        if (kind == Kind.Panel && opened != null && drag == Drag.None && scene in foot && primary in foot) { jump(scene); return }
        opened = scene
        tabFrom = null
        turnK.snap(1f)
        lastTouch = SystemClock.uptimeMillis()
        armClose()
        refresh()
    }

    override fun collapse() {
        if (opened == null) return
        opened = null
        refresh()
    }

    override fun open(i: Intent) = if (locked) Open.unlocked(context) { start(i) } else start(i)

    private fun start(i: Intent) {
        try { context.startActivity(i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) } catch (_: Exception) { }
    }

    override fun unlock() = Open.unlocked(context) { }

    // This page is open and visible
    fun reads(s: Scene?) = s != null && attached && !dark && kind == Kind.Panel && primary === s

    // Such a card would show now
    fun shows(priority: Int, loud: Boolean) = attached && !dark && Show.passes(quiet, priority, loud)

    @Suppress("DEPRECATION")
    override fun send(p: PendingIntent) {
        try {
            if (Build.VERSION.SDK_INT >= 34) {
                val o = ActivityOptions.makeBasic().setPendingIntentBackgroundActivityStartMode(ActivityOptions.MODE_BACKGROUND_ACTIVITY_START_ALLOWED)
                p.send(context, 0, null, null, null, null, o.toBundle())
            } else p.send()
        } catch (_: Exception) { }
    }

    override fun haptic() = feel { tap(it) }
    override fun tick() = feel { tick(it) }

    // Never from the lock screen
    private inline fun feel(what: Buzz.(View) -> Unit) { if (!locked) Buzz.what(this) }

    // The panel turns into the field's body
    private var before: Scene? = null
    override fun input(hint: String, initial: String, done: (String) -> Unit) {
        val card = input ?: Input(context, type, ui) { write.tall = it.toFloat(); refresh() }.also { input = it }
        card.close()
        write.tall = card.fill(hint, initial, fieldWide(), keep = !(trusted && keyguard.isKeyguardLocked)).toFloat()
        main.removeCallbacks(closePanel)
        before = opened
        opened = write
        refresh()
        card.alpha = if (shownScene === write) contentA.value.coerceIn(0f, 1f) else 0f
        card.show(fieldX(), fieldY()) { text ->
            if (opened === write) opened = before
            before = null
            armClose()
            refresh()
            done(text)
        }
    }

    // Measured from the body around it
    private fun fieldWide() = (write.panelWidth(widest) - ui.pad * 2).toInt()
    private fun fieldX() = (goal.box.left + ui.pad).toInt()
    private fun fieldY() = (scr.statusBottom + goal.gap + ui.s16).toInt()

    private val closePanel = Runnable {
        if (opened != null && opened !== write && !pressed && SystemClock.uptimeMillis() - lastTouch >= closeMs - 100) { opened = null; refresh() }
    }

    private val closeMs get() = prefs.closeSec * 1000L

    private fun armClose() {
        main.removeCallbacks(closePanel)
        if (onStep == null) main.postDelayed(closePanel, closeMs)
    }

    private fun homeActions(): List<Action> {
        val out = ArrayList<Action>()
        for (f in homeExtras) f()?.let { out.add(it) }
        out.add(Action(context.getString(R.string.settings), icon = Icon.Gear, personal = true) { open(Intent(context, MainActivity::class.java)); collapse() })
        return out.filter { !(locked && it.personal) }.take(3)
    }

    private fun menuItems(): List<Action> {
        val out = ArrayList<Action>()
        for (f in menuExtras) f()?.let { out.add(it) }
        out.add(Action(context.getString(R.string.home), icon = Icon.Home) { main.post { openHome() } })
        if (prefs.hourLeft() > 0) out.add(Action(context.getString(R.string.unhide), icon = Icon.Eye) { hideHour(false) })
        else out.add(Action(context.getString(R.string.hide_hour), icon = Icon.Hide) { hideHour(true) })
        out.add(Action(context.getString(R.string.settings), icon = Icon.Gear, personal = true) { open(Intent(context, MainActivity::class.java)) })
        return out.filter { !(locked && it.personal) }
    }

    fun hideHour(on: Boolean) {
        prefs.hiddenUntil = if (on) System.currentTimeMillis() + Prefs.HOUR else 0L
        refresh()
    }

    // The hour ends on its own
    private fun armHour() {
        main.removeCallbacks(hourEnd)
        val left = prefs.hourLeft()
        if (left > 0) main.postDelayed(hourEnd, left + 50)
    }
    private val hourEnd = Runnable { refresh() }

    // Every token in Ui is measured once
    private val madeFor = Configuration(resources.configuration)

    override fun onConfigurationChanged(newConfig: Configuration?) {
        super.onConfigurationChanged(newConfig)
        val c = resources.configuration
        if (c.densityDpi != madeFor.densityDpi || c.fontScale != madeFor.fontScale || c.locales != madeFor.locales) {
            main.post { Listener.instance?.rehost() }
            return
        }
        turned()
        restyle()
        askBars()
    }

    private val displays = context.getSystemService(DisplayManager::class.java)
    private val turnWatch = object : DisplayManager.DisplayListener {
        override fun onDisplayAdded(id: Int) = Unit
        override fun onDisplayRemoved(id: Int) = Unit

        // Refresh-rate switches land here too
        override fun onDisplayChanged(id: Int) {
            if (id != display.displayId || !attached || !scr.moved()) return
            turned()
            askBars()
        }
    }

    // Old coordinates mean nothing after a turn
    private fun turned() {
        scr.measure()
        snapNext = true
        val field = input?.takeIf { opened === write }
        field?.let { write.tall = it.fit(fieldWide()).toFloat() }
        refresh()
        field?.move(fieldX(), fieldY())
    }

    // Android 9 learns the cutout only here
    override fun onApplyWindowInsets(insets: WindowInsets): WindowInsets {
        if (Build.VERSION.SDK_INT >= 30) { if (!trusted) full(Probe.sense(insets, scr)) }
        else if (Build.VERSION.SDK_INT == 28) main.post { if (attached && scr.learn()) turned() }
        return super.onApplyWindowInsets(insets)
    }

    // Accessibility windows never see the status bar
    private val probe: Probe? = (if (trusted) probeCtx else context)?.let { c -> Probe(c, scr) { full(it) } }

    // Built before overlay access was given
    val blind get() = trusted && probe == null

    // Fullscreen can be detected here
    val seesBars get() = probe?.on == true || (!trusted && Build.VERSION.SDK_INT >= 30)

    private fun askBars() {
        probe?.ask()
        if (!trusted) requestApplyInsets()
    }

    // Hide at once; return when bars stay
    private fun full(on: Boolean) {
        main.removeCallbacks(back)
        if (!on) { if (fullscreen) main.postDelayed(back, BACK_MS); return }
        if (fullscreen) return
        fullscreen = true
        if (prefs.hideFullscreen && !locked) opened = null
        refresh()
    }

    private val back = Runnable {
        fullscreen = false
        val long = quiet == Hide.Fullscreen && SystemClock.elapsedRealtime() - fullAt > HINT_MS
        refresh()
        if (long && prefs.hideFullscreen && !locked && !prefs.bool("hint.full", false)) { prefs.set("hint.full", true); onFullHint() }
    }

    private fun choose() {
        locked = keyguard.isKeyguardLocked
        val o = opened
        if (o != null && ((locked && o.personal) || (o !== home && o !== menu && !o.live() && !o.keepOpen()))) opened = null
        val look = Look(
            landscape = scr.landscape, fullscreen = fullscreen, locked = locked, trusted = trusted, hourLeft = prefs.hourLeft() > 0 && onStep == null,
            hideLandscape = prefs.hideLandscape, hideFullscreen = prefs.hideFullscreen, lockOn = prefs.bool("lockscreen", true),
            idle = prefs.idleShape, lens = scr.lens,
        )
        reason = Show.reason(look)
        val was = quiet
        quiet = Show.quiet(look)
        if (quiet != was && quiet != Hide.None && !locked) { lastHide = quiet; lastHideAt = System.currentTimeMillis() }
        if (quiet != was && quiet == Hide.Fullscreen) fullAt = SystemClock.elapsedRealtime()
        idle = if (calibrating || onStep != null) "pill" else Show.idle(look)
        // Tile and field survive a leaving lock
        if (quiet == Hide.LockNeedsAccess && was != quiet && opened !== write) opened = null
        pick(opened, null)
        kind = picked
        primary = first
        second = next
        under = below()
    }

    // What a panel shrinks back to
    private var under: Scene? = null
    private fun below(): Scene? {
        var top: Scene? = null
        for (i in scenes.indices) {
            val s = scenes[i]
            if (!s.live() || s.card() || (locked && s.personal) || !Show.passes(quiet, s.priority, s.loud)) continue
            if (top == null || s.priority > top.priority) top = s
        }
        return top
    }

    // Highest priority wins; equals keep their order
    private var picked = Kind.Hidden
    private var first: Scene? = null
    private var next: Scene? = null
    private fun pick(open: Scene?, skip: Scene?) {
        first = open
        next = null
        if (open != null) { picked = Kind.Panel; return }
        for (i in scenes.indices) {
            val s = scenes[i]
            if (s === skip || !s.live() || (locked && s.personal) || !Show.passes(quiet, s.priority, s.loud)) continue
            val a = first
            val b = next
            if (a == null || s.priority > a.priority) { next = a; first = s } else if (b == null || s.priority > b.priority) next = s
        }
        val a = first
        picked = when { a == null -> Kind.Hidden; a.card() -> Kind.Panel; else -> Kind.Compact }
        if (picked != Kind.Compact || next?.card() == true || broad) next = null
    }

    // Open bouncy, close settled
    private fun tune(open: Boolean, across: Boolean): Tune = when {
        still() -> SNAP
        minimal -> MIN
        !open -> CLOSE
        prefs.motion == "smooth" -> SMOOTH_OPEN
        across -> OPEN_WIDE
        else -> OPEN_TALL
    }

    // Minim, or low-power mode
    private val minimal get() = prefs.motion == "min" || Power.low(prefs)

    // Animations off in system settings
    private fun still() = !ValueAnimator.areAnimatorsEnabled()

    private val floating get() = prefs.panelStyle == "floating"

    // Room left by bars, cutouts, and settings
    private val widest get() = min(scr.panelRight() - scr.panelLeft(), when {
        scr.big -> ui.dp(prefs.widthBigDp.toFloat())
        scr.landscape -> ui.dp(WIDE_DP)
        else -> ui.panelMax
    })

    // The system's charging pill is below
    private val broad get() = scr.shared && scenes.any { it.broad }

    // No lens to clear when floating
    private fun compactWidth(s: Scene?): Float {
        val w = (if (scr.lens) scr.pill.width() else ui.s12) + max(s?.wing() ?: 0f, scr.wingBase) * 2
        return if (broad) max(w, ui.dp(BROAD_DP)) else w
    }

    // Tab bar below the content
    private fun foot(list: List<Scene>) = if (list.size > 1) ui.dp(FOOT_DP) else 0f

    private fun aim(k: Kind, s: Scene?, open: Boolean, out: Aim) {
        val pill = scr.pill
        val hole = scr.hole
        val cx = hole.centerX()
        out.rt = pill.height() / 2
        out.rb = out.rt
        out.gap = 0f
        when (k) {
            Kind.Hidden -> {
                if (idle == "pill") { out.box.set(scr.rest); out.neck = scr.rest.width(); out.split = scr.rest.top }
                else { out.box.set(hole); out.neck = hole.width(); out.split = hole.top; out.rt = hole.height() / 2; out.rb = out.rt }
                return
            }
            Kind.Compact -> {
                val w = compactWidth(s)
                val row = s?.rowWidth() ?: 0f
                out.neck = w
                if (row > 0f) {
                    val bw = row.coerceIn(w, max(w, min(widest, ui.dp(ROW_WIDE_DP))))
                    out.box.set(cx - bw / 2, pill.top, cx + bw / 2, scr.statusBottom + ui.dp(ROW_DP))
                    out.split = scr.statusBottom; out.rb = ui.dp(18f)
                } else {
                    out.box.set(cx - w / 2, pill.top, cx + w / 2, pill.bottom)
                    out.split = pill.top
                }
            }
            Kind.Panel -> {
                if (floating) out.gap = ui.s8
                val frame = scr.statusBottom + out.gap + ui.s16 + ui.pad + if (open) foot(tabs) else 0f
                room = max(ui.dp(60f), scr.panelBottom() - frame)
                val w = s?.panelWidth(widest) ?: widest
                val h = min(s?.panelHeight(w - ui.pad * 2) ?: 0f, room)
                out.box.set(cx - w / 2, pill.top, cx + w / 2, frame + h)
                // The neck stays still between tabs
                out.neck = if (floating && !scr.shared) scr.rest.width() else min(compactWidth(under), w)
                out.split = scr.statusBottom; out.rb = ui.radiusPanel
            }
        }
        // Inside the screen, still on the camera
        var lo = if (k == Kind.Panel) scr.panelLeft() else ui.edge
        var hi = if (k == Kind.Panel) scr.panelRight() else scr.w - ui.edge
        if (scr.lens) { lo = min(lo, pill.left); hi = max(hi, pill.right) }
        if (out.box.left < lo) out.box.offset(lo - out.box.left, 0f)
        if (out.box.right > hi) out.box.offset(hi - out.box.right, 0f)
    }

    private fun snap(a: Aim) {
        l.snap(a.box.left); t.snap(a.box.top); r.snap(a.box.right); b.snap(a.box.bottom)
        neck.snap(a.neck); split.snap(a.split); rad.snap(a.rt); radB.snap(a.rb); gap.snap(a.gap)
    }

    private fun read(a: Aim) {
        a.box.set(l.value, t.value, r.value, b.value)
        a.neck = neck.value; a.split = split.value; a.rt = rad.value; a.rb = radB.value; a.gap = gap.value
    }

    private var busy = false
    private var redo = 0

    // The finger leads; changes wait
    private fun led() = pressed && !dark && drag != Drag.None && drag != Drag.Spent

    // Recompute the goal, start motion
    override fun refresh() {
        if (!attached || led()) return
        if (busy) { redo++; return }
        busy = true
        try {
            redo = 0
            do { val seen = redo; renew() } while (redo > seen && redo < 4)
        } finally { busy = false }
    }

    private fun renew() {
        choose()
        glass.shut = scr.shared
        if (panelUp != wasPanel) { wasPanel = panelUp; main.post(panelTold) }
        armHour()
        tabs = if (opened != null && opened !== menu && opened !== write) pages() else emptyList()
        val past = shownKind
        aim(kind, primary, opened != null, goal)
        if (kind == Kind.Panel) layout.set(goal.box) else restH = goal.box.height()
        if (kind == Kind.Compact && restH > scr.pill.height() + 1f) rowWide = goal.box.width()

        // Growing or shrinking decides the feel
        val open = goal.box.width() * goal.box.height() >= (r.target - l.target) * (b.target - t.target) - 1f
        val across = tune(open, true)
        val tall = tune(open, false)
        l.to(goal.box.left, across); r.to(goal.box.right, across); neck.to(goal.neck, across)
        rad.to(goal.rt, tall); radB.to(goal.rb, tall); gap.to(goal.gap, tall); split.to(goal.split, tall)
        lateTune = null
        if (open && drag == Drag.None && !minimal && tall !== SNAP && kind != Kind.Hidden) {
            // Width leads, height follows
            lateTune = tall
            lateAt = SystemClock.uptimeMillis() + LAG_MS
        } else { t.to(goal.box.top, tall); b.to(goal.box.bottom, tall) }
        if (tall === SNAP || snapNext) { snap(goal); lateTune = null; snapNext = false }

        bubbleK.target = if (second != null) 1f else 0f
        coverK.target = if (kind == Kind.Panel && primary === music) 1f else 0f
        // Beside the pill, whatever the row does
        val d = scr.pill.height()
        val from = neckLeft(goal.box, goal.neck)
        val x = from + goal.neck + ui.s8
        if (x + d > scr.w - ui.s4) bubble.set(from - ui.s8 - d, scr.pill.top, from - ui.s8, scr.pill.top + d)
        else bubble.set(x, scr.pill.top, x + d, scr.pill.top + d)

        wantedKey = "$kind:${primary?.id}"
        if (wantedKey == shownKey && opened != null) foot = tabs
        if (adopt) { adopt = false; take(); contentA.to(if (kind == Kind.Hidden) 0f else 1f, FADE_IN) }
        else if (wantedKey != shownKey) { contentA.to(0f, FADE_OUT); fly(past) }
        else if (kind != Kind.Hidden && contentA.target != 0f) contentA.to(1f, FADE_IN)
        if (flyer != null && flyer !== primary) land()
        if (kind != Kind.Hidden || idle == "pill") bodyA.to(1f, FADE_IN)
        contentDescription = primary?.describe()?.ifEmpty { null } ?: context.getString(R.string.tepi_app_name)
        armBlink()
        watched()

        if (dark || quiet == Hide.LockNeedsAccess) { rest(); return }
        // Nothing moved and nothing to redraw
        if (!ticking && kind == Kind.Hidden && shownKind == Kind.Hidden && wantedKey == shownKey && there() && bodyA.value == bodyA.target) { settle(); return }
        // Grow first; shrink once settled
        box.set(goal.box)
        box.union(l.value, t.value, r.value, b.value)
        if (second != null || bubbleK.value > 0.01f) box.union(bubble)
        if (kind == Kind.Hidden && idle == "ring") { ringBox(content); box.union(content) }
        place(box, kind != Kind.Hidden || hotspot())
        kick()
    }

    private fun there(): Boolean {
        for (s in shaped) if (abs(s.value - s.target) >= 0.5f) return false
        return true
    }

    // Unseen: jump to the end
    private fun rest() {
        ticking = false
        lateTune = null
        Choreographer.getInstance().removeFrameCallback(frame)
        beat.stop()
        snap(goal)
        for (s in extras) s.snap(s.target)
        lid.snap(1f)
        bodyA.snap(if (kind != Kind.Hidden || idle == "pill") 1f else 0f)
        take()
        contentA.snap(if (kind == Kind.Hidden) 0f else 1f)
        openness = if (kind == Kind.Panel) 1f else 0f
        land()
        beside = null
        slide.snap(0f)
        settle()
        invalidate()
    }

    private fun take() {
        shownKey = wantedKey
        shownScene = primary
        shownKind = kind
        foot = tabs
    }

    // Scenes learn when someone can see them
    private var eyeA: Scene? = null
    private var eyeB: Scene? = null
    private fun watched() {
        val on = attached && !dark && quiet != Hide.LockNeedsAccess && kind != Kind.Hidden
        val a = if (on) primary else null
        val b = if (on) second else null
        val oldA = eyeA
        val oldB = eyeB
        eyeA = a
        eyeB = b
        if (oldA != null && oldA !== a && oldA !== b) oldA.seen(false)
        if (oldB != null && oldB !== a && oldB !== b) oldB.seen(false)
        a?.small = false
        b?.small = true
        if (a != null && a !== oldA && a !== oldB) a.seen(true)
        if (b != null && b !== oldA && b !== oldB) b.seen(true)
    }

    // Shape close enough to its target
    private fun grown(): Float {
        val w = r.value - l.value
        val h = b.value - t.value
        val tw = max(1f, goal.box.width())
        val th = max(1f, goal.box.height())
        return min(min(w, tw) / max(w, tw), min(h, th) / max(h, th))
    }

    private fun ringBox(out: RectF) { out.set(scr.hole); out.inset(-ui.dp(7f), -ui.dp(7f)) }

    // The cover travels as one picture
    private var flyer: Scene? = null
    private val heroA = RectF()
    private val heroB = RectF()
    private var lowH = 0f
    private var highH = 0f

    private fun fly(past: Kind) {
        val s = primary ?: return
        if (minimal || still() || s !== shownScene || kind == past || kind == Kind.Hidden || past == Kind.Hidden) return
        if (kind == Kind.Panel) { aim(Kind.Compact, s, false, low); chart(s, low, layout) } else chart(s, goal, layout)
    }

    private fun chart(s: Scene, compact: Aim, panel: RectF) {
        zones(compact.box, compact.neck, zoneL, zoneR)
        frame(panel, goal.gap, box, foot)
        if (!s.hero(false, zoneL, heroA) || !s.hero(true, box, heroB)) return
        lowH = compact.box.height()
        highH = panel.height()
        flyer = s
        s.flying = true
    }

    private fun land() {
        flyer?.flying = false
        flyer = null
    }

    // Blink now and then while idle
    private val wake = Runnable { lid.to(1f, BLINK); kick() }
    private val blink = Runnable {
        if (winking()) {
            lid.to(0.12f, BLINK)
            main.postDelayed(wake, 110)
            kick()
        }
        armBlink()
    }

    private fun winking() = !dark && kind == Kind.Hidden && idle == "pill" && prefs.idleEyes && !minimal

    private fun armBlink() {
        main.removeCallbacks(blink)
        if (winking()) main.postDelayed(blink, 4000L + (Math.random() * 3000).toLong())
    }

    // Silenced: no invisible tap zone over games
    private fun hotspot() = prefs.cameraTap && quiet == Hide.None && (idle == "pill" || (trusted && scr.lens))

    // Window covers the moving shape only
    private fun place(rect: RectF, touch: Boolean) {
        val grow = if (kind == Kind.Hidden && touch) ui.s8 else 0f
        val x = (rect.left - grow).toInt() - 2
        // Strip above the pill takes taps
        val y = if (touch && rect.top < ui.dp(16f)) 0 else max(0, (rect.top - grow).toInt() - 2)
        window(x, y, max(1, (rect.right + grow).toInt() + 2 - x), max(1, (rect.bottom + grow).toInt() + 2 - y), touch)
    }

    // Android 12: untouchable overlays still block touches
    private fun park() = window(0, 0, 1, 1, false)

    // Each update calls into the system
    private fun window(x: Int, y: Int, w: Int, h: Int, touch: Boolean) {
        val f = baseFlags or (if (touch) 0 else WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE) or if (awake) WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON else 0
        if (lp.x == x && lp.y == y && lp.width == w && lp.height == h && lp.flags == f) return
        lp.x = x; lp.y = y; lp.width = w; lp.height = h; lp.flags = f
        if (attached) try { wm.updateViewLayout(this, lp) } catch (_: Exception) { }
    }

    // Motion per frame, the rest by timer
    private var ticking = false
    private var lastNs = 0L
    private val frame = Choreographer.FrameCallback { ns -> tick(ns) }
    private val beat = Beat(main, { wait() }, { invalidate() })

    private fun wait(): Long {
        if (ticking || dark || !attached || kind == Kind.Hidden || quiet == Hide.LockNeedsAccess) return -1
        val a = primary?.let { pause(it, kind == Kind.Panel) } ?: -1L
        val b = second?.let { pause(it, false) } ?: -1L
        return if (a < 0) b else if (b < 0) a else min(a, b)
    }

    private fun pause(s: Scene, panel: Boolean) = when (s.pace(panel)) {
        Pace.Still -> -1L
        Pace.Minute -> Beat.minute()
        Pace.Second -> s.due(panel)
        Pace.Frame -> s.gapMs
    }

    private fun kick() {
        if (ticking || dark || !attached) return
        ticking = true
        lastNs = 0
        beat.stop()
        if (Build.VERSION.SDK_INT >= 35) requestedFrameRate = REQUESTED_FRAME_RATE_CATEGORY_HIGH
        Choreographer.getInstance().postFrameCallback(frame)
    }

    private fun tick(ns: Long) {
        if (dark || !attached) { ticking = false; return }
        val dt = if (lastNs == 0L) 1f / 60f else ((ns - lastNs) / 1e9f).coerceIn(0f, 1f / 20f)
        lastNs = ns
        var moving = false
        lateTune?.let { tu ->
            if (SystemClock.uptimeMillis() >= lateAt) { t.to(goal.box.top, tu); b.to(goal.box.bottom, tu); lateTune = null }
            moving = true
        }
        for (s in shaped) moving = s.step(dt) or moving
        for (s in extras) moving = s.step(dt) or moving
        if (contentA.value <= 0.05f && contentA.target == 0f && shownKey != wantedKey) {
            take()
            if (kind == Kind.Hidden) contentA.snap(0f)
        }
        // Content waits for the shape
        if (shownKey == wantedKey && kind != Kind.Hidden && contentA.target == 0f) {
            if (grown() > 0.6f) contentA.to(1f, FADE_IN)
            moving = true
        }
        // Hidden: fade out at lens size
        if (kind == Kind.Hidden && idle != "pill" && drag == Drag.None) bodyA.to(if (r.value - l.value < scr.hole.width() * 1.25f) 0f else 1f, FADE_LENS)
        moving = bodyA.step(dt) or moving
        primary?.let { moving = it.step(dt) or moving }
        second?.let { moving = it.step(dt) or moving }
        shownScene?.let { if (it !== primary && it !== second) moving = it.step(dt) or moving }
        invalidate()
        if (moving) { Choreographer.getInstance().postFrameCallback(frame); return }
        ticking = false
        if (Build.VERSION.SDK_INT >= 35) requestedFrameRate = REQUESTED_FRAME_RATE_CATEGORY_NO_PREFERENCE
        if (drag == Drag.None) {
            land()
            beside = null
            settle()
        }
        beat.arm()
    }

    private fun settle() {
        if (kind == Kind.Hidden) when {
            quiet == Hide.LockNeedsAccess || dark -> park()
            idle == "pill" -> place(scr.rest, hotspot())
            idle == "ring" -> { ringBox(box); if (hotspot()) box.union(scr.pill); place(box, hotspot()) }
            hotspot() -> place(scr.pill, true)
            else -> park()
        }
        else {
            box.set(goal.box)
            if (second != null) box.union(bubble)
            place(box, true)
        }
    }

    // 0 compact, 1 full panel
    private var openness = 0f
    // Resting height panels grow from
    private var restH = 0f

    override fun onDraw(canvas: Canvas) {
        now.set(l.value, t.value, r.value, b.value)
        val ring = kind == Kind.Hidden && idle == "ring"
        val body = bodyA.value.coerceIn(0f, 1f)
        if (kind == Kind.Hidden && shownKind == Kind.Hidden && !ticking && body < 0.01f && !ring && !calibrating) { glass.warm(canvas); return }
        getLocationOnScreen(loc)
        canvas.save()
        canvas.translate(-loc[0].toFloat(), -loc[1].toFloat())
        // Pressed: the whole island gives a little
        val p = press.value
        if (p < 0.999f) canvas.scale(p, p, now.centerX(), scr.pill.centerY())
        val k = bubbleK.value.coerceIn(0f, 1f)
        val quick = glass.quick(canvas)
        if (quick == null) reshape(k)
        val a = contentA.value.coerceIn(0f, 1f)
        val pulling = drag == Drag.Open || drag == Drag.Close
        if (body > 0.01f) {
            val least = if (drag == Drag.Close) to.box.height() else restH
            val part = ((now.height() - least) / max(1f, layout.height() - least)).coerceIn(0f, 1f)
            // Between pages it stays fully open
            openness = if (drag == Drag.Open || (pulling && kind == Kind.Panel)) part else if (kind == Kind.Panel) max(openness, part) else min(openness, part)
            val song = openness * if (drag == Drag.Open && dragged === music) entering() else coverK.value.coerceIn(0f, 1f)
            if (gap.value > 0.5f && now.bottom - split.value > ui.dp(40f)) {
                box.set(now.left, split.value + gap.value, now.right, now.bottom)
                glass.shadow(canvas, box, ui.radiusPanel, body * openness)
            }
            val edged = prefs.outline || !scr.lens
            if (quick != null) {
                build(null, quick, 0f)
                quick.bubble(bubble.centerX(), bubble.centerY(), if (k > 0.01f) scr.pill.height() / 2 * k else 0f)
                glass.pour(canvas, quick, now, scr.statusBottom, body, openness, song, edged)
            } else glass.draw(canvas, shape, inner, now, scr.statusBottom, body, openness, song, edged, if (ticking) ((grown() - 0.9f) * 10f).coerceIn(0f, 1f) else 1f)
        }
        if (ring) drawRing(canvas, 1f - body)
        val whole = canvas.save()
        trim(canvas)
        if (kind == Kind.Hidden && idle == "pill" && prefs.idleEyes && !calibrating && drag == Drag.None) drawEyes(canvas, body)
        layer(canvas, shownScene, shownKind, if (pulling) a * leaving() else a, foot)
        if (pulling) layer(canvas, dragged, draggedKind, entering(), if (drag == Drag.Open) tabs else emptyList())
        val fly = flyer
        if (fly != null) {
            val q = ((now.height() - lowH) / max(1f, highH - lowH)).coerceIn(0f, 1f)
            box.set(mix(heroA.left, heroB.left, q), mix(heroA.top, heroB.top, q), mix(heroA.right, heroB.right, q), mix(heroA.bottom, heroB.bottom, q))
            fly.drawHero(canvas, box, body)
        }
        canvas.restoreToCount(whole)
        val sec = second
        if (k > 0.05f && sec != null && shownKind == Kind.Compact) {
            if (k < 0.99f) {
                edge.rewind()
                edge.addCircle(bubble.centerX(), bubble.centerY(), scr.pill.height() / 2 * k, Path.Direction.CW)
                canvas.clipPath(edge)
            }
            box.set(bubble)
            sec.drawBubble(canvas, box, k * a)
        }
        canvas.restore()
        if (calibrating) drawGuide(canvas)
    }

    // Rounded boxes clip without a mask
    private val edge = Path()
    private val radii = FloatArray(8)
    private fun trim(c: Canvas) {
        val wide = now.width() - neck.value > 1f
        val low = min(if (wide) radB.value else rad.value, min(now.width(), now.height()) / 2)
        for (i in 0..7) radii[i] = if (wide && i < 4) 0f else low
        edge.rewind()
        edge.addRoundRect(now, radii, Path.Direction.CW)
        c.clipPath(edge)
        if (!wide || flyer == null) return
        // The cover stays off the shoulders
        val left = neckLeft(now, neck.value)
        val foot = min(split.value, now.bottom)
        c.clipOutRect(now.left, now.top, left, foot)
        c.clipOutRect(left + neck.value, now.top, now.right, foot)
    }

    private fun layer(c: Canvas, s: Scene?, k: Kind, a: Float, pages: List<Scene>) {
        // The field window fades along
        if (a <= 0.01f && s === write) input?.reveal(0f, now.bottom)
        if (a <= 0.01f || s == null || k == Kind.Hidden) return
        c.save()
        // Content settles in from slightly small
        if (!minimal) { val sc = 0.94f + 0.06f * a; c.scale(sc, sc, now.centerX(), now.top) }
        if (k == Kind.Compact) {
            wings()
            s.drawCompact(c, zoneL, zoneR, a)
            if (now.bottom > scr.pill.bottom + 1f) {
                val rowA = ((now.bottom - scr.statusBottom) / ui.dp(ROW_DP)).coerceIn(0f, 1f) * a
                box.set(now.left, scr.statusBottom, now.right, now.bottom)
                // Final width, revealed as the row grows
                if (rowWide > box.width()) box.inset((box.width() - rowWide) / 2, 0f)
                if (rowA > 0.02f) s.drawRow(c, box, rowA)
            }
        } else {
            frame(layout, gap.value, content, pages)
            val off = slide.value
            val low = now.bottom - ui.s12
            // Pages slide behind the tab bar
            val pane = c.save()
            if (pages.size > 1) c.clipRect(now.left, now.top, now.right, low - ui.tap)
            c.translate(off, 0f)
            s.drawPanel(c, content, a)
            c.translate(-off, 0f)
            // The neighbour rides along with the finger
            beside?.let {
                val by = off + side * layout.width()
                box.set(content.left, content.top, content.right, content.top + besideH)
                c.translate(by, 0f)
                it.drawPanel(c, box, a)
                c.translate(-by, 0f)
            }
            c.restoreToCount(pane)
            if (pages.size > 1) {
                barBox.set(layout.left + ui.s8, low - ui.tap, layout.right - ui.s8, low)
                if (drag == Drag.Page) bar.draw(c, pages, barBox, s, beside ?: s, abs(off) / layout.width(), a)
                else bar.draw(c, pages, barBox, tabFrom ?: s, s, turnK.value, a)
            }
        }
        c.restore()
    }

    // Content area of a panel
    private fun frame(panel: RectF, gap: Float, out: RectF, pages: List<Scene>) =
        out.set(panel.left + ui.pad, scr.statusBottom + gap + ui.s16, panel.right - ui.pad, panel.bottom - ui.pad - foot(pages))

    // Battery ring around the lens
    private fun drawRing(c: Canvas, a: Float) {
        if (a < 0.01f) return
        val hole = scr.hole
        val rr = hole.width() / 2 + ui.dp(4f)
        // Dark track, wider for pale bars
        ui.stroke.strokeWidth = ui.dp(5f)
        ui.stroke.color = ui.alpha(Color.BLACK, a * 0.72f)
        c.drawCircle(hole.centerX(), hole.centerY(), rr, ui.stroke)
        ui.stroke.strokeWidth = ui.dp(3f)
        val frac = if (level < 0) 0f else level / 100f
        ui.stroke.color = ui.alpha(when {
            charging -> Color.rgb(52, 199, 89)
            level in 0..15 -> Color.rgb(255, 69, 58)
            else -> Color.WHITE
        }, a)
        box.set(hole.centerX() - rr, hole.centerY() - rr, hole.centerX() + rr, hole.centerY() + rr)
        c.drawArc(box, -90f, 360f * frac, false, ui.stroke)
    }

    // Tepi's eyes beside the camera
    private fun drawEyes(c: Canvas, a: Float) {
        val rest = scr.rest
        val hole = scr.hole
        val h = rest.height() * 0.42f * lid.value.coerceIn(0.1f, 1f)
        val w = rest.height() * 0.22f
        val y = rest.centerY()
        val off = hole.width() / 2 + (rest.width() / 2 - hole.width() / 2) * 0.55f
        for (i in -1..1 step 2) {
            val x = hole.centerX() + i * off
            box.set(x - w / 2, y - h / 2, x + w / 2, y + h / 2)
            ui.fill(c, box, w / 2, ui.ink, a)
        }
    }

    // Where the system says the camera is
    private fun drawGuide(c: Canvas) {
        c.save()
        c.translate(-loc[0].toFloat(), -loc[1].toFloat())
        ui.stroke.strokeWidth = ui.dp(1.5f)
        ui.stroke.color = ui.accent
        c.drawOval(scr.hole, ui.stroke)
        if (!scr.sysHole.isEmpty) {
            ui.stroke.strokeWidth = ui.dp(1f)
            ui.stroke.color = Color.argb(200, 255, 69, 58)
            c.drawRect(scr.sysHole, ui.stroke)
        }
        c.restore()
    }

    // Neck on the camera, inside the body
    private fun neckLeft(at: RectF, w: Float) = (scr.hole.centerX() - w / 2).coerceIn(at.left, max(at.left, at.right - w))

    // Both sides of the camera
    private fun zones(at: RectF, w: Float, outL: RectF, outR: RectF) {
        val pill = scr.pill
        val hole = scr.hole
        val left = neckLeft(at, w)
        // Keep content off the rounded ends
        val inset = max(ui.dp(7f), (pill.height() - ui.dp(22f)) / 2)
        val side = max(inset, pill.height() * 0.42f)
        val lo = left + side
        val hi = left + w - side
        val gapL = if (scr.lens) hole.left - ui.s12 else hole.centerX() - ui.s4
        val gapR = if (scr.lens) hole.right + ui.s12 else hole.centerX() + ui.s4
        val top = pill.top + inset
        val bottom = pill.bottom - inset
        val tight = ui.dp(16f)
        when {
            // Corner lens: both halves beside it
            gapL - lo < tight -> { val mid = (gapR + hi) / 2; outL.set(gapR, top, mid - ui.s4, bottom); outR.set(mid + ui.s4, top, hi, bottom) }
            hi - gapR < tight -> { val mid = (lo + gapL) / 2; outL.set(lo, top, mid - ui.s4, bottom); outR.set(mid + ui.s4, top, gapL, bottom) }
            else -> { outL.set(lo, top, gapL, bottom); outR.set(gapR, top, hi, bottom) }
        }
    }

    // Final wings ride the growing edges
    private fun wings() {
        val w = min(neck.value, now.width())
        if (kind != Kind.Compact || goal.neck <= w) { zones(now, w, zoneL, zoneR); return }
        zones(goal.box, goal.neck, zoneL, zoneR)
        val d = neckLeft(now, w) - neckLeft(goal.box, goal.neck)
        if (zoneL.left < scr.hole.right) zoneL.offset(d, 0f)
        if (zoneR.right > scr.hole.left) zoneR.offset(d + w - goal.neck, 0f)
    }

    // Still shapes reuse the last path
    private fun reshape(k: Float) {
        var same = shapeKey[shaped.size] == k
        for (i in shaped.indices) if (shapeKey[i] != shaped[i].value) { shapeKey[i] = shaped[i].value; same = false }
        if (same) return
        shapeKey[shaped.size] = k
        shape.rewind()
        build(pen, null, 0f)
        if (glass.thick) { inner.rewind(); build(innerPen, null, ui.dp(1.5f)) }
        if (k > 0.01f) shape.addCircle(bubble.centerX(), bubble.centerY(), scr.pill.height() / 2 * k, Path.Direction.CW)
    }

    // Same numbers for path and shader
    private fun build(p: Pen?, s: GlassShader?, i: Float) {
        val w = now.width()
        val nk = neck.value.coerceIn(0f, max(0f, w))
        val nl = neckLeft(now, nk)
        val big = ui.dp(16f)
        val rb = radB.value
        val g = gap.value
        if (g > 0.5f && now.bottom - split.value > 1f) {
            // Floating card under a separate pill
            val low = min(split.value, now.top + scr.pill.height())
            s?.card(now.left, now.right, now.bottom, nl, nl + nk, now.top, low, rad.value, split.value + g, rb, rb >= big)
            if (p == null) return
            Contour.round(p, nl + i, now.top + i, nl + nk - i, low - i, rad.value - i, false)
            Contour.round(p, now.left + i, split.value + g + i, now.right - i, now.bottom - i, rb - i, rb >= big)
            return
        }
        s?.outline(now.left, now.top, now.right, now.bottom, nl, nl + nk, split.value, rad.value, rb, ui.dp(12f), rb >= big)
        if (p != null) Contour.outline(p, now.left + i, now.top + i, now.right - i, now.bottom - i, nl + i, nl + nk - i, split.value + i, rad.value - i, rb - i, ui.dp(12f) + i, rb >= big)
    }

    // Touch
    private var downX = 0f
    private var downY = 0f
    private var pressed = false
    private var acted = false
    private var speed: VelocityTracker? = null
    private var drag = Drag.None
    private var dragged: Scene? = null
    private var draggedKind = Kind.Hidden
    private var pull = 0f
    private var past = false
    private var beside: Scene? = null
    private var besideH = 0f
    private var side = 1
    private var wasOpen = false

    // Screen off: no lift will come
    private fun let() {
        main.removeCallbacks(longPress)
        pressed = false
        drag = Drag.None
        dragged = null
        speed?.recycle()
        speed = null
    }

    private val longPress = Runnable {
        if (pressed && !acted && drag == Drag.None) {
            acted = true
            feel { hold(it) }
            expand(menu)
            onStep?.invoke(Step.Menu)
        }
    }

    private fun inside(x: Float, y: Float): Boolean {
        if (kind == Kind.Hidden) {
            box.set(if (idle == "pill") scr.rest else scr.pill)
            box.inset(-ui.s8, -ui.s8)
            return hotspot() && x >= box.left && x <= box.right && y <= box.bottom
        }
        if (x >= now.left && x <= now.right && y <= now.bottom) return true
        return second != null && x >= bubble.left && x <= bubble.right && y <= bubble.bottom
    }

    // Screen positions: the window itself moves
    private fun track(e: MotionEvent) {
        val copy = MotionEvent.obtain(e)
        copy.setLocation(e.rawX, e.rawY)
        speed?.addMovement(copy)
        copy.recycle()
    }

    @SuppressLint("ClickableViewAccessibility")
    override fun onTouchEvent(e: MotionEvent): Boolean {
        lastTouch = SystemClock.uptimeMillis()
        when (e.actionMasked) {
            MotionEvent.ACTION_OUTSIDE -> {
                if (opened != null) collapse()
                return false
            }
            MotionEvent.ACTION_DOWN -> {
                if (!inside(e.rawX, e.rawY)) return false
                downX = e.rawX
                downY = e.rawY
                pressed = true
                acted = false
                speed?.recycle()
                speed = VelocityTracker.obtain()
                track(e)
                main.postDelayed(longPress, 500)
                primary?.touched()
                if (!minimal) { press.to(PRESSED, PRESS); kick() }
            }
            MotionEvent.ACTION_MOVE -> if (pressed) { track(e); move(e.rawX, e.rawY) }
            MotionEvent.ACTION_UP -> lift(e, true)
            MotionEvent.ACTION_CANCEL -> lift(e, false)
        }
        return true
    }

    private fun move(x: Float, y: Float) {
        val dx = x - downX
        val dy = y - downY
        if (drag == Drag.None) {
            if (acted || hypot(dx, dy) < ui.s8) return
            main.removeCallbacks(longPress)
            release()
            drag = when {
                abs(dy) > abs(dx) -> if (dy > 0) startOpen() else startClose()
                primary?.takeIf { kind == Kind.Panel }?.grab(downX, downY) == true -> Drag.Slide
                kind == Kind.Panel && opened != null && tabs.size > 1 -> Drag.Page
                else -> Drag.Spent
            }
            // Start from here, without a jump
            if (drag == Drag.Open || drag == Drag.Close) downY = y
            if (drag == Drag.Page) downX = x
            return
        }
        when (drag) {
            Drag.Open -> follow(dy)
            Drag.Close -> follow(-dy)
            Drag.Page -> turn(x - downX)
            Drag.Slide -> { primary?.drag(x); invalidate() }
            else -> Unit
        }
    }

    private fun lift(e: MotionEvent, done: Boolean) {
        main.removeCallbacks(longPress)
        release()
        if (!pressed) return
        pressed = false
        track(e)
        val v = speed
        v?.computeCurrentVelocity(1000, ui.dp(4000f))
        val vx = v?.xVelocity ?: 0f
        val vy = v?.yVelocity ?: 0f
        v?.recycle()
        speed = null
        when (drag) {
            Drag.Open -> drop(done && (pull > OPEN_AT || vy > ui.dp(FLING_DP)) && vy > -ui.dp(FLING_DP), vy)
            Drag.Close -> drop(done && (pull > OPEN_AT || -vy > ui.dp(FLING_DP)) && -vy > -ui.dp(FLING_DP), -vy)
            Drag.Page -> settlePage(e.rawX - downX, if (done) vx else 0f, done)
            Drag.Slide -> { drag = Drag.None; primary?.drop(done); armClose(); refresh() }
            Drag.Spent -> { drag = Drag.None; armClose(); kick() }
            Drag.None -> if (done && !acted) tap(e.rawX, e.rawY)
        }
    }

    private fun release() {
        if (press.target == 1f) return
        press.to(1f, OPEN_TALL)
        kick()
    }

    // Pulling down opens this into its panel
    private fun startOpen(): Drag {
        val s = when (kind) { Kind.Hidden -> home; Kind.Compact -> primary?.let { panelOf(it) }; Kind.Panel -> null } ?: return Drag.Spent
        if (minimal || still()) { feel { open(it) }; expand(s); onStep?.invoke(Step.Open); return Drag.Spent }
        dragged = s
        draggedKind = Kind.Panel
        // Tab bar and height once open
        opened = s
        tabs = pages()
        aim(Kind.Panel, s, true, to)
        opened = null
        begin()
        layout.set(to.box)
        if (kind == Kind.Compact) { aim(Kind.Compact, primary, false, goal); if (s === primary) chart(s, goal, layout) }
        return Drag.Open
    }

    // Scenes without a panel lead to Home
    private fun panelOf(s: Scene) = if (s.flat) home else s

    private fun startClose(): Drag {
        if (kind == Kind.Hidden) return Drag.Spent
        if (minimal || still()) { feel { close(it) }; shut(); refresh(); onStep?.invoke(Step.Close); return Drag.Spent }
        val s = primary
        wasOpen = opened != null
        pick(null, if (wasOpen) null else s)
        dragged = first
        draggedKind = picked
        // More cards waiting: leave into the lens
        if (draggedKind == Kind.Panel) { dragged = null; draggedKind = Kind.Hidden }
        aim(draggedKind, dragged, false, to)
        begin()
        if (kind == Kind.Panel && draggedKind == Kind.Compact && dragged === s && s != null) chart(s, to, layout)
        return Drag.Close
    }

    private fun begin() {
        called = false
        tabFrom = null
        turnK.snap(1f)
        lateTune = null
        read(from)
        pull = 0f
        past = false
        if (idle != "pill" && kind == Kind.Hidden) bodyA.to(1f, FADE_IN)
        box.set(from.box)
        box.union(to.box)
        if (second != null) box.union(bubble)
        place(box, true)
        kick()
    }

    private fun shut() { if (opened != null) opened = null else primary?.dismiss() }

    // Finger distance to progress, eased at end
    private fun follow(d: Float) {
        val p = if (d <= 0f) 0f else 1f - exp(-d / ui.dp(PULL_DP))
        pull = p
        l.snap(mix(from.box.left, to.box.left, p)); t.snap(mix(from.box.top, to.box.top, p))
        r.snap(mix(from.box.right, to.box.right, p)); b.snap(mix(from.box.bottom, to.box.bottom, p))
        neck.snap(mix(from.neck, to.neck, p)); split.snap(mix(from.split, to.split, p))
        rad.snap(mix(from.rt, to.rt, p)); radB.snap(mix(from.rb, to.rb, p)); gap.snap(mix(from.gap, to.gap, p))
        if (p > OPEN_AT != past) { past = !past; feel { if (past) open(it) else back(it) } }
        invalidate()
    }

    private fun leaving() = (1f - pull / OPEN_AT).coerceIn(0f, 1f)
    private fun entering() = ((pull - OPEN_AT) / (0.8f - OPEN_AT)).coerceIn(0f, 1f)

    private fun drop(done: Boolean, v: Float) {
        val was = drag
        // A new message beats an opening pull
        val go = done && !(called && was == Drag.Open)
        called = false
        val into = entering()
        val left = leaving() * contentA.value
        // Finger speed becomes spring speed
        val rate = ((1f - pull) / ui.dp(PULL_DP) * v).coerceIn(-14f, 14f)
        val back = if (go) rate else min(rate, 0f)
        if (was == Drag.Open && dragged === music) coverK.snap(into)
        if (go) {
            if (was == Drag.Open) { opened = dragged; armClose() }
            else { if (kind != Kind.Hidden) feel { close(it) }; if (wasOpen) opened = null else primary?.dismiss() }
            adopt = into > 0f
            contentA.snap(if (adopt) into else left)
            tabFrom = null
            turnK.snap(1f)
            onStep?.invoke(if (was == Drag.Open) Step.Open else Step.Close)
        } else { contentA.snap(if (shownKind == Kind.Hidden) 0f else left); armClose() }
        refresh()
        drag = Drag.None
        dragged = null
        if (!go && shownKind != Kind.Hidden && shownKey == wantedKey) contentA.to(1f, FADE_IN)
        l.push((to.box.left - from.box.left) * back); r.push((to.box.right - from.box.right) * back)
        t.push((to.box.top - from.box.top) * back); b.push((to.box.bottom - from.box.bottom) * back)
        neck.push((to.neck - from.neck) * back)
        kick()
    }

    // Home, running scenes, then ordered tabs
    private fun pages(): List<Scene> {
        val out = arrayListOf<Scene>(home)
        for (s in scenes) if (Tab.of(s.id) == null && s.tab() && !(locked && s.personal)) out.add(s)
        for (t in order) scenes.firstOrNull { it.id == t.id }?.let { if (it.tab() && !(locked && it.personal)) out.add(it) }
        // Tab off, yet live and just opened
        val o = opened
        if (o != null && o !in out && Tab.of(o.id) != null) out.add(1, o)
        return out
    }

    // Tabs follow the finger one to one
    private fun turn(dx: Float) {
        val dir = if (dx < 0) 1 else -1
        val at = tabs.indexOf(primary)
        val n = if (at < 0) null else tabs.getOrNull(at + dir)
        if (n !== beside || dir != side) {
            beside = n
            side = dir
            besideH = n?.panelHeight(n.panelWidth(widest) - ui.pad * 2)?.coerceAtMost(room) ?: 0f
        }
        turnK.snap(1f)
        tabFrom = null
        if (minimal || still()) return
        // Nothing further: the page resists
        slide.snap(if (n == null) dx * 0.25f else dx)
        if (n != null) b.snap(mix(goal.box.bottom, goal.box.bottom - content.height() + besideH, min(1f, abs(dx) / layout.width())))
        if (b.value + ui.s8 > lp.y + lp.height) { box.set(goal.box); box.bottom = max(box.bottom, goal.box.bottom - content.height() + besideH); place(box, true) }
        invalidate()
    }

    private fun settlePage(dx: Float, vx: Float, done: Boolean) {
        drag = Drag.None
        val n = beside
        val w = layout.width()
        val far = abs(dx) > w * 0.3f || abs(vx) > ui.dp(500f) && vx * dx > 0
        val into = min(1f, abs(slide.value) / w)
        if (n != null && done && far && opened != null) shift(n, side, dx, into)
        else {
            // Back again: the bar returns with it
            if (n != null && into > 0f) { tabFrom = n; turnK.snap(1f - into); turnK.to(1f, CLOSE) }
            armClose()
            refresh()
        }
        slide.to(0f, CLOSE)
        slide.push(vx)
        kick()
    }

    // The next page comes in from dir
    private fun shift(n: Scene, dir: Int, dx: Float, into: Float) {
        val old = primary
        tick()
        opened = n
        armClose()
        onStep?.invoke(Step.Page)
        if (minimal || still()) { beside = null; tabFrom = null; turnK.snap(1f); slide.snap(0f); refresh(); return }
        adopt = true
        contentA.snap(1f)
        val h = content.height()
        refresh()
        beside = old
        besideH = h
        tabFrom = old
        turnK.snap(into)
        turnK.to(1f, CLOSE)
        slide.snap(dx + dir * layout.width())
        side = -dir
    }

    // Bar taps go straight there
    private fun jump(n: Scene) {
        val at = foot.indexOf(primary)
        if (n === primary || at < 0) return
        shift(n, if (foot.indexOf(n) > at) 1 else -1, 0f, 0f)
        slide.to(0f, CLOSE)
        kick()
    }

    private fun tap(x: Float, y: Float) {
        when (kind) {
            Kind.Hidden -> { openHome(); onStep?.invoke(Step.Open) }
            Kind.Compact -> {
                val sec = second
                val s = if (sec != null && x >= bubble.left && x <= bubble.right) sec else primary
                if (s != null && !s.tapCompact()) { expand(panelOf(s)); onStep?.invoke(Step.Open) }
            }
            Kind.Panel -> when {
                // Neck around the camera toggles closed
                y < scr.statusBottom -> { shut(); onStep?.invoke(Step.Close) }
                foot.size > 1 && opened != null && bar.holds(y) -> { armClose(); bar.at(x)?.let { jump(it) } }
                else -> { armClose(); primary?.tap(x, y) }
            }
        }
        refresh()
    }

    // Double tap with a screen reader
    override fun performClick(): Boolean {
        super.performClick()
        if (kind != Kind.Panel) tap(now.centerX(), scr.pill.centerY())
        return true
    }

    companion object {
        // No flash when bars slip mid-game
        private const val BACK_MS = 400L
        private const val HINT_MS = 10_000L
        private const val LAG_MS = 24L
        private const val WIDE_DP = 640f
        private const val BROAD_DP = 250f
        private const val ROW_DP = 32f
        private const val ROW_WIDE_DP = 480f
        private const val FOOT_DP = 48f
        private const val PULL_DP = 140f
        private const val FLING_DP = 600f
        private const val OPEN_AT = 0.35f
        private const val PRESSED = 0.965f
        private val OPEN_WIDE = Tune(340f, 29f)
        private val OPEN_TALL = Tune(300f, 29f)
        private val SMOOTH_OPEN = Tune(260f, 32.2f)
        private val CLOSE = Tune(420f, 41f)
        private val MIN = Tune(1600f, 80f)
        private val SNAP = Tune(1600f, 80f)
        private val FADE_IN = Tune(420f, 41f)
        private val FADE_OUT = Tune(900f, 60f)
        private val FADE_LENS = Tune(700f, 53f)
        private val BLINK = Tune(2200f, 90f)
        private val PRESS = Tune(1400f, 60f)

        private fun mix(a: Float, b: Float, k: Float) = a + (b - a) * k
    }
}
