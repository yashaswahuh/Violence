/*
 * Enhanced Liquid Glass: slide to confirm.
 *
 * A Compose port of GlassSlideToConfirm of Liquid Glass UI
 * (https://github.com/bilalgursen/liquid-glass), Copyright (c) 2026 Bilal Abdullah Gürşen,
 * MIT License. See NOTICE.
 */
package com.music.violence.ui.eglass

import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsDraggedAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.ClipOp
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.lerp as lerpColor
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.music.violence.ui.components.backdrop.backdrops.rememberCanvasBackdrop
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.abs
import kotlin.math.max

private enum class SlideState { Idle, Pending, Success }

private class SlideDragHolder {
    var finger: Float? = null
    var raw: Float = 0f
    var travel: Float = 1f
}

private val Home = SpringSpec(22f, 0.75f)
private val Morph = SpringSpec(20f, 1f)

/**
 * A track whose thumb is a lens of glass. Dragging it to the end runs [onConfirm] once; let go
 * early and it springs home. While that runs the track draws in to a ring with a spinner; then the
 * thumb takes the fill's colour and draws a check. [onConfirm] returns whether it worked.
 */
@Composable
fun GlassSlideToConfirm(
    text: String,
    onConfirm: suspend () -> Boolean,
    modifier: Modifier = Modifier,
    pendingText: String = text,
    successText: String = text,
    enabled: Boolean = true,
    fill: Color = MaterialTheme.colorScheme.primary,
    height: Dp = 56.dp,
    /** How long the confirmed state stays before the thumb goes home; 0 keeps it confirmed. */
    resetAfterMillis: Long = 1600,
) {
    val dark = glassIsDark()
    val floor = glassFloorColor()
    val ltr = LocalLayoutDirection.current == LayoutDirection.Ltr
    val reduce = reducedGlassMotion()
    val haptics = LocalHapticFeedback.current
    val scope = rememberCoroutineScope()
    var state by remember { mutableStateOf(SlideState.Idle) }
    val drag = remember { SlideDragHolder() }
    var widthPx by remember { mutableIntStateOf(0) }
    var heightPx by remember { mutableIntStateOf(0) }
    val interaction = remember { MutableInteractionSource() }
    val dragging by interaction.collectIsDraggedAsState()
    val position = remember { GlassSpring(0f) }
    val press = remember { GlassSpring(0f) }
    val ring = remember { GlassSpring(0f) }
    val check = remember { GlassSpring(0f) }
    val stretch = remember { GlassSpring(0f) }
    val density = LocalDensity.current

    // Keyed only on discrete state so drag events never cancel/restart the frame loop.
    LaunchedEffect(state, dragging, reduce) {
        val ringAt = if (state == SlideState.Pending) 1f else 0f
        val checkAt = if (state == SlideState.Success) 1f else 0f
        val held = dragging && state == SlideState.Idle
        if (reduce) {
            position.snap(if (state != SlideState.Idle) 1f else drag.finger ?: 0f)
            ring.snap(ringAt)
            check.snap(checkAt)
            press.snap(if (held) 1f else 0f)
            return@LaunchedEffect
        }
        runFrames { dt ->
            val currentFinger = drag.finger
            val goal = if (state != SlideState.Idle) 1f else currentFinger ?: 0f
            val before = position.value
            val a = position.step(goal, if (currentFinger != null) GlassSprings.drag else Home, dt)
            val speed = (position.value - before) / dt * drag.travel / density.density
            stretch.snap(stretch.value + ((abs(speed) * 2.4e-4f).coerceAtMost(0.28f) - stretch.value) * (dt * 18f).coerceAtMost(1f))
            if (stretch.value < 2e-3f) stretch.snap(0f)
            val b = press.step(if (held) 1f else 0f, GlassSprings.press, dt)
            val c = ring.step(ringAt, Morph, dt)
            val d = check.step(checkAt, SpringSpec(12f, 1f), dt)
            held || a || b || c || d || stretch.value != 0f
        }
    }

    fun confirm() {
        if (!enabled || state != SlideState.Idle) return
        state = SlideState.Pending
        drag.finger = null
        haptics.performHapticFeedback(HapticFeedbackType.LongPress)
        scope.launch {
            val worked = try {
                onConfirm()
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                false
            }
            if (worked) {
                state = SlideState.Success
                if (resetAfterMillis > 0) {
                    delay(resetAfterMillis)
                    state = SlideState.Idle
                }
            } else {
                state = SlideState.Idle
            }
        }
    }

    var spin by remember { mutableFloatStateOf(0f) }
    LaunchedEffect(state == SlideState.Pending) {
        while (state == SlideState.Pending) withFrameNanos { spin = (it / 1e9).rem(1000.0).toFloat() }
    }

    // The band of light that keeps crossing the label while idle.
    var shimmer by remember { mutableFloatStateOf(-1f) }
    val shimmerActive = !reduce && state == SlideState.Idle && !dragging
    LaunchedEffect(shimmerActive) {
        if (!shimmerActive) {
            shimmer = -1f
            return@LaunchedEffect
        }
        var start = -1L
        while (true) {
            val now = withFrameNanos { it }
            if (start < 0L) start = now
            val cycle = ((now - start) / 2_600_000_000.0).rem(1.0).toFloat()
            shimmer = lerp(-0.4f, 1.4f, cycle)
        }
    }
    val ink = glassInk()
    val measurer = rememberTextMeasurer()
    val style = remember { TextStyle(fontSize = 15.sp, fontWeight = FontWeight.SemiBold) }
    val shown = when (state) {
        SlideState.Idle -> text
        SlideState.Pending -> pendingText
        SlideState.Success -> successText
    }
    val roomPx = (widthPx - heightPx * 1.9f).toInt().coerceAtLeast(1)
    val measuredLabel = remember(shown, roomPx, measurer) {
        measurer.measure(shown, style, overflow = TextOverflow.Ellipsis, maxLines = 1, constraints = Constraints(maxWidth = roomPx))
    }
    val well = if (dark) Color.White.copy(alpha = 0.10f) else Color.Black.copy(alpha = 0.07f)
    val look = rememberUpdatedState(Triple(measuredLabel, ink, well))
    val fillColor = rememberUpdatedState(fill)

    fun thumb(size: Size, grown: Float): Rect {
        val h = size.height
        val inset = h * 0.08f
        val restW = h * 1.28f
        val restH = h - inset * 2
        val way = (size.width - restW - inset * 2).coerceAtLeast(0f)
        // Against the start the wall gives a little.
        val at = position.value.coerceIn(-0.06f, 1f)
        val round = lerp(restW, restH, ring.value.coerceIn(0f, 1f))
        val x = inset + restW / 2f + at * way + (restW - round) / 2f
        val centre = Offset(if (ltr) x else size.width - x, h / 2f)
        val w = round * (1f + 0.18f * grown + stretch.value)
        val tall = restH * (1f + 0.22f * grown - stretch.value * 0.35f)
        return Rect(centre.x - w / 2f, centre.y - tall / 2f, centre.x + w / 2f, centre.y + tall / 2f)
    }

    val track: DrawScope.() -> Unit = remember(ltr) {
        {
            val (label, wordInk, wellColor) = look.value
            val h = size.height
            val r = CornerRadius(h / 2f)
            val m = ring.value.coerceIn(0f, 1f)
            val knob = thumb(size, 0f)
            // The track draws in to a ring around the thumb.
            val left = if (ltr) lerp(0f, size.width - h, m) else 0f
            val right = if (ltr) size.width else lerp(size.width, h, m)
            drawRoundRect(wellColor, Offset(left, 0f), Size(right - left, h), r)
            val done = max(position.value.coerceIn(0f, 1f), 0f)
            if (done > 0.005f) {
                val from = if (ltr) left else (knob.center.x - h / 2f).coerceAtLeast(left)
                val to = if (ltr) (knob.center.x + h / 2f).coerceAtMost(right) else right
                drawRoundRect(fillColor.value, Offset(from, 0f), Size((to - from).coerceAtLeast(h), h), r, alpha = (done * 3f).coerceAtMost(1f) * (1f - m * 0.65f))
            }
            val centred = (size.width - label.size.width) / 2f
            val aside = (size.width - h * 1.4f - label.size.width) / 2f
            val lead = if (state == SlideState.Idle) centred + h * 0.35f * if (ltr) 1f else -1f else if (ltr) aside else size.width - aside - label.size.width
            val x = lead.coerceIn(0f, (size.width - label.size.width).coerceAtLeast(0f))
            val over = if (state == SlideState.Idle) (1f - position.value.coerceIn(0f, 1f) * 1.3f).coerceIn(0f, 1f) else 1f
            val base = wordInk.copy(alpha = (if (state == SlideState.Idle) 0.55f else 0.9f) * over)
            val s = shimmer
            if (state == SlideState.Idle && s > -0.9f) {
                val at = x + label.size.width * s
                drawText(
                    label,
                    Brush.horizontalGradient(
                        0f to base,
                        0.5f to wordInk.copy(alpha = over),
                        1f to base,
                        startX = at - label.size.width * 0.3f,
                        endX = at + label.size.width * 0.3f,
                    ),
                    Offset(x, (h - label.size.height) / 2f),
                )
            } else {
                drawText(label, base, Offset(x, (h - label.size.height) / 2f))
            }
        }
    }
    val backdrop = rememberCanvasBackdrop(track)
    val chevronPath = remember { Path() }
    val slideHole = remember { Path() }

    Box(
        modifier
            .fillMaxWidth()
            .height(height)
            .semantics(mergeDescendants = true) {
                contentDescription = shown
                role = Role.Button
                liveRegion = LiveRegionMode.Polite
                onClick {
                    confirm()
                    true
                }
            }
            .onSizeChanged {
                widthPx = it.width
                heightPx = it.height
                drag.travel = (it.width - it.height * 1.44f).coerceAtLeast(1f)
            }
            .draggable(
                rememberDraggableState { delta ->
                    if (state != SlideState.Idle || drag.finger == null) return@rememberDraggableState
                    drag.raw += (if (ltr) delta else -delta) / drag.travel
                    val next = if (drag.raw < 0f) rubberBand(drag.raw, 0.06f) else drag.raw.coerceAtMost(1f)
                    drag.finger = next
                    if (reduce) position.snap(next)
                    // The end confirms as the thumb reaches it, finger still down.
                    if (next >= 0.985f) confirm()
                },
                Orientation.Horizontal,
                enabled = enabled,
                interactionSource = interaction,
                onDragStarted = {
                    if (state == SlideState.Idle) {
                        drag.raw = position.value
                        drag.finger = drag.raw
                    }
                },
                onDragStopped = { drag.finger = null },
            )
            .drawBehind {
                if (press.value <= 0.01f) {
                    track()
                    val body = thumb(size, 0f)
                    val done = check.value.coerceIn(0f, 1f)
                    val r = CornerRadius(body.height / 2f)
                    drawRoundRect(Color.Black.copy(alpha = 0.08f), body.topLeft + Offset(0f, 2.dp.toPx()), body.size, r)
                    drawRoundRect(lerpColor(if (dark) Color(0xFFE9EBEF) else Color.White, fillColor.value, done), body.topLeft, body.size, r)
                } else {
                    val body = thumb(size, press.value)
                    slideHole.reset()
                    slideHole.addRoundRect(RoundRect(body, CornerRadius(body.height / 2f)))
                    clipPath(slideHole, ClipOp.Difference) { track() }
                }
            }
            .glassLens(backdrop, floor) { size ->
                val p = press.value
                if (p <= 0.01f) {
                    null
                } else {
                    val body = thumb(size, p)
                    val clear = p.coerceIn(0f, 1f)
                    Lens(
                        body = body,
                        radii = radii(body.height / 2f),
                        optics = Optics(
                            tint = Color.White.copy(alpha = 1f - clear),
                            bevel = 56f,
                            refraction = 36f,
                            magnify = 0.12f,
                            rim = 0.55f * lerp(0.1f, 1f, clear),
                            inner = 0.1f * clear,
                            topReflection = 0.28f * clear,
                            border = Color.Black.copy(alpha = 0.07f * clear),
                            borderWidthDp = 0.5f,
                            shadow = 0.14f,
                        ),
                        shadingHeight = size.height * 1.15f,
                        pad = 18.dp.toPx(),
                        keyed = true,
                    )
                }
            }
            .drawWithContent {
                drawContent()
                val body = thumb(size, press.value)
                val m = ring.value.coerceIn(0f, 1f)
                val done = check.value.coerceIn(0f, 1f)
                val c = body.center
                val unit = size.height * 0.15f
                val glyph = if (done > 0.01f) {
                    inkOn(fillColor.value)
                } else if (press.value > 0.5f && position.value > 0.15f) {
                    inkOn(fillColor.value)
                } else {
                    Color(0xFF171717)
                }
                if (m > 0.5f) {
                    drawArc(
                        glyph,
                        (spin * 396f) % 360f,
                        260f,
                        useCenter = false,
                        topLeft = c - Offset(unit, unit),
                        size = Size(unit * 2, unit * 2),
                        style = Stroke(2.4.dp.toPx(), cap = StrokeCap.Round),
                    )
                } else {
                    // The chevron's stroke bends into a check.
                    val way = if (ltr || done > 0.5f) 1f else -1f
                    chevronPath.reset()
                    chevronPath.moveTo(c.x + way * lerp(-0.4f, -0.95f, done) * unit, c.y + lerp(-0.85f, 0.02f, done) * unit)
                    chevronPath.lineTo(c.x + way * lerp(0.45f, -0.22f, done) * unit, c.y + lerp(0f, 0.72f, done) * unit)
                    chevronPath.lineTo(c.x + way * lerp(-0.4f, 0.98f, done) * unit, c.y + lerp(0.85f, -0.62f, done) * unit)
                    drawPath(chevronPath, glyph, style = Stroke(2.6.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round))
                }
            },
    )
}
