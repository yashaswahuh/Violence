package com.music.violence.ui.violencestyle

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.ContentDrawScope
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.layer.GraphicsLayer
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.graphics.rememberGraphicsLayer
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.unit.toIntSize
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.music.violence.ui.rememberIsForeground

/*
 * The live background (STYLE_SPEC.md section 2). One layer behind the whole app, drawn only while the
 * style is on and the background is not Off.
 *
 * Primitives only: radial gradients (one unit-radius brush, moved and scaled by the canvas transform, so
 * the draw path allocates nothing), one linear gradient for the vignette, flat rects. No blur, no
 * RenderEffect, no bitmap. The clock is read in the draw phase only, so a tick redraws this node and
 * nothing else (it owns a graphicsLayer).
 */

/**
 * The background, recorded into its own [GraphicsLayer] so two places can show the same picture: the root
 * (glass off) and the glass recording layer in MainActivity (glass on, so the glass blurs the glow).
 */
class ViolenceBackgroundHolder(val graphicsLayer: GraphicsLayer) {
    /** True while the layer holds a recorded picture. A state, so the glass recording redraws when it flips. */
    var ready by mutableStateOf(false)
        internal set

    /** Where the picture lies on screen, in the root's coordinates. */
    var origin by mutableStateOf(Offset.Zero)
        internal set

    private var recordings = 0L

    /** Moves on with every Pixelfall picture recorded. */
    private var picture by mutableLongStateOf(0L)

    internal fun recorded() {
        if (!ready) ready = true
        picture = ++recordings
    }

    /** Draws the recorded background, if any. Called from the glass recording's floor. */
    fun drawInto(scope: ContentDrawScope) {
        if (ready) with(scope) { drawLayer(graphicsLayer) }
    }

    /**
     * Draws the Pixelfall where it lies on screen, for something on the page to show a part of it.
     * Reading [picture] is what has that drawer draw again with each new one: left to the layer
     * alone, a drawer that keeps its own off-screen layer can go on showing an old picture.
     */
    fun drawWhereItLies(scope: DrawScope) {
        if (picture > 0L && ready) {
            with(scope) { translate(origin.x, origin.y) { drawLayer(graphicsLayer) } }
        }
    }
}

/** Provided by the style host while the style is on; null otherwise (so nothing is ever drawn when off). */
val LocalViolenceBackground = staticCompositionLocalOf<ViolenceBackgroundHolder?> { null }

/** True when Pixelfall is active or Violence Style shows a background: screens must let it show through. */
fun StyleState.showsBackground(): Boolean = pixelfall || (enabled && background != StyleBackground.OFF)

/**
 * The one helper for "opaque page background becomes see-through": the original `background(color)`
 * unless the style shows a background, in which case the modifier is returned unchanged. With the style
 * off the result is exactly `background(color)`, as before.
 */
fun Modifier.violenceBackground(style: StyleState, color: Color): Modifier =
    if (style.showsBackground()) this else this.background(color)

