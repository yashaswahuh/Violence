package com.music.violence.ui.violencestyle

import android.graphics.Paint as FrameworkPaint
import android.graphics.RuntimeShader
import android.os.Build
import androidx.annotation.RequiresApi
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Box
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.layer.GraphicsLayer
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.layer.CompositingStrategy
import androidx.compose.ui.graphics.rememberGraphicsLayer
import androidx.compose.ui.unit.IntSize
import kotlin.math.ceil
import androidx.compose.ui.unit.toIntSize

@Composable
actual fun PixelfallSurface(
    palette: PixelfallPalette,
    layout: PixelfallLayout,
    motion: StyleMotion,
    intensity: StyleIntensity,
    running: Boolean,
    modifier: Modifier,
    playing: Boolean,
    record: GraphicsLayer?,
    onRecorded: () -> Unit,
) {
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
        PixelfallAgslSurface(
            palette = palette,
            layout = layout,
            motion = motion,
            intensity = intensity,
            running = running,
            playing = playing,
            modifier = modifier,
            record = record,
            onRecorded = onRecorded,
        )
    } else {
        PixelfallSoftwareSurface(
            palette = palette,
            layout = layout,
            motion = motion,
            intensity = intensity,
            running = running,
            modifier = modifier,
            playing = playing,
            record = record,
            onRecorded = onRecorded,
        )
    }
}

