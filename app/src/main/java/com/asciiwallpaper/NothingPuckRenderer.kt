package com.asciiwallpaper

import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import java.util.Random
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin

/**
 * The "Nothing Phone 2a/3a" scene.
 *
 * The circular camera puck of the Nothing Phone (3a) Pro sits in the top
 * centre of the back: it spans about 78 % of the body width and almost touches
 * the top edge. When that layout is projected onto the display, the imaginary
 * puck is centred horizontally with its centre about 19 % down the screen.
 * Nothing is drawn inside it; only three curved glyphs wrap around the
 * imaginary circle:
 *
 *  - [UPPER_LEFT] is 18 mm long, above-left of the puck;
 *  - [RIGHT] is 20 mm long and centred on the puck's horizontal midline;
 *    it doubles as the charging battery gauge and the music-loudness gauge;
 *  - [LOWER_LEFT] is half as long as the right glyph (10 mm), below the
 *    upper-left glyph. The previous ~11.4 mm gap between the left glyphs is
 *    kept, and the whole left pair is centred vertically on the puck.
 *
 * The lengths use the 77.5 mm body width as the physical reference, so the
 * "2 cm / 1.8 cm / 1 cm" proportions stay consistent on every screen size.
 * Like the original Nothing glyph scene, unlit elements are not drawn at all.
 */
class NothingPuckRenderer {
    private companion object {
        // Glyph indices follow the unlock wave order: upper-left -> right ->
        // lower-left.
        const val UPPER_LEFT = 0
        const val RIGHT = 1
        const val LOWER_LEFT = 2
        const val GLYPH_COUNT = 3

        const val PHONE_WIDTH_MM = 77.5f
        // Measured from the upright Nothing Phone (3a) Pro back render.
        const val PUCK_RADIUS_PER_WIDTH = 0.392f
        const val PUCK_RADIUS_PER_HEIGHT = 0.176f
        const val PUCK_CENTER_Y_FRACTION = 0.190f
        const val PUCK_TOP_MARGIN_FRACTION = 0.012f

        // Curved glyphs around the imaginary puck. Angles are Canvas angles:
        // 0 degrees points right, positive values rotate clockwise (down).
        // The right arc is centred at 0 degrees, i.e. exactly at puck mid-height.
        const val RIGHT_CENTER_DEG = 0f
        // The combined extent of the two left glyphs is centred at 180 degrees
        // (left horizontal), so the pair is vertically centred on the puck too.
        const val LEFT_GROUP_CENTER_DEG = 180f
        // Kept from the previous 1.9.8 geometry: the arc gap between the two
        // left glyphs was about 11.4 mm at the 77.5 mm body scale.
        const val LEFT_GAP_MM = 11.4f
        const val ARC_GAP_PER_PUCK_RADIUS = 0.11f
        const val ARC_GAP_PER_STROKE = 1.8f

        const val UPPER_LEFT_LENGTH_MM = 18f
        const val RIGHT_LENGTH_MM = 20f
        const val LOWER_LEFT_LENGTH_MM = 10f

        // Charging: one inhale for all glyphs, then the right arc fills
        // bottom-to-top from zero to full and settles on the battery level.
        const val CHARGE_BLINK_SECONDS = 0.72f
        const val CHARGE_FILL_RISE_SECONDS = 0.55f
        const val CHARGE_FILL_HOLD_SECONDS = 0.10f
        const val CHARGE_FILL_SETTLE_SECONDS = 0.45f
        const val CHARGE_APPEAR_SECONDS = 0.28f

        // Music: same 0.18 s random script as the four-glyph Nothing scene.
        const val MUSIC_STEP_SECONDS = 0.18f
        // Real music loudness drives the right gauge. Attack is fast so bass
        // hits reach it immediately; release is slower so small gaps between
        // beats do not make the arc flicker off, while a real drop still
        // decays to a barely visible sliver in a few tenths of a second.
        const val MUSIC_LOUDNESS_ATTACK_RATE = 22f
        const val MUSIC_LOUDNESS_RELEASE_RATE = 7f

        // Unlock wave: each next glyph starts to light up at the exact moment
        // the previous one starts to fade.
        const val WAVE_RISE_SECONDS = 0.12f
        const val WAVE_HOLD_SECONDS = 0.10f
        const val WAVE_FALL_SECONDS = 0.18f
        const val WAVE_STEP_SECONDS = 0.22f
        const val WAVE_PULSE_SECONDS =
            WAVE_RISE_SECONDS + WAVE_HOLD_SECONDS + WAVE_FALL_SECONDS
        const val WAVE_END_SECONDS = WAVE_STEP_SECONDS * 2f + WAVE_PULSE_SECONDS
    }

