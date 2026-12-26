package com.robit.id.lyrics

import android.app.NotificationManager
import android.content.Context
import android.graphics.Bitmap
import android.media.MediaMetadata
import android.media.session.MediaController
import android.media.session.PlaybackState
import android.os.Handler
import android.os.Looper
import android.os.PowerManager
import android.os.SystemClock
import com.robit.id.CrashLog
import com.robit.id.data.ModulePrefs
import com.robit.id.island.IslandPoster
import com.robit.id.island.RobitNotifications
import java.util.concurrent.Executors

/**
 * Event-driven Lyrics Controller for Pure HyperIsland.
 *
 * Battery-saving guarantees:
 * - Fetches synced LRC lyrics ONCE per track change on a background thread.
 * - Computes current playback position from `PlaybackState.position` + elapsed time delta.
 * - Schedules the next UI update EXACTLY when the next lyric line's timestamp arrives (no 100ms polling).
 * - Stops all scheduled callbacks immediately when playback is PAUSED/STOPPED or screen is OFF.
 */
object LyricsController {
    private val mainHandler = Handler(Looper.getMainLooper())
    private val executor = Executors.newSingleThreadExecutor()

    private var appCtx: Context? = null
    @Volatile private var screenOn: Boolean = true
    @Volatile private var currentTrackKey: String = ""
    @Volatile private var currentTitle: String = ""
    @Volatile private var currentArtist: String = ""
    @Volatile private var currentDurationMs: Long = 0L
    @Volatile private var currentArt: Bitmap? = null
    @Volatile private var currentLines: List<LrcLine> = emptyList()
    @Volatile private var isPlaying: Boolean = false
    @Volatile private var basePositionMs: Long = 0L
    @Volatile private var lastUpdateElapsedMs: Long = 0L
    @Volatile private var playbackSpeed: Float = 1f
    private var lastPostedLine: String? = null
    private var lastPostedTrack: String? = null

    private val nextLineRunnable = Runnable {
        val ctx = appCtx ?: return@Runnable
        renderAndSchedule(ctx)
    }

    fun onSessionsChanged(ctx: Context, list: List<MediaController>) {
        val app = ctx.applicationContext
        appCtx = app
        val p = ModulePrefs(app)
        if (!p.lyricsEnabled || p.islandMode == "tepi") {
            clear(app)
            return
        }
        val active = list.firstOrNull { it.playbackState?.state == PlaybackState.STATE_PLAYING }
            ?: list.firstOrNull { it.playbackState?.state == PlaybackState.STATE_PAUSED }
            ?: run {
                clear(app)
                return
            }
        updateFromController(app, active)
    }

    fun onMetadataChanged(ctx: Context, controller: MediaController) {
        val app = ctx.applicationContext
        appCtx = app
        val p = ModulePrefs(app)
        if (!p.lyricsEnabled || p.islandMode == "tepi") {
            clear(app)
            return
        }
        updateFromController(app, controller)
    }

    fun onPlaybackStateChanged(ctx: Context, controller: MediaController) {
        val app = ctx.applicationContext
        appCtx = app
        val p = ModulePrefs(app)
        if (!p.lyricsEnabled || p.islandMode == "tepi") {
            clear(app)
            return
        }
        updateFromController(app, controller)
    }

    fun onScreenOff(ctx: Context) {
        screenOn = false
        cancelScheduled()
    }

    fun onScreenOn(ctx: Context) {
        screenOn = true
        val app = ctx.applicationContext
        appCtx = app
        val p = ModulePrefs(app)
        if (p.lyricsEnabled && isPlaying && currentTitle.isNotBlank()) {
            renderAndSchedule(app)
        }
    }

    fun clear(ctx: Context) {
        cancelScheduled()
        isPlaying = false
        currentTrackKey = ""
        currentTitle = ""
        currentArtist = ""
        currentArt = null
        currentLines = emptyList()
        lastPostedLine = null
        lastPostedTrack = null
        try {
            ctx.applicationContext.getSystemService(NotificationManager::class.java)
                ?.cancel(RobitNotifications.ID_LYRICS)
        } catch (_: Throwable) { }
    }

    private fun cancelScheduled() {
        mainHandler.removeCallbacks(nextLineRunnable)
    }

