/*
 * Enhanced Liquid Glass: what opens out of a button.
 *
 * GlassSelect and the dropdown menu (one body of glass that buds out of its button and holds on by
 * a neck), GlassPopover (the button unfolds into the surface) and GlassMenu (the button grows into
 * its menu) are Compose ports of Liquid Glass UI (https://github.com/bilalgursen/liquid-glass),
 * Copyright (c) 2026 Bilal Abdullah Gürşen, MIT License. See NOTICE.
 */
package com.music.violence.ui.eglass

import androidx.compose.ui.platform.LocalView
import android.view.View
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.MenuDefaults
import androidx.compose.material3.MenuItemColors
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalContext
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.currentCompositionLocalContext
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.isTraversalGroup
import androidx.compose.ui.semantics.paneTitle
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.DpOffset
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import com.music.violence.ui.components.backdrop.Backdrop
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.roundToInt
import androidx.compose.material3.DropdownMenu as MaterialDropdownMenu
import androidx.compose.material3.DropdownMenuItem as MaterialDropdownMenuItem

/* ------------------------------------------------------------------ The stage ---- */

/** One window's floating layer: popups and toasts are drawn here, above its content. */
@Stable
class GlassStageState {
    /** What the floating glass in this window frosts and bends. */
    var backdrop by mutableStateOf<Backdrop?>(null)

    /** The view of the window the stage is in. */
    internal var host: View? = null

    /** A stage that floats toasts over a dialog or sheet: only as tall as they are. */
    internal var floating = false
    internal val popups = mutableStateListOf<GlassPortal>()
}

internal class GlassPortal(locals: CompositionLocalContext, content: @Composable () -> Unit) {
    var locals by mutableStateOf(locals)
    var content by mutableStateOf(content)
}

val LocalGlassStage = staticCompositionLocalOf<GlassStageState?> { null }

/**
 * Wraps the content of a window (the app, or a full-screen dialog) so that glass can open over it.
 * [backdrop] is what that floating glass samples; it must not contain the stage itself.
 */
@Composable
fun GlassStage(backdrop: Backdrop?, modifier: Modifier = Modifier, content: @Composable () -> Unit) {
    // Composed the same way whether Enhanced Liquid Glass is on or off: switching it must not
    // throw away what the window holds.
    val enhanced = enhancedGlass()
    val stage = remember { GlassStageState() }
    stage.backdrop = backdrop
    stage.host = LocalView.current
    Box(modifier, propagateMinConstraints = true) {
        CompositionLocalProvider(LocalGlassStage provides if (enhanced) stage else null) {
            GlassGather(stage) { content() }
        }
        // Over the content without having any say in its size.
        Box(Modifier.matchParentSize()) {
            stage.popups.forEach { portal ->
                key(portal) {
                    CompositionLocalProvider(portal.locals) { portal.content() }
                }
            }
            // Registered either way: the sweep that turns the app to glass needs a stage to cross.
            GlassToastLayer(stage)
        }
    }
}

/**
 * The stage of the window this is composed in. A dialog or sheet that has none of its own still
 * inherits the app's, and a popup put there would open behind it.
 */
@Composable
internal fun glassStageHere(): GlassStageState? {
    val stage = LocalGlassStage.current ?: return null
    val here = LocalView.current.rootView
    return stage.takeIf { it.host?.rootView === here }
}

/**
 * What glass drawn in this window should frost: the window's own stage backdrop (the player's still
 * or live picture, for the player's window) rather than the app's page, which the player covers.
 * [fallback] where the window has no stage of its own.
 */
@Composable
internal fun glassWindowBackdrop(fallback: Backdrop): Backdrop? {
    val stage = glassStageHere() ?: return fallback
    return stage.backdrop
}

