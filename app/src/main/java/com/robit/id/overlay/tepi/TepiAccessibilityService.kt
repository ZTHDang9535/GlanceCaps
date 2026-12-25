/*
 * Adapted from Tepi untuk Android (https://github.com/odlaver/tepi-android)
 * Copyright (c) 2026 R. Revaldo Vabiansyah (odlaver)
 * Licensed under the MIT License.
 */
package com.robit.id.overlay.tepi

import android.accessibilityservice.AccessibilityService
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.provider.Settings
import android.view.accessibility.AccessibilityEvent
import android.widget.Toast
import com.robit.id.data.ModulePrefs

/**
 * AccessibilityService hosting the elevated TYPE_ACCESSIBILITY_OVERLAY window
 * (renders above the status bar and lock screen around the punch-hole camera)
 * and automatically stepping aside when Indonesian banking apps open.
 */
class TepiAccessibilityService : AccessibilityService() {

    override fun onServiceConnected() {
        instance = this
        val prefs = ModulePrefs(this)
        prefs.tepiBankPaused = false
        bankAppName = ""
        try {
            serviceInfo = serviceInfo?.apply {
                eventTypes = AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED
                packageNames = BANK_PACKAGES
            }
        } catch (_: Throwable) { }
        TepiController.sync(this)
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        val pkg = event?.packageName?.toString() ?: return
        if (!ModulePrefs(this).tepiBankProtect) return
        if (pkg in BANK_PACKAGES) {
            stepAside(pkg)
        }
    }

    fun stepAside(pkg: String?) {
        ModulePrefs(this).tepiBankPaused = true
        val label = pkg?.let {
            try {
                packageManager.getApplicationLabel(packageManager.getApplicationInfo(it, 0)).toString()
            } catch (_: Throwable) { null }
        }.orEmpty()
        bankAppName = label
        val stays = Settings.canDrawOverlays(this)
        val msg = when {
            label.isNotBlank() && stays ->
                "ROBIT Aksesibilitas dijeda sementara untuk $label. Overlay tetap berjalan di bawah status bar."
            label.isNotBlank() ->
                "ROBIT Aksesibilitas dijeda sementara untuk $label. Aktifkan lagi setelah selesai."
            stays ->
                "Mode bank aktif: Aksesibilitas ROBIT dijeda sementara."
            else ->
                "Mode bank aktif: Aksesibilitas ROBIT dimatikan sementara."
        }
        Toast.makeText(this, msg, Toast.LENGTH_LONG).show()
        disableSelf()
    }

    override fun onInterrupt() = Unit

    override fun onUnbind(intent: Intent?): Boolean {
        detach()
        return super.onUnbind(intent)
    }

    override fun onDestroy() {
        detach()
        super.onDestroy()
    }

    private fun detach() {
        if (instance === this) {
            instance = null
            TepiController.sync(this)
        }
    }

    companion object {
        @Volatile
        var instance: TepiAccessibilityService? = null
            private set

        @Volatile
        var bankAppName: String = ""
            private set

        val BANK_PACKAGES = arrayOf(
            "com.bca",
            "com.bcadigital.blu",
            "id.bni.wondr",
            "src.com.bni",
            "id.co.bri.brimo",
            "id.bmri.livin",
            "com.jago.digitalBanking",
            "id.co.cimbniaga.mobile.android",
            "com.btpn.dc",
        )

        fun isConnected(): Boolean = instance != null

        fun isBankPaused(ctx: Context): Boolean =
            instance == null && ModulePrefs(ctx).tepiBankPaused

        fun openSettings(ctx: Context) {
            val component = ComponentName(ctx, TepiAccessibilityService::class.java).flattenToString()
            val direct = Intent("android.settings.ACCESSIBILITY_DETAILS_SETTINGS")
                .putExtra(Intent.EXTRA_COMPONENT_NAME, component)
            val fallback = Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)
            for (intent in listOf(direct, fallback)) {
                try {
                    ctx.startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                    return
                } catch (_: Throwable) { }
            }
        }

        fun openOverlaySettings(ctx: Context) {
            try {
                val intent = Intent(
                    Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                    android.net.Uri.parse("package:${ctx.packageName}")
                ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                ctx.startActivity(intent)
            } catch (_: Throwable) {
                try {
                    ctx.startActivity(
                        Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                    )
                } catch (_: Throwable) { }
            }
        }

        fun openAppDetails(ctx: Context) {
            try {
                val intent = Intent(
                    Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                    android.net.Uri.parse("package:${ctx.packageName}")
                ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                ctx.startActivity(intent)
            } catch (_: Throwable) { }
        }
    }
}
