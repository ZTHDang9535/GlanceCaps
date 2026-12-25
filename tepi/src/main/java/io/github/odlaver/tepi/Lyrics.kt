package io.github.odlaver.tepi

import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.util.Log
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.text.Normalizer
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.Executors
import kotlin.math.abs
import kotlin.math.roundToInt

class LyricLine(val atMs: Long, val text: String)

enum class LyricKind { Synced, Plain, Instrumental, None }

// failed: the network, not the song
class SongLyrics(val key: String, val lines: List<LyricLine>, val kind: LyricKind, val failed: Boolean = false) {
    companion object {
        // Last line at or before pos
        fun at(lines: List<LyricLine>, posMs: Long): Int {
            var lo = 0
            var hi = lines.size - 1
            var found = -1
            while (lo <= hi) {
                val mid = (lo + hi) ushr 1
                if (lines[mid].atMs <= posMs) { found = mid; lo = mid + 1 } else hi = mid - 1
            }
            return found
        }
    }
}

// LRCLIB first, NetEase fallback, disk cache
class Lyrics(private val cacheDir: File) {
    // A skipped song never holds the next
    private val worker = Executors.newCachedThreadPool()
    private val main = Handler(Looper.getMainLooper())
    private val failedAt = ConcurrentHashMap<String, Long>()
    @Volatile private var backoffMs = 10_000L
    @Volatile private var latest = 0

    fun load(rawTitle: String, rawArtist: String, durationMs: Long, online: Boolean, done: (SongLyrics) -> Unit) {
        val (title, artist) = clean(rawTitle, rawArtist)
        val key = "$artist|$title".lowercase()
        val me = ++latest
        worker.execute {
            val got = try {
                fetch(me, key, title, artist, (durationMs / 1000.0).roundToInt(), online)
            } catch (e: Exception) {
                if (me != latest) return@execute
                Log.w(TAG, "lyrics: ${e.message}")
                if (failedAt.size > 100) failedAt.clear()
                failedAt[key] = SystemClock.elapsedRealtime()
                backoffMs = (backoffMs * 2).coerceAtMost(120_000L)
                none(key, failed = true)
            }
            main.post { done(got) }
        }
    }

    private fun none(key: String, kind: LyricKind = LyricKind.None, failed: Boolean = false) = SongLyrics(key, emptyList(), kind, failed)

    // Disk cache; used files live longest
    private fun kept(key: String, dur: Int): SongLyrics? {
        val now = System.currentTimeMillis()
        val file = File(cacheDir, hash(key) + ".lrc")
        if (file.exists()) {
            val lines = parse(file.readText())
            if (lines.isNotEmpty()) { file.setLastModified(now); return SongLyrics(key, lines, LyricKind.Synced) }
        }
        // Video cuts must not silence albums
        val miss = File(cacheDir, hash("$key|$dur") + ".none")
        if (!miss.exists()) return null
        if (now - miss.lastModified() !in 0..NONE_MS) { miss.delete(); return null }
        val kind = miss.readText().trim()
        return none(key, LyricKind.values().firstOrNull { it.name == kind } ?: LyricKind.None)
    }

    // Whole file or none
    private fun keep(key: String, ext: String, text: String) {
        val tmp = File(cacheDir, hash(key) + ".tmp")
        try {
            cacheDir.mkdirs()
            tmp.writeText(text)
            tmp.renameTo(File(cacheDir, hash(key) + ext))
        } catch (_: IOException) {
            tmp.delete()
            return
        }
        val all = cacheDir.listFiles() ?: return
        if (all.size > MAX_FILES) all.sortedBy { it.lastModified() }.take(all.size - MAX_FILES).forEach { it.delete() }
    }

    private fun fetch(me: Int, key: String, title: String, artist: String, dur: Int, online: Boolean): SongLyrics {
        kept(key, dur)?.let { return it }
        // Without a length nothing can match
        if (!online || title.isEmpty() || dur <= 0) return none(key)
        val failed = failedAt[key]
        if (failed != null && SystemClock.elapsedRealtime() - failed < backoffMs) return none(key, failed = true)
        // Fast skips never reach the network
        Thread.sleep(SKIM_MS)

        var lrc: String? = null
        var down: Exception? = null
        var kind = LyricKind.None
        val q = "track_name=" + enc(title) + if (artist.isNotEmpty()) "&artist_name=" + enc(artist) else ""
        try {
            if (artist.isNotEmpty()) {
                val exact = ask(me, "https://lrclib.net/api/get?$q&duration=$dur")
                if (exact is JSONObject) { lrc = synced(exact); if (lrc == null) kind = kindOf(exact) }
            }
            // Spotify suffixes and artist lists miss
            val short = "track_name=" + enc(base(title)) + if (artist.isNotEmpty()) "&artist_name=" + enc(lead(artist)) else ""
            for (url in listOf("https://lrclib.net/api/search?$q", "https://lrclib.net/api/search?$short", "https://lrclib.net/api/search?q=" + enc("$artist $title".trim()))) {
                if (lrc != null || kind == LyricKind.Instrumental) break
                val list = ask(me, url) as? JSONArray
                lrc = best(list, dur)
                if (lrc == null && kind == LyricKind.None) kind = near(list, dur)
            }
        } catch (e: Exception) {
            down = e
        }
        // LRCLIB busy or unsynced: NetEase
        if (lrc == null && kind != LyricKind.Instrumental) {
            try {
                lrc = netEase(me, title, artist, dur)
            } catch (e: Exception) {
                down = if (down != null) Exception("${down.message}; ${e.message}") else e
            }
        }
        // Only a real answer is remembered
        if (lrc == null && down != null) throw down
        backoffMs = 10_000L
        failedAt.remove(key)
        val lines = lrc?.let { parse(it) }.orEmpty()
        if (lrc == null || lines.isEmpty()) { keep("$key|$dur", ".none", kind.name); return none(key, kind) }
        keep(key, ".lrc", lrc)
        return SongLyrics(key, lines, LyricKind.Synced)
    }

