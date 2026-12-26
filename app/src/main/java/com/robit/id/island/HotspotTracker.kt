package com.robit.id.island

import android.app.Notification
import android.os.SystemClock
import android.service.notification.StatusBarNotification

/**
 * Tracks hotspot/tethering client counts parsed from system notifications
 * (Tethering / SystemUI / MIUI / HyperOS Settings) so ConnectivityMonitor can show
 * accurate counts without root or fragile polling.
 */
object HotspotTracker {
    private val SYSTEM_PKGS = setOf(
        "android",
        "com.android.systemui",
        "com.android.settings",
        "com.android.networkstack.tethering",
        "com.google.android.networkstack.tethering",
        "com.miui.securitycenter",
    )

    private val ZERO_PATTERNS = listOf(
        Regex("\\btidak\\s+ada\\s+perangkat\\b", RegexOption.IGNORE_CASE),
        Regex("\\bno\\s+devices?\\b", RegexOption.IGNORE_CASE),
        Regex("\\b0\\s*(?:perangkat|devices?|clients?|pengguna|users?|org|orang)\\b", RegexOption.IGNORE_CASE),
    )

    private val COUNT_PATTERNS = listOf(
        Regex("(\\d+)\\s*(?:perangkat|devices?|clients?|pengguna|users?|org|orang)\\s*(?:terhubung|tersambung|terkoneksi|connected|aktif)?", RegexOption.IGNORE_CASE),
        Regex("(?:terhubung|tersambung|connected)[:\\s]+(\\d+)", RegexOption.IGNORE_CASE),
        Regex("(\\d+)\\s*(?:terhubung|tersambung|connected)", RegexOption.IGNORE_CASE),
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
        val isSystem = pkg in SYSTEM_PKGS ||
            pkg.contains("tether") ||
            pkg.contains("settings") ||
            pkg.contains("xiaomi") ||
            pkg.contains("miui")
        if (!isSystem) return false
        val n = sbn.notification ?: return false
        val extras = n.extras ?: return false

        val title = extras.getCharSequence(Notification.EXTRA_TITLE)?.toString().orEmpty()
        val text = extras.getCharSequence(Notification.EXTRA_TEXT)?.toString().orEmpty()
        val sub = extras.getCharSequence(Notification.EXTRA_SUB_TEXT)?.toString().orEmpty()
        val bigText = extras.getCharSequence(Notification.EXTRA_BIG_TEXT)?.toString().orEmpty()
        val lines = extras.getCharSequenceArray(Notification.EXTRA_TEXT_LINES)
            ?.joinToString(" ") { it?.toString().orEmpty() }
            .orEmpty()

        val combined = listOf(title, text, sub, bigText, lines)
            .filter { it.isNotBlank() }
            .joinToString(" ")
        val lower = combined.lowercase()
        if (HOTSPOT_KEYWORDS.none { lower.contains(it) }) return false

        val parsed = parseCount(combined)
        val changed = lastKey != sbn.key || notifCount != parsed
        lastKey = sbn.key
        notifCount = parsed
        notifUpdatedAt = SystemClock.elapsedRealtime()
        return changed || parsed != null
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

    /**
     * Returns count parsed from system notification while the hotspot notification
     * remains active (`lastKey != null`). Does not expire after 2 minutes.
     */
    fun freshNotificationCount(): Int? {
        if (lastKey == null) return null
        return notifCount
    }

    fun clear() {
        lastKey = null
        notifCount = null
        notifUpdatedAt = 0L
    }
}
