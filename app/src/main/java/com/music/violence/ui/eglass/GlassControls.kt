/*
 * Enhanced Liquid Glass: switch, checkbox, slider and tabs.
 *
 * Compose ports of the Switch, Checkbox, RangeSlider and GlassTabs of Liquid Glass UI
 * (https://github.com/bilalgursen/liquid-glass), Copyright (c) 2026 Bilal Abdullah Gürşen,
 * MIT License; their geometry and motion constants are kept. See NOTICE.
 */
package com.music.violence.ui.eglass

import androidx.compose.ui.unit.Density
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.ClipOp
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathMeasure
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp as lerpColor
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.disabled
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.setProgress
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import com.music.violence.ui.components.backdrop.backdrops.layerBackdrop
import com.music.violence.ui.components.backdrop.backdrops.rememberCanvasBackdrop
import com.music.violence.ui.components.backdrop.backdrops.rememberLayerBackdrop
import com.music.violence.ui.violencestyle.violenceSwitchTrack
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.max
import kotlin.math.roundToInt

private class DragFloat(var value: Float? = null)

private fun trackOff(dark: Boolean) = if (dark) Color(0xFF34353B) else Color(0xFFC6C5C9)

private fun restKnob(dark: Boolean) = if (dark) Color(0xFFE9EBEF) else Color.White

/** The thumb of a switch or slider: frosted white at rest, clear glass while pressed. */
private fun thumbOptics(press: Float, dark: Boolean, refraction: Float): Optics {
    val clear = press.coerceIn(0f, 1f)
    return Optics(
        tint = restKnob(dark).copy(alpha = 1f - clear),
        bevel = 62f,
        refraction = refraction,
        dispersion = 0.12f,
        rim = 0.55f * lerp(0.04f, 1f, clear),
        inner = 0.1f * clear,
        topReflection = 0.3f * clear,
        caustic = 0.08f * clear,
        border = Color.Black.copy(alpha = 0.06f * clear),
        borderWidthDp = 0.5f,
        shadow = 0.12f * lerp(0.55f, 1f, clear),
    )
}

private fun DrawScope.drawRestKnob(body: Rect, color: Color) {
    val r = CornerRadius(body.height / 2f)
    drawRoundRect(Color.Black.copy(alpha = 0.07f), body.topLeft + Offset(0f, 1.5.dp.toPx()), body.size, r)
    drawRoundRect(Color.Black.copy(alpha = 0.05f), body.topLeft - Offset(0.5.dp.toPx(), 0.5.dp.toPx()), Size(body.width + 1.dp.toPx(), body.height + 1.dp.toPx()), r)
    drawRoundRect(color, body.topLeft, body.size, r)
}

/* ------------------------------------------------------------------ Switch ---- */

private const val TRACK_W = 137f
private const val TRACK_H = 60f
private const val KNOB_W = 81f
private const val KNOB_H = 51f
private const val KNOB_PAD = (TRACK_H - KNOB_H) / 2f
private const val SWITCH_LENS = 1.55f

/**
 * The kit's Switch: a frosted white knob on a pill. Held or on its way across, the knob lifts
 * into clear glass half again its size and bends the track under it; it can be dragged or flicked.
 */
