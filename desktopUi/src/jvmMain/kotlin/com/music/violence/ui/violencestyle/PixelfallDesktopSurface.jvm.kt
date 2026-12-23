package com.music.violence.ui.violencestyle

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Box
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import org.jetbrains.skia.Paint as SkiaPaint
import org.jetbrains.skia.Rect as SkiaRect
import org.jetbrains.skia.RuntimeEffect
import org.jetbrains.skia.RuntimeShaderBuilder

@Composable
actual fun PixelfallSurface(
    palette: PixelfallPalette,
    layout: PixelfallLayout,
    motion: StyleMotion,
    intensity: StyleIntensity,
    running: Boolean,
    modifier: Modifier,
    playing: Boolean,
) {
    val effect = remember { runCatching { RuntimeEffect.makeForShader(PIXELFALL_SKSL) }.getOrNull() }
    if (effect != null) {
        PixelfallSkiaSurface(
            effect = effect,
            palette = palette,
            layout = layout,
            motion = motion,
            intensity = intensity,
            running = running,
            playing = playing,
            modifier = modifier,
        )
    } else {
        PixelfallDesktopSoftwareSurface(
            palette = palette,
            layout = layout,
            motion = motion,
            intensity = intensity,
            running = running,
            playing = playing,
            modifier = modifier,
        )
    }
}

