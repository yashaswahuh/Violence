/*
 * Enhanced Liquid Glass: what a press does to glass.
 *
 * The swell, the pull through a rubber band, the white light under a press and the glow let
 * into a button follow Liquid Glass UI (https://github.com/bilalgursen/liquid-glass),
 * Copyright (c) 2026 Bilal Abdullah Gürşen, MIT License; the light and the pull are, there,
 * those of Glass HQ's liquid-glass (MIT, https://github.com/Glass-HQ/liquid-glass). See NOTICE.
 */
package com.music.violence.ui.eglass

import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.interaction.InteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sqrt

/** The state of one piece of glass under a finger. */
@Stable
class GlassTouchState {
    var finger by mutableStateOf(false)
        internal set
    var held by mutableStateOf(false)
        internal set
    var at by mutableStateOf(Offset.Zero)
        internal set
    var drag by mutableStateOf(Offset.Zero)
        internal set
    var size = Size.Zero
        internal set

    val press = GlassSpring(0f)
    val growX = GlassSpring(0f)
    val growY = GlassSpring(0f)
    val pullX = GlassSpring(0f)
    val pullY = GlassSpring(0f)
    val light = GlassSpring(0f)
    val glow = GlassSpring(0f)
    val spread = GlassSpring(0f)

    /** Bumped to answer something that ended by itself: the glass swells once, lit at its centre. */
    var pulses by mutableStateOf(0)
        private set

    fun pulse() {
        pulses++
    }
}

/**
 * [interactions] says when the press counts (a scroll never presses); the state's own pointer
 * watcher (see [glassTouch]) says where it is and how far it has pulled.
 */
/** How the kit's Dialog arrives: from a little small and faint, springing to its size. */
@Composable
fun Modifier.glassRise(): Modifier {
    if (!enhancedGlass() || reducedGlassMotion()) return this
    val arrived = remember { GlassSpring(0f) }
    LaunchedEffect(Unit) { arrived.animateTo(1f, SpringSpec(16f, 0.6f)) }
    return graphicsLayer {
        val t = arrived.value
        scaleX = lerp(0.92f, 1f, t)
        scaleY = scaleX
        alpha = t.coerceIn(0f, 1f)
    }
}

@Composable
fun rememberGlassTouch(interactions: InteractionSource?): GlassTouchState {
    val state = remember { GlassTouchState() }
    val pressed = interactions?.collectIsPressedAsState()?.value ?: state.finger
    LaunchedEffect(pressed) { state.held = pressed }
    val reduce = reducedGlassMotion()
    val target = if (state.held) 1f else 0f
    LaunchedEffect(state.held, reduce) {
        if (reduce) {
            state.press.snap(target)
            state.light.snap(target)
            listOf(state.growX, state.growY, state.pullX, state.pullY, state.glow).forEach { it.snap(0f) }
            return@LaunchedEffect
        }
        runFrames { dt ->
            var moving = state.press.step(target, GlassSprings.press, dt)
            moving = state.growX.step(target, GlassSprings.hoverX, dt) or moving
            moving = state.growY.step(target, GlassSprings.hoverY, dt) or moving
            moving = state.light.step(target, if (state.held) GlassSprings.lightRise else GlassSprings.lightFade, dt) or moving
            val pull = if (state.held) state.drag else Offset.Zero
            val spec = if (state.held) GlassSprings.follow else GlassSprings.release
            moving = state.pullX.step(pull.x, spec, dt) or moving
            moving = state.pullY.step(pull.y, spec, dt) or moving
            moving
        }
    }
    // The glow let into a button: up fast, held a moment, then fading as it spreads.
    LaunchedEffect(state.held, state.pulses, reduce) {
        if (reduce) return@LaunchedEffect
        val lit = state.held || state.pulses > 0 && state.glow.value < 0.05f
        if (state.held) {
            state.spread.snap(0f)
            runFrames { dt -> state.glow.step(1f, SpringSpec(60f, 1f), dt) }
        } else {
            if (lit && state.pulses > 0 && state.glow.value < 0.05f) {
                state.spread.snap(0f)
                runFrames { dt -> state.glow.step(1f, SpringSpec(24f, 1f), dt) }
            }
            if (state.glow.value <= 0f) return@LaunchedEffect
            delay(120)
            runFrames { dt ->
                val a = state.glow.step(0f, SpringSpec(5.5f, 1f), dt)
                val b = state.spread.step(1f, SpringSpec(5f, 1f), dt)
                a || b
            }
        }
    }
    LaunchedEffect(state.pulses) {
        if (state.pulses == 0 || reduce) return@LaunchedEffect
        state.growX.velocity += 12f
        state.growY.velocity += 10f
        runFrames { dt ->
            val a = state.growX.step(0f, GlassSprings.hoverX, dt)
            val b = state.growY.step(0f, GlassSprings.hoverY, dt)
            a || b
        }
    }
    return state
}

