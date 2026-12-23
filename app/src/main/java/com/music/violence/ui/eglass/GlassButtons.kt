/*
 * Enhanced Liquid Glass: buttons.
 *
 * GlassButton, GlassActionButton and GlassButtonGroup are Compose ports of the components of the
 * same names in Liquid Glass UI (https://github.com/bilalgursen/liquid-glass),
 * Copyright (c) 2026 Bilal Abdullah Gürşen, MIT License. See NOTICE.
 *
 * The functions named like Material's (TextButton, Button, …) take the same arguments and hand
 * over to Material when Enhanced Liquid Glass is off, so a screen switches by its import alone.
 */
package com.music.violence.ui.eglass

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.ButtonColors
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ButtonElevation
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.IconButtonColors
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathMeasure
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.isSpecified
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.music.violence.ui.components.backdrop.Backdrop
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import androidx.compose.material3.Button as MaterialButton
import androidx.compose.material3.FilledTonalButton as MaterialFilledTonalButton
import androidx.compose.material3.IconButton as MaterialIconButton
import androidx.compose.material3.OutlinedButton as MaterialOutlinedButton
import androidx.compose.material3.TextButton as MaterialTextButton

enum class GlassButtonSize(val height: Dp, val horizontal: Dp, val text: Int, val icon: Dp) {
    Sm(32.dp, 16.dp, 13, 14.dp),
    Md(40.dp, 20.dp, 14, 16.dp),
    Lg(48.dp, 24.dp, 15, 18.dp),
    Xl(64.dp, 32.dp, 18, 20.dp),
}

/** The kit's accent, for controls that carry none of the app's. */
val GlassAccent = Color(0xFF3291FF)

/** Black or white, whichever reads on [on]. */
fun inkOn(on: Color): Color = if (on.luminance() > 0.5f) Color(0xFF171717) else Color.White

/**
 * The glass body under a button: pill by default, clear unless [tint] gives it a colour.
 * Everything a press does to the kit's buttons happens here.
 */
@Composable
fun GlassSurfaceButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    tint: Color? = null,
    corner: Dp? = null,
    contentColor: Color = Color.Unspecified,
    contentPadding: PaddingValues = PaddingValues(horizontal = 20.dp),
    minWidth: Dp = 58.dp,
    minHeight: Dp = 40.dp,
    interactionSource: MutableInteractionSource? = null,
    backdrop: Backdrop? = LocalGlassFloor.current,
    role: Role = Role.Button,
    arrangement: Arrangement.Horizontal = Arrangement.Center,
    touch: GlassTouchState? = null,
    content: @Composable RowScope.() -> Unit,
) {
    val interactions = interactionSource ?: remember { MutableInteractionSource() }
    val own = rememberGlassTouch(interactions)
    val state = touch ?: own
    val dark = glassIsDark()
    val floor = glassFloorColor()
    val optics = if (tint != null) GlassOpticsPresets.tinted(tint) else GlassOpticsPresets.clear(dark)
    val ink = when {
        contentColor.isSpecified -> contentColor
        tint != null -> inkOn(tint.compositeOver(floor))
        else -> glassInk()
    }
    Row(
        modifier
            .minimumInteractiveComponentSize()
            .glassTouch(state, enabled)
            .glassSwell(state)
            .glassLens(backdrop, floor) { size ->
                val lens = fillLens(size, corner?.toPx(), optics)
                lit(lens, state, dark, button = true).copy(opacity = if (enabled) 1f else 0.5f)
            }
            .clickable(interactions, indication = null, enabled = enabled, role = role, onClick = onClick)
            .defaultMinSize(minWidth = minWidth, minHeight = minHeight)
            .padding(contentPadding),
        horizontalArrangement = arrangement,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        val color = if (enabled) ink else ink.copy(alpha = 0.45f)
        CompositionLocalProvider(
            LocalContentColor provides color,
            LocalTextStyle provides MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
        ) {
            content()
        }
    }
}

