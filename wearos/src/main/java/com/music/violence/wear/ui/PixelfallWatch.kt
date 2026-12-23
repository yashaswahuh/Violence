package com.music.violence.wear.ui

import android.graphics.Bitmap
import android.graphics.Paint as FrameworkPaint
import android.graphics.RuntimeShader
import android.os.Build
import androidx.annotation.RequiresApi
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.core.graphics.ColorUtils
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.math.sin

internal data class WatchPixelfallPalette(
    val highlight: Color,
    val soft: Color,
    val vivid: Color,
    val deepGlow: Color,
    val floor: Color,
)

private val NEUTRAL_WATCH_PALETTE = WatchPixelfallPalette(
    highlight = Color(0xFF4F5566),
    soft = Color(0xFF3E4556),
    vivid = Color(0xFF2D3445),
    deepGlow = Color(0xFF1A202D),
    floor = Color(0xFF07080D),
)

private const val PAUSED_ACTIVITY = 0.28f
private const val PAUSED_SPEED_FACTOR = 0.24f

@Composable
internal fun PixelfallWatchBackdrop(
    colors: List<Color>,
    artworkBlur: ImageBitmap?,
    playing: Boolean,
    trueColors: Boolean,
    modifier: Modifier = Modifier,
) {
    val target = remember(colors, artworkBlur, trueColors) {
        deriveWatchPixelfallPalette(colors, artworkBlur, trueColors)
    }
    val highlight by animateColorAsState(target.highlight, tween(800), label = "wpfH")
    val soft by animateColorAsState(target.soft, tween(800), label = "wpfS")
    val vivid by animateColorAsState(target.vivid, tween(800), label = "wpfV")
    val deepGlow by animateColorAsState(target.deepGlow, tween(800), label = "wpfD")
    val floor by animateColorAsState(target.floor, tween(800), label = "wpfF")
    val animated = WatchPixelfallPalette(highlight, soft, vivid, deepGlow, floor)

    val vizActivity by animateFloatAsState(
        targetValue = if (playing) 1f else PAUSED_ACTIVITY,
        animationSpec = tween(650),
        label = "wpfActivity",
    )
    val clockSpeed by animateFloatAsState(
        targetValue = if (playing) 1f else PAUSED_SPEED_FACTOR,
        animationSpec = tween(650),
        label = "wpfSpeed",
    )
    val timeNanos = rememberWatchPixelfallClock { clockSpeed }

    Box(modifier.fillMaxSize()) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            WatchPixelfallAgsl(animated, timeNanos, vizActivity, Modifier.fillMaxSize())
        } else {
            WatchPixelfallSoftware(animated, timeNanos, vizActivity, Modifier.fillMaxSize())
        }
        Spacer(
            Modifier
                .fillMaxSize()
                .drawWithCache {
                    val vignette = Brush.radialGradient(
                        0.42f to Color.Transparent,
                        1f to Color.Black.copy(alpha = 0.72f),
                        center = Offset(size.width / 2f, size.height / 2f),
                        radius = size.maxDimension * 0.56f,
                    )
                    onDrawBehind { drawRect(vignette) }
                },
        )
    }
}

@Composable
private fun rememberWatchPixelfallClock(speedMultiplier: () -> Float): State<Long> {
    val time = remember { mutableLongStateOf(0L) }
    val currentSpeed = rememberUpdatedState(speedMultiplier)
    LaunchedEffect(Unit) {
        var last = 0L
        while (true) {
            withFrameNanos { now ->
                if (last == 0L) {
                    last = now
                } else if (now - last >= 33_000_000L) {
                    val step = min(now - last, 100_000_000L)
                    time.longValue += (step * currentSpeed.value().coerceIn(0f, 1.5f)).toLong()
                    last = now
                }
            }
        }
    }
    return time
}

@RequiresApi(Build.VERSION_CODES.TIRAMISU)
@Composable
private fun WatchPixelfallAgsl(
    palette: WatchPixelfallPalette,
    timeNanos: State<Long>,
    activity: Float,
    modifier: Modifier,
) {
    val shader = remember { RuntimeShader(WATCH_PIXELFALL_AGSL) }
    val paint = remember(shader) { FrameworkPaint().apply { this.shader = shader } }
    val cellPx = with(LocalDensity.current) { 1.4.dp.toPx().coerceAtLeast(1f) }
    Spacer(
        modifier.drawBehind {
            if (size.width < 1f || size.height < 1f) return@drawBehind
            val t = (timeNanos.value / 1.0e9) * 1.55
            shader.setFloatUniform("uSize", size.width, size.height)
            shader.setFloatUniform("uCellPx", cellPx)
            shader.setFloatUniform("uTime", t.toFloat())
            shader.setFloatUniform("uActivity", activity)
            shader.setFloatUniform("uHighlight", palette.highlight.red, palette.highlight.green, palette.highlight.blue, 1f)
            shader.setFloatUniform("uSoft", palette.soft.red, palette.soft.green, palette.soft.blue, 1f)
            shader.setFloatUniform("uVivid", palette.vivid.red, palette.vivid.green, palette.vivid.blue, 1f)
            shader.setFloatUniform("uDeepGlow", palette.deepGlow.red, palette.deepGlow.green, palette.deepGlow.blue, 1f)
            shader.setFloatUniform("uFloor", palette.floor.red, palette.floor.green, palette.floor.blue, 1f)
            drawIntoCanvas { canvas ->
                canvas.nativeCanvas.drawRect(0f, 0f, size.width, size.height, paint)
            }
        },
    )
}

