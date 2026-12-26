package com.robit.id.island

import android.app.NotificationManager
import android.app.PendingIntent
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraManager
import android.media.AudioManager
import android.media.MediaMetadata
import android.media.session.MediaSessionManager
import android.media.session.PlaybackState
import android.os.Build
import android.provider.MediaStore
import android.provider.Settings
import android.widget.Toast
import com.robit.id.MainActivity
import com.robit.id.R
import com.robit.id.battery.BatteryReader
import com.robit.id.battery.formatTemp
import com.robit.id.data.ModulePrefs
import com.robit.id.prayer.PrayerTimes
import com.robit.id.timer.TimerController

data class UtilityActionDef(
    val id: String,
    val label: String,
    val iconRes: Int,
    val bgHex: String,
)

/**
 * Pure HyperIsland utility action catalog for Pinned Island (ID_PINNED).
 * Every action executes via a lightweight BroadcastReceiver PendingIntent
 * with zero overlay / SYSTEM_ALERT_WINDOW permissions.
 */
object PinnedUtilityActions {
    const val ACTION_EXEC = "com.robit.id.PINNED_ACTION_EXEC"
    const val EXTRA_ACTION_ID = "action_id"

    val CATALOG: List<UtilityActionDef> = listOf(
        UtilityActionDef("pomodoro_25m", "Pomodoro 25m", R.drawable.ic_timer, "#EF4444"),
        UtilityActionDef("timer_5m", "Timer 5m", R.drawable.ic_timer, "#F59E0B"),
        UtilityActionDef("stopwatch", "Stopwatch", R.drawable.ic_timer, "#3B82F6"),
        UtilityActionDef("torch", "Senter", R.drawable.ic_bolt, "#EAB308"),
        UtilityActionDef("ringer", "Dering", R.drawable.ic_volume_up, "#8B5CF6"),
        UtilityActionDef("music_toggle", "Putar/Jeda", R.drawable.ic_play_pause, "#10B981"),
        UtilityActionDef("music_next", "Berikutnya", R.drawable.ic_skip_next, "#06B6D4"),
        UtilityActionDef("camera", "Kamera", R.drawable.ic_camera, "#64748B"),
        UtilityActionDef("internet", "Internet", R.drawable.ic_language, "#0EA5E9"),
        UtilityActionDef("hotspot", "Hotspot", R.drawable.ic_hotspot, "#F97316"),
        UtilityActionDef("prayer", "Jadwal Sholat", R.drawable.ic_mosque, "#22C55E"),
        UtilityActionDef("open_app", "Buka ROBIT", R.drawable.ic_grid_view, "#3482FF"),
    )

    @Volatile
    private var torchOn = false

    fun find(id: String): UtilityActionDef =
        CATALOG.firstOrNull { it.id == id } ?: CATALOG.first()

    fun selected(p: ModulePrefs): List<UtilityActionDef> = listOf(
        find(p.pinnedAction1),
        find(p.pinnedAction2),
        find(p.pinnedAction3),
    )

    fun pendingIntent(ctx: Context, actionId: String, reqCode: Int): PendingIntent =
        PendingIntent.getBroadcast(
            ctx.applicationContext,
            reqCode,
            Intent(ctx.applicationContext, PinnedActionReceiver::class.java)
                .setAction(ACTION_EXEC)
                .putExtra(EXTRA_ACTION_ID, actionId),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

    fun expandedInfo(ctx: Context, p: ModulePrefs): Pair<String, String> {
        return when (p.pinnedInfoMode) {
            "prayer" -> {
                val next = PrayerTimes.nextPrayer(p)
                if (next != null) {
                    "${next.name} • ${next.timeText}" to "${p.prayerCity} • ${next.minutesLeft} mnt lagi"
                } else {
                    "Jadwal Sholat" to p.prayerCity
                }
            }
            "battery" -> {
                val b = BatteryReader.read(ctx)
                val status = if (b.charging) "Mengisi" else "Baterai"
                "$status ${b.level}%" to formatTemp(b.tempC, p.tempUseF)
            }
            "music" -> {
                val meta = activeMediaTitle(ctx)
                if (meta != null) meta else "Musik" to "Tidak ada pemutaran"
            }
            else -> {
                val t1 = if (p.pinnedShowText) p.pinnedText.trim() else ""
                val t2 = if (p.pinnedShowText) p.pinnedText2.trim() else ""
                t1.ifBlank { "ROBIT" } to t2.ifBlank { "Aksi cepat HyperIsland" }
            }
        }
    }

    private fun activeMediaTitle(ctx: Context): Pair<String, String>? = try {
        val msm = ctx.getSystemService(MediaSessionManager::class.java)
        val comp = ComponentName(ctx, IslandListenerService::class.java)
        val list = msm?.getActiveSessions(comp).orEmpty()
        val c = list.firstOrNull { it.playbackState?.state == PlaybackState.STATE_PLAYING }
            ?: list.firstOrNull()
            ?: return null
        val m = c.metadata ?: return null
        val title = m.getString(MediaMetadata.METADATA_KEY_TITLE)
            ?: m.getString(MediaMetadata.METADATA_KEY_DISPLAY_TITLE)
            ?: return null
        val artist = m.getString(MediaMetadata.METADATA_KEY_ARTIST)
            ?: m.getString(MediaMetadata.METADATA_KEY_ALBUM_ARTIST)
            ?: ""
        title to artist
    } catch (_: Throwable) {
        null
    }

    fun execute(ctx: Context, actionId: String) {
        val app = ctx.applicationContext
        val p = ModulePrefs(app)
        when (actionId) {
            "pomodoro_25m" -> {
                TimerController.startPomodoro(app, 25, p.timerPomodoroBreakMin)
                RobitService.sync(app)
            }
            "timer_5m" -> {
                TimerController.startTimer(app, 5)
                RobitService.sync(app)
            }
            "stopwatch" -> {
                if (TimerController.isActive()) {
                    TimerController.togglePause(app)
                } else {
                    TimerController.startStopwatch(app)
                }
                RobitService.sync(app)
            }
            "torch" -> toggleTorch(app)
            "ringer" -> cycleRinger(app)
            "music_toggle" -> controlMedia(app, next = false)
            "music_next" -> controlMedia(app, next = true)
            "camera" -> safeStart(app, Intent(MediaStore.INTENT_ACTION_STILL_IMAGE_CAMERA))
            "internet" -> {
                val intent = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    Intent(Settings.Panel.ACTION_INTERNET_CONNECTIVITY)
                } else {
                    Intent(Settings.ACTION_WIRELESS_SETTINGS)
                }
                safeStart(app, intent)
            }
            "hotspot" -> safeStart(app, Intent("android.settings.TETHER_SETTINGS"))
            "prayer" -> showPrayerSummary(app, p)
            "open_app" -> safeStart(app, Intent(app, MainActivity::class.java))
        }
    }

