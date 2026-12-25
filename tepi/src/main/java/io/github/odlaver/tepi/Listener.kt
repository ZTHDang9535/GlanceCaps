package io.github.odlaver.tepi

import android.app.KeyguardManager
import android.app.Notification
import android.app.NotificationManager
import android.content.ComponentName
import android.content.Context
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.drawable.BitmapDrawable
import android.graphics.drawable.Drawable
import android.hardware.display.DisplayManager
import android.media.AudioManager
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.provider.Settings
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import android.view.Display
import android.view.WindowManager
import io.github.odlaver.tepi.scene.Action
import io.github.odlaver.tepi.scene.Alert
import io.github.odlaver.tepi.scene.AgentRow
import io.github.odlaver.tepi.scene.AgentScene
import io.github.odlaver.tepi.scene.AlertScene
import io.github.odlaver.tepi.scene.BriefScene
import io.github.odlaver.tepi.scene.CallScene
import io.github.odlaver.tepi.scene.ClassRow
import io.github.odlaver.tepi.scene.TaskRow
import io.github.odlaver.tepi.scene.TasksScene
import io.github.odlaver.tepi.scene.ClockScene
import io.github.odlaver.tepi.scene.IncomingScene
import io.github.odlaver.tepi.scene.Knob
import io.github.odlaver.tepi.scene.NavScene
import io.github.odlaver.tepi.scene.PrivacyScene
import io.github.odlaver.tepi.scene.ProgressScene
import io.github.odlaver.tepi.scene.Message
import io.github.odlaver.tepi.scene.NoteRow
import io.github.odlaver.tepi.scene.PrayerRow
import io.github.odlaver.tepi.scene.QuickScene
import io.github.odlaver.tepi.scene.ShelfActs
import io.github.odlaver.tepi.scene.ShelfRow
import io.github.odlaver.tepi.scene.ShelfScene
import io.github.odlaver.tepi.scene.TimerRow
import io.github.odlaver.tepi.scene.TimerScene

// Hosts the island while access is on
class Listener : NotificationListenerService() {
    var island: Island? = null
        private set
    var verse: Verse? = null
        private set
    private var media: Media? = null
    private var lock: LockLyrics? = null
    private val crowd = Crowd({ live.secret(it) }, { keyguard.isKeyguardLocked }) { lock?.crowded() }
    private var note: LyricNote? = null
    private lateinit var prefs: Prefs
    private lateinit var lyrics: Lyrics
    private lateinit var keyguard: KeyguardManager
    private lateinit var audio: AudioManager
    private val main = Handler(Looper.getMainLooper())
    private var wasLow = false
    private var wasLit = true
    private var plugged = false
    private val shown = Dedupe()
    private val sentPc = Dedupe()
    private val codes = HashMap<String, Long>()
    private val forwarded = HashSet<String>()
    lateinit var timers: Timers
    lateinit var reminders: Reminders
    lateinit var notes: Notes
    private lateinit var suruh: Suruh
    lateinit var shelf: Shelf
    private var alerts: AlertScene? = null
    lateinit var live: Live
    lateinit var agenda: Agenda
    lateinit var pc: Pc
    private lateinit var quick: Quick
    private lateinit var watch: Watch
    private var briefs: BriefScene? = null
    private var privacyScene: PrivacyScene? = null
    private var timerScene: TimerScene? = null
    private var shelfScene: ShelfScene? = null
    private var translateScene: io.github.odlaver.tepi.scene.TranslateScene? = null

    override fun onCreate() {
        super.onCreate()
        prefs = Prefs(this)
        keyguard = getSystemService(KeyguardManager::class.java)
        audio = getSystemService(AudioManager::class.java)
        Power.start(this) { power() }
        wasLow = Power.low(prefs)
        wasLit = Power.screenOn
        sweep()
        lyrics = Lyrics(java.io.File(cacheDir, "lyrics"))
        notes = Notes(this)
        shelf = Shelf(this)
        timers = Timers(prefs, ended = { timerEnded(it) }, changed = { island?.refresh() }, alarm = { Wake.set(this, Wake.TIMER, it) })
        reminders = Reminders(this, prefs, prayAlert = { i, at, now -> prayAlert(i, at, now) }, nudge = { nudge(it) })
        reminders.due = { text, at -> onceDue(text, at) }
        suruh = Suruh(this, timers, notes, reminders)
        agenda = Agenda(this, prefs, changed = { island?.refresh() }, classSoon = { classSoon(it) })
        pc = Pc(this, agenda.vault, prefs) { island?.refresh() }
        pc.onFile = { m, uri -> fromLaptop(m, uri) }
        pc.onSent = { m, p -> toLaptop(m, p) }
        quick = Quick(this) { island?.refresh() }
        live = Live(this, prefs, { n, pkg -> n.getLargeIcon()?.loadDrawable(this)?.let { bitmap(it) } ?: appIcon(pkg) }, { onLock(it) }) { island?.refresh(); lock?.update() }
        watch = Watch(this, prefs, brief = { k, t -> briefs?.show(k, t) }, lowBattery = { lowBattery(it) }, battery = { l, c ->
            pc.battery(l, c)
            if (c != plugged) { plugged = c; lock?.update() }
        }, privacy = { cam, mic ->
            privacyScene?.let { it.cam = cam; it.mic = mic }
            island?.refresh()
            lock?.update()
        })
    }

