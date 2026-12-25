package io.github.odlaver.tepi

import android.app.NotificationManager
import android.content.Intent
import android.graphics.Rect
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.view.Gravity
import android.view.View
import android.view.ViewGroup.LayoutParams.MATCH_PARENT
import android.view.ViewGroup.LayoutParams.WRAP_CONTENT
import android.widget.LinearLayout
import android.widget.TextView

// Feature settings, one subject per page
class Section : Page() {
    private val agenda get() = Listener.instance?.agenda
    private val mode get() = intent.getStringExtra(MODE)
    private var again = false

    // Asked for before any permission allows it
    private var want = false

    // Account or form unfolded right now
    private var open: String? = null

    // tepi:// link, used once
    private var link: String? = null

    // Laptop addresses from the last QR
    private var qrHosts: List<String> = emptyList()

    // Accounts and their forms
    private val forms = LinkedHashMap<String, Pair<LinearLayout, LinearLayout>>()
    private var seen = ""

    private val poll = object : Runnable {
        override fun run() {
            if (stamp() != seen) rebuild()
            col.postDelayed(this, 2000)
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        savedInstanceState?.getString(MODE)?.let { intent.putExtra(MODE, it) }
        want = savedInstanceState?.getBoolean(WANT) ?: intent.getBooleanExtra(WANT, false)
        qrHosts = savedInstanceState?.getStringArrayList(HOSTS).orEmpty()
        link = if (savedInstanceState != null) savedInstanceState.getString(LINK) else intent.getStringExtra(LINK)
        // Scanned codes arrive on the accounts page
        if (link?.startsWith("tepi://pair") == true) intent.putExtra(MODE, LAPTOP).putExtra(AT, FORM)
        open = if (savedInstanceState != null) savedInstanceState.getString(OPEN) else intent.getStringExtra(AT).takeIf { mode in LIVE }
        super.onCreate(savedInstanceState)
    }

    override fun onSaveInstanceState(out: Bundle) {
        super.onSaveInstanceState(out)
        out.putString(MODE, mode)
        out.putBoolean(WANT, want)
        out.putString(OPEN, open)
        out.putString(LINK, link)
        out.putStringArrayList(HOSTS, ArrayList(qrHosts))
    }

    // Permissions and sub-pages may have changed meanwhile
    override fun onResume() {
        super.onResume()
        if (again && (open == null || Listener.instance == null || stamp() != seen)) rebuild()
        again = true
        if (mode in LIVE) col.postDelayed(poll, 2000)
    }

    override fun onPause() {
        col.removeCallbacks(poll)
        super.onPause()
    }

    override fun onRequestPermissionsResult(code: Int, names: Array<out String>, got: IntArray) {
        super.onRequestPermissionsResult(code, names, got)
        if (code == Grants.NOTES) { changed(); rebuild() }
    }

    // Shown here, changed elsewhere
    private fun stamp() = when (mode) {
        LAPTOP -> Listener.instance?.pc?.run { "$paired$linked$online$name$host" }.orEmpty()
        CONNECT -> agenda?.run { "${kulia.signedIn}${vault.has("todoist")}${vault.has("notion")}${vault.has("ics")}" }.orEmpty()
        else -> ""
    }

    override fun build() {
        when (mode) {
            TABS -> tabs()
            MUSIC -> music()
            LYRICS -> lyrics()
            MESSAGES -> messages()
            ACTIVITIES -> activities()
            REMINDERS -> reminders()
            PRODUCTIVITY -> kept()
            LAPTOP -> laptop()
            CONNECT -> accounts()
            else -> place()
        }
        seen = stamp()
    }

    private fun a11y() = Access.instance != null

    private fun place() {
        header(getString(R.string.page_place))
        val g = group()
        choice(g, getString(R.string.anchor), listOf("camera" to getString(R.string.anchor_camera), "center" to getString(R.string.anchor_center)), prefs.anchor, key = "anchor") {
            prefs.anchor = it; changed()
        }
        row(g, getString(R.string.calibrate), getString(R.string.calibrate_sub), key = "cal") { visit(Pane::class.java, Pane.CALIBRATE) }

        label(getString(R.string.place_when))
        val h = group()
        // Needs the accessibility window
        if (a11y()) toggle(h, getString(R.string.lockscreen), getString(R.string.lockscreen_sub), prefs.bool("lockscreen", true), key = "lockscreen") { prefs.set("lockscreen", it); changed() }
        else needs(h, "access", R.string.lockscreen, R.string.lockscreen_off, "lockscreen")
        toggle(h, getString(R.string.hide_landscape), getString(R.string.hide_landscape_sub), prefs.hideLandscape, key = "hide.landscape") { prefs.hideLandscape = it; changed() }
        // Accessibility alone misses the status bar
        if (!a11y() || Settings.canDrawOverlays(this)) toggle(h, getString(R.string.hide_fullscreen), getString(R.string.hide_fullscreen_sub), prefs.hideFullscreen, key = "hide.fullscreen") { prefs.hideFullscreen = it; changed() }
        else needs(h, "overlay", R.string.hide_fullscreen, R.string.hide_fullscreen_locked, "hide.fullscreen")

        label(getString(R.string.battery_label))
        choice(group(), getString(if (Power.low(prefs)) R.string.power_low_on else R.string.power_low), listOf(
            Power.AUTO to getString(R.string.power_auto), Power.ON to getString(R.string.power_on), Power.OFF to getString(R.string.off),
        ), prefs.lowPower, getString(R.string.power_sub), "power") { prefs.lowPower = it; changed(); soon() }
    }

    private fun tabs() {
        header(getString(R.string.page_tabs))
        label(getString(R.string.tabs_label))
        val g = group()
        val list = Tab.order(prefs)
        list.forEachIndexed { i, t -> tab(g, t, i, list.size) }
        note(getString(R.string.tabs_note))
        label(getString(R.string.gestures))
        val c = group()
        if (a11y()) toggle(c, getString(R.string.camera_tap), getString(R.string.camera_tap_sub), prefs.cameraTap, key = "camera") { prefs.cameraTap = it; changed() }
        else needs(c, "access", R.string.camera_tap, R.string.camera_tap_off, "camera")
        figures()
        addButton(button(getString(R.string.practice), icon = Icon.Hand) { startActivity(Intent(this, Practice::class.java)) }, 20f)
    }

    @Suppress("DEPRECATION")
    private fun tab(g: LinearLayout, t: Tab, i: Int, of: Int) {
        val name = getString(t.title)
        if (t == Tab.Home) { row(g, name, null, text(getString(R.string.tab_always), 14f, sub), t.icon); return }
        val moves = LinearLayout(this)
        for ((icon, say, by) in listOf(Triple(Icon.Up, R.string.tab_up, -1), Triple(Icon.Down, R.string.tab_down, 1))) {
            val can = i + by in 1 until of
            moves.addView(tool(icon, getString(say, name)) {
                Tab.move(prefs, t, by)
                changed()
                rebuild()
                col.announceForAccessibility(getString(R.string.tab_moved, name, i + by + 1, of))
            }.apply { tag = "${t.id}$by"; isEnabled = can; alpha = if (can) 1f else 0.3f }, LinearLayout.LayoutParams(dpi(44f), dpi(44f)))
        }
        toggle(g, name, null, Tab.on(prefs, t), t.icon, key = "tab.${t.id}", extra = moves) { Tab.set(prefs, t, it); changed() }
    }

    // Pictures only, nothing here is tappable
    private fun figures() {
        val each = listOf(
            Triple(GestureShot.TAP, R.string.g_tap, R.string.g_tap_sub), Triple(GestureShot.DOWN, R.string.g_down, R.string.g_down_sub),
            Triple(GestureShot.UP, R.string.g_up, R.string.g_up_sub), Triple(GestureShot.HOLD, R.string.g_hold, R.string.g_hold_sub),
            Triple(GestureShot.SIDE, R.string.g_side, R.string.g_side_sub), Triple(GestureShot.TILE, R.string.triggers, R.string.triggers_sub),
        ).filter { it.first != GestureShot.DOWN || !Oem.takesSwipe }
        val box = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; tag = "gestures" }
        for (pair in each.chunked(if (tight) 1 else 2)) {
            val line = LinearLayout(this)
            pair.forEachIndexed { i, (kind, title, detail) ->
                line.addView(LinearLayout(this).apply {
                    orientation = LinearLayout.VERTICAL
                    addView(GestureShot(context, kind), LinearLayout.LayoutParams(MATCH_PARENT, dpi(96f)))
                    addView(text(getString(title), 16f, ink).apply { setPadding(dpi(4f), dpi(10f), dpi(4f), dpi(2f)) })
                    addView(small(getString(detail)).apply { setPadding(dpi(4f), 0, dpi(4f), 0) })
                }, LinearLayout.LayoutParams(0, WRAP_CONTENT, 1f).apply { if (i > 0) marginStart = dpi(16f) })
            }
            // A lone picture keeps its size
            if (!tight && pair.size < 2) line.addView(View(this), LinearLayout.LayoutParams(0, 1, 1f).apply { marginStart = dpi(16f) })
            box.addView(line, LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT).apply { topMargin = dpi(20f) })
        }
        col.addView(box)
    }

    private fun music() {
        header(getString(R.string.page_music))
        val g = group()
        toggle(g, getString(R.string.music_island), getString(R.string.music_sub), prefs.music, key = "music") { prefs.music = it; changed(); soon() }
        if (!prefs.music) { note(getString(R.string.music_off)); return }
        choice(g, getString(R.string.bars), listOf("short" to getString(R.string.bars_short), "always" to getString(R.string.bars_always), "still" to getString(R.string.bars_still)),
            prefs.musicBars, getString(R.string.bars_sub), "music.bars") { prefs.musicBars = it; changed() }
        label(getString(R.string.lyrics))
        val l = group()
        toggle(l, getString(R.string.lyrics_island), getString(R.string.lyrics_sub), prefs.lyrics, key = "lyrics") { prefs.lyrics = it; changed(); soon() }
        if (!prefs.lyrics) return
        toggle(l, getString(R.string.lyrics_online), getString(R.string.lyrics_online_sub), prefs.lyricsOnline, key = "lyrics.online") { prefs.lyricsOnline = it; changed() }
        val on = prefs.lockLyrics && (a11y() || UpdateCheck.canNotify(this))
        row(l, getString(R.string.lock_lyrics), null, text(getString(if (on) R.string.on else R.string.off), 14f, sub), key = "lock") { visit(Section::class.java, LYRICS) }
        if (Power.low(prefs)) note(getString(R.string.lock_low))
    }

    // Lock lyrics: drawn, or a notification
    private fun lyrics() {
        val over = a11y()
        val note = UpdateCheck.canNotify(this)
        if (over || note) { if (want) { want = false; prefs.lockLyrics = true; changed() } }
        else if (prefs.lockLyrics) want = true
        header(getString(R.string.lock_lyrics))
        val g = group()
        toggle(g, getString(R.string.lock_show), getString(R.string.lock_lyrics_sub), prefs.lockLyrics && (over || note), key = "lock") {
            want = it && !over && !note
            prefs.lockLyrics = it && !want
            changed()
            soon()
        }
        if (want) {
            label(getString(R.string.lock_need))
            val n = group()
            needs(n, "access", R.string.perm_access, R.string.lock_access_sub, icon = Icon.Hand, first = true)
            row(n, getString(R.string.lock_note), getString(R.string.lock_note_sub), button(getString(R.string.grant), false) { Grants.askNotes(this) }, Icon.Bell)
        }
        if (!prefs.lockLyrics || (!over && !note)) return
        if (!prefs.lyrics || !prefs.music) row(g, getString(R.string.lock_lyrics_off), null, button(getString(R.string.turn_on)) {
            prefs.lyrics = true; prefs.music = true; changed(); rebuild()
        })
        else if (Power.low(prefs)) note(getString(R.string.lock_low))
        // No accessibility, no mode to choose
        if (over) choice(g, getString(R.string.lock_mode), listOf("auto" to getString(R.string.lock_mode_auto), "note" to getString(R.string.lock_note)), prefs.lockMode,
            getString(R.string.lock_mode_sub), "lock.mode") { prefs.lockMode = it; changed(); soon() }
        else needs(g, "access", R.string.perm_access, R.string.lock_access_better)
        if (over && prefs.lockMode != "note") drawn() else noted(note)
    }

    private fun drawn() {
        val wide = resources.displayMetrics.widthPixels > resources.displayMetrics.heightPixels
        val view = LockPreview(this, prefs, Listener.instance?.verse?.art)
        col.addView(view, LinearLayout.LayoutParams(WRAP_CONTENT, WRAP_CONTENT).apply { gravity = Gravity.CENTER_HORIZONTAL; topMargin = dpi(24f) })
        note(getString(R.string.lock_crowd))
        val g = group()
        slider(g, getString(if (wide) R.string.lock_y_wide else R.string.lock_y), 0, 100, prefs.lockY(wide), {
            when (it) { 0 -> getString(R.string.lock_y_top); 100 -> getString(R.string.lock_y_low); else -> "$it%" }
        }, "lock.y") { prefs.setLockY(wide, it); view.fit(); Listener.instance?.lockChanged() }
        choice(g, getString(R.string.lock_size), listOf(R.string.size_small, R.string.size_medium, R.string.size_large).mapIndexed { i, s -> i to getString(s) }, prefs.lockSize, key = "lock.size") { prefs.lockSize = it; view.fit(); changed() }
        choice(g, getString(R.string.lock_align), listOf("left" to getString(R.string.align_left), "center" to getString(R.string.align_center)), prefs.lockAlign, key = "lock.align") { prefs.lockAlign = it; view.fit(); changed() }
        toggle(g, getString(R.string.lock_cover), getString(R.string.lock_cover_sub), prefs.lockCover, key = "lock.cover") { prefs.lockCover = it; view.fit(); changed() }
        toggle(g, getString(R.string.lock_awake), getString(R.string.lock_awake_sub), prefs.lockAwake == "charge", key = "lock.awake") { prefs.lockAwake = if (it) "charge" else "off"; changed() }
    }

    private fun noted(allowed: Boolean) {
        val g = group()
        if (!allowed) { row(g, getString(R.string.lock_note), getString(R.string.lock_note_sub), button(getString(R.string.grant)) { Grants.askNotes(this) }); return }
        if (Build.VERSION.SDK_INT < 36) { row(g, getString(R.string.lock_note), getString(R.string.lock_note_sub)); return }
        val ok = try { getSystemService(NotificationManager::class.java).canPostPromotedNotifications() } catch (_: Throwable) { false }
        if (ok) toggle(g, getString(R.string.lock_live), getString(R.string.lock_live_sub), prefs.lockLive, key = "lock.live") { prefs.lockLive = it; changed() }
        else row(g, getString(R.string.lock_live), getString(R.string.lock_live_off), button(getString(R.string.grant), false) {
            for (a in listOf("android.settings.APP_NOTIFICATION_PROMOTION_SETTINGS", Settings.ACTION_APP_NOTIFICATION_SETTINGS)) {
                try { startActivity(Intent(a).putExtra(Settings.EXTRA_APP_PACKAGE, packageName)); break } catch (_: Exception) { }
            }
        }, key = "lock.live")
    }

    private fun messages() {
        header(getString(R.string.page_messages))
        val m = group()
        toggle(m, getString(R.string.notifs), getString(R.string.notifs_sub), prefs.notifs, key = "notifs") { prefs.notifs = it; soon() }
        if (prefs.notifs) {
            toggle(m, getString(R.string.notif_content), getString(R.string.notif_content_sub), prefs.notifContent, key = "notifs.content") { prefs.notifContent = it; soon() }
            // One pop-up per message
            val system = Banners.systemOwns(prefs)
            choice(m, getString(R.string.banner_owner), listOf(Banners.SYSTEM to getString(R.string.banner_android), Banners.TEPI to getString(R.string.tepi_app_name)),
                Banners.owner(prefs), getString(if (system) R.string.banner_from_android else R.string.banner_from_tepi), "banner") { prefs.set("banner.owner", it); soon() }
            if (!system) row(m, getString(R.string.banner_apps), getString(R.string.banner_apps_sub, Banners.switchName(this)), key = "banner.apps") { startActivity(Intent(this, BannerApps::class.java)) }
        }
        val o = group()
        if (prefs.notifs && prefs.notifContent) toggle(o, getString(R.string.otp_island), getString(R.string.otp_island_sub), prefs.bool("otp.island", true), key = "otp") { prefs.set("otp.island", it) }
        else row(o, getString(R.string.otp_island), getString(R.string.otp_needs), button(getString(R.string.turn_on), false) {
            prefs.notifs = true; prefs.notifContent = true; prefs.set("otp.island", true); rebuild()
        }, key = "otp")
        val masked = prefs.sp.getLong(Listener.OTP_MASKED, 0L)
        if (masked > prefs.sp.getLong(Listener.OTP_READ, 0L)) note(getString(R.string.otp_masked))
        val off = AppFilter.blocked(prefs).size
        row(group(), getString(R.string.apps_row), if (off == 0) getString(R.string.apps_all_read) else resources.getQuantityString(R.plurals.apps_off, off, off), key = "apps") { startActivity(Intent(this, Apps::class.java)) }
    }

    private fun activities() {
        header(getString(R.string.page_activities))
        for ((name, rows) in ACTS) {
            label(getString(name))
            val g = group()
            for ((key, title, detail, icon) in rows) toggle(g, getString(title), getString(detail), prefs.bool(key, true), icon, key = key) { prefs.set(key, it); changed(); Listener.instance?.recount() }
        }
    }

    private fun replan() { Listener.instance?.reminders?.replan() }

    private fun minutes(vararg n: Int) = n.map { it to getString(R.string.t_min_n, it) }

    private fun reminders() {
        header(getString(R.string.page_reminders))
        lateinit var town: LinearLayout
        nest(getString(R.string.pray), getString(R.string.pray_sub), prefs.bool("pray", false), "pray", {
            prefs.set("pray", it)
            replan()
            // Without a city nothing can be calculated
            if (it && prefs.str("pray.city", "").isEmpty()) town.performClick()
        }) { g ->
            town = choice(g, getString(R.string.pray_city), Prayer.cities.map { it.name to it.name }.sortedBy { it.first }, prefs.str("pray.city", ""), key = "pray.city") { prefs.set("pray.city", it); replan() }
            choice(g, getString(R.string.pray_before), listOf(0 to getString(R.string.off)) + minutes(5, 10, 15), prefs.int("pray.before", 10), key = "pray.before") { prefs.set("pray.before", it); replan() }
        }
        nest(getString(R.string.drink), getString(R.string.drink_sub), prefs.bool("drink", false), "drink", { prefs.set("drink", it); replan() }) { g ->
            choice(g, getString(R.string.every), minutes(30, 45, 60, 90), prefs.int("drink.every", 60), key = "drink.every") { prefs.set("drink.every", it) }
            choice(g, getString(R.string.drink_goal), listOf(6, 8, 10, 12).map { it to getString(R.string.glasses, it) }, prefs.int("drink.goal", 8), key = "drink.goal") { prefs.set("drink.goal", it) }
        }
        toggle(group(), getString(R.string.eyes), getString(R.string.eyes_sub), prefs.bool("eyes", false), key = "eyes") { prefs.set("eyes", it); replan() }
        nest(getString(R.string.stretch), getString(R.string.stretch_sub), prefs.bool("stretch", false), "stretch", { prefs.set("stretch", it); replan() }) { g ->
            choice(g, getString(R.string.every), minutes(30, 60, 90), prefs.int("stretch.every", 60), key = "stretch.every") { prefs.set("stretch.every", it) }
        }
        // Classes come from Kulia or a calendar
        val ag = agenda
        if (ag == null || ag.kulia.signedIn || ag.vault.has("ics")) toggle(group(), getString(R.string.class_remind), getString(R.string.class_remind_sub), prefs.bool("class.remind", true), key = "class") { prefs.set("class.remind", it) }
        else row(group(), getString(R.string.class_remind), getString(R.string.class_needs), button(getString(R.string.connect_now), false) { visit(Section::class.java, CONNECT) }, key = "class")
    }

    private fun kept() {
        header(getString(R.string.page_kept))
        val g = group()
        val notes = Notes(this).all().size
        val items = Shelf(this).all().size
        row(g, getString(R.string.notes), if (notes == 0) getString(R.string.notes_empty) else resources.getQuantityString(R.plurals.notes_n, notes, notes), icon = Icon.Note, key = "notes") {
            startActivity(Intent(this, Items::class.java).putExtra(Items.MODE, Items.NOTES))
        }
        row(g, getString(R.string.shelf), if (items == 0) getString(R.string.shelf_empty) else resources.getQuantityString(R.plurals.shelf_n, items, items), icon = Icon.Shelf, key = "shelf") {
            startActivity(Intent(this, Items::class.java).putExtra(Items.MODE, Items.SHELF))
        }
        label(getString(R.string.focus_label))
        choice(group(), getString(R.string.focus_break), minutes(5, 10, 15, 20), prefs.int("focus.break", 5), getString(R.string.focus_break_sub), "focus") { prefs.set("focus.break", it) }
    }

    // Nothing works before the listener runs
    private fun asleep() {
        val g = group()
        if (!Listener.hasAccess(this)) needs(g, "listener", R.string.perm_listener, R.string.need_running, icon = Icon.Bell, first = true)
        else row(g, getString(R.string.perm_listener), getString(R.string.status_waiting), button(getString(R.string.check_connect)) { Listener.revive(this); soon(1500) }, Icon.Bell)
    }

    // Tepi on Windows
    private fun laptop() {
        header(getString(R.string.laptop))
        val pc = Listener.instance?.pc ?: return asleep()
        if (pc.paired) paired(pc) else unpaired(pc)
    }

    private fun paired(pc: Pc) {
        val name = pc.name.ifEmpty { pc.host }
        // One laptop at a time
        if (pc.parseLink(link) != null) note(getString(R.string.pc_swap, name))
        val g = group()
        row(g, name, if (pc.linked) getString(if (pc.online) R.string.pc_online else R.string.pc_offline, pc.host) else getString(R.string.pc_asleep), lamp(pc.online), Icon.Laptop)
        row(g, getString(R.string.pc_send_files), getString(R.string.pc_send_files_sub), icon = Icon.Send, key = "pc.files") { startActivity(Intent(this, PickSendActivity::class.java)) }
        label(getString(R.string.pc_share))
        val s = group()
        toggle(s, getString(R.string.pc_notifs), getString(R.string.pc_notifs_sub), pc.sendNotifs, key = "pc.notifs") { pc.sendNotifs = it }
        toggle(s, getString(R.string.pc_otp), getString(R.string.pc_otp_sub), pc.sendOtp, key = "pc.otp") { pc.sendOtp = it }
        addButton(button(getString(R.string.disconnect), false) {
            confirm(getString(R.string.pc_forget, name), getString(R.string.pc_forget_sub), getString(R.string.disconnect)) { pc.forget(); open = null; rebuild() }
        }, 20f)
    }

    private fun unpaired(pc: Pc) {
        note(getString(R.string.pc_intro))
        val scan = Scan.available(this)
        // Always unfolded when there is no scanner
        if (!scan) open = FORM
        label(getString(R.string.pc_steps))
        val g = group().apply { tag = "pc.steps" }
        val host = field(getString(R.string.pc_address))
        val code = field(getString(R.string.pc_code))
        code.inputType = android.text.InputType.TYPE_CLASS_TEXT or android.text.InputType.TYPE_TEXT_FLAG_CAP_CHARACTERS
        val bad = problem()
        var head: LinearLayout? = null
        lateinit var form: LinearLayout
        lateinit var go: TextView
        val show = { on: Boolean ->
            open = if (on) FORM else null
            head?.let { dress(it, on) }
            reveal(form, on)
        }
        // Filled only: the user taps Connect
        val fill = { raw: String? ->
            val got = pc.parseLink(raw)
            if (got == null) toast(getString(R.string.qr_bad))
            else {
                host.setText(got.first[0]); code.setText(got.second); qrHosts = got.first; bad.say(null)
                go.postDelayed({ go.requestRectangleOnScreen(Rect(0, 0, go.width, go.height + dpi(24f)), still) }, Flip.TIME + 20)
                show(true)
            }
        }
        // A scan can outlive this page
        fun read(raw: String?) {
            if (go.isAttachedToWindow) fill(raw)
            else if (isDestroyed) raw?.let { Listener.instance?.scanned(it) }
            else { link = raw; rebuild() }
        }
        step(g, 1, getString(R.string.pc_step1), getString(R.string.pc_step1_sub))
        if (scan) step(g, 2, getString(R.string.pc_step2), getString(R.string.pc_step2_sub), button(getString(R.string.scan_qr), icon = Icon.Scan) { Scan.qr(this, ::read) })
        else step(g, 2, getString(R.string.pc_step2_type), getString(R.string.pc_step2_type_sub))
        step(g, 3, getString(R.string.pc_step3), getString(R.string.pc_step3_sub))
        // Typing by hand is the fallback
        val f = group()
        if (scan) head = row(f, getString(R.string.pc_type), null, key = FORM) { show(open != FORM) }.also { dress(it, open == FORM) }
        form = if (scan) under(f, open == FORM) else f
        go = button(getString(R.string.pc_pair)) {
            val h = host.text.toString().trim()
            val c = code.text.toString().trim()
            if (!h.contains(':') || c.replace("-", "").length != 12) { bad.say(getString(R.string.pc_bad)); return@button }
            bad.say(null)
            val hosts = if (qrHosts.firstOrNull() == h) qrHosts else listOf(h)
            busy(go, getString(R.string.pc_pairing), { pc.pairAny(hosts, c) }) { ok -> if (ok) { open = null; rebuild() } else bad.say(getString(R.string.pc_failed)) }
        }
        code.enter { go.performClick() }
        form(form, named(getString(R.string.pc_address_name), host), named(getString(R.string.pc_code_name), code), bad, go)
        link?.let { link = null; fill(it) }
    }

    private fun step(g: LinearLayout, n: Int, title: String, detail: String, act: View? = null) {
        val badge = text("$n", 14f, ink, bold = true).apply {
            gravity = Gravity.CENTER
            background = android.graphics.drawable.GradientDrawable().apply { shape = android.graphics.drawable.GradientDrawable.OVAL; setColor(fill) }
        }
        row(g, title, detail, act, lead = badge, drop = true)
    }

    // One row per service, one form open
    private fun accounts() {
        header(getString(R.string.page_accounts))
        val ag = agenda ?: return asleep()
        note(getString(R.string.connect_intro))
        // Back from kulia.live
        link?.takeIf { it.startsWith("tepi://kulia") }?.let { raw ->
            link = null
            redeem(ag, Uri.parse(raw))
        }
        forms.clear()
        val g = group()
        kulia(g, ag)
        todoist(g, ag)
        notion(g, ag)
        calendars(g, ag)
        note(getString(R.string.connect_privacy))
    }

    private fun service(g: LinearLayout, id: String, name: String, state: String, icon: Icon): LinearLayout {
        val head = row(g, name, state, icon = icon, key = id) { unfold(if (open == id) null else id) }
        val form = under(g, open == id)
        forms[id] = head to form
        dress(head, open == id)
        return form
    }

    private fun dress(head: LinearLayout, on: Boolean) {
        head.getChildAt(head.childCount - 1).rotation = if (on) -90f else 90f
        if (Build.VERSION.SDK_INT >= 30) head.stateDescription = getString(if (on) R.string.unfolded else R.string.folded)
    }

    private fun unfold(id: String?) {
        open = id
        for ((k, v) in forms) { dress(v.first, k == id); reveal(v.second, k == id) }
    }

    private fun refreshed(ag: Agenda) { ag.refresh(); rebuild() }

    // Tokens are hard to find again
    private fun leave(name: String, act: () -> Unit) = button(getString(R.string.disconnect), false) {
        confirm(getString(R.string.pc_forget, name), getString(R.string.token_forget), getString(R.string.disconnect), act)
    }

    private fun redeem(ag: Agenda, uri: Uri) {
        val hash = uri.getQueryParameter("token_hash")
        val want = prefs.str("kulia.state", "")
        prefs.set("kulia.state", "")
        if (hash == null || want.isEmpty() || uri.getQueryParameter("state") != want) toast(getString(R.string.k_link_bad))
        else work({ ag.kulia.redeem(hash).also { if (it == null) runOnUiThread { ag.refresh() } } }) { err -> if (err != null) toast(getString(err)) else { open = "kulia"; rebuild() } }
    }

    private fun kulia(g: LinearLayout, ag: Agenda) {
        if (ag.kulia.signedIn) {
            val f = service(g, "kulia", getString(R.string.kulia_title), ag.kulia.email ?: getString(R.string.connected), Icon.Book)
            lateinit var out: TextView
            out = button(getString(R.string.sign_out), false) { busy(out, getString(R.string.signing_out), { ag.kulia.signOut() }) { refreshed(ag) } }
            form(f, small(getString(R.string.kulia_in)), out)
            return
        }
        form(service(g, "kulia", getString(R.string.kulia_title), getString(R.string.not_connected), Icon.Book), small(getString(R.string.kulia_sub)), button(getString(R.string.kulia_open)) {
            val state = java.util.UUID.randomUUID().toString().replace("-", "")
            prefs.set("kulia.state", state)
            web("https://kulia.live/tepi?app=android&state=$state")
        })
    }

    // Token field that checks before it saves
    private fun token(f: LinearLayout, how: String, name: String, save: (String, (Boolean) -> Unit, TextView) -> Unit) {
        val box = field(getString(R.string.token_hint, name), secret = true)
        val bad = problem()
        lateinit var go: TextView
        go = button(getString(R.string.connect_now)) {
            val tok = box.text.toString().trim()
            if (tok.isEmpty()) { bad.say(getString(R.string.token_empty)); box.requestFocus(); return@button }
            bad.say(null)
            save(tok, { ok -> if (!ok) bad.say(getString(R.string.token_bad, name)) }, go)
        }
        box.enter { go.performClick() }
        form(f, small(how), named(getString(R.string.token), box), bad, go)
    }

    private fun todoist(g: LinearLayout, ag: Agenda) {
        val on = ag.todoistToken != null
        val f = service(g, "todoist", getString(R.string.todoist_title), getString(if (on) R.string.connected else R.string.not_connected), Icon.Tasks)
        if (on) form(f, small(getString(R.string.todoist_sub)), leave(getString(R.string.todoist_title)) { ag.vault.put("todoist", null); refreshed(ag) })
        else token(f, getString(R.string.todoist_how), getString(R.string.todoist_title)) { tok, done, go ->
            busy(go, getString(R.string.checking), { Todoist(tok).tasks() != null }) { ok -> done(ok); if (ok) { ag.vault.put("todoist", tok); refreshed(ag) } }
        }
    }

    private fun notion(g: LinearLayout, ag: Agenda) {
        val tok = ag.notionToken
        val source = prefs.str("notion.source.name", "")
        val f = service(g, "notion", getString(R.string.notion_title), when {
            tok == null -> getString(R.string.not_connected)
            source.isEmpty() -> getString(R.string.notion_unpicked)
            else -> source
        }, Icon.File)
        if (tok == null) return token(f, getString(R.string.notion_how), getString(R.string.notion_title)) { t, done, go ->
            busy(go, getString(R.string.checking), { Notion(t).sources() }) { list -> done(list != null); if (list != null) { ag.vault.put("notion", t); rebuild() } }
        }
        val bad = problem()
        lateinit var choose: TextView
        choose = button(getString(R.string.notion_pick), source.isEmpty()) {
            busy(choose, getString(R.string.loading), { Notion(tok).sources() }) { list ->
                bad.say(when { list == null -> getString(R.string.token_bad, getString(R.string.notion_title)); list.isEmpty() -> getString(R.string.notion_none); else -> null })
                if (!list.isNullOrEmpty()) pick(getString(R.string.notion_pick), list.map { it.second }, list.indexOfFirst { it.first == prefs.str("notion.source", "") }) { i ->
                    prefs.set("notion.source", list[i].first)
                    prefs.set("notion.source.name", list[i].second)
                    refreshed(ag)
                }
            }
        }
        form(f, small(getString(R.string.notion_sub)), bad, choose, leave(getString(R.string.notion_title)) {
            ag.vault.put("notion", null)
            for (k in listOf("notion.source", "notion.source.name")) prefs.set(k, "")
            refreshed(ag)
        })
    }

    private fun calendars(g: LinearLayout, ag: Agenda) {
        val urls = ag.icsUrls
        val f = service(g, "ics", getString(R.string.calendar), if (urls.isEmpty()) getString(R.string.not_connected) else resources.getQuantityString(R.plurals.calendars_n, urls.size, urls.size), Icon.Calendar)
        for (u in urls) {
            val short = u.substringAfter("://").let { if (it.length > 40) it.take(39) + "…" else it }
            row(f, short, null, tool(Icon.Trash, getString(R.string.ics_drop, short)) {
                confirm(getString(R.string.ics_remove), short, getString(R.string.remove)) { ag.vault.put("ics", (ag.icsUrls - u).joinToString("\n")); refreshed(ag) }
            }).apply { setPaddingRelative(paddingStart, paddingTop, dpi(5f), paddingBottom) }
        }
        if (urls.size >= MOST) { form(f, small(getString(R.string.ics_full, MOST))); return }
        val box = field("https://")
        val bad = problem()
        lateinit var go: TextView
        go = button(getString(R.string.ics_add)) {
            val u = box.text.toString().trim()
            if (!u.startsWith("https://") && !u.startsWith("webcal://")) { bad.say(getString(R.string.ics_form)); return@button }
            bad.say(null)
            busy(go, getString(R.string.checking), { Ical.fetch(u) != null }) { ok ->
                if (ok) { ag.vault.put("ics", (ag.icsUrls + u).distinct().joinToString("\n")); refreshed(ag) } else bad.say(getString(R.string.ics_bad))
            }
        }
        box.enter { go.performClick() }
        form(f, small(getString(R.string.ics_how)), named(getString(R.string.ics_name), box), bad, go)
    }

    companion object {
        const val MODE = "mode"
        const val LINK = "link"
        const val ISLAND = "island"
        const val TABS = "tabs"
        const val MUSIC = "music"
        const val LYRICS = "lyrics"
        const val WANT = "want"
        const val MESSAGES = "messages"
        const val ACTIVITIES = "activities"
        const val REMINDERS = "reminders"
        const val PRODUCTIVITY = "productivity"
        const val LAPTOP = "laptop"
        const val CONNECT = "connect"
        private const val OPEN = "open"
        private const val HOSTS = "hosts"
        private const val FORM = "pc.code"

        // These two follow changes from outside
        private val LIVE = setOf(LAPTOP, CONNECT)

        val ACTS = listOf(
            R.string.act_group_trips to listOf(
                Quad("act.call", R.string.act_call, R.string.act_call_sub, Icon.Phone),
                Quad("act.nav", R.string.act_nav, R.string.act_nav_sub, Icon.Nav),
                Quad("act.live", R.string.act_live, R.string.act_live_sub, Icon.Flag),
            ),
            R.string.act_group_sound to listOf(
                Quad("act.charge", R.string.act_charge, R.string.act_charge_sub, Icon.Bolt),
                Quad("act.ringer", R.string.act_ringer, R.string.act_ringer_sub, Icon.Volume),
                Quad("act.audio", R.string.act_audio, R.string.act_audio_sub, Icon.Headphones),
            ),
            R.string.act_group_apps to listOf(
                Quad("act.progress", R.string.act_progress, R.string.act_progress_sub, Icon.Download),
                Quad("act.privacy", R.string.act_privacy, R.string.act_privacy_sub, Icon.Camera),
            ),
        )

        // Calendar links kept at once
        private const val MOST = 12
    }
}
