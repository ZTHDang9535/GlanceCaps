package com.robit.id.island

import android.app.Notification
import android.app.NotificationManager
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

class IslandListenerService : NotificationListenerService() {
    private var sessionListener: MediaSessionManager.OnActiveSessionsChangedListener? = null
    private val callbacks = HashMap<MediaController, MediaController.Callback>()
    private var lastDownloadKey: String? = null
    private var lastMapsKey: String? = null
    private var lastMirrorKey: String? = null
    private val mirrorHandler = android.os.Handler(android.os.Looper.getMainLooper())
    private var mirrorCancelTask: Runnable? = null

    private fun watchMedia() {
        try {
            val msm = getSystemService(MediaSessionManager::class.java) ?: return
            val component = ComponentName(this, IslandListenerService::class.java)
            val listener = MediaSessionManager.OnActiveSessionsChangedListener { list -> bindControllers(list.orEmpty()) }
            sessionListener = listener
            msm.addOnActiveSessionsChangedListener(listener, component)
            bindControllers(msm.getActiveSessions(component))
        } catch (e: Throwable) {
            CrashLog.append(this, "listener.media", e)
        }
    }

    private fun unwatchMedia() {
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
                    com.robit.id.lyrics.LyricsController.onPlaybackStateChanged(this@IslandListenerService, c)
                }