/** The kit's GlassButton: a label, an optional icon, clear or tinted. */
@Composable
fun GlassButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    tint: Color? = null,
    size: GlassButtonSize = GlassButtonSize.Md,
    contentColor: Color = Color.Unspecified,
    backdrop: Backdrop? = LocalGlassFloor.current,
    icon: (@Composable () -> Unit)? = null,
) {
    GlassSurfaceButton(
        onClick = onClick,
        modifier = modifier,
        enabled = enabled,
        tint = tint,
        contentColor = contentColor,
        contentPadding = PaddingValues(horizontal = size.horizontal),
        minHeight = size.height,
        backdrop = backdrop,
    ) {
        if (icon != null) {
            Box(Modifier.size(size.icon), contentAlignment = Alignment.Center) { icon() }
            Spacer(Modifier.width(8.dp))
        }
        // A label that changes comes in over the one that leaves.
        AnimatedContent(text, transitionSpec = { fadeIn(tween(260)) togetherWith fadeOut(tween(120)) }, label = "label") {
            Text(it, fontSize = size.text.sp, maxLines = 1)
        }
    }
}

/* ------------------------------------------------------------------ Material's names ---- */

@Composable
fun TextButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    shape: Shape = ButtonDefaults.textShape,
    colors: ButtonColors = ButtonDefaults.textButtonColors(),
    elevation: ButtonElevation? = null,
    border: BorderStroke? = null,
    contentPadding: PaddingValues = ButtonDefaults.TextButtonContentPadding,
    interactionSource: MutableInteractionSource? = null,
    content: @Composable RowScope.() -> Unit,
) {
    if (!enhancedGlass()) {
        MaterialTextButton(onClick, modifier, enabled, shape, colors, elevation, border, contentPadding, interactionSource, content)
        return
    }
    // A text button's colour says what it does (accent, error); on glass the label keeps it.
    GlassSurfaceButton(
        onClick = onClick,
        modifier = modifier,
        enabled = enabled,
        contentColor = colors.contentColor.takeIf { it.isSpecified } ?: Color.Unspecified,
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
        minHeight = 36.dp,
        interactionSource = interactionSource,
        content = content,
    )
}

@Composable
fun Button(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    shape: Shape = ButtonDefaults.shape,
    colors: ButtonColors = ButtonDefaults.buttonColors(),
    elevation: ButtonElevation? = ButtonDefaults.buttonElevation(),
    border: BorderStroke? = null,
    contentPadding: PaddingValues = ButtonDefaults.ContentPadding,
    interactionSource: MutableInteractionSource? = null,
    content: @Composable RowScope.() -> Unit,
) {
    if (!enhancedGlass()) {
        MaterialButton(onClick, modifier, enabled, shape, colors, elevation, border, contentPadding, interactionSource, content)
        return
    }
    GlassSurfaceButton(
        onClick = onClick,
        modifier = modifier,
        enabled = enabled,
        tint = colors.containerColor.takeIf { it.isSpecified && it.alpha > 0.05f },
        contentColor = colors.contentColor,
        contentPadding = contentPadding,
        interactionSource = interactionSource,
        content = content,
    )
}

@Composable
fun FilledTonalButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    shape: Shape = ButtonDefaults.filledTonalShape,
    colors: ButtonColors = ButtonDefaults.filledTonalButtonColors(),
    elevation: ButtonElevation? = ButtonDefaults.filledTonalButtonElevation(),
    border: BorderStroke? = null,
    contentPadding: PaddingValues = ButtonDefaults.ContentPadding,
    interactionSource: MutableInteractionSource? = null,
    content: @Composable RowScope.() -> Unit,
) {
    if (!enhancedGlass()) {
        MaterialFilledTonalButton(onClick, modifier, enabled, shape, colors, elevation, border, contentPadding, interactionSource, content)
        return
    }
    GlassSurfaceButton(
        onClick = onClick,
        modifier = modifier,
        enabled = enabled,
        tint = colors.containerColor.takeIf { it.isSpecified && it.alpha > 0.05f }?.copy(alpha = 0.85f),
        contentColor = colors.contentColor,
        contentPadding = contentPadding,
        interactionSource = interactionSource,
        content = content,
    )
}

