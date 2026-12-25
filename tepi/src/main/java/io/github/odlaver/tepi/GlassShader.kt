package io.github.odlaver.tepi

import android.annotation.TargetApi
import android.graphics.Bitmap
import android.graphics.BitmapShader
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.RuntimeShader
import android.graphics.Shader
import kotlin.math.ln
import kotlin.math.max
import kotlin.math.min

// The whole island in one draw
@TargetApi(33)
class GlassShader {
    private val sh = RuntimeShader(CODE)
    private val paint = Paint().apply { shader = sh; isDither = true }
    private val form = Form()
    private var far = 0f

    init {
        cover(null)
        bubble(0f, 0f, 0f)
        art(0f, 0f, 0f, 0f, 0f, 1f)
        light(1f, 0f, 1f, 0f)
        sweep(0f, 1f, 0f)
        edges(0f, 0f, 0f)
        lid(-1e5f, 1f, 1f)
        sh.setFloatUniform("bend", 0f, 0f)
    }

    fun tones(high: Int, low: Int, base: Int) {
        tone("high", high)
        tone("low", low)
        tone("base", base)
        tone("glow", base)
    }

    fun accent(c: Int) = tone("glow", c)

    private fun tone(name: String, c: Int) = sh.setFloatUniform(name, Color.red(c) / 255f, Color.green(c) / 255f, Color.blue(c) / 255f)

    // Alpha and premultiplied grey of four stops
    fun rim(a: FloatArray, grey: FloatArray) {
        sh.setFloatUniform("rimA", a[0], a[1], a[2], a[3])
        sh.setFloatUniform("rimG", grey[0], grey[1], grey[2], grey[3])
    }

    fun lines(rim: Float, glow: Float, inset: Float, lip: Float) = sh.setFloatUniform("line", rim, glow, inset, lip)

    fun cover(b: Bitmap?) {
        val from = b ?: Bitmap.createBitmap(1, 1, Bitmap.Config.ARGB_8888)
        sh.setInputShader("cover", BitmapShader(from, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP).apply { filterMode = BitmapShader.FILTER_MODE_LINEAR })
    }

    // Same arguments as Contour.outline
    fun outline(l: Float, t: Float, r: Float, b: Float, nl: Float, nr: Float, split: Float, rt: Float, rb: Float, fillet: Float, smooth: Boolean) {
        Contour.fit(form, l, t, r, b, nl, nr, split, rt, rb, fillet, smooth)
        if (form.plain) {
            val rr = max(0f, min(rt, min(r - l, b - t) / 2))
            shape(nl, nr, t, 0f, rr, rr, rr, 0f, rr, PLAIN)
            return
        }
        shape(nl, nr, form.sy, form.top, form.el, form.er, form.eb, 0f, form.body, NECK)
        sh.setFloatUniform("bend", form.fl, form.fr)
    }

    // Pill at the camera, card below
    fun card(l: Float, r: Float, b: Float, nl: Float, nr: Float, t: Float, pill: Float, rt: Float, top: Float, rb: Float, smooth: Boolean) {
        val half = min(r - l, b - top) / 2
        val rr = max(0f, min(rb, half))
        val e = Contour.reach(rr, half, smooth)
        shape(nl, nr, top, max(0f, min(rt, min(nr - nl, pill - t) / 2)), e, e, e, pill, rr, CARD)
    }

    private fun shape(nl: Float, nr: Float, top: Float, corner: Float, el: Float, er: Float, eb: Float, pill: Float, r: Float, kind: Float) {
        sh.setFloatUniform("neck", nl, nr, top, corner)
        sh.setFloatUniform("reach", el, er, eb, pill)
        sh.setFloatUniform("power", power(el, r), power(er, r), power(eb, r), kind)
    }

    fun bubble(x: Float, y: Float, r: Float) {
        far = x + r
        sh.setFloatUniform("ball", x, y, if (r > 0f) r else -1e5f)
    }

    fun art(x: Float, y: Float, scale: Float, half: Float, top: Float, tall: Float) {
        sh.setFloatUniform("art", x, y, scale, half)
        sh.setFloatUniform("veil", top, max(1f, tall))
    }

    // Denser above this line
    fun lid(y: Float, tall: Float, a: Float) = sh.setFloatUniform("lid", y, max(1f, tall), a)

    // Heights and strengths of the two lights
    fun light(sheen: Float, a: Float, bounce: Float, b: Float) = sh.setFloatUniform("light", max(1f, sheen), a, max(1f, bounce), b)

    fun sweep(x: Float, band: Float, a: Float) = sh.setFloatUniform("beam", x, max(1f, band), a)

    fun edges(rim: Float, glow: Float, lip: Float) = sh.setFloatUniform("edge", rim, glow, lip)

    fun draw(c: Canvas, now: RectF, body: Float, cover: Float, pool: Float) {
        sh.setFloatUniform("box", now.left, now.top, now.right, now.bottom)
        sh.setFloatUniform("part", body, cover, pool)
        c.drawRect(now.left - PAD, now.top - PAD, max(now.right, far) + PAD, now.bottom + PAD, paint)
    }

