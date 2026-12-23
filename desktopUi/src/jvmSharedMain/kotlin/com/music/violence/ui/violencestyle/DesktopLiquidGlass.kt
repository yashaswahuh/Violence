/*
 * Desktop Liquid Glass system built on the Kyant0/AndroidLiquidGlass Skia/Skiko port,
 * paired with Violence's PixelFall canvas and tuned for low desktop VRAM / heap footprint.
 */
package com.music.violence.ui.violencestyle

import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.shape.CornerBasedShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.GraphicsLayerScope
import androidx.compose.ui.graphics.drawscope.ContentDrawScope
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp as lerpColor
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.DpOffset
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.util.fastCoerceAtMost
import androidx.compose.ui.util.lerp
import com.music.violence.ui.eglass.GlassOpticsPresets
import com.music.violence.ui.eglass.LocalDesktopEnhancedGlass
import com.music.violence.ui.eglass.glassEdge
import com.music.violence.ui.eglass.glassLens
import com.music.violence.ui.eglass.shapeLens
import com.music.violence.ui.components.backdrop.Backdrop
import com.music.violence.ui.components.backdrop.backdrops.LayerBackdrop
import com.music.violence.ui.components.backdrop.backdrops.SnapshotBackdrop
import com.music.violence.ui.components.backdrop.backdrops.rememberLayerBackdrop
import com.music.violence.ui.components.backdrop.catalog.InteractiveHighlight
import com.music.violence.ui.components.backdrop.drawBackdrop
import com.music.violence.ui.components.backdrop.effects.blur
import com.music.violence.ui.components.backdrop.effects.colorControls
import com.music.violence.ui.components.backdrop.effects.lens
import com.music.violence.ui.components.backdrop.effects.vibrancy
import com.music.violence.ui.components.backdrop.highlight.Highlight
import com.music.violence.ui.components.backdrop.highlight.HighlightElement
import com.music.violence.ui.components.backdrop.highlight.HighlightStyle
import com.music.violence.ui.components.backdrop.internal.ShapeProvider
import com.music.violence.ui.components.backdrop.isRenderEffectSupported
import com.music.violence.ui.components.backdrop.isRuntimeShaderSupported
import com.music.violence.ui.components.backdrop.shadow.Shadow
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.tanh

/** Whether Kyant0 Liquid Glass optics are enabled on desktop. */
val LocalDesktopLiquidGlassEnabled = staticCompositionLocalOf { true }

/** Whether chromatic dispersion is enabled on hero glass pills and buttons. */
val LocalDesktopChromaticAberration = staticCompositionLocalOf { true }

/** Mirrors DesktopAppearanceSettings.reduceDynamicBlur into :desktopUi without coupling settings. */
val LocalDesktopReduceDynamicBlur = staticCompositionLocalOf { false }

/** Backdrop sampling the live window background (PixelFall / Ambient Mesh / Glow). */
val LocalDesktopBackgroundBackdrop = staticCompositionLocalOf<Backdrop?> { null }

/** Backdrop sampling the scrollable page content + background floor for floating bars. */
val LocalDesktopContentBackdrop = staticCompositionLocalOf<Backdrop?> { null }

/** Snapshot still backdrop for separate-window popup menus. */
val LocalDesktopSnapshotBackdrop = staticCompositionLocalOf<SnapshotBackdrop?> { null }

/**
 * Reference-counted still manager for popup menus living in separate OS windows.
 * Captures one 0.25x snapshot when the first popup opens and releases it 400ms after the
 * last popup closes so steady-state memory overhead is zero.
 */
@Stable
class DesktopAppStill(
    val backdrop: SnapshotBackdrop,
    private val scope: CoroutineScope,
) {
    private var users = 0
    private var releaseJob: Job? = null

    fun acquire() {
        releaseJob?.cancel()
        releaseJob = null
        users++
        if (users == 1 || !backdrop.hasStill) {
            backdrop.capture()
        }
    }

    fun release() {
        users = (users - 1).coerceAtLeast(0)
        if (users == 0) {
            releaseJob?.cancel()
            releaseJob = scope.launch {
                delay(RELEASE_DELAY_MS)
                if (users == 0) backdrop.release()
            }
        }
    }

    private companion object {
        const val RELEASE_DELAY_MS = 400L
    }
}