@Composable
fun GlassSwitch(
    checked: Boolean,
    onCheckedChange: ((Boolean) -> Unit)?,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    accent: Color? = null,
    height: Dp = 28.dp,
) {
    val dark = glassIsDark()
    val floor = glassFloorColor()
    val on = accent ?: violenceSwitchTrack() ?: GlassAccent
    val off = trackOff(dark)
    val ltr = LocalLayoutDirection.current == LayoutDirection.Ltr
    val reduce = reducedGlassMotion()
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val position = remember { GlassSpring(if (checked) 1f else 0f) }
    val press = remember { GlassSpring(0f) }
    val dragged = remember { DragFloat() }
    var dragging by remember { mutableStateOf(false) }
    LaunchedEffect(checked, pressed, dragging, reduce) {
        val held = pressed || dragging
        if (reduce) {
            position.snap(dragged.value ?: if (checked) 1f else 0f)
            press.snap(if (held) 1f else 0f)
            return@LaunchedEffect
        }
        runFrames { dt ->
            val finger = dragged.value
            val target = finger ?: if (checked) 1f else 0f
            val a = position.step(target, if (finger != null) GlassSprings.drag else SpringSpec(15f, 0.7f), dt)
            val travelling = finger == null && abs(position.value - target) > 0.08f
            val b = press.step(if (held || travelling) 1f else 0f, GlassSprings.press, dt)
            held || a || b
        }
    }
    val colors = rememberUpdatedState(off to on)
    val trackBackdrop = rememberCanvasBackdrop {
        drawSwitchTrack(lerpColor(colors.value.first, colors.value.second, position.value.coerceIn(0f, 1f)))
    }
    fun knob(width: Float, scale: Float): Rect {
        val unit = width / TRACK_W
        val travel = (TRACK_W - KNOB_W - KNOB_PAD * 2) * unit
        val start = (KNOB_PAD + KNOB_W / 2f) * unit
        val x = start + position.value.coerceIn(-0.12f, 1.12f) * travel
        val centre = Offset(if (ltr) x else width - x, TRACK_H / 2f * unit)
        val half = Offset(KNOB_W * unit * scale / 2f, KNOB_H * unit * scale / 2f)
        return Rect(centre - half, centre + half)
    }
    var travelPx by remember { mutableFloatStateOf(1f) }
    val density = LocalDensity.current
    val switchHole = remember { Path() }

    Box(
        modifier
            .graphicsLayer { alpha = if (enabled) 1f else 0.45f }
            .then(
                if (onCheckedChange != null) {
                    Modifier
                        .minimumInteractiveComponentSize()
                        .toggleable(checked, interaction, indication = null, enabled = enabled, role = Role.Switch, onValueChange = onCheckedChange)
                        .draggable(
                            rememberDraggableState { delta ->
                                val from = dragged.value ?: position.value
                                val next = (from + (if (ltr) delta else -delta) / travelPx).coerceIn(0f, 1f)
                                dragged.value = next
                                if (reduce) position.snap(next)
                            },
                            Orientation.Horizontal,
                            enabled = enabled,
                            onDragStarted = {
                                dragged.value = position.value
                                dragging = true
                            },
                            onDragStopped = { velocity ->
                                val at = dragged.value ?: position.value
                                val speed = if (ltr) velocity else -velocity
                                // A flick decides by its direction, a slow drag by where it was left.
                                val flick = with(density) { 110.dp.toPx() }
                                val next = if (abs(speed) > flick) speed > 0 else at > 0.5f
                                dragged.value = null
                                dragging = false
                                if (next != checked) onCheckedChange(next)
                            },
                        )
                } else {
                    Modifier
                },
            )
            .size(height * (TRACK_W / TRACK_H), height)
            .layout { measurable, constraints ->
                val placeable = measurable.measure(constraints)
                travelPx = placeable.width * (TRACK_W - KNOB_W - KNOB_PAD * 2) / TRACK_W
                layout(placeable.width, placeable.height) { placeable.place(0, 0) }
            }
            .drawBehind {
                val p = press.value
                if (p <= 0.01f) {
                    drawSwitchTrack(lerpColor(off, on, position.value.coerceIn(0f, 1f)))
                    drawRestKnob(knob(size.width, 1f), restKnob(dark))
                } else {
                    val body = knob(size.width, lerp(1f, SWITCH_LENS, p))
                    switchHole.reset()
                    switchHole.addRoundRect(RoundRect(body, CornerRadius(body.height / 2f)))
                    clipPath(switchHole, ClipOp.Difference) {
                        drawSwitchTrack(lerpColor(off, on, position.value.coerceIn(0f, 1f)))
                    }
                }
            }
            .glassLens(trackBackdrop, floor) { node ->
                val p = press.value
                if (p <= 0.01f) {
                    null
                } else {
                    val body = knob(node.width, lerp(1f, SWITCH_LENS, p))
                    Lens(
                        body = body,
                        radii = radii(body.height / 2f),
                        optics = thumbOptics(p, dark, refraction = 26f),
                        shadingHeight = KNOB_H * (node.width / TRACK_W) * SWITCH_LENS,
                        pad = 16.dp.toPx(),
                        keyed = true,
                    )
                }
            },
    )
}

private fun DrawScope.drawSwitchTrack(color: Color) {
    drawRoundRect(color, cornerRadius = CornerRadius(size.height / 2f))
}

/* ------------------------------------------------------------------ Checkbox ---- */

