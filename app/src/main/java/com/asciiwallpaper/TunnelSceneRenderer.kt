package com.asciiwallpaper

import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.ln
import kotlin.math.min
import kotlin.math.sin

/**
 * Vertical infinite tunnel.
 *
 * Rectangles are stretched to the viewport's own aspect ratio (so a portrait
 * phone gets tall tunnel walls instead of a square box), and travel continuously
 * outward from the centre to the edges. Each ring's rotation is tied to its
 * depth, so while the whole tunnel spins every ring also turns and grows as it
 * approaches the viewer — the "walking through it" effect.
 *
 * The renderer keeps a single reusable [Path]; the ring geometry is closed-form
 * and allocates nothing per frame.
 */
class TunnelSceneRenderer {
    private companion object {
        const val RING_COUNT = 42
        const val INNER_SCALE = 0.028f
        const val OUTER_SCALE = 3.4f
        const val INNER_ALPHA = 0.22f
        const val TWIST_TOTAL_DEGREES = 210f
    }

    private val linePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
        strokeJoin = Paint.Join.ROUND
    }
    private val path = Path()

    fun draw(
        canvas: Canvas,
        width: Int,
        height: Int,
        timeSeconds: Float,
        spinDegrees: Float,
        travelPhase: Float,
        lineWidthScale: Float
    ) {
        if (width <= 1 || height <= 1) return
        val w = width.toFloat()
        val h = height.toFloat()
        val cx = w * 0.5f
        val cy = h * 0.5f
        val minDim = min(w, h)
        val baseWidth = maxOf(1.25f, minDim * 0.0060f) * lineWidthScale

        // Stretch the tunnel to the current viewport aspect ratio. The old
        // implementation clamped this to 1.55, which collapsed portrait phones
        // into a small square in the middle of the screen.
        val baseHalfW = w * 0.44f
        val baseHalfH = h * 0.44f

        val logGrowth = ln(OUTER_SCALE / INNER_SCALE)
        val twistSpan = TWIST_TOTAL_DEGREES * PI.toFloat() / 180f
        val spinRadians = spinDegrees * PI.toFloat() / 180f
        var phase = travelPhase % 1f
        if (phase < 0f) phase += 1f
        val invCount = 1f / RING_COUNT

        for (ring in 0 until RING_COUNT) {
            var t = phase + ring * invCount
            if (t >= 1f) t -= 1f
            val scale = INNER_SCALE * exp(t * logGrowth)
            val halfW = baseHalfW * scale
            val halfH = baseHalfH * scale
            if (halfW < 0.35f || halfH < 0.35f) continue

            // Each ring adds a little extra twist over the global spin as it
            // moves towards the viewer, so the tunnel rotates while expanding.
            val angle = spinRadians + t * twistSpan
            val cosA = cos(angle)
            val sinA = sin(angle)
            val x0 = cx + halfW * cosA - halfH * sinA
            val y0 = cy + halfW * sinA + halfH * cosA
            val x1 = cx - halfW * cosA - halfH * sinA
            val y1 = cy - halfW * sinA + halfH * cosA
            val x2 = cx - halfW * cosA + halfH * sinA
            val y2 = cy - halfW * sinA - halfH * cosA
            val x3 = cx + halfW * cosA + halfH * sinA
            val y3 = cy + halfW * sinA - halfH * cosA

            // Skip rings that already passed completely outside the viewport.
            val minX = minOf(x0, x1, x2, x3)
            val maxX = maxOf(x0, x1, x2, x3)
            val minY = minOf(y0, y1, y2, y3)
            val maxY = maxOf(y0, y1, y2, y3)
            if (minX > w || maxX < 0f || minY > h || maxY < 0f) continue

            path.rewind()
            path.moveTo(x0, y0)
            path.lineTo(x1, y1)
            path.lineTo(x2, y2)
            path.lineTo(x3, y3)
            path.close()

            val fade = INNER_ALPHA + (1f - INNER_ALPHA) * t
            linePaint.color = Color.argb((fade * 255f).toInt().coerceIn(0, 255), 255, 255, 255)
            linePaint.strokeWidth = baseWidth * (0.55f + 0.95f * t)
            canvas.drawPath(path, linePaint)
        }
    }
}
