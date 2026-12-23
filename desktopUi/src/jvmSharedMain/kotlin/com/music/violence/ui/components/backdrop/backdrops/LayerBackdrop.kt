/*
 * Desktop port of Kyant0/backdrop v2.0.2 (io.github.kyant0:backdrop)
 * https://github.com/Kyant0/AndroidLiquidGlass — Copyright 2025 Kyant0, Apache License 2.0
 */
package com.music.violence.ui.components.backdrop.backdrops

import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.GraphicsLayerScope
import androidx.compose.ui.graphics.drawscope.ContentDrawScope
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.layer.GraphicsLayer
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.graphics.rememberGraphicsLayer
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.positionInWindow
import androidx.compose.ui.unit.Density
import com.music.violence.ui.components.backdrop.Backdrop
import com.music.violence.ui.components.backdrop.internal.InverseLayerScope

private val DefaultOnDraw: ContentDrawScope.() -> Unit = { drawContent() }

@Composable
fun rememberLayerBackdrop(
    graphicsLayer: GraphicsLayer = rememberGraphicsLayer(),
    enabled: Boolean = true,
    onDraw: ContentDrawScope.() -> Unit = DefaultOnDraw
): LayerBackdrop {
    return remember(graphicsLayer, onDraw) {
        LayerBackdrop(graphicsLayer, enabled, onDraw)
    }.also {
        it.enabled = enabled
    }
}

@Stable
class LayerBackdrop internal constructor(
    val graphicsLayer: GraphicsLayer,
    enabled: Boolean,
    internal val onDraw: ContentDrawScope.() -> Unit
) : Backdrop {

    override val isCoordinatesDependent: Boolean = true

    var enabled: Boolean by mutableStateOf(enabled)

    internal var isRecorded: Boolean by mutableStateOf(false)

    internal var layerCoordinates: LayoutCoordinates? by mutableStateOf(null)

    /** Written by animated background sources; read ONLY by this layer's own [LayerBackdropNode]. */
    internal var sourceTick: Long by mutableLongStateOf(0L)

    /** Written by [LayerBackdropNode] after recording; read by downstream glass consumers. */
    internal var consumersTick: Long by mutableLongStateOf(0L)

    private var inverseLayerScope: InverseLayerScope? = null

    /** Asks this backdrop's owner node to re-record on the next frame (used by animated backgrounds). */
    fun requestRefresh() {
        if (enabled) {
            sourceTick++
        }
    }

    internal fun markRecorded() {
        if (!isRecorded) isRecorded = true
        consumersTick++
    }

    override fun DrawScope.drawBackdrop(
        density: Density,
        coordinates: LayoutCoordinates?,
        layerBlock: (GraphicsLayerScope.() -> Unit)?
    ) {
        if (!enabled || !isRecorded) return
        @Suppress("UNUSED_VARIABLE")
        val tick = consumersTick
        val coordinates = coordinates ?: return
        val layerCoordinates = layerCoordinates ?: return
        if (!coordinates.isAttached || !layerCoordinates.isAttached) return
        withTransform({
            if (layerBlock != null) {
                with(obtainInverseLayerScope()) { inverseTransform(density, layerBlock) }
            }
            val offset =
                try {
                    layerCoordinates.localPositionOf(coordinates)
                } catch (_: Exception) {
                    coordinates.positionInWindow() - layerCoordinates.positionInWindow()
                }
            translate(-offset.x, -offset.y)
        }) {
            drawLayer(graphicsLayer)
        }
    }

    private fun obtainInverseLayerScope(): InverseLayerScope {
        return inverseLayerScope?.apply { reset() }
            ?: InverseLayerScope().also { inverseLayerScope = it }
    }
}