@Composable
private fun WatchPixelfallSoftware(
    palette: WatchPixelfallPalette,
    timeNanos: State<Long>,
    activity: Float,
    modifier: Modifier,
) {
    val side = 84
    val buffer = remember { Bitmap.createBitmap(side, side, Bitmap.Config.ARGB_8888) }
    val pixels = remember { IntArray(side * side) }
    val stops = floatArrayOf(0.00f, 0.14f, 0.28f, 0.44f, 0.64f)

    Canvas(modifier) {
        val t = ((timeNanos.value / 1.0e9) * 1.55).toFloat()
        val pCols = intArrayOf(
            palette.highlight.toArgb(),
            palette.soft.toArgb(),
            palette.vivid.toArgb(),
            palette.deepGlow.toArgb(),
            palette.floor.toArgb(),
        )
        val sway = activity * 0.015f * sin(t * 0.72f + 1.1f)
        val bend = 0.07f + activity * 0.025f * sin(t * 1.45f)

        for (y in 0 until side) {
            val v = y.toFloat() / side
            for (x in 0 until side) {
                val u = x.toFloat() / side
                val arc = bend * (1f - (2f * u - 1f) * (2f * u - 1f))
                val s = u + v * 0.36f
                val b1 = (0.5f + 0.5f * sin(s * 16f + t * 1.65f)).pow(1.35f)
                val b2 = (0.5f + 0.5f * sin(s * 34f + t * 2.35f + 2f)).pow(1.35f)
                val wave = ((b1 - 0.45f) * 0.22f + (b2 - 0.45f) * 0.14f) * (0.45f + 0.55f * activity)
                val n = ((x * 374761393 + y * 668265263) xor (x * 1442695041)) and 0xFFFF
                val scatter = (n / 65535f - 0.5f) * 0.06f
                val pos = v - arc - sway - wave + scatter

                var col = pCols[4]
                if (pos <= stops[0]) {
                    col = pCols[0]
                } else if (pos < stops[4]) {
                    for (k in 0..3) {
                        if (pos <= stops[k + 1]) {
                            val f = ((pos - stops[k]) / (stops[k + 1] - stops[k])).coerceIn(0f, 1f)
                            col = ColorUtils.blendARGB(pCols[k], pCols[k + 1], f)
                            break
                        }
                    }
                }
                pixels[y * side + x] = col
            }
        }
        buffer.setPixels(pixels, 0, side, 0, 0, side, side)
        drawImage(
            image = buffer.asImageBitmap(),
            dstOffset = IntOffset.Zero,
            dstSize = IntSize(size.width.roundToInt().coerceAtLeast(1), size.height.roundToInt().coerceAtLeast(1)),
            filterQuality = FilterQuality.Medium,
        )
    }
}

