package com.robit.id.island

import android.app.Notification
import android.os.SystemClock
import android.service.notification.StatusBarNotification

/**
 * Tracks hotspot/tethering client counts parsed from system notifications
 * (Tethering / MIUI / HyperOS Settings) so ConnectivityMonitor can show
 * accurate counts without root or fragile polling.
 */
object HotspotTracker {
    private val SYSTEM_PKGS = setOf(
        "android",
        "com.android.settings",
        "com.android.networkstack.tethering",
        "com.google.android.networkstack.tethering",
        "com.miui.securitycenter",
    )

    private val ZERO_PATTERNS = listOf(
        Regex("\\btidak\\s+ada\\s+perangkat\\b", RegexOption.IGNORE_CASE),
        Regex("\\bno\\s+devices?\\b", RegexOption.IGNORE_CASE),
        Regex("\\b0\\s+(?:perangkat|devices?|clients?|user|orang)\\b", RegexOption.IGNORE_CASE),
    )

    private val COUNT_PATTERNS = listOf(
        Regex("(\\d+)\\s*(?:perangkat|devices?|clients?|pengguna|users?)\\s*(?:terhubung|connected|aktif)?", RegexOption.IGNORE_CASE),
        Regex("(?:terhubung|connected)[:\\s]+(\\d+)", RegexOption.IGNORE_CASE),
    )

    private val HOTSPOT_KEYWORDS = listOf(
        "hotspot", "tether", "penambatan", "portable hotspot", "hotspot portabel", "hotspot pribadi"
    )

    @Volatile
    private var notifCount: Int? = null

    @Volatile
    private var notifUpdatedAt: Long = 0L

    @Volatile
    private var lastKey: String? = null

    @Volatile
    var lastStableHotspot: Boolean? = null
        private set

    fun onNotificationPosted(sbn: StatusBarNotification): Boolean {
        val pkg = sbn.packageName.lowercase()
        val isSystem = pkg in SYSTEM_PKGS || pkg.contains("tether") || pkg.contains("settings")
        if (!isSystem) return false
        val n = sbn.notification ?: return false
        val extras = n.extras ?: return false
        val title = extras.getCharSequence(Notification.EXTRA_TITLE)?.toString().orEmpty()
        val text = extras.getCharSequence(Notification.EXTRA_TEXT)?.toString().orEmpty()
        val sub = extras.getCharSequence(Notification.EXTRA_SUB_TEXT)?.toString().orEmpty()
        val combined = "$title $text $sub"
        val lower = combined.lowercase()
        if (HOTSPOT_KEYWORDS.none { lower.contains(it) }) return false

        val parsed = parseCount(combined)
        lastKey = sbn.key
        notifCount = parsed
        notifUpdatedAt = SystemClock.elapsedRealtime()
        return true
    }

    fun onNotificationRemoved(sbn: StatusBarNotification): Boolean {
        if (sbn.key == lastKey) {
            lastKey = null
            notifCount = null
            notifUpdatedAt = 0L
            return true
        }
        return false
    }

    fun parseCount(text: String): Int? {
        for (p in ZERO_PATTERNS) {
            if (p.containsMatchIn(text)) return 0
        }
        for (p in COUNT_PATTERNS) {
            val m = p.find(text) ?: continue
            val n = m.groupValues.getOrNull(1)?.toIntOrNull()
            if (n != null && n in 0..64) return n
        }
        return null
    }

    /** Returns count parsed from system notification if fresh (within 2 minutes), otherwise null. */
    fun freshNotificationCount(maxAgeMs: Long = 120_000L): Int? {
        val at = notifUpdatedAt
        if (at <= 0L) return null
        if (SystemClock.elapsedRealtime() - at > maxAgeMs) return null
        return notifCount
    }

    fun clear() {
        lastKey = null
        notifCount = null
        notifUpdatedAt = 0L
    }
}
