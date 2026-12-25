package io.github.odlaver.tepi

import android.accessibilityservice.AccessibilityService
import android.content.BroadcastReceiver
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.Build
import android.provider.Settings
import android.view.accessibility.AccessibilityEvent
import android.widget.Toast

// Window above the status bar; spots banks
class Access : AccessibilityService() {
    private var wide = false
    private var listening = false

    // App over the locked lyrics
    var over: ((String, String) -> Unit)? = null

    // Screen light revives a dropped listener
    private val light = object : BroadcastReceiver() {
        override fun onReceive(c: Context, i: Intent) = Listener.revive(this@Access)
    }

    override fun onServiceConnected() {
        instance = this
        Prefs(this).set(PAUSED, false)
        // Window changes of bank apps only
        serviceInfo = serviceInfo.apply {
            eventTypes = AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED
            packageNames = BANKS
        }
        wide = false
        if (!listening) {
            val f = IntentFilter(Intent.ACTION_SCREEN_ON)
            if (Build.VERSION.SDK_INT >= 33) registerReceiver(light, f, Context.RECEIVER_NOT_EXPORTED) else registerReceiver(light, f)
            listening = true
        }
        Listener.revive(this)
        Listener.instance?.rehost()
    }

    // All apps under locked lyrics, else banks
    fun hear(all: Boolean) {
        if (all == wide) return
        val info = serviceInfo ?: return
        info.packageNames = if (all) null else BANKS
        serviceInfo = info
        wide = all
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        val pkg = event?.packageName?.toString() ?: return
        if (pkg in BANKS) { stepAside(pkg); return }
        over?.invoke(pkg, event.className?.toString().orEmpty())
    }

    // Banks refuse to run beside accessibility
    fun stepAside(pkg: String?) {
        Prefs(this).set(PAUSED, true)
        val name = pkg?.let { try { packageManager.getApplicationLabel(packageManager.getApplicationInfo(it, 0)).toString() } catch (_: Exception) { null } }
        // No overlay permission: the island goes too
        val stays = Settings.canDrawOverlays(this)
        val text = when {
            name != null -> getString(if (stays) R.string.bank_stepped else R.string.bank_stepped_gone, name)
            else -> getString(if (stays) R.string.bank_stepped_any else R.string.bank_stepped_any_gone)
        }
        Toast.makeText(this, text, Toast.LENGTH_LONG).show()
        disableSelf()
    }

    override fun onInterrupt() = Unit

    override fun onUnbind(intent: Intent?): Boolean {
        gone()
        return super.onUnbind(intent)
    }

    override fun onDestroy() {
        gone()
        super.onDestroy()
    }

    private fun gone() {
        if (listening) { listening = false; try { unregisterReceiver(light) } catch (_: Exception) { } }
        over = null
        if (instance !== this) return
        instance = null
        Listener.instance?.rehost()
    }

    companion object {
        var instance: Access? = null
            private set

        const val PAUSED = "bank.paused"

        // Indonesian banking apps known to block accessibility
        val BANKS = arrayOf(
            "com.bca", "com.bcadigital.blu", "id.bni.wondr", "src.com.bni", "id.co.bri.brimo",
            "id.bmri.livin", "com.jago.digitalBanking", "id.co.cimbniaga.mobile.android", "com.btpn.dc",
        )

        fun paused(c: Context) = instance == null && Prefs(c).bool(PAUSED, false)

        // Tepi's own switch, if offered
        fun openSettings(c: Context) {
            val me = ComponentName(c, Access::class.java).flattenToString()
            val direct = Intent("android.settings.ACCESSIBILITY_DETAILS_SETTINGS").putExtra(Intent.EXTRA_COMPONENT_NAME, me)
            for (i in listOf(direct, Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))) {
                try { c.startActivity(i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)); return } catch (_: Exception) { }
            }
        }
    }
}
