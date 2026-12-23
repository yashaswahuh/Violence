/*
 * Enhanced Liquid Glass: motion.
 *
 * The damped spring, the rubber band and the motion constants are those of Liquid Glass UI
 * (https://github.com/bilalgursen/liquid-glass), Copyright (c) 2026 Bilal Abdullah Gürşen,
 * MIT License. See NOTICE.
 */
package com.music.violence.ui.eglass

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.music.violence.data.settings.AppSettings
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.max
import kotlin.math.sign
import kotlin.math.sin
import kotlin.math.sqrt

/** `omega` = speed (rad/s), `zeta` = damping ratio (below 1 it bounces). */
data class SpringSpec(val omega: Float, val zeta: Float)

object GlassSprings {
    val press = SpringSpec(16f, 0.6f)
    val hoverX = SpringSpec(17f, 0.42f)
    val hoverY = SpringSpec(12f, 0.34f)
    val dropletOut = SpringSpec(5f, 0.72f)
    val dropletIn = SpringSpec(13f, 0.7f)
    val slide = SpringSpec(14f, 0.75f)
    val drag = SpringSpec(40f, 0.999f)

    /** A press's white light: up in about 0.24 s, back in 0.42 s. */
    val lightRise = SpringSpec((2 * PI / 0.24).toFloat(), 0.8f)
    val lightFade = SpringSpec((2 * PI / 0.42).toFloat(), 1f)

    /** The pull of held glass: it follows without bounce, and swings back like gel. */
    val follow = SpringSpec((2 * PI / 0.2).toFloat(), 1f)
    val release = SpringSpec((2 * PI / 0.5).toFloat(), 0.58f)

    /** A pane rising: Dialog's and a toast's. */
    val rise = SpringSpec(16f, 0.6f)
}

/** A value on a damped spring, read as state while it moves. */
@Stable
class GlassSpring(initial: Float) {
    var value by mutableFloatStateOf(initial)
        private set
    var velocity = 0f

    fun snap(to: Float) {
        value = to
        velocity = 0f
    }

    /** One step of [dt] seconds towards [target]. False once it has come to rest. */
    fun step(target: Float, spec: SpringSpec, dt: Float): Boolean {
        val d = value - target
        val x: Float
        if (spec.zeta > 0.9995f) {
            val b = velocity + spec.omega * d
            val e = exp(-spec.omega * dt)
            x = target + (d + b * dt) * e
            velocity = (velocity - spec.omega * b * dt) * e
        } else {
            val wd = spec.omega * sqrt(1 - spec.zeta * spec.zeta)
            val b = (velocity + spec.zeta * spec.omega * d) / wd
            val e = exp(-spec.zeta * spec.omega * dt)
            val c = cos(wd * dt)
            val s = sin(wd * dt)
            val offset = (d * c + b * s) * e
            x = target + offset
            velocity = e * wd * (b * c - d * s) - spec.zeta * spec.omega * offset
        }
        val scale = max(1f, abs(target))
        val settled = abs(x - target) < 5e-4f * scale && abs(velocity) < 0.005f * scale
        value = if (settled) target else x
        if (settled) velocity = 0f
        return !settled
    }

    suspend fun animateTo(target: Float, spec: SpringSpec) {
        if (value == target && velocity == 0f) return
        runFrames { dt -> step(target, spec, dt) }
    }
}

/** Calls [frame] with the seconds since the last one until it returns false. */
suspend fun runFrames(frame: (dt: Float) -> Boolean) {
    var last = -1L
    while (true) {
        val now = withFrameNanos { it }
        // A first frame counts as one at 60 Hz, so an effect restarted on every frame still moves.
        val dt = if (last < 0) 1f / 60f else ((now - last) / 1e9f).coerceIn(0f, 1f / 30f)
        last = now
        if (!frame(dt)) return
    }
}

/** Motion is frozen at its target when the user has asked for less of it. */
@Composable
fun reducedGlassMotion(): Boolean {
    val reduce by AppSettings.reduceAnimation.collectAsStateWithLifecycle()
    return reduce
}

@Composable
fun rememberGlassSpring(target: Float, spec: SpringSpec): GlassSpring {
    val spring = remember { GlassSpring(target) }
    val reduce = reducedGlassMotion()
    LaunchedEffect(target, spec, reduce) {
        if (reduce) spring.snap(target) else spring.animateTo(target, spec)
    }
    return spring
}

/** A short pull follows almost one to one, a long one nears [limit] and never reaches it. */
fun rubberBand(offset: Float, limit: Float, resistance: Float = 0.55f): Float =
    if (limit <= 0f) 0f else sign(offset) * limit * (1 - 1 / ((abs(offset) * resistance) / limit + 1))

fun lerp(a: Float, b: Float, t: Float): Float = a + (b - a) * t

fun smoothstep(a: Float, b: Float, v: Float): Float {
    val t = ((v - a) / (b - a)).coerceIn(0f, 1f)
    return t * t * (3 - 2 * t)
}
