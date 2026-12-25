package io.github.odlaver.tepi

import android.content.ClipData
import android.content.ClipboardManager
import android.content.ComponentName
import android.content.Intent
import android.media.session.MediaSessionManager
import android.media.session.PlaybackState
import android.os.Build
import android.provider.Settings
import android.text.format.DateUtils
import android.util.DisplayMetrics
import android.widget.LinearLayout

// Why the island shows or hides
class Check : Page() {
    private val told = ArrayList<String>()
    private var again = false

    override fun onResume() {
        super.onResume()
        if (again) rebuild()
        again = true
    }

    private fun over() = Settings.canDrawOverlays(this)
    private fun a11y() = Access.instance != null

    override fun build() {
        told.clear()
        told.add("Tepi ${BuildConfig.VERSION_NAME} ${BuildConfig.FLAVOR}, ${Build.MANUFACTURER} ${Build.MODEL}, Android ${Build.VERSION.RELEASE} (${Build.VERSION.SDK_INT})")
        header(getString(R.string.check))
        now()
        if (prefs.enabled) elsewhere()
        label(getString(R.string.check_group_window))
        window()
        label(getString(R.string.check_group_device))
        device()
        addButton(button(getString(R.string.check_copy), false, Icon.Copy) { copy() }, 24f)
    }

    // One fact per row, plus its fix
    private fun fact(g: LinearLayout, title: Int, value: String, fix: Int = 0, first: Boolean = false, act: () -> Unit = {}) {
        told.add("${getString(title)}: ${value.replace('\n', ' ')}")
        row(g, getString(title), value, if (fix != 0) button(getString(fix), first) { act() } else if (first) lamp(true) else null, key = "$title")
    }

    private fun now() {
        val g = group()
        val l = Listener.instance
        val isl = l?.island
        fun say(value: String, fix: Int = 0, act: () -> Unit = {}) = fact(g, R.string.check_island, value, fix, true, act)
        when {
            !prefs.enabled -> say(getString(R.string.status_off), R.string.turn_on) {
                prefs.enabled = true
                if (l != null) l.applyEnabled() else Listener.revive(this)
                soon(500)
            }
            !Listener.hasAccess(this) -> say(getString(R.string.check_no_access), R.string.grant) { grant("listener") }
            l == null || !Listener.connected -> say(getString(R.string.check_cut), R.string.check_connect) { Listener.revive(this); soon(1500) }
            !over() && !a11y() -> say(getString(R.string.check_no_window), R.string.grant) { grant("overlay") }
            isl == null -> say(getString(R.string.check_refused, Listener.refused ?: "?"), R.string.check_retry) { l.rehost(); soon(500) }
            else -> {
                val past = if (isl.lastHideAt > 0) "\n" + getString(R.string.check_last, at(isl.lastHideAt), name(isl.lastHide)) else ""
                when (isl.reason) {
                    Hide.Hour -> say(getString(R.string.check_hour, ((prefs.hourLeft() + 59_999) / 60_000).toInt()), R.string.unhide) { isl.hideHour(false); soon(500) }
                    Hide.LockNeedsAccess -> say(getString(R.string.check_hidden, name(isl.reason)), R.string.turn_on) { grant("access") }
                    Hide.IdleOff -> say(getString(R.string.check_idle) + past, R.string.change) { Spot.Look.open(this, "look.idle") }
                    Hide.None -> say(getString(R.string.check_shown) + past)
                    else -> say(getString(R.string.check_hidden, name(isl.reason)), R.string.change) { change(isl.reason) }
                }
            }
        }
    }

    // Straight to the switch that decides
    private fun change(h: Hide) = Spot.Place.open(this, when (h) { Hide.Landscape -> "hide.landscape"; Hide.Fullscreen -> "hide.fullscreen"; else -> "lockscreen" })

    private fun name(h: Hide) = getString(when (h) {
        Hide.Hour -> R.string.check_by_hour
        Hide.Landscape -> R.string.check_by_landscape
        Hide.Fullscreen -> R.string.check_by_full
        Hide.LockOff -> R.string.check_by_lock
        Hide.LockNeedsAccess -> R.string.check_by_access
        else -> R.string.check_by_idle
    })

    // Same rules for states not on screen
    private fun elsewhere() {
        label(getString(R.string.check_group_else))
        val g = group()
        val lens = Listener.instance?.island?.scr?.lens ?: false
        val ask = { locked: Boolean, full: Boolean, wide: Boolean ->
            Show.quiet(Look(wide, full, locked, a11y(), false, prefs.hideLandscape, prefs.hideFullscreen, prefs.bool("lockscreen", true), prefs.idleShape, lens))
        }
        val shown = getString(R.string.check_shown)
        val chosen = getString(R.string.check_chosen)
        when (ask(true, false, false)) {
            Hide.LockNeedsAccess -> fact(g, R.string.check_on_lock, getString(R.string.check_hidden, name(Hide.LockNeedsAccess)), R.string.turn_on) { grant("access") }
            Hide.None -> fact(g, R.string.check_on_lock, shown)
            else -> fact(g, R.string.check_on_lock, chosen, R.string.change) { change(Hide.LockOff) }
        }
        val sees = Listener.instance?.island?.seesBars ?: over()
        when {
            prefs.hideFullscreen && !sees -> fact(g, R.string.check_on_full, getString(R.string.check_blind), R.string.grant) { grant("overlay") }
            ask(false, true, false) == Hide.None -> fact(g, R.string.check_on_full, shown)
            else -> fact(g, R.string.check_on_full, chosen, R.string.change) { change(Hide.Fullscreen) }
        }
        if (ask(false, false, true) == Hide.None) fact(g, R.string.check_on_wide, shown)
        else fact(g, R.string.check_on_wide, chosen, R.string.change) { change(Hide.Landscape) }
    }