/** The kit's Checkbox: a well that fills with the accent, its tick drawing itself, under a cap of glass. */
@Composable
fun GlassCheckbox(
    checked: Boolean,
    onCheckedChange: ((Boolean) -> Unit)?,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    accent: Color = MaterialTheme.colorScheme.primary,
    size: Dp = 22.dp,
) {
    val dark = glassIsDark()
    val floor = glassFloorColor()
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val fill = rememberGlassSpring(if (checked) 1f else 0f, SpringSpec(18f, 1f))
    val press = rememberGlassSpring(if (pressed) 1f else 0f, GlassSprings.press)
    val well = if (dark) Color.White.copy(alpha = 0.14f) else Color.Black.copy(alpha = 0.10f)
    val line = if (dark) Color.White.copy(alpha = 0.34f) else Color.Black.copy(alpha = 0.26f)
    val tick = inkOn(accent)
    val look = rememberUpdatedState(listOf(well, line, accent, tick))
    val tickFull = remember { Path() }
    val tickPart = remember { Path() }
    val tickMeasure = remember { PathMeasure() }
    val content: DrawScope.() -> Unit = remember {
        {
            val (w, l, a, t) = look.value
            drawCheckbox(fill.value.coerceIn(0f, 1.1f), w, l, a, t, tickFull, tickPart, tickMeasure)
        }
    }
    val backdrop = rememberCanvasBackdrop(content)

    Box(
        modifier
            .graphicsLayer { alpha = if (enabled) 1f else 0.45f }
            .then(
                if (onCheckedChange != null) {
                    Modifier
                        .minimumInteractiveComponentSize()
                        .toggleable(checked, interaction, indication = null, enabled = enabled, role = Role.Checkbox, onValueChange = onCheckedChange)
                } else {
                    Modifier
                },
            )
            .size(size)
            .graphicsLayer {
                val s = 1f + 0.18f * press.value
                scaleX = s
                scaleY = s
                clip = false
            }
            .drawBehind { if (!glassShaderSupported) content() }
            .glassLens(if (glassShaderSupported) backdrop else null, floor) { node ->
                if (!glassShaderSupported) {
                    null
                } else {
                    Lens(
                        body = Rect(Offset.Zero, node),
                        radii = radii(node.width * 0.3f),
                        optics = Optics(
                            tint = Color.Transparent,
                            bevel = 55f,
                            refraction = 22f,
                            rim = 0.6f,
                            inner = 0.08f,
                            topReflection = 0.2f,
                            shadow = 0.1f,
                        ),
                        shadingHeight = node.height,
                        pad = 6.dp.toPx(),
                    )
                }
            },
    )
}

private fun DrawScope.drawCheckbox(
    on: Float,
    well: Color,
    line: Color,
    accent: Color,
    tick: Color,
    full: Path,
    part: Path,
    measure: PathMeasure,
) {
    val s = size.width
    val r = CornerRadius(s * 0.3f)
    drawRoundRect(well, cornerRadius = r)
    val stroke = 1.4.dp.toPx()
    drawRoundRect(line, Offset(stroke / 2, stroke / 2), Size(s - stroke, s - stroke), r, style = Stroke(stroke), alpha = (1f - on).coerceIn(0f, 1f))
    if (on <= 0.001f) return
    val grown = s * lerp(0.5f, 1f, on.coerceAtMost(1f))
    val inset = (s - grown) / 2f
    drawRoundRect(accent, Offset(inset, inset), Size(grown, grown), CornerRadius(grown * 0.3f), alpha = (on * 1.6f).coerceIn(0f, 1f))
    val draw = smoothstep(0.25f, 1f, on)
    if (draw <= 0.01f) return
    val c = s / 2f
    full.reset()
    full.moveTo(c - 0.27f * s, c + 0.02f * s)
    full.lineTo(c - 0.08f * s, c + 0.20f * s)
    full.lineTo(c + 0.29f * s, c - 0.20f * s)
    measure.setPath(full, false)
    part.reset()
    measure.getSegment(0f, measure.length * draw, part, true)
    drawPath(part, tick, style = Stroke(s * 0.13f, cap = StrokeCap.Round, join = StrokeJoin.Round))
}

/* ------------------------------------------------------------------ Slider ---- */

private const val SLIDER_TRACK = 32f
private val SLIDER_LENS = Size(245f, 120f)
private val SLIDER_REST = Size(132f, 68f)

/**
 * The kit's slider: a white thumb on a filled track which, held, becomes a long drop of clear
 * glass that bends the track under it and stretches with its speed.
 */
