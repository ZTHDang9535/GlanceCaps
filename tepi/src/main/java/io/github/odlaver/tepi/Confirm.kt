package io.github.odlaver.tepi

import android.app.Activity
import android.hardware.biometrics.BiometricManager
import android.hardware.biometrics.BiometricPrompt
import android.os.Build
import android.os.Bundle
import android.os.CancellationSignal

// Fingerprint or lock before an Allow
class Confirm : Activity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val id = intent.getIntExtra(ID, -1)
        val what = intent.getStringExtra(WHAT).orEmpty()
        val seen = intent.getBooleanExtra(SEEN, false)
        val pc = Listener.instance?.pc
        if (id < 0 || pc == null) { finish(); return }
        if (Build.VERSION.SDK_INT < 29) { if (savedInstanceState == null) lockScreen(what); return }
        val b = BiometricPrompt.Builder(this)
            .setTitle(getString(R.string.allow_title))
            .setSubtitle(brief(what))
        if (Build.VERSION.SDK_INT >= 30) b.setAllowedAuthenticators(BiometricManager.Authenticators.BIOMETRIC_STRONG or BiometricManager.Authenticators.DEVICE_CREDENTIAL)
        else @Suppress("DEPRECATION") b.setDeviceCredentialAllowed(true)
        b.build().authenticate(CancellationSignal(), mainExecutor, object : BiometricPrompt.AuthenticationCallback() {
            override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult?) {
                pc.decide(id, "allow", seen)
                finish()
            }
            override fun onAuthenticationError(code: Int, msg: CharSequence?) = finish()
        })
    }

    // Android 8 and 9: system lock screen
    @Suppress("DEPRECATION")
    private fun lockScreen(what: String) {
        val km = getSystemService(android.app.KeyguardManager::class.java)
        val i = km.createConfirmDeviceCredentialIntent(getString(R.string.allow_title), brief(what))
        if (i == null) { finish(); return }
        startActivityForResult(i, 1)
    }

    @Deprecated("Activity result")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: android.content.Intent?) {
        @Suppress("DEPRECATION")
        super.onActivityResult(requestCode, resultCode, data)
        val id = intent.getIntExtra(ID, -1)
        if (requestCode == 1 && resultCode == RESULT_OK && id >= 0) Listener.instance?.pc?.decide(id, "allow", intent.getBooleanExtra(SEEN, false))
        finish()
    }

    // System dialog fits two lines
    private fun brief(s: String) = if (s.length > 120) s.take(119) + "…" else s

    companion object {
        const val ID = "id"
        const val WHAT = "what"
        const val SEEN = "seen"
    }
}
