package io.github.odlaver.tepi.scene

import android.content.Intent
import android.graphics.Canvas
import android.graphics.RectF
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import io.github.odlaver.tepi.AppFilter
import io.github.odlaver.tepi.Beat
import io.github.odlaver.tepi.Icon
import io.github.odlaver.tepi.LyricSheet
import io.github.odlaver.tepi.Media
import io.github.odlaver.tepi.Pace
import io.github.odlaver.tepi.Prefs
import io.github.odlaver.tepi.R
import io.github.odlaver.tepi.SongLyrics
import io.github.odlaver.tepi.Spring
import io.github.odlaver.tepi.Verse
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin

// Song pill, lyric row, and player
class MusicScene(host: Host, private val media: Media, private val prefs: Prefs, private val verse: Verse) : Scene(host), Verse.Reader {
    override val id = "music"
    override val priority = 40

    // Lyrics shown elsewhere: stay small
    var aside: () -> Boolean = { false }

    private val main = Handler(Looper.getMainLooper())
    private var key: String? = null
    private var was = false
    private var pausedAt = 0L
    private var dismissed: String? = null
    private var shown = false
    private val gone = Runnable { host.refresh() }

    private var line = ""
    private var old = ""
    private val turn = Spring(1f, 0.004f, 260f, 32f)
    private val level = Spring(0f, 0.004f, 160f, 26f)
    private var sheet: LyricSheet? = null

    private val tmp = RectF()
    private val hitOpen = RectF()
    private val hitPrev = RectF()
    private val hitPlay = RectF()
    private val hitNext = RectF()
    private val hitBar = RectF()
    private val hitInfo = RectF()

    init { verse.add(this) }

    fun release() {
        verse.remove(this)
        main.removeCallbacks(gone)
        sheet = null
    }

    fun changed() {
        val tr = media.track
        if (tr != null && prefs.str("music.pkg", "") != tr.pkg) prefs.set("music.pkg", tr.pkg)
        // Accent follows the cover
        if (ui.coverArt !== tr?.art) { ui.coverArt = tr?.art; host.restyle() }
        if (tr?.key != key) { key = tr?.key; stir() }
        if (tr?.key != dismissed) dismissed = null
        // The player caught up with the finger
        if (abs(media.positionMs() - held) < 2000) heldTill = 0L
        if (media.playing) {
            pausedAt = 0
            main.removeCallbacks(gone)
            if (!was) stir()
            was = true
        } else if (was) {
            pausedAt = SystemClock.elapsedRealtime()
            was = false
            main.removeCallbacks(gone)
            main.postDelayed(gone, PAUSED_MS + 50)
        }
        host.refresh()
    }

    override fun live(): Boolean {
        val tr = media.track ?: return false
        if (tr.key == dismissed || !prefs.music || !AppFilter.allowed(prefs, tr.pkg)) return false
        return media.playing || (pausedAt > 0 && SystemClock.elapsedRealtime() - pausedAt < PAUSED_MS)
    }

    // Has a track at all, for Home
    fun present() = media.track != null

    override fun tab() = prefs.music
    override fun keepOpen() = true

    override fun dismiss() { dismissed = media.track?.key }

    override fun seen(on: Boolean) {
        shown = on
        // Clock first, or a stale line flashes
        verse.pace()
        if (on) { catchUp(); stir() } else { sheet = null; pulling = false }
    }

    override fun sized() {
        verse.pace()
        if (!small) { catchUp(); stir() }
    }

    override fun touched() = stir()

    // Lyrics
    override fun reading() = shown && !small && prefs.lyricsActive && !aside()

    override fun song(s: SongLyrics?) {
        catchUp()
        if (shown) host.refresh()
    }

    // Gaps keep the row in place
    private fun words(i: Int) = verse.text(i)?.ifEmpty { GAP }.orEmpty()

    override fun line(i: Int, jump: Boolean) {
        old = if (jump) "" else line
        line = words(i)
        turn.snap(if (prefs.calm) 1f else 0f)
        turn.target = 1f
        sheet?.line(i, jump)
        host.refresh()
    }

