/*
 * The glass here is built the way Kyant0/AndroidLiquidGlass builds its own LiquidButton
 * (https://github.com/Kyant0/AndroidLiquidGlass, Copyright 2025 Kyant0, Apache License 2.0): its
 * effects, its press that swells and leans after the finger, and its light under the finger.
 */
package com.music.violence.ui.violencestyle

import androidx.compose.foundation.clickable
import androidx.compose.foundation.shape.CornerBasedShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.GraphicsLayerScope
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.compose.ui.util.fastCoerceAtMost
import androidx.compose.ui.util.lerp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.music.violence.data.settings.AppSettings
import com.music.violence.ui.components.LocalLiquidGlassEnabled
import com.music.violence.ui.components.backdrop.Backdrop
import com.music.violence.ui.components.backdrop.catalog.InteractiveHighlight
import com.music.violence.ui.components.backdrop.drawBackdrop
import com.music.violence.ui.components.backdrop.effects.blur
import com.music.violence.ui.components.backdrop.effects.lens
import com.music.violence.ui.components.backdrop.effects.vibrancy
import com.music.violence.ui.components.backdrop.internal.InverseLayerScope
import com.music.violence.ui.components.isGlassSupported
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.tanh

/**
 * Liquid glass for a pane that is part of the page — see [LocalPageGlass] — and, with [onClick], a
 * liquid glass button. Null while glass is off, unsupported or asked not to blur.
 *
 * The app's bars sample the page. A pane on the page is part of what they sample and cannot sample it
 * too, so its glass looks at what lies behind the page instead: the window's colour and the live
 * background. Nothing else is behind such a pane.
 */
@Composable
internal fun pageLiquidGlass(shape: CornerBasedShape, onClick: (() -> Unit)?): Modifier? {
    if (!LocalLiquidGlassEnabled.current || !isGlassSupported()) return null
    val solid by AppSettings.reduceDynamicBlur.collectAsStateWithLifecycle()
    if (solid) return null
    val still by AppSettings.reduceAnimation.collectAsStateWithLifecycle()

    val background = LocalViolenceBackground.current
    val floor = MaterialTheme.colorScheme.background
    val behind = remember(background, floor) { PageFloorBackdrop(background, floor) }

    // Clear glass, with only enough of the bars' tint on it to carry type over the brightest fall.
    val light = MaterialTheme.colorScheme.surface.luminance() > 0.5f
    val tint = violenceGlassTint()
    val surface = if (tint != null && LocalViolenceStyle.current.reduceTransparency) {
        tint
    } else {
        (tint ?: if (light) Color(0xFFFAFAFA) else Color(0xFF121212)).copy(alpha = if (light) 0.40f else 0.24f)
    }

    val scope = rememberCoroutineScope()
    val press = if (onClick != null && !still) remember(scope) { InteractiveHighlight(scope) } else null
    // Held rather than rebuilt: the glass node compares these lambdas by identity, and a new one
    // each time would have it build its shaders again.
    val glass = remember(behind, shape, surface, press) {
        Modifier.drawBackdrop(
            backdrop = behind,
            shape = { shape },
            effects = {
                vibrancy()
                blur(2f.dp.toPx())
                lens(12f.dp.toPx(), 24f.dp.toPx())
            },
            layerBlock = press?.let { { lean(it) } },
            onDrawSurface = { drawRect(surface) },
        )
    }
    if (onClick == null) return glass
    return glass
        .clickable(
            interactionSource = null,
            // The glass answers the press itself; without that, the usual ripple does.
            indication = if (press != null) null else androidx.compose.foundation.LocalIndication.current,
            role = Role.Button,
            onClick = onClick,
        )
        .then(if (press != null) press.modifier.then(press.gestureModifier) else Modifier)
}

/** LiquidButton's press: the glass swells a little, and stretches and leans toward where the finger drags. */
private fun GraphicsLayerScope.lean(press: InteractiveHighlight) {
    val width = size.width
    val height = size.height

    val progress = press.pressProgress
    val scale = lerp(1f, 1f + 4f.dp.toPx() / size.height, progress)

    val maxOffset = size.minDimension
    val initialDerivative = 0.05f
    val offset = press.offset
    translationX = maxOffset * tanh(initialDerivative * offset.x / maxOffset)
    translationY = maxOffset * tanh(initialDerivative * offset.y / maxOffset)

    val maxDragScale = 4f.dp.toPx() / size.height
    val offsetAngle = atan2(offset.y, offset.x)
    scaleX = scale + maxDragScale * abs(cos(offsetAngle) * offset.x / size.maxDimension) *
        (width / height).fastCoerceAtMost(1f)
    scaleY = scale + maxDragScale * abs(sin(offsetAngle) * offset.y / size.maxDimension) *
        (height / width).fastCoerceAtMost(1f)
}

/** What lies behind the page, for glass to sample: [floor], and the live [background] where there is one. */
@Immutable
private class PageFloorBackdrop(
    private val background: ViolenceBackgroundHolder?,
    private val floor: Color,
) : Backdrop {
    override val isCoordinatesDependent: Boolean = true

    private var inverse: InverseLayerScope? = null

    override fun DrawScope.drawBackdrop(
        density: Density,
        coordinates: LayoutCoordinates?,
        layerBlock: (GraphicsLayerScope.() -> Unit)?,
    ) {
        val at = coordinates?.takeIf { it.isAttached }?.positionInRoot() ?: return
        withTransform({
            // A pressed pane is scaled; what is seen through it must not scale with it.
            if (layerBlock != null) {
                val scope = inverse?.apply { reset() } ?: InverseLayerScope().also { inverse = it }
                with(scope) { inverseTransform(density, layerBlock) }
            }
            translate(-at.x, -at.y)
        }) {
            // Well past the pane on every side, as the lens reaches beyond its edges.
            drawRect(floor, topLeft = Offset(-REACH, -REACH), size = Size(REACH * 3, REACH * 3))
            background?.drawWhereItLies(this)
        }
    }

    private companion object {
        /** Further than any screen is wide or tall, in pixels. */
        const val REACH = 8_000f
    }
}
