package com.asciiwallpaper

import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import java.util.Random
import kotlin.math.sin
import kotlin.math.min

/**
 * Animated aquarium: water surface, sand, a small house, swaying seaweed,
 * four recognisable fish and rising bubbles. It is drawn as vector primitives
 * into the small offscreen scene, then the existing ASCII filter turns it into
 * monospace characters.
 */
class AquariumSceneRenderer {
    private data class Fish(
        val baseY: Float,
        val speed: Float,
        val phase: Float,
        val scale: Float,
        val direction: Float,
        val wobble: Float
    )

    private val fish = arrayOf(
        Fish(0.54f, 0.024f, 0.46f, 1.34f, 1f, 0.8f),
        Fish(0.37f, 0.026f, 0.22f, 0.92f, -1f, 1.3f),
        Fish(0.66f, 0.041f, 0.38f, 0.72f, 1f, 1.7f),
        Fish(0.27f, 0.020f, 0.86f, 0.62f, -1f, 2.2f)
    )
    private val random = Random(0xA9A1A11L)
    private val bubbleSeed = FloatArray(18) { random.nextFloat() }
    private val bubblePhase = FloatArray(18) { random.nextFloat() }
    private val bubbleSize = FloatArray(18) { 0.35f + random.nextFloat() * 0.7f }