    private fun updateFromController(app: Context, controller: MediaController) {
        val state = controller.playbackState
        val meta = controller.metadata
        if (meta == null) {
            clear(app)
            return
        }
        val title = meta.getString(MediaMetadata.METADATA_KEY_TITLE)
            ?: meta.getString(MediaMetadata.METADATA_KEY_DISPLAY_TITLE)
            ?: ""
        val artist = meta.getString(MediaMetadata.METADATA_KEY_ARTIST)
            ?: meta.getString(MediaMetadata.METADATA_KEY_ALBUM_ARTIST)
            ?: ""
        val durationMs = meta.getLong(MediaMetadata.METADATA_KEY_DURATION).coerceAtLeast(0L)
        if (title.isBlank()) {
            clear(app)
            return
        }

        val playing = state?.state == PlaybackState.STATE_PLAYING
        isPlaying = playing
        basePositionMs = (state?.position ?: 0L).coerceAtLeast(0L)
        lastUpdateElapsedMs = state?.lastPositionUpdateTime?.takeIf { it > 0L }
            ?: SystemClock.elapsedRealtime()
        playbackSpeed = state?.playbackSpeed?.takeIf { it > 0f } ?: 1f

        val key = LyricsClient.cacheKey(artist, title)
        val trackChanged = key != currentTrackKey
        if (trackChanged) {
            currentTrackKey = key
            currentTitle = title.trim()
            currentArtist = artist.trim()
            currentDurationMs = durationMs
            currentArt = extractArt(meta)
            currentLines = emptyList()
            lastPostedLine = null
            lastPostedTrack = null

            // Fetch synced lyrics ONCE in background thread
            val fetchArtist = currentArtist
            val fetchTitle = currentTitle
            val fetchDuration = currentDurationMs
            val expectedKey = key
            executor.execute {
                try {
                    val lines = LyricsClient.fetchSynced(app, fetchArtist, fetchTitle, fetchDuration)
                    mainHandler.post {
                        if (currentTrackKey == expectedKey) {
                            currentLines = lines
                            if (isPlaying && isInteractive(app)) {
                                renderAndSchedule(app)
                            }
                        }
                    }
                } catch (e: Throwable) {
                    CrashLog.append(app, "lyrics.fetch", e)
                }
            }
        }

        if (!playing) {
            cancelScheduled()
            // Keep existing lyric island still or cancel when stopped
            if (state?.state == PlaybackState.STATE_STOPPED || state?.state == PlaybackState.STATE_NONE) {
                clear(app)
            }
            return
        }

        if (isInteractive(app)) {
            renderAndSchedule(app)
        } else {
            cancelScheduled()
        }
    }

    private fun isInteractive(ctx: Context): Boolean {
        if (!screenOn) return false
        return try {
            ctx.getSystemService(PowerManager::class.java)?.isInteractive != false
        } catch (_: Throwable) {
            true
        }
    }

    private fun currentPositionMs(): Long {
        if (!isPlaying) return basePositionMs
        val delta = (SystemClock.elapsedRealtime() - lastUpdateElapsedMs).coerceAtLeast(0L)
        return basePositionMs + (delta * playbackSpeed).toLong()
    }

    private fun renderAndSchedule(ctx: Context) {
        cancelScheduled()
        val p = ModulePrefs(ctx)
        if (!p.lyricsEnabled || p.islandMode == "tepi" || !isPlaying || currentTitle.isBlank()) {
            return
        }
        if (!isInteractive(ctx)) return

        val posMs = currentPositionMs()
        val lines = currentLines
        val activeLine = LrcParser.currentLineAt(lines, posMs)?.text
        val displayRight = activeLine?.takeIf { it.isNotBlank() }
            ?: currentArtist.takeIf { it.isNotBlank() }
            ?: currentTitle

        if (displayRight != lastPostedLine || currentTrackKey != lastPostedTrack) {
            lastPostedLine = displayRight
            lastPostedTrack = currentTrackKey
            try {
                RobitNotifications.ensureChannels(ctx)
                IslandPoster.post(
                    ctx,
                    RobitNotifications.ID_LYRICS,
                    RobitNotifications.lyrics(
                        ctx = ctx,
                        title = currentTitle,
                        artist = currentArtist,
                        lyricLine = displayRight,
                        albumArt = currentArt
                    )
                )
            } catch (e: Throwable) {
                CrashLog.append(ctx, "lyrics.post", e)
            }
        }

        // Schedule next update EXACTLY at the next lyric line timestamp (minimum 250ms guard)
        val next = LrcParser.nextLineAfter(lines, posMs)
        if (next != null) {
            val speed = playbackSpeed.coerceAtLeast(0.5f)
            val delayMs = ((next.timeMs - posMs) / speed).toLong().coerceIn(250L, 60_000L)
            mainHandler.postDelayed(nextLineRunnable, delayMs)
        }
    }

    private fun extractArt(meta: MediaMetadata): Bitmap? {
        val raw = meta.getBitmap(MediaMetadata.METADATA_KEY_ALBUM_ART)
            ?: meta.getBitmap(MediaMetadata.METADATA_KEY_ART)
            ?: meta.getBitmap(MediaMetadata.METADATA_KEY_DISPLAY_ICON)
            ?: return null
        return try {
            Bitmap.createScaledBitmap(raw, 96, 96, true)
        } catch (_: Throwable) {
            raw
        }
    }
}
