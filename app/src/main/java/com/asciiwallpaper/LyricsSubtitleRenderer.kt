package com.asciiwallpaper

import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Typeface
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * Draws the karaoke subtitles for the HAND and NOTHING styles directly on the
 * final canvas (after the ASCII filter), so the text stays crisp.
 *
 * Timeline model:
 *  - Text lines are indexed 0..N-1. A synced timeline may contain instrumental
 *    gap entries between text lines.
 *  - The window is a sliding list of rows: [top .. top+rowCount-1]. Before the
 *    first line starts the first line sits at the top (not dimmed); afterwards
 *    one already-sung line sits above the current line.
 *  - HAND shows 6 rows; NOTHING shows 4 rows inside the big glyph.
 *  - Each logical lyric line is wrapped into as many visual sub-lines as
 *    needed, so long lyrics are never squeezed horizontally. The vertical
 *    block is 1.5x taller than before; wrapping expands it further up to the
 *    available region, only tightening spacing or font size when required.
 *  - The current line is swept character by character: sung clusters are
 *    bold and sit between the unsung brightness and the active letter, the
 *    cluster being sung is extra bold and bright white, the next visible
 *    letter is a slightly softer white (between the active letter and the
 *    rest), and unsung clusters stay regular.
 */
class LyricsSubtitleRenderer(context: Context?) {
    private companion object {
        private const val FONT_ASSET = "fonts/JetBrainsMono-Regular.ttf"
        private const val SCROLL_NS = 320_000_000L
        private const val FADE_NS = 190_000_000L
        private const val DOTS_PERIOD_SECONDS = 1.18
        // Previous factors were 1.50 (HAND) and 1.45 (NOTHING); the block
        // now occupies 1.5x more vertical space at the same font size.
        private const val HAND_LINE_HEIGHT_FACTOR = 2.25f
        private const val NOTHING_LINE_HEIGHT_FACTOR = 2.175f
        private const val MIN_LINE_HEIGHT_FACTOR = 1.05f
        private const val WHITE_OPAQUE = -1
    }

    private val lyricTypeface: Typeface = if (context != null) {
        try {
            Typeface.createFromAsset(context.assets, FONT_ASSET)
        } catch (_: Throwable) {
            Typeface.create(Typeface.MONOSPACE, Typeface.NORMAL)
        }
    } else {
        Typeface.create(Typeface.MONOSPACE, Typeface.NORMAL)
    }