    private val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
    }
    private val strokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
        strokeJoin = Paint.Join.ROUND
    }
    private val path = Path()
    private val rect = RectF()

    fun draw(
        canvas: Canvas,
        width: Int,
        height: Int,
        timeSeconds: Float
    ) {
        if (width <= 1 || height <= 1) return
        val minDim = min(width, height).toFloat()
        val time = timeSeconds.coerceAtLeast(0f)
        val waterBottom = height * 0.82f

        canvas.drawColor(Color.rgb(3, 8, 13))
        drawWaterSurface(canvas, width, height, time)
        drawSand(canvas, width, height, waterBottom, minDim)
        drawHouse(canvas, width, waterBottom, minDim, time)
        drawPlants(canvas, width, height, waterBottom, minDim, time)
        drawFish(canvas, width, height, minDim, time)
        drawBubbles(canvas, width, waterBottom, minDim, time)
    }

    private fun drawWaterSurface(canvas: Canvas, width: Int, height: Int, time: Float) {
        strokePaint.strokeWidth = (height * 0.0018f).coerceAtLeast(0.7f)
        for (line in 0 until 6) {
            strokePaint.color = Color.argb(42 - line * 6, 130, 130, 130)
            path.reset()
            val baseY = height * (0.035f + line * 0.025f)
            path.moveTo(0f, baseY)
            var x = 0f
            while (x <= width) {
                path.lineTo(
                    x,
                    baseY + sin(x * 0.035f + time * 0.55f + line) * height * 0.009f
                )
                x += width / 9f
            }
            canvas.drawPath(path, strokePaint)
        }
    }

    private fun drawSand(
        canvas: Canvas,
        width: Int,
        height: Int,
        waterBottom: Float,
        minDim: Float
    ) {
        path.reset()
        path.moveTo(0f, height.toFloat())
        path.lineTo(0f, waterBottom)
        var x = 0f
        while (x <= width) {
            val y = waterBottom + sin(x * 0.018f) * minDim * 0.025f +
                sin(x * 0.041f + 1.3f) * minDim * 0.012f
            path.lineTo(x, y)
            x += width / 12f
        }
        path.lineTo(width.toFloat(), height.toFloat())
        path.close()
        fillPaint.color = Color.rgb(42, 42, 40)
        canvas.drawPath(path, fillPaint)

        fillPaint.color = Color.rgb(92, 92, 86)
        for (i in 0 until 14) {
            val px = width * (0.04f + (i * 0.071f) % 0.92f)
            val py = waterBottom + minDim * (0.012f + (i % 4) * 0.014f)
            val radius = minDim * (0.008f + (i % 3) * 0.006f)
            rect.set(
                px - radius,
                py - radius * 0.45f,
                px + radius,
                py + radius * 0.45f
            )
            canvas.drawOval(rect, fillPaint)
        }
    }

    private fun drawHouse(
        canvas: Canvas,
        width: Int,
        waterBottom: Float,
        minDim: Float,
        time: Float
    ) {
        val houseW = width * 0.15f
        val houseH = minDim * 0.145f
        val left = width * 0.74f
        val right = left + houseW
        val top = waterBottom - houseH
        val bottom = waterBottom

        fillPaint.color = Color.rgb(86, 86, 82)
        rect.set(left, top, right, bottom)
        canvas.drawRect(rect, fillPaint)

        path.reset()
        path.moveTo(left - houseW * 0.12f, top + houseH * 0.05f)
        path.lineTo(left + houseW * 0.5f, top - houseH * 0.50f)
        path.lineTo(right + houseW * 0.12f, top + houseH * 0.05f)
        path.close()
        fillPaint.color = Color.rgb(142, 142, 134)
        canvas.drawPath(path, fillPaint)

        strokePaint.strokeWidth = (minDim * 0.007f).coerceAtLeast(1f)
        strokePaint.color = Color.rgb(215, 215, 205)
        rect.set(left, top, right, bottom)
        canvas.drawRect(rect, strokePaint)
        path.reset()
        path.moveTo(left - houseW * 0.12f, top + houseH * 0.05f)
        path.lineTo(left + houseW * 0.5f, top - houseH * 0.50f)
        path.lineTo(right + houseW * 0.12f, top + houseH * 0.05f)
        canvas.drawPath(path, strokePaint)

        val doorW = houseW * 0.31f
        val doorH = houseH * 0.55f
        val doorLeft = left + houseW * 0.34f
        val doorRight = doorLeft + doorW
        val doorTop = bottom - doorH
        path.reset()
        path.moveTo(doorLeft, bottom)
        path.lineTo(doorLeft, doorTop + doorW * 0.5f)
        path.quadTo(
            (doorLeft + doorRight) * 0.5f,
            doorTop - doorW * 0.15f,
            doorRight,
            doorTop + doorW * 0.5f
        )
        path.lineTo(doorRight, bottom)
        path.close()
        fillPaint.color = Color.rgb(10, 11, 12)
        canvas.drawPath(path, fillPaint)
        strokePaint.color = Color.rgb(195, 195, 185)
        strokePaint.strokeWidth = (minDim * 0.005f).coerceAtLeast(0.8f)
        canvas.drawPath(path, strokePaint)
        fillPaint.color = Color.rgb(235, 235, 210)
        canvas.drawCircle(
            doorRight - doorW * 0.24f,
            bottom - doorH * 0.42f,
            (minDim * 0.004f).coerceAtLeast(0.6f),
            fillPaint
        )

        val windowSize = minDim * 0.030f
        rect.set(
            right - houseW * 0.28f - windowSize,
            top + houseH * 0.30f,
            right - houseW * 0.28f,
            top + houseH * 0.30f + windowSize
        )
        fillPaint.color = Color.rgb(228, 228, 195)
        canvas.drawRect(rect, fillPaint)
        strokePaint.color = Color.rgb(150, 150, 140)
        canvas.drawRect(rect, strokePaint)
        fillPaint.color = Color.rgb(150, 150, 142)
        rect.set(
            left + houseW * 0.64f,
            top - houseH * 0.55f,
            left + houseW * 0.76f,
            top - houseH * 0.12f
        )
        canvas.drawRect(rect, fillPaint)

        fillPaint.color = Color.argb(115, 210, 210, 210)
        val puff = minDim * 0.010f + sin(time * 1.6f) * minDim * 0.002f
        canvas.drawCircle(
            left + houseW * 0.70f,
            top - houseH * 0.62f,
            puff.coerceAtLeast(0.6f),
            fillPaint
        )
    }

    private fun drawPlants(
        canvas: Canvas,
        width: Int,
        height: Int,
        waterBottom: Float,
        minDim: Float,
        time: Float
    ) {
        for (i in 0 until 5) {
            val baseX = width * (0.06f + i * 0.075f)
            val plantHeight = height * (0.20f + i * 0.035f)
            val sway = sin(time * 0.8f + i * 0.9f) * minDim * 0.025f
            strokePaint.color = Color.rgb(70 + i * 13, 92 + i * 10, 78 + i * 7)
            strokePaint.strokeWidth = (minDim * (0.011f + (i % 2) * 0.005f))
                .coerceAtLeast(1f)
            path.reset()
            path.moveTo(baseX, waterBottom)
            path.cubicTo(
                baseX - minDim * 0.08f,
                waterBottom - plantHeight * 0.34f,
                baseX + sway + minDim * 0.07f,
                waterBottom - plantHeight * 0.70f,
                baseX + sway,
                waterBottom - plantHeight
            )
            canvas.drawPath(path, strokePaint)

            fillPaint.color = Color.rgb(64 + i * 10, 88 + i * 9, 72 + i * 5)
            for (leaf in 0 until 4) {
                val ly = waterBottom - plantHeight * (0.22f + leaf * 0.19f)
                val lx = baseX + sway * (leaf / 4f) +
                    sin(time * 0.7f + leaf + i) * minDim * 0.012f
                val lw = minDim * (0.045f - leaf * 0.004f)
                rect.set(
                    lx - lw * 0.55f,
                    ly - lw * 0.20f,
                    lx + lw * 0.55f,
                    ly + lw * 0.20f
                )
                canvas.drawOval(rect, fillPaint)
            }
        }
    }

    private fun drawFish(
        canvas: Canvas,
        width: Int,
        height: Int,
        minDim: Float,
        time: Float
    ) {
        for (index in fish.indices) {
            val spec = fish[index]
            val margin = width * 0.16f
            val span = width + margin * 2f
            val travel = (time * width * spec.speed + spec.phase * span) % span
            val x = if (spec.direction > 0f) -margin + travel else width + margin - travel
            val y = height * spec.baseY +
                sin(time * 1.1f + spec.wobble) * height * 0.028f
            val bodyW = minDim * 0.16f * spec.scale
            val bodyH = bodyW * 0.55f
            val tailWag = sin(time * 4.2f + spec.wobble) * bodyH * 0.22f

            fillPaint.color = Color.rgb(218, 218, 206)
            rect.set(
                x - bodyW * 0.5f,
                y - bodyH * 0.5f,
                x + bodyW * 0.5f,
                y + bodyH * 0.5f
            )
            canvas.drawOval(rect, fillPaint)
            strokePaint.color = Color.rgb(246, 246, 236)
            strokePaint.strokeWidth = (minDim * 0.005f).coerceAtLeast(0.8f)
            canvas.drawOval(rect, strokePaint)

            path.reset()
            path.moveTo(x - spec.direction * bodyW * 0.42f, y)
            path.lineTo(
                x - spec.direction * bodyW * 0.82f,
                y - bodyH * 0.78f + tailWag
            )
            path.lineTo(
                x - spec.direction * bodyW * 0.82f,
                y + bodyH * 0.78f + tailWag
            )
            path.close()
            fillPaint.color = Color.rgb(190, 190, 180)
            canvas.drawPath(path, fillPaint)
            canvas.drawPath(path, strokePaint)

            path.reset()
            path.moveTo(x - spec.direction * bodyW * 0.16f, y - bodyH * 0.42f)
            path.lineTo(x - spec.direction * bodyW * 0.02f, y - bodyH * 0.95f)
            path.lineTo(x + spec.direction * bodyW * 0.19f, y - bodyH * 0.38f)
            path.close()
            fillPaint.color = Color.rgb(200, 200, 190)
            canvas.drawPath(path, fillPaint)
            canvas.drawPath(path, strokePaint)

            path.reset()
            path.moveTo(x + spec.direction * bodyW * 0.03f, y + bodyH * 0.12f)
            path.lineTo(x + spec.direction * bodyW * 0.23f, y + bodyH * 0.48f)
            path.lineTo(x + spec.direction * bodyW * 0.24f, y + bodyH * 0.08f)
            path.close()
            canvas.drawPath(path, fillPaint)
            canvas.drawPath(path, strokePaint)

            val eyeX = x + spec.direction * bodyW * 0.28f
            val eyeY = y - bodyH * 0.10f
            fillPaint.color = Color.rgb(8, 8, 8)
            canvas.drawCircle(
                eyeX,
                eyeY,
                (bodyH * 0.09f).coerceAtLeast(0.8f),
                fillPaint
            )
            fillPaint.color = Color.WHITE
            canvas.drawCircle(
                eyeX - bodyW * 0.015f,
                eyeY - bodyH * 0.02f,
                (bodyH * 0.025f).coerceAtLeast(0.4f),
                fillPaint
            )

            strokePaint.color = Color.argb(170, 90, 90, 85)
            strokePaint.strokeWidth = (minDim * 0.0035f).coerceAtLeast(0.6f)
            path.reset()
            path.moveTo(x + spec.direction * bodyW * 0.12f, y - bodyH * 0.30f)
            path.quadTo(
                x + spec.direction * bodyW * 0.21f,
                y,
                x + spec.direction * bodyW * 0.11f,
                y + bodyH * 0.30f
            )
            canvas.drawPath(path, strokePaint)
        }
    }

    private fun drawBubbles(
        canvas: Canvas,
        width: Int,
        waterBottom: Float,
        minDim: Float,
        time: Float
    ) {
        strokePaint.strokeWidth = (minDim * 0.0045f).coerceAtLeast(0.7f)
        for (i in bubbleSeed.indices) {
            val cycle = 5f + bubbleSize[i] * 5f
            val local = ((time + bubblePhase[i] * cycle) % cycle) / cycle
            val x = width * (0.08f + bubbleSeed[i] * 0.84f) +
                sin(time * 0.9f + i) * minDim * 0.018f
            val y = waterBottom - (waterBottom - minDim * 0.04f) * local
            val radius = minDim * 0.006f * bubbleSize[i]
            strokePaint.color = Color.argb(145, 220, 220, 220)
            canvas.drawCircle(x, y, radius, strokePaint)
            fillPaint.color = Color.argb(65, 240, 240, 240)
            canvas.drawCircle(
                x - radius * 0.25f,
                y - radius * 0.25f,
                radius * 0.28f,
                fillPaint
            )
        }
    }
}
