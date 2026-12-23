package com.music.violence.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import kotlin.math.max
import kotlin.math.roundToInt
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.runtime.withFrameNanos
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.pow
import kotlin.math.sin
import kotlin.random.Random

/**
 * The looping footage of the sea, where a platform has it (the phone does: a GIF in its assets).
 * Each place that shows it opens its own [OceanPlayer], because a frame is drawn into a bitmap the
 * player owns and two cards on screen at once must not overwrite each other's.
 */
interface OceanClip {
    fun open(): OceanPlayer
}

interface OceanPlayer {
    /** The frame at [millis] into the loop (wrapped), as a bitmap that stays valid until the next call. */
    fun frame(millis: Long): ImageBitmap
}

/** Null where there is no footage: [SparklingOcean] then paints the sea itself. */
val LocalOceanClip = staticCompositionLocalOf<OceanClip?> { null }

/** Optional video renderer (Android ExoPlayer) used in place of the GIF/painted sea when provided. */
val LocalOceanVideo = staticCompositionLocalOf<(@Composable (Modifier, Boolean, Float) -> Unit)?> { null }

/**
 * Sunlit sea: a deep blue-green water with slow ripples sliding over it and a field of glints that
 * flare and fade, thickest on the sunward (left) side, like the photograph the welcome pages are
 * drawn after. Painted rather than played from a video, so it costs no download, scales to any
 * card or screen and loops without a seam.
 *
 * Everything is drawn in one pass from a single clock that is only read while drawing, so a
 * running ocean recomposes nothing. [motion] off holds it on the frame it is on.
 *
 * Sits under white type: [shade] is how much of the page's deep teal is laid back over it so words
 * stay readable over the brightest glare.
 */
@Composable
fun SparklingOcean(
    modifier: Modifier = Modifier,
    motion: Boolean = true,
    /** 0..1: how much darker the water is held, for type over it. */
    shade: Float = 0.28f,
    /** Scales how many glints there are; 1 is the full-screen amount. */
    glitter: Float = 1f,
) {
    val video = LocalOceanVideo.current
    if (video != null) {
        video(modifier, motion, shade)
        return
    }
    val clock = remember { mutableFloatStateOf(0f) }
    LaunchedEffect(motion) {
        if (!motion) return@LaunchedEffect
        var last = 0L
        while (true) {
            withFrameNanos { now ->
                if (last != 0L) clock.floatValue = (clock.floatValue + (now - last) / 1_000_000_000f) % CLOCK_WRAP
                last = now
            }
        }
    }
    val dp = LocalDensity.current.density
    val player = LocalOceanClip.current?.let { clip -> remember(clip) { clip.open() } }

    Canvas(modifier.fillMaxSize()) {
        val w = size.width
        val h = size.height
        if (w <= 0f || h <= 0f) return@Canvas
        val t = clock.floatValue

        if (player != null) {
            // The footage, filling the box (cropped to its shape, never stretched).
            val frame = player.frame((t * 1000f).toLong())
            val scale = max(w / frame.width, h / frame.height)
            val dw = (frame.width * scale).roundToInt()
            val dh = (frame.height * scale).roundToInt()
            drawImage(
                frame,
                srcOffset = IntOffset.Zero,
                srcSize = IntSize(frame.width, frame.height),
                dstOffset = IntOffset(((w - dw) / 2f).roundToInt(), ((h - dh) / 2f).roundToInt()),
                dstSize = IntSize(dw, dh),
                filterQuality = FilterQuality.High,
            )
            if (shade > 0f) {
                drawRect(
                    Brush.verticalGradient(
                        0f to Night.copy(alpha = shade * 0.55f),
                        0.5f to Night.copy(alpha = shade * 0.8f),
                        1f to Night.copy(alpha = shade * 1.6f),
                    ),
                )
            }
            return@Canvas
        }

        // The water: lighter where the sun is, deepening to the right and down.
        drawRect(Brush.linearGradient(listOf(WaterHigh, WaterMid, WaterDeep), Offset(0f, 0f), Offset(w * 0.9f, h)))

        // Ripples: long, thin dark and light strokes drifting right at their own paces.
        for (r in Ripples) {
            val travel = (r.x + t * r.speed) % 1.3f - 0.15f
            val x = travel * w
            val y = (r.y + sin(t * r.sway + r.phase) * 0.006f) * h
            val len = r.length * w
            drawLine(
                color = if (r.light) RippleLight.copy(alpha = r.alpha) else RippleDark.copy(alpha = r.alpha),
                start = Offset(x, y),
                end = Offset(x + len, y + len * r.tilt),
                strokeWidth = r.thick * dp,
                cap = StrokeCap.Round,
            )
        }

        // The sun's glare, breathing a little, down the left edge.
        val breathe = 0.5f + 0.5f * sin(t * 0.35f)
        drawRect(
            Brush.horizontalGradient(
                0f to Glare.copy(alpha = 0.34f + 0.12f * breathe),
                0.55f to Glare.copy(alpha = 0.06f),
                1f to Color.Transparent,
                endX = w * 0.75f,
            ),
        )

        // The glints.
        val count = ((w * h) / (dp * dp) / 5200f * glitter).toInt().coerceIn(14, Glints.size)
        for (i in 0 until count) {
            val g = Glints[i]
            val flare = ((sin(t * g.speed + g.phase) + 1f) * 0.5f).pow(5f)
            val x = (g.x + sin(t * 0.18f + g.phase) * 0.012f) * w
            val y = (g.y + sin(t * 0.13f + g.phase * 1.7f) * 0.006f) * h
            val centre = Offset(x, y)
            val core = (1.1f + 1.7f * g.size) * dp
            // Never quite dark: the water always glitters a little.
            val glow = 0.14f + 0.86f * flare
            drawCircle(Color.White.copy(alpha = 0.16f * glow), radius = core * 3.4f, center = centre)
            drawCircle(Color.White.copy(alpha = (0.55f + 0.45f * flare).coerceAtMost(1f) * (0.35f + 0.65f * glow)), radius = core * (0.55f + 0.45f * flare), center = centre)
            if (flare > 0.3f) {
                val arm = core * (3f + 7f * flare) * g.size.coerceAtLeast(0.7f)
                val a = Color.White.copy(alpha = 0.85f * flare)
                drawLine(a, Offset(x - arm, y), Offset(x + arm, y), strokeWidth = 0.9f * dp, cap = StrokeCap.Round)
                drawLine(a, Offset(x, y - arm), Offset(x, y + arm), strokeWidth = 0.9f * dp, cap = StrokeCap.Round)
            }
        }

        // Held darker for the type over it, most at the foot where the buttons are.
        if (shade > 0f) {
            drawRect(
                Brush.verticalGradient(
                    0f to Night.copy(alpha = shade * 0.55f),
                    0.5f to Night.copy(alpha = shade * 0.8f),
                    1f to Night.copy(alpha = shade * 1.6f),
                ),
            )
        }
    }
}

