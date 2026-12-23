/*
 * Enhanced Liquid Glass: the material.
 *
 * Optics values follow Liquid Glass UI (https://github.com/bilalgursen/liquid-glass),
 * Copyright (c) 2026 Bilal Abdullah Gürşen, MIT License. See NOTICE.
 * The page behind a surface is sampled with the vendored Kyant0/backdrop layers.
 */
package com.music.violence.ui.eglass

import android.graphics.LinearGradient
import android.graphics.RenderEffect
import android.graphics.RuntimeShader
import android.graphics.Shader
import android.os.Build
import androidx.annotation.RequiresApi
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.neverEqualPolicy
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.ShaderBrush
import androidx.compose.ui.graphics.asComposeRenderEffect
import androidx.compose.ui.graphics.drawscope.ContentDrawScope
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.layer.GraphicsLayer
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.takeOrElse
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.node.DrawModifierNode
import androidx.compose.ui.node.GlobalPositionAwareModifierNode
import androidx.compose.ui.node.ModifierNodeElement
import androidx.compose.ui.node.invalidateDraw
import androidx.compose.ui.node.requireGraphicsContext
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import com.music.violence.ui.components.backdrop.Backdrop
import com.music.violence.ui.components.backdrop.backdrops.LayerBackdrop
import com.music.violence.ui.components.backdrop.internal.recordLayer
import kotlin.math.ceil
import kotlin.math.max
import kotlin.math.min

/** Whether Enhanced Liquid Glass is switched on (Settings, experimental). */
val LocalEnhancedGlass = staticCompositionLocalOf { false }

/**
 * What a control that sits *inside* a page refracts. It may never be the page itself (a layer
 * cannot sample the picture it is part of), so by default it is nothing: such glass is
 * see-through, drawn over whatever is really behind it. Floating surfaces ask for the page
 * layer by name.
 */
val LocalGlassFloor = staticCompositionLocalOf<Backdrop?> { null }

/** The colour of what a control stands on, where the surface under it says; else the page's. */
val LocalGlassFloorColor = compositionLocalOf { Color.Unspecified }

@Composable
@ReadOnlyComposable
fun glassFloorColor(): Color = LocalGlassFloorColor.current.takeOrElse { MaterialTheme.colorScheme.background }

/** The lens shader needs Android 13. Below it the kit's own flat fallback is drawn. */
val glassShaderSupported: Boolean get() = Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU

@Composable
@ReadOnlyComposable
fun enhancedGlass(): Boolean = LocalEnhancedGlass.current

@Composable
@ReadOnlyComposable
fun glassIsDark(): Boolean = MaterialTheme.colorScheme.background.luminance() <= 0.5f

/** Text and icons on glass: the kit's neutral-900 on light glass, white on dark. */
@Composable
@ReadOnlyComposable
fun glassInk(): Color = if (glassIsDark()) Color.White else Color(0xFF171717)

/**
 * How one kind of glass looks. Lengths marked "units" are in the kit's design units (the shading
 * is designed for a lens 120 units tall); the rest are dp.
 */
data class Optics(
    val tint: Color,
    /** Frost of what shows through, as CSS `blur()`. */
    val blurDp: Float = 0f,
    val saturation: Float = 1f,
    /** Bevel width, units. */
    val bevel: Float = 50f,
    /** Pull at the rim, units. */
    val refraction: Float = 37f,
    val magnify: Float = 0f,
    val dispersion: Float = 0.12f,
    val bendCurve: Float = 1.6f,
    val bendDepth: Float = 1f,
    /** Radial bend, as a share of the glass's size. 0 = the lens bend. */
    val radial: Float = 0f,
    val rim: Float = 0.55f,
    val inner: Float = 0.1f,
    val topReflection: Float = 0.3f,
    val caustic: Float = 0.08f,
    val fresnel: Float = 0.02f,
    val border: Color = Color.Transparent,
    val borderWidthDp: Float = 0f,
    val outline: Color = Color.Transparent,
    val outlineWidthDp: Float = 0f,
    val shadow: Float = 0.12f,
    val shadowSoftness: Float = 34f,
    val shadowOffset: Float = 22f,
    /** Tinted glass: its own colour, thinning at the rim, nothing refracted. */
    val solid: Boolean = false,
)