/** Composes [content] up in the window's stage, with the caller's composition locals. */
@Composable
internal fun GlassPortalContent(stage: GlassStageState, content: @Composable () -> Unit) {
    val locals = currentCompositionLocalContext
    val latest by rememberUpdatedState(content)
    val portal = remember(stage) { GlassPortal(locals) { latest() } }
    SideEffect { portal.locals = locals }
    DisposableEffect(stage) {
        stage.popups.add(portal)
        onDispose { stage.popups.remove(portal) }
    }
}

/* ------------------------------------------------------------------ The popup ---- */

enum class GlassPopupMotion { Gooey, Morph, Grow }

/** Where a popup comes out of: the button's rectangle in its window. */
@Stable
class GlassAnchor {
    var bounds by mutableStateOf<Rect?>(null)
        internal set

    internal fun read(coordinates: LayoutCoordinates?) {
        if (coordinates == null || !coordinates.isAttached) return
        val at = coordinates.positionInRoot()
        bounds = Rect(at, Size(coordinates.size.width.toFloat(), coordinates.size.height.toFloat()))
    }
}

@Composable
fun rememberGlassAnchor(): GlassAnchor = remember { GlassAnchor() }

fun Modifier.glassAnchor(anchor: GlassAnchor): Modifier = onGloballyPositioned { anchor.read(it) }

/** The rectangle of the panel and of its button, both in the panel's own coordinates. */
private class PopupPlace {
    var from by mutableStateOf(Rect.Zero)
    var alignEnd = false
    var below = true
}

private class PopupFrame(val body: Rect, val radius: Float, val blob: Blob?, val opacity: Float)

private fun Density.popupFrame(motion: GlassPopupMotion, place: PopupPlace, size: Size, p: Float, q: Float): PopupFrame {
    val from = place.from
    val to = Rect(Offset.Zero, size)
    val fromRadius = min(from.width, from.height) / 2f
    val toRadius = 24.dp.toPx()
    val t = p.coerceIn(0f, 1.2f)
    val opacity = smoothstep(0.02f, 0.18f, t)
    fun mix(a: Rect, b: Rect, x: Float, y: Float) = Rect(lerp(a.left, b.left, x), lerp(a.top, b.top, y), lerp(a.right, b.right, x), lerp(a.bottom, b.bottom, y))
    return when (motion) {
        GlassPopupMotion.Gooey -> {
            val body = mix(from, to, t, t)
            val neck = smoothstep(0.02f, 0.25f, t) * (1f - smoothstep(0.25f, 0.85f, t))
            val blob = if (neck > 0.01f) {
                Blob(from.center - body.center, Size(from.width / 2f, from.height / 2f), fromRadius, (36.dp.toPx() * neck).coerceAtLeast(1f))
            } else {
                null
            }
            PopupFrame(body, lerp(fromRadius, toRadius, t.coerceAtMost(1f)), blob, opacity)
        }

        GlassPopupMotion.Morph -> {
            val grown = q.coerceIn(0f, 1.2f)
            val centre = Offset(lerp(from.center.x, to.center.x, t), lerp(from.center.y, to.center.y, t))
            val w = lerp(from.width, to.width, grown)
            val h = lerp(from.height, to.height, grown)
            PopupFrame(
                Rect(centre.x - w / 2f, centre.y - h / 2f, centre.x + w / 2f, centre.y + h / 2f),
                lerp(fromRadius, toRadius, grown.coerceIn(0f, 1f)),
                null,
                opacity,
            )
        }

        GlassPopupMotion.Grow -> {
            // The width leads the height, so the outline pours towards where the menu lies.
            val wide = t.pow(1f / 1.6f)
            val tall = t.pow(1.4f)
            val w = lerp(from.width, to.width, wide)
            val h = lerp(from.height, to.height, tall)
            val left = if (place.alignEnd) lerp(from.right, to.right, t) - w else lerp(from.left, to.left, t)
            val top = if (place.below) lerp(from.top, to.top, t) else lerp(from.bottom, to.bottom, t) - h
            PopupFrame(Rect(left, top, left + w, top + h), lerp(fromRadius, toRadius, smoothstep(0.35f, 0.8f, t)), null, opacity)
        }
    }
}