    override fun stage(n: Int) {
        val s = sheet
        s?.stage(n)
        if (s != null || last(verse.song)) host.refresh()
    }

    // Catch up with lines shown elsewhere
    fun recall() { if (words(verse.index) != line) catchUp() }

    private fun catchUp() {
        line = words(verse.index)
        old = ""
        turn.snap(1f)
        sheet?.let { it.song(verse.song); it.line(verse.index, true) }
    }

    private fun worded() = prefs.lyricsActive && verse.synced

    // One width per song
    private var spanOf: SongLyrics? = null
    private var span = 0f
    override fun rowWidth(): Float {
        val s = verse.song
        if (s == null || s.lines.isEmpty() || line.isEmpty() || aside() || sung(s)) return 0f
        if (s !== spanOf) {
            spanOf = s
            span = s.lines.maxOf { ui.lyric.measureText(it.text) } + ui.dp(40f)
        }
        return span
    }

    // Past the last words
    private fun sung(s: SongLyrics) = last(s) && (verse.stage > 0 || s.lines.last().text.isEmpty())
    private fun last(s: SongLyrics?) = s != null && verse.index == s.lines.size - 1

    override fun drawRow(c: Canvas, r: RectF, a: Float) = roll(c, r.centerX(), r.centerY(), r.width() - ui.s24, a)

    // Old line leaves before the new
    private fun roll(c: Canvas, cx: Float, cy: Float, w: Float, a: Float) {
        val k = turn.value.coerceIn(0f, 1f)
        val out = 1f - k / SWAP
        val into = (k - SWAP) / (1f - SWAP)
        val shift = ui.dp(6f)
        if (out > 0f && old.isNotEmpty()) ui.centered(c, old, ui.lyric, cx, cy - shift * (1 - out), w, a * out)
        if (into > 0f && line.isNotEmpty()) ui.centered(c, line, ui.lyric, cx, cy + shift * (1 - into), w, a * into)
    }

    // Bars move for a moment, then rest
    private var stirAt = 0L
    private var stirEnd = 0L

    private fun stir() {
        if (!media.playing || prefs.musicBars != "short" || prefs.calm) return
        val now = SystemClock.uptimeMillis()
        if (now >= stirEnd + EASE_MS) stirAt = now
        stirEnd = now + STIR_MS
    }

    private fun sway(): Float {
        if (aside() || prefs.calm) return 0f
        if (prefs.musicBars == "always") return 1f
        val now = SystemClock.uptimeMillis()
        val k = min((now - stirAt) / 250f, (stirEnd + EASE_MS - now) / EASE_MS.toFloat()).coerceIn(0f, 1f)
        return k * k * (3 - 2 * k)
    }

    override fun pace(panel: Boolean) = when {
        !media.playing || small -> Pace.Still
        panel -> Pace.Second
        prefs.musicBars == "always" && sway() > 0f || SystemClock.uptimeMillis() < stirEnd + EASE_MS && !aside() -> Pace.Frame
        else -> Pace.Still
    }

    override fun due(panel: Boolean) = (Beat.up(position()) / max(0.25f, media.speed)).toLong()

    // Always on: half the frames, still smooth
    override val gapMs get() = if (prefs.musicBars == "always") 33L else 16L

    override fun step(dt: Float): Boolean {
        level.target = if (media.playing) 1f else 0f
        var moving = level.step(dt)
        moving = turn.step(dt) or moving
        sheet?.let { moving = it.step(dt) or moving }
        return moving
    }

    override fun drawCompact(c: Canvas, left: RectF, right: RectF, a: Float) {
        if (media.track == null) return
        if (!flying && hero(false, left, tmp)) drawHero(c, tmp, a)
        val s = min(right.height(), ui.dp(22f))
        bars(c, right.right - s / 2, right.centerY(), s * 0.8f, a)
    }

