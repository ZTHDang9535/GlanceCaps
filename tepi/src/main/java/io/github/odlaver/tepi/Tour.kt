package io.github.odlaver.tepi

import android.annotation.SuppressLint
import android.app.Activity
import android.app.Dialog
import android.content.Context
import android.content.Intent
import android.content.res.ColorStateList
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.Typeface
import android.graphics.drawable.ColorDrawable
import android.graphics.drawable.Drawable
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.InsetDrawable
import android.graphics.drawable.LayerDrawable
import android.graphics.drawable.RippleDrawable
import android.graphics.drawable.StateListDrawable
import android.os.Build
import android.os.Bundle
import android.os.SystemClock
import android.provider.Settings
import android.text.Layout
import android.transition.ChangeBounds
import android.transition.Fade
import android.transition.TransitionManager
import android.transition.TransitionSet
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.view.Window
import android.view.WindowInsets
import android.view.accessibility.AccessibilityNodeInfo
import android.view.animation.DecelerateInterpolator
import android.widget.Button
import android.widget.LinearLayout
import android.widget.RadioButton
import android.widget.ScrollView
import android.widget.TextView
import io.github.odlaver.tepi.TourArt.Pose
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

private const val MATCH = ViewGroup.LayoutParams.MATCH_PARENT
private const val WRAP = ViewGroup.LayoutParams.WRAP_CONTENT

// First-run setup, also opened from settings
class Tour : Activity() {
    private lateinit var prefs: Prefs
    private lateinit var kit: TourKit
    private lateinit var art: TourArt
    private lateinit var frame: TourFrame
    private lateinit var scroll: ScrollView
    private lateinit var words: LinearLayout
    private lateinit var bar: TourBar
    private lateinit var skip: View
    private lateinit var back: View
    private lateinit var next: TextView
    private var ahead: () -> Unit = {}

    private var page = 0
    private var state = ""
    private var since = 0L
    private var picture: Pose? = null
    private var picker: Dialog? = null
    private var picking = false

    // Permission opened by hand; empty for none
    private var open: String? = null
    private val folds = LinkedHashMap<String, TourFold>()
    private var tidy: () -> Unit = {}
    private val tried = LinkedHashSet<String>()

    // Android's answers arrive without a callback
    private val poll = object : Runnable {
        override fun run() {
            if (state != read()) fill()
            words.postDelayed(this, 1000)
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        prefs = Prefs(this)
        savedInstanceState?.let {
            page = it.getInt("page")
            picking = it.getBoolean("picking")
            open = it.getString("open")
            tried.addAll(it.getStringArrayList("tried").orEmpty())
        }
        kit = TourKit(this, TourArt.INK, Color.BLACK)
        window.setBackgroundDrawable(ColorDrawable(Color.BLACK))
        kit.behind()
        art = TourArt(this)
        words = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        scroll = kit.scroll(words)
        bar = TourBar(this, PAGES)
        skip = kit.plain(getString(R.string.tour_skip)) { close() }
        back = kit.plain(getString(R.string.back)) { go(page - 1) }
        next = kit.button("", true) { ahead() }
        val top = LinearLayout(this).apply {
            gravity = Gravity.CENTER_VERTICAL
            addView(bar, LinearLayout.LayoutParams(0, kit.px(24f), 1f))
            addView(skip, LinearLayout.LayoutParams(WRAP, WRAP).apply { marginStart = kit.px(8f); marginEnd = -kit.px(12f) })
        }
        val buttons = TourFlow(this, kit.px(8f), true).apply { addView(back); addView(next) }
        frame = TourFrame(this, kit, art, scroll, buttons)
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            addView(top, LinearLayout.LayoutParams(MATCH, WRAP))
            addView(frame, LinearLayout.LayoutParams(MATCH, 0, 1f).apply { topMargin = kit.px(8f) })
        }
        kit.inset(root, 960f, 8f, 16f)
        setContentView(root)
        if (Build.VERSION.SDK_INT >= 33) onBackInvokedDispatcher.registerOnBackInvokedCallback(android.window.OnBackInvokedDispatcher.PRIORITY_DEFAULT) { step() }
    }

    override fun onSaveInstanceState(out: Bundle) {
        super.onSaveInstanceState(out)
        out.putInt("page", page)
        out.putBoolean("picking", picking)
        out.putString("open", open)
        out.putStringArrayList("tried", ArrayList(tried))
    }

    override fun onResume() {
        super.onResume()
        since = SystemClock.elapsedRealtime()
        if (!Listener.connected) Listener.revive(this)
        Listener.instance?.ensureIsland()
        fill()
        if (picking && picker == null) cities()
        words.postDelayed(poll, 1000)
    }

    override fun onPause() {
        words.removeCallbacks(poll)
        TransitionManager.endTransitions(frame)
        words.animate().cancel()
        still()
        art.stop()
        super.onPause()
    }

    override fun onDestroy() {
        picker?.setOnDismissListener(null)
        picker?.dismiss()
        super.onDestroy()
    }

    // Lyrics may use the notification now
    override fun onRequestPermissionsResult(code: Int, names: Array<out String>, grants: IntArray) {
        Listener.instance?.prefsChanged()
        fill()
    }

    private fun step() { if (page > 0) go(page - 1) else close() }

    @Deprecated("Back before Android 13")
    @Suppress("GestureBackNavigation")
    override fun onBackPressed() = step()

    private fun close() {
        prefs.set("tour.done", true)
        finish()
    }