@Composable
fun OutlinedButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    shape: Shape = ButtonDefaults.outlinedShape,
    colors: ButtonColors = ButtonDefaults.outlinedButtonColors(),
    elevation: ButtonElevation? = null,
    border: BorderStroke? = ButtonDefaults.outlinedButtonBorder(enabled),
    contentPadding: PaddingValues = ButtonDefaults.ContentPadding,
    interactionSource: MutableInteractionSource? = null,
    content: @Composable RowScope.() -> Unit,
) {
    if (!enhancedGlass()) {
        MaterialOutlinedButton(onClick, modifier, enabled, shape, colors, elevation, border, contentPadding, interactionSource, content)
        return
    }
    GlassSurfaceButton(
        onClick = onClick,
        modifier = modifier,
        enabled = enabled,
        contentColor = colors.contentColor,
        contentPadding = contentPadding,
        interactionSource = interactionSource,
        content = content,
    )
}

/**
 * Material's IconButton. At rest it is the bare icon, as before; under a finger a drop of glass
 * rises round it, swells, takes the light, and goes again.
 */
@Composable
fun IconButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    colors: IconButtonColors = IconButtonDefaults.iconButtonColors(),
    interactionSource: MutableInteractionSource? = null,
    content: @Composable () -> Unit,
) {
    if (!enhancedGlass()) {
        MaterialIconButton(onClick, modifier, enabled, colors, interactionSource, content)
        return
    }
    val interactions = interactionSource ?: remember { MutableInteractionSource() }
    val state = rememberGlassTouch(interactions)
    val dark = glassIsDark()
    val floor = glassFloorColor()
    val ambient = LocalContentColor.current
    val container = if (enabled) colors.containerColor else colors.disabledContainerColor
    val ink = (if (enabled) colors.contentColor else colors.disabledContentColor).takeIf { it.isSpecified } ?: ambient
    val filled = container.isSpecified && container.alpha > 0.02f
    Box(
        modifier
            .minimumInteractiveComponentSize()
            .size(40.dp)
            .glassTouch(state, enabled)
            .glassSwell(state, amount = 1.6f)
            .glassLens(null, floor) { size ->
                val shown = if (filled) 1f else state.press.value.coerceIn(0f, 1f)
                if (shown <= 0.01f) {
                    null
                } else {
                    val optics = if (filled) GlassOpticsPresets.tinted(container) else GlassOpticsPresets.clear(dark)
                    lit(fillLens(size, null, optics), state, dark, button = true).copy(opacity = shown)
                }
            }
            .clickable(interactions, indication = null, enabled = enabled, role = Role.Button, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        CompositionLocalProvider(LocalContentColor provides ink, content = content)
    }
}

/* ------------------------------------------------------------------ Action button ---- */

enum class GlassActionState { Idle, Pending, Success, Error }

/**
 * The kit's Action Button: the arrow is a droplet of its own beside the pill, pressing melts the
 * two together, and while [action] runs the label says so with a spinner; then a check draws itself
 * and the glass swells, or the error label shows and the droplet splits off again. [action] returns
 * whether it worked.
 */
@Composable
fun GlassActionButton(
    text: String,
    action: suspend () -> Boolean,
    modifier: Modifier = Modifier,
    pendingText: String = text,
    successText: String = text,
    errorText: String = text,
    enabled: Boolean = true,
    tint: Color? = MaterialTheme.colorScheme.primary,
    size: GlassButtonSize = GlassButtonSize.Lg,
    resetAfterMillis: Long = 1800,
    onState: (GlassActionState) -> Unit = {},
) {
    var state by remember { mutableStateOf(GlassActionState.Idle) }
    val scope = rememberCoroutineScope()
    val interactions = remember { MutableInteractionSource() }
    val touch = rememberGlassTouch(interactions)
    val dark = glassIsDark()
    val floor = glassFloorColor()
    val optics = if (tint != null) GlassOpticsPresets.tinted(tint) else GlassOpticsPresets.clear(dark)
    val ink = if (tint != null) inkOn(tint.compositeOver(floor)) else glassInk()
    val reduce = reducedGlassMotion()

    // The droplet is out at rest and after an error; a press or the work melts it into the pill.
    val out = state == GlassActionState.Error || state == GlassActionState.Idle && !touch.held
    val apart = rememberGlassSpring(if (out) 1f else 0f, if (out) GlassSprings.dropletOut else GlassSprings.dropletIn)
    val check = rememberGlassSpring(if (state == GlassActionState.Success) 1f else 0f, SpringSpec(13f, 1f))
    LaunchedEffect(state) {
        onState(state)
        if (state == GlassActionState.Success) {
            touch.pulse()
        }
        if ((state == GlassActionState.Success || state == GlassActionState.Error) && resetAfterMillis > 0) {
            delay(resetAfterMillis)
            state = GlassActionState.Idle
        }
    }

    val height = size.height
    val gap = height * 0.25f
    Row(
        modifier
            .minimumInteractiveComponentSize()
            .glassTouch(touch, enabled)
            .glassSwell(touch)
            .glassLens(null, floor) { node ->
                val h = height.toPx()
                val pill = Rect(Offset.Zero, Size((node.width - h - gap.toPx()).coerceAtLeast(h), node.height))
                val travel = apart.value
                // The droplet rides from inside the pill's right end out to the node's right edge.
                val inside = pill.right - h / 2f
                val outside = node.width - h / 2f
                val x = lerp(inside, outside, travel)
                val lens = Lens(
                    body = pill,
                    radii = radii(pill.height / 2f),
                    optics = optics,
                    droplets = listOf(Droplet(Offset(x - pill.center.x, 0f), h / 2f * lerp(0.7f, 1f, travel.coerceIn(0f, 1f)), h * 0.26f)),
                    pad = h * 0.6f,
                )
                lit(lens, touch, dark, button = true).copy(opacity = if (enabled) 1f else 0.5f)
            }
            .clickable(interactions, indication = null, enabled = enabled && state != GlassActionState.Pending, role = Role.Button) {
                if (state == GlassActionState.Success) return@clickable
                state = GlassActionState.Pending
                scope.launch {
                    state = try {
                        if (action()) GlassActionState.Success else GlassActionState.Error
                    } catch (e: CancellationException) {
                        throw e
                    } catch (_: Exception) {
                        GlassActionState.Error
                    }
                }
            }
            .semantics { liveRegion = LiveRegionMode.Polite }
            .height(height),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        CompositionLocalProvider(LocalContentColor provides ink) {
            Row(
                Modifier.padding(horizontal = size.horizontal).defaultMinSize(minWidth = 64.dp),
                horizontalArrangement = Arrangement.Center,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                AnimatedContent(
                    state,
                    transitionSpec = { fadeIn(tween(if (reduce) 0 else 280)) togetherWith fadeOut(tween(if (reduce) 0 else 120)) },
                    contentAlignment = Alignment.Center,
                    label = "action",
                ) { shown ->
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        if (shown == GlassActionState.Pending) {
                            CircularProgressIndicator(Modifier.size(size.icon), color = ink, strokeWidth = 2.dp)
                            Spacer(Modifier.width(8.dp))
                        }
                        Text(
                            when (shown) {
                                GlassActionState.Idle -> text
                                GlassActionState.Pending -> pendingText
                                GlassActionState.Success -> successText
                                GlassActionState.Error -> errorText
                            },
                            fontSize = size.text.sp,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1,
                        )
                    }
                }
            }
            Spacer(Modifier.width(gap))
            Box(
                Modifier
                    .size(height)
                    .graphicsLayer { translationX = -(gap.toPx() + height.toPx() / 2f) * (1f - apart.value).coerceIn(0f, 1f) * 0.4f },
                contentAlignment = Alignment.Center,
            ) {
                Canvas(
                    Modifier.size(size.icon).graphicsLayer {
                        alpha = if (state == GlassActionState.Success) 1f else apart.value.coerceIn(0f, 1f)
                    },
                ) {
                    if (state == GlassActionState.Success) drawDrawnCheck(ink, check.value) else drawArrow(ink)
                }
            }
        }
    }
}