val LocalDesktopAppStill = staticCompositionLocalOf<DesktopAppStill?> { null }

/**
 * Builds a [LayerBackdrop] for the scrollable page area that composites [floorColor] and
 * [backgroundBackdrop] underneath the page content, so floating top/bottom pills refract both
 * PixelFall and scrolling album art with no transparent-edge artifacts.
 */
@Composable
fun rememberLayeredContentBackdrop(
    enabled: Boolean,
    floorColor: Color,
    backgroundBackdrop: LayerBackdrop?,
    paintFloor: Boolean = true,
): LayerBackdrop {
    val floorState = rememberUpdatedState(floorColor)
    val bgState = rememberUpdatedState(backgroundBackdrop)
    val paintFloorState = rememberUpdatedState(paintFloor)
    val holder = remember { arrayOfNulls<LayerBackdrop>(1) }
    val onDraw = remember<ContentDrawScope.() -> Unit> {
        {
            val drawScope = this
            if (paintFloorState.value) {
                drawRect(floorState.value)
            }
            val bg = bgState.value
            val coords = holder[0]?.layerCoordinates
            if (bg != null && coords != null) {
                clipRect {
                    with(bg) {
                        drawScope.drawBackdrop(density = drawScope, coordinates = coords)
                    }
                }
            }
            drawContent()
        }
    }
    return rememberLayerBackdrop(enabled = enabled, onDraw = onDraw).also {
        holder[0] = it
    }
}

private const val PILL_SCALE = 0.33f
private const val PANEL_SCALE = 0.25f

private val LiquidPillHighlight = Highlight(
    width = 0.7.dp,
    blurRadius = 0.35.dp,
    alpha = 0.92f,
    style = HighlightStyle.Default(
        color = Color.White.copy(alpha = 0.52f),
        blendMode = BlendMode.Plus,
        angle = 45f,
        falloff = 1.15f,
    ),
)

private val LiquidPanelHighlight = Highlight(
    width = 0.65.dp,
    blurRadius = 0.3.dp,
    alpha = 0.85f,
    style = HighlightStyle.Default(
        color = Color.White.copy(alpha = 0.42f),
        blendMode = BlendMode.Plus,
        angle = 45f,
        falloff = 1.25f,
    ),
)

private val LiquidPillShadow = Shadow(
    radius = 22.dp,
    offset = DpOffset(0.dp, 8.dp),
    color = Color.Black.copy(alpha = 0.34f),
)

private val LiquidPanelShadow = Shadow(
    radius = 26.dp,
    offset = DpOffset(0.dp, 10.dp),
    color = Color.Black.copy(alpha = 0.32f),
)

/**
 * Returns true when hardware Skia RenderEffect + SkSL Liquid Glass can run right now.
 */
@Composable
fun isDesktopLiquidGlassActive(): Boolean {
    if (!LocalDesktopLiquidGlassEnabled.current) return false
    if (LocalDesktopReduceDynamicBlur.current) return false
    if (LocalViolenceStyle.current.reduceTransparency) return false
    return isRenderEffectSupported() && isRuntimeShaderSupported()
}

/**
 * Adaptive surface tint blended with the current PixelFall / Violence accent.
 */
@Composable
fun desktopGlassSurfaceTint(alpha: Float): Color {
    val style = LocalViolenceStyle.current
    val tokens = LocalViolenceAccent.current
    return if (style.enabled || style.pixelfall) {
        Color(ViolenceChromeColors.tint(tokens.accent, alpha))
    } else {
        Color(0xFF14141A).copy(alpha = alpha)
    }
}

/**
 * Hero floating Liquid Glass pill/orb (Player dock, Top navigation orbs, Compact bottom bar).
 * Samples [LocalDesktopContentBackdrop] at 1/3 resolution with vibrancy, Gaussian blur,
 * curved SDF lens refraction, optional chromatic dispersion, and Kyant0 elastic press physics.
 */
