/*
 * Adapted from Tepi untuk Android (https://github.com/odlaver/tepi-android)
 * Copyright (c) 2026 R. Revaldo Vabiansyah (odlaver)
 * Licensed under the MIT License.
 */
package com.robit.id.overlay.tepi

import android.content.ComponentName
import android.content.Context
import android.graphics.Bitmap
import android.media.MediaMetadata
import android.media.session.MediaController
import android.media.session.MediaSessionManager
import android.media.session.PlaybackState
import android.os.Handler
import android.os.Looper
import android.os.SystemClock

/**
 * Tracks active media sessions via MediaSessionManager and publishes
 * lightweight playback state + downscaled album art to TepiStateHub.
 */
object TepiMediaMonitor {
    private const val STALL_MS = 5000L

    private val main = Handler(Looper.getMainLooper())
    private val watched = HashMap<MediaController, MediaController.Callback>()
    private var msm: MediaSessionManager? = null
    private var sessionsListener: MediaSessionManager.OnActiveSessionsChangedListener? = null
    private var current: MediaController? = null
    private var artFor: MediaMetadata? = null
    private var artCache: Bitmap? = null
    private var stalledAt = 0L
    private var playing = false
    private var appCtx: Context? = null

    private val recheck = Runnable { pick() }

    fun start(ctx: Context, listenerComponent: ComponentName) {
        stop()
        val app = ctx.applicationContext
        appCtx = app
        try {
            val mgr = app.getSystemService(MediaSessionManager::class.java) ?: return
            msm = mgr
            val listener = MediaSessionManager.OnActiveSessionsChangedListener { list ->
                watch(list.orEmpty())
            }
            sessionsListener = listener
            mgr.addOnActiveSessionsChangedListener(listener, listenerComponent, main)
            watch(mgr.getActiveSessions(listenerComponent))
        } catch (_: SecurityException) {
            // Notification access not granted yet.
        } catch (_: Throwable) {
        }
    }

    fun stop() {
        val mgr = msm
        val sl = sessionsListener
        if (mgr != null && sl != null) {
            try { mgr.removeOnActiveSessionsChangedListener(sl) } catch (_: Throwable) { }
        }
        sessionsListener = null
        msm = null
        watched.forEach { (c, cb) ->
            try { c.unregisterCallback(cb) } catch (_: Throwable) { }
        }
        watched.clear()
        main.removeCallbacks(recheck)
        stalledAt = 0L
        current = null
        playing = false
        artFor = null
        artCache = null
        TepiStateHub.updateMedia(TepiMediaState())
    }

    private fun watch(list: List<MediaController>) {
        val tokens = list.map { it.sessionToken }.toSet()
        val gone = watched.keys.filter { it.sessionToken !in tokens }
        for (c in gone) {
            val cb = watched.remove(c)
            if (cb != null) {
                try { c.unregisterCallback(cb) } catch (_: Throwable) { }
            }
        }
        for (c in list) {
            if (watched.keys.any { it.sessionToken == c.sessionToken }) continue
            val cb = object : MediaController.Callback() {
                override fun onPlaybackStateChanged(state: PlaybackState?) = pick()
                override fun onMetadataChanged(metadata: MediaMetadata?) = pick()
                override fun onSessionDestroyed() = pick()
            }
            try {
                c.registerCallback(cb, main)
                watched[c] = cb
            } catch (_: Throwable) { }
        }
        pick()
    }

    private fun pick() {
        val all = watched.keys.toList()
        val chosen = all.firstOrNull { it.playbackState?.state == PlaybackState.STATE_PLAYING }
            ?: current?.takeIf { c -> all.any { it.sessionToken == c.sessionToken } }
            ?: all.firstOrNull()
        current = chosen
        val meta = chosen?.metadata
        playing = isPlayingState(chosen?.playbackState?.state)
        if (chosen == null || meta == null) {
            val empty = TepiMediaState(playing = false)
            TepiStateHub.updateMedia(empty)
            appCtx?.let { TepiLyricsEngine.onTrackChanged(it, empty, false) }
            return
        }
        val title = meta.getString(MediaMetadata.METADATA_KEY_TITLE)
            ?: meta.getString(MediaMetadata.METADATA_KEY_DISPLAY_TITLE)
            ?: ""
        val artist = meta.getString(MediaMetadata.METADATA_KEY_ARTIST)
            ?: meta.getString(MediaMetadata.METADATA_KEY_ALBUM_ARTIST)
            ?: meta.getString(MediaMetadata.METADATA_KEY_DISPLAY_SUBTITLE)
            ?: ""
        val duration = meta.getLong(MediaMetadata.METADATA_KEY_DURATION).coerceAtLeast(0L)
        if (title.isBlank()) {
            val empty = TepiMediaState(playing = false)
            TepiStateHub.updateMedia(empty)
            appCtx?.let { TepiLyricsEngine.onTrackChanged(it, empty, false) }
            return
        }
        val scaledArt = scaleArt(meta)
        val state = TepiMediaState(
            title = title,
            artist = artist,
            pkg = chosen.packageName.orEmpty(),
            durationMs = duration,
            positionMs = positionMs(),
            playing = playing,
            art = scaledArt,
            accentColor = extractAccent(scaledArt),
            updatedAt = SystemClock.elapsedRealtime(),
        )
        TepiStateHub.updateMedia(state)
        appCtx?.let { ctx ->
            val online = com.robit.id.data.ModulePrefs(ctx).tepiLyricsOnline
            TepiLyricsEngine.onTrackChanged(ctx, state, online)
        }
    }

