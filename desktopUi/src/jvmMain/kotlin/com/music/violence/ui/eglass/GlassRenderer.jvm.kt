package com.music.violence.ui.eglass

import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.RenderEffect
import androidx.compose.ui.graphics.asComposeRenderEffect
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import com.music.violence.ui.components.backdrop.SkiaRuntimeEffectCache
import org.jetbrains.skia.FilterTileMode
import org.jetbrains.skia.ImageFilter
import org.jetbrains.skia.Paint as SkiaPaint
import org.jetbrains.skia.Rect as SkiaRect
import org.jetbrains.skia.RuntimeShaderBuilder
import org.jetbrains.skia.Shader as SkiaShader
import kotlin.math.max
import kotlin.math.min

/**
 * Skiko-backed Enhanced Liquid Glass renderer.
 *
 * Uses [SkiaRuntimeEffectCache] so [ENHANCED_GLASS_SHADER] compiles once per process,
 * caches the compiled [SkiaShader] for solid/see-through glass across frames, and chains
 * Skia's Gaussian blur before the lens shader via [ImageFilter.makeRuntimeShader].
 */
internal actual class PlatformGlassRenderer actual constructor() {
    private var builder: RuntimeShaderBuilder? = null
    private var paint: SkiaPaint? = null
    private var cachedSolidShader: SkiaShader? = null
    private var cachedColorShader: SkiaShader? = null
    private var cachedColorArgb: Int = 0

    private fun obtainBuilder(): RuntimeShaderBuilder =
        builder ?: RuntimeShaderBuilder(SkiaRuntimeEffectCache.obtain(ENHANCED_GLASS_SHADER)).also { builder = it }

    actual fun buildBackdropEffect(
        density: Density,
        frame: Lens,
        scale: Float,
        originX: Float,
        originY: Float,
        layerSize: Size,
        floor: Color,
        seeThrough: Float,
        blurSigmaPx: Float,
    ): RenderEffect {
        val b = obtainBuilder()
        b.setLensUniforms(density, frame, scale, originX, originY, layerSize, floor, seeThrough)
        val inputFilter = if (blurSigmaPx > 0.4f) {
            ImageFilter.makeBlur(blurSigmaPx, blurSigmaPx, FilterTileMode.CLAMP)
        } else {
            null
        }
        return ImageFilter.makeRuntimeShader(b, "content", inputFilter).asComposeRenderEffect()
    }

    actual fun drawSolidOrSeeThrough(
        scope: DrawScope,
        density: Density,
        frame: Lens,
        originX: Float,
        originY: Float,
        drawSize: Size,
        floor: Color,
        seeThrough: Float,
        uniformsDirty: Boolean,
    ) {
        val shader = if (uniformsDirty || cachedSolidShader == null) {
            cachedSolidShader?.let { runCatching { it.close() } }
            val b = obtainBuilder()
            b.setLensUniforms(density, frame, 1f, originX, originY, drawSize, floor, seeThrough)
            b.child("content", obtainColorShader(floor.toArgb()))
            b.makeShader().also { cachedSolidShader = it }
        } else {
            cachedSolidShader!!
        }
        val p = paint ?: SkiaPaint().also { paint = it }
        p.shader = shader
        try {
            scope.drawIntoCanvas { canvas ->
                canvas.nativeCanvas.drawRect(SkiaRect.makeWH(drawSize.width, drawSize.height), p)
            }
        } finally {
            p.shader = null
        }
    }

    private fun obtainColorShader(argb: Int): SkiaShader {
        cachedColorShader?.let { if (cachedColorArgb == argb) return it }
        cachedColorShader?.let { runCatching { it.close() } }
        return SkiaShader.makeColor(argb).also {
            cachedColorShader = it
            cachedColorArgb = argb
        }
    }

    actual fun release() {
        cachedSolidShader?.let { runCatching { it.close() } }
        cachedSolidShader = null
        cachedColorShader?.let { runCatching { it.close() } }
        cachedColorShader = null
        paint?.let { runCatching { it.close() } }
        paint = null
        builder?.let { runCatching { it.close() } }
        builder = null
    }
}

private val DROP_UNIFORMS = arrayOf("uDrop1", "uDrop2", "uDrop3", "uDrop4")