@Composable
fun Modifier.desktopLiquidPill(
    shape: CornerBasedShape,
    backdrop: Backdrop? = LocalDesktopContentBackdrop.current ?: LocalDesktopBackgroundBackdrop.current,
    surfaceTint: Color? = null,
    blurRadius: Dp = 9.dp,
    refractionHeight: Dp = 13.dp,
    refractionAmount: Dp = 22.dp,
    interactive: Boolean = false,
    chromaticAberration: Boolean = LocalDesktopChromaticAberration.current,
    withShadow: Boolean = true,
): Modifier {
    val active = isDesktopLiquidGlassActive() && backdrop != null
    val tintColor = surfaceTint ?: desktopGlassSurfaceTint(alpha = if (active) 0.34f else 0.78f)
    if (!active) {
        return desktopPaintedGlassFallback(shape, tintColor)
    }

    val scope = rememberCoroutineScope()
    val reduceMotion = LocalViolenceStyle.current.reduceMotion
    val press = if (interactive && !reduceMotion) remember(scope) { InteractiveHighlight(scope) } else null

    if (LocalDesktopEnhancedGlass.current) {
        val style = LocalViolenceStyle.current
        val tokens = LocalViolenceAccent.current
        val accent = if (style.enabled || style.pixelfall) Color(tokens.accent) else Color.White
        val base = GlassOpticsPresets.bar(dark = true)
        val tinted = if (surfaceTint != null) {
            surfaceTint.copy(alpha = surfaceTint.alpha.coerceAtMost(0.42f))
        } else {
            lerpColor(base.tint.copy(alpha = 1f), accent, if (tokens.neutral) 0f else 0.24f).copy(alpha = 0.16f)
        }
        val border = lerpColor(base.border.copy(alpha = 1f), accent, if (tokens.neutral) 0f else 0.22f)
            .copy(alpha = base.border.alpha)
        val optics = remember(tinted, border, blurRadius, chromaticAberration, withShadow) {
            base.copy(
                tint = tinted,
                blurDp = (blurRadius.value * 0.22f).coerceIn(1.0f, 4.5f),
                dispersion = if (chromaticAberration) base.dispersion else 0f,
                border = border,
                shadow = if (withShadow) 0.08f else 0f,
            )
        }
        val floor = Color(0xFF0E0E12)
        val enhanced = remember(backdrop, shape, optics, press) {
            Modifier.glassLens(backdrop, floor) { size ->
                val dir = (this as? DrawScope)?.layoutDirection ?: LayoutDirection.Ltr
                val baseLens = shapeLens(shape, size, optics, dir)
                if (press == null) {
                    baseLens
                } else {
                    val p = press.pressProgress.coerceIn(0f, 1f)
                    if (p <= 0.001f) {
                        baseLens
                    } else {
                        val radius = size.maxDimension * 0.55f
                        baseLens.copy(
                            lightAt = press.offset,
                            lightRadius = radius,
                            light = p * 0.26f,
                            glowAt = press.offset,
                            glowRadius = radius * 0.8f,
                            glow = p * 0.55f,
                        )
                    }
                }
            }
        }
        return if (press != null) {
            this.then(Modifier.graphicsLayer { desktopLean(press) }).then(enhanced).then(press.gestureModifier)
        } else {
            this.then(enhanced)
        }
    }

    val density = LocalDensity.current
    val blurPx = with(density) { blurRadius.toPx() } * PILL_SCALE
    val lensH = with(density) { refractionHeight.toPx() } * PILL_SCALE
    val lensA = with(density) { refractionAmount.toPx() } * PILL_SCALE

    val glass = remember(backdrop, shape, tintColor, blurPx, lensH, lensA, chromaticAberration, press, withShadow) {
        Modifier.drawBackdrop(
            backdrop = backdrop,
            shape = { shape },
            effects = {
                vibrancy()
                blur(blurPx)
                lens(
                    refractionHeight = lensH,
                    refractionAmount = lensA,
                    depthEffect = true,
                    chromaticAberration = chromaticAberration,
                )
            },
            highlight = { LiquidPillHighlight },
            shadow = if (withShadow) ({ LiquidPillShadow }) else null,
            layerBlock = press?.let { { desktopLean(it) } },
            onDrawSurface = {
                drawRect(tintColor)
                drawLiquidTopSheen(alpha = 0.08f)
            },
            backdropScale = PILL_SCALE,
        )
    }
    return if (press != null) {
        this.then(glass).then(press.modifier).then(press.gestureModifier)
    } else {
        this.then(glass)
    }
}