private fun androidx.compose.ui.graphics.drawscope.DrawScope.drawArrow(color: Color) {
    val w = size.width
    val path = Path().apply {
        moveTo(w * 0.18f, w * 0.5f)
        lineTo(w * 0.82f, w * 0.5f)
        moveTo(w * 0.55f, w * 0.23f)
        lineTo(w * 0.82f, w * 0.5f)
        lineTo(w * 0.55f, w * 0.77f)
    }
    drawPath(path, color, style = Stroke(w * 0.13f, cap = StrokeCap.Round, join = StrokeJoin.Round))
}

/** A check that draws itself: [progress] 0..1 along its stroke. */
internal fun androidx.compose.ui.graphics.drawscope.DrawScope.drawDrawnCheck(color: Color, progress: Float, width: Float = size.width * 0.14f) {
    if (progress <= 0.01f) return
    val w = size.width
    val full = Path().apply {
        moveTo(w * 0.23f, w * 0.52f)
        lineTo(w * 0.42f, w * 0.70f)
        lineTo(w * 0.79f, w * 0.30f)
    }
    val measure = PathMeasure()
    measure.setPath(full, false)
    val part = Path()
    measure.getSegment(0f, measure.length * progress.coerceIn(0f, 1f), part, true)
    drawPath(part, color, style = Stroke(width, cap = StrokeCap.Round, join = StrokeJoin.Round))
}

