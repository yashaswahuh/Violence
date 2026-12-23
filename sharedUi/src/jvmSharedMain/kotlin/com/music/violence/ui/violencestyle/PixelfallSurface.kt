package com.music.violence.ui.violencestyle

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Box
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.layer.GraphicsLayer
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.toIntSize
import com.music.violence.ui.graphics.imageBitmapOf
import com.music.violence.ui.rememberIsForeground
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext

/**
 * Renders the Pixelfall background for [palette] and [layout].
 *
 * On Android 13+ (API 33+), uses a hardware AGSL shader at native screen resolution with zero
 * loop memory overhead and instant song-color crossfading. On older Android versions and JVM,
 * falls back to an off-thread software renderer ([PixelfallRenderer]) with smooth frame blending.
 */
@Composable
expect fun PixelfallSurface(
    palette: PixelfallPalette,
    layout: PixelfallLayout,
    motion: StyleMotion,
    intensity: StyleIntensity,
    running: Boolean,
    modifier: Modifier = Modifier,
    playing: Boolean = true,
    record: GraphicsLayer? = null,
    onRecorded: () -> Unit = {},
)

/** Pixelfall background for full-screen overlays that cover the app's own backdrop, such as the full player. */
@Composable
fun PixelfallBackdrop(
    pixelfall: ViolencePixelfall,
    modifier: Modifier = Modifier,
    heroArtwork: Boolean = false,
) {
    PixelfallSurface(
        palette = pixelfall.palette,
        layout = if (heroArtwork) PixelfallLayout.PLAYER_HERO else PixelfallLayout.PLAYER,
        motion = pixelfall.motion,
        intensity = pixelfall.intensity,
        running = pixelfall.running && rememberIsForeground(),
        playing = pixelfall.playing,
        modifier = modifier.graphicsLayer { clip = true },
    )
}

/**
 * Elapsed animation time in nanoseconds, advancing about thirty times a second while [running],
 * half that while the picture is slowed to rest, scaled smoothly by [speedMultiplier] so playback-reactive
 * calming never teleports.
 */
@Composable
internal fun rememberPixelfallClock(
    running: Boolean,
    speedMultiplier: () -> Float = { 1f },
): State<Long> {
    val time = remember { mutableLongStateOf(0L) }
    val currentSpeed = androidx.compose.runtime.rememberUpdatedState(speedMultiplier)
    LaunchedEffect(running) {
        if (!running) return@LaunchedEffect
        var last = 0L
        while (true) {
            withFrameNanos { now ->
                if (last == 0L) {
                    last = now
                    return@withFrameNanos
                }
                val mult = currentSpeed.value().coerceIn(0f, 2f)
                if (now - last >= if (mult < RESTING_BELOW) RESTING_TICK_NANOS else TICK_NANOS) {
                    val step = minOf(now - last, MAX_STEP_NANOS)
                    val rawDelta = (step * mult).toLong()
                    val delta = if (mult > 0.001f && rawDelta == 0L) 1L else rawDelta
                    if (delta > 0L) {
                        time.longValue += delta
                    }
                    last = now
                }
            }
        }
    }
    return time
}

private data class SoftwareCacheKey(
    val palette: PixelfallPalette,
    val layout: PixelfallLayout,
    val intensity: StyleIntensity,
    val width: Int,
    val height: Int,
    val animated: Boolean,
)

private class SoftwareLoop(val frames: List<ImageBitmap>)

private val softwareLoopCache = object : LinkedHashMap<SoftwareCacheKey, SoftwareLoop>(0, 0.75f, true) {
    override fun removeEldestEntry(eldest: Map.Entry<SoftwareCacheKey, SoftwareLoop>) = size > SOFTWARE_CACHE_ENTRIES
}