    private fun kindOf(item: JSONObject) = when {
        item.optBoolean("instrumental") -> LyricKind.Instrumental
        !item.isNull("plainLyrics") && item.optString("plainLyrics").isNotBlank() -> LyricKind.Plain
        else -> LyricKind.None
    }

    // Same length, so the same recording
    private fun near(items: JSONArray?, dur: Int): LyricKind {
        if (items == null) return LyricKind.None
        for (i in 0 until items.length()) {
            val item = items.optJSONObject(i) ?: continue
            if (abs(item.optDouble("duration", -99.0) - dur) <= 2) kindOf(item).let { if (it != LyricKind.None) return it }
        }
        return LyricKind.None
    }

    private fun ask(me: Int, url: String): Any? {
        val (status, body) = get(me, url, longArrayOf(1000))
        if (status == 404 || status == 400) return null
        if (status !in 200..299) throw Exception("LRCLIB $status")
        val t = body.trim()
        return if (t.startsWith("[")) JSONArray(t) else JSONObject(t)
    }

    // Overload bursts pass in seconds: retry
    private fun get(me: Int, url: String, retryMs: LongArray): Pair<Int, String> {
        var i = 0
        while (true) {
            if (me != latest) throw IOException("skipped")
            val r = send(url)
            if (i >= retryMs.size || (r.first != 0 && r.first != 429 && r.first < 500)) return r
            Thread.sleep(retryMs[i++])
        }
    }

    private fun send(url: String): Pair<Int, String> {
        return try {
            val c = URL(url).openConnection() as HttpURLConnection
            c.connectTimeout = 9000
            c.readTimeout = 9000
            c.instanceFollowRedirects = false
            c.setRequestProperty("User-Agent", "Tepi Android (github.com/odlaver/tepi-android)")
            try {
                val code = c.responseCode
                val stream = if (code in 200..299) c.inputStream else c.errorStream
                val body = stream?.use { s ->
                    // Stop reading at the cap
                    val out = java.io.ByteArrayOutputStream()
                    val buf = ByteArray(16 * 1024)
                    while (out.size() < MAX_BODY) { val n = s.read(buf); if (n < 0) break; out.write(buf, 0, n) }
                    out.toString("UTF-8")
                } ?: ""
                code to body
            } finally {
                c.disconnect()
            }
        } catch (e: Exception) {
            0 to ""
        }
    }

    // Same song: artist, title, length agree
    private fun netEase(me: Int, title: String, artist: String, dur: Int): String? {
        if (artist.isEmpty()) return null
        val retry = longArrayOf(1000, 2500)
        var r = get(me, "https://music.163.com/api/search/get?s=" + enc(lead(artist) + " " + base(title)) + "&type=1&limit=10", retry)
        if (r.first !in 200..299) throw Exception("NetEase ${r.first}")
        val songs = JSONObject(r.second).optJSONObject("result")?.optJSONArray("songs") ?: return null
        val want = bare(title)
        val by = norm(artist)
        if (want.isEmpty() || by.isEmpty()) return null
        var bestGap = Double.MAX_VALUE
        var id = 0L
        for (i in 0 until songs.length()) {
            val s = songs.optJSONObject(i) ?: continue
            val gap = abs(s.optDouble("duration", 0.0) / 1000 - dur)
            if (gap > 8 || bare(s.optString("name")) != want) continue
            val artists = s.optJSONArray("artists") ?: continue
            var same = false
            for (j in 0 until artists.length()) {
                val n = norm(artists.optJSONObject(j)?.optString("name") ?: "")
                if (n.isNotEmpty() && (by.contains(n) || n.contains(by))) same = true
            }
            if (same && gap < bestGap) { bestGap = gap; id = s.optLong("id") }
        }
        if (id <= 0) return null
        r = get(me, "https://music.163.com/api/song/lyric?id=$id&lv=1", retry)
        if (r.first !in 200..299) throw Exception("NetEase ${r.first}")
        val lrc = JSONObject(r.second).optJSONObject("lrc")?.optString("lyric") ?: return null
        if (lrc.contains("纯音乐")) return null
        val sb = StringBuilder()
        for (raw in lrc.replace("\r", "").split('\n')) {
            val m = STAMP.find(raw) ?: continue
            if (CREDIT.containsMatchIn(raw.substring(m.range.last + 1).trim())) continue
            sb.append(raw).append('\n')
        }
        val out = sb.toString()
        return if (parse(out).isNotEmpty()) out else null
    }

