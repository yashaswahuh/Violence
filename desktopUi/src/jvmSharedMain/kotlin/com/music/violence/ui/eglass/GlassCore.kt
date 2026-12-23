/*
 * Enhanced Liquid Glass: the material (Desktop Skiko port).
 *
 * Optics values follow Liquid Glass UI (https://github.com/bilalgursen/liquid-glass),
 * Copyright (c) 2026 Bilal Abdullah Gürşen, MIT License. See NOTICE.
 * The page behind a surface is sampled with the vendored Kyant0/backdrop layers.
 */
package com.music.violence.ui.eglass

import androidx.compose.foundation.shape.CornerBasedShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.neverEqualPolicy
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.GraphicsLayerScope
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.RenderEffect
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.drawscope.ContentDrawScope
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.layer.GraphicsLayer
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.node.DrawModifierNode
import androidx.compose.ui.node.GlobalPositionAwareModifierNode
import androidx.compose.ui.node.ModifierNodeElement
import androidx.compose.ui.node.invalidateDraw
import androidx.compose.ui.node.requireGraphicsContext
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import com.music.violence.ui.components.backdrop.Backdrop
import com.music.violence.ui.components.backdrop.backdrops.LayerBackdrop
import com.music.violence.ui.components.backdrop.internal.recordLayer
import com.music.violence.ui.components.backdrop.isRenderEffectSupported
import com.music.violence.ui.components.backdrop.isRuntimeShaderSupported
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min

/** Whether Enhanced Liquid Glass optics are enabled on desktop. */
val LocalDesktopEnhancedGlass = staticCompositionLocalOf { true }

