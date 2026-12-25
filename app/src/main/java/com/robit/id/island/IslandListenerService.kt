package com.robit.id.island

import android.app.Notification
import android.media.session.PlaybackState
import android.media.session.MediaSessionManager
import android.media.session.MediaController
import android.content.ComponentName
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import com.robit.id.CrashLog
import com.robit.id.call.CallParser
import com.robit.id.call.CallTracker
import com.robit.id.data.ModulePrefs
import com.robit.id.overlay.tepi.TepiAlertState
import com.robit.id.overlay.tepi.TepiController
import com.robit.id.overlay.tepi.TepiMediaMonitor
import com.robit.id.overlay.tepi.TepiStateHub

class IslandListenerService : NotificationListenerService() {
    private var sessionListener: MediaSessionManager.OnActiveSessionsChangedListener? = null
    private val callbacks = HashMap<MediaController, MediaController.Callback>()

    private fun watchMedia() {
        try {
            val msm = getSystemService(MediaSessionManager::class.java) ?: return
            val component = ComponentName(this, IslandListenerService::class.java)
            val listener = MediaSessionManager.OnActiveSessionsChangedListener { list -> bindControllers(list.orEmpty()) }
            sessionListener = listener
            msm.addOnActiveSessionsChangedListener(listener, component)
            bindControllers(msm.getActiveSessions(component))
            TepiMediaMonitor.start(this, component)
        } catch (e: Throwable) {
            CrashLog.append(this, "listener.media", e)
        }
    }

    private fun unwatchMedia() {
        TepiMediaMonitor.stop()
        try {
            sessionListener?.let { getSystemService(MediaSessionManager::class.java)?.removeOnActiveSessionsChangedListener(it) }
        } catch (e: Throwable) {
        }
        sessionListener = null
        callbacks.forEach { (c, cb) ->
            try {
                c.unregisterCallback(cb)
            } catch (e: Throwable) {
            }
        }
        callbacks.clear()
    }

    private fun bindControllers(list: List<MediaController>) {
        callbacks.forEach { (c, cb) ->
            try {
                c.unregisterCallback(cb)
            } catch (e: Throwable) {
            }
        }
        callbacks.clear()
        for (c in list) {
            val cb = object : MediaController.Callback() {
                override fun onPlaybackStateChanged(state: PlaybackState?) {
                    updateMedia(list)
                }
            }
            c.registerCallback(cb)
            callbacks[c] = cb
        }
        updateMedia(list)
    }

    private fun updateMedia(list: List<MediaController>) {
        val playing = list.any { it.playbackState?.state == PlaybackState.STATE_PLAYING }
        if (IslandWatcher.setMedia(playing)) PinnedController.refreshSoon(this, if (playing) 0L else 500L)
    }

    override fun onListenerConnected() {
        try {
            val list = activeNotifications
            IslandWatcher.scan(list, packageName)
            TepiStateHub.updateNotificationCount(list?.count { it.packageName != packageName && !it.isOngoing } ?: 0)
            watchMedia()
            list?.forEach { handleCall(it) }
            PinnedController.refresh(this)
            TepiController.sync(this)
        } catch (e: Throwable) {
            CrashLog.append(this, "listener.connect", e)
        }
    }

    override fun onNotificationPosted(sbn: StatusBarNotification) {
        val changed = IslandWatcher.posted(sbn, packageName)
        handleCall(sbn)
        forwardToTepi(sbn)
        try {
            TepiStateHub.updateNotificationCount(activeNotifications?.count { it.packageName != packageName && !it.isOngoing } ?: 0)
        } catch (_: Throwable) { }
        if (changed) PinnedController.refreshSoon(this, 0L)
    }

    override fun onNotificationRemoved(sbn: StatusBarNotification) {
        val changed = IslandWatcher.removed(sbn)
        CallTracker.end(this, sbn.key)
        TepiStateHub.clearAlert(sbn.key)
        try {
            TepiStateHub.updateNotificationCount(activeNotifications?.count { it.packageName != packageName && !it.isOngoing } ?: 0)
        } catch (_: Throwable) { }
        if (changed) PinnedController.refreshSoon(this, 500L)
    }

    override fun onListenerDisconnected() {
        unwatchMedia()
        IslandWatcher.clear()
        CallTracker.end(this)
        TepiStateHub.clearAlert()
        TepiStateHub.updateNotificationCount(0)
        PinnedController.refreshSoon(this, 0L)
    }

    private fun forwardToTepi(sbn: StatusBarNotification) {
        try {
            if (sbn.packageName == packageName) return
            val p = ModulePrefs(this)
            if (!p.tepiActive() || !p.tepiShowNotifications) return
            val n = sbn.notification ?: return
            if ((n.flags and Notification.FLAG_GROUP_SUMMARY) != 0) return
            val cat = n.category
            val isCall = cat == Notification.CATEGORY_CALL
            val isTimer = cat == Notification.CATEGORY_ALARM || cat == Notification.CATEGORY_STOPWATCH
            val isMsg = cat == Notification.CATEGORY_MESSAGE || cat == Notification.CATEGORY_EMAIL || cat == Notification.CATEGORY_SOCIAL
            if (sbn.isOngoing && !isCall && !isTimer) return
            if (!isCall && !isTimer && !isMsg) {
                @Suppress("DEPRECATION")
                if (n.priority < Notification.PRIORITY_DEFAULT) return
            }

            val extras = n.extras ?: return
            val title = extras.getCharSequence(Notification.EXTRA_TITLE)?.toString()?.trim().orEmpty()
            val text = extras.getCharSequence(Notification.EXTRA_TEXT)?.toString()?.trim().orEmpty()
            if (title.isBlank() && text.isBlank()) return
            val appLabel = try {
                packageManager.getApplicationLabel(packageManager.getApplicationInfo(sbn.packageName, 0)).toString()
            } catch (_: Throwable) {
                sbn.packageName
            }
            val otp = if (p.tepiShowOtp) com.robit.id.overlay.tepi.TepiOtpDetector.find("$title $text") else null
            TepiStateHub.postAlert(
                TepiAlertState(
                    key = sbn.key,
                    pkg = sbn.packageName,
                    appLabel = appLabel,
                    title = title,
                    text = text,
                    otpCode = otp,
                    isCall = isCall,
                    isTimer = isTimer,
                    contentIntent = n.contentIntent,
                    postedAt = sbn.postTime,
                )
            )
            if (p.tepiDesktopEnabled) {
                com.robit.id.overlay.tepi.TepiDesktopBridge.forwardEvent(
                    this, if (otp != null) "otp" else "notif", "$appLabel • $title", text, otp
                )
            }
        } catch (e: Throwable) {
            CrashLog.append(this, "tepi.notif", e)
        }
    }

    private fun handleCall(sbn: StatusBarNotification) {
        try {
            val p = ModulePrefs(this)
            if (!p.callEnabled) return
            if (!p.callAppAllowed(sbn.packageName)) return
            val info = CallParser.parse(this, sbn, p.callPhoneApp) ?: return
            CallTracker.accept(this, info)
        } catch (e: Throwable) {
            CrashLog.append(this, "call.listener", e)
        }
    }
}
