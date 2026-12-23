/*
 * Enhanced Liquid Glass: search.
 *
 * A Compose port of GlassSearch of Liquid Glass UI (https://github.com/bilalgursen/liquid-glass),
 * Copyright (c) 2026 Bilal Abdullah Gürşen, MIT License: the layers it looks in bud off the end of
 * the empty field as droplets and melt back as you type, the best match completes the text, and a
 * placeholder that does not fit flows through. See NOTICE.
 */
package com.music.violence.ui.eglass

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import com.music.violence.R
import com.music.violence.ui.components.backdrop.Backdrop
import kotlinx.coroutines.delay
import kotlin.math.min
import kotlin.math.roundToInt
import androidx.compose.foundation.shape.CircleShape

/** A place the field can look in. */
class GlassSearchLayer(val label: String, val icon: @Composable () -> Unit)

private const val BUD_WAIT_MS = 117L
private const val BUD_STAGGER_MS = 20L
private const val MOST_DROPLETS = 4

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun GlassSearch(
    query: String,
    onQueryChange: (String) -> Unit,
    onSubmit: () -> Unit,
    placeholder: String,
    modifier: Modifier = Modifier,
    focusRequester: FocusRequester = remember { FocusRequester() },
    layers: List<GlassSearchLayer> = emptyList(),
    selectedLayer: Int = 0,
    onLayer: (Int) -> Unit = {},
    /** The best match for what is typed; the rest of it shows dimmed, and pressing it takes it. */
    completion: String? = null,
    height: Dp = 46.dp,
    backdrop: Backdrop? = LocalGlassFloor.current,
    /** How narrow the field may be squeezed to make room for the droplets. */
    minFieldWidth: Dp = 170.dp,
) {
    val dark = glassIsDark()
    val floor = glassFloorColor()
    val ink = glassInk()
    val focusManager = LocalFocusManager.current
    val keyboard = LocalSoftwareKeyboardController.current
    val interaction = remember { MutableInteractionSource() }
    val focused by interaction.collectIsFocusedAsState()
    val touch = rememberGlassTouch(null)
    val ltr = LocalLayoutDirection.current == LayoutDirection.Ltr
    val reduce = reducedGlassMotion()
    val submit = {
        onSubmit()
        focusManager.clearFocus()
    }

    BoxWithConstraints(modifier.fillMaxWidth().height(height)) {
        val density = LocalDensity.current
        val h = with(density) { height.toPx() }
        val gap = with(density) { 8.dp.toPx() }
        val width = constraints.maxWidth.toFloat()
        val room = ((width - with(density) { minFieldWidth.toPx() }) / (h + gap)).toInt().coerceAtLeast(0)
        val count = if (layers.size > 1) min(min(layers.size, MOST_DROPLETS), room) else 0
        val wanted = focused && query.isEmpty() && count > 0
        var out by remember { mutableStateOf(false) }
        LaunchedEffect(wanted) {
            if (wanted) delay(BUD_WAIT_MS)
            out = wanted
        }
        val drops = remember(count) { List(count) { GlassSpring(0f) } }
        drops.forEachIndexed { index, spring ->
            LaunchedEffect(out, reduce, spring) {
                if (reduce) {
                    spring.snap(if (out) 1f else 0f)
                    return@LaunchedEffect
                }
                if (out) delay(index * BUD_STAGGER_MS)
                spring.animateTo(if (out) 1f else 0f, if (out) SpringSpec(10.8f + index * 0.4f, 0.7f) else SpringSpec(31.46f, 1f))
            }
        }
        val slot = h + gap
        fun reserved(): Float = drops.fold(0f) { sum, d -> sum + slot * d.value.coerceIn(0f, 1.1f) }
        // Where a droplet sits, from the leading edge: from inside the field's end out to its place.
        fun centreX(index: Int): Float {
            val p = drops[index].value
            return lerp(width - reserved() - h / 2f, width - (count - 1 - index) * slot - h / 2f, p)
        }
        val optics = GlassOpticsPresets.clear(dark).let { if (backdrop != null) it.copy(blurDp = 8f) else it }

        Box(
            Modifier
                .fillMaxSize()
                .glassTouch(touch, pull = false)
                .glassLens(backdrop, floor) { size ->
                    val end = (size.width - reserved()).coerceAtLeast(size.height)
                    val left = if (ltr) 0f else size.width - end
                    val body = Rect(left, 0f, left + end, size.height)
                    val droplets = drops.indices.mapNotNull { i ->
                        val p = drops[i].value
                        if (p <= 0.01f) {
                            null
                        } else {
                            val x = centreX(i).let { if (ltr) it else size.width - it }
                            Droplet(
                                Offset(x - body.center.x, 0f),
                                size.height / 2f * lerp(0.35f, 1f, p.coerceIn(0f, 1f)),
                                size.height * 0.26f,
                            )
                        }
                    }
                    val lens = Lens(
                        body = body,
                        radii = radii(size.height / 2f),
                        optics = optics,
                        droplets = droplets,
                        pad = size.height * 0.5f,
                    )
                    lit(lens, touch, dark, button = false)
                },
        ) {
            val trailing = with(density) { reserved().toDp() }
            Row(
                Modifier.fillMaxSize().padding(start = 8.dp, end = trailing + 12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(
                    Icons.Rounded.Search,
                    contentDescription = stringResource(R.string.eg_search),
                    tint = ink.copy(alpha = 0.6f),
                    modifier = Modifier.size(32.dp).clip(CircleShape).clickable(enabled = query.isNotBlank()) { submit() }.padding(6.dp),
                )
                Spacer(Modifier.width(4.dp))
                Box(Modifier.weight(1f)) {
                    val style = MaterialTheme.typography.bodyLarge
                    if (query.isEmpty()) {
                        Text(
                            placeholder,
                            style = style,
                            color = ink.copy(alpha = 0.55f),
                            maxLines = 1,
                            softWrap = false,
                            // Held still and cut with an ellipsis: a marquee in a field this narrow slid its
                            // words under the cursor and the icon beside it.
                            overflow = TextOverflow.Ellipsis,
                        )
                    } else if (completion != null && completion.length > query.length && completion.startsWith(query, ignoreCase = true)) {
                        val measurer = rememberTextMeasurer()
                        val typed = remember(query, style) { measurer.measure(query, style, maxLines = 1, softWrap = false).size.width }
                        Text(
                            completion.substring(query.length),
                            style = style,
                            color = ink.copy(alpha = 0.38f),
                            maxLines = 1,
                            softWrap = false,
                            overflow = TextOverflow.Clip,
                            modifier = Modifier.offset { IntOffset(typed, 0) }.clickable { onQueryChange(completion) },
                        )
                    }
                    BasicTextField(
                        value = query,
                        onValueChange = onQueryChange,
                        singleLine = true,
                        textStyle = style.copy(color = ink),
                        cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                        keyboardActions = KeyboardActions(onSearch = { submit() }),
                        interactionSource = interaction,
                        // While a completion shows, the field takes only the width of its words.
                        modifier = (if (completion != null && query.isNotEmpty()) Modifier else Modifier.fillMaxWidth()).focusRequester(focusRequester),
                    )
                }
                if (query.isNotEmpty()) {
                    layers.getOrNull(selectedLayer)?.let { layer ->
                        Text("— ${layer.label}", style = MaterialTheme.typography.labelMedium, color = ink.copy(alpha = 0.5f), maxLines = 1)
                        Spacer(Modifier.width(4.dp))
                    }
                    Box(
                        Modifier.size(28.dp).clip(CircleShape).clickable {
                            onQueryChange("")
                            focusRequester.requestFocus()
                            keyboard?.show()
                        },
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(Icons.Rounded.Close, contentDescription = stringResource(R.string.eg_clear), tint = ink.copy(alpha = 0.6f), modifier = Modifier.size(18.dp))
                    }
                }
            }
            drops.indices.forEach { i ->
                val layer = layers[i]
                if (out || drops[i].value > 0.01f) {
                    Box(
                        Modifier
                            .align(Alignment.CenterStart)
                            .offset { IntOffset((centreX(i) - h / 2f).roundToInt(), 0) }
                            .size(height)
                            .graphicsLayer {
                                val p = drops[i].value.coerceIn(0f, 1f)
                                alpha = smoothstep(0.35f, 0.95f, p)
                                scaleX = lerp(0.5f, 1f, p)
                                scaleY = scaleX
                            }
                            .clip(CircleShape)
                            .clickable(enabled = out, role = Role.Tab) { onLayer(i) }
                            .semantics { contentDescription = layer.label },
                        contentAlignment = Alignment.Center,
                    ) {
                        CompositionLocalProvider(LocalContentColor provides if (i == selectedLayer) MaterialTheme.colorScheme.primary else ink) {
                            layer.icon()
                        }
                    }
                }
            }
        }
    }
}
