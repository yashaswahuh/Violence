/*
 * Enhanced Liquid Glass: cards, badge, accordion, text field, and the light a press leaves on
 * anything clickable.
 *
 * GlassCard, GlassBadge and GlassAccordion are Compose ports of the components of the same names
 * in Liquid Glass UI (https://github.com/bilalgursen/liquid-glass), Copyright (c) 2026 Bilal
 * Abdullah Gürşen, MIT License. See NOTICE.
 */
package com.music.violence.ui.eglass

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.IndicationNodeFactory
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.InteractionSource
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.PressInteraction
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CornerBasedShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextFieldColors
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.GraphicsLayerScope
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.drawscope.ContentDrawScope
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.isSpecified
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.node.DelegatableNode
import androidx.compose.ui.node.DrawModifierNode
import androidx.compose.ui.node.invalidateDraw
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.music.violence.ui.components.backdrop.Backdrop
import com.music.violence.ui.components.backdrop.backdrops.rememberCanvasBackdrop
import kotlinx.coroutines.launch
import kotlin.math.ceil
import kotlin.math.max
import kotlin.math.min
import androidx.compose.material3.OutlinedTextField as MaterialOutlinedTextField

/* ------------------------------------------------------------------ Shapes ---- */

/** A lens filling the node in the corners of [shape]. */
fun Density.shapeLens(shape: CornerBasedShape, size: Size, optics: Optics, direction: LayoutDirection = LayoutDirection.Ltr): Lens {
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
        // Large surfaces keep the bevel of a 96 dp one, or their rims would be hands wide.
        shadingHeight = min(size.height, 96.dp.toPx()),
    )
}

/**
 * A surface of the kit's glass behind this node: over [backdrop] it frosts and bends what is
 * there; with none it is see-through glass over whatever lies beneath.
 */
fun Modifier.glassPane(shape: CornerBasedShape, optics: Optics, floor: Color, backdrop: Backdrop? = null): Modifier =
    glassLens(backdrop, floor) { size -> shapeLens(shape, size, optics, layoutDirectionOf(this)) }

private fun layoutDirectionOf(density: Density): LayoutDirection =
    (density as? androidx.compose.ui.graphics.drawscope.DrawScope)?.layoutDirection ?: LayoutDirection.Ltr

/** The hairlines of a pane of glass, for a surface that keeps its own fill. */
fun Modifier.glassEdge(shape: Shape, dark: Boolean): Modifier = drawWithContent {
    drawContent()
    val outline = shape.createOutline(size, layoutDirection, this)
    val path = Path().apply {
        when (outline) {
            is androidx.compose.ui.graphics.Outline.Rectangle -> addRect(outline.rect)
            is androidx.compose.ui.graphics.Outline.Rounded -> addRoundRect(outline.roundRect)
            is androidx.compose.ui.graphics.Outline.Generic -> addPath(outline.path)
        }
    }
    val top = if (dark) 0.30f else 0.95f
    drawPath(
        path,
        Brush.linearGradient(
            0f to Color.White.copy(alpha = top),
            0.35f to Color.White.copy(alpha = top * 0.25f),
            0.65f to Color.White.copy(alpha = top * 0.18f),
            1f to Color.White.copy(alpha = top * 0.75f),
            start = Offset.Zero,
            end = Offset(size.width * 0.35f, size.height),
        ),
        style = Stroke(1.2.dp.toPx()),
    )
    drawPath(path, Color.Black.copy(alpha = if (dark) 0.17f else 0.07f), style = Stroke(0.5.dp.toPx()))
}

/** [base] as it looks under a scrim of [dim] black: for a panel over a still taken before it. */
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

/* ------------------------------------------------------------------ Card ---- */

/** The kit's card radius. */
val GlassCardShape = RoundedCornerShape(28.dp)

/** The colour a card of glass comes to over the page: what controls on it stand on. */
@Composable
fun glassCardColor(): Color {
    val dark = glassIsDark()
    return GlassOpticsPresets.card(dark).tint.compositeOver(MaterialTheme.colorScheme.background)
}

