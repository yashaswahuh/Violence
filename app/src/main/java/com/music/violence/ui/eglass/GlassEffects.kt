/*
 * Enhanced Liquid Glass: what the whole page does.
 *
 * The gather (the page leans towards a toast as it arrives, then a ring runs out through it) and
 * the sweep (a page turns behind a wave of colour) are Compose ports of glass-gather.ts and
 * glass-sweep.ts of Liquid Glass UI (https://github.com/bilalgursen/liquid-glass),
 * Copyright (c) 2026 Bilal Abdullah Gürşen, MIT License. See NOTICE.
 */
package com.music.violence.ui.eglass

import android.graphics.BitmapShader
import android.graphics.RenderEffect
import android.graphics.RuntimeShader
import android.graphics.Shader
import android.os.Build
import androidx.annotation.RequiresApi
import androidx.compose.foundation.layout.Box
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.graphics.asComposeRenderEffect
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.graphics.rememberGraphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import kotlin.math.min
import kotlinx.coroutines.MainScope
import kotlinx.coroutines.launch
import kotlin.math.pow
import org.intellij.lang.annotations.Language

@Language("AGSL")
private const val PAGE_SHADER = """
uniform shader content;
uniform shader before;
uniform float2 uSize;
uniform float uPx;
uniform float2 uAt;
uniform float uPull;
uniform float uSpan;
uniform float uRing;
uniform float uWave;
uniform float uLean;
uniform float uBand;
uniform float uBandOn;
uniform float uHasBefore;

float gauss(float x) { return exp(-x * x); }

half4 main(float2 p) {
    float2 q = p;
    float split = 0.0;
    float2 dir = float2(0.0, 1.0);
    float lift = 0.0;

    // A toast arriving: the page is read a little further out, so it leans towards the spot.
    if (uPull > 0.0) {
        float2 d = p - uAt;
        float dist = length(d);
        q += d * uPull * 0.16 * exp(-dist / max(0.45 * uSpan, 1.0));
    }
    // And the ring it lets go of.
    if (uWave > 0.0) {
        float2 d = p - uAt;
        float dist = length(d);
        dir = d / max(dist, 0.001);
        float crest = gauss((dist - uRing) / (28.0 * uPx)) * uWave;
        float trough = gauss((dist - uRing + 44.0 * uPx) / (30.0 * uPx)) * uWave;
        q -= dir * (crest * 22.0 - trough * 8.0) * uPx;
        split = 2.0 * uPx * crest;
        lift = crest * 0.05;
    }
    // The sweep: the page leans towards the edge the band comes from while the work runs.
    q.y += uLean * 40.0 * uPx * (p.y / uSize.y);

    float band = 0.0;
    float swept = 1.0;
    float behind = 0.0;
    if (uBandOn > 0.0) {
        float along = p.y / uSize.y + (p.x / uSize.x - 0.5) * 0.18;
        float x = along - uBand;
        band = exp(-x * x * 28.0) * uBandOn;
        swept = 1.0 - smoothstep(-0.03, 0.03, x);
        behind = smoothstep(0.0, -0.5, x) * smoothstep(-0.9, -0.2, x) * uBandOn;
        q.y -= band * 34.0 * uPx;
        split += band * 6.0 * uPx;
        dir = float2(0.0, 1.0);
    }

    q = clamp(q, float2(0.5), uSize - 0.5);
    half4 c = content.eval(q);
    if (split > 0.25) {
        c.r = content.eval(clamp(q + dir * split, float2(0.5), uSize - 0.5)).r;
        c.b = content.eval(clamp(q - dir * split, float2(0.5), uSize - 0.5)).b;
    }
    if (uHasBefore > 0.5 && swept < 1.0) {
        half4 old = before.eval(q);
        c = mix(old, c, half(swept));
    }
    float3 rgb = float3(c.rgb) + lift;
    if (uBandOn > 0.0) {
        float x = (p.y / uSize.y + (p.x / uSize.x - 0.5) * 0.18) - uBand;
        float3 deep = float3(0.357, 0.239, 1.0);
        float3 vivid = float3(0.184, 0.420, 1.0);
        float3 light = float3(0.094, 0.784, 1.0);
        float3 pale = float3(0.85, 0.965, 1.0);
        float t = clamp(-x * 4.0, 0.0, 1.0);
        float3 wave = t < 0.12 ? mix(pale, light, t / 0.12) : (t < 0.45 ? mix(light, vivid, (t - 0.12) / 0.33) : mix(vivid, deep, (t - 0.45) / 0.55));
        float amount = clamp(band * 0.85 + behind * 0.28, 0.0, 0.9);
        rgb = 1.0 - (1.0 - rgb) * (1.0 - wave * amount);
    }
    return half4(half3(clamp(rgb, 0.0, 1.0)), c.a);
}
"""