@Composable
fun GlassSlider(
    value: Float,
    onValueChange: (Float) -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    valueRange: ClosedFloatingPointRange<Float> = 0f..1f,
    steps: Int = 0,
    onValueChangeFinished: (() -> Unit)? = null,
    accent: Color = MaterialTheme.colorScheme.primary,
    trackHeight: Dp = 8.dp,
) {
    val dark = glassIsDark()
    val floor = glassFloorColor()
    val ltr = LocalLayoutDirection.current == LayoutDirection.Ltr
    val reduce = reducedGlassMotion()
    val span = (valueRange.endInclusive - valueRange.start).takeIf { it > 0f } ?: 1f
    val fraction = ((value - valueRange.start) / span).coerceIn(0f, 1f)
    val finger = remember { DragFloat() }
    var isDragging by remember { mutableStateOf(false) }
    var tapped by remember { mutableStateOf(false) }
    val held = tapped || isDragging
    val position = remember { GlassSpring(fraction) }
    val press = remember { GlassSpring(0f) }
    val stretch = remember { GlassSpring(0f) }
    var width by remember { mutableFloatStateOf(1f) }
    val density = LocalDensity.current
    val unit = with(density) { trackHeight.toPx() } / SLIDER_TRACK
    val restWidth = SLIDER_REST.width * unit

    val targetFraction = rememberUpdatedState(fraction)
    // While held (without reduced motion), keep the key constant so drag updates don't restart the loop.
    LaunchedEffect(if (held && !reduce) Unit else fraction, held, reduce) {
        if (reduce) {
            position.snap(finger.value ?: targetFraction.value)
            press.snap(if (held) 1f else 0f)
            stretch.snap(0f)
            return@LaunchedEffect
        }
        runFrames { dt ->
            val target = finger.value ?: targetFraction.value
            val before = position.value
            val a = position.step(target, SpringSpec(30f, 1f), dt)
            val speed = (position.value - before) / dt * (width - restWidth)
            val wanted = (speed / density.density * 3e-5f * 3f).coerceIn(-0.04f, 0.04f) * 4f
            val eased = stretch.value + (wanted - stretch.value) * (dt * 18f).coerceAtMost(1f)
            stretch.snap(if (abs(eased) < 1e-3f) 0f else eased)
            val b = press.step(if (held) 1f else 0f, GlassSprings.press, dt)
            held || a || b || stretch.value != 0f
        }
    }

    fun snapped(f: Float): Float {
        val clamped = f.coerceIn(0f, 1f)
        val stepped = if (steps > 0) (clamped * (steps + 1)).roundToInt() / (steps + 1f) else clamped
        return valueRange.start + stepped * span
    }
    fun fractionAt(x: Float): Float {
        val f = ((x - restWidth / 2f) / (width - restWidth).coerceAtLeast(1f)).coerceIn(0f, 1f)
        return if (ltr) f else 1f - f
    }
    val change = rememberUpdatedState(onValueChange)
    val finished = rememberUpdatedState(onValueChangeFinished)
    val lastX = remember { floatArrayOf(0f) }

    fun thumbCentre(node: Size): Offset {
        val travel = (node.width - restWidth).coerceAtLeast(0f)
        val x = restWidth / 2f + position.value.coerceIn(0f, 1f) * travel
        return Offset(if (ltr) x else node.width - x, node.height / 2f)
    }
    val look = rememberUpdatedState(trackOff(dark) to accent)
    val track: DrawScope.() -> Unit = remember(unit, ltr) {
        {
            val (off, on) = look.value
            val h = unit * SLIDER_TRACK
            val top = (size.height - h) / 2f
            val r = CornerRadius(h / 2f)
            val travel = (size.width - restWidth).coerceAtLeast(0f)
            val along = restWidth / 2f + position.value.coerceIn(0f, 1f) * travel
            drawRoundRect(off, Offset(0f, top), Size(size.width, h), r)
            if (ltr) {
                drawRoundRect(on, Offset(0f, top), Size(max(along, h), h), r)
            } else {
                val w = max(along, h)
                drawRoundRect(on, Offset(size.width - w, top), Size(w, h), r)
            }
        }
    }
    val backdrop = rememberCanvasBackdrop(track)
    val sliderHole = remember { Path() }
    fun sliderLensBody(node: Size): Rect {
        val p = press.value
        val s = stretch.value
        val w = lerp(SLIDER_REST.width, SLIDER_LENS.width, p) * unit * (1f + abs(s))
        val h = lerp(SLIDER_REST.height, SLIDER_LENS.height, p) * unit * (1f - abs(s) * 0.45f)
        val c = thumbCentre(node) + Offset(-s * 60f * unit, 0f)
        return Rect(c.x - w / 2f, c.y - h / 2f, c.x + w / 2f, c.y + h / 2f)
    }

    Box(
        modifier
            .fillMaxWidth()
            .height(44.dp)
            .graphicsLayer { alpha = if (enabled) 1f else 0.45f }
            .semantics {
                progressBarRangeInfo = ProgressBarRangeInfo(value.coerceIn(valueRange.start, valueRange.endInclusive), valueRange, steps)
                if (!enabled) disabled()
                setProgress { wanted ->
                    if (!enabled) return@setProgress false
                    change.value(snapped((wanted - valueRange.start) / span))
                    finished.value?.invoke()
                    true
                }
            }
            .then(
                if (enabled) {
                    Modifier
                        .pointerInput(valueRange, steps, ltr) {
                            detectTapGestures(
                                onPress = {
                                    tapped = true
                                    try {
                                        tryAwaitRelease()
                                    } finally {
                                        tapped = false
                                    }
                                },
                                onTap = {
                                    change.value(snapped(fractionAt(it.x)))
                                    finished.value?.invoke()
                                },
                            )
                        }
                        .draggable(
                            rememberDraggableState { delta ->
                                lastX[0] += delta
                                val f = fractionAt(lastX[0])
                                finger.value = f
                                if (reduce) position.snap(f)
                                change.value(snapped(f))
                            },
                            Orientation.Horizontal,
                            onDragStarted = { start ->
                                lastX[0] = start.x
                                val f = fractionAt(start.x)
                                finger.value = f
                                isDragging = true
                                if (reduce) position.snap(f)
                                change.value(snapped(f))
                            },
                            onDragStopped = {
                                finger.value = null
                                isDragging = false
                                finished.value?.invoke()
                            },
                        )
                } else {
                    Modifier
                },
            )
            .layout { measurable, constraints ->
                val placeable = measurable.measure(constraints)
                width = placeable.width.toFloat()
                layout(placeable.width, placeable.height) { placeable.place(0, 0) }
            }
            .drawBehind {
                if (press.value <= 0.01f) {
                    track()
                    val c = thumbCentre(size)
                    val half = Offset(SLIDER_REST.width * unit / 2f, SLIDER_REST.height * unit / 2f)
                    drawRestKnob(Rect(c - half, c + half), restKnob(dark))
                } else {
                    val body = sliderLensBody(size)
                    sliderHole.reset()
                    sliderHole.addRoundRect(RoundRect(body, CornerRadius(body.height / 2f)))
                    clipPath(sliderHole, ClipOp.Difference) { track() }
                }
            }
            .glassLens(backdrop, floor) { node ->
                val p = press.value
                if (p <= 0.01f) {
                    null
                } else {
                    val body = sliderLensBody(node)
                    Lens(
                        body = body,
                        radii = radii(body.height / 2f),
                        optics = thumbOptics(p, dark, refraction = 37f),
                        shadingHeight = SLIDER_LENS.height * unit,
                        pad = ceil(SLIDER_LENS.width * unit * 0.25f),
                        keyed = true,
                    )
                }
            },
    )
}

