package com.robit.id.island

import android.app.NotificationManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.hardware.camera2.CameraManager
import android.media.AudioManager
import android.media.AudioRecordingConfiguration
import android.os.Handler
import android.os.Looper
import androidx.core.content.ContextCompat
import com.robit.id.CrashLog
import com.robit.id.data.ModulePrefs

/**
 * Monitors camera/microphone usage (Privacy Indicators sub-module) and screen
 * lock/unlock events (Lock Screen Island sub-module).
 */
class PrivacyMonitor(context: Context) {
    private val ctx = context.applicationContext
    private val handler = Handler(Looper.getMainLooper())
    private var running = false
    private var camActive = false
    private var micActive = false
    private val openCams = HashSet<String>()

    private val camCallback = object : CameraManager.AvailabilityCallback() {
        override fun onCameraUnavailable(cameraId: String) {
            openCams.add(cameraId)
            updatePrivacy()
        }

        override fun onCameraAvailable(cameraId: String) {
            openCams.remove(cameraId)
            updatePrivacy()
        }
    }

    private val micCallback = object : AudioManager.AudioRecordingCallback() {
        override fun onRecordingConfigChanged(configs: MutableList<AudioRecordingConfiguration>) {
            micActive = configs.isNotEmpty()
            updatePrivacy()
        }
    }

    private val lockReceiver = object : BroadcastReceiver() {
        override fun onReceive(c: Context, intent: Intent) {
            try {
                val p = ModulePrefs(ctx)
                if (!p.lockIslandEnabled || p.islandMode == "tepi") return
                when (intent.action) {
                    Intent.ACTION_SCREEN_OFF -> {
                        RobitNotifications.ensureChannels(ctx)
                        val n = RobitNotifications.simpleIsland(
                            ctx = ctx,
                            title = "Terkunci",
                            subtitle = "Layar kunci aktif",
                            accentHex = "#94A3B8",
                            iconKind = IslandIcons.Kind.LOCK,
                            smallIconRes = com.robit.id.R.drawable.ic_lock,
                            picKey = RobitNotifications.PIC_LOCK,
                            business = "robit_lock",
                            hideOnLockScreen = true
                        )
                        IslandPoster.post(ctx, RobitNotifications.ID_LOCK, n)
                    }
                    Intent.ACTION_USER_PRESENT -> {
                        RobitNotifications.ensureChannels(ctx)
                        val n = RobitNotifications.simpleIsland(
                            ctx = ctx,
                            title = "Terbuka",
                            subtitle = "Perangkat siap digunakan",
                            accentHex = "#22C55E",
                            iconKind = IslandIcons.Kind.LOCK_OPEN,
                            smallIconRes = com.robit.id.R.drawable.ic_lock_open,
                            picKey = RobitNotifications.PIC_LOCK,
                            business = "robit_lock",
                            hideOnLockScreen = true
                        )
                        IslandPoster.post(ctx, RobitNotifications.ID_LOCK, n)
                        handler.postDelayed({
                            try {
                                ctx.getSystemService(NotificationManager::class.java)?.cancel(RobitNotifications.ID_LOCK)
                            } catch (_: Throwable) { }
                        }, 2600L)
                    }
                }
            } catch (e: Throwable) {
                CrashLog.append(ctx, "privacy.lock", e)
            }
        }
    }

    fun start() {
        if (running) return
        try {
            val cm = ctx.getSystemService(CameraManager::class.java)
            cm?.registerAvailabilityCallback(camCallback, handler)
            val am = ctx.getSystemService(AudioManager::class.java)
            am?.registerAudioRecordingCallback(micCallback, handler)
            val filter = IntentFilter().apply {
                addAction(Intent.ACTION_SCREEN_OFF)
                addAction(Intent.ACTION_USER_PRESENT)
            }
            ContextCompat.registerReceiver(ctx, lockReceiver, filter, ContextCompat.RECEIVER_EXPORTED)
            running = true
        } catch (e: Throwable) {
            CrashLog.append(ctx, "privacy.start", e)
        }
    }

    fun stop() {
        if (!running) return
        running = false
        try { ctx.getSystemService(CameraManager::class.java)?.unregisterAvailabilityCallback(camCallback) } catch (_: Throwable) { }
        try { ctx.getSystemService(AudioManager::class.java)?.unregisterAudioRecordingCallback(micCallback) } catch (_: Throwable) { }
        try { ctx.unregisterReceiver(lockReceiver) } catch (_: Throwable) { }
        handler.removeCallbacksAndMessages(null)
        openCams.clear()
        micActive = false
        camActive = false
        try {
            val nm = ctx.getSystemService(NotificationManager::class.java)
            nm?.cancel(RobitNotifications.ID_PRIVACY)
            nm?.cancel(RobitNotifications.ID_LOCK)
        } catch (_: Throwable) { }
    }

    private fun updatePrivacy() {
        val p = ModulePrefs(ctx)
        val nm = ctx.getSystemService(NotificationManager::class.java) ?: return
        camActive = openCams.isNotEmpty()
        if (!p.privacyEnabled || p.islandMode == "tepi" || (!camActive && !micActive)) {
            try { nm.cancel(RobitNotifications.ID_PRIVACY) } catch (_: Throwable) { }
            return
        }
        val title: String
        val color: String
        val iconKind: IslandIcons.Kind
        val iconRes: Int
        when {
            camActive && micActive -> {
                title = "Kamera & Mikrofon aktif"
                color = "#22C55E"
                iconKind = IslandIcons.Kind.CAMERA
                iconRes = com.robit.id.R.drawable.ic_camera
            }
            camActive -> {
                title = "Kamera aktif"
                color = "#22C55E"
                iconKind = IslandIcons.Kind.CAMERA
                iconRes = com.robit.id.R.drawable.ic_camera
            }
            else -> {
                title = "Mikrofon aktif"
                color = "#F59E0B"
                iconKind = IslandIcons.Kind.MIC
                iconRes = com.robit.id.R.drawable.ic_mic
            }
        }
        RobitNotifications.ensureChannels(ctx)
        IslandPoster.post(
            ctx,
            RobitNotifications.ID_PRIVACY,
            RobitNotifications.simpleIsland(
                ctx = ctx,
                title = title,
                subtitle = "Indikator privasi",
                accentHex = color,
                iconKind = iconKind,
                smallIconRes = iconRes,
                picKey = RobitNotifications.PIC_PRIVACY,
                business = "robit_privacy",
                hideOnLockScreen = true
            )
        )
    }
}