    private fun go(p: Int) {
        if (p !in 0 until PAGES) { if (prefs.calm) still() else glide(0); return }
        val side = if (p > page) 1 else -1
        page = p
        picture = null
        open = null
        fill(true)
        scroll.scrollTo(0, 0)
        if (prefs.calm) { still(); return }
        words.translationX = side * kit.dp(40f)
        words.alpha = 0f
        glide(80)
    }

    private fun glide(wait: Long) = words.animate().translationX(0f).alpha(1f).setStartDelay(wait).setDuration(220).setInterpolator(SLOW).start()

    private fun still() {
        words.translationX = 0f
        words.alpha = 1f
    }

    // Sideways swipes turn the page
    private var x0 = 0f
    private var y0 = 0f
    private var free = false
    private var dragging = false

    override fun dispatchTouchEvent(e: MotionEvent): Boolean {
        val dx = e.x - x0
        when (e.actionMasked) {
            MotionEvent.ACTION_DOWN -> { x0 = e.x; y0 = e.y; free = true; dragging = false }
            MotionEvent.ACTION_MOVE -> {
                if (free && !dragging && max(abs(dx), abs(e.y - y0)) > kit.dp(20f)) {
                    free = false
                    dragging = abs(dx) > abs(e.y - y0) * 1.5f
                    if (dragging) MotionEvent.obtain(e).let { it.action = MotionEvent.ACTION_CANCEL; super.dispatchTouchEvent(it); it.recycle() }
                }
                if (dragging && !prefs.calm) words.translationX = dx * 0.35f
            }
            MotionEvent.ACTION_UP -> if (dragging) {
                dragging = false
                if (abs(dx) > kit.dp(56f)) go(page + if (dx < 0) 1 else -1) else glide(0)
                return true
            }
            MotionEvent.ACTION_CANCEL -> if (dragging) { dragging = false; still() }
        }
        return dragging || super.dispatchTouchEvent(e)
    }

    private fun read() = when (page) {
        SHAPE -> "${kit.lens() != null}"
        GRANTS -> Grants.all(this).joinToString { "${it.id} ${it.ok} ${it.must}" }
        MOVES -> "${ready()} ${prefs.int(Lesson.SEEN, 0)}"
        END -> "${snag(this, waited())?.let { it.title + it.why }} ${Grants.all(this).map { it.ok }}"
        else -> ""
    }

    private fun waited() = SystemClock.elapsedRealtime() - since

    // What the island needs to start
    private fun ready() = Listener.hasAccess(this) && (Settings.canDrawOverlays(this) || Access.instance != null)

    private fun fill(turn: Boolean = false) {
        state = read()
        TransitionManager.endTransitions(frame)
        // The picture resizes before the words arrive
        if (turn && !prefs.calm) TransitionManager.beginDelayedTransition(frame, ChangeBounds().addTarget(art).setDuration(160).setInterpolator(SLOW))
        words.removeAllViews()
        folds.clear()
        bar.go(page)
        skip.visibility = if (page == END) View.INVISIBLE else View.VISIBLE
        kit.seen(back, page != 0)
        foot(R.string.tour_next, true) { go(page + 1) }
        when (page) {
            0 -> island()
            SHAPE -> shape()
            GRANTS -> grants()
            FILL -> contents()
            MOVES -> moves()
            else -> end()
        }
    }

    private fun foot(label: Int, solid: Boolean, act: () -> Unit) {
        next.text = getString(label)
        kit.dress(next, solid)
        ahead = act
    }

    private fun head(title: Int, body: String = ""): TextView {
        val text = kit.text(body, 16f, kit.sub)
        words.addView(kit.title(getString(title)))
        add(text, 8f)
        kit.name(scroll, getString(title))
        return text
    }

    // Rows slide apart instead of jumping
    private fun ease() {
        if (!prefs.calm) TransitionManager.beginDelayedTransition(frame, TransitionSet().addTransition(ChangeBounds()).addTransition(Fade()).setDuration(180))
    }

    private fun add(v: View, gap: Float) = words.addView(v, LinearLayout.LayoutParams(MATCH, WRAP).apply { topMargin = kit.px(gap) })

    private fun island() {
        art.stage(Pose.Message)
        head(R.string.tour_island_title, getString(R.string.tour_island_body))
        val chips = listOf(
            Pose.Song to kit.chip(Icon.Music, getString(R.string.tour_song)),
            Pose.Message to kit.chip(Icon.Chat, getString(R.string.tour_message)),
            Pose.Timer to kit.chip(Icon.Timer, getString(R.string.t_timer)),
        )
        val tell = { p: Pose? -> for ((q, v) in chips) v.isSelected = q == p }
        val row = TourFlow(this, kit.px(8f))
        for ((p, v) in chips) {
            v.press(12f, TourKit.HALO) { art.show(p); tell(p) }
            row.addView(v)
        }
        add(row, 20f)
        art.examples(chips.map { it.first }, tell)
    }

    private fun shape() {
        art.stage(Pose.Pill)
        // Two lines each: the shapes stay put
        val text = head(R.string.tour_shape_title).apply { minLines = 2 }
        val cells = SHAPES.map { (key, label) -> key to kit.pick(key, getString(label)) }
        val eyes = kit.group()
        switch(eyes, Icon.Eye, R.string.idle_eyes, R.string.tour_eyes_sub, prefs.idleEyes) { prefs.idleEyes = it; Listener.instance?.prefsChanged(); art.visit(mine()) }
        val show = {
            val now = prefs.idleShape
            for ((key, v) in cells) kit.picked(v, key == now)
            text.text = getString(when (now) {
                "hide" -> R.string.tour_shape_hide_sub
                "ring" -> if (kit.lens() != null) R.string.tour_shape_ring_sub else R.string.tour_shape_ring_none
                else -> R.string.tour_shape_pill_sub
            })
            eyes.visibility = if (now == "pill") View.VISIBLE else View.INVISIBLE
            art.visit(mine())
        }
        val row = LinearLayout(this).apply { orientation = if (kit.large) LinearLayout.VERTICAL else LinearLayout.HORIZONTAL }
        for ((key, v) in cells) {
            v.setOnClickListener {
                prefs.idleShape = key
                Listener.instance?.prefsChanged()
                ease()
                show()
            }
            val gap = if (row.childCount == 0) 0 else kit.px(8f)
            row.addView(v, if (kit.large) LinearLayout.LayoutParams(MATCH, WRAP).apply { topMargin = gap } else LinearLayout.LayoutParams(0, WRAP, 1f).apply { marginStart = gap })
        }
        add(row, 20f)
        add(eyes, 12f)
        show()
    }

