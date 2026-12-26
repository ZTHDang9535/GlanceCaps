package com.robit.id.lyrics

import android.content.Context
import org.json.JSONObject
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.security.MessageDigest
import java.util.concurrent.ConcurrentHashMap

/**
 * Fetches synced LRC lyrics from LRCLIB over strict HTTPS with short timeouts
 * and a lightweight in-memory + disk cache keyed by `artist|title`.
 */
object LyricsClient {
    private const val ENDPOINT = "https://lrclib.net/api/get"
    private const val CONNECT_TIMEOUT_MS = 4000
    private const val READ_TIMEOUT_MS = 5000
    private const val CACHE_MAX_BYTES = 128 * 1024

    // Empty list means "checked and no synced lyrics available" so we don't re-request.
    private val memoryCache = ConcurrentHashMap<String, List<LrcLine>>()

    fun cacheKey(artist: String, title: String): String =
        "${artist.trim().lowercase()}|${title.trim().lowercase()}"

    fun fetchSynced(ctx: Context, artist: String, title: String, durationMs: Long): List<LrcLine> {
        val cleanTitle = title.trim()
        if (cleanTitle.isEmpty()) return emptyList()
        val cleanArtist = artist.trim()
        val key = cacheKey(cleanArtist, cleanTitle)

        memoryCache[key]?.let { return it }

        val cachedText = readDiskCache(ctx, key)
        if (cachedText != null) {
            val parsed = if (cachedText == NO_LYRICS_MARKER) emptyList() else LrcParser.parse(cachedText)
            memoryCache[key] = parsed
            return parsed
        }

        val fetchedLrc = requestLrclib(cleanArtist, cleanTitle, durationMs)
        val parsed = LrcParser.parse(fetchedLrc)
        memoryCache[key] = parsed
        writeDiskCache(ctx, key, if (!fetchedLrc.isNullOrBlank()) fetchedLrc else NO_LYRICS_MARKER)
        return parsed
    }

    private fun requestLrclib(artist: String, title: String, durationMs: Long): String? {
        var conn: HttpURLConnection? = null
        return try {
            val params = StringBuilder()
                .append("track_name=").append(URLEncoder.encode(title, "UTF-8"))
            if (artist.isNotEmpty()) {
                params.append("&artist_name=").append(URLEncoder.encode(artist, "UTF-8"))
            }
            if (durationMs > 0L) {
                val sec = (durationMs / 1000L).coerceAtLeast(1L)
                params.append("&duration=").append(sec)
            }
            val url = URL("$ENDPOINT?$params")
            if (url.protocol != "https") return null
            conn = (url.openConnection() as HttpURLConnection).apply {
                requestMethod = "GET"
                connectTimeout = CONNECT_TIMEOUT_MS
                readTimeout = READ_TIMEOUT_MS
                setRequestProperty("Accept", "application/json")
                setRequestProperty("User-Agent", "ROBIT-HyperIsland/1.1 (https://github.com/nurzenzayn-bot/ROBIT)")
            }
            if (conn.responseCode !in 200..299) return null
            val body = conn.inputStream.bufferedReader().use { it.readText() }
            if (body.length > CACHE_MAX_BYTES) return null
            val json = JSONObject(body)
            val synced = json.optString("syncedLyrics", "").trim()
            synced.takeIf { it.isNotEmpty() && it != "null" }
        } catch (_: Throwable) {
            null
        } finally {
            try { conn?.disconnect() } catch (_: Throwable) { }
        }
    }

    private const val NO_LYRICS_MARKER = "__NONE__"

    private fun cacheFile(ctx: Context, key: String): File {
        val dir = File(ctx.cacheDir, "lyrics_lrc")
        if (!dir.exists()) dir.mkdirs()
        val digest = MessageDigest.getInstance("SHA-256").digest(key.toByteArray(Charsets.UTF_8))
        val name = digest.take(12).joinToString("") { "%02x".format(it) }
        return File(dir, "$name.lrc")
    }

    private fun readDiskCache(ctx: Context, key: String): String? = try {
        val f = cacheFile(ctx, key)
        if (f.exists() && f.length() <= CACHE_MAX_BYTES) f.readText(Charsets.UTF_8) else null
    } catch (_: Throwable) {
        null
    }

    private fun writeDiskCache(ctx: Context, key: String, content: String) {
        try {
            if (content.length > CACHE_MAX_BYTES) return
            cacheFile(ctx, key).writeText(content, Charsets.UTF_8)
        } catch (_: Throwable) {
        }
    }
}
