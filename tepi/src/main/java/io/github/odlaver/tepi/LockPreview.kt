package io.github.odlaver.tepi

import android.annotation.SuppressLint
import android.app.Activity
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Outline
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Typeface
import android.util.DisplayMetrics
import android.view.View
import android.view.ViewOutlineProvider
import kotlin.math.max
import kotlin.math.min

// Real lyric layout on a sample lock
@SuppressLint("ViewConstructor")
class LockPreview(page: Activity, private val prefs: Prefs, private val art: Bitmap?) : View(page) {
    private val d = resources.displayMetrics.density
    private val big = resources.configuration.smallestScreenWidthDp >= Screen.BIG_DP
    private val sheet = LyricSheet(page).apply { still = true }
    private val block = RectF()
    private val clock = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.WHITE; textAlign = Paint.Align.CENTER; typeface = Typeface.DEFAULT }
    private val time = Words.time(System.currentTimeMillis())
    private var wall = WALL
    private val w: Float
    private val h: Float

    init {
        val m = DisplayMetrics()
        @Suppress("DEPRECATION")
        page.windowManager.defaultDisplay.getRealMetrics(m)
        w = m.widthPixels.toFloat()
        h = m.heightPixels.toFloat()
        clipToOutline = true
        outlineProvider = object : ViewOutlineProvider() {
            override fun getOutline(v: View, o: Outline) = o.setRoundRect(0, 0, v.width, v.height, 18 * d)
        }
        contentDescription = page.getString(R.string.lock_preview)
        sheet.onReady = { sheet.line(1, true); invalidate() }
        fit()
        sheet.song(SongLyrics("", listOf(R.string.sample1, R.string.sample2, R.string.sample3, R.string.sample4).map { LyricLine(0L, page.getString(it)) }, LyricKind.Synced))
    }

    // Reads every setting again
    fun fit() {
        val tone = LockLyrics.Tone.of(context, if (prefs.lockCover) art else null)
        sheet.shade(tone.veil, tone.depth)
        // Dark ink belongs to pale wallpapers
        val pale = Color.luminance(tone.ink) < 0.3f
        wall = if (pale) PALE else WALL
        clock.color = if (pale) tone.ink else Color.WHITE
        sheet.style(LockLyrics.size(prefs, big), if (big) 18f else 14f, if (big || w > h) 2 else 3, prefs.lockAlign == "center", tone.ink, true)
        LockLyrics.spot(w, h, big, d, 0f, prefs.lockY(w > h), { sheet.height(it) }, block)
        sheet.width(block.width())
        invalidate()
    }

    override fun onMeasure(widthSpec: Int, heightSpec: Int) {
        val room = MeasureSpec.getSize(widthSpec).toFloat()
        val k = min(room / w, TALL_DP * d / h)
        setMeasuredDimension((w * k).toInt(), (h * k).toInt())
    }

    override fun onDraw(c: Canvas) {
        c.scale(width / w, width / w)
        c.drawColor(wall)
        clock.textSize = max(56f * d, min(h * 0.085f, w * 0.2f))
        c.drawText(time, w / 2, h * 0.2f, clock)
        sheet.draw(c, block, 1f)
    }

    private companion object {
        const val TALL_DP = 300f

        // Mid grey: neither light nor dark wallpaper
        val WALL = Color.rgb(98, 98, 104)
        val PALE = Color.rgb(226, 226, 230)
    }
}
