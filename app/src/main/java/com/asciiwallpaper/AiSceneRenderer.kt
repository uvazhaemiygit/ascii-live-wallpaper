package com.asciiwallpaper

import android.graphics.Canvas
import android.graphics.Paint
import java.util.Random
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * AI-style 3D scene: a torus-shaped tangle of dozens of cables.
 *
 * The old neural-network nodes are gone. The silhouette of a donut is built
 * entirely from many closed wires wound around its surface at different
 * angles and pitches: helical torus knots, oblique double/triple wraps and
 * loose meridian coils. There is no solid outline or wireframe grid; the
 * shape only appears from the cables themselves.
 *
 * Wires are deliberately given different brightness AND thickness (dark thin
 * cables next to bright thick ones) so individual strands stay readable
 * through the ASCII/dot filter. The whole tangle uses the same two-axis
 * tumble as the Donut scene, including the unlock spin boost.
 *
 * Pulses are short coloured pieces that run along the wires instead of round
 * sparks. They are drawn with the same stroke width as the underlying wire
 * (never wider), have a smooth fade at both ends and use the configurable
 * pulse colour. The pulse-colour canvas is used by AsciiFilter as a colour
 * mask, so wires keep the normal glyph colour while only the running piece is
 * tinted.
 *
 * All geometry is generated once. Each frame projects preallocated points,
 * depth-sorts the wire segments without allocating, and draws far-to-near.
 */
class AiSceneRenderer {
    private companion object {
        const val CAMERA_DISTANCE = 7f
        const val FOCAL_HEIGHT = 1.05f
        const val MAJOR_RADIUS = 1.18f
        const val TUBE_RADIUS = 0.48f
        const val DEG_TO_RAD = PI.toFloat() / 180f
        const val DEPTH_FLOOR = 0.38f
        const val MAX_SPARKS = 50
        const val PULSE_SLICES = 14

        // Physical length of a pulse in scene units (about 7% of the donut
        // diameter), so streaks stay comparable on long knots and short coils.
        const val PULSE_LENGTH = 0.58f

        const val HELICAL_WIRES = 13
        const val DOUBLE_WRAP_WIRES = 6
        const val TRIPLE_WRAP_WIRES = 3
        const val MERIDIAN_COILS = 12
        const val WIRE_COUNT =
            HELICAL_WIRES + DOUBLE_WRAP_WIRES + TRIPLE_WRAP_WIRES + MERIDIAN_COILS
    }

    // 3D geometry, flattened wire by wire. Every wire stores segments + 1
    // points, so the last point repeats the first and closes the loop.
    private val pointX: FloatArray
    private val pointY: FloatArray
    private val pointZ: FloatArray
    private val pointDistance: FloatArray
    private val wirePointStart: IntArray
    private val wireSegments: IntArray
    private val wireLength: FloatArray
    private val wireBrightness: FloatArray
    private val wireWidthScale: FloatArray

    // Segment -> wire/point mapping. Segment i belongs to one wire and runs
    // from segPoint[i] to segPoint[i] + 1 in the point arrays.
    private val segPoint: IntArray
    private val segWire: IntArray

    // Per-frame projected buffers.
    private val projX: FloatArray
    private val projY: FloatArray
    private val projDepth: FloatArray
    private val segDepth: FloatArray
    private val order: IntArray

    // Pulses moving along wires in physical arc-length units.
    private val sparkWire = IntArray(MAX_SPARKS)
    private val sparkOffset = FloatArray(MAX_SPARKS)
    private val sparkSpeed = FloatArray(MAX_SPARKS)
    private val sparkLength = FloatArray(MAX_SPARKS)

    // Scratch values for interpolating a point inside a wire segment.
    private var sampleX = 0f
    private var sampleY = 0f
    private var sampleZ = 0f
    private var sampleProjX = 0f
    private var sampleProjY = 0f
    private var sampleProjDepth = 0f