    // Only a real flip wakes anything
    private fun power() {
        if (!connected || !prefs.enabled) return
        val low = Power.low(prefs)
        if (low != wasLow) { wasLow = low; prefsChanged() }
        if (Power.screenOn == wasLit) return
        wasLit = Power.screenOn
        verse?.pace()
        if (wasLit) {
            reminders.wake()
            agenda.wake()
            // The key may have been unreadable before
            pc.start()
            pc.wake()
            ensureIsland()
            checkUpdate()
            offerLock()
        } else {
            reminders.sleep()
            agenda.sleep()
        }
    }

    // A dead process leaves its lyric notification
    private fun sweep() {
        val nm = getSystemService(NotificationManager::class.java)
        try { nm.cancel(LyricNote.ID); nm.deleteNotificationChannel("island") } catch (_: Exception) { }
    }

    override fun onListenerConnected() {
        instance = this
        connected = true
        prefs.sp.edit().putLong(SINCE, System.currentTimeMillis()).apply()
        if (media == null) {
            val m = Media(this, ComponentName(this, Listener::class.java)) { heard() }
            m.small = { Power.low(prefs) }
            media = m
            verse = Verse(m, lyrics, prefs)
            m.start()
        }
        applyEnabled()
        timers.report()
        checkUpdate()
    }

    // Song, play state, or position moved
    private fun heard() {
        if (!prefs.enabled) return
        verse?.sync()
        lock?.changed()
        note?.update()
        island?.mediaChanged()
        offerLock()
    }

    // New version: island card plus notification
    private fun checkUpdate() = UpdateCheck.maybe(this, prefs) { rel ->
        ensureIsland()
        island?.show(Message("tepi.update", getString(R.string.update_found, rel.version), getString(R.string.update_tap), appIcon(packageName), UpdateCheck.open(this, rel)))
    }

    // Follow the master switch
    fun applyEnabled() {
        if (prefs.enabled) {
            // Flips before this were not heard
            wasLow = Power.low(prefs)
            wasLit = Power.screenOn
            reminders.start()
            watch.start()
            agenda.start()
            pc.start()
            reread()
            ensureIsland()
            verse?.sync()
            Wake.guard(this)
        } else {
            Wake.set(this, Wake.GUARD, 0)
            quit()
            verse?.stop()
        }
        lockUp()
        Tile.refresh(this)
    }

    private fun reread() {
        val all = try { activeNotifications } catch (_: Exception) { null } ?: return
        val ranks = currentRanking
        crowd.fill(all) { key -> rank(ranks, key) }
        onInterruptionFilterChanged(currentInterruptionFilter)
        for (sbn in all) if (sbn.packageName != packageName && AppFilter.allowed(prefs, sbn.packageName)) live.posted(sbn)
    }

    private fun rank(all: RankingMap?, key: String) = all?.let { m -> Ranking().takeIf { m.getRanking(key, it) } }

    // An app or activity was toggled
    fun recount() {
        if (!connected || !prefs.enabled) return
        live.clear()
        reread()
        verse?.sync()
        island?.refresh()
        lock?.update()
    }

    // Everything the master switch pauses
    private fun quit() {
        main.removeCallbacks(retry)
        island?.detach()
        island = null
        reminders.stop()
        watch.stop()
        agenda.stop()
        pc.stop()
        crowd.clear()
        live.clear()
    }

    override fun onListenerDisconnected() {
        connected = false
        prefs.sp.edit().putLong(UNTIL, System.currentTimeMillis()).apply()
        teardown()
        revive(this)
    }

    override fun onDestroy() {
        connected = false
        Power.stop(this)
        teardown()
        timers.quit()
        super.onDestroy()
    }

    private fun teardown() {
        lock?.stop()
        lock = null
        note?.stop()
        note = null
        quit()
        media?.stop()
        media = null
        verse?.stop()
        verse = null
        if (instance === this) instance = null
    }

    // Overlay access may come later: retry
    fun ensureIsland() {
        if (!prefs.enabled) return
        val old = island
        // Overlay access came later: bars become visible
        if (old != null) { if (old.blind && Settings.canDrawOverlays(this)) rehost(); return }
        val m = media ?: return
        val v = verse ?: return
        val access = Access.instance
        val over = Settings.canDrawOverlays(this)
        if (access == null && !over) return
        val display = getSystemService(DisplayManager::class.java).getDisplay(Display.DEFAULT_DISPLAY) ?: return
        // Accessibility window sits above the status bar
        val type = if (access != null) WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY else WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
        val plain = if (over && Build.VERSION.SDK_INT >= 31) createWindowContext(display, WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY, null) else this
        var isl: Island? = null
        try {
            isl = Island(access ?: plain, if (access != null && over) plain else null, display, type, m, prefs, v)
            wire(isl)
            isl.attach()
        } catch (e: Exception) {
            isl?.detach()
            refused = e.javaClass.simpleName
            if (tries < WAITS.size) main.postDelayed(retry, WAITS[tries++])
            return
        }
        refused = null
        tries = 0
        island = isl
        isl.mediaChanged()
        lock?.update()
    }

    private var tries = 0
    private val retry = Runnable { ensureIsland() }