@Composable
private fun PixelfallSkiaSurface(
    effect: RuntimeEffect,
    palette: PixelfallPalette,
    layout: PixelfallLayout,
    motion: StyleMotion,
    intensity: StyleIntensity,
    running: Boolean,
    playing: Boolean,
    modifier: Modifier,
) {
    val builder = remember(effect) { RuntimeShaderBuilder(effect) }
    val skiaPaint = remember(builder) { SkiaPaint() }
    DisposableEffect(skiaPaint) {
        onDispose { skiaPaint.close() }
    }

    val targetActivity = when {
        motion == StyleMotion.OFF -> 0f
        !playing -> PixelfallColors.PAUSED_ACTIVITY
        else -> 1f
    }
    val vizActivity by animateFloatAsState(
        targetValue = targetActivity,
        animationSpec = tween(durationMillis = 650),
        label = "desktopPfVizActivity",
    )
    val targetSpeed = when {
        motion == StyleMotion.OFF -> 0f
        !playing -> PixelfallColors.PAUSED_SPEED_FACTOR
        else -> 1f
    }
    val clockSpeed by animateFloatAsState(
        targetValue = targetSpeed,
        animationSpec = tween(durationMillis = 650),
        label = "desktopPfClockSpeed",
    )
    val time = rememberDesktopPixelfallClock(running && motion != StyleMotion.OFF) {
        val pulse = PixelfallAudioPulse.sample(playing)
        clockSpeed * (1f + pulse.energy * 0.35f + pulse.beat * 0.55f)
    }
    val toned = remember(palette, layout) { PixelfallColors.tone(palette, layout) }
    val stops = remember(layout) { PixelfallColors.stops(layout) }
    val cellPx = with(LocalDensity.current) { 1.4.dp.toPx().coerceAtLeast(1f) }
    val isPlayer = layout == PixelfallLayout.PLAYER
    val isHero = layout == PixelfallLayout.PLAYER_HERO
    val frameSink = LocalPixelfallFrameSink.current
    val lastNotified = remember { LongArray(1) { Long.MIN_VALUE } }

    Box(
        modifier
            .graphicsLayer { }
            .drawBehind {
                if (size.width < 1f || size.height < 1f) return@drawBehind
                val timeNanos = time.value
                val seconds = timeNanos / 1.0e9
                val t = if (motion == StyleMotion.OFF) 0.0 else seconds * PixelfallColors.motionSpeed(motion)
                builder.uniform("uSize", size.width, size.height)
                builder.uniform("uCellPx", cellPx)
                builder.uniform("uTime", t.toFloat())
                val pulse = PixelfallAudioPulse.sample(playing)
                val reactiveActivity = if (motion == StyleMotion.OFF) {
                    0f
                } else {
                    (vizActivity * (0.82f + pulse.energy * 0.25f + pulse.beat * 0.35f)).coerceIn(0f, 1.35f)
                }
                val reactiveAmp = PixelfallColors.intensityScale(intensity) *
                    (0.94f + pulse.energy * 0.12f + pulse.beat * 0.22f)
                builder.uniform("uActivity", reactiveActivity)
                builder.uniform("uAmp", reactiveAmp)
                builder.uniform("uWinStart", when { isHero -> 0.34f; isPlayer -> 0.03f; else -> 0.05f })
                builder.uniform("uWinPeak", when { isHero -> 0.48f; isPlayer -> 0.15f; else -> 0.22f })
                builder.uniform("uWinFadeStart", when { isHero -> 0.68f; isPlayer -> 0.36f; else -> 0.56f })
                builder.uniform("uWinFadeEnd", when { isHero -> 0.92f; isPlayer -> 0.52f; else -> 0.84f })
                builder.uniform("uGrainDark", if (isPlayer || isHero) 0.016f else 0.028f)
                builder.uniform("uStop0", stops[0])
                builder.uniform("uStop1", stops[1])
                builder.uniform("uStop2", stops[2])
                builder.uniform("uStop3", stops[3])
                builder.uniform("uStop4", stops[4])
                builder.setColorUniform("uHighlight", toned.highlight)
                builder.setColorUniform("uSoft", toned.soft)
                builder.setColorUniform("uVivid", toned.vivid)
                builder.setColorUniform("uDeepGlow", toned.deepGlow)
                builder.setColorUniform("uFloor", toned.floor)
                val shader = builder.makeShader()
                try {
                    skiaPaint.shader = shader
                    drawIntoCanvas { canvas ->
                        canvas.nativeCanvas.drawRect(SkiaRect.makeWH(size.width, size.height), skiaPaint)
                    }
                } finally {
                    skiaPaint.shader = null
                    shader.close()
                }
                if (frameSink != null && layout == PixelfallLayout.PAGE) {
                    val sig = timeNanos xor
                        (reactiveActivity.toBits().toLong() shl 16) xor
                        (toned.vivid.toLong() shl 32) xor
                        (toned.deepGlow.toLong() shl 48)
                    if (lastNotified[0] != sig) {
                        lastNotified[0] = sig
                        frameSink()
                    }
                }
            },
    )
}

private fun RuntimeShaderBuilder.setColorUniform(name: String, argb: Int) {
    uniform(
        name,
        AccentMath.red(argb) / 255f,
        AccentMath.green(argb) / 255f,
        AccentMath.blue(argb) / 255f,
        1f,
    )
}