object GlassOpticsPresets {
    /** GlassButton, clear. */
    fun clear(dark: Boolean) = Optics(
        tint = if (dark) Color.White.copy(alpha = 0.08f) else Color.White.copy(alpha = 0.28f),
        blurDp = 1.0f,
        shadow = if (dark) 0f else 0.08f,
        border = if (dark) Color.White.copy(alpha = 0.16f) else Color.Black.copy(alpha = 0.06f),
        borderWidthDp = 0.5f,
    )

    /** GlassButton, tinted: glass in its own colour. */
    fun tinted(color: Color) = Optics(tint = color, solid = true, rim = 0.5f, inner = 0.06f, topReflection = 0.18f, shadow = 0.06f)

    /** GlassCard. */
    fun card(dark: Boolean) = Optics(
        tint = if (dark) Color(0xFF282828).copy(alpha = 0.62f) else Color.White.copy(alpha = 0.85f),
        blurDp = 3f,
        saturation = 1.5f,
        radial = 0.05f,
        bendCurve = 12f,
        bendDepth = 0.7f,
        dispersion = 0f,
        rim = 0.18f,
        inner = 0.02f,
        topReflection = 0.02f,
        caustic = 0f,
        border = if (dark) Color.White.copy(alpha = 0.30f) else Color.White.copy(alpha = 0.9f),
        borderWidthDp = 0.6f,
        outline = if (dark) Color.Black.copy(alpha = 0.17f) else Color.Black.copy(alpha = 0.05f),
        outlineWidthDp = 0.4f,
        shadow = 0f,
    )

    /** Every surface that opens over the page: toast, dialog, popup, accordion. */
    fun surface(dark: Boolean) = Optics(
        tint = if (dark) Color(0xFF3C3C41).copy(alpha = 0.56f) else Color.White.copy(alpha = 0.6f),
        blurDp = 10.25f,
        saturation = 1.5f,
        radial = 0.065f,
        bendCurve = 12f,
        bendDepth = 0.7f,
        dispersion = 0f,
        rim = 0f,
        inner = 0f,
        topReflection = 0f,
        caustic = 0f,
        fresnel = 0f,
        border = if (dark) Color.White.copy(alpha = 0.42f) else Color.Black.copy(alpha = 0.08f),
        borderWidthDp = 0.5f,
        shadow = 0f,
    )

    /** A bar that floats over the page and bends it at the rim — crystal-clear liquid glass. */
    fun bar(dark: Boolean) = Optics(
        tint = if (dark) Color(0xFF141418).copy(alpha = 0.10f) else Color.White.copy(alpha = 0.16f),
        blurDp = 1.0f,
        saturation = 1.35f,
        bevel = 46f,
        refraction = 46f,
        dispersion = 0.22f,
        rim = 0.65f,
        inner = 0.06f,
        topReflection = 0.16f,
        caustic = 0.08f,
        border = if (dark) Color.White.copy(alpha = 0.24f) else Color.White.copy(alpha = 0.78f),
        borderWidthDp = 0.5f,
        shadow = if (dark) 0f else 0.07f,
    )
}

/** A rounded box melted into the body, centre relative to the body's centre, in px. */
data class Blob(val center: Offset, val half: Size, val radius: Float, val softness: Float)

/** A droplet melted into the shape, centre relative to the body's centre, in px. */
data class Droplet(val center: Offset, val radius: Float, val softness: Float)

/** One frame of one glass shape. Lengths in px; the body is in the node's own coordinates. */
data class Lens(
    val body: Rect,
    /** Corner radii: top left, top right, bottom right, bottom left. */
    val radii: FloatArray,
    val optics: Optics,
    val blob: Blob? = null,
    val droplets: List<Droplet> = emptyList(),
    /** White light under a press: where (relative to the body's centre), how far it reaches, how white. */
    val lightAt: Offset = Offset.Zero,
    val lightRadius: Float = 0f,
    val light: Float = 0f,
    val glowAt: Offset = Offset.Zero,
    val glowRadius: Float = 0f,
    val glow: Float = 0f,
    /** The height the shading is designed against; the body's own when 0. */
    val shadingHeight: Float = 0f,
    val opacity: Float = 1f,
    /** Room kept round the node for what reaches past it (shadow, droplets), px. */
    val pad: Float = 0f,
    /** Sampled glass that stays see-through wherever the picture it samples is empty. */
    val keyed: Boolean = false,
) {
    override fun equals(other: Any?): Boolean = other is Lens && body == other.body && radii.contentEquals(other.radii) &&
        optics == other.optics && blob == other.blob && droplets == other.droplets && lightAt == other.lightAt &&
        lightRadius == other.lightRadius && light == other.light && glowAt == other.glowAt && glowRadius == other.glowRadius &&
        glow == other.glow && shadingHeight == other.shadingHeight && opacity == other.opacity && pad == other.pad && keyed == other.keyed

    override fun hashCode(): Int = body.hashCode() * 31 + optics.hashCode()
}

