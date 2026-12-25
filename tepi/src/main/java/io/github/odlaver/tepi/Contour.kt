package io.github.odlaver.tepi

import android.graphics.Path
import kotlin.math.PI
import kotlin.math.acos
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin
import kotlin.math.tan

// Receives an outline; usually a Path
interface Pen {
    fun move(x: Float, y: Float)
    fun line(x: Float, y: Float)
    fun cubic(x1: Float, y1: Float, x2: Float, y2: Float, x: Float, y: Float)
    fun close()
}

class PathPen(private val p: Path) : Pen {
    override fun move(x: Float, y: Float) = p.moveTo(x, y)
    override fun line(x: Float, y: Float) = p.lineTo(x, y)
    override fun cubic(x1: Float, y1: Float, x2: Float, y2: Float, x: Float, y: Float) = p.cubicTo(x1, y1, x2, y2, x, y)
    override fun close() = p.close()
}

// Radii and reaches of one outline
class Form {
    // No shoulders: a plain rounded box
    var plain = false
    var sy = 0f
    var top = 0f
    var body = 0f
    var fl = 0f
    var fr = 0f
    var el = 0f
    var er = 0f
    var eb = 0f
}

// Neck, fillets, and body in one line
object Contour {
    // Quarter circle as one cubic
    private const val K = 0.5522848f
    // Reach of a smooth corner, in radii
    private const val REACH = 1.28f

    private val form = Form()

    fun fit(f: Form, l: Float, t: Float, r: Float, b: Float, nl: Float, nr: Float, split: Float, rt: Float, rb: Float, fillet: Float, smooth: Boolean) {
        val sy = split.coerceIn(t, max(t, b))
        val dl = nl - l
        val dr = r - nr
        val up = sy - t
        val tall = b - sy
        f.sy = sy
        f.plain = dl + dr < 1f || up < 1f || tall < 1f
        if (f.plain) return
        val body = min(rb, min(r - l, tall) / 2)
        f.body = body
        f.fl = bend(fillet, dl - body, up)
        f.fr = bend(fillet, dr - body, up)
        f.top = min(min(rt, (nr - nl) / 2), up - max(f.fl, f.fr))
        val half = tall / 2
        f.el = reach(body, min(dl - f.fl, half), smooth)
        f.er = reach(body, min(dr - f.fr, half), smooth)
        f.eb = reach(body, min((r - l) / 2, half), smooth)
    }

    fun outline(p: Pen, l: Float, t: Float, r: Float, b: Float, nl: Float, nr: Float, split: Float, rt: Float, rb: Float, fillet: Float, smooth: Boolean) {
        fit(form, l, t, r, b, nl, nr, split, rt, rb, fillet, smooth)
        if (form.plain) { round(p, l, t, r, b, rt, false); return }
        val dl = nl - l
        val dr = r - nr
        val sy = form.sy; val top = form.top; val body = form.body
        val fl = form.fl; val fr = form.fr
        val el = form.el; val er = form.er; val eb = form.eb
        p.move(nl + top, t)
        p.line(nr - top, t)
        corner(p, nr, t, 1f, 0f, 0f, 1f, top, top)
        when {
            dr < 1f -> p.line(r, sy)
            dr < body -> { p.line(nr, sy + sink(body, dr)); arc(p, r - body, sy + body, body, -turn(body, dr), 0f) }
            else -> {
                p.line(nr, sy - fr)
                if (fr > 0f) p.cubic(nr, sy - fr + K * fr, nr + fr - K * fr, sy, nr + fr, sy)
                p.line(r - er, sy)
                corner(p, r, sy, 1f, 0f, 0f, 1f, body, er)
            }
        }
        p.line(r, b - eb)
        corner(p, r, b, 0f, 1f, -1f, 0f, body, eb)
        p.line(l + eb, b)
        corner(p, l, b, -1f, 0f, 0f, -1f, body, eb)
        when {
            dl < 1f -> p.line(l, sy)
            dl < body -> { p.line(l, sy + body); arc(p, l + body, sy + body, body, PI.toFloat(), PI.toFloat() + turn(body, dl)) }
            else -> {
                p.line(l, sy + el)
                corner(p, l, sy, 0f, -1f, 1f, 0f, body, el)
                p.line(nl - fl, sy)
                if (fl > 0f) p.cubic(nl - fl + K * fl, sy, nl, sy - fl + K * fl, nl, sy - fl)
            }
        }
        p.line(nl, t + top)
        corner(p, nl, t, 0f, -1f, 1f, 0f, top, top)
        p.close()
    }

    fun round(p: Pen, l: Float, t: Float, r: Float, b: Float, radius: Float, smooth: Boolean) {
        if (r <= l || b <= t) return
        val half = min(r - l, b - t) / 2
        val rr = max(0f, min(radius, half))
        val e = reach(rr, half, smooth)
        p.move(l + e, t)
        p.line(r - e, t)
        corner(p, r, t, 1f, 0f, 0f, 1f, rr, e)
        p.line(r, b - e)
        corner(p, r, b, 0f, 1f, -1f, 0f, rr, e)
        p.line(l + e, b)
        corner(p, l, b, -1f, 0f, 0f, -1f, rr, e)
        p.line(l, t + e)
        corner(p, l, t, 0f, -1f, 1f, 0f, rr, e)
        p.close()
    }

    private fun bend(want: Float, room: Float, up: Float): Float {
        val f = min(want, min(room, up / 2))
        return if (f < 1f) 0f else f
    }

    fun reach(r: Float, room: Float, smooth: Boolean) = if (smooth) min(r * REACH, max(r, room)) else r

    // Same midpoint as the circle, longer run-in
    private fun corner(p: Pen, cx: Float, cy: Float, ax: Float, ay: Float, bx: Float, by: Float, r: Float, e: Float) {
        if (e <= 0f) return
        val h = (4f * e - 2.3431458f * r) / 3f
        val g = e - h
        p.cubic(cx - ax * g, cy - ay * g, cx + bx * g, cy + by * g, cx + bx * e, cy + by * e)
    }

    // Narrow shoulder: neck meets the corner arc
    private fun turn(r: Float, d: Float) = acos(((r - d) / r).coerceIn(-1f, 1f))
    private fun sink(r: Float, d: Float) = r - r * sin(turn(r, d))

    private fun arc(p: Pen, cx: Float, cy: Float, r: Float, from: Float, to: Float) {
        val k = 4f / 3f * tan((to - from) / 4f) * r
        val c0 = cos(from); val s0 = sin(from)
        val c1 = cos(to); val s1 = sin(to)
        p.cubic(cx + r * c0 - k * s0, cy + r * s0 + k * c0, cx + r * c1 + k * s1, cy + r * s1 - k * c1, cx + r * c1, cy + r * s1)
    }
}
