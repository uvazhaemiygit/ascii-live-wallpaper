package com.asciiwallpaper

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Rect
import android.graphics.Typeface
import android.util.Log
import kotlin.math.min
import kotlin.math.sqrt

/**
 * Превращает маленький offscreen-рендер сцены в сетку знаков.
 *
 * Алгоритм:
 *  1. изображение уже нарисовано в отдельный Bitmap размером примерно
 *     2–3 сэмпла на будущую ячейку;
 *  2. каждая ячейка символа усредняется по прямоугольнику пикселей;
 *  3. средняя яркость проходит через гамма-кривую и LUT яркость → символ;
 *  4. ASCII-режим рисует весь кадр с единым горизонтальным масштабом, а
 *     режим Nothing — точки разного диаметра, сгруппированные по размеру.
 *
 * Дополнительно поддерживаются глобальная заливка ячеек под знаками
 * (pixel fill) и цвет исходного медиа для знаков/заливки.
 *
 * Встроенный JetBrains Mono убирает зависимость от OEM-шрифта: все глифы
 * рампы имеют одинаковый advance, поэтому целый ряд рисуется одним drawText,
 * а не отдельными позициями для каждого знака.
 */
class AsciiFilter(context: Context? = null) {
    companion object {
        const val RAMP = " .:-=+*#%@"
        const val MIN_RENDER_COLUMNS = 4
        private const val CHAR_ASPECT = 1.58f
        private const val DOT_LEVELS = 10
        private const val TAG = "AsciiFilter"
        private const val FONT_ASSET = "fonts/JetBrainsMono-Regular.ttf"

        /** Pixel-fill luminance range: near-black (8/255) .. 75% white (191/255). */
        const val FILL_MIN = 8
        const val FILL_MAX = 191
    }

    private val glyphTypeface: Typeface = loadTypeface(context)

    private val glyphPaint = Paint().apply {
        typeface = glyphTypeface
        isAntiAlias = false
        isDither = false
        // LCD/subpixel masks are slower to blend and pointless for 1-bit
        // monochrome ASCII glyphs. Disabling them also makes the same glyph
        // cache valid across the whole row.
        isSubpixelText = false
        style = Paint.Style.FILL
    }