    // Follow play state, not audio
    private fun bars(c: Canvas, cx: Float, cy: Float, maxH: Float, a: Float) {
        val w = ui.dp(2.6f)
        val gap = ui.dp(2.4f)
        val total = w * 4 + gap * 3
        val secs = (SystemClock.uptimeMillis() % 1_000_000L) / 1000f
        val on = level.value.coerceIn(0f, 1f)
        val move = sway()
        for (i in 0 until 4) {
            val wave = if (move > 0f) 0.5f + 0.25f * sin(secs * (5.1f + i * 1.7f) + i * 1.3f) + 0.25f * sin(secs * (8.3f - i) + i * 2.1f) else 0f
            val h = maxH * (0.2f + 0.8f * on * (REST[i] + (wave - REST[i]) * move)).coerceIn(0.2f, 1f)
            val x = cx - total / 2 + i * (w + gap)
            tmp.set(x, cy - h / 2, x + w, cy + h / 2)
            ui.fill(c, tmp, w / 2, ui.accent, a)
        }
    }

    override fun drawBubble(c: Canvas, r: RectF, a: Float) {
        val tr = media.track ?: return
        tmp.set(r)
        tmp.inset(r.width() * 0.18f, r.height() * 0.18f)
        ui.art(c, tr.art, tmp, a, 0.5f)
    }

    // Cover
    override fun hero(panel: Boolean, zone: RectF, out: RectF): Boolean {
        if (media.track == null) return false
        val s = if (!panel) min(zone.height(), ui.dp(22f)) else if (wide(zone.width())) ui.dp(BIG_ART) else ui.dp(48f)
        val y = if (panel) zone.top else zone.centerY() - s / 2
        out.set(zone.left, y, zone.left + s, y + s)
        return true
    }

    override fun drawHero(c: Canvas, at: RectF, a: Float) =
        ui.art(c, media.track?.art, at, a, min(0.24f, ui.dp(14f) / max(1f, at.width())))

    // Lyrics beside the player if room
    private fun wide(w: Float) = w >= ui.dp(WIDE_DP) - 1f && media.track != null && worded()

    override fun panelWidth(max: Float) = if (wide(max - ui.pad * 2)) max else super.panelWidth(max)

    override fun panelHeight(w: Float) = when {
        media.track == null -> ui.dp(18f) + ui.s12 + ui.dp(36f) + ui.s12 + ui.btnH
        wide(w) -> ui.dp(BIG_ART)
        else -> ui.dp(134f) + if (worded()) ui.dp(46f) else 0f
    }

    override fun drawPanel(c: Canvas, r: RectF, a: Float) {
        val tr = media.track
        if (tr == null) { idle(c, r, a); return }
        hitOpen.setEmpty()
        val big = wide(r.width())
        hero(true, r, tmp)
        if (!flying) drawHero(c, tmp, a)
        val x0 = r.left + tmp.width() + if (big) ui.s16 else ui.s12
        if (big) {
            val x1 = x0 + (r.width() * 0.34f).coerceIn(ui.dp(180f), ui.dp(230f))
            ui.text(c, tr.title, ui.heading, x0, r.top + ui.dp(18f), x1 - x0, a)
            if (tr.artist.isNotEmpty()) ui.text(c, tr.artist, ui.body, x0, r.top + ui.dp(37f), x1 - x0, a)
            hitInfo.set(r.left, r.top, x1, r.top + ui.dp(44f))
            bar(c, tr.durationMs, x0, x1, r.top + ui.dp(54f), a)
            buttons(c, (x0 + x1) / 2, r.top + ui.dp(BIG_ART - 22f), ui.dp(60f), a)
            tmp.set(x1 + ui.s24, r.top - ui.s4, r.right, r.top + ui.dp(BIG_ART + 4f))
            sheet(tmp.width()).draw(c, tmp, a)
            return
        }
        hitInfo.set(r.left, r.top, r.right, tmp.bottom)
        ui.text(c, tr.title, ui.title, x0, r.top + ui.dp(20f), r.right - x0, a)
        if (tr.artist.isNotEmpty()) ui.text(c, tr.artist, ui.body, x0, r.top + ui.dp(38f), r.right - x0, a)
        bar(c, tr.durationMs, r.left, r.right, r.top + ui.dp(64f), a)
        buttons(c, r.centerX(), r.top + ui.dp(112f), ui.dp(64f), a)
        if (!worded()) return
        val y = r.top + ui.dp(151f)
        if (line.isEmpty()) ui.centered(c, GAP, ui.lyric, r.centerX(), y, r.width(), a) else roll(c, r.centerX(), y, r.width(), a)
        val next = verse.text(verse.index + 1)
        if (!next.isNullOrEmpty()) ui.centered(c, next, ui.body, r.centerX(), y + ui.dp(19f), r.width(), a)
    }

