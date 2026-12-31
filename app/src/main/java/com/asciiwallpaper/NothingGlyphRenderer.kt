package com.asciiwallpaper

import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import java.util.Random
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin

/**
 * The requested "нафинг" glyph scene.
 *
 * Geometry follows the final specification:
 *  - the top glyph is a vertical capsule pinned near the top-left corner;
 *  - the main glyph spans almost the whole width, is about one third of the
 *    screen high, has one full-width dome on top and the same dome on the
 *    bottom, and has the upper third of its right edge opened (not notched
 *    inward);
 *  - the two bottom glyphs are pinned to the bottom with a compact gap;
 *  - every outline uses the same stroke weight;
 *  - THIN, THICK and EXTRA_THICK modes change that weight together.
 *
 * Unlit elements are not drawn at all. Charging plays a one-shot bottom-to-top
 * flash, then keeps the lower battery meter while the main glyph and camera
 * capsule breathe every two seconds. Unlocking flashes all four glyphs, or
 * only the two upper ones while charging. Music uses a fast random light
 * script, and the REST idle mode keeps every glyph hidden until one of those
 * events needs them.
 */
class NothingGlyphRenderer {
    private val strokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
        strokeJoin = Paint.Join.ROUND
    }
    private val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
    }
    private val path = Path()
    private val rect = RectF()

    private var chargeStartTime = -1f
    private var lastCharging = false
    private val glyphLevels = FloatArray(4)
    private val randomTargets = FloatArray(4)
    private val alpha = FloatArray(4)
    private val random = Random(System.nanoTime())
    private var randomScriptSlot = Long.MIN_VALUE

    fun draw(
        canvas: Canvas,
        width: Int,
        height: Int,
        timeSeconds: Float,
        charging: Boolean,
        batteryPercent: Int,
        musicPlaying: Boolean,
        weight: NothingGlyphWeight,
        idleMode: NothingIdleMode,
        unlockAgeSeconds: Float
    ) {
        if (width <= 1 || height <= 1) return
        val minDim = min(width, height).toFloat()
        val time = timeSeconds.coerceAtLeast(0f)

        if (charging && !lastCharging) chargeStartTime = time
        if (!charging) chargeStartTime = -1f
        lastCharging = charging

        val target = (batteryPercent / 100f).coerceIn(0f, 1f)
        val fill = chargeFill(time, charging, target)
        val chargeElapsed = if (chargeStartTime >= 0f) {
            (time - chargeStartTime).coerceAtLeast(0f)
        } else {
            0f
        }
        // A short all-glyph fade-out, then a fast bottom-to-top pulse. Each
        // glyph reaches its peak exactly when the next one starts rising, so
        // the hand-off is continuous instead of a sequence of separate blinks.
        val chargeFadeOutDuration = 0.16f
        val chargeFlashHalfDuration = 0.16f
        val chargeIntroDuration = chargeFadeOutDuration +
            chargeFlashHalfDuration * 5f
        val chargingIntro = charging && chargeElapsed < chargeIntroDuration

        alpha.fill(0f)
        when {
            charging -> {
                if (chargingIntro) {
                    // When the charger is connected every glyph fades away
                    // first. Then a bright pulse travels from the bottom dot,
                    // through the bar and the main glyph, up to the camera
                    // capsule. Each glyph's rise and fall are smooth, and the
                    // next glyph starts rising at the exact moment the previous
                    // one starts fading. The pulse has already left the top
                    // glyph when the intro ends.
                    val fadeOut = 1f -
                        smoothstep(chargeElapsed / chargeFadeOutDuration)
                    for (element in 0..3) {
                        val start = chargeFadeOutDuration +
                            (3 - element) * chargeFlashHalfDuration
                        val flash = flashEnvelope(
                            chargeElapsed,
                            start,
                            chargeFlashHalfDuration
                        )
                        alpha[element] = max(fadeOut, flash)
                    }
                } else {
                    val stableElapsed =
                        (chargeElapsed - chargeIntroDuration)
                            .coerceAtLeast(0f)
                    val appear = smoothstep(
                        (stableElapsed / 0.30f).coerceIn(0f, 1f)
                    )
                    // The lower dot and bar keep showing the battery state.
                    alpha[2] = appear
                    alpha[3] = appear

                    // The main glyph and the camera capsule breathe together
                    // with one full on/off cycle every two seconds.
                    val breath = 0.5f -
                        0.5f * cos(stableElapsed * PI.toFloat())
                    alpha[0] = breath
                    alpha[1] = breath
                }
            }

            musicPlaying -> {
                // The music mode deliberately uses a fast random script rather
                // than the equalizer. Every 0.18 s each glyph independently
                // decides whether to light up; a lit glyph also gets a random
                // brightness. This keeps the animation lively even on quiet
                // tracks and does not require microphone/spectrum data.
                val randomScriptStep = 0.18f
                val scriptSlot = (time / randomScriptStep).toLong()
                if (scriptSlot != randomScriptSlot) {
                    randomScriptSlot = scriptSlot
                    for (element in 0..3) {
                        randomTargets[element] =
                            if (random.nextFloat() < 0.55f) {
                                0f
                            } else {
                                0.72f + random.nextFloat() * 0.28f
                            }
                    }
                }

                for (element in 0..3) {
                    val targetLevel = randomTargets[element]
                    val current = glyphLevels[element]
                    // Fast attack, slightly slower release: the random script
                    // stays snappy without hard cuts between two patterns.
                    val response = if (targetLevel > current) 0.70f else 0.45f
                    glyphLevels[element] = current +
                        (targetLevel - current) * response
                    alpha[element] = glyphLevels[element]
                }
            }

            idleMode == NothingIdleMode.BREATH -> {
                // The main glyph breathes alone. The other three are invisible.
                alpha[1] = 0.24f + 0.76f *
                    (0.5f + 0.5f * sin(time * 1.35f))
            }

            idleMode == NothingIdleMode.WAVE -> {
                // All four are lit, but their brightness travels through the
                // layout like a wave.
                for (element in 0..3) {
                    val wave = 0.5f + 0.5f *
                        sin(time * 2.15f - element * 1.35f)
                    alpha[element] = 0.20f + 0.80f * wave
                }
            }

            idleMode == NothingIdleMode.REST -> {
                // Rest mode: nothing is drawn until an event needs the glyphs
                // (charging, music, or the unlock flash below).
            }

            else -> {
                // One glyph at a time. The selected glyph fades in, holds,
                // then fades out smoothly instead of snapping at the boundary.
                val slotDuration = 2.25f
                val position = (time / slotDuration).coerceAtLeast(0f)
                val slot = position.toInt() % 4
                val local = position - position.toInt()
                val fade = 0.22f
                val envelope = when {
                    local < fade -> smoothstep(local / fade)
                    local > 1f - fade -> smoothstep((1f - local) / fade)
                    else -> 1f
                }
                alpha[slot] = envelope.coerceIn(0f, 1f)
            }
        }
        if (!musicPlaying || charging) {
            // Do not let stale random levels flash on the next track.
            glyphLevels.fill(0f)
            randomScriptSlot = Long.MIN_VALUE
        }

        // Unlock flash: normally all four glyphs fade out and pulse from the
        // bottom dot up to the camera capsule. While charging, the lower two
        // are left alone so the battery meter stays visible, and only the main
        // glyph and capsule flash. Everything eases back into its previous
        // mode after the sequence.
        if (unlockAgeSeconds >= 0f) {
            val upperOnly = charging
            val dotStart = 0.10f
            val barStart = 0.26f
            val mainStart = if (upperOnly) 0.10f else 0.42f
            val topStart = if (upperOnly) 0.26f else 0.58f
            val flashEnd = topStart + 0.32f
            if (unlockAgeSeconds < flashEnd + 0.12f) {
                val fadeOut = 1f - smoothstep(unlockAgeSeconds / 0.10f)
                val restore = smoothstep(
                    ((unlockAgeSeconds - flashEnd) / 0.12f)
                        .coerceIn(0f, 1f)
                )
                val normalVisibility = max(fadeOut, restore)
                alpha[1] = max(
                    flashEnvelope(unlockAgeSeconds, mainStart, 0.16f),
                    alpha[1] * normalVisibility
                )
                alpha[0] = max(
                    flashEnvelope(unlockAgeSeconds, topStart, 0.16f),
                    alpha[0] * normalVisibility
                )
                if (!upperOnly) {
                    alpha[3] = max(
                        flashEnvelope(unlockAgeSeconds, dotStart, 0.16f),
                        alpha[3] * normalVisibility
                    )
                    alpha[2] = max(
                        flashEnvelope(unlockAgeSeconds, barStart, 0.16f),
                        alpha[2] * normalVisibility
                    )
                }
            }
        }

        // A single weight for the camera capsule, the big central glyph, the
        // lower bar and the lower dot. THICK is 1.5x THIN, EXTRA_THICK is 2x.
        val strokeWidth = max(
            1f,
            minDim * when (weight) {
                NothingGlyphWeight.THIN -> 0.0105f
                NothingGlyphWeight.THICK -> 0.01575f
                NothingGlyphWeight.EXTRA_THICK -> 0.021f
            }
        )

        val marginX = width * 0.060f
        val topMargin = height * 0.045f
        val mainTop = height * 0.31f
        val mainHeight = height * 0.42f
        val mainBottom = mainTop + mainHeight

        // Doubling the dome depth doubles the visual roundness of the big
        // glyph's top and bottom edges. The camera capsule sits above the
        // shallow outer part of the dome, not above its centre, so only a
        // fraction of the bulge has to be reserved for clearance.
        val mainBulge = mainHeight * 0.20f

        // The camera capsule is 2.5x larger than before. On very wide surfaces
        // it is uniformly reduced just enough to keep a small gap above the
        // main glyph instead of overlapping it.
        val baseTopWidth = minDim * 0.095f
        val baseTopHeight = minDim * 0.180f
        val maxTopHeight = (
            mainTop - topMargin - mainBulge * 0.62f - minDim * 0.018f
            ).coerceAtLeast(baseTopHeight)
        val topScale = 2.5f.coerceAtMost(maxTopHeight / baseTopHeight)
            .coerceAtLeast(1f)
        val topWidth = baseTopWidth * topScale
        val topHeight = baseTopHeight * topScale
        if (alpha[0] > 0.015f) {
            // Rotated camera glyph: a vertical capsule with flat left/right
            // sides and semicircular top/bottom caps.
            rect.set(
                marginX,
                topMargin,
                marginX + topWidth,
                topMargin + topHeight
            )
            path.reset()
            path.addRoundRect(
                rect,
                topWidth * 0.5f,
                topWidth * 0.5f,
                Path.Direction.CW
            )
            strokePaint.color = white(alpha[0])
            strokePaint.strokeWidth = strokeWidth
            canvas.drawPath(path, strokePaint)
        }

        val mainLeft = marginX
        val mainRight = width - marginX
        val mainGap = mainHeight / 3f
        if (alpha[1] > 0.015f) {
            path.reset()

            // The glyph is intentionally an open outline. The top and bottom
            // are full-width domes, exactly the same curve mirrored. On the
            // right edge the upper third is simply left out: there is no step
            // or inward corner. The round stroke caps make the opening look
            // like a clean cut.
            path.moveTo(mainRight, mainTop + mainGap)
            path.lineTo(mainRight, mainBottom)
            path.cubicTo(
                mainRight,
                mainBottom + mainBulge,
                mainLeft,
                mainBottom + mainBulge,
                mainLeft,
                mainBottom
            )
            path.lineTo(mainLeft, mainTop)
            path.cubicTo(
                mainLeft,
                mainTop - mainBulge,
                mainRight,
                mainTop - mainBulge,
                mainRight,
                mainTop
            )

            strokePaint.color = white(alpha[1])
            strokePaint.strokeWidth = strokeWidth
            canvas.drawPath(path, strokePaint)
        }

        // The lower dot is solid and circular: its height and thickness are
        // both doubled compared with the previous compact version.
        val dotRadius = minDim * 0.014f
        val dotCenterY = height - height * 0.040f - dotRadius
        if (alpha[3] > 0.015f) {
            val pulse = if (charging && !chargingIntro) {
                (0.62f + 0.38f * sin(time * 9.5f)).coerceIn(0.28f, 1f)
            } else {
                1f
            }
            fillPaint.color = white(alpha[3] * pulse)
            canvas.drawCircle(
                width * 0.5f,
                dotCenterY,
                dotRadius,
                fillPaint
            )
        }

        // The bar is attached to the dot: the clear vertical space between
        // them is exactly one dot diameter. The larger dot lifts the bar a
        // little, and the bar itself is slightly longer.
        val gap = dotRadius * 2f
        val barWidth = minDim * 0.0275f
        val barHeight = min(height * 0.13f, minDim * 0.17f)
        val barBottom = dotCenterY - dotRadius - gap
        val barTop = barBottom - barHeight
        val barLeft = width * 0.5f - barWidth * 0.5f
        val barRight = barLeft + barWidth
        if (alpha[2] > 0.015f) {
            if (charging && !chargingIntro) {
                // A plain fillable bar with no outline. The uncharged part is
                // intentionally invisible.
                if (fill > 0.005f) {
                    val filledTop = barBottom - barHeight * fill.coerceIn(0f, 1f)
                    fillPaint.color = white(alpha[2] * (0.78f + 0.22f * fill))
                    canvas.drawRect(
                        barLeft,
                        filledTop,
                        barRight,
                        barBottom,
                        fillPaint
                    )
                }
            } else {
                // Idle state and the charging intro flash render the whole
                // bar as a solid stick.
                fillPaint.color = white(alpha[2])
                canvas.drawRect(barLeft, barTop, barRight, barBottom, fillPaint)
            }
        }
    }

    private fun flashEnvelope(
        elapsed: Float,
        start: Float,
        halfDuration: Float
    ): Float {
        val phase = (elapsed - start) / halfDuration
        return when {
            phase <= 0f -> 0f
            phase < 1f -> smoothstep(phase)
            phase < 2f -> 1f - smoothstep(phase - 1f)
            else -> 0f
        }
    }

    private fun chargeFill(time: Float, charging: Boolean, target: Float): Float {
        if (!charging || chargeStartTime < 0f) return target
        val elapsed = (time - chargeStartTime).coerceAtLeast(0f)
        if (elapsed < 1.25f) {
            return (target * (elapsed / 1.25f)).coerceIn(0f, 1f)
        }
        return target
    }

    private fun smoothstep(value: Float): Float {
        val t = value.coerceIn(0f, 1f)
        return t * t * (3f - 2f * t)
    }

    private fun white(alpha: Float): Int = Color.argb(
        (alpha.coerceIn(0f, 1f) * 255f).toInt().coerceIn(0, 255),
        255,
        255,
        255
    )
}