    private fun extractAccent(bmp: Bitmap?): Int {
        if (bmp == null || bmp.isRecycled) return 0xFF22D3EE.toInt()
        return try {
            val sample = Bitmap.createScaledBitmap(bmp, 8, 8, true)
            var rSum = 0L
            var gSum = 0L
            var bSum = 0L
            var count = 0
            for (y in 0 until sample.height) {
                for (x in 0 until sample.width) {
                    val p = sample.getPixel(x, y)
                    val r = android.graphics.Color.red(p)
                    val g = android.graphics.Color.green(p)
                    val b = android.graphics.Color.blue(p)
                    val lum = (r * 3 + g * 6 + b) / 10
                    if (lum in 35..235) {
                        rSum += r; gSum += g; bSum += b; count++
                    }
                }
            }
            if (count == 0) 0xFF22D3EE.toInt()
            else {
                val r = ((rSum / count).toInt() + 45).coerceAtMost(255)
                val g = ((gSum / count).toInt() + 45).coerceAtMost(255)
                val b = ((bSum / count).toInt() + 45).coerceAtMost(255)
                android.graphics.Color.rgb(r, g, b)
            }
        } catch (_: Throwable) {
            0xFF22D3EE.toInt()
        }
    }

    private fun isPlayingState(state: Int?): Boolean {
        main.removeCallbacks(recheck)
        if (state != PlaybackState.STATE_BUFFERING) {
            stalledAt = 0L
            return state == PlaybackState.STATE_PLAYING
        }
        val now = SystemClock.elapsedRealtime()
        if (stalledAt == 0L) {
            if (!playing) return false
            stalledAt = now
        }
        val left = stalledAt + STALL_MS - now
        if (left <= 0L) return false
        main.postDelayed(recheck, left)
        return true
    }

    private fun scaleArt(meta: MediaMetadata): Bitmap? {
        if (meta === artFor) return artCache
        artFor = meta
        val src = meta.getBitmap(MediaMetadata.METADATA_KEY_ALBUM_ART)
            ?: meta.getBitmap(MediaMetadata.METADATA_KEY_ART)
            ?: meta.getBitmap(MediaMetadata.METADATA_KEY_DISPLAY_ICON)
        artCache = src?.let { bmp ->
            val maxSide = 160
            if (bmp.width <= maxSide && bmp.height <= maxSide) bmp
            else {
                val scale = maxSide.toFloat() / maxOf(bmp.width, bmp.height)
                Bitmap.createScaledBitmap(
                    bmp,
                    (bmp.width * scale).toInt().coerceAtLeast(1),
                    (bmp.height * scale).toInt().coerceAtLeast(1),
                    true,
                )
            }
        }
        return artCache
    }

    fun positionMs(): Long {
        val c = current ?: return 0L
        val s = c.playbackState ?: return 0L
        var pos = s.position
        if (s.state == PlaybackState.STATE_PLAYING && s.lastPositionUpdateTime > 0L) {
            pos += ((SystemClock.elapsedRealtime() - s.lastPositionUpdateTime) * s.playbackSpeed).toLong()
        }
        val dur = TepiStateHub.media.value.durationMs
        return if (dur > 0L) pos.coerceIn(0L, dur) else pos.coerceAtLeast(0L)
    }

    fun toggle() {
        val c = current?.transportControls ?: return
        try {
            if (playing) c.pause() else c.play()
        } catch (_: Throwable) { }
    }

    fun next() {
        try { current?.transportControls?.skipToNext() } catch (_: Throwable) { }
    }

    fun prev() {
        try { current?.transportControls?.skipToPrevious() } catch (_: Throwable) { }
    }

    fun openPlayerApp(ctx: Context) {
        val pkg = current?.packageName ?: TepiStateHub.media.value.pkg
        if (pkg.isBlank()) return
        try {
            val intent = ctx.packageManager.getLaunchIntentForPackage(pkg) ?: return
            intent.addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK)
            ctx.startActivity(intent)
        } catch (_: Throwable) { }
    }
}