/**
 * Architectural Liquid Glass panel (Floating Sidebar rail, Lyrics/Queue side panel, Dialogs,
 * Settings cards). Samples [LocalDesktopBackgroundBackdrop] at 1/4 resolution (~56 KB for sidebar)
 * with soft blur, gentle edge refraction, and a crisp SDF specular rim.
 */
@Composable
fun Modifier.desktopLiquidPanel(
    shape: CornerBasedShape,
    backdrop: Backdrop? = LocalDesktopBackgroundBackdrop.current,
    surfaceTint: Color? = null,
    blurRadius: Dp = 18.dp,
    refractionHeight: Dp = 10.dp,
    refractionAmount: Dp = 14.dp,
    depthEffect: Boolean = false,
    chromaticAberration: Boolean = false,
    withShadow: Boolean = true,
): Modifier {
    val active = isDesktopLiquidGlassActive() && backdrop != null
    val tintColor = surfaceTint ?: desktopGlassSurfaceTint(alpha = if (active) 0.48f else 0.86f)
    if (!active) {
        return desktopPaintedGlassFallback(shape, tintColor)
    }

    if (LocalDesktopEnhancedGlass.current) {
        val style = LocalViolenceStyle.current
        val tokens = LocalViolenceAccent.current
        val accent = if (style.enabled || style.pixelfall) Color(tokens.accent) else Color.White
        val base = GlassOpticsPresets.surface(dark = true)
        val border = lerpColor(base.border.copy(alpha = 1f), accent, if (tokens.neutral) 0f else 0.20f)
            .copy(alpha = base.border.alpha)
        val optics = remember(tintColor, border, blurRadius, chromaticAberration, withShadow) {
            base.copy(
                tint = tintColor,
                blurDp = (blurRadius.value * 0.58f).coerceIn(3.5f, 14f),
                dispersion = if (chromaticAberration) 0.12f else 0f,
                border = border,
                shadow = if (withShadow) 0.08f else 0f,
            )
        }
        val floor = Color(0xFF0E0E12)
        val enhanced = remember(backdrop, shape, optics) {
            Modifier.glassLens(backdrop, floor) { size ->
                val dir = (this as? DrawScope)?.layoutDirection ?: LayoutDirection.Ltr
                shapeLens(shape, size, optics, dir)
            }
        }
        return this.then(enhanced)
    }

    val density = LocalDensity.current
    val blurPx = with(density) { blurRadius.toPx() } * PANEL_SCALE
    val lensH = with(density) { refractionHeight.toPx() } * PANEL_SCALE
    val lensA = with(density) { refractionAmount.toPx() } * PANEL_SCALE

    val glass = remember(backdrop, shape, tintColor, blurPx, lensH, lensA, depthEffect, chromaticAberration, withShadow) {
        Modifier.drawBackdrop(
            backdrop = backdrop,
            shape = { shape },
            effects = {
                colorControls(saturation = 1.48f)
                blur(blurPx)
                lens(
                    refractionHeight = lensH,
                    refractionAmount = lensA,
                    depthEffect = depthEffect,
                    chromaticAberration = chromaticAberration,
                )
            },
            highlight = { LiquidPanelHighlight },
            shadow = if (withShadow) ({ LiquidPanelShadow }) else null,
            onDrawSurface = {
                drawRect(tintColor)
                drawLiquidTopSheen(alpha = 0.06f)
            },
            backdropScale = PANEL_SCALE,
        )
    }
    return this.then(glass)
}

/**
 * Interactive page-level Liquid Glass tile / button (Library folders, Search capsule,
 * Replay period switcher, primary glass CTAs) built directly after Kyant0's `LiquidButton`.
 * Samples [LocalDesktopBackgroundBackdrop] (the layer behind the page, never the page itself).
 */