    // Nothing playing: one way to start
    private fun idle(c: Canvas, r: RectF, a: Float) {
        ui.icon(c, Icon.Music, r.left + ui.dp(9f), r.top + ui.dp(9f), ui.dp(16f), ui.sub, a)
        ui.text(c, host.ctx.getString(R.string.music), ui.label, r.left + ui.dp(26f), ui.baseline(ui.label, r.top + ui.dp(9f)), r.width(), a)
        val y = r.top + ui.dp(18f) + ui.s12
        ui.text(c, host.ctx.getString(R.string.music_idle), ui.body, r.left, y + ui.dp(16f), r.width(), a)
        hitOpen.set(r.left, y + ui.dp(36f) + ui.s12, r.right, y + ui.dp(36f) + ui.s12 + ui.btnH)
        ui.button(c, hitOpen, host.ctx.getString(R.string.open_player), a, true, Icon.Play)
    }

    private fun bar(c: Canvas, dur: Long, x0: Float, x1: Float, y: Float, a: Float) {
        val thick = ui.dp(if (pulling) 6f else 4f)
        val mid = y + ui.dp(2f)
        tmp.set(x0, mid - thick / 2, x1, mid + thick / 2)
        ui.fill(c, tmp, thick / 2, ui.fillStrong, a)
        hitBar.set(x0, mid - ui.dp(22f), x1, mid + ui.dp(20f))
        if (dur <= 0) return
        val pos = position()
        tmp.right = x0 + (x1 - x0) * (pos.toFloat() / dur).coerceIn(0f, 1f)
        ui.fill(c, tmp, thick / 2, ui.accent, a)
        if (pulling) ui.dot(c, tmp.right, mid, ui.dp(7f), ui.accent, a)
        ui.text(c, ui.clock(pos), ui.small, x0, y + ui.dp(18f), ui.dp(60f), a)
        ui.textEnd(c, ui.clock(dur), ui.small, x1, y + ui.dp(18f), a)
    }

    private fun buttons(c: Canvas, cx: Float, cy: Float, gap: Float, a: Float) {
        val hit = ui.dp(24f)
        hitPrev.set(cx - gap - hit, cy - hit, cx - gap + hit, cy + hit)
        hitPlay.set(cx - hit, cy - hit, cx + hit, cy + hit)
        hitNext.set(cx + gap - hit, cy - hit, cx + gap + hit, cy + hit)
        ui.icon(c, Icon.Prev, cx - gap, cy, ui.dp(22f), ui.ink, a)
        ui.icon(c, if (media.playing) Icon.Pause else Icon.Play, cx, cy, ui.dp(28f), ui.ink, a)
        ui.icon(c, Icon.Next, cx + gap, cy, ui.dp(22f), ui.ink, a)
    }

    private fun sheet(w: Float): LyricSheet {
        val s = sheet ?: LyricSheet(host.ctx).also {
            sheet = it
            it.onReady = { host.refresh() }
            it.song(verse.song)
            it.line(verse.index, true)
        }
        s.still = prefs.calm
        s.style(17f, 9f, 2, false, ui.ink, false)
        s.width(w)
        return s
    }

    // Slider: the finger leads, the player follows
    private var pulling = false
    private var held = 0L
    private var heldTill = 0L
    private var notch = -1

    private fun position() = if (pulling || SystemClock.uptimeMillis() < heldTill) held else media.positionMs()

    private fun at(x: Float): Long {
        val dur = media.track?.durationMs ?: 0L
        return (dur * ((x - hitBar.left) / max(1f, hitBar.width())).coerceIn(0f, 1f)).toLong()
    }

    override fun grab(x: Float, y: Float): Boolean {
        if ((media.track?.durationMs ?: 0L) <= 0L || !hitBar.contains(x, y)) return false
        pulling = true
        notch = -1
        drag(x)
        return true
    }