/** The kit's GlassCard material on any box. The shadow is the card's own, soft and low. */
@Composable
fun Modifier.glassCard(shape: CornerBasedShape = GlassCardShape, fill: Color? = null): Modifier {
    val dark = glassIsDark()
    val floor = MaterialTheme.colorScheme.background
    val base = GlassOpticsPresets.card(dark)
    val optics = if (fill != null) base.copy(tint = fill.copy(alpha = base.tint.alpha)) else base
    return drawBehind {
        if (!dark) {
            val r = CornerRadius(shape.topStart.toPx(size, this))
            for ((offset, alpha) in listOf(3.dp to 0.035f, 7.dp to 0.025f, 12.dp to 0.015f)) {
                val spread = offset.toPx() * 0.5f
                drawRoundRect(Color.Black.copy(alpha = alpha), Offset(-spread, offset.toPx() - spread), Size(size.width + spread * 2, size.height + spread * 2), r)
            }
        }
    }.glassPane(shape, optics, floor).clip(shape)
}

@Composable
fun GlassCard(
    modifier: Modifier = Modifier,
    shape: CornerBasedShape = GlassCardShape,
    contentPadding: Dp = 20.dp,
    content: @Composable ColumnScope.() -> Unit,
) {
    val floor = glassCardColor()
    Column(modifier.glassCard(shape).padding(contentPadding)) {
        CompositionLocalProvider(LocalGlassFloorColor provides floor, LocalContentColor provides glassInk()) {
            content()
        }
    }
}

/* ------------------------------------------------------------------ Badge ---- */

/** The kit's GlassBadge: a small drop of tinted glass with its word flowing through it. */
@Composable
fun GlassBadge(
    text: String,
    modifier: Modifier = Modifier,
    color: Color = GlassAccent,
    speed: Float = 0.4f,
) {
    val ink = inkOn(color)
    val measurer = rememberTextMeasurer()
    val style = TextStyle(fontSize = 10.sp, fontWeight = FontWeight.SemiBold, letterSpacing = 0.4.sp)
    val word = remember(text, style) { measurer.measure(text, style, maxLines = 1, softWrap = false) }
    val reduce = reducedGlassMotion()
    var offset by remember { mutableFloatStateOf(0f) }
    LaunchedEffect(reduce, text) {
        if (reduce) {
            offset = 0f
            return@LaunchedEffect
        }
        var last = withFrameNanos { it }
        while (true) {
            val now = withFrameNanos { it }
            offset = (offset + (now - last) / 1e9f * speed) % 1f
            last = now
        }
    }
    val flow: androidx.compose.ui.graphics.drawscope.DrawScope.() -> Unit = {
        drawRoundRect(color, cornerRadius = CornerRadius(size.height / 2f))
        val dot = 3.dp.toPx()
        val gap = 7.dp.toPx()
        val loop = word.size.width + gap * 2 + dot
        val top = (size.height - word.size.height) / 2f
        var x = if (reduce) (size.width - word.size.width) / 2f else -offset * loop + 8.dp.toPx()
        if (!reduce) x -= loop
        while (x < size.width) {
            drawText(word, ink, Offset(x, top))
            if (reduce) break
            drawRect(ink.copy(alpha = 0.7f), Offset(x + word.size.width + gap, size.height / 2f - dot / 2f), Size(dot, dot))
            x += loop
        }
    }
    val backdrop = rememberCanvasBackdrop(flow)
    val density = androidx.compose.ui.platform.LocalDensity.current
    val width = with(density) { word.size.width.toDp() } + 22.dp
    Box(
        modifier
            .semantics { contentDescription = text }
            .size(width, 20.dp)
            .drawBehind { if (!glassShaderSupported) flow() }
            .glassLens(if (glassShaderSupported) backdrop else null, color) { node ->
                if (!glassShaderSupported) {
                    null
                } else {
                    Lens(
                        body = Rect(Offset.Zero, node),
                        radii = radii(node.height / 2f),
                        optics = Optics(
                            tint = Color.Transparent,
                            bevel = 56f,
                            refraction = 34f,
                            magnify = 0.1f,
                            rim = 0.6f,
                            inner = 0.08f,
                            topReflection = 0.12f,
                            shadow = 0.14f,
                        ),
                        shadingHeight = node.height,
                        pad = 8.dp.toPx(),
                    )
                }
            }
            .clip(RoundedCornerShape(50)),
    )
}