/** Watches the finger without taking it: where it landed and how far it has pulled. */
fun Modifier.glassTouch(state: GlassTouchState, enabled: Boolean = true, pull: Boolean = true): Modifier =
    if (!enabled) {
        this
    } else {
        pointerInput(state, pull) {
            awaitEachGesture {
                val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
                state.size = Size(size.width.toFloat(), size.height.toFloat())
                state.at = down.position
                state.drag = Offset.Zero
                state.finger = true
                try {
                    do {
                        val event = awaitPointerEvent(PointerEventPass.Final)
                        val change = event.changes.firstOrNull { it.id == down.id } ?: break
                        if (pull && change.pressed) state.drag = pullFor(state.size, down.position, change.position)
                    } while (change.pressed)
                } finally {
                    state.finger = false
                    state.drag = Offset.Zero
                }
            }
        }
    }

/** Small glass follows from where it was pressed; larger glass only once the finger is past its edge. */
private fun Density.pullFor(size: Size, from: Offset, to: Offset): Offset {
    val longer = max(size.width, size.height) / 1.dp.toPx()
    val small = longer <= 72f
    val reach = (if (small) 4f + 0.15f * longer else min(3f + 0.04f * longer, 10f)).dp.toPx()
    val dx = if (small) to.x - from.x else to.x - to.x.coerceIn(0f, size.width)
    val dy = if (small) to.y - from.y else to.y - to.y.coerceIn(0f, size.height)
    return Offset(rubberBand(dx, reach), rubberBand(dy, reach))
}

/** The host swells under a press (width and height out of phase) and stretches along a pull. */
fun Modifier.glassSwell(state: GlassTouchState, amount: Float = 1f): Modifier = graphicsLayer {
    val w = size.width.coerceAtLeast(1f)
    val h = size.height.coerceAtLeast(1f)
    val most = 6.dp.toPx()
    val growX = min(w * 0.08f, most) / w * state.growX.value * amount
    val growY = min(h * 0.08f, most) / h * state.growY.value * amount
    val px = state.pullX.value
    val py = state.pullY.value
    val longer = max(w, h) / 1.dp.toPx()
    val cap = if (longer <= 72f) 0.2f else 0.12f
    val stretchX = min(0.5f * abs(px) / w, cap)
    val stretchY = min(0.5f * abs(py) / h, cap)
    scaleX = (1f + growX) * (1f + stretchX) / sqrt(1f + stretchY)
    scaleY = (1f + growY) * (1f + stretchY) / sqrt(1f + stretchX)
    translationX = px
    translationY = py
    clip = false
}

/** [lens] with the light of a press and the glow of a button written into it. */
fun Density.lit(lens: Lens, state: GlassTouchState, dark: Boolean, button: Boolean): Lens {
    val light = state.light.value.coerceIn(0f, 1.2f)
    val glow = if (button) state.glow.value.coerceIn(0f, 1f) else 0f
    if (light <= 0.001f && glow <= 0.001f) return lens
    val centre = lens.body.center
    val at = if (state.held || state.finger) state.at - centre else if (state.pulses > 0) Offset.Zero else state.at - centre
    val longer = max(lens.body.width, lens.body.height)
    val height = lens.body.height
    // Small controls keep the light close to the press.
    val wide = smoothstep(1.2f, 2.4f, lens.body.width / height.coerceAtLeast(1f))
    val reach = height * (lerp(0.7f, 1.65f, wide) + lerp(0.7f, 3f, wide) * state.spread.value)
    return lens.copy(
        lightAt = at,
        lightRadius = (0.9f * longer).coerceIn(36.dp.toPx(), 180.dp.toPx()),
        light = light * (if (dark) 0.16f else 0.3f),
        glowAt = at,
        glowRadius = reach,
        glow = glow * if (lens.optics.solid) 0.9f else 1.6f,
    )
}