private fun RuntimeShaderBuilder.setLensUniforms(
    density: Density,
    frame: Lens,
    k: Float,
    originX: Float,
    originY: Float,
    layer: Size,
    floor: Color,
    seeThrough: Float,
) = with(density) {
    val optics = frame.optics
    val body = frame.body
    val shading = if (frame.shadingHeight > 0f) frame.shadingHeight else min(body.height, 96.dp.toPx())
    val unit = shading / 120f
    val halfX = body.width / 2f
    val halfY = body.height / 2f
    val most = min(halfX, halfY)

    uniform("uSize", layer.width, layer.height)
    uniform("uCenter", (body.center.x - originX) * k, (body.center.y - originY) * k)
    uniform("uHalf", halfX * k, halfY * k)
    uniform(
        "uRadius",
        min(frame.radii[0], most) * k,
        min(frame.radii[1], most) * k,
        min(frame.radii[2], most) * k,
        min(frame.radii[3], most) * k,
    )

    val blob = frame.blob
    if (blob != null) {
        uniform("uBlob", blob.center.x * k, blob.center.y * k, blob.half.width * k, blob.half.height * k)
        uniform("uBlobShape", min(blob.radius, min(blob.half.width, blob.half.height)) * k, blob.softness * k)
    } else {
        uniform("uBlob", 0f, 0f, 0f, 0f)
        uniform("uBlobShape", 0f, 0f)
    }

    for (i in 0 until 4) {
        val d = frame.droplets.getOrNull(i)
        val name = DROP_UNIFORMS[i]
        if (d != null) {
            uniform(name, d.center.x * k, d.center.y * k, d.radius * k, d.softness * k)
        } else {
            uniform(name, 0f, 0f, 0f, 0f)
        }
    }

    val u = unit * k
    val corner = frame.radii.max().coerceAtMost(most)
    val bevel = min(optics.bevel * unit, max(corner * 1.2f, 6.dp.toPx())).coerceAtLeast(2f)
    uniform("uUnit", u.coerceAtLeast(0.05f))
    uniform("uPx", 1.dp.toPx() * k)
    uniform("uBevel", bevel * k)
    uniform("uBand", optics.bevel * unit * 0.35f * optics.bendDepth * k)
    uniform("uBendCurve", optics.bendCurve)
    uniform("uRefract", optics.refraction * unit * k)
    uniform("uMag", optics.magnify)
    uniform("uDisp", optics.dispersion)

    val radialX = min(body.width * optics.radial, 22.dp.toPx())
    val radialY = min(body.height * optics.radial * 2f, 22.dp.toPx())
    uniform("uRadial", radialX * k, radialY * k)
    uniform("uRadialSpan", optics.bendDepth.coerceAtLeast(0.05f))
    uniform("uTint", optics.tint.red, optics.tint.green, optics.tint.blue, optics.tint.alpha)
    uniform("uSurface", floor.red, floor.green, floor.blue)
    uniform("uKeyed", if (frame.keyed) 1f else 0f)
    uniform("uSaturation", optics.saturation)
    uniform("uLook", optics.rim, optics.inner, optics.topReflection, optics.caustic)
    uniform("uLook2", optics.fresnel, optics.topReflection * 0.066f)
    uniform("uBorder", optics.border.red, optics.border.green, optics.border.blue, optics.border.alpha)
    uniform("uBorderWidth", optics.borderWidthDp.dp.toPx() * k)
    uniform("uOutline", optics.outline.red, optics.outline.green, optics.outline.blue, optics.outline.alpha)
    uniform("uOutlineWidth", optics.outlineWidthDp.dp.toPx() * k)
    uniform("uShadow", optics.shadow, optics.shadowSoftness * u, optics.shadowOffset * u)
    uniform("uLight", frame.lightAt.x * k, frame.lightAt.y * k, frame.lightRadius * k, frame.light)
    uniform("uGlow", frame.glowAt.x * k, frame.glowAt.y * k, frame.glowRadius * k, frame.glow)
    uniform("uSolid", if (optics.solid) 1f else 0f)
    uniform("uEdgeClear", 0.2f)
    uniform("uOpacity", frame.opacity.coerceIn(0f, 1f))
    uniform("uBody", seeThrough.coerceIn(0f, 1f))
}
