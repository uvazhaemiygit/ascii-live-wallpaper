package com.asciiwallpaper

import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.min
import kotlin.math.sin

/**
 * A tesseract wireframe: an outer cube, a scaled inner cube and eight struts
 * joining corresponding corners. Both cubes use the same rotation angle as
 * the original Big Cube style, so their faces stay tied together.
 */
class TesseractSceneRenderer {
    private companion object {
        val CUBE_EDGES = intArrayOf(
            0, 1, 1, 2, 2, 3, 3, 0,
            4, 5, 5, 6, 6, 7, 7, 4,
            0, 4, 1, 5, 2, 6, 3, 7
        )
        val CORNERS = arrayOf(
            floatArrayOf(-1f, -1f, 1f),
            floatArrayOf(1f, -1f, 1f),
            floatArrayOf(1f, 1f, 1f),
            floatArrayOf(-1f, 1f, 1f),
            floatArrayOf(-1f, -1f, -1f),
            floatArrayOf(1f, -1f, -1f),
            floatArrayOf(1f, 1f, -1f),
            floatArrayOf(-1f, 1f, -1f)
        )
    }

    private val projectedX = FloatArray(8)
    private val projectedY = FloatArray(8)
    private val depth = FloatArray(8)
    private val outerX = FloatArray(8)
    private val outerY = FloatArray(8)
    private val outerDepth = FloatArray(8)
    private val linePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
        strokeJoin = Paint.Join.ROUND
    }

    fun draw(
        canvas: Canvas,
        width: Int,
        height: Int,
        angleDegrees: Float,
        lineWidthScale: Float
    ) {
        if (width <= 1 || height <= 1) return
        val minDim = min(width, height).toFloat()
        val centerX = width * 0.5f
        val centerY = height * 0.5f
        val angle = angleDegrees * PI.toFloat() / 180f
        val scale = lineWidthScale.coerceIn(
            WallpaperSettings.MIN_LINE_WIDTH,
            WallpaperSettings.MAX_LINE_WIDTH
        )

        linePaint.strokeWidth = (minDim * 0.008f).coerceAtLeast(1f) * scale
        projectCube(1.0f, angle, centerX, centerY, minDim * 0.32f)
        outerX.indices.forEach { i ->
            outerX[i] = projectedX[i]
            outerY[i] = projectedY[i]
            outerDepth[i] = depth[i]
        }

        projectCube(0.44f, angle, centerX, centerY, minDim * 0.32f)
        drawStruts(canvas)

        linePaint.strokeWidth = (minDim * 0.0055f).coerceAtLeast(0.8f) * scale
        drawCube(canvas, projectedX, projectedY, depth, 0.74f)
        linePaint.strokeWidth = (minDim * 0.008f).coerceAtLeast(1f) * scale
        drawCube(canvas, outerX, outerY, outerDepth, 1f)
    }

    private fun projectCube(
        cubeScale: Float,
        angle: Float,
        centerX: Float,
        centerY: Float,
        pixelScale: Float
    ) {
        val cosA = cos(angle)
        val sinA = sin(angle)
        val camera = 5.2f
        for (i in CORNERS.indices) {
            val source = CORNERS[i]
            val x = source[0] * cubeScale
            val y = source[1] * cubeScale
            val z = source[2] * cubeScale

            val x1 = x * cosA + z * sinA
            val z1 = -x * sinA + z * cosA
            val y1 = y * cosA - z1 * sinA
            val z2 = y * sinA + z1 * cosA
            val perspective = camera / (camera - z2).coerceAtLeast(0.2f)
            projectedX[i] = centerX + x1 * perspective * pixelScale
            projectedY[i] = centerY + y1 * perspective * pixelScale
            depth[i] = z2
        }
    }

    private fun drawCube(
        canvas: Canvas,
        pointsX: FloatArray,
        pointsY: FloatArray,
        pointsDepth: FloatArray,
        brightnessScale: Float
    ) {
        var i = 0
        while (i < CUBE_EDGES.size) {
            val a = CUBE_EDGES[i]
            val b = CUBE_EDGES[i + 1]
            val z = (pointsDepth[a] + pointsDepth[b]) * 0.5f
            val near = ((z + 1.55f) / 3.1f).coerceIn(0f, 1f)
            val value = ((0.24f + 0.76f * near) * brightnessScale * 255f)
                .toInt()
                .coerceIn(20, 255)
            linePaint.color = Color.rgb(value, value, value)
            canvas.drawLine(pointsX[a], pointsY[a], pointsX[b], pointsY[b], linePaint)
            i += 2
        }
    }

    private fun drawStruts(canvas: Canvas) {
        linePaint.strokeWidth = (linePaint.strokeWidth * 0.72f).coerceAtLeast(1f)
        for (i in 0 until 8) {
            val z = (outerDepth[i] + depth[i]) * 0.5f
            val near = ((z + 1.55f) / 3.1f).coerceIn(0f, 1f)
            val value = (60f + 150f * near).toInt()
            linePaint.color = Color.rgb(value, value, value)
            canvas.drawLine(
                outerX[i],
                outerY[i],
                projectedX[i],
                projectedY[i],
                linePaint
            )
        }
    }
}
