package com.asciiwallpaper

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Rect
import android.graphics.RectF
import android.util.Log
import kotlin.math.min

/**
 * "Hands holding a photo" scene used by the HAND style.
 *
 * Both hand assets are black-background photographs. They are converted once
 * into alpha-masked bitmaps so they can be layered over the centre image
 * without a black rectangle. The whole composition is drawn into the scene
 * bitmap and then converted to ASCII/Nothing by [AsciiFilter], exactly like
 * the other procedural styles.
 *
 * Locked state: hand1 enters from the bottom-left, hand2 from the top-right,
 * both rotated towards the centre, and the centre image shares their tilt.
 * Unlocking eases both hands to 0 degrees and to the vertical middle of the
 * screen while the centre image straightens.
 */
class HandSceneRenderer(context: Context?) {
    companion object {
        private const val TAG = "HandSceneRenderer"
        private const val ASSET_HAND_1 = "hand1.jpg"
        private const val ASSET_HAND_2 = "hand2.jpg"
        private const val HAND_ROTATION_LOCKED = 26f
        private const val IMAGE_ROTATION_LOCKED = -HAND_ROTATION_LOCKED
    }

    private val hand1: Bitmap? = loadHand(context, ASSET_HAND_1)
    private val hand2: Bitmap? = loadHand(context, ASSET_HAND_2)