/** Shared software-rendered fallback for Android API < 33 and Desktop JVM. */
@Composable
internal fun PixelfallSoftwareSurface(
    palette: PixelfallPalette,
    layout: PixelfallLayout,
    motion: StyleMotion,
    intensity: StyleIntensity,
    running: Boolean,
    modifier: Modifier = Modifier,
    playing: Boolean = true,
    record: GraphicsLayer? = null,
    onRecorded: () -> Unit = {},
) {
    var surface by remember { mutableStateOf(IntSize.Zero) }
    val (gridW, gridH) = PixelfallRenderer.gridSize(surface.width, surface.height)
    val animate = motion != StyleMotion.OFF

    var shown by remember { mutableStateOf<SoftwareLoop?>(null) }
    var incoming by remember { mutableStateOf<SoftwareLoop?>(null) }
    val fade = remember { Animatable(0f) }

    suspend fun present(next: SoftwareLoop) {
        incoming?.let { shown = it }
        incoming = null
        if (next === shown) return
        fade.snapTo(0f)
        incoming = next
        fade.animateTo(1f, tween(FALLBACK_FADE_MS, easing = FastOutSlowInEasing))
        shown = next
        incoming = null
    }

    LaunchedEffect(palette, layout, intensity, gridW, gridH, animate) {
        if (gridW == 0 || gridH == 0) return@LaunchedEffect
        val key = SoftwareCacheKey(palette, layout, intensity, gridW, gridH, animate)
        val cached = softwareLoopCache[key]
        if (cached != null) {
            present(cached)
            return@LaunchedEffect
        }
        if (!animate || shown == null) {
            val still = withContext(Dispatchers.Default) {
                val px = PixelfallRenderer.render(
                    palette, layout, gridW, gridH, PixelfallRenderer.STILL_SECONDS, StyleMotion.OFF, intensity,
                )
                SoftwareLoop(listOf(imageBitmapOf(px, gridW, gridH)))
            }
            if (!animate) softwareLoopCache[key] = still
            present(still)
        }
        if (!animate) return@LaunchedEffect
        delay(FALLBACK_SETTLE_MS)
        val loop = withContext(Dispatchers.Default) {
            val count = FALLBACK_FRAME_COUNT
            SoftwareLoop(
                List(count) { i ->
                    ensureActive()
                    val t = i.toDouble() / count * FALLBACK_LOOP_SECONDS
                    // Ping-pong phase ensures a seamless join at loop wraparound.
                    val phase = kotlin.math.sin(t / FALLBACK_LOOP_SECONDS * Math.PI) * FALLBACK_SPAN_SECONDS
                    val px = PixelfallRenderer.render(palette, layout, gridW, gridH, phase, motion, intensity)
                    imageBitmapOf(px, gridW, gridH)
                },
            )
        }
        softwareLoopCache[key] = loop
        present(loop)
    }

    val targetSpeed = if (playing) 1f else PixelfallColors.PAUSED_SPEED_FACTOR
    val speed by androidx.compose.animation.core.animateFloatAsState(
        targetValue = targetSpeed,
        animationSpec = tween(durationMillis = 650, easing = FastOutSlowInEasing),
        label = "pixelfallSoftwareSpeed",
    )
    val time = rememberPixelfallClock(running && animate) {
        val pulse = PixelfallAudioPulse.sample(playing)
        speed * (1f + pulse.energy * 0.35f + pulse.beat * 0.55f)
    }
    val base = remember(palette, layout) { Color(PixelfallColors.tone(palette, layout).floor) }

    Box(
        modifier
            .onSizeChanged { surface = it }
            .graphicsLayer { }
            .drawBehind {
                if (size.width < 1f || size.height < 1f) return@drawBehind
                val picture: DrawScope.() -> Unit = {
                    drawRect(base)
                    val seconds = time.value / 1.0e9
                    shown?.let { drawSoftwareLoop(it, seconds, 1f) }
                    incoming?.let { drawSoftwareLoop(it, seconds, fade.value) }
                }
                if (record != null) {
                    record.record(size.toIntSize()) { picture() }
                    drawLayer(record)
                    onRecorded()
                } else {
                    picture()
                }
            },
    )
}

private fun DrawScope.drawSoftwareLoop(loop: SoftwareLoop, seconds: Double, alpha: Float) {
    if (alpha <= 0.001f) return
    val count = loop.frames.size
    val pos = if (count == 1) 0.0 else (seconds / FALLBACK_LOOP_SECONDS % 1.0) * count
    val index = pos.toInt().coerceIn(0, count - 1)
    val between = (pos - index).toFloat().coerceIn(0f, 1f)
    val dst = IntSize(size.width.toInt(), size.height.toInt())
    drawImage(loop.frames[index], dstOffset = IntOffset.Zero, dstSize = dst, alpha = alpha, filterQuality = FilterQuality.Low)
    if (count > 1 && between > 0.001f) {
        drawImage(
            loop.frames[(index + 1) % count],
            dstOffset = IntOffset.Zero,
            dstSize = dst,
            alpha = alpha * between,
            filterQuality = FilterQuality.Low,
        )
    }
}

private const val TICK_NANOS = 29_000_000L
private const val RESTING_TICK_NANOS = 62_000_000L

/** Below this speed the drift is slow enough that half the ticks look the same. */
private const val RESTING_BELOW = 0.5f
private const val MAX_STEP_NANOS = 100_000_000L
private const val SOFTWARE_CACHE_ENTRIES = 2
private const val FALLBACK_FRAME_COUNT = 24
private const val FALLBACK_LOOP_SECONDS = 12.0
private const val FALLBACK_SPAN_SECONDS = 8.0
private const val FALLBACK_FADE_MS = 650
private const val FALLBACK_SETTLE_MS = 220L