    private fun window() {
        val g = group()
        if (a11y()) fact(g, R.string.check_window, getString(R.string.check_above))
        else fact(g, R.string.check_window, getString(R.string.check_below), R.string.turn_on) { grant("access") }
        if (over()) fact(g, R.string.perm_overlay, getString(R.string.check_yes))
        else fact(g, R.string.perm_overlay, getString(R.string.check_no), R.string.grant) { grant("overlay") }
        val since = prefs.sp.getLong(Listener.SINCE, 0L)
        val until = prefs.sp.getLong(Listener.UNTIL, 0L)
        when {
            !Listener.hasAccess(this) -> fact(g, R.string.perm_listener, getString(R.string.check_no), R.string.grant) { grant("listener") }
            Listener.connected -> fact(g, R.string.perm_listener, getString(R.string.check_since, at(since)))
            else -> fact(g, R.string.perm_listener, if (until > 0) getString(R.string.check_until, at(until)) else getString(R.string.status_waiting), R.string.check_connect) { Listener.revive(this); soon(1500) }
        }
        if (Oem.batteryFree(this)) fact(g, R.string.battery, getString(R.string.check_battery_free))
        else fact(g, R.string.battery, getString(R.string.check_battery_held), R.string.change) { grant("battery") }
        if (Oem.hasAutostart) when (Oem.autostart(this)) {
            true -> fact(g, R.string.autostart, getString(R.string.on))
            false -> fact(g, R.string.autostart, getString(R.string.autostart_off, Oem.name), R.string.open) { grant("autostart") }
            null -> fact(g, R.string.autostart, getString(R.string.autostart_sub, Oem.name), R.string.open) { grant("autostart") }
        }
        restricted(g, Grants.all(this))
    }

    private fun device() {
        val g = group()
        val s = Listener.instance?.island?.scr
        val m = DisplayMetrics()
        @Suppress("DEPRECATION")
        val turn = windowManager.defaultDisplay.run { getRealMetrics(m); rotation * 90 }
        fact(g, R.string.check_screen, getString(R.string.check_screen_value, m.widthPixels, m.heightPixels, resources.configuration.smallestScreenWidthDp, turn,
            getString(if (s?.lens ?: hasCutout()) R.string.check_lens else R.string.check_no_lens)))
        val read = prefs.sp.getLong(Listener.OTP_READ, 0L)
        val masked = prefs.sp.getLong(Listener.OTP_MASKED, 0L)
        fact(g, R.string.check_otp, when {
            masked > read -> getString(R.string.check_otp_masked)
            read > 0 -> getString(R.string.check_otp_read, at(read))
            else -> getString(R.string.check_otp_none)
        })
        val v = Listener.instance?.verse
        val song = v?.song
        when {
            !prefs.lyrics || !prefs.music -> fact(g, R.string.lyrics, getString(R.string.off), R.string.change) { Spot.Songs.open(this, if (prefs.music) "lyrics" else "music") }
            Power.low(prefs) -> fact(g, R.string.lyrics, getString(R.string.lock_low), R.string.change) { Spot.Place.open(this, "power") }
            v?.playing != true -> fact(g, R.string.lyrics, getString(R.string.check_silent))
            muted() -> fact(g, R.string.lyrics, getString(R.string.check_muted), R.string.change) { startActivity(Intent(this, Apps::class.java)) }
            // Only saved lyrics are left to try
            !prefs.lyricsOnline && song?.kind == LyricKind.None -> fact(g, R.string.lyrics, getString(R.string.check_unsaved), R.string.change) { Spot.Songs.open(this, "lyrics.online") }
            else -> fact(g, R.string.lyrics, getString(when {
                song == null -> R.string.check_searching
                song.failed -> R.string.check_offline
                v.synced -> R.string.check_synced
                song.kind == LyricKind.Plain -> R.string.check_plain
                song.kind == LyricKind.Instrumental -> R.string.check_instrumental
                else -> R.string.check_none
            }))
        }
    }

    // Player itself turned off in Apps
    private fun muted(): Boolean = try {
        getSystemService(MediaSessionManager::class.java).getActiveSessions(ComponentName(this, Listener::class.java))
            .firstOrNull { it.playbackState?.state == PlaybackState.STATE_PLAYING }?.let { !AppFilter.allowed(prefs, it.packageName) } == true
    } catch (_: SecurityException) { false }

    // Today shows the time alone
    private fun at(ms: Long): String = if (DateUtils.isToday(ms)) Words.time(ms, this)
        else DateUtils.formatDateTime(this, ms, DateUtils.FORMAT_SHOW_TIME or DateUtils.FORMAT_SHOW_DATE or DateUtils.FORMAT_ABBREV_MONTH)

    // No song, message, or account in here
    private fun copy() {
        getSystemService(ClipboardManager::class.java).setPrimaryClip(ClipData.newPlainText(getString(R.string.check), told.joinToString("\n")))
        // Android 13 shows its own
        if (Build.VERSION.SDK_INT < 33) toast(getString(R.string.copied))
    }
}
