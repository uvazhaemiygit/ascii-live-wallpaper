package com.asciiwallpaper

import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.drag
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonColors
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SliderColors
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchColors
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlin.math.sin

/**
 * Shared pressed state for a horizontal group of buttons. The pressed button
 * compresses while its immediate neighbours squeeze and slide away a little,
 * matching Material 3 Expressive button-group feedback.
 */
@Stable
class ExpressiveGroupState {
    var pressedIndex by mutableIntStateOf(-1)
}

@Composable
fun rememberExpressiveGroupState(): ExpressiveGroupState =
    remember { ExpressiveGroupState() }

data class ExpressivePressTransform(
    val scale: Float,
    val translationX: Float,
    val translationY: Float
)

@Composable
fun rememberExpressivePressTransform(
    interactionSource: MutableInteractionSource,
    groupState: ExpressiveGroupState? = null,
    index: Int = 0,
    pressedScale: Float = 0.92f,
    neighborScale: Float = 0.955f,
    neighborShiftDp: Float = 3f
): ExpressivePressTransform {
    val pressed by interactionSource.collectIsPressedAsState()
    androidx.compose.runtime.LaunchedEffect(pressed, groupState, index) {
        if (groupState != null) {
            if (pressed) {
                groupState.pressedIndex = index
            } else if (groupState.pressedIndex == index) {
                groupState.pressedIndex = -1
            }
        }
    }
    val activeNeighbor = groupState?.pressedIndex?.takeIf { it >= 0 && it != index }
    val distance = activeNeighbor?.let { abs(it - index) } ?: Int.MAX_VALUE
    val targetScale = when {
        pressed -> pressedScale
        distance == 1 -> neighborScale
        distance == 2 -> 0.982f
        else -> 1f
    }
    val targetShift = when {
        !pressed && distance == 1 ->
            if (index < (activeNeighbor ?: index)) -neighborShiftDp else neighborShiftDp
        else -> 0f
    }
    val scale by animateFloatAsState(
        targetValue = targetScale,
        animationSpec = spring(
            dampingRatio = 0.48f,
            stiffness = 620f
        ),
        label = "expressiveScale"
    )
    val shift by animateFloatAsState(
        targetValue = targetShift,
        animationSpec = spring(
            dampingRatio = 0.55f,
            stiffness = 520f
        ),
        label = "expressiveShift"
    )
    val pressDip by animateFloatAsState(
        targetValue = if (pressed) 1.5f else 0f,
        animationSpec = spring(dampingRatio = 0.5f, stiffness = 650f),
        label = "expressiveDip"
    )
    return ExpressivePressTransform(scale, shift, pressDip)
}

/** Material 3 Expressive pill button with a springy press reaction. */
@Composable
fun ExpressiveButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    shape: Shape = RoundedCornerShape(50),
    colors: ButtonColors? = null,
    contentPadding: PaddingValues = ButtonDefaults.ContentPadding,
    content: @Composable RowScope.() -> Unit
) {
    val interactionSource = remember { MutableInteractionSource() }
    val pressed by interactionSource.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (pressed) 0.945f else 1f,
        animationSpec = spring(dampingRatio = 0.45f, stiffness = 650f),
        label = "expressiveButtonScale"
    )
    val density = LocalDensity.current
    Button(
        onClick = onClick,
        modifier = modifier.graphicsLayer {
            scaleX = scale
            scaleY = scale
            translationY = if (pressed) with(density) { 2.dp.toPx() } else 0f
        },
        enabled = enabled,
        shape = RoundedCornerShape(50),
        colors = ButtonDefaults.buttonColors(
            containerColor = MaterialTheme.colorScheme.primary,
            contentColor = MaterialTheme.colorScheme.onPrimary,
            disabledContainerColor = MaterialTheme.colorScheme.surfaceVariant,
            disabledContentColor = MaterialTheme.colorScheme.onSurfaceVariant
        ),
        contentPadding = contentPadding,
        interactionSource = interactionSource,
        content = content
    )
}

@Composable
fun ExpressiveTextButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    colors: ButtonColors? = null,
    content: @Composable RowScope.() -> Unit
) {
    val interactionSource = remember { MutableInteractionSource() }
    val pressed by interactionSource.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (pressed) 0.95f else 1f,
        animationSpec = spring(dampingRatio = 0.5f, stiffness = 650f),
        label = "expressiveTextButtonScale"
    )
    TextButton(
        onClick = onClick,
        modifier = modifier.graphicsLayer {
            scaleX = scale
            scaleY = scale
        },
        enabled = enabled,
        colors = ButtonDefaults.textButtonColors(
            contentColor = MaterialTheme.colorScheme.primary,
            disabledContentColor = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.6f)
        ),
        interactionSource = interactionSource,
        content = content
    )
}