    private val regularPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        typeface = lyricTypeface
        textAlign = Paint.Align.LEFT
        isSubpixelText = true
    }
    private val boldPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        typeface = lyricTypeface
        textAlign = Paint.Align.LEFT
        isSubpixelText = true
        isFakeBoldText = true
    }
    private val extraPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        typeface = lyricTypeface
        textAlign = Paint.Align.LEFT
        isSubpixelText = true
        isFakeBoldText = true
        style = Paint.Style.FILL_AND_STROKE
        strokeJoin = Paint.Join.ROUND
        strokeCap = Paint.Cap.ROUND
    }
    private val dotPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
    }
    private val titlePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        typeface = lyricTypeface
        textAlign = Paint.Align.CENTER
        isSubpixelText = true
    }
    private val artistPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        typeface = lyricTypeface
        textAlign = Paint.Align.CENTER
        isSubpixelText = true
    }

    private data class Cluster(
        val from: Int,
        val to: Int,
        val startMs: Long,
        val endMs: Long,
        val advance: Float
    )

    private class VisualLine(
        val fromCluster: Int,
        val toCluster: Int,
        val width: Float
    )

    private class LineLayout(
        val clusters: List<Cluster>,
        val visuals: List<VisualLine>
    )

    private data class TimelineState(
        val started: Int,
        val gap: Boolean,
        val top: Int
    )

    private var stateLyrics: Lyrics? = null
    private var textLines: List<LyricLine> = emptyList()
    private val layoutCache = HashMap<Int, LineLayout>()
    private var layoutTextSize = -1f
    private var layoutMaxWidth = -1f
    private var visualCounts = IntArray(0)
    private var visualPrefix = IntArray(1)

    // Cached fit for the current lyrics/region/style so wrapping and height
    // balancing run once per track or orientation, not on every frame.
    private var fitLyrics: Lyrics? = null
    private var fitMaxWidth = -1f
    private var fitRowCount = -1
    private var fitRegionHeight = -1f
    private var fitBaseTextSize = -1f
    private var fitMaxFactor = -1f
    private var fitMinFactor = -1f
    private var fitTextSize = 0f
    private var fitLineHeight = 0f
    private var fitMaxUnits = 0

    private var targetTop = 0
    private var topPos = 0f
    private var animFromTop = 0f
    private var animStartNanos = 0L
    private var startedCount = 0
    private var gapActive = false

    // While the instrumental dots occupy the current-line slot, upcoming
    // lines slide down by one sub-line so that four upcoming lines stay
    // visible below the dots. When the next line starts they glide back up.
    private var gapInset = 0f
    private var gapInsetFrom = 0f
    private var gapInsetTarget = 0f
    private var gapInsetStartNanos = 0L
    private var insetAt = -1

    private var dotsFadeInStart = 0L
    private var dotsFadeOutStart = 0L
    private var dotsSlot = -1

    /** Resets all cached layout and animation state (for example on release). */
    fun reset() {
        stateLyrics = null
        textLines = emptyList()
        layoutCache.clear()
        layoutTextSize = -1f
        layoutMaxWidth = -1f
        visualCounts = IntArray(0)
        visualPrefix = IntArray(1)
        fitLyrics = null
        fitMaxWidth = -1f
        fitRowCount = -1
        fitRegionHeight = -1f
        fitBaseTextSize = -1f
        fitMaxFactor = -1f
        fitMinFactor = -1f
        fitTextSize = 0f
        fitLineHeight = 0f
        fitMaxUnits = 0
        targetTop = 0
        topPos = 0f
        animFromTop = 0f
        animStartNanos = 0L
        startedCount = 0
        gapActive = false
        gapInset = 0f
        gapInsetFrom = 0f
        gapInsetTarget = 0f
        gapInsetStartNanos = 0L
        insetAt = -1
        dotsFadeInStart = 0L
        dotsFadeOutStart = 0L
        dotsSlot = -1
    }

    /**
     * Draws the 6-line HAND subtitle block. [shift] is the animated 0..1
     * progress of the hands moving upward; the block fades in with it.
     */
    fun drawHand(
        canvas: Canvas,
        width: Int,
        height: Int,
        timeNanos: Long,
        lyrics: Lyrics,
        positionMs: Long,
        colorArgb: Int,
        shift: Float
    ) {
        if (width <= 1 || height <= 1) return
        val overlayAlpha = smoothstep(shift)
        if (overlayAlpha <= 0.01f) return
        val w = width.toFloat()
        val h = height.toFloat()
        val minDim = min(w, h)
        val labelSize = (minDim * 0.032f).coerceIn(10f, 32f)
        val baseTextSize = labelSize * 2f
        val margin = minDim * 0.045f
        val labelBlock = labelSize * 1.55f + margin * 1.35f
        val regionTop = h * 0.50f
        val regionBottom = (h - labelBlock).coerceAtLeast(regionTop + minDim * 0.12f)
        val regionHeight = (regionBottom - regionTop).coerceAtLeast(1f)
        val rowCount = 6
        val contentWidth = w * 0.90f
        val contentLeft = (w - contentWidth) * 0.5f
        prepare(lyrics, positionMs, timeNanos)
        if (!ensureLayout(
                lyrics = lyrics,
                maxWidth = contentWidth,
                rowCount = rowCount,
                regionHeight = regionHeight,
                baseTextSize = baseTextSize,
                maxLineHeightFactor = HAND_LINE_HEIGHT_FACTOR,
                minLineHeightFactor = MIN_LINE_HEIGHT_FACTOR
            )
        ) return
        if (fitTextSize < 6f) return
        drawWindow(
            canvas = canvas,
            timeNanos = timeNanos,
            positionMs = positionMs,
            rowCount = rowCount,
            clipLeft = contentLeft,
            clipRight = contentLeft + contentWidth,
            regionTop = regionTop,
            regionHeight = regionHeight,
            contentCenterX = w * 0.5f,
            contentWidth = contentWidth,
            lineHeight = fitLineHeight,
            textSize = fitTextSize,
            colorArgb = colorArgb,
            alpha = overlayAlpha
        )
    }

    /**
     * Draws the 4-line NOTHING subtitle block centered inside the main glyph,
     * padded away from the outline and clipped to the safe interior.
     */
    fun drawNothing(
        canvas: Canvas,
        width: Int,
        height: Int,
        timeNanos: Long,
        lyrics: Lyrics,
        positionMs: Long,
        colorArgb: Int,
        strokeWidth: Float
    ) {
        if (width <= 1 || height <= 1) return
        val w = width.toFloat()
        val h = height.toFloat()
        val minDim = min(w, h)
        val marginX = w * 0.060f
        val mainTop = h * 0.31f
        val mainHeight = h * 0.42f
        val mainBottom = mainTop + mainHeight
        val safeX = max(strokeWidth * 1.8f, w * 0.022f)
        val safeY = max(strokeWidth * 1.8f, h * 0.010f)
        val areaLeft = marginX + safeX
        val areaRight = w - marginX - safeX
        val areaTop = mainTop + safeY
        val areaBottom = mainBottom - safeY
        val areaWidth = areaRight - areaLeft
        val areaHeight = areaBottom - areaTop
        if (areaWidth <= 2f || areaHeight <= 2f) return
        val rowCount = 4
        val titleSize = (minDim * 0.032f).coerceIn(10f, 32f)
        val baseTextSize = titleSize * 2f
        prepare(lyrics, positionMs, timeNanos)
        if (!ensureLayout(
                lyrics = lyrics,
                maxWidth = areaWidth,
                rowCount = rowCount,
                regionHeight = areaHeight,
                baseTextSize = baseTextSize,
                maxLineHeightFactor = NOTHING_LINE_HEIGHT_FACTOR,
                minLineHeightFactor = MIN_LINE_HEIGHT_FACTOR
            )
        ) return
        if (fitTextSize < 6f) return
        drawWindow(
            canvas = canvas,
            timeNanos = timeNanos,
            positionMs = positionMs,
            rowCount = rowCount,
            clipLeft = areaLeft,
            clipRight = areaRight,
            regionTop = areaTop,
            regionHeight = areaHeight,
            contentCenterX = w * 0.5f,
            contentWidth = areaWidth,
            lineHeight = fitLineHeight,
            textSize = fitTextSize,
            colorArgb = colorArgb,
            alpha = 1f
        )
    }

    /**
     * Track title and artist in the upper-right free area beside the camera
     * capsule, at the same vertical center as that glyph and centered
     * horizontally between its right edge and the right screen edge.
     */
    fun drawNothingTitle(
        canvas: Canvas,
        width: Int,
        height: Int,
        title: String,
        artist: String,
        colorArgb: Int
    ) {
        if (width <= 1 || height <= 1) return
        val cleanTitle = title.trim()
        var cleanArtist = artist.trim()
        val shownTitleRaw = if (cleanTitle.isNotBlank()) {
            cleanTitle
        } else {
            cleanArtist.also { cleanArtist = "" }
        }
        if (shownTitleRaw.isBlank()) return
        val w = width.toFloat()
        val h = height.toFloat()
        val minDim = min(w, h)
        val marginX = w * 0.060f
        val topMargin = h * 0.045f
        val mainTop = h * 0.31f
        val mainHeight = h * 0.42f
        val mainBulge = mainHeight * 0.20f
        val baseTopWidth = minDim * 0.095f
        val baseTopHeight = minDim * 0.180f
        val maxTopHeight = (
            mainTop - topMargin - mainBulge * 0.62f - minDim * 0.018f
            ).coerceAtLeast(baseTopHeight)
        val topScale = 2.5f.coerceAtMost(maxTopHeight / baseTopHeight)
            .coerceAtLeast(1f)
        val topWidth = baseTopWidth * topScale
        val topHeight = baseTopHeight * topScale
        val capsuleRight = marginX + topWidth
        val capsuleCenterY = topMargin + topHeight * 0.5f
        val gap = minDim * 0.024f
        val maxWidth = w - capsuleRight - gap * 2f
        if (maxWidth <= 4f) return
        // Horizontally centred between the capsule's right edge and the right
        // edge of the screen.
        val centerX = (capsuleRight + w) * 0.5f
        val left = capsuleRight + gap
        val right = w - gap
        val titleSize = (minDim * 0.032f).coerceIn(10f, 32f)
        val artistSize = (titleSize * 0.78f).coerceAtLeast(7f)
        try {
            titlePaint.textSize = titleSize
            titlePaint.color = colorArgb
            titlePaint.textAlign = Paint.Align.CENTER
            artistPaint.textSize = artistSize
            artistPaint.color = withAlpha(colorArgb, 0.82f)
            artistPaint.textAlign = Paint.Align.CENTER
            val titleFit = fitTitleLine(titlePaint, shownTitleRaw, maxWidth)
            val artistFit = if (cleanArtist.isNotBlank()) {
                fitTitleLine(artistPaint, cleanArtist, maxWidth)
            } else {
                null
            }
            val titleFm = titlePaint.fontMetrics
            val titleBox = titleSize * 1.15f
            val artistBox = artistSize * 1.15f
            val gapBox = if (artistFit != null) titleSize * 0.10f else 0f
            val totalHeight = titleBox + gapBox + if (artistFit != null) artistBox else 0f
            val blockTop = capsuleCenterY - totalHeight * 0.5f
            val titleCenter = blockTop + titleBox * 0.5f
            val titleBaseline = titleCenter - (titleFm.ascent + titleFm.descent) * 0.5f
            canvas.save()
            try {
                canvas.clipRect(left, topMargin * 0.5f, right, topMargin + topHeight)
                canvas.save()
                try {
                    canvas.translate(centerX, titleBaseline)
                    if (titleFit.second < 1f) canvas.scale(titleFit.second, 1f)
                    canvas.drawText(titleFit.first, 0f, 0f, titlePaint)
                } finally {
                    canvas.restore()
                }
                if (artistFit != null) {
                    val artistFm = artistPaint.fontMetrics
                    val artistCenter = blockTop + titleBox + gapBox + artistBox * 0.5f
                    val artistBaseline = artistCenter -
                        (artistFm.ascent + artistFm.descent) * 0.5f
                    canvas.save()
                    try {
                        canvas.translate(centerX, artistBaseline)
                        if (artistFit.second < 1f) canvas.scale(artistFit.second, 1f)
                        canvas.drawText(artistFit.first, 0f, 0f, artistPaint)
                    } finally {
                        canvas.restore()
                    }
                }
            } finally {
                canvas.restore()
            }
        } catch (_: Throwable) {
            // A cosmetic title must never abort the frame.
        }
    }

    private fun fitTitleLine(
        paint: Paint,
        raw: String,
        maxWidth: Float
    ): Pair<String, Float> {
        var shown = raw.trim()
        if (shown.length > 120) shown = shown.take(119) + "\u2026"
        var measured = paint.measureText(shown)
        // Avoid microscopic text from extremely long titles: trim until the
        // horizontal scale stays above ~0.6 of the normal glyph width.
        if (measured > maxWidth / 0.60f && shown.length > 6) {
            val keep = ((maxWidth / 0.60f) / measured * shown.length)
                .toInt().coerceIn(4, shown.length - 1)
            shown = shown.take(keep).trimEnd() + "\u2026"
            measured = paint.measureText(shown)
        }
        val scaleX = if (measured > maxWidth && measured > 0f) {
            maxWidth / measured
        } else {
            1f
        }
        return shown to scaleX
    }

    // ------------------------------------------------------------------
    // Layout fitting and text wrapping
    // ------------------------------------------------------------------

    private fun ensureLayout(
        lyrics: Lyrics,
        maxWidth: Float,
        rowCount: Int,
        regionHeight: Float,
        baseTextSize: Float,
        maxLineHeightFactor: Float,
        minLineHeightFactor: Float
    ): Boolean {
        if (fitLyrics === lyrics &&
            fitMaxWidth == maxWidth &&
            fitRowCount == rowCount &&
            fitRegionHeight == regionHeight &&
            fitBaseTextSize == baseTextSize &&
            fitMaxFactor == maxLineHeightFactor &&
            fitMinFactor == minLineHeightFactor &&
            fitTextSize > 0f &&
            layoutTextSize == fitTextSize &&
            layoutMaxWidth == maxWidth
        ) {
            return true
        }
        if (textLines.isEmpty()) return false
        var size = baseTextSize
        var lineHeight: Float
        var maxUnits: Int
        var attempts = 0
        while (true) {
            rebuildLayouts(size, maxWidth)
            maxUnits = maxWindowUnits(rowCount)
            if (maxUnits <= 0) return false
            val desired = size * maxLineHeightFactor
            val minHeight = size * minLineHeightFactor
            val available = regionHeight / maxUnits
            if (desired <= available) {
                lineHeight = desired
                break
            }
            if (available >= minHeight) {
                lineHeight = available
                break
            }
            // Even the tightest spacing is too tall: shrink the font, rewrap
            // (fewer sub-lines may now fit per row), and try again.
            if (attempts >= 5 || size <= 6f) {
                lineHeight = max(available, 1f)
                break
            }
            val scale = (available / minHeight).coerceIn(0.2f, 0.99f)
            val next = max(6f, size * scale * 0.97f)
            if (next >= size - 0.01f) {
                lineHeight = max(available, 1f)
                break
            }
            size = next
            attempts++
        }
        fitLyrics = lyrics
        fitMaxWidth = maxWidth
        fitRowCount = rowCount
        fitRegionHeight = regionHeight
        fitBaseTextSize = baseTextSize
        fitMaxFactor = maxLineHeightFactor
        fitMinFactor = minLineHeightFactor
        fitTextSize = size
        fitLineHeight = lineHeight
        fitMaxUnits = maxUnits
        return true
    }

    private fun rebuildLayouts(textSize: Float, maxWidth: Float) {
        configurePaints(textSize)
        layoutTextSize = textSize
        layoutMaxWidth = maxWidth
        layoutCache.clear()
        val n = textLines.size
        val counts = IntArray(n)
        for (i in 0 until n) {
            val layout = buildLayout(textLines[i])
            layoutCache[i] = layout
            counts[i] = layout.visuals.size.coerceAtLeast(1)
        }
        visualCounts = counts
        val prefix = IntArray(n + 1)
        for (i in 0 until n) {
            prefix[i + 1] = prefix[i] + counts[i]
        }
        visualPrefix = prefix
    }

    private fun maxWindowUnits(rowCount: Int): Int {
        val n = visualCounts.size
        if (n == 0) return 0
        val window = rowCount.coerceAtLeast(1)
        // Keep at least the classic row count of vertical units so the block
        // keeps a stable height and instrumental dots always have a slot,
        // even for a one-line lyric.
        var best = window
        var sum = 0
        for (i in 0 until n) {
            sum += visualCounts[i]
            if (i >= window) sum -= visualCounts[i - window]
            if (i >= window - 1 && sum > best) best = sum
        }
        if (n < window) {
            best = max(best, visualPrefix[n])
        }
        // During an instrumental gap the window shows one sung line, the
        // dots and up to (window - 2) upcoming lines shifted down by one
        // visual unit. Reserve enough visual rows for that arrangement too.
        for (gapStarted in 0..n) {
            if (gapStarted == 0) {
                val last = min(n - 1, window - 2)
                val units = if (last >= 0) {
                    1 + visualPrefix[last + 1]
                } else {
                    1
                }
                if (units > best) best = units
            } else {
                val prevUnits = visualCounts[gapStarted - 1]
                val last = min(n - 1, gapStarted + window - 3)
                var units = prevUnits + 1
                if (last >= gapStarted) {
                    units += visualPrefix[last + 1] -
                        visualPrefix[gapStarted]
                }
                if (units > best) best = units
            }
        }
        return best.coerceAtLeast(1)
    }

    private fun windowUnits(startRow: Int, rowCount: Int): Int {
        val n = visualCounts.size
        if (n == 0) return 0
        val from = startRow.coerceIn(0, n - 1)
        val to = min(n, from + rowCount.coerceAtLeast(1))
        return (visualPrefix[to] - visualPrefix[from]).coerceAtLeast(1)
    }

    private fun prefixAt(row: Int): Int {
        val n = visualCounts.size
        return when {
            row <= 0 -> 0
            row >= n -> visualPrefix[n]
            else -> visualPrefix[row]
        }
    }

    // ------------------------------------------------------------------
    // Timeline state and animation
    // ------------------------------------------------------------------

    private fun timelineAt(lyrics: Lyrics, positionMs: Long): TimelineState {
        var started = 0
        var gap = false
        for (entry in lyrics.lines) {
            if (entry.timeMs > positionMs) break
            if (entry.gap) {
                gap = true
            } else {
                started++
                gap = false
            }
        }
        val top = if (gap) max(0, started - 1) else max(0, started - 2)
        return TimelineState(started, gap, top)
    }

    private fun prepare(
        lyrics: Lyrics,
        positionMs: Long,
        timeNanos: Long
    ) {
        if (stateLyrics !== lyrics) {
            // A refreshed repository object with identical lines is still the
            // same logical track: keep the running scroll/fade animation.
            val sameContent = stateLyrics?.lines == lyrics.lines
            stateLyrics = lyrics
            if (!sameContent) {
                textLines = lyrics.lines.filter { !it.gap }
                layoutCache.clear()
                layoutTextSize = -1f
                layoutMaxWidth = -1f
                visualCounts = IntArray(0)
                visualPrefix = IntArray(1)
                fitLyrics = null
                val initial = timelineAt(lyrics, positionMs)
                startedCount = initial.started
                gapActive = initial.gap
                targetTop = initial.top
                topPos = targetTop.toFloat()
                animFromTop = topPos
                animStartNanos = 0L
                gapInset = if (initial.gap) 1f else 0f
                gapInsetFrom = gapInset
                gapInsetTarget = gapInset
                gapInsetStartNanos = 0L
                insetAt = if (initial.gap) initial.started else -1
                dotsFadeInStart = 0L
                dotsFadeOutStart = 0L
                dotsSlot = if (initial.gap) initial.started else -1
                return
            }
        }

        val state = timelineAt(lyrics, positionMs)

        if (state.gap && !gapActive) {
            dotsFadeInStart = timeNanos
            dotsFadeOutStart = 0L
            dotsSlot = state.started
            insetAt = state.started
            gapInsetFrom = gapInset
            gapInsetTarget = 1f
            gapInsetStartNanos = timeNanos
            gapActive = true
            startedCount = state.started
        } else if (!state.gap && gapActive) {
            dotsFadeOutStart = timeNanos
            dotsFadeInStart = 0L
            insetAt = startedCount
            gapInsetFrom = gapInset
            gapInsetTarget = 0f
            gapInsetStartNanos = timeNanos
            gapActive = false
            startedCount = state.started
        } else if (!state.gap) {
            startedCount = state.started
        }

        if (state.top != targetTop) {
            val delta = abs(state.top - targetTop)
            if (delta > 1) {
                topPos = state.top.toFloat()
                animFromTop = topPos
                animStartNanos = 0L
            } else {
                animFromTop = topPos
                animStartNanos = timeNanos
            }
            targetTop = state.top
        }
        if (animStartNanos != 0L) {
            val elapsed = timeNanos - animStartNanos
            if (elapsed <= 0L) {
                topPos = animFromTop
            } else {
                val t = (elapsed.toFloat() / SCROLL_NS).coerceIn(0f, 1f)
                val eased = t * t * (3f - 2f * t)
                topPos = animFromTop + (targetTop - animFromTop) * eased
                if (t >= 1f) {
                    topPos = targetTop.toFloat()
                    animStartNanos = 0L
                }
            }
        } else {
            topPos = targetTop.toFloat()
        }

        if (gapInset != gapInsetTarget) {
            val elapsed = timeNanos - gapInsetStartNanos
            val t = (elapsed.toFloat() / SCROLL_NS).coerceIn(0f, 1f)
            val eased = t * t * (3f - 2f * t)
            gapInset = gapInsetFrom + (gapInsetTarget - gapInsetFrom) * eased
            if (t >= 1f) {
                gapInset = gapInsetTarget
                gapInsetStartNanos = 0L
                if (gapInsetTarget == 0f) insetAt = -1
            }
        } else if (gapInsetTarget == 0f) {
            insetAt = -1
        }
    }

    // ------------------------------------------------------------------
    // Drawing
    // ------------------------------------------------------------------

    private fun configurePaints(textSize: Float) {
        regularPaint.textSize = textSize
        boldPaint.textSize = textSize
        extraPaint.textSize = textSize
        extraPaint.strokeWidth = max(1f, textSize * 0.032f)
    }

    private fun drawWindow(
        canvas: Canvas,
        timeNanos: Long,
        positionMs: Long,
        rowCount: Int,
        clipLeft: Float,
        clipRight: Float,
        regionTop: Float,
        regionHeight: Float,
        contentCenterX: Float,
        contentWidth: Float,
        lineHeight: Float,
        textSize: Float,
        colorArgb: Int,
        alpha: Float
    ) {
        configurePaints(textSize)
        val totalLines = textLines.size
        if (totalLines <= 0) return
        val fm = regularPaint.fontMetrics
        val baselineShift = -(fm.ascent + fm.descent) * 0.5f
        val maxTop = max(0, totalLines - 1)
        val clampedTop = topPos.coerceIn(0f, maxTop.toFloat())
        val topIndex = floor(clampedTop).toInt().coerceIn(0, maxTop)
        val frac = (clampedTop - topIndex).coerceIn(0f, 1f)
        val blockUnits = if (fitMaxUnits > 0) {
            fitMaxUnits
        } else {
            maxWindowUnits(rowCount).coerceAtLeast(rowCount)
        }
        val blockHeight = blockUnits * lineHeight
        // Use the fixed per-track block height instead of the current
        // window's visual height. Wrapped lines change how many visual rows
        // are visible at once; keeping the block anchored prevents the whole
        // lyric area from jumping vertically when such a line scrolls out.
        val blockTop = regionTop +
            ((regionHeight - blockHeight) * 0.5f).coerceAtLeast(0f)
        val clipTop = blockTop
        val clipBottom = blockTop + blockHeight
        val scrollUnits = frac * visualCounts.getOrElse(topIndex) { 0 }.toFloat()
        val topPrefix = visualPrefix.getOrElse(topIndex) { 0 }

        canvas.save()
        try {
            canvas.clipRect(clipLeft, clipTop, clipRight, clipBottom)
            // Dots are painted first so lines sliding past them (entering or
            // leaving the instrumental slot) smoothly cover the dots.
            if (gapActive && dotsSlot >= 0) {
                val fade = if (dotsFadeInStart != 0L) {
                    smoothstep(
                        ((timeNanos - dotsFadeInStart).toFloat() / FADE_NS)
                            .coerceIn(0f, 1f)
                    )
                } else {
                    1f
                }
                if (fade > 0.01f) {
                    val dotsTopUnits = prefixAt(dotsSlot) - topPrefix - scrollUnits
                    val centerY = blockTop + (dotsTopUnits + 0.5f) * lineHeight
                    drawDots(
                        canvas,
                        contentCenterX,
                        centerY,
                        textSize,
                        colorArgb,
                        alpha * fade,
                        timeNanos
                    )
                }
            } else if (dotsFadeOutStart != 0L && dotsSlot >= 0) {
                val elapsed = timeNanos - dotsFadeOutStart
                if (elapsed in 0 until FADE_NS) {
                    val fade = 1f - smoothstep(
                        (elapsed.toFloat() / FADE_NS).coerceIn(0f, 1f)
                    )
                    val dotsTopUnits = prefixAt(dotsSlot) - topPrefix - scrollUnits
                    val centerY = blockTop + (dotsTopUnits + 0.5f) * lineHeight
                    drawDots(
                        canvas,
                        contentCenterX,
                        centerY,
                        textSize,
                        colorArgb,
                        alpha * fade,
                        timeNanos
                    )
                }
            }
            val firstRow = max(0, topIndex - 1)
            val lastRow = min(totalLines - 1, topIndex + rowCount + 1)
            for (row in firstRow..lastRow) {
                if (row < 0 || row >= totalLines) continue
                val slot = row - topPos +
                    if (insetAt >= 0 && row >= insetAt) gapInset else 0f
                if (slot < -1.5f || slot > rowCount + 1.5f) continue
                val layout = layoutCache[row] ?: buildLayout(textLines[row])
                val visuals = layout.visuals
                if (visuals.isEmpty()) continue
                val rowSegStart = prefixAt(row) - topPrefix - scrollUnits
                val shiftedSegStart = rowSegStart +
                    if (insetAt >= 0 && row >= insetAt) gapInset else 0f
                val rowTopY = blockTop + shiftedSegStart * lineHeight
                val firstCenter = rowTopY + lineHeight * 0.5f
                val lastCenter = rowTopY + (visuals.size - 0.5f) * lineHeight
                if (lastCenter < clipTop - lineHeight ||
                    firstCenter > clipBottom + lineHeight
                ) continue
                val line = textLines[row]
                var dim = 1f
                // Already-sung lines scrolling to the top keep the same
                // base brightness as the other lines. Only the transient
                // bottom unsung preview is toned down, unless it is the last
                // line of the song; tying this to the row's current slot
                // keeps the brightness transition smooth while scrolling.
                if (row >= startedCount && row < totalLines - 1 &&
                    slot > rowCount - 2f
                ) {
                    val bottomBlend = (slot - (rowCount - 2f)).coerceIn(0f, 1f)
                    dim *= 1f - 0.5f * bottomBlend
                }
                val factor = alpha * dim
                if (factor <= 0.002f) continue
                drawLyricLine(
                    canvas = canvas,
                    line = line,
                    layout = layout,
                    lineIndex = row,
                    centerX = contentCenterX,
                    rowTopY = rowTopY,
                    lineHeight = lineHeight,
                    maxWidth = contentWidth,
                    colorArgb = colorArgb,
                    alphaFactor = factor,
                    positionMs = positionMs,
                    baselineShift = baselineShift
                )
            }
        } finally {
            canvas.restore()
        }
    }

    private fun drawLyricLine(
        canvas: Canvas,
        line: LyricLine,
        layout: LineLayout,
        lineIndex: Int,
        centerX: Float,
        rowTopY: Float,
        lineHeight: Float,
        maxWidth: Float,
        colorArgb: Int,
        alphaFactor: Float,
        positionMs: Long,
        baselineShift: Float
    ) {
        val clusters = layout.clusters
        val visuals = layout.visuals
        if (clusters.isEmpty() || visuals.isEmpty()) return
        val isSungLine = if (gapActive) {
            lineIndex < startedCount
        } else {
            startedCount > 0 && lineIndex < startedCount - 1
        }
        val isCurrentLine = !gapActive && startedCount > 0 &&
            lineIndex == startedCount - 1
        val text = line.text
        // Brightness hierarchy for the karaoke sweep:
        //   - the letter currently being sung is pure bright white;
        //   - the next visible letter is slightly less white, halfway
        //     between the active letter and the rest of the text;
        //   - the already-sung part of the current line sits between the
        //     unsung text and the active letter;
        //   - unsung text keeps the normal glyph colour.
        // With a pure-white glyph colour there is no headroom above normal
        // white, so the ordinary letters are toned down slightly on the
        // brightness scale to keep the whole hierarchy visible.
        val nearWhite = isNearWhite(colorArgb)
        val normalPaintColor = if (nearWhite) {
            withAlpha(colorArgb, alphaFactor * 0.78f)
        } else {
            withAlpha(colorArgb, alphaFactor)
        }
        val sungPaintColor = if (nearWhite) {
            withAlpha(WHITE_OPAQUE, alphaFactor * 0.85f)
        } else {
            withAlpha(blendTowardWhite(colorArgb, 0.35f), alphaFactor)
        }
        val nextPaintColor = if (nearWhite) {
            withAlpha(WHITE_OPAQUE, alphaFactor * 0.90f)
        } else {
            withAlpha(blendTowardWhite(colorArgb, 0.62f), alphaFactor)
        }
        val activePaintColor = withAlpha(WHITE_OPAQUE, alphaFactor)
        regularPaint.color = normalPaintColor
        boldPaint.color = normalPaintColor
        extraPaint.color = normalPaintColor
        val activeCluster = if (isCurrentLine) {
            activeClusterIndex(text, clusters, positionMs)
        } else {
            -1
        }
        val nextCluster = if (activeCluster >= 0) {
            nextVisibleClusterIndex(text, clusters, activeCluster)
        } else {
            -1
        }
        for (vIndex in visuals.indices) {
            val visual = visuals[vIndex]
            val width = visual.width
            if (width <= 0f) continue
            val scaleX = if (width > maxWidth) maxWidth / width else 1f
            val baselineY = rowTopY + (vIndex + 0.5f) * lineHeight + baselineShift
            canvas.save()
            try {
                canvas.translate(centerX, baselineY)
                if (scaleX < 1f) canvas.scale(scaleX, 1f)
                var x = -width * 0.5f
                for (ci in visual.fromCluster until visual.toCluster) {
                    val cluster = clusters[ci]
                    val alreadySung = positionMs >= cluster.endMs
                    val paint = when {
                        isSungLine -> boldPaint
                        !isCurrentLine -> regularPaint
                        ci == activeCluster -> extraPaint
                        ci == nextCluster -> regularPaint
                        alreadySung -> boldPaint
                        else -> regularPaint
                    }
                    paint.color = when {
                        isSungLine || !isCurrentLine -> normalPaintColor
                        ci == activeCluster -> activePaintColor
                        ci == nextCluster -> nextPaintColor
                        alreadySung -> sungPaintColor
                        else -> normalPaintColor
                    }
                    if (cluster.to > cluster.from) {
                        canvas.drawText(text, cluster.from, cluster.to, x, 0f, paint)
                    }
                    x += cluster.advance
                }
            } finally {
                canvas.restore()
            }
        }
    }

    private fun activeClusterIndex(
        text: String,
        clusters: List<Cluster>,
        positionMs: Long
    ): Int {
        var lastVisible = -1
        for (i in clusters.indices) {
            val cluster = clusters[i]
            if (positionMs < cluster.startMs) break
            if (isSpaceCluster(text, cluster)) continue
            if (positionMs < cluster.endMs) return i
            // Word-level timings can leave short gaps between letters (or
            // between words). Keep the last sung letter bright until the next
            // letter actually starts so the highlight never blinks off.
            lastVisible = i
        }
        return lastVisible
    }

    private fun nextVisibleClusterIndex(
        text: String,
        clusters: List<Cluster>,
        from: Int
    ): Int {
        var i = from + 1
        while (i < clusters.size) {
            if (!isSpaceCluster(text, clusters[i])) return i
            i++
        }
        return -1
    }

    private fun isNearWhite(color: Int): Boolean {
        val r = (color ushr 16) and 0xFF
        val g = (color ushr 8) and 0xFF
        val b = color and 0xFF
        return min(r, min(g, b)) >= 200
    }

    private fun blendTowardWhite(color: Int, amount: Float): Int {
        val t = amount.coerceIn(0f, 1f)
        val r = (color ushr 16) and 0xFF
        val g = (color ushr 8) and 0xFF
        val b = color and 0xFF
        val nr = (r + (255 - r) * t).roundToInt().coerceIn(0, 255)
        val ng = (g + (255 - g) * t).roundToInt().coerceIn(0, 255)
        val nb = (b + (255 - b) * t).roundToInt().coerceIn(0, 255)
        return (color and 0xFF000000.toInt()) or (nr shl 16) or (ng shl 8) or nb
    }

    private fun drawDots(
        canvas: Canvas,
        centerX: Float,
        centerY: Float,
        textSize: Float,
        colorArgb: Int,
        alpha: Float,
        timeNanos: Long
    ) {
        if (alpha <= 0.01f) return
        val radius = textSize * 0.105f
        val spacing = textSize * 0.46f
        val amplitude = textSize * 0.24f
        val baseY = centerY + textSize * 0.06f
        dotPaint.color = withAlpha(colorArgb, alpha)
        val seconds = timeNanos / 1_000_000_000.0
        val cycle = ((seconds / DOTS_PERIOD_SECONDS) % 1.0).toFloat()
        for (i in 0..2) {
            var phase = (cycle + i / 3f) % 1f
            if (phase < 0f) phase += 1f
            // Smooth rise and fall (zero velocity at the bottom and the top).
            val lift = (0.5f - 0.5f * cos(2f * PI.toFloat() * phase))
                .coerceIn(0f, 1f)
            val x = centerX + (i - 1) * spacing
            val y = baseY - lift * amplitude
            canvas.drawCircle(x, y, radius, dotPaint)
        }
    }

    // ------------------------------------------------------------------
    // Line layout, wrapping and character timing
    // ------------------------------------------------------------------

    private fun buildLayout(line: LyricLine): LineLayout {
        val text = line.text
        if (text.isEmpty()) return LineLayout(emptyList(), emptyList())
        val ranges = buildClusters(text)
        val count = ranges.size
        if (count == 0) return LineLayout(emptyList(), emptyList())
        val froms = IntArray(count) { ranges[it].first }
        val tos = IntArray(count) { ranges[it].last + 1 }
        val advances = FloatArray(count)
        val weights = FloatArray(count)
        for (i in 0 until count) {
            val adv = regularPaint.measureText(text, froms[i], tos[i])
                .coerceAtLeast(0f)
            advances[i] = adv
            weights[i] = clusterWeight(text, froms[i], tos[i])
        }
        val starts = LongArray(count) { -1L }
        val ends = LongArray(count) { -1L }
        val words = line.words
        val lineFillEnd = max(line.fillEndMs, line.timeMs + 1L)
        if (words != null && words.isNotEmpty()) {
            for (word in words) {
                if (word.to <= word.from) continue
                val indices = ArrayList<Int>(4)
                for (i in 0 until count) {
                    if (tos[i] <= word.from) continue
                    if (froms[i] >= word.to) break
                    indices.add(i)
                }
                if (indices.isEmpty()) continue
                var totalWeight = 0f
                for (idx in indices) totalWeight += weights[idx]
                if (totalWeight <= 0f) totalWeight = indices.size.toFloat()
                val wordStart = max(line.timeMs, word.startMs)
                val wordEnd = max(wordStart + 1L, word.endMs)
                val duration = (wordEnd - wordStart).toFloat()
                var acc = 0f
                for (idx in indices) {
                    val start = wordStart + (duration * acc / totalWeight).toLong()
                    acc += weights[idx]
                    val end = wordStart + (duration * acc / totalWeight).toLong()
                    starts[idx] = start
                    ends[idx] = max(start + 1L, end)
                }
            }
            var i = 0
            while (i < count) {
                if (starts[i] >= 0L) {
                    i++
                    continue
                }
                var j = i
                while (j < count && starts[j] < 0L) j++
                val from = if (i > 0 && ends[i - 1] >= 0L) {
                    ends[i - 1]
                } else {
                    line.timeMs
                }
                val to = if (j < count) {
                    max(from + 1L, starts[j])
                } else {
                    max(from + 1L, lineFillEnd)
                }
                var totalWeight = 0f
                for (k in i until j) totalWeight += weights[k]
                if (totalWeight <= 0f) totalWeight = (j - i).toFloat()
                val span = max(1L, to - from).toFloat()
                var acc = 0f
                for (k in i until j) {
                    val start = from + (span * acc / totalWeight).toLong()
                    acc += weights[k]
                    val end = from + (span * acc / totalWeight).toLong()
                    starts[k] = start
                    ends[k] = max(start + 1L, end)
                }
                i = j
            }
        } else {
            val lineStart = line.timeMs
            val lineEnd = lineFillEnd
            var totalWeight = 0f
            for (w in weights) totalWeight += w
            if (totalWeight <= 0f) totalWeight = count.toFloat()
            val span = (lineEnd - lineStart).toFloat()
            var acc = 0f
            for (i in 0 until count) {
                val start = lineStart + (span * acc / totalWeight).toLong()
                acc += weights[i]
                val end = lineStart + (span * acc / totalWeight).toLong()
                starts[i] = start
                ends[i] = max(start + 1L, end)
            }
        }
        val clusters = ArrayList<Cluster>(count)
        for (i in 0 until count) {
            var start = starts[i]
            if (start < 0L) start = line.timeMs
            var end = ends[i]
            if (end <= start) end = start + 1L
            clusters.add(
                Cluster(
                    from = froms[i],
                    to = tos[i],
                    startMs = start,
                    endMs = end,
                    advance = advances[i]
                )
            )
        }
        val visuals = wrapClusters(text, clusters, layoutMaxWidth)
        return LineLayout(clusters, visuals)
    }

    private fun wrapClusters(
        text: String,
        clusters: List<Cluster>,
        maxWidth: Float
    ): List<VisualLine> {
        val out = ArrayList<VisualLine>()
        val n = clusters.size
        if (n == 0) return out
        val limit = maxWidth.coerceAtLeast(1f)
        var i = 0
        while (i < n) {
            while (i < n && isSpaceCluster(text, clusters[i])) i++
            if (i >= n) break
            val start = i
            var j = i
            var width = 0f
            var lastBreak = -1
            while (j < n) {
                val cluster = clusters[j]
                val space = isSpaceCluster(text, cluster)
                if (j > start && width + cluster.advance > limit) {
                    if (space) {
                        break
                    }
                    if (lastBreak > start) {
                        j = lastBreak
                        break
                    }
                    break
                }
                if (space) lastBreak = j
                width += cluster.advance
                j++
            }
            var end = j
            while (end > start && isSpaceCluster(text, clusters[end - 1])) end--
            if (end <= start) {
                i = if (j > start) j else start + 1
                continue
            }
            var measured = 0f
            for (k in start until end) measured += clusters[k].advance
            out.add(VisualLine(start, end, measured))
            i = if (j > start) j else start + 1
        }
        return out
    }

    private fun isSpaceCluster(text: String, cluster: Cluster): Boolean {
        if (cluster.to <= cluster.from) return true
        for (i in cluster.from until cluster.to) {
            if (!text[i].isWhitespace()) return false
        }
        return true
    }

    private fun clusterWeight(text: String, from: Int, to: Int): Float {
        if (from >= to) return 0.2f
        var allSpace = true
        for (i in from until to) {
            if (!text[i].isWhitespace()) {
                allSpace = false
                break
            }
        }
        if (allSpace) return 0.25f
        var codePoints = 0
        var i = from
        while (i < to) {
            val cp = text.codePointAt(i)
            codePoints++
            i += Character.charCount(cp)
        }
        return max(1, codePoints).toFloat()
    }

    private fun buildClusters(text: String): List<IntRange> {
        val out = ArrayList<IntRange>()
        val length = text.length
        var i = 0
        while (i < length) {
            val start = i
            val cp = text.codePointAt(i)
            i += Character.charCount(cp)
            var joinNext = cp == 0x200D
            while (i < length) {
                val next = text.codePointAt(i)
                if (joinNext || isClusterExtend(next)) {
                    i += Character.charCount(next)
                    joinNext = next == 0x200D
                } else {
                    break
                }
            }
            out.add(start until i)
        }
        return out
    }

    private fun isClusterExtend(cp: Int): Boolean {
        if (cp == 0x200D) return true
        if (cp in 0xFE00..0xFE0F) return true
        if (cp in 0xE0100..0xE01EF) return true
        if (cp in 0x1F3FB..0x1F3FF) return true
        val type = Character.getType(cp)
        return type == Character.NON_SPACING_MARK.toInt() ||
            type == Character.COMBINING_SPACING_MARK.toInt() ||
            type == Character.ENCLOSING_MARK.toInt()
    }

    private fun withAlpha(color: Int, factor: Float): Int {
        val baseAlpha = (color ushr 24) and 0xFF
        val alpha = (baseAlpha * factor.coerceIn(0f, 1f)).roundToInt()
            .coerceIn(0, 255)
        return (color and 0x00FFFFFF) or (alpha shl 24)
    }

    private fun smoothstep(value: Float): Float {
        val t = value.coerceIn(0f, 1f)
        return t * t * (3f - 2f * t)
    }
}