@Composable
fun Modifier.desktopLiquidPageTile(
    shape: CornerBasedShape,
    onClick: (() -> Unit)? = null,
    surfaceTint: Color? = null,
): Modifier {
    val backdrop = LocalDesktopBackgroundBackdrop.current
    val active = isDesktopLiquidGlassActive() && backdrop != null
    val tintColor = surfaceTint ?: desktopGlassSurfaceTint(alpha = if (active) 0.28f else 0.68f)
    if (!active) {
        return desktopPaintedGlassFallback(shape, tintColor)
            .then(if (onClick != null) Modifier.clickable(role = Role.Button, onClick = onClick) else Modifier)
    }

    val scope = rememberCoroutineScope()
    val reduceMotion = LocalViolenceStyle.current.reduceMotion
    val press = if (!reduceMotion) remember(scope) { InteractiveHighlight(scope) } else null
    val chromatic = LocalDesktopChromaticAberration.current

    if (LocalDesktopEnhancedGlass.current) {
        val style = LocalViolenceStyle.current
        val tokens = LocalViolenceAccent.current
        val accent = if (style.enabled || style.pixelfall) Color(tokens.accent) else Color.White
        val base = GlassOpticsPresets.clear(dark = true)
        val tileTint = surfaceTint ?: lerpColor(Color(0xFF14141A), accent, if (tokens.neutral) 0f else 0.18f).copy(alpha = 0.22f)
        val border = lerpColor(Color.White, accent, if (tokens.neutral) 0f else 0.22f).copy(alpha = 0.22f)
        val optics = remember(tileTint, border, chromatic) {
            base.copy(
                tint = tileTint,
                blurDp = 1.6f,
                saturation = 1.35f,
                refraction = 42f,
                dispersion = if (chromatic) 0.18f else 0f,
                rim = 0.62f,
                topReflection = 0.16f,
                caustic = 0.06f,
                border = border,
                borderWidthDp = 0.5f,
                shadow = 0f,
            )
        }
        val floor = Color(0xFF0E0E12)
        val enhanced = remember(backdrop, shape, optics, press) {
            Modifier.glassLens(backdrop, floor) { size ->
                val dir = (this as? DrawScope)?.layoutDirection ?: LayoutDirection.Ltr
                val baseLens = shapeLens(shape, size, optics, dir)
                if (press == null) {
                    baseLens
                } else {
                    val p = press.pressProgress.coerceIn(0f, 1f)
                    if (p <= 0.001f) {
                        baseLens
                    } else {
                        val radius = size.maxDimension * 0.6f
                        baseLens.copy(
                            lightAt = press.offset,
                            lightRadius = radius,
                            light = p * 0.28f,
                            glowAt = press.offset,
                            glowRadius = radius * 0.85f,
                            glow = p * 0.6f,
                        )
                    }
                }
            }
        }
        val leanMod = if (press != null) Modifier.graphicsLayer { desktopLean(press) } else Modifier
        val baseMod = this.then(leanMod).then(enhanced)
        val clicked = if (onClick != null) {
            baseMod.clickable(
                interactionSource = null,
                indication = if (press != null) null else LocalIndication.current,
                role = Role.Button,
                onClick = onClick,
            )
        } else {
            baseMod
        }
        return if (press != null) clicked.then(press.gestureModifier) else clicked
    }

    val density = LocalDensity.current
    val blurPx = with(density) { 4.dp.toPx() } * PILL_SCALE
    val lensH = with(density) { 11.dp.toPx() } * PILL_SCALE
    val lensA = with(density) { 20.dp.toPx() } * PILL_SCALE

    val glass = remember(backdrop, shape, tintColor, blurPx, lensH, lensA, chromatic, press) {
        Modifier.drawBackdrop(
            backdrop = backdrop,
            shape = { shape },
            effects = {
                vibrancy()
                blur(blurPx)
                lens(
                    refractionHeight = lensH,
                    refractionAmount = lensA,
                    depthEffect = true,
                    chromaticAberration = chromatic,
                )
            },
            highlight = { LiquidPillHighlight },
            shadow = null,
            layerBlock = press?.let { { desktopLean(it) } },
            onDrawSurface = {
                drawRect(tintColor)
                drawLiquidTopSheen(alpha = 0.08f)
            },
            backdropScale = PILL_SCALE,
        )
    }
    val base = this.then(glass)
    val clicked = if (onClick != null) {
        base.clickable(
            interactionSource = null,
            indication = if (press != null) null else LocalIndication.current,
            role = Role.Button,
            onClick = onClick,
        )
    } else {
        base
    }
    return if (press != null) {
        clicked.then(press.modifier).then(press.gestureModifier)
    } else {
        clicked
    }
}