/**
 * Theme-aware switch that slightly compresses on touch. The optional colors
 * parameter keeps older call sites source compatible; the active Monet palette
 * is always used instead.
 */
@Composable
fun ExpressiveSwitch(
    checked: Boolean,
    onCheckedChange: ((Boolean) -> Unit)?,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    colors: SwitchColors? = null
) {
    val interactionSource = remember { MutableInteractionSource() }
    val pressed by interactionSource.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (pressed) 0.9f else 1f,
        animationSpec = spring(dampingRatio = 0.42f, stiffness = 650f),
        label = "expressiveSwitchScale"
    )
    Switch(
        checked = checked,
        onCheckedChange = onCheckedChange,
        modifier = modifier.graphicsLayer {
            scaleX = scale
            scaleY = scale
        },
        enabled = enabled,
        interactionSource = interactionSource,
        colors = SwitchDefaults.colors(
            checkedThumbColor = MaterialTheme.colorScheme.onPrimary,
            checkedTrackColor = MaterialTheme.colorScheme.primary,
            checkedBorderColor = MaterialTheme.colorScheme.primary,
            uncheckedThumbColor = MaterialTheme.colorScheme.outline,
            uncheckedTrackColor = MaterialTheme.colorScheme.surfaceVariant,
            uncheckedBorderColor = MaterialTheme.colorScheme.outlineVariant
        )
    )
}

/** A selectable pill for expressive button groups. */
@Composable
fun ExpressiveChoice(
    modifier: Modifier = Modifier,
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
    groupState: ExpressiveGroupState? = null,
    index: Int = 0
) {
    val interactionSource = remember { MutableInteractionSource() }
    val transform = rememberExpressivePressTransform(
        interactionSource = interactionSource,
        groupState = groupState,
        index = index
    )
    val density = LocalDensity.current
    val shape = RoundedCornerShape(50)
    val container = if (selected) {
        MaterialTheme.colorScheme.primary
    } else {
        MaterialTheme.colorScheme.surfaceVariant
    }
    val content = if (selected) {
        MaterialTheme.colorScheme.onPrimary
    } else {
        MaterialTheme.colorScheme.onSurfaceVariant
    }
    Box(
        modifier = modifier
            .graphicsLayer {
                scaleX = transform.scale
                scaleY = transform.scale
                translationX = with(density) { transform.translationX.dp.toPx() }
                translationY = with(density) { transform.translationY.dp.toPx() }
            }
            .clip(shape)
            .background(container)
            .border(
                width = 1.dp,
                color = if (selected) {
                    Color.Transparent
                } else {
                    MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.7f)
                },
                shape = shape
            )
            .selectable(
                selected = selected,
                interactionSource = interactionSource,
                indication = LocalIndication.current,
                role = Role.RadioButton,
                onClick = onClick
            )
            .padding(horizontal = 8.dp, vertical = 12.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelMedium,
            fontWeight = if (selected) FontWeight.Bold else FontWeight.SemiBold,
            color = content,
            textAlign = TextAlign.Center,
            maxLines = 1
        )
    }
}

/**
 * Material 3 Expressive style slider: a wavy active track and a vertical pill
 * handle that bends into a squiggle while pressed or dragged. The wave travels
 * with the thumb so horizontal swipes feel responsive, and the slider supports
 * tapping anywhere on the track as well as dragging.
 */
