package io.github.odlaver.tepi

import android.app.KeyguardManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.Build
import android.os.Handler
import android.os.Looper

// Screen lit while the phone is locked
class Latch(context: Context, private val changed: () -> Unit) {
    private val app = context.applicationContext
    private val keyguard = app.getSystemService(KeyguardManager::class.java)
    private val main = Handler(Looper.getMainLooper())
    private val again = Runnable { locked = keyguard.isKeyguardLocked; changed() }
    private var on = false

    var lit = Power.screenOn
        private set
    var locked = keyguard.isKeyguardLocked
        private set

    private val hear = object : BroadcastReceiver() {
        override fun onReceive(c: Context, i: Intent) {
            main.removeCallbacks(again)
            lit = i.action != Intent.ACTION_SCREEN_OFF
            locked = i.action != Intent.ACTION_USER_PRESENT && keyguard.isKeyguardLocked
            // A delayed lock arrives after the light
            if (i.action == Intent.ACTION_SCREEN_ON) main.postDelayed(again, 300)
            changed()
        }
    }

    fun start() {
        if (on) return
        on = true
        val f = IntentFilter().apply { addAction(Intent.ACTION_SCREEN_ON); addAction(Intent.ACTION_SCREEN_OFF); addAction(Intent.ACTION_USER_PRESENT) }
        if (Build.VERSION.SDK_INT >= 33) app.registerReceiver(hear, f, Context.RECEIVER_NOT_EXPORTED) else app.registerReceiver(hear, f)
    }

    fun stop() {
        if (!on) return
        on = false
        main.removeCallbacks(again)
        try { app.unregisterReceiver(hear) } catch (_: Exception) { }
    }
}