/* ------------------------------------------------------------------ Button group ---- */

/** One button of a [GlassButtonGroup]. */
class GlassGroupItem(
    val onClick: () -> Unit,
    val enabled: Boolean = true,
    val weight: Float = 1f,
    val content: @Composable RowScope.() -> Unit,
)

/**
 * The kit's Button Group: several buttons sharing one body of glass, split by hairlines. A press
 * anywhere swells the whole body; the light stays under the finger.
 */
@Composable
fun GlassButtonGroup(
    items: List<GlassGroupItem>,
    modifier: Modifier = Modifier,
    tint: Color? = null,
    height: Dp = 48.dp,
    fill: Boolean = false,
    backdrop: Backdrop? = LocalGlassFloor.current,
) {
    val dark = glassIsDark()
    val floor = glassFloorColor()
    val optics = if (tint != null) GlassOpticsPresets.tinted(tint) else GlassOpticsPresets.clear(dark)
    val ink = if (tint != null) inkOn(tint.compositeOver(floor)) else glassInk()
    val state = rememberGlassTouch(null)
    Row(
        modifier
            .glassTouch(state)
            .glassSwell(state)
            .glassLens(backdrop, floor) { size -> lit(fillLens(size, null, optics), state, dark, button = true) }
            .height(height),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        items.forEachIndexed { index, item ->
            if (index > 0) {
                Canvas(Modifier.width(1.dp).height(height * 0.46f)) { drawRect(ink.copy(alpha = 0.18f)) }
            }
            Row(
                (if (fill) Modifier.weight(item.weight) else Modifier)
                    .height(height)
                    .clickable(remember { MutableInteractionSource() }, indication = null, enabled = item.enabled, role = Role.Button, onClick = item.onClick)
                    .defaultMinSize(minWidth = height)
                    .padding(horizontal = 16.dp),
                horizontalArrangement = Arrangement.Center,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                CompositionLocalProvider(
                    LocalContentColor provides if (item.enabled) ink else ink.copy(alpha = 0.45f),
                    LocalTextStyle provides MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
                ) {
                    item.content(this)
                }
            }
        }
    }
}
