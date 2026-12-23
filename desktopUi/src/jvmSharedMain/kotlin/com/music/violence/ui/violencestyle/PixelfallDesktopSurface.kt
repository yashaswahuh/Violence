package com.music.violence.ui.violencestyle

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Box
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import com.music.violence.ui.graphics.imageBitmapOf
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext

/** Renders Pixelfall on Desktop (Windows, macOS, Linux) via native Skia shader with software fallback. */
@Composable
expect fun PixelfallSurface(
    palette: PixelfallPalette,
    layout: PixelfallLayout,
    motion: StyleMotion,
    intensity: StyleIntensity,
    running: Boolean,
    modifier: Modifier = Modifier,
    playing: Boolean = true,
)

/** Pixelfall background for full-screen desktop overlays like NowPlayingScreen. */
@Composable
fun PixelfallBackdrop(pixelfall: ViolencePixelfall, modifier: Modifier = Modifier) {
    PixelfallSurface(
        palette = pixelfall.palette,
        layout = PixelfallLayout.PLAYER,
        motion = pixelfall.motion,
        intensity = pixelfall.intensity,
        running = pixelfall.running,
        playing = pixelfall.playing,
        modifier = modifier.graphicsLayer { clip = true },
    )
}

@Composable
internal fun PixelfallDesktopSoftwareSurface(
    palette: PixelfallPalette,
    layout: PixelfallLayout,
    motion: StyleMotion,
    intensity: StyleIntensity,
    running: Boolean,
    modifier: Modifier = Modifier,
    playing: Boolean = true,
) {
    var surface by remember { mutableStateOf(IntSize.Zero) }
    val (gridW, gridH) = PixelfallRenderer.gridSize(surface.width, surface.height)
    val animate = motion != StyleMotion.OFF

    var shown by remember { mutableStateOf<DesktopPixelfallLoop?>(null) }
    var incoming by remember { mutableStateOf<DesktopPixelfallLoop?>(null) }
    val fade = remember { Animatable(0f) }

    suspend fun present(next: DesktopPixelfallLoop) {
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
        val key = DesktopPixelfallCacheKey(palette, layout, intensity, gridW, gridH, animate)
        val cached = desktopLoopCache[key]
        if (cached != null) {
            present(cached)
            return@LaunchedEffect
        }
        if (!animate || shown == null) {
            val still = withContext(Dispatchers.Default) {
                val px = PixelfallRenderer.render(
                    palette, layout, gridW, gridH, PixelfallRenderer.STILL_SECONDS, StyleMotion.OFF, intensity,
                )
                DesktopPixelfallLoop(listOf(imageBitmapOf(px, gridW, gridH)))
            }
            if (!animate) desktopLoopCache[key] = still
            present(still)
        }
        if (!animate) return@LaunchedEffect
        delay(FALLBACK_SETTLE_MS)
        val loop = withContext(Dispatchers.Default) {
            val count = FALLBACK_FRAME_COUNT
            DesktopPixelfallLoop(
                List(count) { i ->
                    ensureActive()
                    val t = i.toDouble() / count * FALLBACK_LOOP_SECONDS
                    val phase = kotlin.math.sin(t / FALLBACK_LOOP_SECONDS * Math.PI) * FALLBACK_SPAN_SECONDS
                    val px = PixelfallRenderer.render(palette, layout, gridW, gridH, phase, motion, intensity)
                    imageBitmapOf(px, gridW, gridH)
                },
            )
        }
        desktopLoopCache[key] = loop
        present(loop)
    }

    val targetSpeed = if (playing) 1f else PixelfallColors.PAUSED_SPEED_FACTOR
    val speed by animateFloatAsState(
        targetValue = targetSpeed,
        animationSpec = tween(durationMillis = 650, easing = FastOutSlowInEasing),
        label = "desktopPixelfallSpeed",
    )
    val time = rememberDesktopPixelfallClock(running && animate) {
        val pulse = PixelfallAudioPulse.sample(playing)
        speed * (1f + pulse.energy * 0.35f + pulse.beat * 0.55f)
    }
    val base = remember(palette, layout) { Color(PixelfallColors.tone(palette, layout).floor) }
    val frameSink = LocalPixelfallFrameSink.current
    val lastNotified = remember { LongArray(1) { Long.MIN_VALUE } }

    Box(
        modifier
            .onSizeChanged { surface = it }
            .graphicsLayer { }
            .drawBehind {
                if (size.width < 1f || size.height < 1f) return@drawBehind
                drawRect(base)
                val timeNanos = time.value
                val seconds = timeNanos / 1.0e9
                shown?.let { drawLoop(it, seconds, 1f) }
                incoming?.let { drawLoop(it, seconds, fade.value) }
                if (frameSink != null && layout == PixelfallLayout.PAGE) {
                    val sig = timeNanos xor
                        (fade.value.toBits().toLong() shl 20) xor
                        ((shown?.hashCode() ?: 0).toLong() shl 40)
                    if (lastNotified[0] != sig) {
                        lastNotified[0] = sig
                        frameSink()
                    }
                }
            },
    )
}

