package com.qasas

import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RadialGradient
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.Typeface
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin

fun ca(rgb: Int, a: Float): Int = ((a.coerceIn(0f, 1f) * 255).toInt() shl 24) or (rgb and 0xFFFFFF)

/** One drawing routine used by BOTH the live preview and the MP4 exporter. */
class OrnamentRenderer(private val typeface: Typeface) {
    private val fill = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
    private val line = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeCap = Paint.Cap.ROUND }
    private val text = Paint(Paint.ANTI_ALIAS_FLAG).apply { textAlign = Paint.Align.CENTER }
    private val path = Path()
    private val oval = RectF()
    private var bgKey = ""
    private var bg: Shader? = null

    private fun star(c: Canvas, r: Float, k: Float, rot: Float, n: Int, p: Paint) {
        path.reset()
        for (i in 0 until n * 2) {
            val rr = if (i % 2 == 1) r * k else r
            val a = rot + i * PI.toFloat() / n
            val x = cos(a) * rr
            val y = sin(a) * rr
            if (i == 0) path.moveTo(x, y) else path.lineTo(x, y)
        }
        path.close()
        c.drawPath(path, p)
    }

    fun draw(
        c: Canvas, w: Float, h: Float, sec: Float,
        bIn: Float, mIn: Float, hIn: Float,
        spec: FloatArray?, specOff: Int,
        title: String, subtitle: String, shape: Shape, pal: Palette,
        alpha: Float = 1f, outro: String? = null, outroAlpha: Float = 0f
    ) {
        val b = bIn.coerceIn(0f, 1.5f); val m = mIn.coerceIn(0f, 1.5f); val hi = hIn.coerceIn(0f, 1.5f)
        val t = sec * 0.48f
        val cx = w / 2f
        val cy = h * 0.46f
        val key = "$w$h${pal.name}"
        if (key != bgKey) {
            bg = RadialGradient(cx, cy, max(w, h) * 0.7f, pal.center, pal.edge, Shader.TileMode.CLAMP)
            bgKey = key
        }
        fill.shader = bg
        c.drawRect(0f, 0f, w, h, fill)
        fill.shader = null

        val layered = alpha < 0.999f
        if (layered) c.saveLayerAlpha(0f, 0f, w, h, (alpha * 255).toInt())

        val r = min(w, h * 0.75f) * 0.4f
        val n = shape.n
        c.save()
        c.translate(cx, cy)

        // radial rays driven by the spectrum
        line.strokeWidth = r * 0.02f
        for (i in 0 until 48) {
            val a = i / 48f * 2f * PI.toFloat() + t
            val v = spec?.get(specOff + i) ?: 0.15f
            val r1 = r * 1.08f
            val r2 = r1 + r * 0.04f + v * r * 0.28f
            line.color = ca(Brand.GOLD, 0.35f + v * 0.65f)
            c.drawLine(cos(a) * r1, sin(a) * r1, cos(a) * r2, sin(a) * r2, line)
        }

        // stars: bass scales the outer + inner, mid scales the middle
        line.strokeWidth = r * 0.011f
        line.color = Brand.GOLD
        star(c, r * (1f + b * 0.25f), 0.62f, t * 0.5f, n, line)
        fill.color = ca(Brand.GOLD, 0.1f + m * 0.3f)
        star(c, r * 0.82f * (1f + m * 0.3f), 0.7f, -t * 0.7f, n, fill)
        line.color = Brand.GOLD
        star(c, r * 0.82f * (1f + m * 0.3f), 0.7f, -t * 0.7f, n, line)
        line.color = Brand.CREAM
        star(c, r * 0.58f * (1f + b * 0.4f), 0.5f, t * 0.9f, n, line)

        // petals: high frequencies
        val rx = r * 0.16f * (1f + hi * 0.8f)
        for (i in 0 until n * 2) {
            c.save()
            c.rotate(((i * PI / n) + t * 0.3).toFloat() * 180f / PI.toFloat())
            line.color = ca(Brand.GOLD, 0.4f + hi * 0.6f)
            oval.set(r * 0.36f - rx, -r * 0.05f, r * 0.36f + rx, r * 0.05f)
            c.drawOval(oval, line)
            c.restore()
        }

        // center glow
        val gr = r * 0.22f * (1f + b)
        fill.shader = RadialGradient(0f, 0f, gr, ca(0xFFFFF0BE.toInt(), 0.95f), ca(Brand.GOLD, 0f), Shader.TileMode.CLAMP)
        c.drawCircle(0f, 0f, gr, fill)
        fill.shader = null
        c.restore()

        // title + subtitle
        text.typeface = typeface
        var size = min(w * 0.09f, h * 0.07f)
        text.textSize = size
        val mw = text.measureText(title)
        val maxW = w * 0.88f
        if (mw > maxW) size *= maxW / mw
        size *= 1f + b * 0.08f
        text.textSize = size
        text.color = Brand.CREAM
        text.setShadowLayer(size * 0.3f, 0f, 0f, ca(Brand.GOLD, 0.5f))
        c.drawText(title, cx, h * 0.16f, text)
        text.clearShadowLayer()
        text.textSize = size * 0.42f
        text.color = Brand.GOLD
        c.drawText(subtitle, cx, h * 0.16f - size * 1.05f, text)

        if (layered) c.restore()

        if (outro != null && outroAlpha > 0f) {
            text.textSize = min(w * 0.06f, h * 0.04f)
            text.color = ca(Brand.GOLD, outroAlpha)
            c.drawText(outro, cx, h * 0.9f, text)
        }
    }
}