    // Shares its midpoint with the circle
    private fun power(e: Float, r: Float) = if (e <= r + 0.01f) 2f else ln(2f) / ln(e / (e - 0.29289323f * r))

    private companion object {
        const val PAD = 4f
        const val PLAIN = 0f
        const val NECK = 1f
        const val CARD = 2f

        const val CODE = """
uniform shader cover;
uniform float4 box;
uniform float4 neck;
uniform float4 reach;
uniform float4 power;
uniform float2 bend;
uniform float3 ball;
uniform float4 art;
uniform float2 veil;
uniform float4 light;
uniform float3 beam;
uniform float4 line;
uniform float3 edge;
uniform float4 rimA;
uniform float4 rimG;
uniform float3 part;
uniform float3 lid;
uniform float3 high;
uniform float3 low;
uniform float3 base;
uniform float3 glow;

// Two sides meeting in a rounded corner
float corner(float a, float b, float e, float n) {
    float2 q = float2(a, b) + e;
    if (q.x <= 0.0 || q.y <= 0.0) return max(a, b);
    float2 g = pow(q, float2(n - 1.0));
    float s = dot(g, q);
    float len = pow(s, 1.0 / n);
    return (len - e) * s / (len * length(g));
}

// Distance to the edge, negative inside
float outline(float2 p) {
    float dx = max(box.x - p.x, p.x - box.z);
    float foot = corner(dx, p.y - box.w, reach.z, power.z);
    bool west = p.x < 0.5 * (box.x + box.z);
    float d = max(foot, corner(dx, neck.z - p.y, west ? reach.x : reach.y, west ? power.x : power.y));
    if (power.w > 0.5) {
        float side = max(neck.x - p.x, p.x - neck.y);
        float pill = corner(side, box.y - p.y, neck.w, 2.0);
        if (power.w > 1.5) {
            d = min(d, max(pill, corner(side, p.y - reach.w, neck.w, 2.0)));
        } else {
            west = p.x < 0.5 * (neck.x + neck.y);
            float f = west ? bend.x : bend.y;
            float2 c = float2(west ? neck.x - f : neck.y + f, neck.z - f);
            bool bent = f > 0.0 && p.y > c.y && (west ? p.x > c.x : p.x < c.x);
            d = bent ? max(f - distance(p, c), foot) : min(d, max(pill, foot));
        }
    }
    return min(d, distance(p, ball.xy) - ball.z);
}

half4 over(half4 under, half3 tone, float a) {
    return half4(tone * half(a), half(a)) + under * half(1.0 - a);
}

half4 tint(half4 under, float2 ink) {
    return half4(half3(half(ink.y)), half(ink.x)) + under * half(1.0 - ink.x);
}

half4 main(float2 p) {
    float d = outline(p);
    if (d > line.x + 1.0) return half4(0.0);
    float inside = clamp(0.5 - d, 0.0, 1.0);
    float down = clamp((p.y - box.y) / max(1.0, box.w - box.y), 0.0, 1.0);
    half4 o = half4(half3(mix(high, low, down)), 1.0) * half(mix(lid.z, part.x, clamp((p.y - lid.x) / lid.y, 0.0, 1.0)));
    if (part.y > 0.0) {
        o = over(o, cover.eval((p - art.xy) * art.z + art.w).rgb, part.y);
        o = over(o, half3(base), part.y * mix(1.0, 0.72, clamp((p.y - veil.x) / veil.y, 0.0, 1.0)));
    }
    if (part.z > 0.0) o = over(o, half3(glow), part.z * clamp((down - 0.66) / 0.34, 0.0, 1.0));
    float sheen = light.y * (1.0 - clamp((p.y - box.y) / light.x, 0.0, 1.0));
    float bounce = light.w * clamp((p.y - box.w) / light.z + 1.0, 0.0, 1.0);
    float along = dot((p - float2(beam.x, box.y)) / beam.y, float2(0.8909, 0.3118));
    float sweep = beam.z * max(0.0, 1.0 - abs(along * 2.0 - 1.0));
    o = over(o, half3(1.0), 1.0 - (1.0 - sheen) * (1.0 - bounce) * (1.0 - sweep)) * half(inside);
    if (d < -line.y - 1.0 && d < -line.z - line.w - 1.0) return o;
    // Light along the edge
    float2 at = (p - box.xy) / max(float2(1.0), box.zw - box.xy);
    float t = clamp((at.x + at.y) * 0.5, 0.0, 1.0);
    float2 ink = t < 0.32 ? mix(float2(rimA.x, rimG.x), float2(rimA.y, rimG.y), t / 0.32)
        : t < 0.7 ? mix(float2(rimA.y, rimG.y), float2(rimA.z, rimG.z), (t - 0.32) / 0.38)
        : mix(float2(rimA.z, rimG.z), float2(rimA.w, rimG.w), (t - 0.7) / 0.3);
    o = tint(o, ink * edge.y * clamp(0.5 + line.y + d, 0.0, 1.0) * inside);
    o = tint(o, ink * edge.x * clamp(0.5 + line.x - abs(d), 0.0, 1.0));
    return over(o, half3(1.0), edge.z * clamp(0.5 + line.w - abs(d + line.z), 0.0, 1.0));
}
"""
    }
}
