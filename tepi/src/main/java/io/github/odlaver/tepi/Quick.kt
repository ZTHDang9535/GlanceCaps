package io.github.odlaver.tepi

import android.accessibilityservice.AccessibilityService
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraManager
import android.media.AudioManager
import android.os.Build
import android.os.Handler
import android.os.Looper
import kotlin.math.roundToInt

// Phone switches that need no extra permission
class Quick(private val ctx: Context, private val changed: () -> Unit) {
    private val main = Handler(Looper.getMainLooper())
    private val cam = ctx.getSystemService(CameraManager::class.java)
    private val audio = ctx.getSystemService(AudioManager::class.java)
    private var on = false

    // First camera with a flash
    val lamp: String? by lazy {
        try { cam.cameraIdList.firstOrNull { cam.getCameraCharacteristics(it).get(CameraCharacteristics.FLASH_INFO_AVAILABLE) == true } } catch (_: Exception) { null }
    }
    var torch = false
        private set

    private val lights = object : CameraManager.TorchCallback() {
        override fun onTorchModeChanged(id: String, lit: Boolean) { if (id == lamp && torch != lit) { torch = lit; changed() } }
        override fun onTorchModeUnavailable(id: String) { if (id == lamp && torch) { torch = false; changed() } }
    }

    // Volume keys and the ringer switch
    private val sound = object : BroadcastReceiver() {
        override fun onReceive(c: Context, i: Intent) = changed()
    }

    // Listens only while its page is open
    fun watch(want: Boolean) {
        if (want == on) return
        on = want
        try {
            if (want) {
                if (lamp != null) cam.registerTorchCallback(lights, main)
                val f = IntentFilter("android.media.VOLUME_CHANGED_ACTION").apply { addAction(AudioManager.RINGER_MODE_CHANGED_ACTION) }
                if (Build.VERSION.SDK_INT >= 33) ctx.registerReceiver(sound, f, Context.RECEIVER_NOT_EXPORTED) else ctx.registerReceiver(sound, f)
            } else {
                cam.unregisterTorchCallback(lights)
                ctx.unregisterReceiver(sound)
            }
        } catch (_: Exception) { }
    }

    fun flip(): Boolean = try { cam.setTorchMode(lamp!!, !torch); true } catch (_: Exception) { false }

    val steps get() = audio.getStreamMaxVolume(AudioManager.STREAM_MUSIC).coerceAtLeast(1)
    val volume get() = audio.getStreamVolume(AudioManager.STREAM_MUSIC)

    // Some phones pin the volume
    val fixed get() = audio.isVolumeFixed

    // True when it moved a step
    fun volume(k: Float): Boolean {
        val to = (k * steps).roundToInt().coerceIn(0, steps)
        if (to == volume) return false
        return try { audio.setStreamVolume(AudioManager.STREAM_MUSIC, to, 0); true } catch (_: Exception) { false }
    }

    val ringer get() = audio.ringerMode

    // Silent belongs to Do Not Disturb
    fun ring(): Boolean {
        if (ringer == AudioManager.RINGER_MODE_SILENT) return false
        return try { audio.ringerMode = if (ringer == AudioManager.RINGER_MODE_NORMAL) AudioManager.RINGER_MODE_VIBRATE else AudioManager.RINGER_MODE_NORMAL; true } catch (_: Exception) { false }
    }

    val acts get() = Build.VERSION.SDK_INT >= 28 && Access.instance != null
    fun lock() { if (Build.VERSION.SDK_INT >= 28) Access.instance?.performGlobalAction(AccessibilityService.GLOBAL_ACTION_LOCK_SCREEN) }
    fun shoot() { if (Build.VERSION.SDK_INT >= 28) Access.instance?.performGlobalAction(AccessibilityService.GLOBAL_ACTION_TAKE_SCREENSHOT) }
}