@Composable
fun ExpressiveSlider(
    value: Float,
    onValueChange: (Float) -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    valueRange: ClosedFloatingPointRange<Float> = 0f..1f,
    steps: Int = 0,
    onValueChangeFinished: (() -> Unit)? = null,
    colors: SliderColors? = null,
    gradient: Brush? = null
) {
    val rangeSpan = (valueRange.endInclusive - valueRange.start).let {
        if (it > 0f) it else 1f
    }
    val fraction = ((value - valueRange.start) / rangeSpan).coerceIn(0f, 1f)
    val interactionSource = remember { MutableInteractionSource() }
    val pressed by interactionSource.collectIsPressedAsState()
    var dragging by remember { mutableStateOf(false) }
    val active = dragging || pressed
    val waveScale by animateFloatAsState(
        targetValue = if (active) 1f else 0.58f,
        animationSpec = spring(dampingRatio = 0.55f, stiffness = 420f),
        label = "sliderWave"
    )
    val handleScale by animateFloatAsState(
        targetValue = if (active) 1.18f else 1f,
        animationSpec = spring(dampingRatio = 0.42f, stiffness = 520f),
        label = "sliderHandle"
    )
    val haloAlpha by animateFloatAsState(
        targetValue = if (active) 1f else 0f,
        animationSpec = spring(dampingRatio = 0.6f, stiffness = 380f),
        label = "sliderHalo"
    )
    val density = LocalDensity.current
    val handlePaddingPx = with(density) { 18.dp.toPx() }

    val latestOnValueChange by rememberUpdatedState(onValueChange)
    val latestOnFinished by rememberUpdatedState(onValueChangeFinished)
    val latestRange by rememberUpdatedState(valueRange)
    val latestSteps by rememberUpdatedState(steps)
    val latestEnabled by rememberUpdatedState(enabled)

    val primary = MaterialTheme.colorScheme.primary
    val onSurfaceVariant = MaterialTheme.colorScheme.onSurfaceVariant
    val onSurface = MaterialTheme.colorScheme.onSurface
    val surface = MaterialTheme.colorScheme.surface
    val surfaceVariant = MaterialTheme.colorScheme.surfaceVariant

    fun snappedValue(rawX: Float, width: Float): Float {
        val start = handlePaddingPx
        val end = (width - handlePaddingPx).coerceAtLeast(start + 1f)
        val f = ((rawX - start) / (end - start)).coerceIn(0f, 1f)
        val range = latestRange
        val span = range.endInclusive - range.start
        var v = range.start + f * span
        val stepCount = latestSteps
        if (stepCount > 0) {
            val stepSize = span / (stepCount + 1)
            v = range.start + ((v - range.start) / stepSize).roundToInt() * stepSize
            v = v.coerceIn(range.start, range.endInclusive)
        }
        return v
    }

    Column(modifier = modifier) {
        androidx.compose.foundation.Canvas(
            modifier = Modifier
                .fillMaxWidth()
                .height(44.dp)
                .semantics {
                    progressBarRangeInfo = ProgressBarRangeInfo(
                        current = value.coerceIn(valueRange.start, valueRange.endInclusive),
                        range = valueRange,
                        steps = steps
                    )
                }
                .pointerInput(handlePaddingPx) {
                    awaitEachGesture {
                        val down = awaitFirstDown(requireUnconsumed = false)
                        if (!latestEnabled) return@awaitEachGesture
                        // Do not consume the initial down or vertical moves:
                        // a vertical swipe over a slider belongs to the parent
                        // scroll container. The slider only takes over once a
                        // horizontal drag passes touch slop (or on a plain tap).
                        val slop = viewConfiguration.touchSlop
                        var dragStarted = false
                        var cancelled = false
                        while (true) {
                            val event = awaitPointerEvent()
                            val change = event.changes.firstOrNull { it.id == down.id }
                                ?: break
                            if (!change.pressed) {
                                if (!dragStarted && !cancelled) {
                                    latestOnValueChange(
                                        snappedValue(
                                            change.position.x,
                                            size.width.toFloat()
                                        )
                                    )
                                    latestOnFinished?.invoke()
                                }
                                break
                            }
                            if (change.isConsumed) {
                                cancelled = true
                                break
                            }
                            if (!dragStarted) {
                                if (abs(change.position.x - down.position.x) >= slop) {
                                    dragStarted = true
                                    dragging = true
                                    latestOnValueChange(
                                        snappedValue(
                                            change.position.x,
                                            size.width.toFloat()
                                        )
                                    )
                                    change.consume()
                                }
                            } else {
                                latestOnValueChange(
                                    snappedValue(
                                        change.position.x,
                                        size.width.toFloat()
                                    )
                                )
                                change.consume()
                            }
                        }
                        if (dragStarted) {
                            dragging = false
                            latestOnFinished?.invoke()
                        }
                    }
                }
        ) {
            val w = size.width
            val h = size.height
            val centerY = h / 2f
            val startX = handlePaddingPx
            val endX = (w - handlePaddingPx).coerceAtLeast(startX + 1f)
            val handleX = startX + (endX - startX) * fraction
            val disabledAlpha = if (enabled) 1f else 0.4f

            if (gradient != null) {
                val trackHeight = 16.dp.toPx()
                drawRoundRect(
                    brush = gradient,
                    topLeft = Offset(startX, centerY - trackHeight / 2f),
                    size = androidx.compose.ui.geometry.Size(
                        endX - startX,
                        trackHeight
                    ),
                    cornerRadius = androidx.compose.ui.geometry.CornerRadius(
                        trackHeight / 2f
                    ),
                    alpha = disabledAlpha
                )
                val handleHeight = 26.dp.toPx() * handleScale
                val handleWidth = 6.dp.toPx()
                if (haloAlpha > 0.01f) {
                    drawCircle(
                        color = onSurface.copy(alpha = 0.16f * haloAlpha),
                        radius = 20.dp.toPx(),
                        center = Offset(handleX, centerY)
                    )
                }
                drawLine(
                    color = onSurface.copy(alpha = disabledAlpha),
                    start = Offset(handleX, centerY - handleHeight / 2f),
                    end = Offset(handleX, centerY + handleHeight / 2f),
                    strokeWidth = handleWidth,
                    cap = StrokeCap.Round
                )
            } else {
                val inactiveWidth = 4.dp.toPx()
                drawLine(
                    color = onSurfaceVariant.copy(alpha = 0.24f * disabledAlpha),
                    start = Offset(startX, centerY),
                    end = Offset(endX, centerY),
                    strokeWidth = inactiveWidth,
                    cap = StrokeCap.Round
                )

                if (handleX > startX + 0.5f) {
                    val amp = 4.2.dp.toPx() * waveScale
                    val wavelength = 24.dp.toPx()
                    val phase = fraction * 8f
                    val path = Path()
                    val span = handleX - startX
                    val segments = (span / (3.dp.toPx())).toInt().coerceIn(4, 240)
                    for (i in 0..segments) {
                        val t = i / segments.toFloat()
                        val x = startX + span * t
                        val taper = kotlin.math.min(1f, kotlin.math.min(t * 6f, (1f - t) * 6f + 0.25f))
                        val y = centerY + sin((x - startX) / wavelength * 2f * PI.toFloat() + phase) *
                            amp * taper
                        if (i == 0) path.moveTo(x, y) else path.lineTo(x, y)
                    }
                    drawPath(
                        path = path,
                        color = primary.copy(alpha = disabledAlpha),
                        style = Stroke(
                            width = 8.dp.toPx(),
                            cap = StrokeCap.Round,
                            join = StrokeJoin.Round
                        )
                    )
                }

                val handleHeight = 26.dp.toPx() * handleScale
                val handleWidth = 6.dp.toPx() * (if (active) 1.08f else 1f)
                if (haloAlpha > 0.01f) {
                    drawCircle(
                        color = primary.copy(alpha = 0.16f * haloAlpha),
                        radius = 21.dp.toPx(),
                        center = Offset(handleX, centerY)
                    )
                }
                if (active) {
                    val path = Path()
                    val top = centerY - handleHeight / 2f
                    val bottom = centerY + handleHeight / 2f
                    val segments = 14
                    for (i in 0..segments) {
                        val t = i / segments.toFloat()
                        val y = top + (bottom - top) * t
                        val x = handleX + sin(t * 2f * PI.toFloat() + fraction * 6f) * 1.7.dp.toPx()
                        if (i == 0) path.moveTo(x, y) else path.lineTo(x, y)
                    }
                    drawPath(
                        path = path,
                        color = primary.copy(alpha = disabledAlpha),
                        style = Stroke(
                            width = handleWidth,
                            cap = StrokeCap.Round,
                            join = StrokeJoin.Round
                        )
                    )
                } else {
                    drawLine(
                        color = primary.copy(alpha = disabledAlpha),
                        start = Offset(handleX, centerY - handleHeight / 2f),
                        end = Offset(handleX, centerY + handleHeight / 2f),
                        strokeWidth = handleWidth,
                        cap = StrokeCap.Round
                    )
                }
            }
        }
    }
}

/** Expressive setting row with title, supporting text and a themed switch. */
@Composable
fun ExpressiveToggleRow(
    title: String,
    detail: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    toggleDescription: String,
    enabled: Boolean = true,
    statusText: String? = null,
    statusColor: Color = MaterialTheme.colorScheme.onSurfaceVariant
) {
    Column {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleMedium,
                    color = if (enabled) {
                        MaterialTheme.colorScheme.onSurface
                    } else {
                        MaterialTheme.colorScheme.onSurfaceVariant
                    }
                )
                Spacer(Modifier.height(2.dp))
                Text(
                    text = detail,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            Spacer(Modifier.width(10.dp))
            ExpressiveSwitch(
                checked = checked,
                onCheckedChange = if (enabled) onCheckedChange else null,
                enabled = enabled,
                modifier = Modifier.semantics {
                    contentDescription = toggleDescription
                }
            )
        }
        if (statusText != null) {
            Spacer(Modifier.height(6.dp))
            Text(
                text = statusText,
                style = MaterialTheme.typography.bodySmall,
                color = statusColor
            )
        }
    }
}