fun radii(all: Float) = floatArrayOf(all, all, all, all)

/** A lens that fills the node: a pill when [cornerPx] is null. */
fun Density.fillLens(size: Size, cornerPx: Float?, optics: Optics): Lens {
    val most = min(size.width, size.height) / 2f
    val corner = cornerPx?.coerceAtMost(most) ?: most
    return Lens(
        body = Rect(Offset.Zero, size),
        radii = radii(corner),
        optics = optics,
        pad = if (optics.shadow > 0f) ceil(min(size.height, 72.dp.toPx()) * 0.6f) else 2.dp.toPx(),
    )
}

/**
 * Draws a liquid glass shape behind this node's content, sampling [backdrop]. [lens] is read
 * while drawing, so a spring that moves it redraws the glass and recomposes nothing.
 * [floor] is the colour taken where the backdrop has nothing.
 */
fun Modifier.glassLens(
    backdrop: Backdrop?,
    floor: Color,
    /** Also records the glass drawn here into this layer, so another lens can look through it. */
    export: LayerBackdrop? = null,
    lens: Density.(Size) -> Lens?,
): Modifier = this then GlassLensElement(backdrop, floor, export, lens)

private data class GlassLensElement(
    val backdrop: Backdrop?,
    val floor: Color,
    val export: LayerBackdrop?,
    val lens: Density.(Size) -> Lens?,
) : ModifierNodeElement<GlassLensNode>() {
    override fun create() = GlassLensNode(backdrop, floor, export, lens)

    override fun update(node: GlassLensNode) {
        node.backdrop = backdrop
        node.floor = floor
        if (node.export !== export) {
            node.export?.layerCoordinates = null
            node.export = export
        }
        node.lens = lens
        node.invalidateDraw()
    }
}