    // At most one lock screen reader
    private fun lockUp() {
        val m = media
        val v = verse
        val access = Access.instance
        val on = prefs.enabled && prefs.lockLyrics && m != null && v != null
        val over = on && access != null && prefs.lockMode != "note"
        if (lock != null && (!over || lock?.access !== access)) { lock?.stop(); lock = null }
        if (note != null && (!on || over || !UpdateCheck.canNotify(this))) { note?.stop(); note = null }
        if (m == null || v == null) return
        if (over && lock == null) {
            val display = getSystemService(DisplayManager::class.java).getDisplay(Display.DEFAULT_DISPLAY) ?: return
            val made = LockLyrics(access, display, m, prefs, v, busy = { watch.filming || calling() || island?.panelUp == true }, charging = { plugged }, crowd = crowd) { recall() }
            // The island asks for it while starting
            lock = made
            made.start()
        } else if (on && !over && note == null && UpdateCheck.canNotify(this)) {
            val made = LyricNote(this, m, prefs, v) { recall() }
            note = made
            made.start()
        }
        lock?.restyle()
        note?.update()
    }

    // Lines moved to or from the island
    private fun recall() { island?.let { it.music.recall(); it.refresh() } }

    private fun calling() = audio.mode != AudioManager.MODE_NORMAL || live.of(LiveKind.Incoming).isNotEmpty() || live.of(LiveKind.Call).isNotEmpty()

    // Offered once, on a locked timed song
    private fun offerLock() {
        val v = verse ?: return
        if (prefs.lockLyrics || !v.synced || media?.playing != true || !Power.screenOn || prefs.bool("hint.lock", false) || !keyguard.isKeyguardLocked) return
        prefs.set("hint.lock", true)
        alert(Alert("lyrics", getString(R.string.lock_offer), getString(R.string.lock_offer_sub), Icon.Lyrics, listOf(
            Action(getString(R.string.turn_on), primary = true, icon = Icon.Lyrics) { lockOn() },
            Action(getString(R.string.close)) { },
        ), 15_000))
    }

    private fun lockOn() {
        // Without either permission nothing could appear
        if (Access.instance == null && !UpdateCheck.canNotify(this)) {
            go(android.content.Intent(this, Section::class.java).putExtra(Section.MODE, Section.LYRICS).putExtra(Section.WANT, true))
            return
        }
        prefs.lockLyrics = true
        prefsChanged()
    }

    // Features into a fresh island
    private fun wire(isl: Island) {
        isl.music.aside = { isl.locked && (lock?.alive == true || note?.up == true) }
        isl.onPanel = { lock?.update() }
        isl.onFullHint = { fullHint() }
        val al = AlertScene(isl)
        val ts = TimerScene(isl, timers)
        alerts = al
        timerScene = ts
        isl.register(al)
        isl.register(ts)
        val br = BriefScene(isl)
        val pv = PrivacyScene(isl)
        briefs = br
        privacyScene = pv
        isl.register(br)
        isl.register(pv)
        isl.register(AgentScene(isl, pc))
        translateScene = io.github.odlaver.tepi.scene.TranslateScene(isl).also { isl.register(it) }
        isl.home.rows.add(AgentRow(isl, pc))
        isl.register(IncomingScene(isl, live))
        isl.register(CallScene(isl, live))
        isl.register(NavScene(isl, live))
        isl.register(ClockScene(isl, live))
        isl.register(ProgressScene(isl, live))
        isl.register(io.github.odlaver.tepi.scene.PromotedScene(isl, live))
        isl.home.rows.add(0, TimerRow(isl, timers, ts))
        isl.home.rows.add(1, ClassRow(isl, agenda))
        isl.home.rows.add(2, PrayerRow(isl, reminders))
        // Fixed tabs for every main feature
        val agendaTab = io.github.odlaver.tepi.scene.AgendaTab(isl, agenda) { section(Section.CONNECT) }
        isl.register(agendaTab)
        isl.register(io.github.odlaver.tepi.scene.PrayerTab(isl, reminders) { section(Section.REMINDERS) })
        isl.register(io.github.odlaver.tepi.scene.NotesTab(isl, notes, { newNote() }) { open(Items::class.java, Items.NOTES) })
        val sh = ShelfScene(isl, shelf, pc, ShelfActs(
            pick = { picked(it) },
            share = { isl.open(shelf.shareIntent(it)) },
            push = { Sender.item(this, shelf, it) },
            send = { go(android.content.Intent(this, PickSendActivity::class.java)) },
            link = { section(Section.LAPTOP) },
            all = { open(Items::class.java, Items.SHELF) },
        ))
        shelfScene = sh
        isl.register(sh)
        isl.register(QuickScene(isl, quick, knobs(isl)))
        isl.register(io.github.odlaver.tepi.scene.AgentsTab(isl, pc))
        isl.home.rows.add(TaskRow(isl, agenda, agendaTab))
        isl.home.rows.add(NoteRow(isl, notes) { open(Items::class.java, Items.NOTES) })
        isl.home.rows.add(ShelfRow(isl, shelf) { picked(it) })
        isl.homeExtras.add { if (Access.paused(this)) Action(getString(R.string.perm_access), primary = true, icon = Icon.Hand) { Access.openSettings(this) } else null }
        isl.homeExtras.add { if (!timers.active) Action(getString(R.string.t_focus_n, 25), primary = true, icon = Icon.Timer) { timers.focus(25) } else null }
        isl.homeExtras.add { Action(getString(R.string.note_new), icon = Icon.Note, personal = true) { newNote() } }
        isl.menuExtras.add { Action(getString(R.string.t_timer), icon = Icon.Timer) { isl.expand(ts) } }
        isl.menuExtras.add { Access.instance?.let { a -> Action(getString(R.string.bank_mode), icon = Icon.Shield) { a.stepAside(null) } } }
        isl.menuExtras.add { Action(getString(R.string.note_new), icon = Icon.Note, personal = true) { newNote() } }
        isl.menuExtras.add { Action(getString(R.string.suruh), icon = Icon.Keys) { ask() } }
    }