    private fun synced(item: JSONObject): String? {
        val s = item.optString("syncedLyrics", "")
        return if (item.isNull("syncedLyrics") || s.isBlank()) null else s
    }

    // Closest duration wins; other edits drift
    private fun best(items: JSONArray?, dur: Int): String? {
        if (items == null) return null
        var best: String? = null
        var bestScore = Double.MAX_VALUE
        for (i in 0 until items.length()) {
            val item = items.optJSONObject(i) ?: continue
            val lrc = synced(item) ?: continue
            val score = abs(item.optDouble("duration", dur.toDouble()) - dur)
            if (score > 8) continue
            if (score < bestScore) { bestScore = score; best = lrc }
        }
        return best
    }

    companion object {
        private const val TAG = "Tepi"
        private const val MAX_BODY = 2 * 1024 * 1024
        private const val MAX_FILES = 300
        private const val NONE_MS = 7 * 86_400_000L
        private const val SKIM_MS = 300L
        private val STAMP = Regex("""\[(\d+):(\d+(?:[.:]\d+)?)]""")
        private val CREDIT = Regex("""^(作词|作曲|编曲|制作人|监制|混音|母带|录音|和声|吉他|贝斯|鼓|键盘|弦乐|出品|发行|词|曲)\s*[:：]""")
        private val NOISE = Regex("""official|video|audio|lyric|lirik|\bmv\b|m/v|\bhd\b|\b4k\b|visuali[sz]er|remaster|explicit|live session""", RegexOption.IGNORE_CASE)

        private fun enc(s: String) = URLEncoder.encode(s, "UTF-8").replace("+", "%20")

        fun parse(lrc: String): List<LyricLine> {
            val lines = ArrayList<LyricLine>()
            for (raw in lrc.split('\n')) {
                val ms = STAMP.findAll(raw).toList()
                if (ms.isEmpty()) continue
                val text = raw.substring(ms.last().range.last + 1).trim()
                for (m in ms) {
                    val min = m.groupValues[1].toDoubleOrNull() ?: continue
                    val sec = m.groupValues[2].replace(':', '.').toDoubleOrNull() ?: continue
                    lines.add(LyricLine(((min * 60 + sec) * 1000).toLong(), text))
                }
            }
            lines.sortBy { it.atMs }
            return lines
        }

        // Title without (feat.), [Remastered], " - Live"
        private fun base(s: String) = s.replace(Regex("""\s*[(\[][^)\]]*[)\]]"""), "").substringBefore(" - ").trim()

        private fun bare(s: String) = norm(base(s))

        // First name of "A, B & C"
        private fun lead(a: String) = a.split(Regex("""\s*(,|&|\sx\s|\sfeat\.?\s)\s*""", RegexOption.IGNORE_CASE))[0].trim()

        // Case, accents, punctuation aside
        private fun norm(s: String): String {
            val sb = StringBuilder()
            for (c in Normalizer.normalize(s, Normalizer.Form.NFD)) if (c.isLetterOrDigit()) sb.append(c.lowercaseChar())
            return sb.toString()
        }

        // YouTube-style titles into artist + title
        fun clean(rawTitle: String, rawArtist: String): Pair<String, String> {
            var t = rawTitle
            var a = rawArtist.trim()
            t = Regex("""\s*[(\[【]([^)\]】]*)[)\]】]""").replace(t) { m -> if (NOISE.containsMatchIn(m.groupValues[1])) "" else m.value }
            t = t.replace(Regex("""\s+\|.*$"""), "")
            val channel = a.isEmpty() || Regex("""(?i)(vevo|\s-\s*topic|official|records|music|channel|\btv)$|^official""").containsMatchIn(a)
            val dash = Regex("""^(.+?)\s+[-–—]\s+(.+)$""").find(t)
            if (dash != null && (channel || dash.groupValues[1].contains(a, ignoreCase = true))) {
                a = dash.groupValues[1].trim()
                t = dash.groupValues[2].trim()
            }
            a = a.replace(Regex("""(?i)\s*-\s*topic$|vevo$|^official\s*"""), "")
            t = t.replace(Regex("""(?i)\s*[(\[](ft\.?|feat\.?|featuring)\s[^)\]]*[)\]]"""), "")
            t = t.replace(Regex("""(?i)\s+(ft\.?|feat\.?|featuring)\s+.*$"""), "")
            return t.trim().trim('"', '\'', '-', ' ') to a.trim()
        }

        private fun hash(s: String): String {
            var h = -3750763034362895579L
            for (c in s) h = (h xor c.code.toLong()) * 1099511628211L
            return java.lang.Long.toHexString(h).padStart(16, '0')
        }
    }
}
