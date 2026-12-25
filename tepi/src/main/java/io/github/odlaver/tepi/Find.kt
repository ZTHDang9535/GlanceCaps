package io.github.odlaver.tepi

import android.content.Intent
import android.content.res.Configuration
import android.os.Build
import android.os.Bundle
import android.text.Editable
import android.text.InputType
import android.text.TextWatcher
import android.view.Gravity
import android.view.View
import android.view.ViewGroup.LayoutParams.WRAP_CONTENT
import android.view.inputmethod.EditorInfo
import android.widget.LinearLayout
import android.widget.TextView
import java.util.Locale

// Pages shared by home and search
enum class Spot(val title: Int, val icon: Icon, private val page: Class<*>, private val mode: String) {
    Look(R.string.section_look, Icon.Palette, Pane::class.java, Pane.LOOK),
    Place(R.string.page_place, Icon.Target, Section::class.java, Section.ISLAND),
    Tabs(R.string.page_tabs, Icon.Tabs, Section::class.java, Section.TABS),
    Songs(R.string.page_music, Icon.Music, Section::class.java, Section.MUSIC),
    Texts(R.string.page_messages, Icon.Chat, Section::class.java, Section.MESSAGES),
    Phone(R.string.page_activities, Icon.Phone2, Section::class.java, Section.ACTIVITIES),
    Alarms(R.string.page_reminders, Icon.Moon, Section::class.java, Section.REMINDERS),
    Kept(R.string.page_kept, Icon.Note, Section::class.java, Section.PRODUCTIVITY),
    Computer(R.string.laptop, Icon.Laptop, Section::class.java, Section.LAPTOP),
    Links(R.string.page_accounts, Icon.Calendar, Section::class.java, Section.CONNECT),
    Guide(R.string.page_guide, Icon.Bulb, Pane::class.java, Pane.GUIDE),
    Allow(R.string.page_grants, Icon.Shield, Pane::class.java, Pane.GRANTS),
    Tongue(R.string.page_backup, Icon.Globe, Pane::class.java, Pane.GENERAL),
    About(R.string.section_about, Icon.Info, Pane::class.java, Pane.ABOUT),
    // One step deeper than home
    Lock(R.string.lock_lyrics, Icon.Lock, Section::class.java, Section.LYRICS),
    Fit(R.string.calibrate, Icon.Camera, Pane::class.java, Pane.CALIBRATE);

    fun open(from: Page, row: String? = null) = from.startActivity(Intent(from, page).putExtra(Section.MODE, mode).putExtra(Page.AT, row))
}

// Every setting, found by name
class Find : Page() {
    private class Hit(val at: Spot, val key: String?, val title: Int, val detail: Int = 0, val words: String = "") {
        // Both languages, whichever is on
        var names = emptyList<String>()
        var rest = ""
    }

    private val hits by lazy { index() }
    private lateinit var wipe: View
    private lateinit var count: TextView
    private var fresh = false

    override fun onCreate(savedInstanceState: Bundle?) {
        fresh = savedInstanceState == null
        super.onCreate(savedInstanceState)
    }