/** Whether the Skia RuntimeEffect lens shader is available on this desktop runtime. */
val glassShaderSupported: Boolean
    get() = isRenderEffectSupported() && isRuntimeShaderSupported()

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
    /** Clear interactive tile/button glass. */
    fun clear(dark: Boolean) = Optics(
        tint = if (dark) Color.White.copy(alpha = 0.08f) else Color.White.copy(alpha = 0.28f),
        blurDp = 1.0f,
        shadow = if (dark) 0f else 0.08f,
        border = if (dark) Color.White.copy(alpha = 0.16f) else Color.Black.copy(alpha = 0.06f),
        borderWidthDp = 0.5f,
    )

    /** Tinted glass in its own colour. */
    fun tinted(color: Color) = Optics(
        tint = color,
        solid = true,
        rim = 0.5f,
        inner = 0.06f,
        topReflection = 0.18f,
        shadow = 0.06f,
    )

    /** Card glass. */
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

    /** Panels, sidebars, dialogs, popups. */
    fun surface(dark: Boolean) = Optics(
        tint = if (dark) Color(0xFF2A2A32).copy(alpha = 0.52f) else Color.White.copy(alpha = 0.6f),
        blurDp = 10.25f,
        saturation = 1.5f,
        radial = 0.065f,
        bendCurve = 12f,
        bendDepth = 0.7f,
        dispersion = 0f,
        rim = 0.24f,
        inner = 0.03f,
        topReflection = 0.06f,
        caustic = 0.02f,
        fresnel = 0.015f,
        border = if (dark) Color.White.copy(alpha = 0.34f) else Color.Black.copy(alpha = 0.08f),
        borderWidthDp = 0.5f,
        shadow = 0f,
    )

    /** Crystal-clear floating bar / pill that bends the page at its rim. */
    fun bar(dark: Boolean) = Optics(
        tint = if (dark) Color(0xFF141418).copy(alpha = 0.12f) else Color.White.copy(alpha = 0.16f),
        blurDp = 1.2f,
        saturation = 1.38f,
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
    val lightAt: Offset = Offset.Zero,
    val lightRadius: Float = 0f,
    val light: Float = 0f,
    val glowAt: Offset = Offset.Zero,
    val glowRadius: Float = 0f,
    val glow: Float = 0f,
    val shadingHeight: Float = 0f,
    val opacity: Float = 1f,
    val pad: Float = 0f,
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

/** A lens filling the node in the corners of [shape]. */
fun Density.shapeLens(
    shape: CornerBasedShape,
    size: Size,
    optics: Optics,
    direction: LayoutDirection = LayoutDirection.Ltr,
): Lens {
    val topStart = shape.topStart.toPx(size, this)
    val topEnd = shape.topEnd.toPx(size, this)
    val bottomEnd = shape.bottomEnd.toPx(size, this)
    val bottomStart = shape.bottomStart.toPx(size, this)
    val ltr = direction == LayoutDirection.Ltr
    return fillLens(size, 0f, optics).copy(
        radii = floatArrayOf(
            if (ltr) topStart else topEnd,
            if (ltr) topEnd else topStart,
            if (ltr) bottomEnd else bottomStart,
            if (ltr) bottomStart else bottomEnd,
        ),
        shadingHeight = min(size.height, 96.dp.toPx()),
    )
}

/**
 * Draws an Enhanced Liquid Glass shape behind this node's content, sampling [backdrop].
 * [lens] is evaluated at draw time so press/hover animations redraw without recomposing.
 */
fun Modifier.glassLens(
    backdrop: Backdrop?,
    floor: Color,
    export: LayerBackdrop? = null,
    lens: Density.(Size) -> Lens?,
): Modifier = this then GlassLensElement(backdrop, floor, export, lens)

/** Convenience pane modifier for a [CornerBasedShape]. */
fun Modifier.glassPane(
    shape: CornerBasedShape,
    optics: Optics,
    floor: Color,
    backdrop: Backdrop? = null,
): Modifier = glassLens(backdrop, floor) { size ->
    val dir = (this as? DrawScope)?.layoutDirection ?: LayoutDirection.Ltr
    shapeLens(shape, size, optics, dir)
}

/** Directional glass hairline border for lightweight glass surfaces. */
fun Modifier.glassEdge(shape: Shape, dark: Boolean = true): Modifier = drawWithContent {
    drawContent()
    val outline = shape.createOutline(size, layoutDirection, this)
    val path = Path().apply {
        when (outline) {
            is Outline.Rectangle -> addRect(outline.rect)
            is Outline.Rounded -> addRoundRect(outline.roundRect)
            is Outline.Generic -> addPath(outline.path)
        }
    }
    val top = if (dark) 0.28f else 0.92f
    drawPath(
        path,
        Brush.linearGradient(
            0f to Color.White.copy(alpha = top),
            0.35f to Color.White.copy(alpha = top * 0.24f),
            0.65f to Color.White.copy(alpha = top * 0.16f),
            1f to Color.White.copy(alpha = top * 0.68f),
            start = Offset.Zero,
            end = Offset(size.width * 0.35f, size.height),
        ),
        style = Stroke(1.1.dp.toPx()),
    )
    drawPath(path, Color.Black.copy(alpha = if (dark) 0.17f else 0.07f), style = Stroke(0.5.dp.toPx()))
}

/** [base] dimmed by [dim] black scrim, for panels sampling a pre-scrim backdrop still. */
@Composable
fun rememberDimmedBackdrop(base: Backdrop, dim: Float): Backdrop = remember(base, dim) {
    object : Backdrop {
        override val isCoordinatesDependent: Boolean get() = base.isCoordinatesDependent

        override fun DrawScope.drawBackdrop(
            density: Density,
            coordinates: LayoutCoordinates?,
            layerBlock: (GraphicsLayerScope.() -> Unit)?,
        ) {
            with(base) { drawBackdrop(density, coordinates, layerBlock) }
            drawRect(Color.Black.copy(alpha = dim), Offset(-size.width, -size.height), Size(size.width * 3, size.height * 3))
        }
    }
}

/** Platform Skia renderer backing [GlassLensNode]. */
internal expect class PlatformGlassRenderer() {
    fun buildBackdropEffect(
        density: Density,
        frame: Lens,
        scale: Float,
        originX: Float,
        originY: Float,
        layerSize: Size,
        floor: Color,
        seeThrough: Float,
        blurSigmaPx: Float,
    ): RenderEffect

    fun drawSolidOrSeeThrough(
        scope: DrawScope,
        density: Density,
        frame: Lens,
        originX: Float,
        originY: Float,
        drawSize: Size,
        floor: Color,
        seeThrough: Float,
        uniformsDirty: Boolean,
    )

    fun release()
}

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
    private var renderer: PlatformGlassRenderer? = null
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
        renderer?.release()
        renderer = null
    }

    override fun ContentDrawScope.draw() {
        val frame = if (size.width >= 1f && size.height >= 1f) lens(this, size) else null
        if (frame != null && frame.opacity > 0.001f && frame.body.width >= 1f && frame.body.height >= 1f) {
            val target = layer
            if (glassShaderSupported && target != null) {
                drawShaded(frame, target)
            } else {
                drawFlat(frame)
            }
        }
        drawContent()
    }

    private fun ContentDrawScope.drawShaded(frame: Lens, target: GraphicsLayer) {
        val optics = frame.optics
        val source = backdrop
        val activeRenderer = renderer ?: PlatformGlassRenderer().also { renderer = it }
        val pad = ceil(frame.pad)
        val surface = floor

        if (source == null || optics.solid) {
            val width = size.width + pad * 2
            val height = size.height + pad * 2
            val seeThrough = if (optics.solid) 1f else max(optics.tint.alpha, SEE_THROUGH_BODY)
            val flat = BuiltEffect(frame, surface, width.toInt(), height.toInt(), density, -pad, -pad)
            val dirty = flat != flatBuilt
            if (dirty) flatBuilt = flat
            val drawSize = Size(width, height)
            translate(-pad, -pad) {
                activeRenderer.drawSolidOrSeeThrough(this, this@drawShaded, frame, -pad, -pad, drawSize, surface, seeThrough, dirty)
            }
            export?.let { out ->
                recordLayer(this@GlassLensNode, out.graphicsLayer) {
                    translate(-pad, -pad) {
                        activeRenderer.drawSolidOrSeeThrough(this, this@drawShaded, frame, -pad, -pad, drawSize, surface, seeThrough, false)
                    }
                }
            }
            return
        }

        // Crop offscreen recording to the lens's own bounds (+ blob/droplets + pad).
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
        val cropLeft = floor(max(-pad, minX - pad))
        val cropTop = floor(max(-pad, minY - pad))
        val cropRight = ceil(min(size.width + pad, maxX + pad))
        val cropBottom = ceil(min(size.height + pad, maxY + pad))
        val cropW = (cropRight - cropLeft).coerceAtLeast(1f)
        val cropH = (cropBottom - cropTop).coerceAtLeast(1f)

        val blurPx = optics.blurDp.dp.toPx()
        // Desktop resolution scaling: frosted panels run at 0.35x (8x fewer pixels),
        // crisp clear pills keep 1x on 1080p and 0.67x on HiDPI for sharp bevel rims.
        val resolution = when {
            blurPx >= 6f -> 0.35f
            blurPx >= 3f -> 0.5f
            density >= 1.5f -> 0.67f
            else -> 1f
        }
        val width = ceil(cropW * resolution).toInt().coerceAtLeast(1)
        val height = ceil(cropH * resolution).toInt().coerceAtLeast(1)

        val at = coordinates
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
        val wanted = BuiltEffect(frame, surface, width, height, density, cropLeft, cropTop)
        if (wanted != built) {
            built = wanted
            target.renderEffect = activeRenderer.buildBackdropEffect(
                density = this,
                frame = frame,
                scale = resolution,
                originX = cropLeft,
                originY = cropTop,
                layerSize = Size(width.toFloat(), height.toFloat()),
                floor = surface,
                seeThrough = through,
                blurSigmaPx = blurPx * resolution,
            )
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
                addRoundRect(
                    RoundRect(
                        Rect(c.x - blob.half.width, c.y - blob.half.height, c.x + blob.half.width, c.y + blob.half.height),
                        CornerRadius(blob.radius),
                    ),
                )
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
            if (frame.light > 0f) {
                drawCircle(Color.White, frame.lightRadius.coerceAtLeast(1f), body.center + frame.lightAt, alpha = (frame.light * 0.5f * alpha).coerceIn(0f, 1f))
            }
        }
        if (optics.borderWidthDp > 0f) {
            drawPath(path, optics.border, alpha = alpha, style = Stroke(optics.borderWidthDp.dp.toPx().coerceAtLeast(1f)))
        }
    }
}

private data class BuiltEffect(
    val frame: Lens,
    val floor: Color,
    val width: Int,
    val height: Int,
    val density: Float,
    val originX: Float = 0f,
    val originY: Float = 0f,
)

private fun Color.compositeOnto(under: Color): Color {
    val a = alpha
    return Color(red * a + under.red * (1 - a), green * a + under.green * (1 - a), blue * a + under.blue * (1 - a), 1f)
}

private const val SEE_THROUGH_BODY = 0.1f