    private fun toggleTorch(ctx: Context) {
        try {
            val cm = ctx.getSystemService(CameraManager::class.java)
            val id = cm.cameraIdList.firstOrNull { cid ->
                cm.getCameraCharacteristics(cid).get(CameraCharacteristics.FLASH_INFO_AVAILABLE) == true
            }
            if (id == null) {
                Toast.makeText(ctx, "Flash tidak tersedia", Toast.LENGTH_SHORT).show()
                return
            }
            torchOn = !torchOn
            cm.setTorchMode(id, torchOn)
        } catch (_: Throwable) {
            torchOn = false
            Toast.makeText(ctx, "Gagal mengatur senter", Toast.LENGTH_SHORT).show()
        }
    }

    private fun cycleRinger(ctx: Context) {
        try {
            val am = ctx.getSystemService(AudioManager::class.java)
            val next = when (am.ringerMode) {
                AudioManager.RINGER_MODE_NORMAL -> AudioManager.RINGER_MODE_VIBRATE
                AudioManager.RINGER_MODE_VIBRATE -> AudioManager.RINGER_MODE_SILENT
                else -> AudioManager.RINGER_MODE_NORMAL
            }
            if (next == AudioManager.RINGER_MODE_SILENT) {
                val nm = ctx.getSystemService(NotificationManager::class.java)
                if (nm != null && !nm.isNotificationPolicyAccessGranted) {
                    safeStart(ctx, Intent(Settings.ACTION_NOTIFICATION_POLICY_ACCESS_SETTINGS))
                    return
                }
            }
            am.ringerMode = next
        } catch (_: Throwable) {
            Toast.makeText(ctx, "Izin Jangan Ganggu diperlukan", Toast.LENGTH_SHORT).show()
        }
    }

    private fun controlMedia(ctx: Context, next: Boolean) {
        try {
            val msm = ctx.getSystemService(MediaSessionManager::class.java)
            val comp = ComponentName(ctx, IslandListenerService::class.java)
            val list = msm?.getActiveSessions(comp).orEmpty()
            val c = list.firstOrNull { it.playbackState?.state == PlaybackState.STATE_PLAYING }
                ?: list.firstOrNull()
                ?: return
            if (next) {
                c.transportControls.skipToNext()
            } else {
                if (c.playbackState?.state == PlaybackState.STATE_PLAYING) {
                    c.transportControls.pause()
                } else {
                    c.transportControls.play()
                }
            }
        } catch (_: Throwable) { }
    }

    private fun showPrayerSummary(ctx: Context, p: ModulePrefs) {
        val sched = PrayerTimes.todaySchedule(p)
        val next = PrayerTimes.nextPrayer(p)
        val title = if (next != null) "${next.name} • ${next.timeText}" else "Jadwal Sholat"
        val sub = sched.prayers.joinToString(" • ") { "${it.name} ${it.timeText}" }
        RobitNotifications.ensureChannels(ctx)
        IslandPoster.post(
            ctx,
            RobitNotifications.ID_PRAYER,
            RobitNotifications.simpleIsland(
                ctx = ctx,
                title = title,
                subtitle = sub,
                accentHex = "#10B981",
                iconKind = IslandIcons.Kind.MOSQUE,
                smallIconRes = R.drawable.ic_mosque,
                picKey = RobitNotifications.PIC_PRAYER,
                business = "robit_prayer"
            )
        )
    }

    private fun safeStart(ctx: Context, intent: Intent) {
        try { ctx.startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) } catch (_: Throwable) { }
    }
}