    private val dotPaint = Paint().apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
        isAntiAlias = true
        isDither = false
    }

    private val fillPaint = Paint().apply {
        style = Paint.Style.FILL
        isAntiAlias = false
        isDither = false
    }

    private val ramp = RAMP.toCharArray()
    private val rampLut = CharArray(256)
    private val photoRampLut = CharArray(256)
    private val dotLut = ByteArray(256)
    private val photoDotLut = ByteArray(256)

    private var columns = 0
    private var rows = 0
    private var configuredWidth = -1
    private var configuredHeight = -1
    private var cellWidth = 1f
    private var cellHeight = 1f
    private var baselineOffset = 0f
    private var blockScaleX = 1f
    private var charBuffer = CharArray(0)
    private var cellColorBuffer = IntArray(0)
    private var rowFirstInk = IntArray(0)
    private var rowLastInk = IntArray(0)

    // The final ASCII/Nothing grid is one pixel per character cell. Scaling
    // the scene into this tiny bitmap lets Canvas do the expensive box filter
    // in native code instead of walking every offscreen pixel in Kotlin on
    // each frame. At 120 fps this is the difference between a slideshow and
    // a smooth animation on a phone.
    private var gridBitmap: Bitmap? = null
    private var gridCanvas: Canvas? = null
    private var gridPixels = IntArray(0)

    // A second native downscale target used only when media colours are
    // enabled and the colour source differs from the luminance source (for
    // example an auto-contrasted still photo).
    private var colorGridBitmap: Bitmap? = null
    private var colorGridCanvas: Canvas? = null
    private var colorGridPixels = IntArray(0)

    private val gridRect = Rect()
    private val gridPaint = Paint().apply {
        isFilterBitmap = true
        isAntiAlias = false
        isDither = false
    }

    private val dotPositions = Array(DOT_LEVELS) { FloatArray(0) }
    private val dotCounts = IntArray(DOT_LEVELS)

    init {
        for (value in 0..255) {
            val normalized = value / 255f
            val level = (sqrt(normalized) * (ramp.size - 1)).toInt()
            rampLut[value] = if (value < 4) {
                ' '
            } else {
                ramp[level.coerceIn(1, ramp.size - 1)]
            }

            val photoLevel = (normalized * (ramp.size - 1) + 0.5f).toInt()
            photoRampLut[value] = if (value < 4) {
                ' '
            } else {
                ramp[photoLevel.coerceIn(1, ramp.size - 1)]
            }

            val proceduralDot = if (value < 4) {
                0
            } else {
                (1 + sqrt(normalized) * (DOT_LEVELS - 1))
                    .toInt()
                    .coerceIn(1, DOT_LEVELS - 1)
            }
            dotLut[value] = proceduralDot.toByte()

            val photoDot = if (value < 4) {
                0
            } else {
                (1 + normalized * (DOT_LEVELS - 1))
                    .toInt()
                    .coerceIn(1, DOT_LEVELS - 1)
            }
            photoDotLut[value] = photoDot.toByte()
        }
    }

    private fun loadTypeface(context: Context?): Typeface {
        if (context != null) {
            try {
                return Typeface.createFromAsset(context.assets, FONT_ASSET)
            } catch (t: Throwable) {
                Log.w(TAG, "Cannot load bundled monospace font", t)
            }
        }
        return Typeface.MONOSPACE
    }

    fun configure(viewWidth: Int, viewHeight: Int, requestedColumns: Int) {
        val width = viewWidth.coerceAtLeast(1)
        val height = viewHeight.coerceAtLeast(1)
        val cols = requestedColumns.coerceIn(
            MIN_RENDER_COLUMNS,
            WallpaperSettings.MAX_COLUMNS
        )
        if (width == configuredWidth &&
            height == configuredHeight &&
            cols == columns
        ) {
            return
        }

        configuredWidth = width
        configuredHeight = height
        columns = cols
        cellWidth = width.toFloat() / columns

        // Символ моноширинного шрифта выше, чем шире. Это даёт нормальные
        // пропорции при выводе на экран с любым соотношением сторон.
        val desiredCellHeight = cellWidth * CHAR_ASPECT
        rows = (height / desiredCellHeight).toInt().coerceAtLeast(1)
        cellHeight = height.toFloat() / rows

        glyphPaint.textSize = cellHeight
        glyphPaint.textScaleX = 1f

        val fm = glyphPaint.fontMetrics
        baselineOffset = (cellHeight - (fm.descent - fm.ascent)) * 0.5f - fm.ascent

        // The bundled font is monospaced, so one drawText call can draw a
        // complete row at the font's natural advances. A single global
        // horizontal scale then stretches those rows edge-to-edge. This is
        // much faster than Canvas.drawPosText with a per-glyph position
        // array, which is the hot path that made ASCII scenes fall behind
        // while the batched Nothing dots stayed smooth. Measuring one glyph
        // avoids building a throw-away columns-long String during the
        // lock/home column sweep.
        val referenceAdvance = glyphPaint.measureText("M")
            .coerceAtLeast(0.001f)
        blockScaleX = width / (referenceAdvance * columns)

        val cells = columns * rows
        // Keep the largest buffers while the lock/home transition animates the
        // column count every frame. Reallocating the whole grid 120 times a
        // second would create avoidable GC pauses exactly during the unlock.
        if (charBuffer.size < cells) charBuffer = CharArray(cells)
        if (cellColorBuffer.size < cells) cellColorBuffer = IntArray(cells)
        if (rowFirstInk.size < rows) {
            rowFirstInk = IntArray(rows)
            rowLastInk = IntArray(rows)
        }
        gridRect.set(0, 0, columns, rows)
        // Dot buffers and the native downsampling target are allocated lazily
        // by their respective draw paths. In particular, drawGray() must not
        // allocate a grid bitmap on every frame of the lock/home transition.
    }

    fun draw(
        canvas: Canvas,
        scene: Bitmap,
        viewWidth: Int,
        viewHeight: Int,
        requestedColumns: Int,
        glyphColorArgb: Int,
        backgroundColorArgb: Int,
        photoRamp: Boolean = false,
        symbolStyle: SymbolStyle = SymbolStyle.ASCII,
        pixelFillEnabled: Boolean = false,
        mediaColorEnabled: Boolean = false,
        colorScene: Bitmap? = null,
        colorMaskMode: Boolean = false
    ) {
        configure(viewWidth, viewHeight, requestedColumns)
        canvas.drawColor(backgroundColorArgb)

        if (scene.isRecycled || scene.width <= 0 || scene.height <= 0) return

        val currentGrid = gridBitmap
        if (currentGrid == null || gridCanvas == null ||
            currentGrid.isRecycled ||
            currentGrid.width < columns || currentGrid.height < rows
        ) {
            // Grow only. The lock/home transition changes the column count
            // every frame, and recycling/allocating a bitmap 120 times a
            // second would stutter the very animation it is drawing.
            val capacityWidth = maxOf(columns, currentGrid?.width ?: 0)
            val capacityHeight = maxOf(rows, currentGrid?.height ?: 0)
            currentGrid?.recycle()
            gridBitmap = Bitmap.createBitmap(
                capacityWidth,
                capacityHeight,
                Bitmap.Config.ARGB_8888
            )
            gridCanvas = Canvas(gridBitmap!!)
        }
        val grid = gridBitmap ?: return
        val gridCanvas = gridCanvas ?: return
        val cells = columns * rows
        if (gridPixels.size < cells) gridPixels = IntArray(cells)

        // A single filtered native scale produces one luminance sample per
        // ASCII cell. The old Kotlin loop averaged every offscreen pixel on
        // every frame, which made 90/120 fps presets impossible.
        // The scene bitmap is opaque and this draw covers the whole grid
        // rectangle, so a separate full-grid clear would only add work.
        gridCanvas.drawBitmap(scene, null, gridRect, gridPaint)
        grid.getPixels(gridPixels, 0, columns, 0, 0, columns, rows)

        var colorPixels: IntArray? = null
        if (mediaColorEnabled) {
            val colorSource = colorScene
            if (colorSource != null && !colorSource.isRecycled &&
                colorSource.width > 0 && colorSource.height > 0
            ) {
                ensureColorGrid()
                val cGrid = colorGridBitmap
                val cCanvas = colorGridCanvas
                if (cGrid != null && cCanvas != null && colorGridPixels.size >= cells) {
                    cCanvas.drawBitmap(colorSource, null, gridRect, gridPaint)
                    cGrid.getPixels(colorGridPixels, 0, columns, 0, 0, columns, rows)
                    colorPixels = colorGridPixels
                }
            }
            if (colorPixels == null) colorPixels = gridPixels
        }

        if (symbolStyle == SymbolStyle.NOTHING) {
            drawNothingGrid(
                canvas = canvas,
                glyphColorArgb = glyphColorArgb,
                photoRamp = photoRamp,
                pixelFillEnabled = pixelFillEnabled,
                mediaColorEnabled = mediaColorEnabled,
                colorPixels = colorPixels,
                colorMaskMode = colorMaskMode
            )
        } else {
            drawAsciiGrid(
                canvas = canvas,
                glyphColorArgb = glyphColorArgb,
                photoRamp = photoRamp,
                pixelFillEnabled = pixelFillEnabled,
                mediaColorEnabled = mediaColorEnabled,
                colorPixels = colorPixels,
                colorMaskMode = colorMaskMode
            )
        }
    }

    private fun ensureColorGrid() {
        val current = colorGridBitmap
        if (current != null && colorGridCanvas != null && !current.isRecycled &&
            current.width >= columns && current.height >= rows
        ) {
            val cells = columns * rows
            if (colorGridPixels.size < cells) colorGridPixels = IntArray(cells)
            return
        }
        val capacityWidth = maxOf(columns, current?.width ?: 0)
        val capacityHeight = maxOf(rows, current?.height ?: 0)
        current?.recycle()
        val created = Bitmap.createBitmap(
            capacityWidth,
            capacityHeight,
            Bitmap.Config.ARGB_8888
        )
        colorGridBitmap = created
        colorGridCanvas = Canvas(created)
        val cells = columns * rows
        if (colorGridPixels.size < cells) colorGridPixels = IntArray(cells)
    }

    /**
     * Draws an already grayscale frame, such as an exported GIF/video frame.
     * The source is fitted into the view with CONTAIN or COVER math inside the
     * cell loop, so no per-frame Bitmap allocation or full-screen resampling is
     * needed. A 3x3 sample grid per cell also makes the letterbox edge dim
     * smoothly instead of producing a hard white row.
     *
     * [colorPixels] is an optional low-resolution RGB565 colour sidecar of the
     * same aspect ratio. When [mediaColorEnabled] is true it supplies the
     * original colours for glyphs and pixel fills.
     */
    fun drawGray(
        canvas: Canvas,
        pixels: ByteArray,
        sourceWidth: Int,
        sourceHeight: Int,
        viewWidth: Int,
        viewHeight: Int,
        requestedColumns: Int,
        glyphColorArgb: Int,
        backgroundColorArgb: Int,
        fit: PhotoFit,
        symbolStyle: SymbolStyle,
        samplesPerAxis: Int = 3,
        colorPixels: ByteArray? = null,
        colorWidth: Int = 0,
        colorHeight: Int = 0,
        pixelFillEnabled: Boolean = false,
        mediaColorEnabled: Boolean = false
    ) {
        configure(viewWidth, viewHeight, requestedColumns)
        canvas.drawColor(backgroundColorArgb)

        if (sourceWidth <= 0 || sourceHeight <= 0 ||
            pixels.size < sourceWidth * sourceHeight
        ) {
            return
        }

        val widthScale = viewWidth.toFloat() / sourceWidth
        val heightScale = viewHeight.toFloat() / sourceHeight
        val scale = when (fit) {
            PhotoFit.CONTAIN -> min(widthScale, heightScale)
            PhotoFit.COVER -> kotlin.math.max(widthScale, heightScale)
        }.coerceAtLeast(0.0001f)
        val drawWidth = sourceWidth * scale
        val drawHeight = sourceHeight * scale
        val left = (viewWidth - drawWidth) * 0.5f
        val top = (viewHeight - drawHeight) * 0.5f
        val invScale = 1f / scale
        val hasColor = mediaColorEnabled && colorPixels != null &&
            colorWidth > 0 && colorHeight > 0 &&
            colorPixels.size >= colorWidth * colorHeight * 2
        val colorScaleX = if (hasColor) colorWidth.toFloat() / sourceWidth else 0f
        val colorScaleY = if (hasColor) colorHeight.toFloat() / sourceHeight else 0f

        val samples = samplesPerAxis.coerceIn(1, 3)
        if (symbolStyle == SymbolStyle.NOTHING) {
            drawNothingGray(
                canvas, pixels, sourceWidth, sourceHeight,
                left, top, invScale, glyphColorArgb, samples,
                pixelFillEnabled, hasColor, colorPixels, colorWidth,
                colorScaleX, colorScaleY
            )
        } else {
            drawAsciiGray(
                canvas, pixels, sourceWidth, sourceHeight,
                left, top, invScale, glyphColorArgb, samples,
                pixelFillEnabled, hasColor, colorPixels, colorWidth,
                colorScaleX, colorScaleY
            )
        }
    }

    private fun averageGray(
        pixels: ByteArray,
        sourceWidth: Int,
        sourceHeight: Int,
        left: Float,
        top: Float,
        invScale: Float,
        cellLeft: Float,
        cellTop: Float,
        samplesPerAxis: Int
    ): Int {
        var sum = 0
        var samples = 0
        for (sy in 0 until samplesPerAxis) {
            val viewY = cellTop + cellHeight * (sy + 0.5f) / samplesPerAxis
            val sourceY = ((viewY - top) * invScale).toInt()
            if (sourceY < 0 || sourceY >= sourceHeight) {
                samples += samplesPerAxis
                continue
            }
            for (sx in 0 until samplesPerAxis) {
                val viewX = cellLeft + cellWidth * (sx + 0.5f) / samplesPerAxis
                val sourceX = ((viewX - left) * invScale).toInt()
                if (sourceX in 0 until sourceWidth) {
                    sum += pixels[sourceY * sourceWidth + sourceX].toInt() and 0xFF
                }
                samples++
            }
        }
        return if (samples == 0) 0 else sum / samples
    }

    private fun sampleGrayColor(
        colorPixels: ByteArray?,
        colorWidth: Int,
        colorScaleX: Float,
        colorScaleY: Float,
        left: Float,
        top: Float,
        invScale: Float,
        cellLeft: Float,
        cellTop: Float
    ): Int {
        if (colorPixels == null) return 0
        val sourceX = (((cellLeft + cellWidth * 0.5f - left) * invScale) *
            colorScaleX).toInt()
        val sourceY = (((cellTop + cellHeight * 0.5f - top) * invScale) *
            colorScaleY).toInt()
        if (sourceX < 0 || sourceY < 0) return 0
        val index = (sourceY * colorWidth + sourceX) * 2
        if (index < 0 || index + 1 >= colorPixels.size) return 0
        val value = (colorPixels[index].toInt() and 0xFF) or
            ((colorPixels[index + 1].toInt() and 0xFF) shl 8)
        val r5 = (value ushr 11) and 0x1F
        val g6 = (value ushr 5) and 0x3F
        val b5 = value and 0x1F
        val r = (r5 * 255 + 15) / 31
        val g = (g6 * 255 + 31) / 63
        val b = (b5 * 255 + 15) / 31
        return (0xFF shl 24) or (r shl 16) or (g shl 8) or b
    }

    private fun drawAsciiGray(
        canvas: Canvas,
        pixels: ByteArray,
        sourceWidth: Int,
        sourceHeight: Int,
        left: Float,
        top: Float,
        invScale: Float,
        glyphColorArgb: Int,
        samplesPerAxis: Int,
        pixelFillEnabled: Boolean,
        hasColor: Boolean,
        colorPixels: ByteArray?,
        colorWidth: Int,
        colorScaleX: Float,
        colorScaleY: Float
    ) {
        var writeIndex = 0
        for (row in 0 until rows) {
            rowFirstInk[row] = -1
            rowLastInk[row] = -1
            val cellTop = row * cellHeight
            for (col in 0 until columns) {
                val cellLeft = col * cellWidth
                val average = averageGray(
                    pixels, sourceWidth, sourceHeight, left, top, invScale,
                    cellLeft, cellTop, samplesPerAxis
                )
                val ch = photoRampLut[average.coerceIn(0, 255)]
                charBuffer[writeIndex] = ch
                if (ch != ' ') {
                    if (rowFirstInk[row] < 0) rowFirstInk[row] = col
                    rowLastInk[row] = col
                    val color = if (hasColor) {
                        sampleGrayColor(
                            colorPixels, colorWidth, colorScaleX, colorScaleY,
                            left, top, invScale, cellLeft, cellTop
                        )
                    } else {
                        0
                    }
                    if (pixelFillEnabled) {
                        drawCellFill(canvas, col, row, average, color)
                    }
                    if (hasColor && color != 0) {
                        cellColorBuffer[writeIndex] = withGlyphAlpha(color, glyphColorArgb)
                    } else {
                        cellColorBuffer[writeIndex] = glyphColorArgb
                    }
                }
                writeIndex++
            }
        }

        if (hasColor) {
            drawAsciiRowsMedia(canvas)
        } else {
            drawAsciiRows(canvas, glyphColorArgb)
        }
    }

    private fun drawNothingGray(
        canvas: Canvas,
        pixels: ByteArray,
        sourceWidth: Int,
        sourceHeight: Int,
        left: Float,
        top: Float,
        invScale: Float,
        glyphColorArgb: Int,
        samplesPerAxis: Int,
        pixelFillEnabled: Boolean,
        hasColor: Boolean,
        colorPixels: ByteArray?,
        colorWidth: Int,
        colorScaleX: Float,
        colorScaleY: Float
    ) {
        ensureDotBuffers(columns * rows)
        val minCell = min(cellWidth, cellHeight)
        for (row in 0 until rows) {
            val cellTop = row * cellHeight
            val centerY = (row + 0.5f) * cellHeight
            for (col in 0 until columns) {
                val cellLeft = col * cellWidth
                val average = averageGray(
                    pixels, sourceWidth, sourceHeight, left, top, invScale,
                    cellLeft, cellTop, samplesPerAxis
                )
                val level = photoDotLut[average.coerceIn(0, 255)].toInt()
                if (level == 0) continue
                val color = if (hasColor) {
                    sampleGrayColor(
                        colorPixels, colorWidth, colorScaleX, colorScaleY,
                        left, top, invScale, cellLeft, cellTop
                    )
                } else {
                    0
                }
                if (pixelFillEnabled) {
                    drawCellFill(canvas, col, row, average, color)
                }
                if (hasColor && color != 0) {
                    val fraction = level / (DOT_LEVELS - 1f)
                    dotPaint.color = withGlyphAlpha(color, glyphColorArgb)
                    dotPaint.strokeWidth = minCell * (0.10f + 0.84f * fraction)
                    canvas.drawPoint(
                        (col + 0.5f) * cellWidth,
                        centerY,
                        dotPaint
                    )
                } else {
                    val count = dotCounts[level]
                    val target = dotPositions[level]
                    val offset = count * 2
                    target[offset] = (col + 0.5f) * cellWidth
                    target[offset + 1] = centerY
                    dotCounts[level] = count + 1
                }
            }
        }

        dotPaint.color = glyphColorArgb
        for (level in 1 until DOT_LEVELS) {
            val count = dotCounts[level]
            if (count == 0) continue
            val fraction = level / (DOT_LEVELS - 1f)
            dotPaint.strokeWidth = minCell * (0.10f + 0.84f * fraction)
            canvas.drawPoints(dotPositions[level], 0, count * 2, dotPaint)
        }
    }

    /**
     * Normalises a colour-mask cell (pulse colour averaged with black during
     * downscaling) back to full brightness while preserving its hue.
     */
    private fun normalizeMaskColor(color: Int): Int {
        val r = (color ushr 16) and 0xFF
        val g = (color ushr 8) and 0xFF
        val b = color and 0xFF
        val maximum = maxOf(r, g, b)
        if (maximum <= 0) return 0
        val scale = 255f / maximum
        return (0xFF shl 24) or
            ((r * scale).toInt().coerceIn(0, 255) shl 16) or
            ((g * scale).toInt().coerceIn(0, 255) shl 8) or
            (b * scale).toInt().coerceIn(0, 255)
    }

    private fun drawAsciiGrid(
        canvas: Canvas,
        glyphColorArgb: Int,
        photoRamp: Boolean,
        pixelFillEnabled: Boolean,
        mediaColorEnabled: Boolean,
        colorPixels: IntArray?,
        colorMaskMode: Boolean
    ) {
        val lut = if (photoRamp) photoRampLut else rampLut
        val useColor = mediaColorEnabled && colorPixels != null
        var writeIndex = 0
        for (row in 0 until rows) {
            rowFirstInk[row] = -1
            rowLastInk[row] = -1
            val rowStart = row * columns

            for (col in 0 until columns) {
                // The native filtered scale above stores exactly one ARGB
                // pixel per ASCII cell. Convert that pixel to the same
                // weighted luminance the legacy multi-sample path used;
                // without this every opaque pixel would be treated as black.
                val rgb = gridPixels[rowStart + col]
                val r = (rgb ushr 16) and 0xFF
                val g = (rgb ushr 8) and 0xFF
                val b = rgb and 0xFF
                val average = (r * 54 + g * 183 + b * 19) ushr 8
                val ch = lut[average]
                charBuffer[writeIndex] = ch
                if (ch != ' ') {
                    if (rowFirstInk[row] < 0) rowFirstInk[row] = col
                    rowLastInk[row] = col
                    val rawColor = if (useColor) {
                        colorPixels!![rowStart + col]
                    } else {
                        0
                    }
                    val colorVisible = useColor && if (colorMaskMode) {
                        (rawColor and 0x00FFFFFF) != 0
                    } else {
                        rawColor != 0
                    }
                    val colorRgb = if (colorVisible && colorMaskMode) {
                        normalizeMaskColor(rawColor)
                    } else {
                        rawColor
                    }
                    if (pixelFillEnabled) {
                        drawCellFill(canvas, col, row, average, colorRgb)
                    }
                    if (colorVisible && colorRgb != 0) {
                        cellColorBuffer[writeIndex] = withGlyphAlpha(
                            colorRgb or (0xFF shl 24),
                            glyphColorArgb
                        )
                    } else {
                        cellColorBuffer[writeIndex] = glyphColorArgb
                    }
                }
                writeIndex++
            }
        }

        if (useColor) {
            drawAsciiRowsMedia(canvas)
        } else {
            drawAsciiRows(canvas, glyphColorArgb)
        }
    }

    /**
     * Draws the already classified [charBuffer]. Each row is one drawText
     * call instead of a drawPosText call with a position for every glyph.
     * On the software Canvas used by live wallpapers this is the difference
     * between a slideshow and a smooth ASCII animation.
     */
    private fun drawAsciiRows(canvas: Canvas, glyphColorArgb: Int) {
        glyphPaint.color = glyphColorArgb
        val rightEdgeScale = if (blockScaleX > 0f) blockScaleX else 1f
        // blockScaleX is cellWidth / naturalAdvance, so a row starting at
        // first * glyphStep lands exactly on the cell boundary after the
        // canvas scale below.
        val glyphStep = cellWidth / rightEdgeScale
        canvas.save()
        canvas.scale(rightEdgeScale, 1f)
        var rowStart = 0
        for (row in 0 until rows) {
            // The classification pass records the exact ink span, so the draw
            // pass does not have to scan the row again from both ends. Most
            // procedural scenes are outlines with wide blank margins.
            val first = rowFirstInk[row]
            if (first >= 0) {
                val last = rowLastInk[row]
                canvas.drawText(
                    charBuffer,
                    rowStart + first,
                    last - first + 1,
                    first * glyphStep,
                    row * cellHeight + baselineOffset,
                    glyphPaint
                )
            }
            rowStart += columns
        }
        canvas.restore()
    }

    /**
     * Colour variant of [drawAsciiRows]. Adjacent glyphs whose quantised
     * source colour matches are batched into one drawText call, which keeps
     * media-colour rendering responsive even at high densities.
     */
    private fun drawAsciiRowsMedia(canvas: Canvas) {
        val rightEdgeScale = if (blockScaleX > 0f) blockScaleX else 1f
        val glyphStep = cellWidth / rightEdgeScale
        canvas.save()
        canvas.scale(rightEdgeScale, 1f)
        var rowStart = 0
        for (row in 0 until rows) {
            val first = rowFirstInk[row]
            if (first >= 0) {
                val last = rowLastInk[row]
                val baseline = row * cellHeight + baselineOffset
                var col = first
                while (col <= last) {
                    val index = rowStart + col
                    if (charBuffer[index] == ' ') {
                        col++
                        continue
                    }
                    val color = cellColorBuffer[index]
                    val key = color and 0x00F8F8F8
                    val start = col
                    col++
                    while (col <= last) {
                        val nextIndex = rowStart + col
                        if (charBuffer[nextIndex] == ' ') break
                        if ((cellColorBuffer[nextIndex] and 0x00F8F8F8) != key) break
                        col++
                    }
                    glyphPaint.color = color
                    canvas.drawText(
                        charBuffer,
                        rowStart + start,
                        col - start,
                        start * glyphStep,
                        baseline,
                        glyphPaint
                    )
                }
            }
            rowStart += columns
        }
        canvas.restore()
    }

    private fun drawNothingGrid(
        canvas: Canvas,
        glyphColorArgb: Int,
        photoRamp: Boolean,
        pixelFillEnabled: Boolean,
        mediaColorEnabled: Boolean,
        colorPixels: IntArray?,
        colorMaskMode: Boolean
    ) {
        ensureDotBuffers(columns * rows)
        val lut = if (photoRamp) photoDotLut else dotLut
        val useColor = mediaColorEnabled && colorPixels != null
        val minCell = min(cellWidth, cellHeight)

        for (row in 0 until rows) {
            val centerY = (row + 0.5f) * cellHeight
            val rowStart = row * columns

            for (col in 0 until columns) {
                // See drawAsciiGrid(): one ARGB pixel per cell from the
                // native filtered scale, converted to weighted luminance.
                val rgb = gridPixels[rowStart + col]
                val r = (rgb ushr 16) and 0xFF
                val g = (rgb ushr 8) and 0xFF
                val b = rgb and 0xFF
                val average = (r * 54 + g * 183 + b * 19) ushr 8
                val level = lut[average].toInt()
                if (level == 0) continue

                val rawColor = if (useColor) colorPixels!![rowStart + col] else 0
                val colorVisible = useColor && if (colorMaskMode) {
                    (rawColor and 0x00FFFFFF) != 0
                } else {
                    rawColor != 0
                }
                val colorRgb = if (colorVisible && colorMaskMode) {
                    normalizeMaskColor(rawColor)
                } else {
                    rawColor
                }
                if (pixelFillEnabled) {
                    drawCellFill(canvas, col, row, average, colorRgb)
                }
                val fraction = level / (DOT_LEVELS - 1f)
                if (colorVisible && colorRgb != 0) {
                    dotPaint.color = withGlyphAlpha(
                        colorRgb or (0xFF shl 24),
                        glyphColorArgb
                    )
                    dotPaint.strokeWidth = minCell * (0.10f + 0.84f * fraction)
                    canvas.drawPoint((col + 0.5f) * cellWidth, centerY, dotPaint)
                } else {
                    val count = dotCounts[level]
                    val target = dotPositions[level]
                    val offset = count * 2
                    target[offset] = (col + 0.5f) * cellWidth
                    target[offset + 1] = centerY
                    dotCounts[level] = count + 1
                }
            }
        }

        dotPaint.color = glyphColorArgb
        for (level in 1 until DOT_LEVELS) {
            val count = dotCounts[level]
            if (count == 0) continue
            val fraction = level / (DOT_LEVELS - 1f)
            dotPaint.strokeWidth = minCell * (0.10f + 0.84f * fraction)
            canvas.drawPoints(dotPositions[level], 0, count * 2, dotPaint)
        }
    }

    /**
     * Fills the whole character cell behind a visible glyph. Without media
     * colours the fill is grayscale from near-black to 75% white according to
     * cell brightness; with media colours the original hue is preserved while
     * its luminance follows the same range.
     */
    private fun drawCellFill(
        canvas: Canvas,
        col: Int,
        row: Int,
        brightness: Int,
        mediaColor: Int
    ) {
        fillPaint.color = pixelFillColor(brightness, mediaColor)
        val left = col * cellWidth
        val top = row * cellHeight
        canvas.drawRect(left, top, left + cellWidth, top + cellHeight, fillPaint)
    }

    private fun pixelFillColor(brightness: Int, mediaColor: Int): Int {
        val target = FILL_MIN + (
            brightness.coerceIn(0, 255) * (FILL_MAX - FILL_MIN) + 127
        ) / 255
        if (mediaColor == 0) {
            return (0xFF shl 24) or (target shl 16) or (target shl 8) or target
        }
        val r = (mediaColor ushr 16) and 0xFF
        val g = (mediaColor ushr 8) and 0xFF
        val b = mediaColor and 0xFF
        val luminance = ((r * 54 + g * 183 + b * 19) ushr 8).coerceAtLeast(1)
        val ratio = target.toFloat() / luminance
        val outR = (r * ratio).toInt().coerceIn(0, 255)
        val outG = (g * ratio).toInt().coerceIn(0, 255)
        val outB = (b * ratio).toInt().coerceIn(0, 255)
        return (0xFF shl 24) or (outR shl 16) or (outG shl 8) or outB
    }

    private fun withGlyphAlpha(sourceArgb: Int, glyphColorArgb: Int): Int {
        val alpha = (glyphColorArgb ushr 24) and 0xFF
        return (sourceArgb and 0x00FFFFFF) or (alpha shl 24)
    }

    private fun ensureDotBuffers(cellCount: Int) {
        for (level in 1 until DOT_LEVELS) {
            if (dotPositions[level].size < cellCount * 2) {
                dotPositions[level] = FloatArray(cellCount * 2)
            }
        }
        dotCounts.fill(0)
    }
}