    private val wirePaint = Paint().apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
        strokeJoin = Paint.Join.ROUND
        isAntiAlias = true
    }
    private val pulseColorPaint = Paint().apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
        strokeJoin = Paint.Join.ROUND
        isAntiAlias = true
    }

    init {
        val random = Random(0x41_49_5F_32L)
        val twoPi = PI.toFloat() * 2f

        val xs = ArrayList<Float>(2400)
        val ys = ArrayList<Float>(2400)
        val zs = ArrayList<Float>(2400)
        val dists = ArrayList<Float>(2400)
        val starts = IntArray(WIRE_COUNT)
        val segmentCounts = IntArray(WIRE_COUNT)
        val brights = FloatArray(WIRE_COUNT)
        val widths = FloatArray(WIRE_COUNT)
        var wireIndex = 0

        // Darker cables are thinner, brighter ones thicker. This survives the
        // per-cell averaging of the ASCII filter much better than independent
        // random width/brightness, so neighbouring wires read as distinct.
        fun randomBrightness(): Float = 0.28f + random.nextFloat() * 0.72f
        fun widthFor(brightness: Float): Float =
            0.64f + 0.58f * brightness + random.nextFloat() * 0.08f

        fun addWire(
            segments: Int,
            brightness: Float,
            widthScale: Float,
            evaluate: (Float, FloatArray) -> Unit
        ) {
            starts[wireIndex] = xs.size
            segmentCounts[wireIndex] = segments
            brights[wireIndex] = brightness
            widths[wireIndex] = widthScale
            val point = FloatArray(3)
            var previousX = 0f
            var previousY = 0f
            var previousZ = 0f
            var accumulated = 0f
            for (i in 0..segments) {
                evaluate(i.toFloat() / segments, point)
                val x = point[0]
                val y = point[1]
                val z = point[2]
                if (i > 0) {
                    val dx = x - previousX
                    val dy = y - previousY
                    val dz = z - previousZ
                    accumulated += sqrt(dx * dx + dy * dy + dz * dz)
                }
                xs += x
                ys += y
                zs += z
                dists += accumulated
                previousX = x
                previousY = y
                previousZ = z
            }
            wireIndex++
        }

        fun addTorusKnot(m: Int, n: Int) {
            val segments = max(
                36,
                min(60, 26 + abs(n) * 6 + abs(m) * 8)
            )
            val uPhase = random.nextFloat() * twoPi
            val vPhase = random.nextFloat() * twoPi
            val radialPhase = random.nextFloat() * twoPi
            val uWobblePhase = random.nextFloat() * twoPi
            val vWobblePhase = random.nextFloat() * twoPi
            val radialOffset = -0.05f + random.nextFloat() * 0.15f
            val radialAmp = 0.012f + random.nextFloat() * 0.038f
            val uWobble = 0.030f + random.nextFloat() * 0.060f
            val vWobble = 0.08f + random.nextFloat() * 0.16f
            val brightness = randomBrightness()
            val width = widthFor(brightness)
            val uWobbleFreq = 2f + random.nextInt(2).toFloat()
            val vWobbleFreq = 2f + random.nextInt(3).toFloat()
            val radialFreq = 3f + random.nextInt(2).toFloat()
            addWire(segments, brightness, width) { t, point ->
                val angle = twoPi * t
                val u = m * angle + uPhase +
                    uWobble * sin(uWobbleFreq * angle + uWobblePhase)
                val v = n * angle + vPhase +
                    vWobble * sin(vWobbleFreq * angle + vWobblePhase)
                val tubeRadius = TUBE_RADIUS + radialOffset +
                    radialAmp * sin(radialFreq * angle + radialPhase)
                val ring = MAJOR_RADIUS + tubeRadius * cos(v)
                point[0] = ring * cos(u)
                point[1] = tubeRadius * sin(v)
                point[2] = ring * sin(u)
            }
        }

        fun addMeridianCoil(index: Int) {
            val uPhase = (index + random.nextFloat() * 0.60f) / MERIDIAN_COILS *
                twoPi
            val vPhase = random.nextFloat() * twoPi
            val wigglePhase = random.nextFloat() * twoPi
            val radialPhase = random.nextFloat() * twoPi
            val radialOffset = random.nextFloat() * 0.09f
            val radialAmp = 0.010f + random.nextFloat() * 0.020f
            val uWiggle = 0.05f + random.nextFloat() * 0.08f
            val brightness = randomBrightness()
            val width = widthFor(brightness)
            addWire(24, brightness, width) { t, point ->
                val angle = twoPi * t
                val v = angle + vPhase
                val u = uPhase + uWiggle * sin(angle + wigglePhase)
                val tubeRadius = TUBE_RADIUS + radialOffset +
                    radialAmp * sin(2f * angle + radialPhase)
                val ring = MAJOR_RADIUS + tubeRadius * cos(v)
                point[0] = ring * cos(u)
                point[1] = tubeRadius * sin(v)
                point[2] = ring * sin(u)
            }
        }

        // Main helical wraps: each cable goes once around the torus while
        // spiralling two to five times around the tube. Random offsets, wobble
        // and alternating winding directions make them overlap into a tangle.
        for (i in 0 until HELICAL_WIRES) {
            val wraps = 2 + random.nextInt(4)
            val n = if (random.nextBoolean()) wraps else -wraps
            addTorusKnot(1, n)
        }
        // Diagonal double and triple wraps cross the helical ones at other
        // angles, so the surface has no regular grid appearance.
        val doubleNs = intArrayOf(3, -3, 5, -5, 7, -7)
        for (i in 0 until DOUBLE_WRAP_WIRES) {
            addTorusKnot(2, doubleNs[i])
        }
        val tripleNs = intArrayOf(4, -4, 5)
        for (i in 0 until TRIPLE_WRAP_WIRES) {
            addTorusKnot(3, tripleNs[i])
        }
        // Loose loops around the tube cross-section at random points along
        // the ring read as cables literally wound around the donut.
        for (i in 0 until MERIDIAN_COILS) {
            addMeridianCoil(i)
        }
        check(wireIndex == WIRE_COUNT)

        wirePointStart = starts
        wireSegments = segmentCounts
        wireBrightness = brights
        wireWidthScale = widths

        val pointCount = xs.size
        pointX = xs.toFloatArray()
        pointY = ys.toFloatArray()
        pointZ = zs.toFloatArray()
        pointDistance = dists.toFloatArray()
        wireLength = FloatArray(WIRE_COUNT) { wire ->
            pointDistance[starts[wire] + segmentCounts[wire]]
        }
        projX = FloatArray(pointCount)
        projY = FloatArray(pointCount)
        projDepth = FloatArray(pointCount)

        var totalSegments = 0
        for (count in segmentCounts) totalSegments += count
        segPoint = IntArray(totalSegments)
        segWire = IntArray(totalSegments)
        segDepth = FloatArray(totalSegments)
        order = IntArray(totalSegments) { it }

        var segment = 0
        for (wire in 0 until WIRE_COUNT) {
            val start = starts[wire]
            val count = segmentCounts[wire]
            for (k in 0 until count) {
                segPoint[segment] = start + k
                segWire[segment] = wire
                segment++
            }
        }

        // Spread pulses over all wires: stride 13 is coprime with 34, so the
        // first 34 pulses cover every cable once. Independent offsets, speeds,
        // directions and lengths keep the flashes random.
        for (spark in 0 until MAX_SPARKS) {
            sparkWire[spark] = (spark * 13 + 3) % WIRE_COUNT
            sparkOffset[spark] = random.nextFloat()
            val speed = 0.55f + random.nextFloat() * 0.85f
            sparkSpeed[spark] = if (random.nextBoolean()) speed else -speed
            sparkLength[spark] = 0.85f + random.nextFloat() * 0.35f
        }
    }

    fun draw(
        canvas: Canvas,
        colorCanvas: Canvas?,
        width: Int,
        height: Int,
        columns: Int,
        spinXDegrees: Float,
        spinYDegrees: Float,
        timeSeconds: Float,
        sparkCount: Int,
        pulseColorArgb: Int,
        excitement: Float,
        lineWidthScale: Float
    ) {
        if (width <= 1 || height <= 1) return
        val w = width.toFloat()
        val h = height.toFloat()
        val cell = w / columns.coerceAtLeast(1)
        val focal = min(w * 1.55f, h * FOCAL_HEIGHT)
        val centerX = w * 0.5f
        val centerY = h * 0.5f
        val yaw = spinYDegrees * DEG_TO_RAD
        val pitch = spinXDegrees * DEG_TO_RAD
        val yawCos = cos(yaw)
        val yawSin = sin(yaw)
        val pitchCos = cos(pitch)
        val pitchSin = sin(pitch)

        // Project every wire point once.
        for (i in pointX.indices) {
            val x = pointX[i]
            val y = pointY[i]
            val z = pointZ[i]
            val yawX = x * yawCos - z * yawSin
            val yawZ = x * yawSin + z * yawCos
            val pitchY = y * pitchCos - yawZ * pitchSin
            val pitchZ = y * pitchSin + yawZ * pitchCos
            val depth = CAMERA_DISTANCE - pitchZ
            projDepth[i] = if (depth > 0.35f) depth else -1f
            if (depth > 0.35f) {
                val inverse = focal / depth
                projX[i] = centerX + yawX * inverse
                projY[i] = centerY - pitchY * inverse
            }
        }

        val segmentTotal = segPoint.size
        for (seg in 0 until segmentTotal) {
            val p = segPoint[seg]
            val ad = projDepth[p]
            val bd = projDepth[p + 1]
            segDepth[seg] = if (ad > 0.35f && bd > 0.35f) {
                (ad + bd) * 0.5f
            } else {
                -1f
            }
        }

        sortByDepth(order, segDepth, 0, segmentTotal - 1)

        val widthScale = lineWidthScale.coerceIn(
            WallpaperSettings.MIN_LINE_WIDTH,
            WallpaperSettings.MAX_LINE_WIDTH
        )
        val boost = 1f + excitement.coerceIn(0f, 1f) * 0.20f

        // Draw far segments first. Every wire carries its own brightness and
        // thickness, so dark thin cables and bright thick ones remain distinct.
        for (orderIndex in segmentTotal - 1 downTo 0) {
            val seg = order[orderIndex]
            val depth = segDepth[seg]
            if (depth < 0f) continue
            val p = segPoint[seg]
            val closeness = (1f - depth / 8.6f).coerceIn(0f, 1f)
            val wire = segWire[seg]
            val shade = wireBrightness[wire] *
                (DEPTH_FLOOR + (1f - DEPTH_FLOOR) * closeness) * boost
            wirePaint.strokeWidth = (
                cell * (0.44f + 0.34f * closeness) * widthScale *
                    wireWidthScale[wire]
                ).coerceAtLeast(1.0f)
            wirePaint.color = SceneColor.gray(shade.coerceIn(0f, 1f))
            canvas.drawLine(
                projX[p],
                projY[p],
                projX[p + 1],
                projY[p + 1],
                wirePaint
            )
        }

        // Running pulses: a short polyline piece following the wire, with the
        // exact same stroke width as that wire and a smooth fade at both ends.
        // The coloured mask only receives the pulse itself; empty cells stay
        // transparent so AsciiFilter falls back to the normal glyph colour for
        // the wires.
        val time = timeSeconds.coerceAtLeast(0f)
        val sparkLimit = sparkCount.coerceIn(5, MAX_SPARKS)
        val pulseR = (pulseColorArgb ushr 16) and 0xFF
        val pulseG = (pulseColorArgb ushr 8) and 0xFF
        val pulseB = pulseColorArgb and 0xFF
        for (spark in 0 until sparkLimit) {
            val wire = sparkWire[spark]
            val total = wireLength[wire]
            if (total <= 0f) continue
            val pulseLength = min(
                PULSE_LENGTH * sparkLength[spark],
                total * 0.45f
            )
            var center = (time * sparkSpeed[spark] +
                sparkOffset[spark] * total) % total
            if (center < 0f) center += total
            val startDistance = center - pulseLength * 0.5f
            val wireWidth = wireWidthScale[wire]
            for (slice in 0 until PULSE_SLICES) {
                val u0 = slice.toFloat() / PULSE_SLICES
                val u1 = (slice + 1).toFloat() / PULSE_SLICES
                val envelope = pulseEnvelope((u0 + u1) * 0.5f)
                if (envelope <= 0.01f) continue

                sampleWirePoint(wire, startDistance + pulseLength * u0)
                projectSample(
                    centerX, centerY, focal,
                    yawCos, yawSin, pitchCos, pitchSin
                )
                val x0 = sampleProjX
                val y0 = sampleProjY
                val d0 = sampleProjDepth

                sampleWirePoint(wire, startDistance + pulseLength * u1)
                projectSample(
                    centerX, centerY, focal,
                    yawCos, yawSin, pitchCos, pitchSin
                )
                val x1 = sampleProjX
                val y1 = sampleProjY
                val d1 = sampleProjDepth
                if (d0 <= 0.35f || d1 <= 0.35f) continue

                val depth = (d0 + d1) * 0.5f
                val closeness = (1f - depth / 8.6f).coerceIn(0f, 1f)
                val colorCloseness = (1f - depth / 8.6f).coerceIn(0f, 1f)
                val strokeWidth = (
                    cell * (0.44f + 0.34f * closeness) * widthScale *
                        wireWidth * 0.96f
                    ).coerceAtLeast(1.0f)
                // Luminance piece: bright on the near side, dimmer behind the
                // tangle, and faded to both ends by the envelope.
                val shade = envelope * (0.58f + 0.42f * closeness) * boost
                wirePaint.strokeWidth = strokeWidth
                wirePaint.color = SceneColor.gray(shade.coerceIn(0f, 1f))
                canvas.drawLine(x0, y0, x1, y1, wirePaint)

                if (colorCanvas != null) {
                    val colorFade = envelope *
                        (0.80f + 0.20f * colorCloseness)
                    val r = (pulseR * colorFade).toInt().coerceIn(0, 255)
                    val g = (pulseG * colorFade).toInt().coerceIn(0, 255)
                    val b = (pulseB * colorFade).toInt().coerceIn(0, 255)
                    pulseColorPaint.strokeWidth = strokeWidth
                    pulseColorPaint.color =
                        (0xFF shl 24) or (r shl 16) or (g shl 8) or b
                    colorCanvas.drawLine(x0, y0, x1, y1, pulseColorPaint)
                }
            }
        }
    }

    /** Smooth plateau with a soft fade at both ends of the pulse. */
    private fun pulseEnvelope(u: Float): Float {
        val fadeIn = smoothStep(0f, 0.34f, u)
        val fadeOut = 1f - smoothStep(0.66f, 1f, u)
        return (fadeIn * fadeOut).coerceIn(0f, 1f)
    }

    private fun smoothStep(edge0: Float, edge1: Float, x: Float): Float {
        val t = ((x - edge0) / (edge1 - edge0)).coerceIn(0f, 1f)
        return t * t * (3f - 2f * t)
    }

    /**
     * Interpolates the 3D point at [distance] along a closed wire and stores
     * it in sampleX/sampleY/sampleZ. Distance wraps around the loop.
     */
    private fun sampleWirePoint(wire: Int, distance: Float) {
        val length = wireLength[wire]
        var d = distance % length
        if (d < 0f) d += length
        val start = wirePointStart[wire]
        val count = wireSegments[wire]
        var lo = 0
        var hi = count
        while (lo + 1 < hi) {
            val mid = (lo + hi) ushr 1
            if (pointDistance[start + mid] <= d) lo = mid else hi = mid
        }
        val p0 = start + lo
        val p1 = p0 + 1
        val d0 = pointDistance[p0]
        val d1 = pointDistance[p1]
        val frac = if (d1 > d0) {
            ((d - d0) / (d1 - d0)).coerceIn(0f, 1f)
        } else {
            0f
        }
        sampleX = pointX[p0] + (pointX[p1] - pointX[p0]) * frac
        sampleY = pointY[p0] + (pointY[p1] - pointY[p0]) * frac
        sampleZ = pointZ[p0] + (pointZ[p1] - pointZ[p0]) * frac
    }

    private fun projectSample(
        centerX: Float,
        centerY: Float,
        focal: Float,
        yawCos: Float,
        yawSin: Float,
        pitchCos: Float,
        pitchSin: Float
    ) {
        val yawX = sampleX * yawCos - sampleZ * yawSin
        val yawZ = sampleX * yawSin + sampleZ * yawCos
        val pitchY = sampleY * pitchCos - yawZ * pitchSin
        val pitchZ = sampleY * pitchSin + yawZ * pitchCos
        val depth = CAMERA_DISTANCE - pitchZ
        sampleProjDepth = depth
        if (depth > 0.35f) {
            val inverse = focal / depth
            sampleProjX = centerX + yawX * inverse
            sampleProjY = centerY - pitchY * inverse
        } else {
            sampleProjX = 0f
            sampleProjY = 0f
        }
    }

    private fun sortByDepth(order: IntArray, depth: FloatArray, lo: Int, hi: Int) {
        var left = lo
        var right = hi
        if (left >= right) return
        val pivot = depth[order[(left + right) ushr 1]]
        while (left <= right) {
            while (depth[order[left]] < pivot) left++
            while (depth[order[right]] > pivot) right--
            if (left <= right) {
                val tmp = order[left]
                order[left] = order[right]
                order[right] = tmp
                left++
                right--
            }
        }
        if (lo < right) sortByDepth(order, depth, lo, right)
        if (left < hi) sortByDepth(order, depth, left, hi)
    }
}