private class GlassLensNode(
    var backdrop: Backdrop?,
    var floor: Color,
    var export: LayerBackdrop?,
    var lens: Density.(Size) -> Lens?,
) : Modifier.Node(), DrawModifierNode, GlobalPositionAwareModifierNode {

    private var layer: GraphicsLayer? = null
    private var coordinates: LayoutCoordinates? by mutableStateOf(null, neverEqualPolicy())
    private var shader: Any? = null

    /** What the effect on [layer] was built from: the same again, and it is kept rather than rebuilt. */
    private var built: BuiltEffect? = null
    private var flatBuilt: BuiltEffect? = null

    override fun onGloballyPositioned(coordinates: LayoutCoordinates) {
        if (!coordinates.isAttached) return
        export?.layerCoordinates = coordinates
        if (backdrop?.isCoordinatesDependent == true) this.coordinates = coordinates
    }

    override fun onAttach() {
        layer = requireGraphicsContext().createGraphicsLayer()
    }

    override fun onDetach() {
        export?.layerCoordinates = null
        layer?.let { requireGraphicsContext().releaseGraphicsLayer(it) }
        layer = null
        built = null
        flatBuilt = null
        if (glassShaderSupported) shader?.let(GlassPrograms::give)
        shader = null
    }

    override fun ContentDrawScope.draw() {
        val frame = if (size.width >= 1f && size.height >= 1f) lens(this, size) else null
        if (frame != null && frame.opacity > 0.001f && frame.body.width >= 1f && frame.body.height >= 1f) {
            val target = layer
            if (glassShaderSupported && target != null && drawContext.canvas.nativeCanvas.isHardwareAccelerated) {
                drawShaded(frame, target)
            } else {
                drawFlat(frame)
            }
        }
        drawContent()
    }

    @RequiresApi(Build.VERSION_CODES.TIRAMISU)
    private fun ContentDrawScope.drawShaded(frame: Lens, target: GraphicsLayer) {
        val optics = frame.optics
        val source = backdrop
        val program = (shader as? RuntimeShader) ?: GlassPrograms.take().also { shader = it }
        val pad = ceil(frame.pad)
        val surface = floor
        // Nothing behind to sample: no layer to record, the shader draws straight over the page.
        if (source == null || optics.solid) {
            val width = size.width + pad * 2
            val height = size.height + pad * 2
            val seeThrough = if (optics.solid) 1f else max(optics.tint.alpha, SEE_THROUGH_BODY)
            // The uniforms are many calls across to the shader: only made when something changed.
            val flat = BuiltEffect(frame, surface, width.toInt(), height.toInt(), density, -pad, -pad)
            if (flat != flatBuilt) {
                flatBuilt = flat
                program.setLens(this, frame, 1f, -pad, -pad, Size(width, height), surface, seeThrough)
                program.setInputShader("content", solidShader(surface))
            }
            translate(-pad, -pad) { drawRect(ShaderBrush(program), size = Size(width, height)) }
            export?.let { out ->
                recordLayer(this@GlassLensNode, out.graphicsLayer) {
                    translate(-pad, -pad) { drawRect(ShaderBrush(program), size = Size(width, height)) }
                }
            }
            return
        }
        // Crop the offscreen recording and AGSL shader pass to the lens's own bounds (+ droplets/blob + pad)
        // so moving thumbs on wide tracks (slide-to-confirm, sliders, tabs) don't shade the entire track width.
        var minX = frame.body.left
        var minY = frame.body.top
        var maxX = frame.body.right
        var maxY = frame.body.bottom
        frame.blob?.let { b ->
            val cx = frame.body.center.x + b.center.x
            val cy = frame.body.center.y + b.center.y
            minX = min(minX, cx - b.half.width - b.softness)
            minY = min(minY, cy - b.half.height - b.softness)
            maxX = max(maxX, cx + b.half.width + b.softness)
            maxY = max(maxY, cy + b.half.height + b.softness)
        }
        for (i in 0 until frame.droplets.size) {
            val d = frame.droplets[i]
            val cx = frame.body.center.x + d.center.x
            val cy = frame.body.center.y + d.center.y
            val extra = d.radius + d.softness
            minX = min(minX, cx - extra)
            minY = min(minY, cy - extra)
            maxX = max(maxX, cx + extra)
            maxY = max(maxY, cy + extra)
        }
        val cropLeft = kotlin.math.floor(max(-pad, minX - pad))
        val cropTop = kotlin.math.floor(max(-pad, minY - pad))
        val cropRight = ceil(min(size.width + pad, maxX + pad))
        val cropBottom = ceil(min(size.height + pad, maxY + pad))
        val cropW = (cropRight - cropLeft).coerceAtLeast(1f)
        val cropH = (cropBottom - cropTop).coerceAtLeast(1f)

        val blurPx = optics.blurDp.dp.toPx()
        // A frosted backdrop hides a smaller picture, and costs a quarter as much to blur.
        val resolution = if (blurPx >= 8f) 0.5f else 1f
        val width = ceil(cropW * resolution).toInt().coerceAtLeast(1)
        val height = ceil(cropH * resolution).toInt().coerceAtLeast(1)

        val at = coordinates
        // Inside the recording, `size` would be the layer's; what is drawn there is laid out
        // in the node's own coordinates and sees the node's size.
        val own = size
        recordLayer(this@GlassLensNode, target, IntSize(width, height)) {
            val recorded = drawContext.size
            scale(resolution, pivot = Offset.Zero) {
                translate(-cropLeft, -cropTop) {
                    drawContext.size = own
                    if (!frame.keyed) drawRect(surface, Offset(cropLeft, cropTop), Size(cropW, cropH))
                    with(source) { drawBackdrop(this@drawShaded, at, null) }
                    drawContext.size = recorded
                }
            }
        }

        val through = if (frame.keyed) max(optics.tint.alpha, SEE_THROUGH_BODY) else 1f
        // A lens that only moved over the page (a scroll, a collapse) keeps its effect: the
        // picture under it was recorded afresh above, and that is all that changed.
        val wanted = BuiltEffect(frame, surface, width, height, density, cropLeft, cropTop)
        if (wanted != built) {
            built = wanted
            program.setLens(this, frame, resolution, cropLeft, cropTop, Size(width.toFloat(), height.toFloat()), surface, through)
            var effect = RenderEffect.createRuntimeShaderEffect(program, "content")
            // CSS blur(n) is a gaussian of deviation n; Skia takes a radius, deviation = 0.577 r + 0.5.
            val radius = (blurPx * resolution - 0.5f) / 0.57735f
            if (radius > 0.5f) {
                effect = RenderEffect.createChainEffect(effect, RenderEffect.createBlurEffect(radius, radius, Shader.TileMode.CLAMP))
            }
            target.renderEffect = effect.asComposeRenderEffect()
        }
        target.topLeft = IntOffset.Zero
        fun DrawScope.drawGlass() {
            translate(cropLeft, cropTop) {
                if (resolution != 1f) {
                    scale(1f / resolution, pivot = Offset.Zero) { drawLayer(target) }
                } else {
                    drawLayer(target)
                }
            }
        }
        drawGlass()
        export?.let { out -> recordLayer(this@GlassLensNode, out.graphicsLayer) { drawGlass() } }
    }

    private var solid: android.graphics.Shader? = null
    private var solidColor = Color.Unspecified

    private fun solidShader(color: Color): android.graphics.Shader {
        solid?.let { if (color == solidColor) return it }
        val argb = color.toArgb()
        return LinearGradient(0f, 0f, 1f, 0f, argb, argb, Shader.TileMode.CLAMP).also {
            solid = it
            solidColor = color
        }
    }

    /** Without the lens shader (old Android, software drawing): tint, line and rim, as the kit's CSS fallback. */
    private fun DrawScope.drawFlat(frame: Lens) {
        val optics = frame.optics
        val body = frame.body
        val path = Path().apply {
            addRoundRect(
                RoundRect(
                    body,
                    CornerRadius(frame.radii[0]),
                    CornerRadius(frame.radii[1]),
                    CornerRadius(frame.radii[2]),
                    CornerRadius(frame.radii[3]),
                ),
            )
            frame.blob?.let { blob ->
                val c = body.center + blob.center
                addRoundRect(RoundRect(Rect(c.x - blob.half.width, c.y - blob.half.height, c.x + blob.half.width, c.y + blob.half.height), CornerRadius(blob.radius)))
            }
            frame.droplets.forEach { addOval(Rect(body.center + it.center, it.radius)) }
        }
        val alpha = frame.opacity
        val fill = when {
            optics.solid -> optics.tint
            backdrop == null || frame.keyed -> optics.tint.copy(alpha = max(optics.tint.alpha, SEE_THROUGH_BODY))
            else -> optics.tint.copy(alpha = max(optics.tint.alpha, 0.86f)).compositeOnto(floor)
        }
        clipPath(path) {
            drawRect(fill, body.topLeft - Offset(size.width, size.height), Size(body.width + size.width * 2, body.height + size.height * 2), alpha = alpha)
            if (frame.light > 0f) drawCircle(Color.White, frame.lightRadius.coerceAtLeast(1f), body.center + frame.lightAt, alpha = (frame.light * 0.5f * alpha).coerceIn(0f, 1f))
        }
        if (optics.borderWidthDp > 0f) {
            drawPath(path, optics.border, alpha = alpha, style = Stroke(optics.borderWidthDp.dp.toPx().coerceAtLeast(1f)))
        }
    }
}

