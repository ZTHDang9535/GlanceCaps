package io.github.odlaver.tepi

import android.graphics.Bitmap
import android.graphics.Color
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

// Colour from covers, kept readable
object Tint {
    // Most vivid cover colour; null when grey
    fun vivid(art: Bitmap): FloatArray? {
        val hsv = FloatArray(3)
        val best = FloatArray(3)
        var top = 0f
        try {
            if (art.isRecycled) return null
            val small = Bitmap.createScaledBitmap(art, 16, 16, true)
            for (y in 0 until 16) for (x in 0 until 16) {
                Color.colorToHSV(small.getPixel(x, y), hsv)
                val score = hsv[1] * (1f - abs(hsv[2] - 0.7f))
                if (score > top) { top = score; hsv.copyInto(best) }
            }
            if (small !== art) small.recycle()
        } catch (_: Exception) { return null }
        return if (top < 0.12f) null else best
    }

    // WCAG contrast ratio between two colours
    fun contrast(a: Int, b: Int): Float {
        val la = Color.luminance(a) + 0.05f
        val lb = Color.luminance(b) + 0.05f
        return max(la, lb) / min(la, lb)
    }

    // Shift brightness until it is readable
    fun readable(c: Int, on: Int, need: Float = 3f): Int {
        val hsv = FloatArray(3).also { Color.colorToHSV(c, it) }
        val up = Color.luminance(on) < 0.18f
        repeat(30) {
            val now = Color.HSVToColor(hsv)
            if (contrast(now, on) >= need) return now
            if (up) { if (hsv[2] < 1f) hsv[2] = min(1f, hsv[2] + 0.05f) else hsv[1] = max(0f, hsv[1] - 0.05f) }
            else hsv[2] = max(0f, hsv[2] - 0.05f)
        }
        return Color.HSVToColor(hsv)
    }

    // Alpha travels too
    fun blend(a: Int, b: Int, k: Float) = Color.argb(
        (Color.alpha(a) + (Color.alpha(b) - Color.alpha(a)) * k).toInt(),
        (Color.red(a) + (Color.red(b) - Color.red(a)) * k).toInt(),
        (Color.green(a) + (Color.green(b) - Color.green(a)) * k).toInt(),
        (Color.blue(a) + (Color.blue(b) - Color.blue(a)) * k).toInt(),
    )

    fun mix(a: Int, b: Int, k: Float) = Color.rgb(
        (Color.red(a) + (Color.red(b) - Color.red(a)) * k).toInt(),
        (Color.green(a) + (Color.green(b) - Color.green(a)) * k).toInt(),
        (Color.blue(a) + (Color.blue(b) - Color.blue(a)) * k).toInt(),
    )
}
