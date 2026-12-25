package io.github.odlaver.tepi

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.DashPathEffect
import android.graphics.LinearGradient
import android.graphics.Outline
import android.graphics.Paint
import android.graphics.Shader
import android.view.View
import android.view.ViewOutlineProvider

// Finger and island, one gesture each
@SuppressLint("ViewConstructor")
class GestureShot(context: Context, private val kind: String) : View(context) {
    private val d = resources.displayMetrics.density
    private val night = Wall.night(context)
    private val tip = if (night) Color.WHITE else Color.rgb(12, 12, 14)
    private val p = Paint(Paint.ANTI_ALIAS_FLAG)
    private val line = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeCap = Paint.Cap.ROUND }

    init {
        clipToOutline = true
        outlineProvider = object : ViewOutlineProvider() {
            override fun getOutline(v: View, o: Outline) = o.setRoundRect(0, 0, v.width, v.height, 16 * d)
        }
        importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO
    }

    override fun onDraw(c: Canvas) {
        c.drawColor(Wall.back(night))
        // Drawn for 96 units of height
        val k = height / 96f
        val cx = width / (2 * k)
        c.save()
        c.scale(k, k)
        when (kind) {
            TAP -> {
                island(c, cx, 35f, 26f)
                line.shader = null
                for (i in 1..2) { line.color = tone(150 - 55 * i); line.strokeWidth = 1.6f; c.drawCircle(cx, 36f, 13f + 7 * i, line) }
                finger(c, cx, 36f)
            }
            DOWN -> {
                dashed(c, cx, 62f, 62f)
                island(c, cx, 35f, 26f)
                trail(c, cx, 24f, cx, 58f)
                finger(c, cx, 58f)
            }
            UP -> {
                island(c, cx, 62f, 54f)
                trail(c, cx, 84f, cx, 50f)
                finger(c, cx, 50f)
            }
            HOLD -> {
                island(c, cx, 35f, 26f)
                p.color = Color.BLACK
                for (i in -1..1) c.drawCircle(cx + i * 30, 74f, 9f, p)
                line.shader = null
                line.color = tip
                line.strokeWidth = 2.4f
                c.drawArc(cx - 19, 17f, cx + 19, 55f, -90f, 270f, false, line)
                finger(c, cx, 36f)
            }
            SIDE -> {
                island(c, cx, 52f, 26f)
                p.color = tone(120)
                for (i in -1..1) c.drawCircle(cx + i * 11, 74f, if (i == 1) 3.6f else 2.4f, p)
                trail(c, cx - 34, 36f, cx + 26, 36f)
                finger(c, cx + 26, 36f)
            }
            else -> {
                // Quick Settings tile with Tepi's eyes
                p.color = Color.BLACK
                c.drawRoundRect(cx - 46, 24f, cx + 46, 66f, 14f, 14f, p)
                p.color = Color.WHITE
                for (i in 0..1) c.drawRoundRect(cx - 32 + i * 13, 36f, cx - 25 + i * 13, 54f, 3.5f, 3.5f, p)
                finger(c, cx + 24, 52f)
            }
        }
        c.restore()
    }

    private fun tone(a: Int) = Color.argb(a, Color.red(tip), Color.green(tip), Color.blue(tip))

    private fun island(c: Canvas, cx: Float, half: Float, tall: Float) {
        p.color = Color.BLACK
        val r = minOf(tall / 2, 18f)
        c.drawRoundRect(cx - half, 9f, cx + half, 9 + tall, r, r, p)
        p.color = Color.rgb(44, 44, 52)
        c.drawCircle(cx, 22f, 5f, p)
    }

    // Where the panel will be
    private fun dashed(c: Canvas, cx: Float, half: Float, tall: Float) {
        line.shader = null
        line.color = tone(140)
        line.strokeWidth = 1.6f
        line.pathEffect = DashPathEffect(floatArrayOf(4f, 5f), 0f)
        c.drawRoundRect(cx - half, 9f, cx + half, 9 + tall, 18f, 18f, line)
        line.pathEffect = null
    }

    // Fades out behind the finger
    private fun trail(c: Canvas, x: Float, y: Float, toX: Float, toY: Float) {
        line.strokeWidth = 16f
        line.color = tip
        line.shader = LinearGradient(x, y, toX, toY, tone(0), tone(120), Shader.TileMode.CLAMP)
        c.drawLine(x, y, toX, toY, line)
    }

    private fun finger(c: Canvas, x: Float, y: Float) {
        p.color = if (night) Color.rgb(12, 12, 14) else Color.WHITE
        c.drawCircle(x, y, 12.5f, p)
        p.color = tip
        c.drawCircle(x, y, 10.5f, p)
    }

    companion object {
        const val TAP = "tap"
        const val DOWN = "down"
        const val UP = "up"
        const val HOLD = "hold"
        const val SIDE = "side"
        const val TILE = "tile"
    }
}
