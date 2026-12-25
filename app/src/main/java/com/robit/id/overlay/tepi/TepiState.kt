package com.robit.id.overlay.tepi

import android.app.PendingIntent
import android.graphics.Bitmap
import com.robit.id.data.ModulePrefs
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

enum class TepiCapsuleMode { COLLAPSED, COMPACT, EXPANDED }

enum class TepiActiveCard { MEDIA, NOTIFICATION, SYSTEM, SHELF, ASSISTANT, QUICK_MENU }

enum class TepiAssistantPhase { IDLE, LISTENING, THINKING, SPEAKING, REPLY }

enum class TepiHideReason {
    NONE,
    DISABLED,
    NO_PERMISSION,
    HOUR,
    LANDSCAPE,
    FULLSCREEN,
    BANK_PAUSED,
    NOT_ALWAYS_VISIBLE,
}

enum class TepiTransferStatus { QUEUED, TRANSFERRING, COMPLETED, FAILED, CANCELLED }

data class TepiShelfItem(
    val id: String,
    val title: String,
    val subtitle: String = "",
    val incoming: Boolean = true,
    val progress: Int = 0, // 0..100
    val status: TepiTransferStatus = TepiTransferStatus.QUEUED,
    val updatedAt: Long = System.currentTimeMillis(),
)

data class TepiLyricsState(
    val songKey: String = "",
    val currentLine: String = "",
    val nextLine: String = "",
    val loading: Boolean = false,
    val source: String = "",
    val synced: Boolean = false,
)

data class TepiConfig(
    val enabled: Boolean = false,
    val offsetXDp: Float = 0f,
    val offsetYDp: Float = 10f,
    val idleWidthDp: Float = 86f,
    val idleHeightDp: Float = 26f,
    val compactWidthDp: Float = 196f,
    val compactHeightDp: Float = 34f,
    val expandedWidthDp: Float = 336f,
    val cornerRadiusDp: Float = 28f,
    val opacity: Float = 0.96f,
    val material: String = "liquid", // "solid" | "liquid" | "frost"
    val theme: String = "dark", // "dark" | "light" | "system"
    val accentMode: String = "robit", // "robit" | "album" | "mono"
    val showMedia: Boolean = true,
    val showVisualizer: Boolean = true,
    val showNotifications: Boolean = true,
    val showSystemEvents: Boolean = true,
    val showIdleEyes: Boolean = true,
    val showOtp: Boolean = true,
    val lyricsOnline: Boolean = true,
    val lockLyricsEnabled: Boolean = false,
    val lockLyricsSizeSp: Float = 24f,
    val lockLyricsPos: String = "bottom",
    val shelfEnabled: Boolean = true,
    val desktopEnabled: Boolean = false,
    val quickTranslate: Boolean = true,
    val bankProtect: Boolean = true,
    val hideLandscape: Boolean = false,
    val hideFullscreen: Boolean = true,
    val alwaysVisible: Boolean = true,
) {
    companion object {
        fun from(p: ModulePrefs): TepiConfig = TepiConfig(
            enabled = p.tepiActive(),
            offsetXDp = p.tepiOffsetX,
            offsetYDp = p.tepiOffsetY,
            idleWidthDp = p.tepiIdleWidth,
            idleHeightDp = p.tepiIdleHeight,
            compactWidthDp = p.tepiCompactWidth,
            compactHeightDp = p.tepiCompactHeight,
            expandedWidthDp = p.tepiExpandedWidth,
            cornerRadiusDp = p.tepiCornerRadius,
            opacity = p.tepiOpacity,
            material = p.tepiMaterial,
            theme = p.tepiTheme,
            accentMode = p.tepiAccentMode,
            showMedia = p.tepiShowMedia,
            showVisualizer = p.tepiShowVisualizer,
            showNotifications = p.tepiShowNotifications,
            showSystemEvents = p.tepiShowSystemEvents,
            showIdleEyes = p.tepiShowIdleEyes,
            showOtp = p.tepiShowOtp,
            lyricsOnline = p.tepiLyricsOnline,
            lockLyricsEnabled = p.tepiLockLyricsEnabled,
            lockLyricsSizeSp = p.tepiLockLyricsSizeSp,
            lockLyricsPos = p.tepiLockLyricsPos,
            shelfEnabled = p.tepiShelfEnabled,
            desktopEnabled = p.tepiDesktopEnabled,
            quickTranslate = p.tepiQuickTranslate,
            bankProtect = p.tepiBankProtect,
            hideLandscape = p.tepiHideLandscape,
            hideFullscreen = p.tepiHideFullscreen,
            alwaysVisible = p.tepiAlwaysVisible,
        )
    }
}