/** A request for the page to turn behind the wave, while [work] runs. */
private class Sweep(val work: suspend () -> Unit)

object GlassSweeper {
    private var request by mutableStateOf<Any?>(null)
    internal var serial by mutableIntStateOf(0)
        private set
    private var pending: Any? = null

    /**
     * Turns the page: it leans while [work] runs, then a wave of colour crosses it, the new page
     * showing behind it. Where no stage can draw it, [work] simply runs.
     */
    fun sweep(work: suspend () -> Unit) {
        if (!GlassToaster.onScreen) {
            MainScope().launch { work() }
            return
        }
        pending = Sweep(work)
        serial++
    }

    internal fun take(): (suspend () -> Unit)? = (pending as? Sweep)?.work.also { pending = null }
}

@Stable
private class PageMotion {
    var pull by mutableFloatStateOf(0f)
    var ring by mutableFloatStateOf(0f)
    var wave by mutableFloatStateOf(0f)
    var lean by mutableFloatStateOf(0f)
    var band by mutableFloatStateOf(0f)
    var bandOn by mutableFloatStateOf(0f)
    var before by mutableStateOf<ImageBitmap?>(null)
    val active: Boolean get() = pull > 0.001f || wave > 0.001f || lean > 0.001f || bandOn > 0.001f
}

private const val GATHER_IN = 0.36f
private const val GATHER_RELEASE = 0.22f
private const val GATHER_RUN = 1.1f
private const val SWEEP_LEAN = 0.62f
private const val SWEEP_RUN = 2.7f

/**
 * Wraps a stage's content so it can gather towards an arriving toast and turn behind a sweep. The
 * content is composed the same way whether or not anything is moving, so nothing in it is lost.
 */