    // Switches on the controls page
    private fun knobs(isl: Island): List<Knob> {
        // Panel gone first
        fun out(i: android.content.Intent) { isl.collapse(); isl.open(i) }
        return listOf(
            Knob({ Icon.Torch }, { if (quick.torch) R.string.k_torch_on else R.string.k_torch }, { quick.torch }, { quick.lamp != null }) { quick.flip() },
            Knob({ when (quick.ringer) { AudioManager.RINGER_MODE_SILENT -> Icon.Mute; AudioManager.RINGER_MODE_VIBRATE -> Icon.Buzz; else -> Icon.Bell } },
                { when (quick.ringer) { AudioManager.RINGER_MODE_SILENT -> R.string.b_silent; AudioManager.RINGER_MODE_VIBRATE -> R.string.b_vibrate; else -> R.string.b_ring } },
                { quick.ringer != AudioManager.RINGER_MODE_NORMAL }) { if (!quick.ring()) out(android.content.Intent(Settings.ACTION_SOUND_SETTINGS)) },
            Knob({ Icon.Eye }, { if (isl.awake) R.string.k_awake_on else R.string.k_awake }, { isl.awake }) { isl.awake = !isl.awake },
            Knob({ Icon.Shot }, { R.string.k_shot }, shows = { quick.acts }) { isl.collapse(); main.postDelayed({ quick.shoot() }, SHOT_MS) },
            Knob({ Icon.Scan }, { R.string.scan_qr }) { out(android.content.Intent(this, ScanActivity::class.java)) },
            Knob({ Icon.Camera }, { R.string.k_camera }) { out(android.content.Intent(android.provider.MediaStore.INTENT_ACTION_STILL_IMAGE_CAMERA)) },
            Knob({ Icon.Globe }, { R.string.k_net }) { out(android.content.Intent(if (Build.VERSION.SDK_INT >= 29) Settings.Panel.ACTION_INTERNET_CONNECTIVITY else Settings.ACTION_WIFI_SETTINGS)) },
            Knob({ Icon.Lock }, { R.string.k_lock }, shows = { quick.acts }) { isl.collapse(); quick.lock() },
            Knob({ Icon.Keys }, { R.string.suruh }) { ask() },
        )
    }

    // Suruh Tepi: typed, offline
    private fun ask() {
        island?.input(getString(R.string.suruh_hint)) { text ->
            if (text.isBlank()) return@input
            val done = suruh.run(text)
            if (done != null) alert(Alert("suruh", done, "", Icon.Check, ms = 4000, short = getString(R.string.suruh)))
            else alert(Alert("suruh", getString(R.string.suruh_unknown), getString(R.string.suruh_try), Icon.Info, ms = 6000))
        }
    }

    private fun onceDue(text: String, at: Long) {
        ring(Alert("once:$at:$text", text, Words.time(at), Icon.Bell, listOf(Action(getString(R.string.close), primary = true, icon = Icon.Check) { }), 20_000, short = getString(R.string.short_reminder)), secret = true)
    }

    // Explain the first long fullscreen hide
    private fun fullHint() = alert(Alert("hint", getString(R.string.hint_full), "", Icon.Eye, listOf(
        Action(getString(R.string.change), primary = true, icon = Icon.Gear) { section(Section.ISLAND) },
        Action(getString(R.string.close)) { },
    ), 12_000))

    private fun section(mode: String) = go(android.content.Intent(this, Section::class.java).putExtra(Section.MODE, mode))
    private fun open(cls: Class<*>, mode: String) = go(android.content.Intent(this, cls).putExtra(Items.MODE, mode))