    // The shape this phone would rest in
    private fun mine() = when {
        prefs.idleShape == "hide" -> Pose.Gone
        prefs.idleShape == "ring" && kit.lens() != null -> Pose.Ring
        prefs.idleEyes -> Pose.Awake
        else -> Pose.Pill
    }

    private fun grants() {
        val all = Grants.all(this)
        val must = all.filter { it.must }
        val need = must.firstOrNull { !it.ok }
        art.stage(Pose.Awake)
        art.show(if (need == null) Pose.Awake else Pose.Asleep)
        head(R.string.tour_grant_title, getString(if (need == null) R.string.tour_grant_ready else R.string.tour_grant_body))
        add(kit.label(getString(R.string.tour_must), getString(R.string.tour_count, must.count { it.ok }, must.size)), 20f)
        add(list(must, need != null), 8f)
        add(kit.label(getString(R.string.tour_optional)), 20f)
        add(list(all - must.toSet(), need != null), 8f)
        // Once answered, the next one opens
        if (all.any { it.id == open && it.ok }) open = null
        val now = open ?: need?.id
        for ((id, v) in folds) v.turn(id == now, false)
        // The title stays until one is tried
        if (open != null || tried.isNotEmpty()) reveal(now, 0)
        if (need != null) foot(R.string.tour_later, false) { go(page + 1) }
    }

    private fun list(some: List<Grant>, solid: Boolean) = kit.group().apply { for (x in some) kit.into(this, grant(x, solid)) }

