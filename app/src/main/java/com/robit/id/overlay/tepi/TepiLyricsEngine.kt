/*
 * Adapted from Tepi untuk Android (https://github.com/odlaver/tepi-android)
 * Copyright (c) 2026 R. Revaldo Vabiansyah (odlaver)
 * Licensed under the MIT License.
 */
package com.robit.id.overlay.tepi

import android.content.Context
import android.os.Handler
import android.os.Looper
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.security.MessageDigest
import java.util.concurrent.Executors
import kotlin.math.roundToInt

data class TepiLyricLine(val atMs: Long, val text: String)

/**
 * Fetches synchronized LRC lyrics from LRCLIB with disk caching and exposes
 * active/next lyric lines reactively through TepiStateHub.lyrics.
 */
object TepiLyricsEngine {
    private val worker = Executors.newSingleThreadExecutor()
    private val main = Handler(Looper.getMainLooper())
    private val lineRegex = Regex("\\[(\\d{1,2}):(\\d{2})(?:[.:](\\d{1,3}))?](.*)")
    private val ticker = object : Runnable {
        override fun run() {
            updateActiveLine()
            if (activeLines.isNotEmpty() && TepiStateHub.media.value.playing) {
                main.postDelayed(this, 350L)
            }
        }
    }

    @Volatile
    private var currentKey: String = ""
    @Volatile
    private var activeLines: List<TepiLyricLine> = emptyList()
    private var cacheDir: File? = null

    fun onTrackChanged(ctx: Context, media: TepiMediaState, online: Boolean) {
        if (!media.active) {
            currentKey = ""
            activeLines = emptyList()
            main.removeCallbacks(ticker)
            TepiStateHub.updateLyrics(TepiLyricsState())
            return
        }
        val key = "${media.artist}|${media.title}|${media.durationMs / 1000L}".lowercase()
        if (key == currentKey) {
            updateActiveLine()
            scheduleTick(media.playing)
            return
        }
        currentKey = key
        activeLines = emptyList()
        cacheDir = File(ctx.applicationContext.cacheDir, "tepi_lyrics").apply { mkdirs() }
        TepiStateHub.updateLyrics(TepiLyricsState(songKey = key, loading = true))

        val dir = cacheDir
        worker.execute {
            val loaded = try {
                loadLyrics(dir, key, media.title, media.artist, (media.durationMs / 1000.0).roundToInt(), online)
            } catch (_: Throwable) {
                emptyList()
            }
            main.post {
                if (currentKey != key) return@post
                activeLines = loaded
                updateActiveLine()
                scheduleTick(TepiStateHub.media.value.playing)
            }
        }
    }

    private fun scheduleTick(playing: Boolean) {
        main.removeCallbacks(ticker)
        if (playing && activeLines.isNotEmpty()) {
            main.postDelayed(ticker, 300L)
        }
    }

    private fun updateActiveLine() {
        val lines = activeLines
        if (lines.isEmpty()) {
            TepiStateHub.updateLyrics(TepiLyricsState(songKey = currentKey, loading = false, synced = false))
            return
        }
        val pos = if (TepiStateHub.media.value.playing) TepiMediaMonitor.positionMs() else TepiStateHub.media.value.positionMs
        val idx = findIndex(lines, pos)
        val cur = if (idx in lines.indices) lines[idx].text else lines.firstOrNull()?.text.orEmpty()
        val nxt = if (idx + 1 in lines.indices) lines[idx + 1].text else ""
        TepiStateHub.updateLyrics(
            TepiLyricsState(
                songKey = currentKey,
                currentLine = cur,
                nextLine = nxt,
                loading = false,
                source = "LRCLIB",
                synced = true,
            )
        )
    }

    private fun findIndex(lines: List<TepiLyricLine>, posMs: Long): Int {
        var lo = 0
        var hi = lines.size - 1
        var found = -1
        while (lo <= hi) {
            val mid = (lo + hi) ushr 1
            if (lines[mid].atMs <= posMs) {
                found = mid
                lo = mid + 1
            } else {
                hi = mid - 1
            }
        }
        return found
    }

    private fun loadLyrics(
        dir: File?,
        key: String,
        title: String,
        artist: String,
        durationSec: Int,
        online: Boolean,
    ): List<TepiLyricLine> {
        val file = dir?.let { File(it, hash(key) + ".lrc") }
        if (file != null && file.exists()) {
            val cached = parseLrc(file.readText())
            if (cached.isNotEmpty()) return cached
        }
        if (!online || title.isBlank()) return emptyList()

        val cleanTitle = title.replace(Regex("\\s*[\\[(](feat|ft|official|lyric|audio|mv|video)[^\\])]*[\\])]", RegexOption.IGNORE_CASE), "").trim()
        val q = "track_name=" + enc(cleanTitle) + if (artist.isNotBlank()) "&artist_name=" + enc(artist) else ""
        var synced: String? = null
        if (artist.isNotBlank() && durationSec > 0) {
            val body = httpGet("https://lrclib.net/api/get?$q&duration=$durationSec")
            if (body != null) {
                synced = JSONObject(body).optString("syncedLyrics").takeIf { it.isNotBlank() && it != "null" }
            }
        }
        if (synced == null) {
            val body = httpGet("https://lrclib.net/api/search?$q")
            if (body != null) {
                val arr = JSONArray(body)
                for (i in 0 until arr.length()) {
                    val o = arr.optJSONObject(i) ?: continue
                    val cand = o.optString("syncedLyrics").takeIf { it.isNotBlank() && it != "null" }
                    if (cand != null) {
                        synced = cand
                        break
                    }
                }
            }
        }
        if (synced.isNullOrBlank()) return emptyList()
        try { file?.writeText(synced) } catch (_: Throwable) { }
        return parseLrc(synced)
    }

    fun parseLrc(raw: String): List<TepiLyricLine> {
        val out = ArrayList<TepiLyricLine>()
        for (line in raw.lineSequence()) {
            val m = lineRegex.matchEntire(line.trim()) ?: continue
            val min = m.groupValues[1].toLongOrNull() ?: continue
            val sec = m.groupValues[2].toLongOrNull() ?: continue
            val fracStr = m.groupValues[3]
            val fracMs = when (fracStr.length) {
                1 -> (fracStr.toLongOrNull() ?: 0L) * 100L
                2 -> (fracStr.toLongOrNull() ?: 0L) * 10L
                3 -> fracStr.toLongOrNull() ?: 0L
                else -> 0L
            }
            val text = m.groupValues[4].trim()
            if (text.isNotEmpty()) {
                out.add(TepiLyricLine(min * 60_000L + sec * 1000L + fracMs, text))
            }
        }
        out.sortBy { it.atMs }
        return out
    }

    private fun httpGet(url: String): String? {
        var c: HttpURLConnection? = null
        return try {
            c = URL(url).openConnection() as HttpURLConnection
            c.connectTimeout = 7000
            c.readTimeout = 7000
            c.setRequestProperty("User-Agent", "ROBIT/1.1 (https://github.com/nurzenzayn-bot/ROBIT)")
            if (c.responseCode != 200) null else c.inputStream.bufferedReader().use { it.readText() }
        } catch (_: Throwable) {
            null
        } finally {
            c?.disconnect()
        }
    }

    private fun enc(s: String): String = URLEncoder.encode(s, "UTF-8")

    private fun hash(s: String): String {
        val md = MessageDigest.getInstance("SHA-1").digest(s.toByteArray())
        return md.joinToString("") { "%02x".format(it) }.take(20)
    }
}