private data class BuiltEffect(val frame: Lens, val floor: Color, val width: Int, val height: Int, val density: Float, val originX: Float = 0f, val originY: Float = 0f)

/**
 * Lens programs handed on from one piece of glass to the next. Each new one is the whole shader
 * compiled again on the UI thread, which a list scrolling glass into view pays for row by row.
 * Used from the UI thread only; the effects and drawings made from a program keep their own copy.
 */
private object GlassPrograms {
    private const val KEPT = 24
    private val spare = ArrayList<Any>(KEPT)

    @RequiresApi(Build.VERSION_CODES.TIRAMISU)
    fun take(): RuntimeShader = (spare.removeLastOrNull() as? RuntimeShader) ?: RuntimeShader(GLASS_SHADER)

    fun give(program: Any) {
        if (spare.size < KEPT) spare.add(program)
    }
}

private fun Color.compositeOnto(under: Color): Color {
    val a = alpha
    return Color(red * a + under.red * (1 - a), green * a + under.green * (1 - a), blue * a + under.blue * (1 - a), 1f)
}

@RequiresApi(Build.VERSION_CODES.TIRAMISU)
private fun RuntimeShader.setLens(density: Density, frame: Lens, k: Float, originX: Float, originY: Float, layer: Size, floor: Color, seeThrough: Float) = with(density) {
    val optics = frame.optics
    val body = frame.body
    val shading = if (frame.shadingHeight > 0f) frame.shadingHeight else min(body.height, 96.dp.toPx())
    val unit = shading / 120f
    val halfX = body.width / 2f
    val halfY = body.height / 2f
    val most = min(halfX, halfY)
    setFloatUniform("uSize", layer.width, layer.height)
    setFloatUniform("uCenter", (body.center.x - originX) * k, (body.center.y - originY) * k)
    setFloatUniform("uHalf", halfX * k, halfY * k)
    setFloatUniform(
        "uRadius",
        min(frame.radii[0], most) * k, min(frame.radii[1], most) * k,
        min(frame.radii[2], most) * k, min(frame.radii[3], most) * k,
    )
    val blob = frame.blob
    if (blob != null) {
        setFloatUniform("uBlob", blob.center.x * k, blob.center.y * k, blob.half.width * k, blob.half.height * k)
        setFloatUniform("uBlobShape", min(blob.radius, min(blob.half.width, blob.half.height)) * k, blob.softness * k)
    } else {
        setFloatUniform("uBlob", 0f, 0f, 0f, 0f)
        setFloatUniform("uBlobShape", 0f, 0f)
    }
    for (i in 0 until 4) {
        val d = frame.droplets.getOrNull(i)
        val name = DROP_UNIFORMS[i]
        if (d != null) {
            setFloatUniform(name, d.center.x * k, d.center.y * k, d.radius * k, d.softness * k)
        } else {
            setFloatUniform(name, 0f, 0f, 0f, 0f)
        }
    }
    val u = unit * k
    // The bevel stays within the corner on glass with square corners, or its bands meet in seams.
    val corner = frame.radii.max().coerceAtMost(most)
    val bevel = min(optics.bevel * unit, max(corner * 1.2f, 6.dp.toPx())).coerceAtLeast(2f)
    setFloatUniform("uUnit", u.coerceAtLeast(0.05f))
    setFloatUniform("uPx", 1.dp.toPx() * k)
    setFloatUniform("uBevel", bevel * k)
    setFloatUniform("uBand", optics.bevel * unit * 0.35f * optics.bendDepth * k)
    setFloatUniform("uBendCurve", optics.bendCurve)
    setFloatUniform("uRefract", optics.refraction * unit * k)
    setFloatUniform("uMag", optics.magnify)
    setFloatUniform("uDisp", optics.dispersion)
    val radialX = min(body.width * optics.radial, 22.dp.toPx())
    val radialY = min(body.height * optics.radial * 2f, 22.dp.toPx())
    setFloatUniform("uRadial", radialX * k, radialY * k)
    setFloatUniform("uRadialSpan", optics.bendDepth.coerceAtLeast(0.05f))
    setFloatUniform("uTint", optics.tint.red, optics.tint.green, optics.tint.blue, optics.tint.alpha)
    setFloatUniform("uSurface", floor.red, floor.green, floor.blue)
    setFloatUniform("uKeyed", if (frame.keyed) 1f else 0f)
    setFloatUniform("uSaturation", optics.saturation)
    setFloatUniform("uLook", optics.rim, optics.inner, optics.topReflection, optics.caustic)
    setFloatUniform("uLook2", optics.fresnel, optics.topReflection * 0.066f)
    setFloatUniform("uBorder", optics.border.red, optics.border.green, optics.border.blue, optics.border.alpha)
    setFloatUniform("uBorderWidth", optics.borderWidthDp.dp.toPx() * k)
    setFloatUniform("uOutline", optics.outline.red, optics.outline.green, optics.outline.blue, optics.outline.alpha)
    setFloatUniform("uOutlineWidth", optics.outlineWidthDp.dp.toPx() * k)
    setFloatUniform("uShadow", optics.shadow, optics.shadowSoftness * u, optics.shadowOffset * u)
    setFloatUniform("uLight", frame.lightAt.x * k, frame.lightAt.y * k, frame.lightRadius * k, frame.light)
    setFloatUniform("uGlow", frame.glowAt.x * k, frame.glowAt.y * k, frame.glowRadius * k, frame.glow)
    setFloatUniform("uSolid", if (optics.solid) 1f else 0f)
    setFloatUniform("uEdgeClear", 0.2f)
    setFloatUniform("uOpacity", frame.opacity.coerceIn(0f, 1f))
    setFloatUniform("uBody", seeThrough.coerceIn(0f, 1f))
}

/** The least of itself see-through glass shows: enough to read as glass over anything. */
private const val SEE_THROUGH_BODY = 0.1f

private val DROP_UNIFORMS = arrayOf("uDrop1", "uDrop2", "uDrop3", "uDrop4")