    private fun grant(x: Grant, solid: Boolean): View {
        val name = getString(x.title)
        // Bank apps still matter once allowed
        if (x.ok) return kit.row(x.icon, name, if (x.id == "access") x.why else getString(R.string.tour_allowed), kit.sign(Icon.Check, kit.ink))
        val hit = x.gated && x.id in tried
        val label = getString(when (x.id) { "autostart" -> R.string.tour_open; "access" -> R.string.tour_turn_on; else -> R.string.tour_allow })
        val ask = kit.button(label, solid && !hit) { tried.add(x.id); x.ask() }.apply { contentDescription = "$label, $name" }
        val more = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(kit.px(64f), 0, kit.px(16f), kit.px(16f))
            addView(kit.text(if (hit) getString(R.string.restricted) else x.why, 13f, kit.sub))
            val note = when {
                x.gated -> getString(if (hit) R.string.tour_gate_menu else R.string.tour_gate_first)
                // No tick will ever come
                x.id == "autostart" && x.id in tried && Oem.autostart(context) == null -> getString(R.string.tour_auto_blind, Oem.name)
                else -> ""
            }
            if (note.isNotEmpty()) addView(kit.text(note, 13f, kit.sub).apply { setPadding(0, kit.px(6f), 0, 0) })
            val row = TourFlow(context, kit.px(8f))
            if (hit) row.addView(kit.button(getString(R.string.app_info), solid) { Oem.appInfo(this@Tour) })
            row.addView(ask)
            addView(row, LinearLayout.LayoutParams(MATCH, WRAP).apply { topMargin = kit.px(12f) })
        }
        return TourFold(this, kit, kit.row(x.icon, name, null, kit.sign(Icon.Chevron)), more) { unfold(x.id) }.also { folds[x.id] = it }
    }

    // One open at a time
    private fun unfold(id: String) {
        open = if (folds[id]?.opened == true) "" else id
        ease()
        for ((key, v) in folds) v.turn(key == open, !prefs.calm)
        reveal(open, 200)
    }

    // Scrolls only as far as its button
    private fun reveal(id: String?, wait: Long) {
        val v = folds[id] ?: return
        words.postDelayed({ if (v.isAttachedToWindow) v.requestRectangleOnScreen(Rect(0, 0, v.width, v.height), wait == 0L || prefs.calm) }, wait)
    }

    private fun contents() {
        art.stage(Pose.Message)
        head(R.string.tour_fill_title, getString(R.string.tour_fill_body))
        val g = kit.group()
        // The service may connect while this shows
        fun changed() { Listener.instance?.prefsChanged() }
        fun replan() { Listener.instance?.reminders?.replan() }
        toggle(g, Icon.Music, R.string.tour_music, R.string.tour_music_sub, prefs.music, Pose.Song) { prefs.music = it; changed() }
        val lyrics = toggle(g, Icon.Lyrics, R.string.tour_lyrics, R.string.tour_lyrics_sub, prefs.lyrics, Pose.Lyric) { prefs.lyrics = it; changed() }
        toggle(g, Icon.Chat, R.string.tour_message, R.string.tour_message_sub, prefs.notifs, Pose.Message) { prefs.notifs = it }
        val code = toggle(g, Icon.Key, R.string.tour_code, R.string.tour_code_sub, prefs.bool("otp.island", true), Pose.Code) { prefs.set("otp.island", it) }
        val saved = Prayer.city(prefs.str("pray.city", ""))
        toggle(g, Icon.Moon, R.string.tour_prayer, R.string.tour_prayer_sub, city() != null, Pose.Prayer) {
            if (it && saved == null) cities() else { prefs.set("pray", it); replan() }
        }
        val place = saved?.let { c ->
            val (i, at) = Prayer.next(c)
            val row = kit.row(Icon.Pin, c.name, getString(R.string.tour_prayer_next, Prayer.names[i], Words.time(at, this)), kit.sign(Icon.Chevron))
            row.press(20f, kit.ink) { cities() }
            row.contentDescription = "${getString(R.string.tour_city)}, ${c.name}"
            kit.into(g, row)
        }
        toggle(g, Icon.Drop, R.string.tour_drink, R.string.tour_drink_sub, prefs.bool("drink", false), Pose.Drink) { prefs.set("drink", it); replan() }
        // Rows that need another switch on
        tidy = {
            kit.seen(lyrics, prefs.music)
            kit.seen(code, prefs.notifs && prefs.notifContent)
            place?.let { kit.seen(it, city() != null) }
        }
        tidy()
        add(g, 16f)
        art.show(picture ?: if (prefs.music) Pose.Song else mine())
    }

    // On only with a city, like reminders
    private fun city() = if (prefs.bool("pray", false)) Prayer.city(prefs.str("pray.city", "")) else null

    private fun toggle(g: LinearLayout, icon: Icon, title: Int, detail: Int, on: Boolean, pose: Pose, set: (Boolean) -> Unit) = switch(g, icon, title, detail, on) {
        set(it)
        if (picking) return@switch
        picture = if (it) pose else mine()
        ease()
        tidy()
        art.show(picture!!)
    }

    private fun switch(g: LinearLayout, icon: Icon, title: Int, detail: Int, on: Boolean, set: (Boolean) -> Unit): View {
        val flip = Flip(this, kit.ink, kit.paper, on)
        val row = kit.row(icon, getString(title), getString(detail), flip)
        row.press(20f, kit.ink) { }
        flip.drive(row, set)
        return kit.into(g, row)
    }

    private fun cities() {
        picking = true
        val now = prefs.str("pray.city", "")
        val dialog = Dialog(this)
        val list = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        val pane = kit.scroll(list)
        for (c in Prayer.cities) {
            val row = kit.choice(c.name, c.name == now) {
                prefs.set("pray.city", c.name)
                prefs.set("pray", true)
                Listener.instance?.reminders?.replan()
                picture = Pose.Prayer
                dialog.dismiss()
            }
            list.addView(row, LinearLayout.LayoutParams(MATCH, WRAP))
            if (c.name == now) pane.post { pane.scrollTo(0, row.top - pane.height / 3) }
        }
        val box = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = kit.plate(Color.rgb(28, 28, 30), 28f)
            setPadding(kit.px(12f), kit.px(20f), kit.px(12f), kit.px(12f))
            addView(kit.title(getString(R.string.tour_city_title), 20f).apply { setPadding(kit.px(12f), 0, kit.px(12f), kit.px(12f)) })
            addView(pane, LinearLayout.LayoutParams(MATCH, 0, 1f))
            addView(kit.plain(getString(R.string.cancel)) { dialog.dismiss() }, LinearLayout.LayoutParams(WRAP, WRAP).apply { gravity = Gravity.END; topMargin = kit.px(8f) })
        }
        dialog.requestWindowFeature(Window.FEATURE_NO_TITLE)
        // Read aloud, not shown
        dialog.setTitle(getString(R.string.tour_city_title))
        dialog.setContentView(box)
        dialog.window?.apply {
            val conf = resources.configuration
            setBackgroundDrawable(ColorDrawable(Color.TRANSPARENT))
            setLayout(kit.px(min(420f, conf.screenWidthDp - 24f)), kit.px(min(600f, conf.screenHeightDp * 0.76f)))
            setGravity(if (kit.wide) Gravity.CENTER else Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL)
            attributes = attributes.apply { if (!kit.wide) y = kit.px(12f) }
        }
        dialog.setOnDismissListener { picker = null; picking = false; fill() }
        picker = dialog
        dialog.show()
    }

    private fun moves() {
        val ready = ready()
        val done = prefs.bool(Lesson.DONE, false)
        val seen = prefs.int(Lesson.SEEN, 0)
        art.stage(Pose.Home)
        head(R.string.tour_moves_title, getString(if (done) R.string.tour_moves_done else if (ready) R.string.tour_moves_ready else R.string.tour_moves_wait))
        val label = if (!ready) R.string.tour_moves_grant else if (done) R.string.tour_moves_again else R.string.tour_moves_try
        add(kit.button(getString(label), !done) { if (ready) startActivity(Intent(this, Practice::class.java)) else go(GRANTS) }, 16f)
        val cards = Lesson.all(prefs).map { x ->
            val did = seen and x.bit != 0
            x.step to kit.move(x.step, getString(x.title), getString(x.does), did).apply {
                contentDescription = getString(if (did) R.string.practice_was else R.string.practice_later, getString(x.title)) + ". " + getString(x.does)
            }
        }
        val tell = { s: Step? -> for ((t, v) in cards) v.isSelected = t == s }
        for ((t, v) in cards) v.press(16f, kit.ink) { tell(t); art.teach(t) }
        for ((i, some) in cards.chunked(if (kit.large) 1 else 2).withIndex()) {
            val row = LinearLayout(this)
            for ((t, v) in some) row.addView(v, LinearLayout.LayoutParams(0, MATCH, 1f).apply { if (t != some[0].first) marginStart = kit.px(8f) })
            add(row, if (i == 0) 16f else 8f)
        }
        if (!done) foot(R.string.tour_next, false) { go(page + 1) }
        art.story(cards.map { it.first }, tell)
    }

    private fun end() {
        val stop = snag(this, waited())
        art.stage(Pose.Awake)
        art.show(if (stop == null) mine() else Pose.Asleep)
        head(if (stop == null) R.string.tour_end_on else R.string.tour_end_off, getString(R.string.tour_end_sub))
        val g = kit.group()
        // The main switch needs no permission
        val here = ready() || !prefs.enabled
        kit.into(g, if (stop == null) kit.row(Icon.Phone2, getString(R.string.tour_end_island), getString(R.string.tour_end_shown), kit.live(getString(R.string.tour_end_live)))
            else kit.row(Icon.Phone2, stop.title, stop.why, below = if (here) kit.button(stop.act, true, stop.fix) else kit.button(getString(R.string.tour_moves_grant), true) { go(GRANTS) }))
        kit.into(g, kit.row(Icon.Layers, getString(R.string.tour_end_fill), showing().ifEmpty { getString(R.string.tour_end_fill_none) }))
        // Autostart is unreadable on most brands
        val miss = Grants.all(this).filter { !it.ok && (it.must || it.id != "autostart") }.joinToString { getString(it.title) }
        if (here && miss.isNotEmpty()) kit.into(g, kit.row(Icon.Shield, getString(R.string.tour_end_missing), miss, kit.sign(Icon.Chevron)).apply { press(20f, kit.ink) { go(GRANTS) } })
        add(g, 20f)
        val pc = kit.group()
        val row = kit.row(Icon.Laptop, getString(R.string.tour_end_laptop), getString(R.string.tour_end_laptop_sub), kit.sign(Icon.Chevron))
        row.press(20f, kit.ink) { leave(Intent(this, Section::class.java).putExtra(Section.MODE, "laptop")) }
        kit.into(pc, row)
        add(pc, 12f)
        foot(R.string.tour_end_settings, stop == null) { leave(Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP)) }
    }

    private fun showing() = listOf(
        prefs.music to R.string.tour_music, (prefs.music && prefs.lyrics) to R.string.tour_lyrics, prefs.notifs to R.string.tour_message,
        (prefs.notifs && prefs.notifContent && prefs.bool("otp.island", true)) to R.string.tour_code, (city() != null) to R.string.tour_prayer, prefs.bool("drink", false) to R.string.tour_drink,
    ).filter { it.first }.joinToString { getString(it.second) }

    private fun leave(i: Intent) {
        startActivity(i)
        close()
    }

    private companion object {
        val SLOW = DecelerateInterpolator(1.8f)
        const val PAGES = 6
        const val SHAPE = 1
        const val GRANTS = 2
        const val FILL = 3
        const val MOVES = 4
        const val END = 5
        val SHAPES = listOf("pill" to R.string.idle_pill, "ring" to R.string.idle_ring, "hide" to R.string.idle_hide)
    }
}