    private val bitmapPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        isFilterBitmap = true
        isDither = true
    }
    private val placeholderStroke = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        color = 0xFFB8C2BA.toInt()
    }
    private val placeholderFill = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        color = 0xFF3A423C.toInt()
    }
    private val sourceRect = Rect()
    private val destinationRect = RectF()

    private fun loadHand(context: Context?, asset: String): Bitmap? {
        if (context == null) return null
        return try {
            val decoded = context.assets.open(asset).use { input ->
                BitmapFactory.decodeStream(input)
            } ?: return null
            val width = decoded.width
            val height = decoded.height
            if (width <= 0 || height <= 0) {
                decoded.recycle()
                return null
            }
            val pixels = IntArray(width * height)
            decoded.getPixels(pixels, 0, width, 0, 0, width, height)
            for (i in pixels.indices) {
                val color = pixels[i]
                val r = (color ushr 16) and 0xFF
                val g = (color ushr 8) and 0xFF
                val b = color and 0xFF
                val brightest = maxOf(r, g, b)
                // The source photos have a pure black background. Use the
                // brightest channel as an alpha mask, with a small threshold
                // to suppress JPEG noise and a slight lift so the fingers do
                // not vanish after the ASCII downsample.
                val alpha = if (brightest <= 10) {
                    0
                } else {
                    (12 + brightest * 243 / 255).coerceIn(0, 255)
                }
                pixels[i] = (alpha shl 24) or (r shl 16) or (g shl 8) or b
            }
            val masked = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
            masked.setPixels(pixels, 0, width, 0, 0, width, height)
            if (masked !== decoded) decoded.recycle()
            masked
        } catch (t: Throwable) {
            Log.w(TAG, "Cannot load $asset", t)
            null
        }
    }

    fun release() {
        // The bitmaps are owned by this renderer and are safe to recycle when
        // the wallpaper engine is destroyed.
        hand1?.recycle()
        hand2?.recycle()
    }

    /**
     * Draws the scene into [canvas] (the offscreen scene bitmap).
     *
     * @param unlockProgress 0 = locked/tilted, 1 = unlocked/upright.
     * @param centerBitmap the user's centre image or the current album art.
     */
    fun draw(
        canvas: Canvas,
        width: Int,
        height: Int,
        unlockProgress: Float,
        centerBitmap: Bitmap?,
        lyricsShift: Float = 0f
    ) {
        if (width <= 1 || height <= 1) return
        canvas.drawColor(Color.BLACK)
        val progress = unlockProgress.coerceIn(0f, 1f)
        val eased = progress * progress * (3f - 2f * progress)
        val w = width.toFloat()
        val h = height.toFloat()
        val minDim = min(w, h)
        // When synced lyrics are visible the whole composition glides up to
        // the top of the screen, leaving the lower part free for six subtitle
        // rows. The locked layout is taller, so it also eases down to ~52% of
        // its size to fit completely above the lyric block; the unlocked
        // layout only moves up and keeps its scale.
        val shift = lyricsShift.coerceIn(0f, 1f)
        val shiftOffsetY = h * lerp(0.246f, 0.28f, eased) * shift
        val shiftScale = lerp(1f, lerp(0.52f, 1f, eased), shift)
        canvas.save()
        canvas.translate(0f, -shiftOffsetY)
        if (shiftScale != 1f) {
            canvas.scale(shiftScale, shiftScale, w * 0.5f, h * 0.5f)
        }
        try {
            drawComposition(canvas, centerBitmap, w, h, minDim, eased)
        } finally {
            canvas.restore()
        }
    }

    private fun drawComposition(
        canvas: Canvas,
        centerBitmap: Bitmap?,
        w: Float,
        h: Float,
        minDim: Float,
        eased: Float
    ) {

        // Keep the centre image compact. After unlock it shrinks a little
        // further so the hands fit beside it without covering it.
        val lockedCenterSize = min(w * 0.56f, h * 0.40f)
        val unlockedCenterSize = min(w * 0.50f, h * 0.36f)
        val centerSize = lerp(lockedCenterSize, unlockedCenterSize, eased)
        val centerX = w * 0.5f
        val centerY = h * 0.5f
        val centerRotation = lerp(IMAGE_ROTATION_LOCKED, 0f, eased)

        canvas.save()
        try {
            canvas.rotate(centerRotation, centerX, centerY)
            var drewCenter = false
            if (centerBitmap != null && !centerBitmap.isRecycled &&
                centerBitmap.width > 0 && centerBitmap.height > 0
            ) {
                try {
                    drawSquareCover(
                        canvas,
                        centerBitmap,
                        centerX,
                        centerY,
                        centerSize
                    )
                    drewCenter = true
                } catch (t: Throwable) {
                    Log.w(TAG, "Cannot draw centre bitmap; using placeholder", t)
                }
            }
            if (!drewCenter) {
                drawPlaceholder(canvas, centerX, centerY, centerSize, minDim)
            }
        } finally {
            canvas.restore()
        }

        val lockedHandWidth = min(w * 0.54f, h * 0.38f)
        val unlockedHandWidth = min(w * 0.21f, h * 0.16f)
        val handWidth = lerp(lockedHandWidth, unlockedHandWidth, eased)
        // Once unlocked the hands move outward and shrink into the side
        // margins so they never climb over the smaller centre image.
        val hand1X = lerp(w * 0.20f, w * 0.115f, eased)
        val hand1Y = lerp(h * 0.80f, h * 0.50f, eased)
        val hand2X = lerp(w * 0.80f, w * 0.885f, eased)
        val hand2Y = lerp(h * 0.20f, h * 0.50f, eased)
        drawHand(
            canvas,
            hand1,
            hand1X,
            hand1Y,
            handWidth,
            lerp(-HAND_ROTATION_LOCKED, 0f, eased)
        )
        drawHand(
            canvas,
            hand2,
            hand2X,
            hand2Y,
            handWidth,
            lerp(-HAND_ROTATION_LOCKED, 0f, eased)
        )
    }

    private fun drawSquareCover(
        canvas: Canvas,
        bitmap: Bitmap,
        centerX: Float,
        centerY: Float,
        size: Float
    ) {
        val bw = bitmap.width.toFloat()
        val bh = bitmap.height.toFloat()
        val side = min(bw, bh)
        val left = (bw - side) * 0.5f
        val top = (bh - side) * 0.5f
        sourceRect.set(
            left.toInt(),
            top.toInt(),
            (left + side).toInt(),
            (top + side).toInt()
        )
        destinationRect.set(
            centerX - size * 0.5f,
            centerY - size * 0.5f,
            centerX + size * 0.5f,
            centerY + size * 0.5f
        )
        canvas.drawBitmap(bitmap, sourceRect, destinationRect, bitmapPaint)
    }

    private fun drawPlaceholder(
        canvas: Canvas,
        centerX: Float,
        centerY: Float,
        size: Float,
        minDim: Float
    ) {
        val half = size * 0.5f
        canvas.drawRect(
            centerX - half,
            centerY - half,
            centerX + half,
            centerY + half,
            placeholderFill
        )
        placeholderStroke.strokeWidth = (minDim * 0.012f).coerceAtLeast(1.5f)
        canvas.drawRect(
            centerX - half,
            centerY - half,
            centerX + half,
            centerY + half,
            placeholderStroke
        )
        // Simple mountain/sun pictogram so the empty state is recognisable
        // even after the ASCII conversion.
        val path = android.graphics.Path()
        path.moveTo(centerX - half * 0.72f, centerY + half * 0.42f)
        path.lineTo(centerX - half * 0.18f, centerY - half * 0.20f)
        path.lineTo(centerX + half * 0.12f, centerY + half * 0.12f)
        path.lineTo(centerX + half * 0.36f, centerY - half * 0.10f)
        path.lineTo(centerX + half * 0.72f, centerY + half * 0.42f)
        path.close()
        canvas.drawPath(path, placeholderStroke)
        canvas.drawCircle(
            centerX + half * 0.40f,
            centerY - half * 0.42f,
            half * 0.13f,
            placeholderStroke
        )
    }

    private fun drawHand(
        canvas: Canvas,
        bitmap: Bitmap?,
        centerX: Float,
        centerY: Float,
        width: Float,
        rotationDegrees: Float
    ) {
        if (bitmap == null || bitmap.isRecycled) return
        val aspect = bitmap.width.toFloat() / bitmap.height.coerceAtLeast(1).toFloat()
        val height = width / aspect.coerceAtLeast(0.01f)
        canvas.save()
        canvas.rotate(rotationDegrees, centerX, centerY)
        destinationRect.set(
            centerX - width * 0.5f,
            centerY - height * 0.5f,
            centerX + width * 0.5f,
            centerY + height * 0.5f
        )
        canvas.drawBitmap(bitmap, null, destinationRect, bitmapPaint)
        canvas.restore()
    }

    private fun lerp(from: Float, to: Float, t: Float): Float =
        from + (to - from) * t
}
