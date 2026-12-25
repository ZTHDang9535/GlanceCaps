package io.github.odlaver.tepi

import android.os.Handler
import android.os.Looper
import android.os.SystemClock

// Current song's lyrics, shared by every view
class Verse(private val media: Media, private val lyrics: Lyrics, private val prefs: Prefs) {
    interface Reader {
        // Someone can see the lines right now
        fun reading(): Boolean
        fun song(s: SongLyrics?)
        fun line(i: Int, jump: Boolean)
        fun stage(n: Int) = Unit
    }

    private val main = Handler(Looper.getMainLooper())
    private val readers = ArrayList<Reader>()
    private val clock = LyricClock({ media.positionMs() }, { media.speed }, { r, ms -> main.postDelayed(r, ms) }, { main.removeCallbacks(it) })
    private var key: String? = null
    private var askedAt = 0L
    private var askedNet = false

    var song: SongLyrics? = null
        private set
    val index get() = clock.index
    val stage get() = clock.stage
    val synced get() = song?.kind == LyricKind.Synced
    val playing get() = media.playing && media.track != null
    val art get() = media.track?.art

    init {
        clock.onLine = { i, jump -> for (r in readers.toTypedArray()) if (r.reading()) r.line(i, jump) }
        clock.onStage = { n -> for (r in readers.toTypedArray()) if (r.reading()) r.stage(n) }
    }

    fun add(r: Reader) { if (r !in readers) readers.add(r) }

    fun remove(r: Reader) {
        readers.remove(r)
        pace()
    }

    fun text(i: Int = index): String? = song?.lines?.getOrNull(i)?.text

    // Track, play state, or settings changed
    fun sync() {
        val tr = media.track
        // Titles nobody reads stay on the phone
        val k = if (tr != null && prefs.lyricsActive && prefs.music && AppFilter.allowed(prefs, tr.pkg)) tr.key else null
        // Retry once online, or just allowed
        val s = song
        val retry = k != null && s != null && !synced && ((s.failed && SystemClock.elapsedRealtime() - askedAt > RETRY_MS) || (prefs.lyricsOnline && !askedNet))
        if (k != key || retry) {
            key = k
            give(null)
            if (tr != null && k != null) {
                askedAt = SystemClock.elapsedRealtime()
                askedNet = prefs.lyricsOnline
                lyrics.load(tr.title, tr.artist, tr.durationMs, prefs.lyricsOnline) { got -> if (key == k) { give(got); pace() } }
            }
        }
        pace()
    }

    private fun give(s: SongLyrics?) {
        // Readers get the song before lines
        clock.set(null)
        song = s
        for (r in readers.toTypedArray()) r.song(s)
        clock.set(s)
    }

    // Runs only while someone reads
    fun pace() = clock.playing(media.playing && Power.screenOn && readers.any { it.reading() })

    fun stop() {
        key = null
        give(null)
        clock.playing(false)
    }

    private companion object {
        const val RETRY_MS = 30_000L
    }
}