// Pieces shared by Tour and Practice
class TourKit(private val a: Activity, val ink: Int, val paper: Int) {
    private val d = a.resources.displayMetrics.density
    private val conf = a.resources.configuration
    val sub = fade(ink, 0.64f)
    private val edge = fade(ink, 0.5f)
    private val light = Color.luminance(paper) > 0.5f
    private val fill = fade(ink, if (light) 0.055f else 0.1f)

    // Picture beside the words
    val wide = conf.screenWidthDp >= 600 || conf.screenWidthDp > conf.screenHeightDp && conf.screenWidthDp >= 480

    // Buttons no longer fit beside text
    val large = conf.fontScale >= 1.3f

    fun dp(v: Float) = v * d
    fun px(v: Float) = (v * d).toInt()

    private fun fade(c: Int, k: Float) = Color.argb((255 * k).toInt(), Color.red(c), Color.green(c), Color.blue(c))

    fun plate(color: Int, radius: Float, line: Int = 0, thick: Float = 1f) = GradientDrawable().apply {
        setColor(color)
        cornerRadius = dp(radius)
        if (line != 0) setStroke(max(1, px(thick)), line)
    }

    private fun ripple(shape: Drawable?, radius: Float, dark: Boolean = false) =
        RippleDrawable(ColorStateList.valueOf(fade(if (dark) paper else ink, 0.2f)), shape, plate(Color.WHITE, radius))

    // Filled, and outlined while selected
    private fun choosable(radius: Float) = ripple(StateListDrawable().apply {
        addState(intArrayOf(android.R.attr.state_selected), plate(fill, radius, ink, 2f))
        addState(intArrayOf(), plate(fill, radius))
    }, radius)

    @Suppress("DEPRECATION")
    fun behind() {
        val w = a.window
        w.statusBarColor = Color.TRANSPARENT
        w.navigationBarColor = Color.TRANSPARENT
        if (Build.VERSION.SDK_INT >= 30) w.setDecorFitsSystemWindows(false)
        else w.decorView.systemUiVisibility = w.decorView.systemUiVisibility or View.SYSTEM_UI_FLAG_LAYOUT_STABLE or View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN or
            if (light) View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR else 0
    }