private const val PIXELFALL_SKSL = """
uniform float2 uSize;
uniform float uCellPx;
uniform float uTime;
uniform float uActivity;
uniform float uAmp;
uniform float uWinStart;
uniform float uWinPeak;
uniform float uWinFadeStart;
uniform float uWinFadeEnd;
uniform float uGrainDark;
uniform float uStop0;
uniform float uStop1;
uniform float uStop2;
uniform float uStop3;
uniform float uStop4;
uniform float4 uHighlight;
uniform float4 uSoft;
uniform float4 uVivid;
uniform float4 uDeepGlow;
uniform float4 uFloor;

float hash21(float2 p) {
    float3 p3 = fract(float3(p.x, p.y, p.x) * 0.1031);
    p3 += dot(p3, p3.yzx + 33.33);
    return fract((p3.x + p3.y) * p3.z);
}

float valueNoise(float2 p) {
    float2 i = floor(p);
    float2 f = fract(p);
    f = f * f * (3.0 - 2.0 * f);
    float a = hash21(i);
    float b = hash21(i + float2(1.0, 0.0));
    float c = hash21(i + float2(0.0, 1.0));
    float d = hash21(i + float2(1.0, 1.0));
    return mix(mix(a, b, f.x), mix(c, d, f.x), f.y);
}

float ridge(float n) {
    return 1.0 - abs(2.0 * n - 1.0);
}

float vizCol(float colIndex, float t, float baseSpeed, float seed) {
    float freq = baseSpeed * (0.72 + 0.68 * hash21(float2(colIndex, seed + 1.0)));
    float phase = hash21(float2(colIndex, seed + 2.0)) * 6.2831853;
    float wave = 0.5 + 0.5 * sin(t * freq + phase);
    return pow(wave, 1.35);
}

float vizBand(float x, float t, float baseSpeed, float seed) {
    float ix = floor(x);
    float fx = x - ix;
    fx = fx * fx * (3.0 - 2.0 * fx);
    return mix(vizCol(ix, t, baseSpeed, seed), vizCol(ix + 1.0, t, baseSpeed, seed), fx);
}

float4 sampleRamp(float pos) {
    if (pos <= uStop0) return uHighlight;
    if (pos <= uStop1) return mix(uHighlight, uSoft, smoothstep(uStop0, uStop1, pos));
    if (pos <= uStop2) return mix(uSoft, uVivid, smoothstep(uStop1, uStop2, pos));
    if (pos <= uStop3) return mix(uVivid, uDeepGlow, smoothstep(uStop2, uStop3, pos));
    if (pos <= uStop4) return mix(uDeepGlow, uFloor, smoothstep(uStop3, uStop4, pos));
    return uFloor;
}

half4 main(float2 coord) {
    float u = coord.x / max(uSize.x, 1.0);
    float v = coord.y / max(uSize.y, 1.0);

    float bendPulse = uActivity * 0.022 * sin(uTime * 1.45);
    float bend = 0.062 + bendPulse;
    float sway = uActivity * 0.012 * sin(uTime * 0.72 + 1.1);
    float xWave = 0.014 * sin(u * 4.5 + uTime * 0.35);
    float arc = bend * (1.0 - pow(2.0 * u - 1.0, 2.0));

    float s = u + v * 0.36;
    float b1 = vizBand(s * 5.2, uTime, 1.65, 11.0);
    float b2 = vizBand(s * 11.8 + 3.1, uTime, 2.35, 37.0);
    float b3 = vizBand(s * 23.0 + 7.9, uTime, 3.15, 73.0);
    float micro = ridge(valueNoise(float2(s * 18.0 + 4.3, v * 1.6)));
    float vizSurge = ((b1 - 0.45) * 0.24 + (b2 - 0.45) * 0.15 + (b3 - 0.45) * 0.07) * (0.45 + 0.55 * uActivity) +
        (micro - 0.45) * 0.06;

    float window = smoothstep(uWinStart, uWinPeak, v) * (1.0 - smoothstep(uWinFadeStart, uWinFadeEnd, v));

    float2 cell = floor(coord / max(uCellPx, 1.0));
    float scatter = (hash21(cell + float2(11.3, 47.9)) + hash21(cell + float2(91.7, 17.1)) - 1.0) * 0.068;

    float pos = (v - arc - sway - xWave) - vizSurge * window * uAmp + scatter * window * uAmp;
    float4 col = sampleRamp(pos);

    float grainNoise = hash21(cell + float2(211.1, 67.3)) + hash21(cell + float2(5.7, 173.9)) - 1.0;
    float luma = dot(col.rgb, float3(0.2126, 0.7152, 0.0722));
    float grainStrength = mix(uGrainDark, 0.011, smoothstep(0.02, 0.35, luma));
    col.rgb = clamp(col.rgb + grainNoise * grainStrength, 0.0, 1.0);
    return half4(col.rgb, 1.0);
}
"""
