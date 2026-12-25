package io.github.odlaver.tepi.scene

import android.graphics.Canvas
import android.graphics.RectF

// Island body behind the text field
class WriteScene(host: Host, private val fade: (Float) -> Unit) : Scene(host) {
    override val id = "write"
    var tall = 0f

    override fun live() = false
    override fun keepOpen() = true
    override fun drawCompact(c: Canvas, left: RectF, right: RectF, a: Float) {}
    override fun panelHeight(w: Float) = tall
    override fun drawPanel(c: Canvas, r: RectF, a: Float) = fade(a)
}