    // Clear of bars; wide screens get margins
    @Suppress("DEPRECATION")
    fun inset(v: View, most: Float, top: Float, bottom: Float, bars: Boolean = true) {
        val side = px(max(20f, (conf.screenWidthDp - most) / 2))
        fun pad(l: Int, t: Int, r: Int, b: Int) = v.setPadding(max(side, l + px(20f)), px(top) + if (bars) t else 0, max(side, r + px(20f)), px(bottom) + b)
        pad(0, 0, 0, 0)
        v.setOnApplyWindowInsetsListener { _, i ->
            if (Build.VERSION.SDK_INT >= 30) i.getInsets(WindowInsets.Type.systemBars() or WindowInsets.Type.displayCutout()).let { pad(it.left, it.top, it.right, it.bottom) }
            else pad(i.systemWindowInsetLeft, i.systemWindowInsetTop, i.systemWindowInsetRight, i.systemWindowInsetBottom)
            i
        }
    }

    // Camera on the top edge, in pixels
    @Suppress("DEPRECATION")
    fun lens(): RectF? {
        val scr = Listener.instance?.island?.scr
        if (scr != null) return if (scr.lens) scr.hole else null
        if (Build.VERSION.SDK_INT < 28) return null
        val cut = if (Build.VERSION.SDK_INT >= 29) a.windowManager.defaultDisplay.cutout else a.window.decorView.rootWindowInsets?.displayCutout
        return cut?.boundingRects?.firstOrNull { !it.isEmpty && it.top == 0 && it.width() < a.resources.displayMetrics.widthPixels / 2 }?.let { RectF(it) }
    }

    // Screen readers say it once per page
    @Suppress("DEPRECATION")
    fun name(v: View, s: String) {
        if (v.tag == s) return
        v.tag = s
        if (Build.VERSION.SDK_INT >= 28) v.accessibilityPaneTitle = s else v.announceForAccessibility(s)
    }

    @SuppressLint("WrongConstant")
    fun text(s: CharSequence, size: Float, color: Int = ink, bold: Boolean = false) = TextView(a).apply {
        text = s
        textSize = size
        setTextColor(color)
        setLineSpacing(0f, 1.12f)
        // No lone word on the last line
        breakStrategy = Layout.BREAK_STRATEGY_BALANCED
        if (bold) typeface = Typeface.DEFAULT_BOLD
    }

    fun title(s: String, size: Float = 28f) = text(s, size, bold = true).apply {
        setLineSpacing(0f, 1f)
        if (Build.VERSION.SDK_INT >= 28) isAccessibilityHeading = true
    }

    // Group name and its tally
    fun label(s: String, tally: String = "") = LinearLayout(a).apply {
        addView(title(s, 13f).apply { setTextColor(sub); typeface = Typeface.DEFAULT }, LinearLayout.LayoutParams(0, WRAP, 1f))
        if (tally.isNotEmpty()) addView(text(tally, 13f, sub))
    }

    fun scroll(v: View) = ScrollView(a).apply {
        addView(v)
        isVerticalScrollBarEnabled = false
        isVerticalFadingEdgeEnabled = true
        setFadingEdgeLength(px(28f))
    }

    // Solid for the one next step
    fun button(s: String, solid: Boolean, act: () -> Unit) = text(s, 15f, bold = true).apply {
        gravity = Gravity.CENTER
        minHeight = px(48f)
        setPadding(px(18f), px(10f), px(18f), px(10f))
        press(12f, HALO, act)
        dress(this, solid)
    }

    fun dress(v: TextView, solid: Boolean) {
        v.setTextColor(if (solid) paper else ink)
        v.background = ripple(if (solid) plate(ink, 12f) else plate(Color.TRANSPARENT, 12f, edge), 12f, solid)
    }

    fun plain(s: String, act: () -> Unit) = text(s, 15f, bold = true).apply {
        gravity = Gravity.CENTER
        minHeight = px(48f)
        minWidth = px(48f)
        setPadding(px(12f), px(10f), px(12f), px(10f))
        background = ripple(null, 12f)
        press(12f, ink, act)
    }

    // Icon alone, named for screen readers
    fun tool(icon: Icon, name: String, act: () -> Unit) = View(a).apply {
        contentDescription = name
        background = ripple(LayerDrawable(arrayOf(plate(fill, 12f), InsetDrawable(IconDrawable(icon, ink, px(20f)), px(12f)))), 12f)
        press(12f, ink, act)
    }

    fun chip(icon: Icon, s: String) = LinearLayout(a).apply {
        gravity = Gravity.CENTER
        minimumHeight = px(48f)
        setPadding(px(12f), px(10f), px(14f), px(10f))
        addView(sign(icon, ink))
        addView(text(s, 15f, bold = true).apply { setPadding(px(8f), 0, 0, 0) })
        background = choosable(12f)
    }

    // Shape picture with its name
    fun pick(key: String, name: String) = LinearLayout(a).apply {
        orientation = if (large) LinearLayout.HORIZONTAL else LinearLayout.VERTICAL
        gravity = Gravity.CENTER
        addView(TourShape(a, key), if (large) LinearLayout.LayoutParams(px(112f), px(72f)) else LinearLayout.LayoutParams(MATCH, px(if (conf.screenHeightDp < 480) 44f else 80f)))
        addView(text(name, 14f).apply { gravity = if (large) Gravity.START else Gravity.CENTER; setPadding(px(if (large) 14f else 0f), px(8f), 0, px(6f)) }, if (large) LinearLayout.LayoutParams(0, WRAP, 1f) else LinearLayout.LayoutParams(MATCH, WRAP))
        background = ripple(null, 16f)
        press(16f, ink) { }
        accessibilityDelegate = AsRadio
    }

    fun picked(v: LinearLayout, on: Boolean) {
        v.isSelected = on
        (v.getChildAt(1) as TextView).apply { setTextColor(if (on) ink else sub); typeface = if (on) Typeface.DEFAULT_BOLD else Typeface.DEFAULT }
        v.getChildAt(0).invalidate()
    }

