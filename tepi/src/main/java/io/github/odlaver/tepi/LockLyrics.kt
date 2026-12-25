package io.github.odlaver.tepi

import android.annotation.SuppressLint
import android.app.KeyguardManager
import android.app.WallpaperManager
import android.content.ComponentName
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.PixelFormat
import android.graphics.RectF
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.util.DisplayMetrics
import android.view.Choreographer
import android.view.Display
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow

// Large lyrics over the lock screen
@SuppressLint("ViewConstructor")
class LockLyrics(
    val access: Access,
    private val display: Display,
    private val media: Media,
    private val prefs: Prefs,
    private val verse: Verse,
    // Camera, call, or an open island panel
    private val busy: () -> Boolean,
    private val charging: () -> Boolean,
    private val crowd: Crowd,
    private val moved: () -> Unit,
) : View(access), Verse.Reader {
    private val wm = access.getSystemService(WindowManager::class.java)
    private val guard = access.getSystemService(KeyguardManager::class.java)
    private val main = Handler(Looper.getMainLooper())
    private val d = resources.displayMetrics.density
    private val real = DisplayMetrics()
    private val sheet = LyricSheet(access)
    private val latch = Latch(access) { lit() }
    private val glow = Fade(0f)
    private val lift = Fade(0f)

    // This song may show, lit or not
    var alive = false
        private set
    private var up = false
    private var covered = false
    private var resting = false
    private var pausedAt = 0L
    private var was = media.playing

    // Old lines fade before new ones
    private var stale = true
    private var toned = false

    // Room left below the notifications
    private var roomy = true
    private var shifting = false
    private var lead = 0f
    private var freshAt = 0L
    private var song: String? = null

    private val block = RectF()
    private val all = RectF()
    private var attached = false
    private val lp = WindowManager.LayoutParams(
        1, 1, WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
        WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE or
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
            WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or
            WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS or
            WindowManager.LayoutParams.FLAG_WATCH_OUTSIDE_TOUCH or
            WindowManager.LayoutParams.FLAG_HARDWARE_ACCELERATED,
        PixelFormat.TRANSLUCENT,
    ).apply {
        gravity = Gravity.TOP or Gravity.LEFT
        title = "Tepi lyrics"
        if (Build.VERSION.SDK_INT >= 30) { layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS; fitInsetsTypes = 0 }
        else if (Build.VERSION.SDK_INT >= 28) layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
        steady()
    }

    private val rested = Runnable { resting = false; update() }
    private val check = Runnable { update() }
    private val leave = Runnable { if (!up) exit() }

    init {
        importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO
        // Slow text gains nothing from 120
        if (Build.VERSION.SDK_INT >= 35) requestedFrameRate = 60f
        sheet.onReady = { sheet.line(verse.index, true); update() }
    }

    fun start() {
        if (latch.lit && !latch.locked) crowd.passed()
        access.over = { pkg, cls -> over(pkg, cls) }
        place()
        latch.start()
        verse.add(this)
        verse.pace()
        changed()
    }

    fun stop() {
        latch.stop()
        verse.remove(this)
        access.over = null
        access.hear(false)
        alive = false
        up = false
        exit()
        main.removeCallbacksAndMessages(null)
        moved()
    }

    // Size, place, or colour settings changed
    fun restyle() {
        place()
        if (attached) tone()
        update()
    }

    // Cards came or went: fade, then move
    fun crowded() {
        if (attached && glow.value > 0f) {
            val next = RectF()
            roomy = aim(next)
            shifting = next != aimed
        } else place()
        update()
    }

    // Track, play state, or cover changed
    fun changed() {
        val key = media.track?.key
        // Player buttons used, not the PIN
        if (resting && (media.playing != was || key != song)) rest(REST_MS)
        if (media.playing) pausedAt = 0L
        else if (was) {
            pausedAt = SystemClock.elapsedRealtime()
            main.removeCallbacks(check)
            main.postDelayed(check, HOLD_MS + 50)
        }
        was = media.playing
        if (key != song) { song = key; freshAt = SystemClock.elapsedRealtime() }
        if (attached && media.track?.art !== artFor) tone()
        update()
    }

    private fun lit() {
        if (!latch.lit) { covered = false; resting = false; main.removeCallbacks(rested) }
        else if (!latch.locked) crowd.passed()
        update()
    }

    // An app covered or left the lock
    private fun over(pkg: String, cls: String) {
        val now = when {
            pkg == context.packageName -> return
            // Volume and power menus: own class
            pkg == SYSTEM_UI -> if (cls.startsWith("android.")) false else return
            // Keyboards and AOD are no activities
            !covers(pkg, cls) -> return
            else -> true
        }
        if (now == covered) return
        covered = now
        update()
    }

    private fun covers(pkg: String, cls: String) = cls.endsWith("Activity") ||
        try { context.packageManager.getActivityInfo(ComponentName(pkg, cls), 0); true } catch (_: Exception) { false }

    private fun wants(): Boolean {
        val tr = media.track ?: return false
        if (!prefs.lyricsActive || !verse.synced || !prefs.music || !AppFilter.allowed(prefs, tr.pkg) || prefs.hourLeft() > 0) return false
        return media.playing || (pausedAt > 0 && SystemClock.elapsedRealtime() - pausedAt < HOLD_MS)
    }

    // Every event ends here
    fun update() {
        val wants = wants()
        val seen = latch.lit && latch.locked
        // From dark on, or Maps goes unnoticed
        access.hear((latch.locked || !latch.lit) && prefs.lyricsActive && prefs.music)
        // Turned or resized while away
        if (!attached && seen) place()
        val now = wants && !covered && !busy() && roomy
        val on = now && seen
        if (now != alive || on != up) {
            alive = now
            up = on
            verse.pace()
            if (on && !stale) sheet.line(verse.index, true)
            moved()
        }
        if (!latch.lit) { dark(); return }
        if (on) { main.removeCallbacks(leave); if (!attached && !enter()) return }
        if (!attached) return
        visibility = VISIBLE
        val show = on && !resting && !stale && !shifting && toned && sheet.ready
        if (show && glow.target == 0f && !prefs.calm) { lift.snap(RISE_DP * d); lift.to(0f, IN_MS) }
        glow.to(if (show) 1f else 0f, if (show) IN_MS else if (resting || !latch.locked) QUICK_MS else OUT_MS)
        if (prefs.calm) { glow.snap(glow.target); lift.snap(0f) }
        awake()
        kick()
    }

    // The window goes dark with the screen
    private fun dark() {
        if (!attached) return
        halt()
        glow.snap(0f)
        visibility = INVISIBLE
        keepScreenOn = false
        main.removeCallbacks(leave)
        main.postDelayed(leave, PARK_MS)
    }

    private fun enter(): Boolean {
        place()
        try { wm.addView(this, lp) } catch (_: Exception) { return false }
        attached = true
        if (stale) swap() else place()
        tone()
        return true
    }

    private fun exit() {
        main.removeCallbacks(leave)
        halt()
        glow.snap(0f)
        if (!attached) return
        attached = false
        keepScreenOn = false
        try { wm.removeView(this) } catch (_: Exception) { }
    }

    override fun reading() = up

    override fun song(s: SongLyrics?) {
        stale = true
        // Nothing on screen to fade first
        if (glow.value == 0f && attached) swap()
        update()
    }

    override fun line(i: Int, jump: Boolean) {
        if (stale) return
        sheet.still = prefs.calm
        sheet.line(i, jump || glow.target == 0f)
        kick()
    }

    override fun stage(n: Int) {
        if (stale) return
        sheet.stage(n)
        kick()
    }

    private fun swap() {
        stale = false
        sheet.song(verse.song)
        sheet.line(verse.index, true)
        // A static block could mark the panel
        val seed = Math.floorMod(song.hashCode(), 49)
        shiftX = seed % 7 * d
        shiftY = seed / 7 * d
        if (attached) place()
    }

    @SuppressLint("ClickableViewAccessibility")
    override fun onTouchEvent(e: MotionEvent): Boolean {
        if (e.actionMasked != MotionEvent.ACTION_OUTSIDE) return false
        // PIN, shade, and fingerprint come first
        freshAt = SystemClock.elapsedRealtime()
        rest(if (guard.isKeyguardSecure) PIN_MS else REST_MS)
        update()
        return true
    }

    private fun rest(ms: Long) {
        resting = true
        main.removeCallbacks(rested)
        main.postDelayed(rested, ms)
    }

    // While charging, lit for thirty minutes
    private fun awake() {
        val left = freshAt + AWAKE_MS - SystemClock.elapsedRealtime()
        val hold = up && prefs.lockAwake == "charge" && charging() && media.playing && left > 0
        if (hold != keepScreenOn) keepScreenOn = hold
        if (hold) { main.removeCallbacks(check); main.postDelayed(check, left + 50) }
    }

    override fun onConfigurationChanged(c: android.content.res.Configuration?) {
        super.onConfigurationChanged(c)
        place()
        update()
    }

    private var shiftX = 0f
    private var shiftY = 0f
    private var roof = 0f
    private val aimed = RectF()

    // Block between the cards and the sensor
    private fun aim(out: RectF): Boolean {
        @Suppress("DEPRECATION")
        display.getRealMetrics(real)
        val w = real.widthPixels.toFloat()
        val h = real.heightPixels.toFloat()
        val big = resources.configuration.smallestScreenWidthDp >= Screen.BIG_DP
        val side = if (Build.VERSION.SDK_INT >= 29) display.cutout?.safeInsetLeft?.toFloat() ?: 0f else 0f
        // Sideways, cards take the other half
        roof = if (w > h) 0f else crowd.floor(h, d)
        spot(w, h, big, d, side, prefs.lockY(w > h), { sheet.height(it) }, out, roof)
        return out.height() >= min(sheet.least, sheet.height(h))
    }

    private fun place() {
        val big = resources.configuration.smallestScreenWidthDp >= Screen.BIG_DP
        sheet.still = prefs.calm
        sheet.style(size(prefs, big), if (big) 18f else 14f, if (big || real.widthPixels > real.heightPixels) 2 else 3, prefs.lockAlign == "center", ink, true)
        roomy = aim(block)
        aimed.set(block)
        shifting = false
        val w = real.widthPixels.toFloat()
        val h = real.heightPixels.toFloat()
        block.offset(shiftX, max(-shiftY, min(0f, roof - block.top)))
        sheet.width(block.width())
        lead = sheet.lead(block.height())
        around(block, w, h, d, all)
        lp.x = all.left.toInt()
        lp.y = all.top.toInt()
        lp.width = all.width().toInt()
        lp.height = all.height().toInt()
        block.offset(-all.left, -all.top)
        all.offsetTo(0f, 0f)
        if (!attached) return
        try { wm.updateViewLayout(this, lp) } catch (_: Exception) { }
        invalidate()
    }

    // Song colours, off the main thread
    private var artFor: Bitmap? = null
    private var ink = Color.WHITE
    private var toneAt = 0

    private fun tone() {
        val art = media.track?.art
        artFor = art
        if (glow.value == 0f) toned = false
        val token = ++toneAt
        val cover = prefs.lockCover
        Thread {
            val t = Tone.of(context, if (cover) art else null)
            main.post {
                if (token != toneAt) return@post
                ink = t.ink
                sheet.shade(t.veil, t.depth)
                toned = true
                if (attached) place()
                update()
            }
        }.start()
    }

    // Frames run only while something moves
    private var ticking = false
    private var last = 0L
    private val frame = Choreographer.FrameCallback { ns -> step(ns) }

    private fun kick() {
        if (ticking || !attached || visibility != VISIBLE) return
        ticking = true
        last = 0L
        Choreographer.getInstance().postFrameCallback(frame)
    }

    private fun halt() {
        ticking = false
        Choreographer.getInstance().removeFrameCallback(frame)
    }

    private fun step(ns: Long) {
        val dt = if (last == 0L) 1f / 60f else ((ns - last) / 1e9f).coerceIn(0f, 0.05f)
        last = ns
        var moving = sheet.step(dt)
        moving = glow.step(ns) or moving
        moving = lift.step(ns) or moving
        invalidate()
        if (moving) { Choreographer.getInstance().postFrameCallback(frame); return }
        ticking = false
        if (glow.value > 0f) return
        if (stale || shifting) { if (stale) swap() else place(); update() }
        // Wait briefly for the next song
        else if (!up) { main.removeCallbacks(leave); main.postDelayed(leave, if (latch.locked && !covered) GRACE_MS else 0L) }
    }

    override fun onDraw(c: Canvas) {
        val a = glow.value
        if (a <= 0.01f) return
        c.translate(0f, lift.value)
        sheet.draw(c, block, a, lead)
    }

    // Ink and shade for this wallpaper
    class Tone(val ink: Int, val veil: Int, val depth: Float) {
        companion object {
            fun of(context: android.content.Context, art: Bitmap?): Tone {
                val hsv = art?.let { Tint.vivid(it) }
                val wall = Wall.of(context)
                // Dark ink where the clock is dark
                if (wall.pale) {
                    val veil = if (hsv == null) Color.WHITE else Color.HSVToColor(floatArrayOf(hsv[0], min(hsv[1], 0.03f), 1f))
                    val hue = if (hsv == null) Color.BLACK else Color.HSVToColor(floatArrayOf(hsv[0], min(hsv[1], 0.8f), 0.4f))
                    val ink = Tint.mix(NIGHT, hue, 0.4f)
                    return Tone(ink, veil, depth(ink, veil, wall.low))
                }
                val veil = if (hsv == null) Color.BLACK else Color.HSVToColor(floatArrayOf(hsv[0], min(hsv[1], 0.5f), 0.14f))
                val ink = if (hsv == null) Color.WHITE else {
                    val hue = Color.HSVToColor(floatArrayOf(hsv[0], min(hsv[1], 0.75f), max(hsv[2], 0.85f)))
                    Tint.readable(Tint.mix(Color.WHITE, hue, 0.2f), veil, 4.5f)
                }
                return Tone(ink, veil, depth(ink, veil, wall.high))
            }

            // Shade for 4.5:1 at the worst spot
            fun depth(ink: Int, veil: Int, wall: Float): Float {
                val l = Color.luminance(ink)
                val far = level(Color.luminance(veil))
                val need = level(if (l > 0.3f) (l + 0.05f) / 4.5f - 0.05f else (l + 0.05f) * 4.5f - 0.05f)
                if (l > 0.3f && wall <= need) return 0.34f
                if (l <= 0.3f && wall >= need) return 0.2f
                return ((wall - need) / (wall - far)).coerceIn(0.34f, 0.75f)
            }

            // Linear light to screen value
            fun level(l: Float) = if (l <= 0.0031f) l * 12.92f else 1.055f * l.pow(1 / 2.4f) - 0.055f
        }
    }

    // Darkest and brightest wallpaper colours
    private class Wall(val low: Float, val high: Float, val pale: Boolean) {
        companion object {
            fun of(context: android.content.Context): Wall {
                // Unknown wallpapers count as bright
                val unknown = Wall(0f, 1f, false)
                if (Build.VERSION.SDK_INT < 27) return unknown
                val w = try {
                    val m = WallpaperManager.getInstance(context)
                    m.getWallpaperColors(WallpaperManager.FLAG_LOCK) ?: m.getWallpaperColors(WallpaperManager.FLAG_SYSTEM)
                } catch (_: Exception) { null } ?: return unknown
                val all = listOfNotNull(w.primaryColor, w.secondaryColor, w.tertiaryColor).map { Tone.level(it.luminance()) }
                val hint = Build.VERSION.SDK_INT >= 31 && w.colorHints and android.app.WallpaperColors.HINT_SUPPORTS_DARK_TEXT != 0
                return Wall(all.min(), all.max(), hint || all.min() > 0.72f)
            }
        }
    }

    companion object {
        private const val SYSTEM_UI = "com.android.systemui"
        private const val HOLD_MS = 20_000L
        private const val REST_MS = 5000L
        private const val PIN_MS = 20_000L
        private const val PARK_MS = 30_000L
        private const val GRACE_MS = 3000L
        private const val AWAKE_MS = 30 * 60_000L
        private const val IN_MS = 260L
        private const val OUT_MS = 160L
        private const val QUICK_MS = 120L
        private const val RISE_DP = 12f
        private const val VEIL_DP = 52f
        private val NIGHT = Color.rgb(18, 19, 24)
        private const val WIDEST_DP = 640f
        private val SMALL = floatArrayOf(20f, 24f, 30f)
        private val LARGE = floatArrayOf(26f, 32f, 40f)

        fun size(p: Prefs, big: Boolean) = (if (big) LARGE else SMALL)[p.lockSize]

        // Under the clock, above the fingerprint sensor
        fun spot(w: Float, h: Float, big: Boolean, d: Float, inset: Float, y: Int, tall: (Float) -> Float, out: RectF, roof: Float = 0f) {
            val wide = w > h
            val side = (if (big) 44f else 28f) * d
            val bw = min(if (wide) w * 0.44f - inset else w - side * 2, WIDEST_DP * d)
            val left = if (wide) inset + side else (w - bw) / 2
            val bh = tall(h * if (big) 0.34f else 0.30f)
            val high = max(h * (if (wide && !big) 0.48f else 0.30f), roof) + bh
            val low = h * if (wide) (if (big) 0.82f else 0.86f) else if (big) 0.76f else if (roof > 0f && Oem.family == Oem.Family.Xiaomi) 0.80f else 0.74f
            // Too little room: shorter, not over cards
            val base = if (roof > 0f && high > low) low else high + (max(high, low) - high) * y / 100f
            out.set(left, max(base - bh, min(roof, base)), left + bw, base)
        }

        // Shades reach past the text block
        fun around(block: RectF, w: Float, h: Float, d: Float, out: RectF) {
            val far = VEIL_DP * d
            out.set(0f, max(0f, block.top - far), if (w > h) min(w, block.right + far * 1.5f) else w, min(h, block.bottom + far))
        }
    }
}