    override fun drag(x: Float) {
        held = at(x)
        val n = (held * STEPS / max(1L, media.track?.durationMs ?: 1L)).toInt()
        if (notch >= 0 && n != notch) host.tick()
        notch = n
    }

    override fun drop(keep: Boolean) {
        if (!pulling) return
        pulling = false
        if (keep) seek(held)
    }

    private fun seek(ms: Long) {
        held = ms
        heldTill = SystemClock.uptimeMillis() + HOLD_MS
        media.seek(ms)
    }

    override fun tap(x: Float, y: Float): Boolean {
        if (media.track == null) {
            if (!ui.hit(hitOpen, x, y)) return false
            val last = prefs.str("music.pkg", "")
            val i = (if (last.isNotEmpty()) host.ctx.packageManager.getLaunchIntentForPackage(last) else null)
                ?: Intent.makeMainSelectorActivity(Intent.ACTION_MAIN, Intent.CATEGORY_APP_MUSIC)
            host.open(i)
            host.collapse()
            return true
        }
        when {
            hitPlay.contains(x, y) -> media.toggle()
            hitPrev.contains(x, y) -> media.prev()
            hitNext.contains(x, y) -> media.next()
            hitBar.contains(x, y) && (media.track?.durationMs ?: 0L) > 0L -> seek(at(x))
            hitInfo.contains(x, y) -> media.track?.pkg?.let { pkg ->
                host.ctx.packageManager.getLaunchIntentForPackage(pkg)?.let { host.open(it); host.collapse() }
            }
            else -> return false
        }
        host.haptic()
        return true
    }

    override fun describe(): String {
        val tr = media.track ?: return ""
        return host.ctx.getString(R.string.cd_music, tr.title, tr.artist)
    }

    private companion object {
        const val GAP = "♪"
        const val PAUSED_MS = 20_000L
        const val STIR_MS = 6000L
        const val EASE_MS = 600L
        const val HOLD_MS = 800L
        const val STEPS = 20
        const val SWAP = 0.4f
        const val WIDE_DP = 520f
        const val BIG_ART = 132f
        val REST = floatArrayOf(0.35f, 0.8f, 0.55f, 0.25f)
    }
}

// Song row on Home, with progress ring
class MusicRow(private val host: Host, private val music: MusicScene, private val media: Media) : HomeRow {
    private val ui get() = host.ui
    private val tmp = RectF()
    private val hitPlay = RectF()

    override val lead get() = true
    override fun visible() = music.present()
    override fun height(w: Float) = ui.dp(38f)
    override fun pace() = if (media.playing) Pace.Second else Pace.Still
    override fun due() = (Beat.up(media.positionMs()) / max(0.25f, media.speed)).toLong()

    override fun draw(c: Canvas, r: RectF, a: Float) {
        val tr = media.track ?: return
        val s = r.height()
        tmp.set(r.left, r.top, r.left + s, r.bottom)
        ui.art(c, tr.art, tmp, a)
        val tx = r.left + s + ui.s12
        val btn = ui.dp(38f)
        val tw = r.right - btn - ui.s8 - tx
        ui.text(c, tr.title, ui.label, tx, r.top + ui.dp(15f), tw, a)
        ui.text(c, tr.artist, ui.body, tx, r.top + ui.dp(32f), tw, a)
        hitPlay.set(r.right - btn, r.centerY() - btn / 2, r.right, r.centerY() + btn / 2)
        if (tr.durationMs > 0) ui.ring(c, hitPlay.centerX(), hitPlay.centerY(), ui.dp(17f), ui.dp(2f), media.positionMs().toFloat() / tr.durationMs, a)
        ui.icon(c, if (media.playing) Icon.Pause else Icon.Play, hitPlay.centerX(), hitPlay.centerY(), ui.dp(18f), ui.ink, a)
    }

    override fun tap(x: Float, y: Float): Boolean {
        if (ui.hit(hitPlay, x, y)) { media.toggle(); host.haptic() } else host.expand(music)
        return true
    }
}