/**
 * GlassSlider's thumb laid on a bar someone else draws: the player's scrubber and volume, which
 * have more to say than a slider can. [track] draws the bar; touches are the caller's.
 */
@Composable
fun GlassThumbBar(
    position: () -> Float,
    held: Boolean,
    presence: () -> Float,
    modifier: Modifier = Modifier,
    thumbTrack: Dp = 6.dp,
    track: DrawScope.() -> Unit,
) {
    val reduce = reducedGlassMotion()
    val press = remember { GlassSpring(0f) }
    val stretch = remember { GlassSpring(0f) }
    var width by remember { mutableFloatStateOf(1f) }
    val density = LocalDensity.current
    val unit = with(density) { thumbTrack.toPx() } / SLIDER_TRACK
    val restWidth = SLIDER_REST.width * unit
    val at = rememberUpdatedState(position)

    LaunchedEffect(held, reduce) {
        if (reduce) {
            press.snap(if (held) 1f else 0f)
            stretch.snap(0f)
            return@LaunchedEffect
        }
        var before = at.value()
        runFrames { dt ->
            val now = at.value()
            val speed = (now - before) / dt * (width - restWidth)
            before = now
            val wanted = if (held) (speed / density.density * 3e-5f * 3f).coerceIn(-0.04f, 0.04f) * 4f else 0f
            val eased = stretch.value + (wanted - stretch.value) * (dt * 18f).coerceAtMost(1f)
            stretch.snap(if (abs(eased) < 1e-3f) 0f else eased)
            val moving = press.step(if (held) 1f else 0f, GlassSprings.press, dt)
            held || moving || stretch.value != 0f
        }
    }

    fun centre(node: Size): Offset = Offset(
        restWidth / 2f + at.value().coerceIn(0f, 1f) * (node.width - restWidth).coerceAtLeast(0f),
        node.height / 2f,
    )
    fun lensBody(node: Size): Rect {
        val p = press.value
        val s = stretch.value
        val w = lerp(SLIDER_REST.width, SLIDER_LENS.width, p) * unit * (1f + abs(s))
        val h = lerp(SLIDER_REST.height, SLIDER_LENS.height, p) * unit * (1f - abs(s) * 0.45f)
        val c = centre(node) + Offset(-s * 60f * unit, 0f)
        return Rect(c.x - w / 2f, c.y - h / 2f, c.x + w / 2f, c.y + h / 2f)
    }
    val backdrop = rememberCanvasBackdrop(track)
    val hole = remember { Path() }

    Box(
        modifier
            .layout { measurable, constraints ->
                val placeable = measurable.measure(constraints)
                width = placeable.width.toFloat()
                layout(placeable.width, placeable.height) { placeable.place(0, 0) }
            }
            .drawBehind {
                val shown = presence().coerceIn(0f, 1f)
                if (press.value <= 0.01f || shown <= 0.01f) {
                    track()
                    if (shown > 0.01f) {
                        val c = centre(size)
                        val half = Offset(SLIDER_REST.width * unit * shown / 2f, SLIDER_REST.height * unit * shown / 2f)
                        drawRestKnob(Rect(c - half, c + half), Color.White)
                    }
                } else {
                    // The lens redraws what it covers, bent; the straight bar is cut away under it.
                    val body = lensBody(size)
                    hole.reset()
                    hole.addRoundRect(RoundRect(body, CornerRadius(body.height / 2f)))
                    clipPath(hole, ClipOp.Difference) { track() }
                }
            }
            .glassLens(backdrop, Color(0xFF1C1C1E)) { node ->
                val p = press.value
                if (p <= 0.01f || presence() <= 0.01f) {
                    null
                } else {
                    val body = lensBody(node)
                    Lens(
                        body = body,
                        radii = radii(body.height / 2f),
                        optics = thumbOptics(p, dark = false, refraction = 37f),
                        shadingHeight = SLIDER_LENS.height * unit,
                        pad = ceil(SLIDER_LENS.width * unit * 0.25f),
                        keyed = true,
                    )
                }
            },
    )
}