    // Unlock first when needed
    private fun go(i: android.content.Intent) {
        val isl = island
        if (isl != null) isl.open(i) else try { startActivity(i.addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK)) } catch (_: Exception) { }
    }

    private fun newNote() {
        island?.input(getString(R.string.note_hint)) { text ->
            if (text.isNotBlank()) { notes.add(text); alert(Alert("note", getString(R.string.note_saved), text, Icon.Note, ms = 2500, short = getString(R.string.note_saved))) }
        }
    }

    private fun picked(item: ShelfItem) {
        if (item.isText) {
            shelf.copy(item)
            alert(Alert("shelf", getString(R.string.copied), item.text!!.take(80), Icon.Copy, ms = 2500, short = getString(R.string.copied)))
            return
        }
        // Cloud files answer slowly
        Thread({
            val there = shelf.there(item)
            main.post { if (there) island?.open(shelf.openIntent(item)) else lost(item) }
        }, "shelf").start()
    }

    private fun lost(item: ShelfItem) {
        shelf.remove(item)
        val title = getString(R.string.shelf_gone)
        alert(Alert("shelf", title, item.name.orEmpty(), Icon.Info, ms = 4000, short = title))
        island?.refresh()
    }

    private fun alert(a: Alert) {
        ensureIsland()
        alerts?.show(a)
    }

    // Sound, plus an entry if unseen
    private fun ring(a: Alert, secret: Boolean = false) {
        alert(a)
        val stay = if (alerts?.up(a) == true) a.ms else 0L
        // Newer timer or prayer replaces older
        if (a.key in LOUD) Bell.tell(this, a.title, a.body, stay, secret, a.key) else Bell.tell(this, a.title, a.body, stay, secret)
    }

    // Alarm fired while asleep
    fun woke() {
        timers.due()
        if (!prefs.enabled) return
        reminders.now()
        agenda.now()
    }

    private fun classSoon(s: ClassSlot) {
        val (title, where) = Words.lesson(this, s)
        val acts = s.url?.let { u -> listOf(Action(getString(R.string.join), primary = true, icon = Icon.Open) {
            island?.open(android.content.Intent(android.content.Intent.ACTION_VIEW, android.net.Uri.parse(u)))
        }) } ?: emptyList()
        val card = Alert("class:${s.start}:${s.title}", title, where, Icon.Book, acts, 10_000, short = getString(R.string.short_class))
        if (!Power.screenOn) { ring(card, secret = true); return }
        // Silent while lit, noted when unread
        alert(card)
        if (alerts?.up(card) != true) Bell.note(this, title, where, s.start - System.currentTimeMillis(), secret = true)
    }

    private fun lowBattery(level: Int) {
        alert(Alert("battery", getString(R.string.low_battery, level), getString(R.string.low_battery_body), Icon.Battery, ms = 6000))
    }

    override fun onNotificationRemoved(sbn: StatusBarNotification) {
        crowd.drop(sbn.key)
        live.removed(sbn.key)
        island?.messages?.gone(sbn.key)
        if (forwarded.remove(sbn.key)) pc.removed(sbn.key)
    }

    // Finished since the last card, each way
    private val came = ArrayList<String>()
    private val went = ArrayList<String>()

    // Laptop files sit in Download/Tepi
    private fun fromLaptop(m: Move, uri: android.net.Uri?) {
        if (uri == null) missed(m, R.string.pc_file_failed)
        else {
            // Android 8 and 9 already copied it
            if (Build.VERSION.SDK_INT >= 29) shelf.addLink(m.name, contentResolver.getType(uri) ?: "application/octet-stream", uri, m.size, ShelfItem.IN, m.peer)
            came.add(m.name)
        }
        told(came, false, R.string.pc_file_in, R.plurals.files_in)
    }

    private fun toLaptop(m: Move, p: Parcel?) {
        if (p == null) missed(m, R.string.pc_send_failed)
        else {
            if (p.item != 0L) shelf.sent(p.item, m.peer) else shelf.addLink(p.name, p.mime, p.uri, p.size, ShelfItem.OUT, m.peer)
            went.add(m.name)
        }
        told(went, true, R.string.pc_sent, R.plurals.files_out)
    }

    // One card per batch
    private fun told(names: ArrayList<String>, out: Boolean, one: Int, many: Int) {
        if (names.isEmpty() || pc.moves.list.any { it.busy && it.sending == out }) return
        val n = names.size
        val body = names.joinToString(", ")
        names.clear()
        island?.refresh()
        if (island?.reads(shelfScene) == true) return
        val title = if (n == 1) getString(one) else resources.getQuantityString(many, n, n)
        val item = shelf.all().firstOrNull()
        val acts = when {
            n > 1 -> listOf(Action(getString(R.string.shelf_open), primary = true, icon = Icon.Shelf) { shelfScene?.let { island?.expand(it) } })
            !out && item?.opens == true -> listOf(
                Action(getString(R.string.open), primary = true, icon = Icon.Open) { picked(item) },
                Action(getString(R.string.share), icon = Icon.Share) { island?.open(shelf.shareIntent(item)) },
            )
            else -> emptyList()
        }
        alert(Alert(if (out) "pc.out" else "pc.in", title, body, if (out) Icon.Check else Icon.Download, acts, if (acts.isEmpty()) 4000 else 8000, short = title))
    }

    private fun missed(m: Move, what: Int) {
        if (island?.reads(shelfScene) == true) return
        val title = getString(what)
        val acts = m.again?.let { listOf(Action(getString(R.string.retry), primary = true, icon = Icon.Retry) { it() }) } ?: emptyList()
        alert(Alert("pc.bad", title, "${m.name} \u00b7 ${getString(m.why)}", Icon.Info, acts, 8000, short = title))
    }

    // From the island's QR button
    fun scanned(raw: String) {
        // Filled in, never linked on its own
        if (pc.parseLink(raw) != null) { go(android.content.Intent(this, Section::class.java).putExtra(Section.MODE, Section.LAPTOP).putExtra(Section.LINK, raw)); return }
        val web = raw.startsWith("http://", true) || raw.startsWith("https://", true)
        val copy = Action(getString(R.string.copy), primary = !web, icon = Icon.Copy) {
            try { getSystemService(android.content.ClipboardManager::class.java).setPrimaryClip(android.content.ClipData.newPlainText("Tepi", raw)) } catch (_: Exception) { }
        }
        val more = if (web) Action(getString(R.string.open), primary = true, icon = Icon.Open) { island?.open(android.content.Intent(android.content.Intent.ACTION_VIEW, android.net.Uri.parse(raw))) }
        else Action(getString(R.string.save), icon = Icon.Shelf) { shelf.addText(raw) }
        val title = getString(R.string.qr_read)
        alert(Alert("qr", title, raw.take(200), Icon.Scan, if (web) listOf(more, copy) else listOf(copy, more), 20_000, short = title))
    }

    // Codes only, never the notification itself
    private fun otpFrom(sbn: StatusBarNotification, island: Boolean): String? {
        val x = sbn.notification.extras
        val parts = listOf(x.getCharSequence(Notification.EXTRA_TITLE), x.getCharSequence(Notification.EXTRA_TEXT), x.getCharSequence(Notification.EXTRA_BIG_TEXT),
            lastBundle(sbn.notification)?.getCharSequence("text"), sbn.notification.tickerText).mapNotNull { it?.toString() }.distinct()
        val code = Otp.find(parts.joinToString("\n"))
        if (code == null) {
            if (mask != null && parts.any { it == mask }) prefs.sp.edit().putLong(OTP_MASKED, System.currentTimeMillis()).apply()
            return null
        }
        val now = SystemClock.uptimeMillis()
        codes.entries.removeAll { now - it.value > 120_000 }
        if (codes.containsKey(code)) return code
        codes[code] = now
        prefs.sp.edit().putLong(OTP_READ, System.currentTimeMillis()).apply()
        val app = appLabel(sbn.packageName)
        if (pc.linked && pc.sendOtp) pc.otp(app, code)
        if (island && prefs.notifs) offerCode(app, code)
        return code
    }

    // Android 15 masks codes for listeners
    private val mask by lazy {
        val sys = android.content.res.Resources.getSystem()
        @android.annotation.SuppressLint("DiscouragedApi")
        val id = if (Build.VERSION.SDK_INT >= 35) sys.getIdentifier("redacted_notification_message", "string", "android") else 0
        if (id != 0) sys.getString(id) else null
    }

    // Not while locked or content is hidden
    private fun offerCode(app: String, code: String) {
        if (!prefs.bool("otp.island", true) || !prefs.notifContent || keyguard.isKeyguardLocked) return
        val copy = Action(getString(R.string.copy), primary = true, icon = Icon.Copy) {
            val cm = getSystemService(android.content.ClipboardManager::class.java)
            val clip = android.content.ClipData.newPlainText(app, code)
            // Keep codes out of clipboard history
            clip.description.extras = android.os.PersistableBundle().apply { putBoolean("android.content.extra.IS_SENSITIVE", true) }
            try { cm.setPrimaryClip(clip) } catch (_: Exception) { }
        }
        alert(Alert("otp", getString(R.string.otp_code, code), app, Icon.Key, listOf(copy), 20_000, short = getString(R.string.short_code)))
    }

    // Messages to the laptop's Pesan
    private fun forward(sbn: StatusBarNotification, rankingMap: RankingMap?) {
        val n = sbn.notification
        if (sbn.isOngoing || !isMessage(n) || n.flags and Notification.FLAG_GROUP_SUMMARY != 0) return
        if (rankingMap != null) {
            val rank = Ranking()
            if (rankingMap.getRanking(sbn.key, rank) && rank.importance < NotificationManager.IMPORTANCE_DEFAULT) return
        }
        if (mine(n)) return
        val (title, text) = chat(n)
        if (title.isEmpty() && text.isEmpty()) return
        if (!sentPc.fresh(sbn, title, text, conv(n, title))) return
        val app = appLabel(sbn.packageName)
        if (forwarded.size > 500) forwarded.clear()
        forwarded.add(sbn.key)
        if (prefs.notifContent) pc.notif(sbn.key, sbn.packageName, app, title.ifEmpty { app }, text, appIcon(sbn.packageName))
        else pc.notif(sbn.key, sbn.packageName, app, app, getString(R.string.new_message), appIcon(sbn.packageName))
    }

    private fun timerEnded(k: Timers.Kind) {
        val total = if (k == Timers.Kind.Countdown) timers.totalMs else 0L
        val (title, body) = Words.timer(this, k, total)
        val acts = when {
            k == Timers.Kind.Break -> listOf(Action(getString(R.string.t_focus_n, 25), primary = true, icon = Icon.Timer) { timers.focus(25) })
            total > 0L -> listOf(Action(getString(R.string.t_repeat), primary = true, icon = Icon.Retry) { timers.countdownMs(total) })
            else -> emptyList()
        }
        ring(Alert("timer", title, body, Icon.Timer, acts, 8000))
    }

    private fun prayAlert(i: Int, at: Long, now: Boolean) {
        val (title, body) = Words.prayer(this, i, at, now)
        val card = Alert("pray", title, body, Icon.Moon, ms = if (now) 10_000 else 7000)
        if (now) { ring(card); return }
        // The early notice never makes a sound
        alert(card)
        if (alerts?.up(card) != true) Bell.note(this, title, body, at - System.currentTimeMillis(), tag = "pray")
    }

    private fun nudge(n: Nudge) {
        val later = Action(getString(R.string.later)) { reminders.snooze(15) }
        when (n) {
            Nudge.Drink -> alert(Alert("nudge", getString(R.string.n_drink), getString(R.string.n_drink_count, reminders.drinkCount(), reminders.drinkGoal()), Icon.Drop,
                listOf(Action(getString(R.string.n_drank), primary = true, icon = Icon.Check) { reminders.drank() }, later), 12_000))
            Nudge.Eyes -> alert(Alert("nudge", getString(R.string.n_eyes), getString(R.string.n_eyes_body), Icon.Eye, listOf(later), 20_000))
            Nudge.Stretch -> alert(Alert("nudge", getString(R.string.n_stretch), getString(R.string.n_stretch_body), Icon.Stretch, listOf(later), 12_000))
        }
    }

    // Accessibility came or went
    fun rehost() {
        main.removeCallbacks(retry)
        tries = 0
        island?.detach()
        island = null
        // Text sizes are read once
        lock?.stop()
        lock = null
        ensureIsland()
        lockUp()
    }

    // Calibration page shows the guide
    fun calibrate(on: Boolean) { island?.calibrating = on }

    fun prefsChanged() {
        verse?.sync()
        island?.prefsChanged()
        lockUp()
    }

    // Height slider moves only the lyrics
    fun lockChanged() { lock?.restyle() }

    // Appearance settings: restyle and preview
    fun lookChanged() {
        ensureIsland()
        island?.lookChanged()
        lock?.restyle()
    }

    fun test() {
        ensureIsland()
        island?.show(Message("tepi.test", getString(R.string.test_title), getString(R.string.test_text), appIcon(packageName), null))
    }

    // From tile, shortcuts, notifications
    fun command(what: String): Boolean {
        ensureIsland()
        val isl = island ?: return false
        when (what) {
            Open.HOME -> isl.openHome()
            "focus" -> timers.focus(25)
            "timer" -> timerScene?.let { isl.expand(it) }
            "note" -> newNote()
            "ask" -> ask()
            else -> return false
        }
        return true
    }

    override fun onInterruptionFilterChanged(filter: Int) { crowd.hushed = filter > INTERRUPTION_FILTER_ALL }

    override fun onNotificationPosted(sbn: StatusBarNotification, rankingMap: RankingMap?) {
        if (!prefs.enabled) return
        val rank = rank(rankingMap, sbn.key)
        crowd.put(sbn, rank)
        // Our own reminders and lyrics
        if (sbn.packageName == packageName) return
        AppFilter.saw(prefs, sbn.packageName)
        val allowed = AppFilter.allowed(prefs, sbn.packageName)
        val code = otpFrom(sbn, allowed)
        // User turned this app off
        if (!allowed) return
        live.posted(sbn)
        if ((code == null || !pc.sendOtp) && pc.linked && pc.online) forward(sbn, rankingMap)
        val isl = island ?: return
        if (!prefs.notifs) return
        val n = sbn.notification
        if (sbn.isOngoing || !isMessage(n)) return
        val locked = keyguard.isKeyguardLocked
        if (locked && live.secret(sbn) == Secret.Hidden) return
        // The code card already covers this message
        if (code != null && prefs.bool("otp.island", true) && prefs.notifContent && !locked) return
        if (n.flags and Notification.FLAG_GROUP_SUMMARY != 0) return
        if (rank != null && rank.importance < NotificationManager.IMPORTANCE_DEFAULT) return
        // Our own reply echoed back
        if (mine(n)) return
        val (title, text) = chat(n)
        if (title.isEmpty() && text.isEmpty()) return
        // Repeats, updates, history: one alert
        if (!shown.fresh(sbn, title, text, conv(n, title))) return

        Banners.note(prefs, sbn.packageName, rank)
        // Android shows or silences it: stay small
        val dnd = rank != null && !rank.matchesInterruptionFilter()
        val quiet = dnd || (Banners.systemOwns(prefs) && Banners.systemPeeks(rank, locked))
        val reveal = prefs.notifContent && !locked
        val app = appLabel(sbn.packageName)
        val badge = appIcon(sbn.packageName)
        val icon = n.getLargeIcon()?.loadDrawable(this)?.let { bitmap(it) } ?: badge
        val reply = if (reveal) n.actions?.firstOrNull { a -> a.remoteInputs?.any { it.allowFreeFormInput } == true } else null
        val others = if (reveal) n.actions?.filter { it !== reply && it.remoteInputs.isNullOrEmpty() && it.actionIntent != null }?.take(2).orEmpty() else emptyList()
        val built = if (reveal) Message(sbn.key, title.ifEmpty { app }, text, icon, n.contentIntent, reply, others, app, badge, sbn.postTime, quiet)
        else Message(sbn.key, app, getString(R.string.new_message), badge, n.contentIntent, app = app, appIcon = badge, at = sbn.postTime, quiet = quiet)
        isl.show(built)
    }

    // Channel choice for the lock screen
    private fun onLock(key: String): Int? = try {
        Ranking().takeIf { currentRanking?.getRanking(key, it) == true }?.channel?.lockscreenVisibility
    } catch (_: Exception) { null }

    private fun isMessage(n: Notification): Boolean {
        if (n.extras.containsKey(Notification.EXTRA_MEDIA_SESSION)) return false
        if (n.category == Notification.CATEGORY_MESSAGE || n.category == Notification.CATEGORY_EMAIL) return true
        if (n.extras.containsKey(Notification.EXTRA_MESSAGES)) return true
        return n.actions?.any { it.remoteInputs?.isNotEmpty() == true } == true
    }

    // Last message sent by the user
    @Suppress("DEPRECATION")
    private fun mine(n: Notification): Boolean {
        val last = lastBundle(n) ?: return false
        val sender = senderOf(last)
        val person = if (Build.VERSION.SDK_INT >= 28) n.extras.getParcelable<android.app.Person>(Notification.EXTRA_MESSAGING_PERSON)?.name else null
        val self = (person ?: n.extras.getCharSequence(Notification.EXTRA_SELF_DISPLAY_NAME))?.toString()?.trim()
        if (self.isNullOrEmpty()) return false
        return sender == null || sender == self
    }

    // Chat identity for history checks
    private fun conv(n: Notification, title: String): String =
        n.extras.getCharSequence(Notification.EXTRA_CONVERSATION_TITLE)?.toString()?.trim()?.takeIf { it.isNotEmpty() } ?: title

    // Newest message; EXTRA_TITLE may be the account
    private fun chat(n: Notification): Pair<String, String> {
        val x = n.extras
        val conv = x.getCharSequence(Notification.EXTRA_CONVERSATION_TITLE)?.toString()?.trim()?.takeIf { it.isNotEmpty() }
        val last = lastBundle(n)
        val sender = last?.let { senderOf(it) }
        // Android 8 has no group flag
        val group = (if (Build.VERSION.SDK_INT >= 28) x.getBoolean(Notification.EXTRA_IS_GROUP_CONVERSATION) else x.getCharSequence(Notification.EXTRA_CONVERSATION_TITLE) != null) && conv != null
        val body = last?.getCharSequence("text")?.toString()?.trim()?.takeIf { it.isNotEmpty() }
            ?: x.getCharSequence(Notification.EXTRA_TEXT)?.toString()?.trim().orEmpty()
        val title = (if (group) conv else sender ?: conv ?: x.getCharSequence(Notification.EXTRA_TITLE)?.toString()?.trim()).orEmpty()
        return title to (if (group && sender != null) "$sender: $body" else body)
    }

    @Suppress("DEPRECATION")
    private fun lastBundle(n: Notification): android.os.Bundle? =
        n.extras.getParcelableArray(Notification.EXTRA_MESSAGES)?.lastOrNull() as? android.os.Bundle

    // Person name first, legacy sender string second
    @Suppress("DEPRECATION")
    private fun senderOf(b: android.os.Bundle): String? {
        val person = if (Build.VERSION.SDK_INT >= 28) b.getParcelable<android.app.Person>("sender_person")?.name else null
        return (person ?: b.getCharSequence("sender"))?.toString()?.trim()?.takeIf { it.isNotEmpty() }
    }

    private fun appLabel(pkg: String): String = try {
        packageManager.getApplicationLabel(packageManager.getApplicationInfo(pkg, 0)).toString()
    } catch (_: Exception) { pkg }

    // Progress updates arrive many times a second
    private val icons = android.util.LruCache<String, Bitmap>(24)

    private fun appIcon(pkg: String): Bitmap? = icons.get(pkg) ?: try {
        bitmap(packageManager.getApplicationIcon(pkg)).also { icons.put(pkg, it) }
    } catch (_: Exception) { null }

    private fun bitmap(d: Drawable): Bitmap {
        if (d is BitmapDrawable && d.bitmap != null) return d.bitmap
        val side = (48 * resources.displayMetrics.density).toInt()
        val bmp = Bitmap.createBitmap(side, side, Bitmap.Config.ARGB_8888)
        val c = Canvas(bmp)
        d.setBounds(0, 0, side, side)
        d.draw(c)
        return bmp
    }

    companion object {
        var instance: Listener? = null
            private set

        // User-set, so shown over video too
        private val LOUD = setOf("timer", "pray")
        private val WAITS = longArrayOf(1000, 5000, 30_000)

        // Panel gone before the picture
        private const val SHOT_MS = 600L

        const val SINCE = "listener.on"
        const val UNTIL = "listener.off"
        const val OTP_READ = "otp.at"
        const val OTP_MASKED = "otp.masked"

        // Why Android refused the last window
        var refused: String? = null
            private set

        private var revivedAt = 0L

        // Battery savers drop the listener silently
        fun revive(c: Context) {
            if (instance != null || !Prefs(c).enabled || !hasAccess(c)) return
            val now = SystemClock.elapsedRealtime()
            if (revivedAt > 0 && now - revivedAt < 3000L) return
            revivedAt = now
            val me = ComponentName(c, Listener::class.java)
            try { requestRebind(me) } catch (_: Exception) { }
            // Toggling the component makes Android bind
            val pm = c.packageManager
            try {
                val on = pm.getComponentEnabledSetting(me) == PackageManager.COMPONENT_ENABLED_STATE_ENABLED
                pm.setComponentEnabledSetting(me, if (on) PackageManager.COMPONENT_ENABLED_STATE_DEFAULT else PackageManager.COMPONENT_ENABLED_STATE_ENABLED, PackageManager.DONT_KILL_APP)
            } catch (_: Exception) { }
        }

        // Translation result into the island
        fun translated(src: String, out: String, pair: String): Boolean {
            val l = instance ?: return false
            l.ensureIsland()
            val t = l.translateScene ?: return false
            if (l.island?.shows(t.priority, false) != true) return false
            t.show(src, out, pair)
            return true
        }

        // Shelf saved: tell through the island
        fun shelved(msg: String): Boolean {
            val l = instance ?: return false
            val al = l.alerts
            if (al == null || l.island?.shows(al.priority, false) != true) return false
            l.alert(Alert("shelf", msg, "", Icon.Shelf, ms = 2500))
            return true
        }

        // File progress is on the island
        fun showsMoves(): Boolean {
            val l = instance ?: return false
            return l.shelfScene?.let { l.island?.shows(it.priority, false) } == true
        }

        var connected = false
            private set

        fun openSettings(c: Context) {
            val me = ComponentName(c, Listener::class.java).flattenToString()
            val all = android.content.Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS)
            val own = if (Build.VERSION.SDK_INT >= 30) android.content.Intent(Settings.ACTION_NOTIFICATION_LISTENER_DETAIL_SETTINGS)
                .putExtra(Settings.EXTRA_NOTIFICATION_LISTENER_COMPONENT_NAME, me) else all
            try { c.startActivity(own) } catch (_: Exception) { c.startActivity(all) }
        }

        fun hasAccess(context: Context): Boolean {
            val me = ComponentName(context, Listener::class.java)
            if (Build.VERSION.SDK_INT >= 27) return context.getSystemService(NotificationManager::class.java).isNotificationListenerAccessGranted(me)
            // Android 8.0: read the setting
            val list = Settings.Secure.getString(context.contentResolver, "enabled_notification_listeners").orEmpty()
            return list.split(':').any { ComponentName.unflattenFromString(it) == me }
        }
    }
}
