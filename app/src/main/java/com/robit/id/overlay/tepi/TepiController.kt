package com.robit.id.overlay.tepi

import android.content.Context
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.view.WindowManager
import com.robit.id.CrashLog
import com.robit.id.data.ModulePrefs

/**
 * Coordinates the lifecycle of TepiOverlayEngine, smoothly switching between
 * TYPE_ACCESSIBILITY_OVERLAY (above status bar & lock screen) and
 * TYPE_APPLICATION_OVERLAY (fallback when only draw-over-apps is granted).
 */
object TepiController {
    private val main = Handler(Looper.getMainLooper())
    private var engine: TepiOverlayEngine? = null
    private var lockLyrics: TepiLockLyricsOverlay? = null
    private var attachedType: Int = 0

    fun sync(ctx: Context) {
        val app = ctx.applicationContext
        if (Looper.myLooper() != Looper.getMainLooper()) {
            main.post { syncInternal(app) }
        } else {
            syncInternal(app)
        }
    }

    private fun syncInternal(app: Context) {
        try {
            val prefs = ModulePrefs(app)
            val cfg = TepiConfig.from(prefs)
            TepiStateHub.updateConfig(cfg)

            val access = TepiAccessibilityService.instance
            val overlayGranted = Settings.canDrawOverlays(app)
            val bankPaused = TepiAccessibilityService.isBankPaused(app)

            if (!cfg.enabled || (access == null && !overlayGranted)) {
                detachInternal()
                TepiLockLyricsOverlay.postQuietFallback(app, "", "", false)
                val reason = when {
                    !cfg.enabled -> TepiHideReason.DISABLED
                    bankPaused -> TepiHideReason.BANK_PAUSED
                    else -> TepiHideReason.NO_PERMISSION
                }
                TepiStateHub.updateStatus(
                    TepiRuntimeStatus(
                        running = false,
                        windowKind = "none",
                        accessibilityConnected = access != null,
                        overlayGranted = overlayGranted,
                        bankPaused = bankPaused,
                        bankAppName = TepiAccessibilityService.bankAppName,
                        hideReason = reason,
                    )
                )
                return
            }

            val targetType = if (access != null) {
                WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY
            } else {
                WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
            }
            val hostCtx: Context = access ?: app

            if (engine == null || attachedType != targetType) {
                detachInternal()
                val created = TepiOverlayEngine(hostCtx, targetType)
                if (created.attach()) {
                    engine = created
                    attachedType = targetType
                }
            } else {
                engine?.applyConfig(cfg)
            }

            // Lock Screen Lyrics: Accessibility overlay when available, quiet notification fallback otherwise
            if (cfg.lockLyricsEnabled && access != null) {
                if (lockLyrics == null) {
                    lockLyrics = TepiLockLyricsOverlay(access).also { it.attach() }
                }
                TepiLockLyricsOverlay.postQuietFallback(app, "", "", false)
            } else {
                lockLyrics?.detach()
                lockLyrics = null
                if (cfg.lockLyricsEnabled && TepiStateHub.media.value.playing) {
                    val ly = TepiStateHub.lyrics.value
                    TepiLockLyricsOverlay.postQuietFallback(app, ly.currentLine, TepiStateHub.media.value.title, true)
                } else {
                    TepiLockLyricsOverlay.postQuietFallback(app, "", "", false)
                }
            }

            val activeKind = when (attachedType) {
                WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY -> "accessibility"
                WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY -> "overlay"
                else -> "none"
            }

            TepiStateHub.updateStatus(
                TepiStateHub.status.value.copy(
                    running = engine != null,
                    windowKind = activeKind,
                    accessibilityConnected = access != null,
                    overlayGranted = overlayGranted,
                    bankPaused = bankPaused,
                    bankAppName = TepiAccessibilityService.bankAppName,
                )
            )
        } catch (e: Throwable) {
            CrashLog.append(app, "tepi.sync", e)
        }
    }

    fun detach() {
        if (Looper.myLooper() != Looper.getMainLooper()) {
            main.post { detachInternal() }
        } else {
            detachInternal()
        }
    }

    private fun detachInternal() {
        try { lockLyrics?.detach() } catch (_: Throwable) { }
        lockLyrics = null
        try { engine?.detach() } catch (_: Throwable) { }
        engine = null
        attachedType = 0
    }

    fun isRunning(): Boolean = engine != null
}