private const val CLOCK_WRAP = 3600f

private val WaterHigh = Color(0xFF86AABB)
private val WaterMid = Color(0xFF4A7A92)
private val WaterDeep = Color(0xFF26505F)
private val RippleDark = Color(0xFF173B4A)
private val RippleLight = Color(0xFFBFD8E2)
private val Glare = Color(0xFFF7F0EA)
private val Night = Color(0xFF0B2530)

private class Ripple(
    val x: Float, val y: Float, val length: Float, val thick: Float, val speed: Float,
    val alpha: Float, val tilt: Float, val sway: Float, val phase: Float, val light: Boolean,
)

private class Glint(val x: Float, val y: Float, val phase: Float, val speed: Float, val size: Float)

private val Ripples: List<Ripple> = Random(7).let { rnd ->
    List(34) { i ->
        Ripple(
            x = rnd.nextFloat() * 1.3f,
            y = rnd.nextFloat(),
            length = 0.10f + rnd.nextFloat() * 0.22f,
            thick = 1.2f + rnd.nextFloat() * 2.4f,
            speed = 0.004f + rnd.nextFloat() * 0.012f,
            alpha = 0.10f + rnd.nextFloat() * 0.16f,
            tilt = (rnd.nextFloat() - 0.5f) * 0.03f,
            sway = 0.2f + rnd.nextFloat() * 0.5f,
            phase = rnd.nextFloat() * (2 * PI).toFloat(),
            light = i % 3 == 0,
        )
    }
}

/** Biased toward the left edge, where the sun is: x is squared, so most land near 0. */
private val Glints: List<Glint> = Random(23).let { rnd ->
    List(96) {
        val u = rnd.nextFloat()
        Glint(
            x = u.pow(1.9f),
            y = rnd.nextFloat(),
            phase = rnd.nextFloat() * (2 * PI).toFloat(),
            speed = 0.5f + rnd.nextFloat() * 1.4f,
            size = 0.5f + abs(rnd.nextFloat()) * 1.0f,
        )
    }
}