                override fun onMetadataChanged(metadata: android.media.MediaMetadata?) {
                    com.robit.id.lyrics.LyricsController.onMetadataChanged(this@IslandListenerService, c)
                }
            }
            c.registerCallback(cb)
            callbacks[c] = cb
        }
        updateMedia(list)
        com.robit.id.lyrics.LyricsController.onSessionsChanged(this, list)
    }

    private fun updateMedia(list: List<MediaController>) {
        val playing = list.any { it.playbackState?.state == PlaybackState.STATE_PLAYING }
        if (IslandWatcher.setMedia(playing)) PinnedController.refreshSoon(this, if (playing) 0L else 500L)
    }

    override fun onListenerConnected() {
        try {
            val list = activeNotifications
            IslandWatcher.scan(list, packageName)
            watchMedia()
            list?.forEach {
                handleCall(it)
                if (HotspotTracker.onNotificationPosted(it)) ConnectivityMonitor.notifyHotspotChanged()
                handleMaps(it)
            }
            PinnedController.refresh(this)
        } catch (e: Throwable) {
            CrashLog.append(this, "listener.connect", e)
        }
    }

    override fun onNotificationPosted(sbn: StatusBarNotification) {
        val changed = IslandWatcher.posted(sbn, packageName)
        handleCall(sbn)
        if (HotspotTracker.onNotificationPosted(sbn)) ConnectivityMonitor.notifyHotspotChanged()
        handleMaps(sbn)
        handleDownload(sbn)
        handleMirror(sbn)
        if (changed) PinnedController.refreshSoon(this, 0L)
    }

    override fun onNotificationRemoved(sbn: StatusBarNotification) {
        val changed = IslandWatcher.removed(sbn)
        CallTracker.end(this, sbn.key)
        if (HotspotTracker.onNotificationRemoved(sbn)) ConnectivityMonitor.notifyHotspotChanged()
        if (sbn.key == lastDownloadKey) {
            lastDownloadKey = null
            try {
                getSystemService(NotificationManager::class.java)?.cancel(RobitNotifications.ID_DOWNLOAD)
            } catch (_: Throwable) { }
        }
        if (sbn.key == lastMapsKey) {
            lastMapsKey = null
            try {
                getSystemService(NotificationManager::class.java)?.cancel(RobitNotifications.ID_MAPS)
            } catch (_: Throwable) { }
        }
        if (sbn.key == lastMirrorKey) {
            cancelMirror()
        }
        if (changed) PinnedController.refreshSoon(this, 500L)
    }

    override fun onListenerDisconnected() {
        unwatchMedia()
        com.robit.id.lyrics.LyricsController.clear(this)
        cancelMirror()
        IslandWatcher.clear()
        CallTracker.end(this)
        HotspotTracker.clear()
        lastDownloadKey = null
        lastMapsKey = null
        PinnedController.refreshSoon(this, 0L)
    }

    private fun cancelMirror() {
        mirrorCancelTask?.let { mirrorHandler.removeCallbacks(it) }
        mirrorCancelTask = null
        lastMirrorKey = null
        IslandMarquee.stop(RobitNotifications.ID_MIRROR)
        try {
            getSystemService(NotificationManager::class.java)?.cancel(RobitNotifications.ID_MIRROR)
        } catch (_: Throwable) { }
    }

    private fun handleMaps(sbn: StatusBarNotification) {
        try {
            if (sbn.packageName != "com.google.android.apps.maps") return
            val p = ModulePrefs(this)
            if (!p.mapsNavEnabled || p.islandMode == "tepi") return
            val n = sbn.notification ?: return
            if (!sbn.isOngoing && n.category != Notification.CATEGORY_NAVIGATION) return
            val extras = n.extras ?: return
            val title = extras.getCharSequence(Notification.EXTRA_TITLE)?.toString()?.trim().orEmpty()
            val text = extras.getCharSequence(Notification.EXTRA_TEXT)?.toString()?.trim().orEmpty()
            val sub = extras.getCharSequence(Notification.EXTRA_SUB_TEXT)?.toString()?.trim().orEmpty()
            val bigText = extras.getCharSequence(Notification.EXTRA_BIG_TEXT)?.toString()?.trim().orEmpty()
            if (title.isBlank() && text.isBlank() && sub.isBlank()) return

            val primary = title.ifBlank { bigText.lineSequence().firstOrNull()?.trim().orEmpty() }.ifBlank { "Navigasi" }
            val secondary = sub.ifBlank { text }.ifBlank { bigText.lineSequence().drop(1).firstOrNull()?.trim().orEmpty() }.ifBlank { "Maps" }

            lastMapsKey = sbn.key
            RobitNotifications.ensureChannels(this)
            IslandPoster.post(
                this,
                RobitNotifications.ID_MAPS,
                RobitNotifications.simpleIsland(
                    ctx = this,
                    title = primary,
                    subtitle = secondary,
                    accentHex = "#2563EB",
                    progress = null,
                    contentIntent = n.contentIntent,
                    iconKind = IslandIcons.Kind.NAV,
                    smallIconRes = com.robit.id.R.drawable.ic_navigation,
                    picKey = RobitNotifications.PIC_MAPS,
                    business = "robit_maps"
                )
            )
        } catch (e: Throwable) {
            CrashLog.append(this, "listener.maps", e)
        }
    }

    private fun handleDownload(sbn: StatusBarNotification) {
        try {
            if (sbn.packageName == packageName) return
            val p = ModulePrefs(this)
            if (!p.downloadsEnabled || p.islandMode == "tepi") return
            val n = sbn.notification ?: return
            val extras = n.extras ?: return
            val max = extras.getInt(Notification.EXTRA_PROGRESS_MAX, 0)
            val cur = extras.getInt(Notification.EXTRA_PROGRESS, 0)
            val indet = extras.getBoolean(Notification.EXTRA_PROGRESS_INDETERMINATE, false)
            val pkg = sbn.packageName.lowercase()
            val title = extras.getCharSequence(Notification.EXTRA_TITLE)?.toString()?.trim().orEmpty()
            val looksDownload = n.category == Notification.CATEGORY_PROGRESS ||
                pkg.contains("download") || pkg.contains("vending") ||
                title.contains("download", true) || title.contains("unduh", true)
            if (!looksDownload || (max <= 0 && !indet)) return
            val pct = if (max > 0) ((cur * 100L) / max).toInt().coerceIn(0, 100) else -1
            val subtitle = if (pct >= 0) "$pct%" else "Mengunduh..."
            lastDownloadKey = sbn.key
            RobitNotifications.ensureChannels(this)
            IslandPoster.post(
                this,
                RobitNotifications.ID_DOWNLOAD,
                RobitNotifications.simpleIsland(
                    ctx = this,
                    title = title.ifBlank { "Unduhan" },
                    subtitle = subtitle,
                    accentHex = "#38BDF8",
                    progress = if (pct >= 0) pct else null,
                    contentIntent = n.contentIntent,
                    iconKind = IslandIcons.Kind.DOWNLOAD,
                    smallIconRes = com.robit.id.R.drawable.ic_download,
                    picKey = RobitNotifications.PIC_DOWNLOAD,
                    business = "robit_download"
                )
            )
        } catch (e: Throwable) {
            CrashLog.append(this, "listener.download", e)
        }
    }

    private fun handleMirror(sbn: StatusBarNotification) {
        try {
            if (sbn.packageName == packageName) return
            val p = ModulePrefs(this)
            if (!p.mirrorEnabled || p.islandMode == "tepi") return
            val n = sbn.notification ?: return
            // Filter out ongoing, foreground service, group summary, and system/service noise
            if (sbn.isOngoing) return
            if ((n.flags and Notification.FLAG_ONGOING_EVENT) != 0) return
            if ((n.flags and Notification.FLAG_FOREGROUND_SERVICE) != 0) return
            if ((n.flags and Notification.FLAG_GROUP_SUMMARY) != 0) return
            if (n.category == Notification.CATEGORY_SERVICE || n.category == Notification.CATEGORY_SYSTEM) return

            val isChat = n.category == Notification.CATEGORY_MESSAGE ||
                sbn.packageName in CHAT_PACKAGES
            if (!isChat) return
            val extras = n.extras ?: return
            val title = extras.getCharSequence(Notification.EXTRA_TITLE)?.toString()?.trim().orEmpty()
            val text = extras.getCharSequence(Notification.EXTRA_TEXT)?.toString()?.trim().orEmpty()
            if (title.isBlank() && text.isBlank()) return

            // Ignore low-noise background checks (e.g. WhatsApp "Memeriksa pesan baru" / "Checking for new messages")
            val combinedLower = "$title $text".lowercase()
            if (MIRROR_IGNORE_PHRASES.any { combinedLower.contains(it) }) return

            val appName = try {
                packageManager.getApplicationLabel(packageManager.getApplicationInfo(sbn.packageName, 0)).toString()
            } catch (_: Throwable) { sbn.packageName }

            val appIconBmp = loadAppIconBitmap(sbn.packageName)
            val bodyTitle = if (p.mirrorIconOnly) appName else (PhraseChunker.splitIntoPhrases(title.ifBlank { appName }, 16).firstOrNull() ?: appName)
            val fullBody = if (p.mirrorIconOnly) "Pesan baru" else text.ifBlank { appName }
            val phrases = PhraseChunker.splitIntoPhrases(fullBody, maxChars = 20)
                .ifEmpty { listOf(fullBody.take(20)) }
            val perPhraseMs = if (phrases.size == 1) 3_000L else 2_000L

            RobitNotifications.ensureChannels(this)
            mirrorCancelTask?.let { mirrorHandler.removeCallbacks(it) }
            lastMirrorKey = sbn.key

            val contentPi = n.contentIntent
            val showTask = object : Runnable {
                var idx = 0
                override fun run() {
                    if (lastMirrorKey != sbn.key) return
                    if (idx >= phrases.size) {
                        cancelMirror()
                        return
                    }
                    val remainingMs = ((phrases.size - idx) * perPhraseMs).coerceAtLeast(1_500L)
                    val mirrorNotif = RobitNotifications.simpleIsland(
                        ctx = this@IslandListenerService,
                        title = bodyTitle,
                        subtitle = phrases[idx],
                        accentHex = "#22C55E",
                        progress = null,
                        contentIntent = contentPi,
                        iconKind = IslandIcons.Kind.NOTIF,
                        smallIconRes = com.robit.id.R.drawable.ic_bell_ring,
                        picKey = RobitNotifications.PIC_MIRROR,
                        customBitmap = appIconBmp,
                        business = "robit_mirror",
                        silent = true,
                        hideOnLockScreen = true,
                        transientAutoDismiss = true,
                        explicitTimeoutMs = remainingMs
                    )
                    IslandPoster.post(this@IslandListenerService, RobitNotifications.ID_MIRROR, mirrorNotif, allowMarquee = false)
                    idx++
                    mirrorHandler.postDelayed(this, perPhraseMs)
                }
            }
            mirrorCancelTask = showTask
            // Immediately display the first phrase
            showTask.run()
        } catch (e: Throwable) {
            CrashLog.append(this, "listener.mirror", e)
        }
    }

    private fun loadAppIconBitmap(pkg: String): android.graphics.Bitmap? = try {
        val d = packageManager.getApplicationIcon(pkg)
        val size = 96
        val bmp = android.graphics.Bitmap.createBitmap(size, size, android.graphics.Bitmap.Config.ARGB_8888)
        val c = android.graphics.Canvas(bmp)
        d.setBounds(0, 0, size, size)
        d.draw(c)
        bmp
    } catch (_: Throwable) {
        null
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

    companion object {
        private val CHAT_PACKAGES = setOf(
            "com.whatsapp",
            "com.whatsapp.w4b",
            "org.telegram.messenger",
            "com.instagram.android",
            "com.facebook.orca",
            "com.discord",
            "jp.naver.line.android",
            "com.google.android.apps.messaging",
        )

        private val MIRROR_IGNORE_PHRASES = listOf(
            "memeriksa pesan baru",
            "checking for new messages",
            "mencadangkan pesan",
            "backing up messages",
            "cadangan sedang berlangsung",
            "backup in progress",
        )
    }
}