    override fun build() {
        val box = field(getString(R.string.find)).apply {
            inputType = InputType.TYPE_CLASS_TEXT
            imeOptions = EditorInfo.IME_ACTION_DONE
        }
        wipe = tool(Icon.Close, getString(R.string.find_clear)) { box.setText("") }
        pin(LinearLayout(this).apply {
            gravity = Gravity.CENTER_VERTICAL
            setPadding(0, 0, 0, dpi(8f))
            addView(tool(Icon.Up, getString(R.string.back)) { finish() }.apply { rotation = -90f }, LinearLayout.LayoutParams(dpi(48f), dpi(48f)).apply { marginStart = -dpi(13f) })
            addView(box, LinearLayout.LayoutParams(0, WRAP_CONTENT, 1f))
            addView(wipe, LinearLayout.LayoutParams(dpi(48f), dpi(48f)).apply { marginEnd = -dpi(13f) })
        })
        // Stays put, so TalkBack hears each change
        count = small("").apply {
            setPadding(dpi(16f), dpi(8f), dpi(16f), 0)
            accessibilityLiveRegion = View.ACCESSIBILITY_LIVE_REGION_POLITE
        }
        col.addView(count)
        box.addTextChangedListener(object : TextWatcher {
            override fun afterTextChanged(s: Editable?) = show(s.toString().trim())
            override fun beforeTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) = Unit
            override fun onTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) = Unit
        })
        show("")
        if (fresh) box.requestFocus()
    }

    // Only the results change, never the field
    private fun show(asked: String) {
        while (col.childCount > 2) col.removeViewAt(col.childCount - 1)
        wipe.visibility = if (asked.isEmpty()) View.INVISIBLE else View.VISIBLE
        count.visibility = if (asked.isEmpty()) View.GONE else View.VISIBLE
        if (asked.isEmpty()) return pages(Spot.values().filter { it < Spot.Lock })
        val words = asked.lowercase().split(' ').filter { it.isNotEmpty() }
        val found = hits.mapNotNull { h -> rank(h, words)?.let { h to it } }.sortedBy { it.second }.take(MOST).map { it.first }
        count.text = if (found.isEmpty()) getString(R.string.find_none, asked) else resources.getQuantityString(R.plurals.find_n, found.size, found.size)
        if (found.isEmpty()) return pages(listOf(Spot.Look, Spot.Songs, Spot.Texts, Spot.Computer, Spot.Allow))
        val (whole, rows) = found.partition { it.key == null }
        if (whole.isNotEmpty()) pages(whole.map { it.at })
        for ((spot, list) in rows.groupBy { it.at }) {
            label(getString(spot.title))
            val g = group()
            for (h in list) row(g, getString(h.title), if (h.detail == 0) null else getString(h.detail)) { spot.open(this, h.key) }
        }
    }

    private fun pages(spots: List<Spot>) {
        label(getString(R.string.find_pages))
        val g = group()
        for (s in spots) row(g, getString(s.title), icon = s.icon) { s.open(this) }
    }

    // Lower is closer, null without match
    private fun rank(h: Hit, words: List<String>): Int? = words.sumOf { w ->
        val near = when {
            h.names.any { it.startsWith(w) } -> 0
            h.names.any { " $w" in it } -> 1
            w.length < 2 -> return null
            " $w" in " ${h.words}" -> 2
            h.names.any { w in it } -> 3
            w.length > 2 && " $w" in h.rest -> 4
            else -> return null
        }
        near
    }

    private fun index(): List<Hit> {
        val tongues = listOf("en", "in").map { createConfigurationContext(Configuration(resources.configuration).apply { setLocale(Locale.forLanguageTag(it)) }).resources }
        val all = Spot.values().filter { it < Spot.Lock }.map { Hit(it, null, it.title) } + rows() + Tab.values().map { Hit(Spot.Tabs, "tab.${it.id}", it.title, words = "tab urutan order") }
        for (h in all) {
            h.names = tongues.map { it.getString(h.title).lowercase() }
            h.rest = tongues.joinToString("") { r -> listOf(h.detail, h.at.title).filter { it != 0 }.joinToString("") { " " + r.getString(it).lowercase() } }
        }
        return all
    }

    private fun rows() = listOf(
        Hit(Spot.Look, "look.idle", R.string.idle_shape, words = "bentuk shape pill pil ring cincin baterai battery sembunyi hidden"),
        Hit(Spot.Look, "look.idle.eyes", R.string.idle_eyes, R.string.idle_eyes_sub, "kedip blink"),
        Hit(Spot.Look, "look.tint", R.string.island_color, words = "color hitam black putih white"),
        Hit(Spot.Look, "look.tint.theme", R.string.theme, words = "gelap dark terang light malam night mode"),
        Hit(Spot.Look, "look.material", R.string.material, words = "kaca cair buram glass liquid frost blur transparan transparent"),
        Hit(Spot.Look, "look.opacity", R.string.opacity, R.string.opacity_note, "transparan transparansi transparent transparency tembus"),
        Hit(Spot.Look, "look.material.outline", R.string.outline, R.string.outline_sub, "border"),
        Hit(Spot.Look, "look.accent", R.string.accent, words = "color hijau green biru blue jingga orange pink sampul cover"),
        Hit(Spot.Look, "look.panel", R.string.panel_style, words = "mengambang floating menempel attached kartu card"),
        Hit(Spot.Look, "look.width", R.string.panel_width, words = "ukuran size besar kecil"),
        Hit(Spot.Look, "look.radius", R.string.panel_radius, words = "bulat round lengkung"),
        Hit(Spot.Look, "look.close", R.string.close_after, words = "durasi lama detik seconds timeout"),
        Hit(Spot.Look, "look.motion", R.string.motion, R.string.motion_note, "animasi animation pegas spring bounce halus smooth"),
        Hit(Spot.Place, "anchor", R.string.anchor, words = "posisi position kamera camera tengah centre center"),
        Hit(Spot.Fit, null, R.string.calibrate, R.string.calibrate_sub, "kalibrasi calibration geser"),
        Hit(Spot.Place, "lockscreen", R.string.lockscreen, R.string.lockscreen_sub, "terkunci locked"),
        Hit(Spot.Place, "hide.landscape", R.string.hide_landscape, R.string.hide_landscape_sub, "miring rotate"),
        Hit(Spot.Place, "hide.fullscreen", R.string.hide_fullscreen, R.string.hide_fullscreen_sub, "youtube film movie"),
        Hit(Spot.Place, "power", R.string.power_low, R.string.power_sub, "baterai battery irit lemot"),
        Hit(Spot.Fit, "cal.x", R.string.cal_x, words = "horizontal"),
        Hit(Spot.Fit, "cal.y", R.string.cal_y, words = "vertikal vertical tinggi height"),
        Hit(Spot.Fit, "cal.size", R.string.cal_size, words = "lingkaran circle"),
        Hit(Spot.Tabs, "camera", R.string.camera_tap, R.string.camera_tap_sub, "sentuh touch"),
        Hit(Spot.Tabs, "gestures", R.string.gestures, words = "ketuk tap geser swipe tahan hold"),
        Hit(Spot.Songs, "music", R.string.music_island, R.string.music_sub, "lagu song spotify"),
        Hit(Spot.Songs, "music.bars", R.string.bars, R.string.bars_sub, "animasi equalizer"),
        Hit(Spot.Songs, "lyrics", R.string.lyrics_island, R.string.lyrics_sub, "karaoke"),
        Hit(Spot.Songs, "lyrics.online", R.string.lyrics_online, R.string.lyrics_online_sub, "internet"),
        Hit(Spot.Lock, null, R.string.lock_lyrics, R.string.lock_lyrics_sub, "terkunci locked"),
        Hit(Spot.Lock, "lock.mode", R.string.lock_mode, R.string.lock_mode_sub),
        Hit(Spot.Lock, "lock.y", R.string.lock_y, words = "posisi position tinggi"),
        Hit(Spot.Lock, "lock.size", R.string.lock_size, words = "font kecil besar small large"),
        Hit(Spot.Lock, "lock.align", R.string.lock_align, words = "kiri left tengah centre center"),
        Hit(Spot.Lock, "lock.cover", R.string.lock_cover, R.string.lock_cover_sub, "album color"),
        Hit(Spot.Lock, "lock.awake", R.string.lock_awake, R.string.lock_awake_sub, "charge cas"),
        Hit(Spot.Lock, "lock.live", R.string.lock_live, R.string.lock_live_sub),
        Hit(Spot.Texts, "notifs", R.string.notifs, R.string.notifs_sub, "notif chat whatsapp wa sms"),
        Hit(Spot.Texts, "notifs.content", R.string.notif_content, R.string.notif_content_sub, "privasi privacy teks"),
        Hit(Spot.Texts, "banner", R.string.banner_owner, words = "popup banner dobel double"),
        Hit(Spot.Texts, "banner.apps", R.string.banner_apps, words = "popup banner dobel double"),
        Hit(Spot.Texts, "otp", R.string.otp_island, R.string.otp_island_sub, "otp pin 2fa"),
        Hit(Spot.Texts, "apps", R.string.apps_row, R.string.apps_sub, "blokir block filter"),
        Hit(Spot.Phone, "act.call", R.string.act_call, R.string.act_call_sub, "telepon phone"),
        Hit(Spot.Phone, "act.nav", R.string.act_nav, R.string.act_nav_sub, "peta map arah"),
        Hit(Spot.Phone, "act.live", R.string.act_live, R.string.act_live_sub, "gojek grab ojol"),
        Hit(Spot.Phone, "act.charge", R.string.act_charge, R.string.act_charge_sub, "cas charger"),
        Hit(Spot.Phone, "act.ringer", R.string.act_ringer, R.string.act_ringer_sub, "mute suara sound"),
        Hit(Spot.Phone, "act.audio", R.string.act_audio, R.string.act_audio_sub, "bluetooth tws earphone"),
        Hit(Spot.Phone, "act.progress", R.string.act_progress, R.string.act_progress_sub, "unggah upload"),
        Hit(Spot.Phone, "act.privacy", R.string.act_privacy, R.string.act_privacy_sub, "mikrofon microphone privasi"),
        Hit(Spot.Alarms, "pray", R.string.pray, R.string.pray_sub, "salat shalat adzan azan subuh maghrib"),
        Hit(Spot.Alarms, "pray.city", R.string.pray_city, words = "lokasi location sholat salat prayer"),
        Hit(Spot.Alarms, "pray.before", R.string.pray_before, words = "menit sholat salat prayer"),
        Hit(Spot.Alarms, "drink", R.string.drink, R.string.drink_sub, "gelas glass target interval"),
        Hit(Spot.Alarms, "eyes", R.string.eyes, R.string.eyes_sub),
        Hit(Spot.Alarms, "stretch", R.string.stretch, R.string.stretch_sub, "interval"),
        Hit(Spot.Alarms, "class", R.string.class_remind, R.string.class_remind_sub, "kuliah jadwal schedule"),
        Hit(Spot.Kept, "notes", R.string.notes, words = "memo"),
        Hit(Spot.Kept, "shelf", R.string.shelf, words = "file berkas simpan bagikan"),
        Hit(Spot.Kept, "focus", R.string.focus_break, R.string.focus_break_sub, "pomodoro timer"),
        Hit(Spot.Computer, "pc.steps", R.string.pc_steps, words = "wifi qr pin kode code pair komputer computer pc windows laptop"),
        Hit(Spot.Computer, "pc.files", R.string.pc_send_files, R.string.pc_send_files_sub, "transfer foto photo"),
        Hit(Spot.Computer, "pc.notifs", R.string.pc_notifs, R.string.pc_notifs_sub),
        Hit(Spot.Computer, "pc.otp", R.string.pc_otp, R.string.pc_otp_sub, "otp pin"),
        Hit(Spot.Links, "kulia", R.string.kulia_title, R.string.kulia_sub, "jadwal kuliah tugas"),
        Hit(Spot.Links, "todoist", R.string.todoist_title, R.string.todoist_sub, "token"),
        Hit(Spot.Links, "notion", R.string.notion_title, R.string.notion_sub, "database token"),
        Hit(Spot.Links, "ics", R.string.calendar, R.string.ics_how, "google outlook jadwal schedule"),
        Hit(Spot.Guide, "tour", R.string.tour, R.string.tour_sub),
        Hit(Spot.Guide, "practice", R.string.practice, words = "belajar learn"),
        Hit(Spot.Guide, "news", R.string.whats_new, words = "changelog versi version"),
        Hit(Spot.Guide, "check", R.string.check, R.string.check_sub, "masalah problem rusak hilang"),
        Hit(Spot.Allow, "overlay", R.string.perm_overlay, R.string.perm_overlay_sub, "overlay"),
        Hit(Spot.Allow, "listener", R.string.perm_listener, R.string.perm_listener_sub),
        Hit(Spot.Allow, "autostart", R.string.autostart, words = "mulai otomatis"),
        Hit(Spot.Allow, "battery", R.string.battery, R.string.battery_sub, "optimasi"),
        Hit(Spot.Allow, "access", R.string.perm_access, R.string.perm_access_sub),
        Hit(Spot.Allow, "notes", R.string.perm_notify, R.string.perm_notify_sub),
        Hit(Spot.Tongue, "language", R.string.language, words = "indonesia english inggris"),
        Hit(Spot.Tongue, "update", R.string.update_notify, R.string.update_notify_sub, "update upgrade"),
        Hit(Spot.Tongue, "update.check", R.string.update_check, words = "update upgrade versi version"),
        Hit(Spot.Tongue, "export", R.string.export_prefs, R.string.export_prefs_sub, "backup simpan"),
        Hit(Spot.Tongue, "import", R.string.import_prefs, R.string.import_prefs_sub, "restore pulihkan"),
        Hit(Spot.About, "reads", R.string.reads, R.string.reads_sub, "privasi privacy data"),
        Hit(Spot.About, "feedback", R.string.feedback, R.string.feedback_sub, "masukan lapor bug kritik"),
        Hit(Spot.About, "source", R.string.source, words = "github"),
        Hit(Spot.About, "coffee", R.string.coffee, R.string.coffee_sub, "donasi donate"),
        Hit(Spot.About, "maker", R.string.maker, words = "instagram linkedin github"),
    ).filter { (it.key != "autostart" || Oem.hasAutostart) && (it.key != "notes" || it.at != Spot.Allow || Build.VERSION.SDK_INT >= 33) }

    private companion object {
        const val MOST = 30
    }
}