data class TepiMediaState(
    val title: String = "",
    val artist: String = "",
    val pkg: String = "",
    val durationMs: Long = 0L,
    val positionMs: Long = 0L,
    val playing: Boolean = false,
    val art: Bitmap? = null,
    val accentColor: Int = 0xFF22D3EE.toInt(),
    val updatedAt: Long = 0L,
) {
    val active: Boolean get() = title.isNotBlank()
}

data class TepiAlertState(
    val key: String,
    val pkg: String,
    val appLabel: String,
    val title: String,
    val text: String,
    val otpCode: String? = null,
    val isCall: Boolean = false,
    val isTimer: Boolean = false,
    val progress: Int = -1,
    val contentIntent: PendingIntent? = null,
    val postedAt: Long = System.currentTimeMillis(),
)

data class TepiSystemEvent(
    val id: String,
    val label: String,
    val value: String,
    val detail: String = "",
    val accentHex: Int = 0xFF38BDF8.toInt(),
    val progress: Int = -1,
    val transient: Boolean = false,
    val updatedAt: Long = System.currentTimeMillis(),
)

data class TepiAssistantState(
    val phase: TepiAssistantPhase,
    val title: String = "ROBIT",
    val message: String = "",
    val accentHex: Int = 0xFF22D3EE.toInt(),
    val updatedAt: Long = System.currentTimeMillis(),
)

data class TepiRuntimeStatus(
    val running: Boolean = false,
    val windowKind: String = "none", // "accessibility" | "overlay" | "none"
    val accessibilityConnected: Boolean = false,
    val overlayGranted: Boolean = false,
    val bankPaused: Boolean = false,
    val bankAppName: String = "",
    val hiddenUntilMs: Long = 0L,
    val hideReason: TepiHideReason = TepiHideReason.NONE,
    val lastHideReason: TepiHideReason = TepiHideReason.NONE,
    val lastHideAtMs: Long = 0L,
    val isFullscreen: Boolean = false,
    val isLandscape: Boolean = false,
    val lockNotifCount: Int = 0,
    val lockLyricsActive: Boolean = false,
)

/**
 * Reactive StateFlow hub synchronizing ROBIT system modules, media sessions,
 * synced lyrics, Shelf transfers, notifications/OTP, and assistant triggers
 * with the Tepi-style overlay engine.
 */
object TepiStateHub {
    private val _config = MutableStateFlow(TepiConfig())
    val config: StateFlow<TepiConfig> = _config.asStateFlow()

    private val _media = MutableStateFlow(TepiMediaState())
    val media: StateFlow<TepiMediaState> = _media.asStateFlow()

    private val _lyrics = MutableStateFlow(TepiLyricsState())
    val lyrics: StateFlow<TepiLyricsState> = _lyrics.asStateFlow()

    private val _alert = MutableStateFlow<TepiAlertState?>(null)
    val alert: StateFlow<TepiAlertState?> = _alert.asStateFlow()

    private val _systemEvent = MutableStateFlow<TepiSystemEvent?>(null)
    val systemEvent: StateFlow<TepiSystemEvent?> = _systemEvent.asStateFlow()

    private val _assistant = MutableStateFlow<TepiAssistantState?>(null)
    val assistant: StateFlow<TepiAssistantState?> = _assistant.asStateFlow()

    private val _shelf = MutableStateFlow<List<TepiShelfItem>>(emptyList())
    val shelf: StateFlow<List<TepiShelfItem>> = _shelf.asStateFlow()

    private val _status = MutableStateFlow(TepiRuntimeStatus())
    val status: StateFlow<TepiRuntimeStatus> = _status.asStateFlow()

    private val _hiddenUntilMs = MutableStateFlow(0L)
    val hiddenUntilMs: StateFlow<Long> = _hiddenUntilMs.asStateFlow()

    private val _pulseToken = MutableStateFlow(0L)
    val pulseToken: StateFlow<Long> = _pulseToken.asStateFlow()

    private val _previewMode = MutableStateFlow<TepiCapsuleMode?>(null)
    val previewMode: StateFlow<TepiCapsuleMode?> = _previewMode.asStateFlow()