/** Put once at the top of the root box, behind the app. Composes nothing unless the style shows a background. */
@Composable
fun ViolenceBackground() {
    val holder = LocalViolenceBackground.current ?: return
    val style = LocalViolenceStyle.current
    if (!style.showsBackground()) return
    val tokens = LocalViolenceAccent.current
    val foreground = rememberIsForeground()
    val visualsSuspended by com.music.violence.ui.performance.BackgroundVisualsController.isSuspended.collectAsStateWithLifecycle()
    val playerOpen by ViolenceStyleSong.playerOpen.collectAsStateWithLifecycle()
    val light = LocalViolenceLight.current
    DisposableEffect(holder) { onDispose { holder.ready = false } }
    val pixelfall = LocalViolencePixelfall.current
    if (pixelfall != null) {
        val layout = if (light) PixelfallLayout.PAGE_LIGHT else PixelfallLayout.PAGE
        val pageRunning = pixelfall.running && foreground && !playerOpen && pixelfall.motion != StyleMotion.OFF && !visualsSuspended
        PixelfallSurface(
            palette = pixelfall.palette,
            layout = layout,
            motion = pixelfall.motion,
            intensity = pixelfall.intensity,
            running = pageRunning,
            playing = pixelfall.playing,
            modifier = Modifier.fillMaxSize().onGloballyPositioned { holder.origin = it.positionInRoot() },
            record = holder.graphicsLayer,
            onRecorded = holder::recorded,
        )
        return
    }
    val running = StyleCapabilityRules.backgroundClockMayRun(style, foreground, playerOpen) && !visualsSuspended
    val time = rememberBackgroundClock(running)
    val glow = tokens.glowColor
    // Quantised: the guard runs when the colour has moved visibly, not on every frame of a crossfade.
    val guardKey = glow and 0xF8F8F8
    val scales = remember(style.background, style.intensity, style.effectiveMotion, guardKey, light) {
        // The guard keeps the glow dark enough for white type. On the light page the type is dark and
        // the glow only has to stay soft, so a fixed softer scale is used instead.
        if (light) {
            FloatArray(maxOf(BackgroundGeometry.blobCount(style.background), 1)) { LIGHT_GLOW_SCALE }
        } else {
            GlowGuard.scales(style.background, glow, style.intensity, style.effectiveMotion)
        }
    }
    val brushes = remember { BackgroundBrushes() }
    // The light version's glow is the same hue, lifted toward white so it reads as a pastel wash.
    val glowColor = if (light) androidx.compose.ui.graphics.lerp(Color(glow), Color.White, LIGHT_GLOW_LIFT) else Color(glow)
    val unit = remember(glow, light) { brushes.unitGlow(glowColor) }
    val config = BackgroundConfig(
        style = style.background,
        motion = style.effectiveMotion,
        intensity = style.intensity,
        flat = style.reduceTransparency,
        glow = glowColor,
        base = Color(if (light) BackgroundGeometry.baseColorLight(glow) else BackgroundGeometry.baseColor(glow)),
        scales = scales,
        unit = unit,
    )
    val blobs = remember { FloatArray(BackgroundGeometry.MAX_BLOBS * BackgroundGeometry.STRIDE) }

    Box(
        Modifier
            .fillMaxSize()
            // Its own layer: a tick redraws this node only, not the page.
            .graphicsLayer { }
            .drawBehind {
                // The only state read: the clock. Everything else is fixed for this composition.
                val seconds = time.value / 1.0e9
                if (size.width < 1f || size.height < 1f) return@drawBehind
                holder.graphicsLayer.record(size.toIntSize()) {
                    drawViolenceGlow(config, seconds, blobs, brushes)
                }
                drawLayer(holder.graphicsLayer)
                if (!holder.ready) holder.ready = true
            },
    )
}

/** What one frame needs, built once per composition. */
internal class BackgroundConfig(
    val style: StyleBackground,
    val motion: StyleMotion,
    val intensity: StyleIntensity,
    val flat: Boolean,
    val glow: Color,
    val base: Color,
    val scales: FloatArray,
    val unit: Brush,
)

/** Brushes that are rebuilt only when their inputs change, never per frame. */
internal class BackgroundBrushes {
    private var vignetteHeight = -1f
    private var vignetteStart = -1f
    private var vignetteAlpha = -1f
    private var vignetteBase = Color.Unspecified
    private var vignette: Brush? = null

    private var flatHeight = -1f
    private var flatGlow = Color.Unspecified
    private var flat: Brush? = null

    /** A radial gradient of unit radius at the origin, with the shared falloff. Scaled by the canvas. */
    fun unitGlow(glow: Color): Brush {
        val stops = BackgroundGeometry.FALLOFF_STOPS
        val alphas = BackgroundGeometry.FALLOFF_ALPHAS
        return Brush.radialGradient(
            colorStops = Array(stops.size) { stops[it] to glow.copy(alpha = alphas[it]) },
            center = Offset.Zero,
            radius = 1f,
        )
    }

    fun vignette(height: Float, startFraction: Float, alpha: Float, base: Color): Brush {
        val cached = vignette
        if (cached != null && vignetteHeight == height && vignetteStart == startFraction &&
            vignetteAlpha == alpha && vignetteBase == base
        ) return cached
        val brush = Brush.verticalGradient(
            0f to base.copy(alpha = 0f),
            1f to base.copy(alpha = alpha),
            startY = startFraction * height,
            endY = height,
        )
        vignette = brush
        vignetteHeight = height; vignetteStart = startFraction; vignetteAlpha = alpha; vignetteBase = base
        return brush
    }