/**
 * A pane of glass that comes out of [anchor] while [expanded], and goes back into it. In a window
 * without a [GlassStage] of its own it is Material's menu instead.
 */
@Composable
fun GlassPopup(
    expanded: Boolean,
    onDismissRequest: () -> Unit,
    anchor: GlassAnchor,
    motion: GlassPopupMotion = GlassPopupMotion.Gooey,
    matchWidth: Boolean = false,
    offset: DpOffset = DpOffset.Zero,
    title: String = "",
    content: @Composable ColumnScope.() -> Unit,
) {
    val stage = glassStageHere()
    if (stage == null) {
        MaterialDropdownMenu(expanded, onDismissRequest, offset = offset, content = content)
        return
    }
    var mounted by remember { mutableStateOf(false) }
    if (expanded && !mounted) mounted = true
    if (!mounted) return
    GlassPortalContent(stage) {
        PopupPanel(expanded, onDismissRequest, { mounted = false }, anchor, stage, motion, matchWidth, offset, title, content)
    }
}

@Composable
private fun PopupPanel(
    expanded: Boolean,
    onDismissRequest: () -> Unit,
    onClosed: () -> Unit,
    anchor: GlassAnchor,
    stage: GlassStageState,
    motion: GlassPopupMotion,
    matchWidth: Boolean,
    offset: DpOffset,
    title: String,
    content: @Composable ColumnScope.() -> Unit,
) {
    val reduce = reducedGlassMotion()
    val travel = remember { GlassSpring(0f) }
    val morphSize = remember { GlassSpring(0f) }
    LaunchedEffect(expanded, reduce) {
        val target = if (expanded) 1f else 0f
        if (reduce) {
            travel.snap(target)
            morphSize.snap(target)
        } else {
            val main = when {
                motion == GlassPopupMotion.Gooey -> SpringSpec(if (expanded) 14f else 24f, 1f)
                motion == GlassPopupMotion.Morph -> SpringSpec(if (expanded) 22f else 16f, 1f)
                expanded -> SpringSpec((2 * PI / 0.48).toFloat(), 0.82f)
                else -> SpringSpec((2 * PI / 0.34).toFloat(), 0.9f)
            }
            val cross = if (expanded) SpringSpec(16f, 0.58f) else SpringSpec(16f, 1f)
            runFrames { dt ->
                val a = travel.step(target, main, dt)
                val b = morphSize.step(target, cross, dt)
                // Nothing left to see of a closing popup well before its springs rest.
                if (!expanded && travel.value < 0.02f) false else a || b
            }
        }
        if (!expanded) onClosed()
    }
    BackHandler(enabled = expanded, onBack = onDismissRequest)

    val dark = glassIsDark()
    val floor = MaterialTheme.colorScheme.background
    val backdrop = stage.backdrop
    val base = GlassOpticsPresets.surface(dark)
    val optics = base.copy(
        tint = if (backdrop == null) base.tint.copy(alpha = 0.96f) else base.tint,
        shadow = 0.12f,
        rim = 0.2f,
    )
    val place = remember { PopupPlace() }
    val container = remember { GlassAnchor() }
    val dismiss by rememberUpdatedState(onDismissRequest)

    Box(
        Modifier
            .fillMaxSize()
            .then(if (expanded) Modifier.pointerInput(Unit) { detectTapGestures { dismiss() } } else Modifier),
    ) {
        Box(Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.safeDrawing).glassAnchor(container)) {
            Layout(
                content = {
                    Box(
                        Modifier
                            .semantics {
                                paneTitle = title
                                isTraversalGroup = true
                            }
                            // A press on the pane is not a press outside it.
                            .pointerInput(Unit) { detectTapGestures { } }
                            .glassLens(backdrop, floor) { node ->
                                val f = popupFrame(motion, place, node, travel.value, morphSize.value)
                                val reach = max(
                                    max(abs(place.from.left), abs(place.from.right - node.width)),
                                    max(abs(place.from.top), abs(place.from.bottom - node.height)),
                                )
                                Lens(
                                    body = f.body,
                                    radii = radii(f.radius),
                                    optics = optics,
                                    blob = f.blob,
                                    shadingHeight = 80.dp.toPx(),
                                    opacity = f.opacity,
                                    pad = reach.coerceAtMost(240.dp.toPx()) + 40.dp.toPx(),
                                )
                            }
                            .drawWithContent {
                                val f = popupFrame(motion, place, this.size, travel.value, morphSize.value)
                                val path = Path().apply { addRoundRect(RoundRect(f.body, CornerRadius(f.radius))) }
                                clipPath(path) { this@drawWithContent.drawContent() }
                            },
                    ) {
                        val progress = if (motion == GlassPopupMotion.Morph) morphSize.value else travel.value
                        val shown = smoothstep(0.35f, 0.92f, progress)
                        Column(
                            Modifier
                                .graphicsLayer {
                                    val f = popupFrame(motion, place, this.size, travel.value, morphSize.value)
                                    transformOrigin = TransformOrigin(0f, 0f)
                                    scaleX = (f.body.width / this.size.width.coerceAtLeast(1f)).coerceAtLeast(0.01f)
                                    scaleY = (f.body.height / this.size.height.coerceAtLeast(1f)).coerceAtLeast(0.01f)
                                    translationX = f.body.left
                                    translationY = f.body.top
                                    alpha = shown
                                }
                                .then(if (shown < 0.98f) Modifier.blur(4.dp * (1f - shown)) else Modifier)
                                .width(IntrinsicSize.Max)
                                .verticalScroll(rememberScrollState())
                                .padding(vertical = 8.dp),
                        ) {
                            CompositionLocalProvider(LocalContentColor provides glassInk(), LocalGlassFloorColor provides floor) {
                                content()
                            }
                        }
                    }
                },
            ) { measurables, constraints ->
                val margin = 12.dp.roundToPx()
                val gap = 8.dp.roundToPx()
                val origin = container.bounds?.topLeft ?: Offset.Zero
                val button = anchor.bounds?.translate(-origin) ?: Rect(margin.toFloat(), margin.toFloat(), margin + 1f, margin + 1f)
                val widest = (constraints.maxWidth - margin * 2).coerceAtLeast(1)
                val least = max(if (matchWidth) button.width.roundToInt() else 0, 180.dp.roundToPx()).coerceAtMost(widest)
                val most = max(least, 320.dp.roundToPx().coerceAtMost(widest))
                val placeable = measurables.first().measure(
                    Constraints(minWidth = least, maxWidth = most, maxHeight = (constraints.maxHeight * 0.72f).roundToInt()),
                )
                val alignEnd = button.center.x > constraints.maxWidth / 2f
                val wantX = (if (alignEnd) button.right - placeable.width else button.left) + offset.x.toPx()
                val x = wantX.roundToInt().coerceIn(margin, (constraints.maxWidth - margin - placeable.width).coerceAtLeast(margin))
                val below = button.bottom + gap + placeable.height <= constraints.maxHeight - margin ||
                    button.center.y < constraints.maxHeight / 2f
                val wantY = (if (below) button.bottom + gap else button.top - gap - placeable.height) + offset.y.toPx()
                val y = wantY.roundToInt().coerceIn(margin, (constraints.maxHeight - margin - placeable.height).coerceAtLeast(margin))
                place.alignEnd = alignEnd
                place.below = below
                place.from = button.translate(Offset(-x.toFloat(), -y.toFloat()))
                layout(constraints.maxWidth, constraints.maxHeight) { placeable.place(IntOffset(x, y)) }
            }
        }
    }
}