@RequiresApi(Build.VERSION_CODES.TIRAMISU)
@Composable
private fun PixelfallAgslSurface(
    palette: PixelfallPalette,
    layout: PixelfallLayout,
    motion: StyleMotion,
    intensity: StyleIntensity,
    running: Boolean,
    playing: Boolean,
    modifier: Modifier,
    record: GraphicsLayer?,
    onRecorded: () -> Unit,
) {
    val shader = remember { RuntimeShader(PIXELFALL_AGSL) }
    val frameworkPaint = remember(shader) { FrameworkPaint().apply { this.shader = shader } }
    val targetActivity = when {
        motion == StyleMotion.OFF -> 0f
        !playing -> PixelfallColors.PAUSED_ACTIVITY
        else -> 1f
    }
    val vizActivity by animateFloatAsState(
        targetValue = targetActivity,
        animationSpec = tween(durationMillis = 650),
        label = "pixelfallVizActivity",
    )
    val targetSpeed = when {
        motion == StyleMotion.OFF -> 0f
        !playing -> PixelfallColors.PAUSED_SPEED_FACTOR
        else -> 1f
    }
    val clockSpeed by animateFloatAsState(
        targetValue = targetSpeed,
        animationSpec = tween(durationMillis = 650),
        label = "pixelfallClockSpeed",
    )
    val time = rememberPixelfallClock(running && motion != StyleMotion.OFF) {
        val pulse = PixelfallAudioPulse.sample(playing)
        clockSpeed * (1f + pulse.energy * 0.35f + pulse.beat * 0.55f)
    }
    val toned = remember(palette, layout) { PixelfallColors.tone(palette, layout) }
    val stops = remember(layout) { PixelfallColors.stops(layout) }
    val cellPx = with(LocalDensity.current) { 1.4.dp.toPx().coerceAtLeast(1f) }
    val isPlayer = layout == PixelfallLayout.PLAYER
    val isHero = layout == PixelfallLayout.PLAYER_HERO
    // The shader runs into a layer half the size each way, which is then stretched over the screen: a quarter
    // of the pixels to shade, about thirty times a second, for a picture that is soft glow and grain.
    val small = rememberGraphicsLayer()

    Box(
        modifier
            .graphicsLayer { }
            .drawBehind {
                if (size.width < 1f || size.height < 1f) return@drawBehind
                val seconds = time.value / 1.0e9
                val t = if (motion == StyleMotion.OFF) 0.0 else seconds * PixelfallColors.motionSpeed(motion)
                val full = size
                val shaded = IntSize(
                    ceil(full.width * RENDER_SCALE).toInt().coerceAtLeast(1),
                    ceil(full.height * RENDER_SCALE).toInt().coerceAtLeast(1),
                )
                val shadeFrame: DrawScope.() -> Unit = {
                    val width = shaded.width.toFloat()
                    val height = shaded.height.toFloat()
                    shader.setFloatUniform("uSize", width, height)
                    shader.setFloatUniform("uCellPx", (cellPx * RENDER_SCALE).coerceAtLeast(1f))
                    shader.setFloatUniform("uTime", t.toFloat())
                    val pulse = PixelfallAudioPulse.sample(playing)
                    val reactiveActivity = if (motion == StyleMotion.OFF) {
                        0f
                    } else {
                        (vizActivity * (0.82f + pulse.energy * 0.25f + pulse.beat * 0.35f)).coerceIn(0f, 1.35f)
                    }
                    val reactiveAmp = PixelfallColors.intensityScale(intensity) *
                        (0.94f + pulse.energy * 0.12f + pulse.beat * 0.22f)
                    shader.setFloatUniform("uActivity", reactiveActivity)
                    shader.setFloatUniform("uAmp", reactiveAmp)
                    shader.setFloatUniform(
                        "uWinStart",
                        when {
                            isHero -> 0.34f
                            isPlayer -> 0.03f
                            else -> 0.05f
                        },
                    )
                    shader.setFloatUniform(
                        "uWinPeak",
                        when {
                            isHero -> 0.48f
                            isPlayer -> 0.15f
                            else -> 0.22f
                        },
                    )
                    shader.setFloatUniform(
                        "uWinFadeStart",
                        when {
                            isHero -> 0.68f
                            isPlayer -> 0.36f
                            else -> 0.56f
                        },
                    )
                    shader.setFloatUniform(
                        "uWinFadeEnd",
                        when {
                            isHero -> 0.92f
                            isPlayer -> 0.52f
                            else -> 0.84f
                        },
                    )
                    shader.setFloatUniform("uGrainDark", if (isPlayer || isHero) 0.016f else 0.028f)
                    shader.setFloatUniform("uStop0", stops[0])
                    shader.setFloatUniform("uStop1", stops[1])
                    shader.setFloatUniform("uStop2", stops[2])
                    shader.setFloatUniform("uStop3", stops[3])
                    shader.setFloatUniform("uStop4", stops[4])
                    shader.setColorFloats("uHighlight", toned.highlight)
                    shader.setColorFloats("uSoft", toned.soft)
                    shader.setColorFloats("uVivid", toned.vivid)
                    shader.setColorFloats("uDeepGlow", toned.deepGlow)
                    shader.setColorFloats("uFloor", toned.floor)
                    // Re-attach shader after uniform mutations so HWUI/RenderNode never caches frame 0.
                    frameworkPaint.shader = shader
                    drawIntoCanvas { canvas ->
                        canvas.nativeCanvas.drawRect(0f, 0f, width, height, frameworkPaint)
                    }
                }
                small.compositingStrategy = CompositingStrategy.Offscreen
                small.record(shaded) { shadeFrame() }
                val drawFrame: DrawScope.() -> Unit = {
                    scale(full.width / shaded.width, full.height / shaded.height, pivot = Offset.Zero) { drawLayer(small) }
                }
                if (record != null) {
                    record.record(full.toIntSize()) { drawFrame() }
                    drawLayer(record)
                    onRecorded()
                } else {
                    drawFrame()
                }
            },
    )
}

@RequiresApi(Build.VERSION_CODES.TIRAMISU)
private fun RuntimeShader.setColorFloats(name: String, argb: Int) {
    setFloatUniform(
        name,
        AccentMath.red(argb) / 255f,
        AccentMath.green(argb) / 255f,
        AccentMath.blue(argb) / 255f,
        1f,
    )
}

/** How large the shader's own picture is, each way, against the area it covers. */
private const val RENDER_SCALE = 0.5f

private const val PIXELFALL_AGSL = """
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