    // Gesture sign, its name, and its effect
    fun move(step: Step, name: String, does: String, did: Boolean) = LinearLayout(a).apply {
        orientation = LinearLayout.VERTICAL
        setPadding(px(14f), px(12f), px(14f), px(12f))
        addView(LinearLayout(a).apply {
            gravity = Gravity.CENTER_VERTICAL
            addView(TourMove(a, step, ink), LinearLayout.LayoutParams(px(24f), px(24f)))
            addView(View(a), LinearLayout.LayoutParams(0, 1, 1f))
            if (did) addView(sign(Icon.Check, ink))
        })
        addView(text(name, 15f, bold = true), LinearLayout.LayoutParams(MATCH, WRAP).apply { topMargin = px(6f) })
        addView(text(does, 13f, sub))
        background = choosable(16f)
    }

    // One line, ticked when chosen
    fun choice(s: String, on: Boolean, act: () -> Unit) = LinearLayout(a).apply {
        gravity = Gravity.CENTER_VERTICAL
        minimumHeight = px(52f)
        setPadding(px(12f), px(8f), px(12f), px(8f))
        addView(text(s, 16f, bold = on), LinearLayout.LayoutParams(0, WRAP, 1f))
        if (on) addView(sign(Icon.Check, ink))
        background = ripple(null, 12f)
        press(12f, ink, act)
        isSelected = on
        accessibilityDelegate = AsRadio
    }

    fun group() = LinearLayout(a).apply {
        orientation = LinearLayout.VERTICAL
        background = plate(fill, 20f)
        clipToOutline = true
    }

    // Returns the row with its divider
    fun into(g: LinearLayout, row: View): View {
        val cell = LinearLayout(a).apply {
            orientation = LinearLayout.VERTICAL
            if (g.childCount > 0) addView(View(a).apply { setBackgroundColor(fade(ink, 0.1f)) }, LinearLayout.LayoutParams(MATCH, max(1, px(0.5f))).apply { marginStart = px(64f) })
            addView(row, LinearLayout.LayoutParams(MATCH, WRAP))
        }
        g.addView(cell, LinearLayout.LayoutParams(MATCH, WRAP))
        return cell
    }

    fun seen(v: View, on: Boolean) { v.visibility = if (on) View.VISIBLE else View.GONE }

    // Large type drops worded ends below
    fun row(icon: Icon, title: String, detail: String?, end: View? = null, below: View? = null): LinearLayout {
        val drop = below ?: end?.takeIf { large && it is LinearLayout }
        val col = LinearLayout(a).apply {
            orientation = LinearLayout.VERTICAL
            addView(text(title, 16f))
            if (!detail.isNullOrEmpty()) addView(text(detail, 13f, sub), LinearLayout.LayoutParams(MATCH, WRAP).apply { topMargin = px(2f) })
            if (drop != null) addView(drop, LinearLayout.LayoutParams(WRAP, WRAP).apply { topMargin = px(if (drop === below) 12f else 8f) })
        }
        return LinearLayout(a).apply {
            gravity = if (below == null) Gravity.CENTER_VERTICAL else Gravity.TOP
            minimumHeight = px(if (detail.isNullOrEmpty()) 56f else 64f)
            setPadding(px(16f), px(11f), px(16f), px(if (below == null) 11f else 16f))
            background = ripple(null, 0f)
            addView(View(a).apply { background = IconDrawable(icon, ink, px(34f), fill, dp(10f)) }, LinearLayout.LayoutParams(px(34f), px(34f)).apply { marginEnd = px(14f) })
            addView(col, LinearLayout.LayoutParams(0, WRAP, 1f))
            if (end != null && drop !== end) addView(end, LinearLayout.LayoutParams(WRAP, WRAP).apply { marginStart = px(12f) })
        }
    }

    fun sign(icon: Icon, color: Int = sub): View = object : View(a) {
        override fun onMeasure(w: Int, h: Int) = setMeasuredDimension(px(18f), px(18f))
    }.apply {
        background = IconDrawable(icon, color, px(18f))
        importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
    }

    // Green only ever means running
    fun live(s: String) = LinearLayout(a).apply {
        gravity = Gravity.CENTER_VERTICAL
        addView(View(a).apply { background = plate(Color.rgb(52, 199, 89), 4f) }, LinearLayout.LayoutParams(px(8f), px(8f)))
        addView(text(s, 14f, ink).apply { setPadding(px(7f), 0, 0, 0) })
    }

    private object AsRadio : View.AccessibilityDelegate() {
        override fun onInitializeAccessibilityNodeInfo(host: View, info: AccessibilityNodeInfo) {
            super.onInitializeAccessibilityNodeInfo(host, info)
            info.className = RadioButton::class.java.name
            info.isCheckable = true
            @Suppress("DEPRECATION")
            info.isChecked = host.isSelected
        }
    }

    companion object {
        // Focus ring for black and white
        val HALO = Color.rgb(128, 128, 133)
    }
}

// A row that opens downward
@SuppressLint("ViewConstructor")
class TourFold(context: Context, kit: TourKit, head: LinearLayout, private val more: View, toggle: () -> Unit) : LinearLayout(context) {
    private val sign = head.getChildAt(head.childCount - 1)
    var opened = false
        private set