/* ------------------------------------------------------------------ Rows ---- */

/** One line of a menu, a select or a popover. */
@Composable
fun GlassMenuRow(
    text: @Composable () -> Unit,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    selected: Boolean = false,
    destructive: Boolean = false,
    leadingIcon: (@Composable () -> Unit)? = null,
    trailingIcon: (@Composable () -> Unit)? = null,
    interactionSource: MutableInteractionSource? = null,
) {
    val ink = when {
        destructive -> MaterialTheme.colorScheme.error
        else -> glassInk()
    }.copy(alpha = if (enabled) 1f else 0.4f)
    Row(
        modifier
            .fillMaxWidth()
            .clickable(
                interactionSource = interactionSource ?: remember { MutableInteractionSource() },
                indication = GlassPressLight(glassIsDark()),
                enabled = enabled,
                role = Role.Button,
                onClick = onClick,
            )
            .heightIn(min = 46.dp)
            .padding(horizontal = 18.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        CompositionLocalProvider(
            LocalContentColor provides ink,
            LocalTextStyle provides MaterialTheme.typography.bodyLarge.copy(fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal),
        ) {
            if (leadingIcon != null) {
                Box(Modifier.size(22.dp), contentAlignment = Alignment.Center) { leadingIcon() }
                Spacer(Modifier.width(12.dp))
            }
            Box(Modifier.weight(1f)) { text() }
            if (trailingIcon != null) {
                Spacer(Modifier.width(12.dp))
                Box(Modifier.size(22.dp), contentAlignment = Alignment.Center) { trailingIcon() }
            } else if (selected) {
                Spacer(Modifier.width(12.dp))
                androidx.compose.foundation.Canvas(Modifier.size(18.dp)) { drawDrawnCheck(ink, 1f) }
            }
        }
    }
}

@Composable
fun GlassMenuSeparator() {
    val ink = glassInk()
    androidx.compose.foundation.Canvas(Modifier.fillMaxWidth().padding(vertical = 4.dp, horizontal = 18.dp).heightIn(min = 1.dp)) {
        drawLine(ink.copy(alpha = 0.12f), Offset.Zero, Offset(this.size.width, 0f), 1.dp.toPx())
    }
}

/* ------------------------------------------------------------------ Dropdown menu, by Material's name ---- */

@Composable
fun DropdownMenu(
    expanded: Boolean,
    onDismissRequest: () -> Unit,
    modifier: Modifier = Modifier,
    offset: DpOffset = DpOffset(0.dp, 0.dp),
    content: @Composable ColumnScope.() -> Unit,
) {
    if (!enhancedGlass() || glassStageHere() == null) {
        MaterialDropdownMenu(expanded, onDismissRequest, modifier = modifier, offset = offset, content = content)
        return
    }
    val anchor = rememberGlassAnchor()
    var seen by remember { mutableStateOf(false) }
    if (expanded) seen = true
    if (!seen) return
    // Like Material's, the menu comes out of whatever it was declared in.
    Box(Modifier.onGloballyPositioned { anchor.read(it.parentLayoutCoordinates) })
    GlassPopup(expanded, onDismissRequest, anchor, GlassPopupMotion.Gooey, offset = offset, content = content)
}

@Composable
fun DropdownMenuItem(
    text: @Composable () -> Unit,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    leadingIcon: (@Composable () -> Unit)? = null,
    trailingIcon: (@Composable () -> Unit)? = null,
    enabled: Boolean = true,
    colors: MenuItemColors = MenuDefaults.itemColors(),
    contentPadding: PaddingValues = MenuDefaults.DropdownMenuItemContentPadding,
    interactionSource: MutableInteractionSource? = null,
) {
    if (!enhancedGlass() || glassStageHere() == null) {
        MaterialDropdownMenuItem(text, onClick, modifier, leadingIcon, trailingIcon, enabled, colors, contentPadding, interactionSource)
        return
    }
    GlassMenuRow(
        text = text,
        onClick = onClick,
        modifier = modifier,
        enabled = enabled,
        leadingIcon = leadingIcon,
        trailingIcon = trailingIcon,
        interactionSource = interactionSource,
    )
}

/* ------------------------------------------------------------------ Select ---- */

/** The kit's Select: a button showing the choice; its list buds out of the whole of it. */
@Composable
fun GlassSelect(
    options: List<String>,
    selectedIndex: Int,
    onSelect: (Int) -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    label: String = "",
) {
    var open by remember { mutableStateOf(false) }
    val anchor = rememberGlassAnchor()
    val turn = rememberGlassSpring(if (open) 1f else 0f, SpringSpec(18f, 0.8f))
    GlassSurfaceButton(
        onClick = { open = true },
        modifier = modifier.glassAnchor(anchor),
        enabled = enabled,
        minHeight = 36.dp,
        contentPadding = PaddingValues(horizontal = 14.dp),
    ) {
        Text(options.getOrNull(selectedIndex).orEmpty(), maxLines = 1)
        Spacer(Modifier.width(8.dp))
        val ink = LocalContentColor.current
        androidx.compose.foundation.Canvas(Modifier.size(12.dp).graphicsLayer { rotationZ = 180f * turn.value }) {
            val w = this.size.width
            val chevron = Path().apply {
                moveTo(w * 0.15f, w * 0.35f)
                lineTo(w * 0.5f, w * 0.68f)
                lineTo(w * 0.85f, w * 0.35f)
            }
            drawPath(chevron, ink, style = Stroke(1.8.dp.toPx(), cap = StrokeCap.Round))
        }
    }
    GlassPopup(open, { open = false }, anchor, GlassPopupMotion.Gooey, matchWidth = true, title = label) {
        options.forEachIndexed { index, option ->
            GlassMenuRow(
                text = { Text(option) },
                onClick = {
                    open = false
                    onSelect(index)
                },
                selected = index == selectedIndex,
            )
        }
    }
}

/* ------------------------------------------------------------------ Popover ---- */

/**
 * The kit's Popover: [trigger] unfolds into a small surface right where it is. The trigger is
 * handed the function that opens it.
 */
@Composable
fun GlassPopover(
    trigger: @Composable (open: () -> Unit) -> Unit,
    modifier: Modifier = Modifier,
    title: String = "",
    content: @Composable ColumnScope.(close: () -> Unit) -> Unit,
) {
    var open by remember { mutableStateOf(false) }
    val anchor = rememberGlassAnchor()
    Box(modifier.glassAnchor(anchor)) { trigger { open = true } }
    GlassPopup(open, { open = false }, anchor, GlassPopupMotion.Morph, title = title) {
        if (title.isNotEmpty()) {
            Text(title, Modifier.padding(horizontal = 18.dp, vertical = 8.dp), style = MaterialTheme.typography.titleSmall)
        }
        content { open = false }
    }
}

/* ------------------------------------------------------------------ Menu ---- */

class GlassMenuEntry(
    val label: String,
    val onClick: () -> Unit,
    val icon: (@Composable () -> Unit)? = null,
    val checked: Boolean = false,
    val destructive: Boolean = false,
    val enabled: Boolean = true,
    val separatorBefore: Boolean = false,
)

/** The kit's Menu: the button's own glass grows into the list. */
@Composable
fun GlassMenu(
    entries: List<GlassMenuEntry>,
    trigger: @Composable (open: () -> Unit) -> Unit,
    modifier: Modifier = Modifier,
    title: String = "",
) {
    var open by remember { mutableStateOf(false) }
    val anchor = rememberGlassAnchor()
    Box(modifier.glassAnchor(anchor)) { trigger { open = true } }
    GlassPopup(open, { open = false }, anchor, GlassPopupMotion.Grow, title = title) {
        entries.forEach { entry ->
            if (entry.separatorBefore) GlassMenuSeparator()
            GlassMenuRow(
                text = { Text(entry.label) },
                onClick = {
                    open = false
                    entry.onClick()
                },
                enabled = entry.enabled,
                selected = entry.checked,
                destructive = entry.destructive,
                leadingIcon = entry.icon,
            )
        }
    }
}
