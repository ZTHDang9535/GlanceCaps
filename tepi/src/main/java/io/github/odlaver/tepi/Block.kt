package io.github.odlaver.tepi

import android.text.Layout
import android.text.StaticLayout
import android.text.TextPaint
import android.text.TextUtils

// Wrapped text, laid out when it changes
class Block(private val max: Int) {
    private var made: StaticLayout? = null
    private var text: CharSequence = ""
    private var paint: TextPaint? = null
    private var width = 0
    private var size = 0f

    fun of(s: CharSequence, p: TextPaint, w: Int): StaticLayout {
        val at = w.coerceAtLeast(1)
        made?.let { if (paint === p && width == at && size == p.textSize && text == s) return it }
        text = s
        paint = p
        width = at
        size = p.textSize
        return StaticLayout.Builder.obtain(s, 0, s.length, p, at)
            .setAlignment(Layout.Alignment.ALIGN_NORMAL)
            .setIncludePad(false)
            .setMaxLines(max)
            .setEllipsize(TextUtils.TruncateAt.END)
            .build().also { made = it }
    }
}