    init {
        orientation = VERTICAL
        addView(head, LayoutParams(MATCH, WRAP))
        addView(more, LayoutParams(MATCH, WRAP).apply { topMargin = -kit.px(4f) })
        head.press(20f, kit.ink, toggle)
        head.accessibilityDelegate = object : AccessibilityDelegate() {
            override fun onInitializeAccessibilityNodeInfo(host: View, info: AccessibilityNodeInfo) {
                super.onInitializeAccessibilityNodeInfo(host, info)
                info.className = Button::class.java.name
                info.addAction(if (opened) AccessibilityNodeInfo.AccessibilityAction.ACTION_COLLAPSE else AccessibilityNodeInfo.AccessibilityAction.ACTION_EXPAND)
            }

            override fun performAccessibilityAction(host: View, action: Int, args: Bundle?) =
                if (action == AccessibilityNodeInfo.ACTION_EXPAND || action == AccessibilityNodeInfo.ACTION_COLLAPSE) host.performClick()
                else super.performAccessibilityAction(host, action, args)
        }
    }

    fun turn(on: Boolean, soft: Boolean) {
        opened = on
        more.visibility = if (on) VISIBLE else GONE
        val to = if (on) -90f else 90f
        if (soft) sign.animate().rotation(to).setDuration(180).start() else sign.rotation = to
    }
}

// Progress as segments, read as one line
@SuppressLint("ViewConstructor")
class TourBar(context: Context, private val n: Int) : View(context) {
    private val d = resources.displayMetrics.density
    private val p = Paint(Paint.ANTI_ALIAS_FLAG)
    private var at = 0

    fun go(i: Int) {
        at = i
        contentDescription = context.getString(R.string.tour_step, i + 1, n)
        invalidate()
    }

    override fun onDraw(c: Canvas) {
        val gap = 4 * d
        val w = (width - gap * (n - 1)) / n
        val y = height / 2f
        for (i in 0 until n) {
            p.color = if (i <= at) TourArt.INK else Color.argb(104, 255, 255, 255)
            c.drawRoundRect(i * (w + gap), y - 1.5f * d, i * (w + gap) + w, y + 1.5f * d, 1.5f * d, 1.5f * d, p)
        }
    }
}

private fun exactly(n: Int) = View.MeasureSpec.makeMeasureSpec(max(0, n), View.MeasureSpec.EXACTLY)
private fun upTo(n: Int) = View.MeasureSpec.makeMeasureSpec(max(0, n), View.MeasureSpec.AT_MOST)
private val free = View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED)

// Pieces in a line, wrapping when narrow
@SuppressLint("ViewConstructor")
class TourFlow(context: Context, private val gap: Int, private val stretch: Boolean = false) : ViewGroup(context) {
    private var spots = IntArray(0)

    private fun kids() = (0 until childCount).map { getChildAt(it) }.filter { it.visibility != GONE }

    override fun onMeasure(ws: Int, hs: Int) {
        val w = MeasureSpec.getSize(ws)
        val list = kids()
        spots = IntArray(list.size * 2)
        var x = 0
        var y = 0
        var line = 0
        var from = 0
        // Shorter pieces sit in the middle
        fun close(to: Int) {
            for (i in from until to) spots[i * 2 + 1] = y + (line - list[i].measuredHeight) / 2
            from = to
        }
        for ((i, v) in list.withIndex()) {
            v.measure(upTo(w), free)
            if (x > 0 && x + v.measuredWidth > w) { close(i); x = 0; y += line + gap; line = 0 }
            spots[i * 2] = x
            // The last one takes what is left
            if (stretch && v === list.last()) v.measure(exactly(w - x), free)
            x += v.measuredWidth + gap
            line = max(line, v.measuredHeight)
        }
        close(list.size)
        setMeasuredDimension(w, y + line)
    }

    override fun onLayout(changed: Boolean, l: Int, t: Int, r: Int, b: Int) {
        for ((i, v) in kids().withIndex()) v.layout(spots[i * 2], spots[i * 2 + 1], spots[i * 2] + v.measuredWidth, spots[i * 2 + 1] + v.measuredHeight)
    }
}

// Picture above or beside words and buttons
@SuppressLint("ViewConstructor")
class TourFrame(context: Context, kit: TourKit, private val art: TourArt, private val words: View, private val foot: View) : ViewGroup(context) {
    private val wide = kit.wide
    private val gap = kit.px(if (wide) 36f else 24f)
    private val under = kit.px(16f)
    private val tall = kit.px(460f)

    init {
        addView(art)
        addView(words)
        addView(foot)
    }

    override fun onMeasure(ws: Int, hs: Int) {
        val w = MeasureSpec.getSize(ws)
        val h = MeasureSpec.getSize(hs)
        val side = if (wide) (w - gap) * 46 / 100 else w
        val line = if (wide) w - gap - side else w
        foot.measure(exactly(line), free)
        val room = h - foot.measuredHeight - under
        if (wide) {
            words.measure(exactly(line), upTo(room))
            art.measure(exactly(side), exactly(min(h, max(tall, words.measuredHeight + under + foot.measuredHeight))))
        } else {
            words.measure(exactly(line), upTo(room - gap - min(art.need(w), room * 2 / 5)))
            art.measure(exactly(side), exactly(room - gap - words.measuredHeight))
        }
        setMeasuredDimension(w, h)
    }

    override fun onLayout(changed: Boolean, l: Int, t: Int, r: Int, b: Int) {
        val x = r - l - words.measuredWidth
        val top = if (wide) (b - t - art.measuredHeight) / 2 else 0
        val end = if (wide) top + art.measuredHeight else b - t
        val y = if (wide) top else end - foot.measuredHeight - under - words.measuredHeight
        art.layout(0, top, art.measuredWidth, top + art.measuredHeight)
        words.layout(x, y, r - l, y + words.measuredHeight)
        foot.layout(x, end - foot.measuredHeight, r - l, end)
    }
}