    private val strokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
        strokeJoin = Paint.Join.ROUND
    }
    private val arcRect = RectF()

    private val centersDeg = FloatArray(GLYPH_COUNT)
    private val spansDeg = FloatArray(GLYPH_COUNT)
    private val lengthsMm = floatArrayOf(
        UPPER_LEFT_LENGTH_MM,
        RIGHT_LENGTH_MM,
        LOWER_LEFT_LENGTH_MM
    )
    private val waveStarts = floatArrayOf(
        0f,
        WAVE_STEP_SECONDS,
        WAVE_STEP_SECONDS * 2f
    )

    private var chargeStartTime = -1f
    private var lastCharging = false
    private val alpha = FloatArray(GLYPH_COUNT)
    private val levels = FloatArray(GLYPH_COUNT)
    private val targets = FloatArray(GLYPH_COUNT)
    private var randomScriptSlot = Long.MIN_VALUE
    private val random = Random(System.nanoTime())
    private var loudnessLevel = 0f
    private var lastDrawTimeSeconds = -1f

    fun draw(
        canvas: Canvas,
        width: Int,
        height: Int,
        timeSeconds: Float,
        charging: Boolean,
        batteryPercent: Int,
        musicPlaying: Boolean,
        musicLoudness: Float,
        musicLoudnessAvailable: Boolean,
        weight: NothingGlyphWeight,
        idleMode: NothingIdleMode,
        unlockAgeSeconds: Float
    ) {
        if (width <= 1 || height <= 1) return
        val time = timeSeconds.coerceAtLeast(0f)
        val frameDt = if (lastDrawTimeSeconds >= 0f && time >= lastDrawTimeSeconds) {
            (time - lastDrawTimeSeconds).coerceIn(0f, 0.1f)
        } else {
            0f
        }
        lastDrawTimeSeconds = time

        if (charging && !lastCharging) chargeStartTime = time
        if (!charging) chargeStartTime = -1f
        lastCharging = charging

        alpha.fill(0f)
        var rightIsGauge = false
        var rightFill = 1f

        if (charging) {
            val chargeElapsed = if (chargeStartTime >= 0f) {
                (time - chargeStartTime).coerceAtLeast(0f)
            } else {
                0f
            }
            val target = (batteryPercent / 100f).coerceIn(0f, 1f)
            if (chargeElapsed < CHARGE_BLINK_SECONDS) {
                // All three glyphs take one visible breath first.
                val inhale = sin(
                    PI.toFloat() * chargeElapsed / CHARGE_BLINK_SECONDS
                ).coerceIn(0f, 1f)
                alpha.fill(inhale)
            } else {
                val sinceBlink = chargeElapsed - CHARGE_BLINK_SECONDS
                val appear = smoothstep(
                    (sinceBlink / CHARGE_APPEAR_SECONDS).coerceIn(0f, 1f)
                )
                val breath = 0.5f -
                    0.5f * cos(sinceBlink * PI.toFloat())
                alpha[UPPER_LEFT] = appear * breath
                alpha[LOWER_LEFT] = appear * breath
                alpha[RIGHT] = appear
                rightIsGauge = true

                val fillElapsed = sinceBlink
                val holdEnd = CHARGE_FILL_RISE_SECONDS +
                    CHARGE_FILL_HOLD_SECONDS
                rightFill = when {
                    fillElapsed < CHARGE_FILL_RISE_SECONDS -> smoothstep(
                        fillElapsed / CHARGE_FILL_RISE_SECONDS
                    )
                    fillElapsed < holdEnd -> 1f
                    else -> {
                        val settle = smoothstep(
                            ((fillElapsed - holdEnd) /
                                CHARGE_FILL_SETTLE_SECONDS)
                                .coerceIn(0f, 1f)
                        )
                        1f + (target - 1f) * settle
                    }
                }
            }
        } else if (musicPlaying) {
            val scriptSlot = (time / MUSIC_STEP_SECONDS).toLong()
            if (scriptSlot != randomScriptSlot) {
                randomScriptSlot = scriptSlot
                for (glyph in 0 until GLYPH_COUNT) {
                    targets[glyph] = if (glyph == RIGHT) {
                        // Rhythmic bounce applied to the loudness gauge. The
                        // gauge level itself comes from the measured music
                        // loudness, so a quiet passage/drop still makes the
                        // arc barely fill even while this bounce is active.
                        0.25f + random.nextFloat() * 0.75f
                    } else if (random.nextFloat() < 0.55f) {
                        0f
                    } else {
                        0.72f + random.nextFloat() * 0.28f
                    }
                }
            }

            for (glyph in 0 until GLYPH_COUNT) {
                val targetLevel = targets[glyph]
                val current = levels[glyph]
                // Fast attack, slightly slower release, exactly like the
                // original Nothing music script.
                val response = if (glyph == RIGHT) {
                    if (targetLevel > current) 0.68f else 0.42f
                } else {
                    if (targetLevel > current) 0.70f else 0.45f
                }
                levels[glyph] = current + (targetLevel - current) * response
            }
            alpha[UPPER_LEFT] = levels[UPPER_LEFT]
            alpha[LOWER_LEFT] = levels[LOWER_LEFT]

            // With real analysis the right arc follows the track's actual
            // loudness/bass content, completely independent of the phone's
            // media-volume setting. Without the opt-in permission it uses a
            // synthetic groove that is also independent of system volume.
            val targetLoudness = if (musicLoudnessAvailable) {
                musicLoudness.coerceIn(0f, 1f)
            } else {
                0.42f + 0.48f * levels[RIGHT]
            }
            val loudnessResponse = if (frameDt <= 0f) {
                1f
            } else {
                val rate = if (targetLoudness > loudnessLevel) {
                    MUSIC_LOUDNESS_ATTACK_RATE
                } else {
                    MUSIC_LOUDNESS_RELEASE_RATE
                }
                1f - exp(-frameDt * rate)
            }
            loudnessLevel += (targetLoudness - loudnessLevel) * loudnessResponse
            loudnessLevel = loudnessLevel.coerceIn(0f, 1f)
            if (loudnessLevel > 0.006f) {
                alpha[RIGHT] = smoothstep(
                    (loudnessLevel / 0.07f).coerceIn(0f, 1f)
                )
                rightFill = (
                    loudnessLevel * (0.55f + 0.45f * levels[RIGHT])
                    ).coerceIn(0f, 1f)
            }
            rightIsGauge = true
        } else {
            when (idleMode) {
                NothingIdleMode.BREATH -> {
                    // Only the right (main) arc breathes.
                    alpha[RIGHT] = 0.24f + 0.76f *
                        (0.5f + 0.5f * sin(time * 1.35f))
                }

                NothingIdleMode.WAVE -> {
                    for (glyph in 0 until GLYPH_COUNT) {
                        val wave = 0.5f + 0.5f *
                            sin(time * 2.15f - glyph * 1.35f)
                        alpha[glyph] = 0.20f + 0.80f * wave
                    }
                }

                NothingIdleMode.REST -> Unit

                NothingIdleMode.CYCLE -> {
                    // One arc at a time, with the same soft envelopes as the
                    // four-glyph Nothing scene.
                    val slotDuration = 2.25f
                    val position = (time / slotDuration).coerceAtLeast(0f)
                    val slot = position.toInt() % GLYPH_COUNT
                    val local = position - position.toInt()
                    val fade = 0.22f
                    alpha[slot] = when {
                        local < fade -> smoothstep(local / fade)
                        local > 1f - fade -> smoothstep((1f - local) / fade)
                        else -> 1f
                    }.coerceIn(0f, 1f)
                }
            }
        }

        if (!musicPlaying || charging) {
            // No stale music levels may flash on the next track.
            levels.fill(0f)
            targets.fill(0f)
            loudnessLevel = 0f
            randomScriptSlot = Long.MIN_VALUE
        }

        if (unlockAgeSeconds >= 0f) {
            val restoreStart = WAVE_END_SECONDS - 0.10f
            val restoreDuration = 0.22f
            if (unlockAgeSeconds < WAVE_END_SECONDS + restoreDuration) {
                val fadeOut = 1f - smoothstep(unlockAgeSeconds / 0.10f)
                val restore = smoothstep(
                    ((unlockAgeSeconds - restoreStart) / restoreDuration)
                        .coerceIn(0f, 1f)
                )
                val normalVisibility = max(fadeOut, restore)
                for (glyph in 0 until GLYPH_COUNT) {
                    val waveAlpha = waveEnvelope(
                        unlockAgeSeconds,
                        waveStarts[glyph]
                    )
                    alpha[glyph] = max(
                        waveAlpha,
                        alpha[glyph] * normalVisibility
                    )
                }
            }
        }

        // Same three weights as the original Nothing glyphs.
        val minDim = min(width, height).toFloat()
        val strokeWidth = max(
            1f,
            minDim * when (weight) {
                NothingGlyphWeight.THIN -> 0.0105f
                NothingGlyphWeight.THICK -> 0.01575f
                NothingGlyphWeight.EXTRA_THICK -> 0.021f
            }
        )

        // Imaginary Nothing Phone (3a) Pro camera puck projected onto the
        // display: top centre, 78.4 % of the width across, almost touching
        // the top edge. Tall/short surfaces shrink it so it still fits.
        val puckRadius = min(
            width * PUCK_RADIUS_PER_WIDTH,
            height * PUCK_RADIUS_PER_HEIGHT
        )
        val centerX = width * 0.5f
        val centerY = max(
            height * PUCK_CENTER_Y_FRACTION,
            puckRadius + height * PUCK_TOP_MARGIN_FRACTION
        )
        val gap = max(
            strokeWidth * ARC_GAP_PER_STROKE,
            puckRadius * ARC_GAP_PER_PUCK_RADIUS
        )
        val arcRadius = puckRadius + gap + strokeWidth * 0.5f
        arcRect.set(
            centerX - arcRadius,
            centerY - arcRadius,
            centerX + arcRadius,
            centerY + arcRadius
        )

        strokePaint.strokeWidth = strokeWidth
        val radiansToDegrees = 180f / PI.toFloat()
        for (glyph in 0 until GLYPH_COUNT) {
            val lengthPx = lengthsMm[glyph] * width / PHONE_WIDTH_MM
            spansDeg[glyph] = (lengthPx / arcRadius) * radiansToDegrees
        }

        // Right arc: centre placed on the puck's horizontal midline.
        centersDeg[RIGHT] = RIGHT_CENTER_DEG
        // Left pair: keep the same gap and centre the whole combined extent
        // (lower-left lower end through upper-left upper end) at 180 degrees.
        // Symmetric around that angle, its midpoint has the same height as the
        // centre of the imaginary camera puck.
        val upperLeftSpan = spansDeg[UPPER_LEFT]
        val lowerLeftSpan = spansDeg[LOWER_LEFT]
        val leftGapDeg = (
            LEFT_GAP_MM * width / PHONE_WIDTH_MM / arcRadius
            ) * radiansToDegrees
        val leftHalfExtentDeg =
            (upperLeftSpan + lowerLeftSpan + leftGapDeg) * 0.5f
        centersDeg[UPPER_LEFT] = LEFT_GROUP_CENTER_DEG +
            leftHalfExtentDeg - upperLeftSpan * 0.5f
        centersDeg[LOWER_LEFT] = LEFT_GROUP_CENTER_DEG -
            leftHalfExtentDeg + lowerLeftSpan * 0.5f

        for (glyph in 0 until GLYPH_COUNT) {
            val glyphAlpha = alpha[glyph]
            if (glyphAlpha <= 0.015f) continue

            val spanDeg = spansDeg[glyph]
            val centerDeg = centersDeg[glyph]
            strokePaint.color = white(glyphAlpha)

            if (glyph == RIGHT && rightIsGauge) {
                val fill = rightFill.coerceIn(0f, 1f)
                if (fill <= 0.012f) continue
                val sweep = spanDeg * fill
                // The lower end of the right arc is at center + span / 2.
                // Growing from there fills the gauge from bottom to top.
                val start = centerDeg + spanDeg * 0.5f - sweep
                canvas.drawArc(arcRect, start, sweep, false, strokePaint)
            } else {
                canvas.drawArc(
                    arcRect,
                    centerDeg - spanDeg * 0.5f,
                    spanDeg,
                    false,
                    strokePaint
                )
            }
        }
    }

    private fun waveEnvelope(elapsed: Float, start: Float): Float {
        val phase = elapsed - start
        if (phase <= 0f) return 0f
        val fadeStart = WAVE_RISE_SECONDS + WAVE_HOLD_SECONDS
        val end = fadeStart + WAVE_FALL_SECONDS
        return when {
            phase < WAVE_RISE_SECONDS ->
                smoothstep(phase / WAVE_RISE_SECONDS)
            phase < fadeStart -> 1f
            phase < end -> 1f - smoothstep(
                (phase - fadeStart) / WAVE_FALL_SECONDS
            )
            else -> 0f
        }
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
