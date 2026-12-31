package com.asciiwallpaper

import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import java.util.Random
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.min
import kotlin.math.sin

/**
 * Curved upward bubble streams. Bubbles rise along a gentle swaying spiral,
 * pop near the top edge and are respawned at the bottom. The smallest and
 * largest bubbles differ by exactly 35 percent, as in the original design.
 */
class BubbleSceneRenderer {
    private companion object {
        const val MAX_BUBBLES = 64
        val TAU = PI.toFloat() * 2f
    }

    private val random = Random(0xB0BB1E5L)
    private val baseX = FloatArray(MAX_BUBBLES)
    private val phase = FloatArray(MAX_BUBBLES)
    private val cycleSeconds = FloatArray(MAX_BUBBLES)
    private val swaySpeed = FloatArray(MAX_BUBBLES)
    private val swayAmount = FloatArray(MAX_BUBBLES)
    private val sizeSeed = FloatArray(MAX_BUBBLES)
    private val popChance = FloatArray(MAX_BUBBLES)
    private val wobble = FloatArray(MAX_BUBBLES)

    private val ringPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
    }
    private val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
    }
    private val arcRect = RectF()

    init {
        for (i in 0 until MAX_BUBBLES) {
            baseX[i] = 0.06f + random.nextFloat() * 0.88f
            phase[i] = random.nextFloat()
            cycleSeconds[i] = 10f + random.nextFloat() * 9f
            swaySpeed[i] = 0.5f + random.nextFloat() * 1.6f
            swayAmount[i] = 0.02f + random.nextFloat() * 0.06f
            sizeSeed[i] = random.nextFloat()
            popChance[i] = random.nextFloat()
            wobble[i] = random.nextFloat() * TAU
        }
    }

    fun draw(
        canvas: Canvas,
        width: Int,
        height: Int,
        timeSeconds: Float,
        bubbleIntensity: Int
    ) {
        if (width <= 1 || height <= 1) return
        val minDim = min(width, height).toFloat()
        val intensity = bubbleIntensity.coerceIn(
            WallpaperSettings.MIN_BUBBLE_INTENSITY,
            WallpaperSettings.MAX_BUBBLE_INTENSITY
        )
        val count = (8f + (intensity - 20f) * 56f / 80f).toInt()
            .coerceIn(8, MAX_BUBBLES)
        val time = timeSeconds.coerceAtLeast(0f)

        canvas.drawColor(Color.BLACK)
        for (i in 0 until count) {
            val cycle = cycleSeconds[i]
            val local = ((time + phase[i] * cycle) % cycle) / cycle
            val x = baseX[i] * width +
                sin(time * swaySpeed[i] + wobble[i]) * swayAmount[i] * width +
                sin(time * 0.37f + phase[i] * TAU) * width * 0.012f
            val y = height * (1.08f - local * 1.18f)
            val radius = minDim * 0.047f * (1f + sizeSeed[i] * 0.35f)

            if (local > 0.865f && popChance[i] > 0.56f) {
                drawPop(canvas, x, y, radius, local)
                continue
            }

            val fade = if (local > 0.93f) {
                ((1f - local) / 0.07f).coerceIn(0.18f, 1f)
            } else {
                1f
            }
            drawBubble(canvas, x, y, radius, time, i, fade)
            drawTrail(canvas, x, y, width, height, radius, time, i, fade)
        }
    }

    private fun drawBubble(
        canvas: Canvas,
        x: Float,
        y: Float,
        radius: Float,
        time: Float,
        index: Int,
        fade: Float
    ) {
        fillPaint.color = Color.argb((16 * fade).toInt(), 235, 235, 235)
        canvas.drawCircle(x, y, radius * 1.8f, fillPaint)

        ringPaint.strokeWidth = (radius * 0.085f).coerceAtLeast(0.8f)
        ringPaint.color = Color.argb((180 * fade).toInt(), 245, 245, 245)
        canvas.drawCircle(x, y, radius, ringPaint)

        ringPaint.strokeWidth = (radius * 0.04f).coerceAtLeast(0.6f)
        ringPaint.color = Color.argb((105 * fade).toInt(), 220, 220, 220)
        canvas.drawCircle(x, y, radius * 0.76f, ringPaint)

        val highlightSize = radius * 0.28f
        arcRect.set(
            x - radius * 0.58f - highlightSize,
            y - radius * 0.58f - highlightSize,
            x - radius * 0.58f + highlightSize,
            y - radius * 0.58f + highlightSize
        )
        ringPaint.strokeWidth = (radius * 0.10f).coerceAtLeast(0.8f)
        ringPaint.color = Color.argb((225 * fade).toInt(), 255, 255, 255)
        canvas.drawArc(
            arcRect,
            210f + sin(time * 0.8f + index),
            110f,
            false,
            ringPaint
        )

        fillPaint.color = Color.argb((70 * fade).toInt(), 255, 255, 255)
        canvas.drawCircle(
            x + radius * 0.20f,
            y + radius * 0.18f,
            radius * 0.075f,
            fillPaint
        )
    }

    private fun drawTrail(
        canvas: Canvas,
        x: Float,
        y: Float,
        width: Int,
        height: Int,
        radius: Float,
        time: Float,
        index: Int,
        fade: Float
    ) {
        val sway = sin(time * 0.9f + phase[index] * TAU)
        for (step in 1..3) {
            val trailY = y + radius * (1.4f + step * 0.9f)
            val trailX = x - sway * radius * 0.35f * step +
                sin(time * 0.7f + index + step * 0.8f) * radius * 0.18f
            if (trailY > height * 1.02f) continue
            fillPaint.color = Color.argb(
                ((55 - step * 12) * fade).toInt().coerceAtLeast(8),
                235,
                235,
                235
            )
            canvas.drawCircle(
                trailX.coerceIn(0f, width.toFloat()),
                trailY,
                (radius * (0.09f - step * 0.015f)).coerceAtLeast(0.6f),
                fillPaint
            )
        }
    }

    private fun drawPop(
        canvas: Canvas,
        x: Float,
        y: Float,
        radius: Float,
        local: Float
    ) {
        val progress = ((local - 0.865f) / 0.135f).coerceIn(0f, 1f)
        val ringRadius = radius * (1f + progress * 1.9f)
        val alpha = ((1f - progress) * 210f).toInt().coerceIn(0, 210)
        ringPaint.strokeWidth = (radius * 0.08f * (1f - progress * 0.4f))
            .coerceAtLeast(0.7f)
        ringPaint.color = Color.argb(alpha, 255, 255, 255)
        canvas.drawCircle(x, y, ringRadius, ringPaint)
        for (i in 0 until 6) {
            val angle = i * TAU / 6f + progress * 0.8f
            val inner = ringRadius * 0.72f
            val outer = ringRadius * (1.05f + 0.30f * progress)
            canvas.drawLine(
                x + cos(angle) * inner,
                y + sin(angle) * inner,
                x + cos(angle) * outer,
                y + sin(angle) * outer,
                ringPaint
            )
        }
    }
}