    private val _notificationCount = MutableStateFlow(0)
    val notificationCount: StateFlow<Int> = _notificationCount.asStateFlow()

    fun updateConfig(cfg: TepiConfig) {
        _config.value = cfg
    }

    fun updateMedia(state: TepiMediaState) {
        _media.value = state
    }

    fun updateLyrics(state: TepiLyricsState) {
        _lyrics.value = state
    }

    fun postAlert(alert: TepiAlertState) {
        _alert.value = alert
    }

    fun clearAlert(key: String? = null) {
        val current = _alert.value ?: return
        if (key == null || current.key == key) {
            _alert.value = null
        }
    }

    fun postSystemEvent(event: TepiSystemEvent) {
        _systemEvent.value = event
    }

    fun clearSystemEvent(id: String? = null) {
        val current = _systemEvent.value ?: return
        if (id == null || current.id == id) {
            _systemEvent.value = null
        }
    }

    fun setAssistant(state: TepiAssistantState?) {
        _assistant.value = state
    }

    fun updateShelf(items: List<TepiShelfItem>) {
        _shelf.value = items
    }

    fun updateStatus(status: TepiRuntimeStatus) {
        _status.value = status.copy(hiddenUntilMs = _hiddenUntilMs.value)
    }

    fun reportHideReason(reason: TepiHideReason, fullscreen: Boolean, landscape: Boolean) {
        val cur = _status.value
        val changed = reason != cur.hideReason || fullscreen != cur.isFullscreen || landscape != cur.isLandscape
        if (!changed) return
        val lastR = if (reason != TepiHideReason.NONE) reason else cur.lastHideReason
        val lastAt = if (reason != TepiHideReason.NONE) System.currentTimeMillis() else cur.lastHideAtMs
        _status.value = cur.copy(
            hideReason = reason,
            lastHideReason = lastR,
            lastHideAtMs = lastAt,
            isFullscreen = fullscreen,
            isLandscape = landscape,
        )
    }

    fun updateNotificationCount(count: Int) {
        _notificationCount.value = count.coerceAtLeast(0)
        _status.value = _status.value.copy(lockNotifCount = count.coerceAtLeast(0))
    }

    fun reportLockLyricsActive(active: Boolean) {
        if (_status.value.lockLyricsActive != active) {
            _status.value = _status.value.copy(lockLyricsActive = active)
        }
    }

    fun hideTemporarily(durationMs: Long) {
        val until = if (durationMs <= 0L) 0L else System.currentTimeMillis() + durationMs
        _hiddenUntilMs.value = until
        _status.value = _status.value.copy(hiddenUntilMs = until)
    }

    fun requestExpandPulse() {
        _pulseToken.value = System.currentTimeMillis()
    }

    fun setLivePreviewMode(mode: TepiCapsuleMode?) {
        _previewMode.value = mode
    }
}

/**
 * Public hook allowing the built-in ROBIT assistant to display live
 * listening/thinking/speaking animations and responses inside the Tepi capsule.
 */
object RobitAssistantHook {
    fun showListening(prompt: String = "Mendengarkan...") {
        TepiStateHub.setAssistant(
            TepiAssistantState(
                phase = TepiAssistantPhase.LISTENING,
                title = "ROBIT",
                message = prompt,
                accentHex = 0xFF22D3EE.toInt(),
            )
        )
    }

    fun showThinking(status: String = "Memproses...") {
        TepiStateHub.setAssistant(
            TepiAssistantState(
                phase = TepiAssistantPhase.THINKING,
                title = "ROBIT",
                message = status,
                accentHex = 0xFF818CF8.toInt(),
            )
        )
    }

    fun showSpeaking(text: String) {
        TepiStateHub.setAssistant(
            TepiAssistantState(
                phase = TepiAssistantPhase.SPEAKING,
                title = "ROBIT",
                message = text,
                accentHex = 0xFFA855F7.toInt(),
            )
        )
    }

    fun showReply(title: String = "ROBIT", message: String) {
        TepiStateHub.setAssistant(
            TepiAssistantState(
                phase = TepiAssistantPhase.REPLY,
                title = title,
                message = message,
                accentHex = 0xFF38BDF8.toInt(),
            )
        )
        TepiStateHub.requestExpandPulse()
    }

    fun dismiss() {
        TepiStateHub.setAssistant(null)
    }
}