    /** Reduce transparency: a very dark, subtle gradient of the accent, top to 60 percent of the height. */
    fun flat(height: Float, glow: Color): Brush {
        val cached = flat
        if (cached != null && flatHeight == height && flatGlow == glow) return cached
        val brush = Brush.verticalGradient(
            0f to glow.copy(alpha = FLAT_ALPHA),
            1f to glow.copy(alpha = 0f),
            startY = 0f,
            endY = height * 0.6f,
        )
        flat = brush
        flatHeight = height; flatGlow = glow
        return brush
    }

    private companion object {
        const val FLAT_ALPHA = 0.16f
    }
}

/** One frame of the background. No allocation: brushes are cached, positions go into [blobs]. */
internal fun DrawScope.drawViolenceGlow(
    config: BackgroundConfig,
    seconds: Double,
    blobs: FloatArray,
    brushes: BackgroundBrushes,
) {
    drawRect(config.base)
    if (config.flat) {
        drawRect(brushes.flat(size.height, config.glow), size = Size(size.width, size.height * 0.6f))
        return
    }
    val count = BackgroundGeometry.fill(
        config.style, size.width, size.height, seconds, config.motion, config.intensity, config.scales, blobs,
    )
    for (i in 0 until count) {
        val o = i * BackgroundGeometry.STRIDE
        val radius = blobs[o + 2]
        translate(blobs[o], blobs[o + 1]) {
            scale(radius, radius, pivot = Offset.Zero) {
                drawRect(config.unit, topLeft = Offset(-1f, -1f), size = Size(2f, 2f), alpha = blobs[o + 3])
            }
        }
    }
    val vignette = BackgroundGeometry.vignette(config.style)
    if (vignette != null) {
        val top = vignette.startFraction * size.height
        drawRect(
            brushes.vignette(size.height, vignette.startFraction, vignette.alpha, config.base),
            topLeft = Offset(0f, top),
            size = Size(size.width, size.height - top),
        )
    }
}

/**
 * The background clock, in nanoseconds of elapsed animation time. Ticks at 20 fps while [running] — the glow drifts
 * over half a minute, so a faster clock only costs battery, and every tick also redraws the glass over it; steps
 * down to 10 fps and then stops if the real tick interval overruns the intended one (the device cannot hold it).
 * Pausing preserves the accumulated animation time, resuming without teleportation when unpaused.
 */
@Composable
private fun rememberBackgroundClock(running: Boolean): State<Long> {
    val time = remember { mutableLongStateOf(0L) }
    LaunchedEffect(running) {
        if (!running) return@LaunchedEffect
        var level = BACKGROUND_CLOCK_LEVEL
        var last = 0L
        var sum = 0L
        var count = 0
        while (level < StyleFrameThrottle.STATIC_LEVEL) {
            val interval = StyleFrameThrottle.intervalNanos(level)
            withFrameNanos { now ->
                val tick = computeClockTick(last, now, interval)
                if (tick != null) {
                    val (newLast, delta) = tick
                    if (last != 0L) {
                        val d = now - last
                        sum += d
                        count++
                        if (count >= StyleFrameThrottle.SAMPLE_COUNT) {
                            level = StyleFrameThrottle.nextLevel(level, sum / count)
                            sum = 0L
                            count = 0
                        }
                    }
                    last = newLast
                    time.longValue += delta
                }
            }
        }
    }
    return time
}

internal fun computeClockTick(
    last: Long,
    now: Long,
    interval: Long,
    toleranceNanos: Long = TICK_TOLERANCE_NANOS,
): Pair<Long, Long>? {
    if (last == 0L) {
        return Pair(now, 0L)
    }
    val d = now - last
    if (d >= interval - toleranceNanos) {
        return Pair(now, minOf(d, interval * 2L))
    }
    return null
}

private const val TICK_TOLERANCE_NANOS = 4_000_000L

/** Where the background clock starts on [StyleFrameThrottle]'s ladder: 20 ticks a second. */
private const val BACKGROUND_CLOCK_LEVEL = 1

/** How strong the light version's glows are against the dark version's guarded ones. */
private const val LIGHT_GLOW_SCALE = 0.62f

/** How far toward white the light version's glow colour is lifted. */
private const val LIGHT_GLOW_LIFT = 0.30f