/* ------------------------------------------------------------------ Accordion ---- */

class GlassAccordionItem(val title: String, val content: @Composable ColumnScope.() -> Unit)

private val AccordionEase = CubicBezierEasing(0.645f, 0.045f, 0.355f, 1f)

/**
 * The kit's Accordion: one block of glass tiles that part around the one opened, whose words clear
 * out of a blur.
 */
@Composable
fun GlassAccordion(items: List<GlassAccordionItem>, modifier: Modifier = Modifier) {
    var open by rememberSaveable { mutableStateOf(-1) }
    val reduce = reducedGlassMotion()
    val time = if (reduce) 0 else 450
    Column(modifier.fillMaxWidth()) {
        items.forEachIndexed { index, item ->
            val expanded = open == index
            // A tile stands apart from its neighbour when either of the two is open.
            val above by animateFloatAsState(if (index > 0 && (expanded || open == index - 1)) 1f else 0f, spring(0.6f, 300f), label = "above")
            val roundTop by animateFloatAsState(if (index == 0 || expanded || open == index - 1) 1f else 0f, spring(1f, 300f), label = "roundTop")
            val roundBottom by animateFloatAsState(if (index == items.lastIndex || expanded || open == index + 1) 1f else 0f, spring(1f, 300f), label = "roundBottom")
            if (index > 0) Spacer(Modifier.height(10.dp * above.coerceAtLeast(0f) + 0.5.dp))
            val top = 4.dp + 14.dp * roundTop.coerceIn(0f, 1f)
            val bottom = 4.dp + 14.dp * roundBottom.coerceIn(0f, 1f)
            val shape = RoundedCornerShape(top, top, bottom, bottom)
            val dark = glassIsDark()
            val floor = glassFloorColor()
            Column(
                Modifier
                    .fillMaxWidth()
                    .glassPane(shape, GlassOpticsPresets.surface(dark).copy(tint = GlassOpticsPresets.card(dark).tint), floor)
                    .clip(shape),
            ) {
                val turn by animateFloatAsState(if (expanded) 180f else 0f, tween(time, easing = AccordionEase), label = "chevron")
                Row(
                    Modifier
                        .fillMaxWidth()
                        .clickable(role = Role.Button) { open = if (expanded) -1 else index }
                        .semantics {
                            heading()
                            stateDescription = if (expanded) "Expanded" else "Collapsed"
                        }
                        .heightIn(min = 52.dp)
                        .padding(horizontal = 18.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(item.title, Modifier.weight(1f), style = MaterialTheme.typography.titleSmall, color = glassInk())
                    val ink = glassInk().copy(alpha = 0.6f)
                    androidx.compose.foundation.Canvas(Modifier.size(14.dp).graphicsLayer { rotationZ = turn }) {
                        val chevron = Path().apply {
                            moveTo(size.width * 0.18f, size.height * 0.36f)
                            lineTo(size.width * 0.5f, size.height * 0.68f)
                            lineTo(size.width * 0.82f, size.height * 0.36f)
                        }
                        drawPath(chevron, ink, style = Stroke(2.dp.toPx(), cap = StrokeCap.Round))
                    }
                }
                AnimatedVisibility(
                    expanded,
                    enter = expandVertically(tween(time, easing = AccordionEase)) + fadeIn(tween(time)),
                    exit = shrinkVertically(tween(time, easing = AccordionEase)) + fadeOut(tween(time / 2)),
                ) {
                    val clear by transition.animateFloat(label = "clear", transitionSpec = { tween(time) }) {
                        if (it == androidx.compose.animation.EnterExitState.Visible) 0f else 1f
                    }
                    Column(
                        Modifier
                            .fillMaxWidth()
                            .then(if (clear > 0.01f) Modifier.blur(8.dp * clear) else Modifier)
                            .padding(start = 18.dp, end = 18.dp, bottom = 16.dp),
                    ) {
                        CompositionLocalProvider(LocalContentColor provides glassInk()) { item.content(this) }
                    }
                }
            }
        }
    }
}

/* ------------------------------------------------------------------ Text field ---- */

/** A field of see-through glass; focus draws the accent round it. */
@Composable
fun GlassTextField(
    value: String,
    onValueChange: (String) -> Unit,
    modifier: Modifier = Modifier,
    placeholder: String = "",
    enabled: Boolean = true,
    readOnly: Boolean = false,
    isError: Boolean = false,
    singleLine: Boolean = true,
    maxLines: Int = if (singleLine) 1 else Int.MAX_VALUE,
    minLines: Int = 1,
    isPassword: Boolean = false,
    visualTransformation: VisualTransformation = if (isPassword) PasswordVisualTransformation() else VisualTransformation.None,
    keyboardOptions: KeyboardOptions = KeyboardOptions.Default,
    keyboardActions: KeyboardActions = KeyboardActions.Default,
    corner: Dp = 16.dp,
    leading: (@Composable () -> Unit)? = null,
    trailing: (@Composable () -> Unit)? = null,
) {
    val dark = glassIsDark()
    val floor = glassFloorColor()
    val interaction = remember { MutableInteractionSource() }
    val focused by interaction.collectIsFocusedAsState()
    val accent = if (isError) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary
    val ring = rememberGlassSpring(if (focused || isError) 1f else 0f, SpringSpec(18f, 1f))
    val shape = RoundedCornerShape(corner)
    val ink = glassInk()
    val optics = GlassOpticsPresets.clear(dark).copy(shadow = 0f)
    BasicTextField(
        value = value,
        onValueChange = onValueChange,
        modifier = modifier.fillMaxWidth(),
        enabled = enabled,
        readOnly = readOnly,
        singleLine = singleLine,
        maxLines = maxLines,
        minLines = minLines,
        textStyle = MaterialTheme.typography.bodyMedium.copy(fontSize = 15.sp, color = ink),
        cursorBrush = SolidColor(accent),
        visualTransformation = visualTransformation,
        keyboardOptions = keyboardOptions,
        keyboardActions = keyboardActions,
        interactionSource = interaction,
        decorationBox = { field ->
            Row(
                Modifier
                    .glassPane(shape, optics, floor)
                    .drawWithContent {
                        drawContent()
                        val on = ring.value.coerceIn(0f, 1f)
                        if (on > 0.01f) {
                            val w = 1.6.dp.toPx()
                            drawRoundRect(accent, Offset(w / 2, w / 2), Size(size.width - w, size.height - w), CornerRadius(corner.toPx()), style = Stroke(w), alpha = on)
                        }
                    }
                    .heightIn(min = 44.dp)
                    .padding(horizontal = 14.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                if (leading != null) {
                    CompositionLocalProvider(LocalContentColor provides ink.copy(alpha = 0.6f)) { leading() }
                    Spacer(Modifier.width(10.dp))
                }
                Box(Modifier.weight(1f)) {
                    if (value.isEmpty() && placeholder.isNotEmpty()) {
                        Text(placeholder, style = MaterialTheme.typography.bodyMedium.copy(fontSize = 15.sp), color = ink.copy(alpha = 0.5f), maxLines = 1)
                    }
                    field()
                }
                if (trailing != null) {
                    Spacer(Modifier.width(8.dp))
                    trailing()
                }
            }
        },
    )
}

/** Material's OutlinedTextField by name; glass, with its label set above it, while Enhanced. */
@Composable
fun OutlinedTextField(
    value: String,
    onValueChange: (String) -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    readOnly: Boolean = false,
    label: (@Composable () -> Unit)? = null,
    placeholder: (@Composable () -> Unit)? = null,
    leadingIcon: (@Composable () -> Unit)? = null,
    trailingIcon: (@Composable () -> Unit)? = null,
    supportingText: (@Composable () -> Unit)? = null,
    isError: Boolean = false,
    visualTransformation: VisualTransformation = VisualTransformation.None,
    keyboardOptions: KeyboardOptions = KeyboardOptions.Default,
    keyboardActions: KeyboardActions = KeyboardActions.Default,
    singleLine: Boolean = false,
    maxLines: Int = if (singleLine) 1 else Int.MAX_VALUE,
    minLines: Int = 1,
    colors: TextFieldColors = OutlinedTextFieldDefaults.colors(),
) {
    if (!enhancedGlass()) {
        MaterialOutlinedTextField(
            value = value, onValueChange = onValueChange, modifier = modifier, enabled = enabled, readOnly = readOnly,
            label = label, placeholder = placeholder, leadingIcon = leadingIcon, trailingIcon = trailingIcon,
            supportingText = supportingText, isError = isError, visualTransformation = visualTransformation,
            keyboardOptions = keyboardOptions, keyboardActions = keyboardActions, singleLine = singleLine,
            maxLines = maxLines, minLines = minLines, colors = colors,
        )
        return
    }
    Column(modifier) {
        if (label != null) {
            CompositionLocalProvider(LocalContentColor provides glassInk().copy(alpha = 0.7f)) {
                androidx.compose.material3.ProvideTextStyle(MaterialTheme.typography.labelMedium) {
                    Box(Modifier.padding(start = 6.dp, bottom = 6.dp)) { label() }
                }
            }
        }
        Box {
            GlassTextField(
                value = value, onValueChange = onValueChange, enabled = enabled, readOnly = readOnly, isError = isError,
                singleLine = singleLine, maxLines = maxLines, minLines = minLines, visualTransformation = visualTransformation,
                keyboardOptions = keyboardOptions, keyboardActions = keyboardActions, leading = leadingIcon, trailing = trailingIcon,
            )
            if (placeholder != null && value.isEmpty()) {
                CompositionLocalProvider(LocalContentColor provides glassInk().copy(alpha = 0.5f)) {
                    Box(Modifier.align(Alignment.CenterStart).padding(start = if (leadingIcon != null) 48.dp else 14.dp)) { placeholder() }
                }
            }
        }
        if (supportingText != null) {
            CompositionLocalProvider(LocalContentColor provides if (isError) MaterialTheme.colorScheme.error else glassInk().copy(alpha = 0.6f)) {
                androidx.compose.material3.ProvideTextStyle(MaterialTheme.typography.bodySmall) {
                    Box(Modifier.padding(start = 6.dp, top = 4.dp)) { supportingText() }
                }
            }
        }
    }
}

/* ------------------------------------------------------------------ Press light ---- */

/**
 * The light every clickable takes under a finger while Enhanced Liquid Glass is on, in place of
 * Material's ripple: a soft white spot where the press landed, rising fast and fading slower.
 */
class GlassPressLight(private val dark: Boolean) : IndicationNodeFactory {
    override fun create(interactionSource: InteractionSource): DelegatableNode = PressLightNode(interactionSource, dark)
    override fun equals(other: Any?): Boolean = other is GlassPressLight && other.dark == dark
    override fun hashCode(): Int = dark.hashCode()
}

private class PressLightNode(
    private val interactions: InteractionSource,
    private val dark: Boolean,
) : Modifier.Node(), DrawModifierNode {
    private val light = GlassSpring(0f)
    private var at = Offset.Unspecified
    private var presses = 0
    private var job: kotlinx.coroutines.Job? = null

    private fun run() {
        job?.cancel()
        job = coroutineScope.launch {
            runFrames { dt ->
                val target = if (presses > 0) 1f else 0f
                val moving = light.step(target, if (presses > 0) GlassSprings.lightRise else GlassSprings.lightFade, dt)
                invalidateDraw()
                moving
            }
        }
    }

    override fun onAttach() {
        coroutineScope.launch {
            interactions.interactions.collect { event ->
                when (event) {
                    is PressInteraction.Press -> {
                        presses++
                        at = event.pressPosition
                        run()
                    }
                    is PressInteraction.Release, is PressInteraction.Cancel -> {
                        presses = (presses - 1).coerceAtLeast(0)
                        run()
                    }
                }
            }
        }
    }

    override fun ContentDrawScope.draw() {
        drawContent()
        val v = light.value.coerceIn(0f, 1f)
        if (v > 0.004f) {
            val longer = max(size.width, size.height)
            val radius = (0.9f * longer).coerceIn(36.dp.toPx(), 180.dp.toPx())
            val centre = if (at == Offset.Unspecified) center else at
            // On light glass a white light alone would not show, so the press also shades.
            if (!dark) drawRect(Color.Black.copy(alpha = 0.045f * v))
            drawRect(Brush.radialGradient(listOf(Color.White.copy(alpha = (if (dark) 0.16f else 0.3f) * v), Color.Transparent), centre, ceil(radius)))
        }
    }
}
