package io.github.odlaver.tepi

import android.app.Activity
import android.app.KeyguardManager
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.view.WindowManager

// Invisible hop from tile and shortcuts
class Open : Activity() {
    private var asked = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val what = intent?.getStringExtra(EXTRA) ?: intent?.data?.host ?: HOME
        if (what == UNLOCK) {
            @Suppress("DEPRECATION")
            if (Build.VERSION.SDK_INT >= 27) setShowWhenLocked(true) else window.addFlags(WindowManager.LayoutParams.FLAG_SHOW_WHEN_LOCKED)
            return
        }
        val l = Listener.instance
        if (l == null || !l.command(what)) startActivity(Intent(this, MainActivity::class.java))
        leave()
    }

    // Android won't unlock for unseen activities
    override fun onResume() {
        super.onResume()
        if (isFinishing || asked) return
        asked = true
        val k = getSystemService(KeyguardManager::class.java)
        if (!k.isKeyguardLocked) { done(true); return }
        k.requestDismissKeyguard(this, object : KeyguardManager.KeyguardDismissCallback() {
            override fun onDismissSucceeded() = done(true)
            override fun onDismissCancelled() = done(false)
            override fun onDismissError() = done(false)
        })
    }

    private fun done(open: Boolean) {
        val run = next
        next = null
        if (open) run?.invoke()
        leave()
    }

    private fun leave() {
        finish()
        @Suppress("DEPRECATION")
        overridePendingTransition(0, 0)
    }

    companion object {
        const val EXTRA = "what"
        const val HOME = "home"
        const val UNLOCK = "unlock"

        // In-process, so other apps can't set it
        private var next: (() -> Unit)? = null

        // Unlock first, then act
        fun unlocked(c: Context, then: () -> Unit) {
            next = then
            try {
                c.startActivity(Intent(c, Open::class.java).putExtra(EXTRA, UNLOCK).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_NO_ANIMATION))
            } catch (_: Exception) { next = null }
        }
    }
}