/**
 * A round thumb moved by someone else over a picture someone else draws: the equaliser's faders,
 * balance and tone pad. Frosted white at rest; held, it lifts into a lens over [track].
 */
@Composable
fun GlassKnobCanvas(
    held: Boolean,
    centre: Density.(Size) -> Offset,
    radius: Dp,
    modifier: Modifier = Modifier,
    track: DrawScope.() -> Unit,
) {
    val reduce = reducedGlassMotion()
    val press = remember { GlassSpring(0f) }
    LaunchedEffect(held, reduce) {
        val target = if (held) 1f else 0f
        if (reduce) press.snap(target) else press.animateTo(target, GlassSprings.press)
    }
    val backdrop = rememberCanvasBackdrop(track)
    val hole = remember { Path() }
    fun Density.lensRadius(): Float = radius.toPx() * lerp(1f, 1.75f, press.value)
    Box(
        modifier
            .drawBehind {
                val c = centre(size)
                if (press.value <= 0.01f) {
                    track()
                    val r = radius.toPx()
                    drawRestKnob(Rect(c.x - r, c.y - r, c.x + r, c.y + r), Color.White)
                } else {
                    val r = lensRadius()
                    hole.reset()
                    hole.addOval(Rect(c.x - r, c.y - r, c.x + r, c.y + r))
                    clipPath(hole, ClipOp.Difference) { track() }
                }
            }
            .glassLens(backdrop, Color(0xFF1C1C1E)) { node ->
                val p = press.value
                if (p <= 0.01f) {
                    null
                } else {
                    val c = centre(node)
                    val r = lensRadius()
                    Lens(
                        body = Rect(c.x - r, c.y - r, c.x + r, c.y + r),
                        radii = radii(r),
                        optics = thumbOptics(p, dark = false, refraction = 37f),
                        shadingHeight = r * 2,
                        pad = ceil(r),
                        keyed = true,
                    )
                }
            },
    )
}

/* ------------------------------------------------------------------ Tabs ---- */

/**
 * The kit's GlassTabs: labels on a pill track, the chosen one on a resting pill. When the choice
 * moves, or a label is held, the pill lifts into a swelling lens that magnifies what it passes.
 * Labels that don't fit their share keep their own widths and scroll.
 */
