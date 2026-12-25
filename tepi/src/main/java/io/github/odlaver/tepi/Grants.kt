package io.github.odlaver.tepi

import android.app.Activity
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings

// One thing Android has to allow
class Grant(val id: String, val icon: Icon, val title: Int, val why: String, val must: Boolean, val ok: Boolean, val gated: Boolean, val ask: () -> Unit) {
    // Word on the button
    val act get() = when (id) { "autostart" -> R.string.open; "access" -> R.string.turn_on; else -> R.string.grant }
}

// Every permission, asked in one order
object Grants {
    const val NOTES = 45

    // Answers are read once per call
    fun all(a: Activity): List<Grant> {
        val out = ArrayList<Grant>()
        val access = Listener.hasAccess(a)
        val touch = Access.instance != null
        val over = Settings.canDrawOverlays(a)
        out.add(Grant("overlay", Icon.Layers, R.string.perm_overlay, a.getString(R.string.perm_overlay_sub), true, over, gate(over, 35)) {
            open(a) { a.startActivity(Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:${a.packageName}"))) }
        })
        out.add(Grant("listener", Icon.Bell, R.string.perm_listener, a.getString(R.string.perm_listener_sub), true, access, gate(access, 33)) { open(a) { Listener.openSettings(a) } })
        val auto = Oem.autostart(a)
        if (Oem.hasAutostart) out.add(Grant("autostart", Icon.Power, R.string.autostart,
            a.getString(if (auto == false) R.string.autostart_off else R.string.autostart_sub, Oem.name), auto != null, auto == true, false) { open(a) { Oem.openAutostart(a) } })
        out.add(Grant("battery", Icon.Battery, R.string.battery, a.getString(R.string.battery_sub), true, Oem.batteryFree(a), false) { open(a) { Oem.askBattery(a) } })
        out.add(Grant("access", Icon.Hand, R.string.perm_access, a.getString(when {
            touch -> R.string.perm_access_on
            Access.paused(a) -> R.string.perm_access_paused
            else -> R.string.perm_access_sub
        }), false, touch, gate(touch, 33)) { Access.openSettings(a) })
        if (Build.VERSION.SDK_INT >= 33) out.add(Grant("notes", Icon.Chat, R.string.perm_notify, a.getString(R.string.perm_notify_sub), false, UpdateCheck.canNotify(a), false) { askNotes(a) })
        return out
    }

    // Locked for sideloaded apps from this version
    private fun gate(ok: Boolean, since: Int) = !ok && Build.VERSION.SDK_INT >= since

    // Refused twice: only the settings page works
    fun askNotes(a: Activity) {
        val name = android.Manifest.permission.POST_NOTIFICATIONS
        val prefs = Prefs(a)
        if (Build.VERSION.SDK_INT >= 33 && (!prefs.bool(ASKED, false) || a.shouldShowRequestPermissionRationale(name))) {
            prefs.set(ASKED, true)
            a.requestPermissions(arrayOf(name), NOTES)
        } else open(a) { a.startActivity(Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE, a.packageName)) }
    }

    // Some phones lack the exact screen
    fun open(a: Activity, go: () -> Unit) {
        try { go() } catch (_: Exception) { try { Oem.appInfo(a) } catch (_: Exception) { } }
    }

    private const val ASKED = "hint.notes"
}