/**
 * Zero-capture lightweight glass for repeating cards, sidebar active pills, filter chips, and
 * hover platters. Renders the SDF directional [HighlightElement] rim + translucent fill with zero
 * offscreen backdrop recording.
 */
@Composable
fun Modifier.desktopLightweightGlass(
    shape: CornerBasedShape,
    fillColor: Color,
    highlightAlpha: Float = 0.55f,
    borderAlpha: Float = 0.16f,
): Modifier {
    if (LocalDesktopLiquidGlassEnabled.current && LocalDesktopEnhancedGlass.current) {
        return this
            .clip(shape)
            .background(fillColor, shape)
            .glassEdge(shape, dark = true)
    }
    val shapeProvider = remember(shape) { ShapeProvider { shape } }
    val useRim = LocalDesktopLiquidGlassEnabled.current && isRuntimeShaderSupported()
    val highlight = remember(highlightAlpha) {
        Highlight(
            width = 0.65.dp,
            blurRadius = 0.3.dp,
            alpha = highlightAlpha,
            style = HighlightStyle.Default,
        )
    }
    return this
        .clip(shape)
        .background(fillColor, shape)
        .then(
            if (useRim) {
                HighlightElement(shapeProvider = shapeProvider, highlight = { highlight })
            } else {
                Modifier
            },
        )
        .border(0.6.dp, Color.White.copy(alpha = borderAlpha), shape)
}

/**
 * Specular painted glass fallback used when Liquid Glass or dynamic blur is off/unsupported.
 */
@Composable
fun Modifier.desktopPaintedGlassFallback(
    shape: CornerBasedShape,
    fillColor: Color,
): Modifier {
    val tokens = LocalViolenceAccent.current
    val style = LocalViolenceStyle.current
    val rim = remember(tokens.accent, tokens.neutral, style.enabled) {
        Brush.verticalGradient(
            listOf(
                Color.White.copy(alpha = 0.24f),
                if ((style.enabled || style.pixelfall) && !tokens.neutral) {
                    Color(tokens.accent).copy(alpha = 0.18f)
                } else {
                    Color.White.copy(alpha = 0.06f)
                },
            ),
        )
    }
    return this
        .clip(shape)
        .background(fillColor, shape)
        .background(
            Brush.verticalGradient(
                listOf(
                    Color.White.copy(alpha = 0.08f),
                    Color.Transparent,
                ),
            ),
        )
        .border(0.75.dp, rim, shape)
}

private fun DrawScope.drawLiquidTopSheen(alpha: Float) {
    drawRect(
        Brush.verticalGradient(
            0f to Color.White.copy(alpha = alpha),
            0.38f to Color.Transparent,
        ),
    )
}

/** Kyant0 LiquidButton elastic swell & directional lean toward pointer drag. */
private fun GraphicsLayerScope.desktopLean(press: InteractiveHighlight) {
    val width = size.width
    val height = size.height
    if (width < 1f || height < 1f) return

    val progress = press.pressProgress
    val scale = lerp(1f, 1f + 3.5.dp.toPx() / height, progress)

    val maxOffset = size.minDimension
    val initialDerivative = 0.05f
    val offset = press.offset
    translationX = maxOffset * tanh(initialDerivative * offset.x / maxOffset)
    translationY = maxOffset * tanh(initialDerivative * offset.y / maxOffset)

    val maxDragScale = 3.5.dp.toPx() / height
    val offsetAngle = atan2(offset.y, offset.x)
    scaleX = scale + maxDragScale * abs(cos(offsetAngle) * offset.x / size.maxDimension) *
        (width / height).fastCoerceAtMost(1f)
    scaleY = scale + maxDragScale * abs(sin(offsetAngle) * offset.y / size.maxDimension) *
        (height / width).fastCoerceAtMost(1f)
}