@Composable
fun GlassTabs(
    options: List<String>,
    selectedIndex: Int,
    onSelect: (Int) -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    height: Dp = 40.dp,
) {
    if (options.isEmpty()) return
    val dark = glassIsDark()
    val floor = glassFloorColor()
    val haptics = LocalHapticFeedback.current
    val density = LocalDensity.current
    val reduce = reducedGlassMotion()
    val ltr = LocalLayoutDirection.current == LayoutDirection.Ltr
    val style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold)
    val measurer = rememberTextMeasurer()
    val selected = selectedIndex.takeIf { it in options.indices }
    val trackOptics = remember(dark) {
        GlassOpticsPresets.clear(dark).copy(
            tint = if (dark) Color.White.copy(alpha = 0.08f) else Color.Black.copy(alpha = 0.05f),
            blurDp = 0f,
            bevel = 28f,
            refraction = 18f,
            rim = 0.40f,
            topReflection = 0.14f,
            inner = 0.05f,
            border = if (dark) Color.White.copy(alpha = 0.24f) else Color.White.copy(alpha = 0.72f),
            borderWidthDp = 0.6f,
            shadow = 0f,
        )
    }
    val pillColor = if (dark) Color.White.copy(alpha = 0.20f) else Color.White.copy(alpha = 0.78f)
    val ink = glassInk()

    BoxWithConstraints(modifier.fillMaxWidth().height(height)) {
        val inset = with(density) { 4.dp.toPx() }
        val viewport = constraints.maxWidth.toFloat()
        val room = viewport - inset * 2f
        val natural = remember(options, style, measurer, density) {
            options.map { measurer.measure(it, style, maxLines = 1, softWrap = false).size.width + with(density) { 32.dp.toPx() } }
        }
        val needed = natural.sum()
        val scrolls = needed > room
        val widths = when {
            scrolls -> natural
            natural.max() * options.size <= room -> List(options.size) { room / options.size }
            else -> natural.map { it + (room - needed) / options.size }
        }
        val starts = widths.runningFold(inset) { start, w -> start + w }
        val content = if (scrolls) needed + inset * 2f else viewport

        var held by remember { mutableStateOf<Int?>(null) }
        val finger = remember { DragFloat() }
        var isDragging by remember { mutableStateOf(false) }
        val aim = held ?: selected
        val start = remember { GlassSpring(aim?.let(starts::get) ?: 0f) }
        val span = remember { GlassSpring(aim?.let(widths::get) ?: 0f) }
        val press = remember { GlassSpring(0f) }
        var placed by remember { mutableStateOf(false) }

        LaunchedEffect(aim, isDragging, widths, held, reduce) {
            if (aim == null) return@LaunchedEffect
            val wide = widths[aim]
            fun target() = finger.value?.let { (it - wide / 2f).coerceIn(inset, content - inset - wide) } ?: starts[aim]
            if (!placed || reduce) {
                start.snap(target())
                span.snap(wide)
                press.snap(0f)
                placed = true
                return@LaunchedEffect
            }
            runFrames { dt ->
                val f = finger.value
                val a = start.step(target(), if (f != null) GlassSprings.drag else GlassSprings.slide, dt)
                val b = span.step(wide, GlassSprings.slide, dt)
                val travelling = abs(start.value - target()) > 6f * density.density
                val c = press.step(if (held != null || f != null || travelling) 1f else 0f, GlassSprings.press, dt)
                f != null || a || b || c
            }
        }

        val scroll = rememberScrollState()
        LaunchedEffect(selected, natural, viewport) {
            if (!scrolls || selected == null) return@LaunchedEffect
            val most = snapshotFlow { scroll.maxValue }.first { it > 0 }
            val centred = (starts[selected] + widths[selected] / 2f - viewport / 2f).roundToInt().coerceIn(0, most)
            if (reduce) scroll.scrollTo(centred) else scroll.animateScrollTo(centred)
        }

        fun nearest(x: Float): Int = options.indices.minByOrNull { abs(starts[it] + widths[it] / 2f - x) } ?: 0
        fun choose(index: Int) {
            if (index != selected) {
                haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                onSelect(index)
            }
        }

        val labels = rememberLayerBackdrop()
        val tabsHole = remember { Path() }
        fun tabsLensBody(node: Size): Rect {
            val p = press.value
            val restH = node.height - inset * 2f
            val w = span.value * (1f + 0.12f * p)
            val h = restH * (1f + 0.35f * p)
            val x = if (ltr) start.value else node.width - start.value - span.value
            val centre = Offset(x + span.value / 2f, node.height / 2f)
            return Rect(centre.x - w / 2f, centre.y - h / 2f, centre.x + w / 2f, centre.y + h / 2f)
        }
        val contentDp = with(density) { content.toDp() }
        Box(
            Modifier
                .fillMaxWidth()
                .height(height)
                .glassPane(CircleShape, trackOptics, floor)
                .then(
                    if (scrolls) {
                        Modifier.clip(CircleShape).horizontalScroll(scroll)
                    } else if (enabled) {
                        Modifier.draggable(
                            rememberDraggableState { delta ->
                                val next = (finger.value ?: 0f) + if (ltr) delta else -delta
                                finger.value = next
                                if (reduce) start.snap((next - widths[aim ?: 0] / 2f).coerceIn(inset, content - inset - widths[aim ?: 0]))
                            },
                            Orientation.Horizontal,
                            onDragStarted = { at ->
                                finger.value = if (ltr) at.x else viewport - at.x
                                isDragging = true
                            },
                            onDragStopped = {
                                finger.value?.let { x -> choose(nearest(x.coerceIn(0f, content))) }
                                finger.value = null
                                isDragging = false
                            },
                        )
                    } else {
                        Modifier
                    },
                ),
        ) {
            Box(Modifier.width(contentDp).height(height)) {
                // The labels and the resting pill: what the lens looks through.
                Box(
                    Modifier
                        .matchParentSize()
                        .drawWithContent {
                            val p = press.value
                            if (aim == null || p <= 0.01f || !glassShaderSupported) {
                                this@drawWithContent.drawContent()
                            } else {
                                val body = tabsLensBody(size)
                                tabsHole.reset()
                                tabsHole.addRoundRect(RoundRect(body, CornerRadius(body.height / 2f)))
                                clipPath(tabsHole, ClipOp.Difference) { this@drawWithContent.drawContent() }
                            }
                        }
                        .layerBackdrop(labels)
                        .drawBehind {
                            if (aim == null) return@drawBehind
                            val resting = (1f - press.value).coerceIn(0f, 1f)
                            if (resting <= 0.01f) return@drawBehind
                            val h = size.height - inset * 2f
                            val x = if (ltr) start.value else size.width - start.value - span.value
                            val cr = CornerRadius(h / 2f)
                            val topLeft = Offset(x, inset)
                            val pillSize = Size(span.value, h)
                            drawRoundRect(pillColor, topLeft, pillSize, cr, alpha = resting)
                            drawRoundRect(
                                Brush.verticalGradient(
                                    0f to Color.White.copy(alpha = if (dark) 0.42f else 0.85f),
                                    0.5f to Color.White.copy(alpha = if (dark) 0.10f else 0.30f),
                                    1f to Color.White.copy(alpha = if (dark) 0.24f else 0.55f),
                                    startY = inset,
                                    endY = inset + h,
                                ),
                                topLeft = topLeft,
                                size = pillSize,
                                cornerRadius = cr,
                                alpha = resting,
                                style = Stroke(0.75.dp.toPx()),
                            )
                        },
                ) {
                    options.forEachIndexed { index, label ->
                        key(index) {
                            val source = remember { MutableInteractionSource() }
                            val pressed by source.collectIsPressedAsState()
                            LaunchedEffect(pressed) {
                                if (pressed && index != selected) {
                                    delay(100)
                                    held = index
                                } else if (pressed) {
                                    held = index
                                } else if (held == index) {
                                    delay(80)
                                    held = null
                                }
                            }
                            Box(
                                Modifier
                                    .offset { IntOffset(starts[index].roundToInt(), 0) }
                                    .width(with(density) { widths[index].toDp() })
                                    .height(height)
                                    .selectable(
                                        selected = index == selected,
                                        interactionSource = source,
                                        indication = null,
                                        enabled = enabled,
                                        role = Role.Tab,
                                    ) { choose(index) },
                                contentAlignment = Alignment.Center,
                            ) {
                                Text(
                                    label,
                                    style = style,
                                    color = if (index == selected) ink else ink.copy(alpha = 0.62f),
                                    maxLines = 1,
                                    softWrap = false,
                                )
                            }
                        }
                    }
                }
                // The lens: beside the labels, never above them in the tree, so it can read their layer.
                Box(
                    Modifier
                        .matchParentSize()
                        .glassLens(labels, floor) { node ->
                            val p = press.value
                            if (aim == null || p <= 0.01f || !glassShaderSupported) {
                                null
                            } else {
                                val body = tabsLensBody(node)
                                Lens(
                                    body = body,
                                    radii = radii(body.height / 2f),
                                    optics = Optics(
                                        tint = if (dark) Color.White.copy(alpha = 0.08f) else Color.White.copy(alpha = 0.28f),
                                        bevel = 50f,
                                        refraction = 30f,
                                        magnify = 0.16f,
                                        rim = 0.55f,
                                        inner = 0.1f,
                                        border = ink.copy(alpha = 0.08f),
                                        borderWidthDp = 0.5f,
                                    ),
                                    shadingHeight = body.height * 1.35f,
                                    pad = 16.dp.toPx(),
                                    opacity = (p * 3f).coerceIn(0f, 1f),
                                    keyed = true,
                                )
                            }
                        },
                )
            }
        }
    }
}