internal fun deriveWatchPixelfallPalette(
    phoneColors: List<Color>,
    artworkBlur: ImageBitmap?,
    trueColors: Boolean,
): WatchPixelfallPalette {
    val swatches = mutableListOf<Int>()
    for (c in phoneColors) swatches += c.toArgb()

    if (trueColors && artworkBlur != null) {
        runCatching {
            val bmp = artworkBlur.asAndroidBitmap()
            val stepX = max(1, bmp.width / 8)
            val stepY = max(1, bmp.height / 8)
            for (y in 0 until bmp.height step stepY) {
                for (x in 0 until bmp.width step stepX) {
                    val px = bmp.getPixel(x, y)
                    val hsl = FloatArray(3)
                    ColorUtils.colorToHSL(px, hsl)
                    if (hsl[1] >= 0.20f && hsl[2] in 0.14f..0.88f) {
                        swatches += px
                    }
                }
            }
        }
    }

    val colorful = swatches.filter { argb ->
        val r = (argb ushr 16) and 0xFF
        val g = (argb ushr 8) and 0xFF
        val b = argb and 0xFF
        val chroma = (max(r, max(g, b)) - min(r, min(g, b))) / 255f
        chroma >= 0.12f
    }
    if (colorful.isEmpty()) return NEUTRAL_WATCH_PALETTE

    val primary = colorful.first()
    val pHsl = FloatArray(3).also { ColorUtils.colorToHSL(primary, it) }

    val second = if (trueColors) {
        colorful.drop(1).firstOrNull { c ->
            val hsl = FloatArray(3).also { ColorUtils.colorToHSL(c, it) }
            hueDist(hsl[0], pHsl[0]) >= 22f
        }
    } else null

    val third = if (trueColors) {
        colorful.drop(1).firstOrNull { c ->
            c != second && FloatArray(3).also { ColorUtils.colorToHSL(c, it) }[0].let { hueDist(it, pHsl[0]) >= 18f }
        }
    } else null

    val deepHue = second?.let { FloatArray(3).also { hsl -> ColorUtils.colorToHSL(it, hsl) }[0] }
        ?: ((pHsl[0] - 26f + 360f) % 360f)
    val softHue = third?.let { FloatArray(3).also { hsl -> ColorUtils.colorToHSL(it, hsl) }[0] }
        ?: ((pHsl[0] + 12f) % 360f)
    val highlightHue = (softHue + 10f) % 360f

    fun toned(h: Float, s: Float, targetL: Float, ceiling: Float): Color {
        var l = targetL
        var argb = ColorUtils.HSLToColor(floatArrayOf(h, s.coerceIn(0.30f, 0.92f), l))
        repeat(6) {
            if (ColorUtils.calculateLuminance(argb) <= ceiling) return Color(argb)
            l *= 0.80f
            argb = ColorUtils.HSLToColor(floatArrayOf(h, s.coerceIn(0.30f, 0.92f), l))
        }
        return Color(argb)
    }

    return WatchPixelfallPalette(
        highlight = toned(highlightHue, pHsl[1] * 0.85f, 0.62f, 0.24f),
        soft = toned(softHue, pHsl[1].coerceAtLeast(0.55f), 0.50f, 0.18f),
        vivid = toned(pHsl[0], pHsl[1].coerceAtLeast(0.62f), 0.42f, 0.145f),
        deepGlow = toned(deepHue, pHsl[1].coerceAtLeast(0.55f), 0.28f, 0.095f),
        floor = toned(deepHue, 0.45f, 0.06f, 0.014f),
    )
}

private fun hueDist(a: Float, b: Float): Float {
    val d = abs(a - b) % 360f
    return min(d, 360f - d)
}

private const val WATCH_PIXELFALL_AGSL = """
uniform float2 uSize;
uniform float uCellPx;
uniform float uTime;
uniform float uActivity;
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

float vizCol(float colIndex, float t, float baseSpeed, float seed) {
    float freq = baseSpeed * (0.72 + 0.68 * hash21(float2(colIndex, seed + 1.0)));
    float phase = hash21(float2(colIndex, seed + 2.0)) * 6.2831853;
    return pow(0.5 + 0.5 * sin(t * freq + phase), 1.35);
}

float vizBand(float x, float t, float baseSpeed, float seed) {
    float ix = floor(x);
    float fx = x - ix;
    fx = fx * fx * (3.0 - 2.0 * fx);
    return mix(vizCol(ix, t, baseSpeed, seed), vizCol(ix + 1.0, t, baseSpeed, seed), fx);
}

float4 sampleRamp(float pos) {
    if (pos <= 0.0) return uHighlight;
    if (pos <= 0.14) return mix(uHighlight, uSoft, smoothstep(0.0, 0.14, pos));
    if (pos <= 0.28) return mix(uSoft, uVivid, smoothstep(0.14, 0.28, pos));
    if (pos <= 0.44) return mix(uVivid, uDeepGlow, smoothstep(0.28, 0.44, pos));
    if (pos <= 0.64) return mix(uDeepGlow, uFloor, smoothstep(0.44, 0.64, pos));
    return uFloor;
}

half4 main(float2 coord) {
    float u = coord.x / max(uSize.x, 1.0);
    float v = coord.y / max(uSize.y, 1.0);

    float bend = 0.070 + uActivity * 0.025 * sin(uTime * 1.45);
    float sway = uActivity * 0.015 * sin(uTime * 0.72 + 1.1);
    float arc = bend * (1.0 - pow(2.0 * u - 1.0, 2.0));

    float s = u + v * 0.36;
    float b1 = vizBand(s * 5.2, uTime, 1.65, 11.0);
    float b2 = vizBand(s * 11.8 + 3.1, uTime, 2.35, 37.0);
    float vizSurge = ((b1 - 0.45) * 0.24 + (b2 - 0.45) * 0.14) * (0.45 + 0.55 * uActivity);

    float window = smoothstep(0.04, 0.20, v) * (1.0 - smoothstep(0.48, 0.80, v));
    float2 cell = floor(coord / max(uCellPx, 1.0));
    float scatter = (hash21(cell + float2(11.3, 47.9)) + hash21(cell + float2(91.7, 17.1)) - 1.0) * 0.068;

    float pos = (v - arc - sway) - vizSurge * window + scatter * window;
    float4 col = sampleRamp(pos);

    float grain = (hash21(cell + float2(211.1, 67.3)) - 0.5) * 0.024;
    return half4(clamp(col.rgb + grain, 0.0, 1.0), 1.0);
}
"""