@Composable
internal fun GlassGather(stage: GlassStageState, content: @Composable () -> Unit) {
    val motion = remember { PageMotion() }
    val layer = rememberGraphicsLayer()
    var recording by remember { mutableStateOf(false) }
    val enhanced = enhancedGlass()
    val reduce = reducedGlassMotion()
    val shaders = enhanced && glassShaderSupported && !reduce

    val arrivals = GlassToaster.arrivals
    val seen = remember { intArrayOf(GlassToaster.arrivals) }
    LaunchedEffect(arrivals, shaders) {
        if (arrivals == seen[0]) return@LaunchedEffect
        seen[0] = arrivals
        if (!shaders || !GlassToaster.isTop(stage)) return@LaunchedEffect
        var start = -1L
        try {
            while (true) {
                val now = withFrameNanos { it }
                if (start < 0) start = now
                val t = (now - start) / 1e9f
                if (t < GATHER_IN) {
                    val p = t / GATHER_IN
                    motion.pull = p * p * (3 - 2 * p) * p
                } else {
                    val since = t - GATHER_IN
                    motion.pull = (1f - since / GATHER_RELEASE).coerceIn(0f, 1f).pow(2)
                    val k = (since / GATHER_RUN).coerceIn(0f, 1f)
                    motion.ring = 1f - (1f - k).pow(2.4f)
                    motion.wave = (1f - k).pow(1.2f) * (since / 0.14f).coerceIn(0f, 1f)
                    if (k >= 1f) break
                }
            }
        } finally {
            motion.pull = 0f
            motion.wave = 0f
        }
    }

    val serial = GlassSweeper.serial
    val swept = remember { intArrayOf(GlassSweeper.serial) }
    LaunchedEffect(serial) {
        if (serial == swept[0]) return@LaunchedEffect
        swept[0] = serial
        if (!GlassToaster.isTop(stage)) return@LaunchedEffect
        val work = GlassSweeper.take() ?: return@LaunchedEffect
        if (!glassShaderSupported || reduce) {
            work()
            return@LaunchedEffect
        }
        try {
            recording = true
            withFrameNanos { }
            withFrameNanos { }
            motion.before = runCatching { layer.toImageBitmap() }.getOrNull()
            recording = false
            var start = -1L
            while (true) {
                val now = withFrameNanos { it }
                if (start < 0) start = now
                val p = ((now - start) / 1e9f / SWEEP_LEAN).coerceIn(0f, 1f)
                motion.lean = 0.32f * p * p * (3 - 2 * p)
                if (p >= 1f) break
            }
            // The band starts above the page, which still shows as it was, then the change is made under it.
            motion.band = -0.4f
            motion.bandOn = 1f
            work()
            withFrameNanos { }
            start = -1L
            while (true) {
                val now = withFrameNanos { it }
                if (start < 0) start = now
                val t = (now - start) / 1e9f
                val snap = (t / 0.44f).coerceIn(0f, 1f)
                motion.lean = if (t < 0.44f) lerp(0.32f, 1f, snap) else (1f - (t - 0.44f) / 0.22f).coerceIn(0f, 1f)
                val k = (t / SWEEP_RUN).coerceIn(0f, 1f)
                motion.band = lerp(-0.4f, 1.9f, 1f - (1f - k).pow(2.4f))
                motion.bandOn = (1f - k).pow(1.2f).coerceAtLeast(if (k < 0.55f) 0.75f else 0f)
                if (k >= 1f) break
            }
        } finally {
            recording = false
            motion.lean = 0f
            motion.bandOn = 0f
            motion.before = null
        }
    }

    val density = LocalDensity.current
    val shader = remember { if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) PageShader() else null }
    Box(
        Modifier
            .graphicsLayer {
                renderEffect = if (motion.active && shader != null && size.minDimension > 1f && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    shader.effect(motion, size.width, size.height, density.density, with(density) { 56.dp.toPx() }).asComposeRenderEffect()
                } else {
                    null
                }
            }
            .drawWithContent {
                if (recording) {
                    layer.record { this@drawWithContent.drawContent() }
                    drawLayer(layer)
                } else {
                    drawContent()
                }
            },
        propagateMinConstraints = true,
    ) {
        content()
    }
}

@RequiresApi(Build.VERSION_CODES.TIRAMISU)
private class PageShader {
    private val shader = RuntimeShader(PAGE_SHADER)
    private var held: ImageBitmap? = null
    private var empty: Shader? = null

    fun effect(motion: PageMotion, width: Float, height: Float, px: Float, toastDrop: Float): RenderEffect {
        val old = motion.before
        if (old == null) {
            held = null
            val none = empty ?: android.graphics.LinearGradient(0f, 0f, 1f, 0f, 0, 0, Shader.TileMode.CLAMP).also { empty = it }
            shader.setInputShader("before", none)
        } else if (old !== held) {
            held = old
            val bitmap = old.asAndroidBitmap()
            val picture = BitmapShader(bitmap, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP)
            picture.setLocalMatrix(android.graphics.Matrix().apply { setScale(width / bitmap.width, height / bitmap.height) })
            shader.setInputShader("before", picture)
        }
        val span = min(420f * px, height)
        shader.setFloatUniform("uSize", width, height)
        shader.setFloatUniform("uPx", px)
        shader.setFloatUniform("uAt", width / 2f, toastDrop)
        shader.setFloatUniform("uPull", motion.pull)
        shader.setFloatUniform("uSpan", span)
        shader.setFloatUniform("uRing", motion.ring * span * 1.15f)
        shader.setFloatUniform("uWave", motion.wave)
        shader.setFloatUniform("uLean", motion.lean)
        shader.setFloatUniform("uBand", motion.band)
        shader.setFloatUniform("uBandOn", motion.bandOn)
        shader.setFloatUniform("uHasBefore", if (old != null) 1f else 0f)
        return RenderEffect.createRuntimeShaderEffect(shader, "content")
    }
}
