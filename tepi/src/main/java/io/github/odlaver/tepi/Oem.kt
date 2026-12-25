package io.github.odlaver.tepi

import android.annotation.SuppressLint
import android.app.Activity
import android.app.AppOpsManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.PowerManager
import android.provider.Settings

// Brand-specific background limits
object Oem {
    private val brand = (Build.MANUFACTURER + " " + Build.BRAND).lowercase()

    enum class Family { Xiaomi, Oppo, Vivo, Huawei, Samsung, Other }

    val family: Family = when {
        listOf("xiaomi", "redmi", "poco").any { it in brand } -> Family.Xiaomi
        listOf("oppo", "realme", "oneplus").any { it in brand } -> Family.Oppo
        listOf("vivo", "iqoo").any { it in brand } -> Family.Vivo
        listOf("huawei", "honor").any { it in brand } -> Family.Huawei
        "samsung" in brand -> Family.Samsung
        else -> Family.Other
    }

    // Swipes from the top open its shade
    val takesSwipe = family == Family.Xiaomi

    // HyperOS 3 draws a pill there too
    fun island(c: Context) = family == Family.Xiaomi && try {
        Settings.System.getInt(c.contentResolver, "notification_focus_protocol", 0) >= 3
    } catch (_: Exception) { false }

    private val pages: List<ComponentName> = when {
        listOf("xiaomi", "redmi", "poco").any { it in brand } -> listOf(
            ComponentName("com.miui.securitycenter", "com.miui.permcenter.autostart.AutoStartManagementActivity"),
        )
        listOf("oppo", "realme", "oneplus").any { it in brand } -> listOf(
            ComponentName("com.coloros.safecenter", "com.coloros.safecenter.permission.startup.StartupAppListActivity"),
            ComponentName("com.coloros.safecenter", "com.coloros.safecenter.startupapp.StartupAppListActivity"),
            ComponentName("com.oplus.safecenter", "com.oplus.safecenter.permission.startup.StartupAppListActivity"),
        )
        listOf("vivo", "iqoo").any { it in brand } -> listOf(
            ComponentName("com.vivo.permissionmanager", "com.vivo.permissionmanager.activity.BgStartUpManagerActivity"),
            ComponentName("com.iqoo.secure", "com.iqoo.secure.ui.phoneoptimize.AddWhiteListActivity"),
        )
        listOf("huawei", "honor").any { it in brand } -> listOf(
            ComponentName("com.huawei.systemmanager", "com.huawei.systemmanager.startupmgr.ui.StartupNormalAppListActivity"),
            ComponentName("com.hihonor.systemmanager", "com.hihonor.systemmanager.startupmgr.ui.StartupNormalAppListActivity"),
        )
        else -> emptyList()
    }

    // Has its own autostart switch
    val hasAutostart get() = pages.isNotEmpty()

    // Xiaomi app op 10008; null elsewhere
    @SuppressLint("DiscouragedPrivateApi")
    fun autostart(c: Context): Boolean? {
        if (family != Family.Xiaomi) return null
        return try {
            val int = Int::class.javaPrimitiveType
            val ask = AppOpsManager::class.java.getMethod("checkOpNoThrow", int, int, String::class.java)
            ask.invoke(c.getSystemService(AppOpsManager::class.java), 10008, android.os.Process.myUid(), c.packageName) == AppOpsManager.MODE_ALLOWED
        } catch (_: Exception) { null }
    }

    val name: String get() = Build.MANUFACTURER.replaceFirstChar { it.uppercase() }

    fun openAutostart(a: Activity) {
        for (c in pages) {
            try { a.startActivity(Intent().setComponent(c)); return } catch (_: Exception) { }
        }
        appInfo(a)
    }

    fun appInfo(a: Activity) {
        a.startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:${a.packageName}")))
    }

    fun batteryFree(c: Context) = c.getSystemService(PowerManager::class.java).isIgnoringBatteryOptimizations(c.packageName)

    @SuppressLint("BatteryLife")
    fun askBattery(a: Activity) {
        try {
            a.startActivity(Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, Uri.parse("package:${a.packageName}")))
        } catch (_: Exception) {
            a.startActivity(Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS))
        }
    }
}