@Composable
internal fun rememberDesktopPixelfallClock(
    running: Boolean,
    speedMultiplier: () -> Float,
): State<Long> {
    val time = remember { mutableLongStateOf(0L) }
    val currentSpeed = rememberUpdatedState(speedMultiplier)
    LaunchedEffect(running) {
        if (!running) return@LaunchedEffect
        var last = 0L
        while (true) {
            withFrameNanos { now ->
                if (last == 0L) {
                    last = now
                } else if (now - last >= TICK_NANOS) {
                    val step = minOf(now - last, MAX_STEP_NANOS)
                    val mult = currentSpeed.value().coerceIn(0f, 2f)
                    time.longValue += (step * mult).toLong()
                    last = now
                }
            }
        }
    }
    return time
}

private data class DesktopPixelfallCacheKey(
    val palette: PixelfallPalette,
    val layout: PixelfallLayout,
    val intensity: StyleIntensity,
    val width: Int,
    val height: Int,
    val animated: Boolean,
)

private class DesktopPixelfallLoop(val frames: List<ImageBitmap>)

private val desktopLoopCache = object : LinkedHashMap<DesktopPixelfallCacheKey, DesktopPixelfallLoop>(0, 0.75f, true) {
    override fun removeEldestEntry(eldest: Map.Entry<DesktopPixelfallCacheKey, DesktopPixelfallLoop>) =
        size > SOFTWARE_CACHE_ENTRIES
}

private fun DrawScope.drawLoop(loop: DesktopPixelfallLoop, seconds: Double, alpha: Float) {
    val frames = loop.frames
    if (frames.isEmpty() || alpha <= 0.001f) return
    val sizeInt = IntSize(size.width.toInt().coerceAtLeast(1), size.height.toInt().coerceAtLeast(1))
    if (frames.size == 1) {
        drawImage(
            image = frames[0],
            dstOffset = IntOffset.Zero,
            dstSize = sizeInt,
            alpha = alpha,
            filterQuality = FilterQuality.None,
        )
        return
    }
    val pos = ((seconds % FALLBACK_LOOP_SECONDS) / FALLBACK_LOOP_SECONDS) * frames.size
    val a = pos.toInt() % frames.size
    val b = (a + 1) % frames.size
    val frac = (pos - a).toFloat().coerceIn(0f, 1f)
    drawImage(
        image = frames[a],
        dstOffset = IntOffset.Zero,
        dstSize = sizeInt,
        alpha = alpha,
        filterQuality = FilterQuality.None,
    )
    if (frac > 0.002f) {
        drawImage(
            image = frames[b],
            dstOffset = IntOffset.Zero,
            dstSize = sizeInt,
            alpha = alpha * frac,
            filterQuality = FilterQuality.None,
        )
    }
}

private const val TICK_NANOS = 33_000_000L
private const val MAX_STEP_NANOS = 100_000_000L
private const val SOFTWARE_CACHE_ENTRIES = 4
private const val FALLBACK_SETTLE_MS = 220L
private const val FALLBACK_FADE_MS = 850
private const val FALLBACK_FRAME_COUNT = 28
private const val FALLBACK_LOOP_SECONDS = 4.2
private const val FALLBACK_SPAN_SECONDS = 3.2
