/*
 * Desktop port of Kyant0/AndroidLiquidGlass 2.0.2, utils/InteractiveHighlight.kt
 * https://github.com/Kyant0/AndroidLiquidGlass — Copyright 2025 Kyant0, Apache License 2.0
 *
 * Adapted for desktop with deterministic native shader cleanup via RememberObserver and
 * subtle pointer-hover specular tracking alongside press-and-drag lean.
 */
package com.music.violence.ui.components.backdrop.catalog

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.VectorConverter
import androidx.compose.animation.core.VisibilityThreshold
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.runtime.RememberObserver
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.util.fastCoerceIn
import com.music.violence.ui.components.backdrop.RuntimeShader
import com.music.violence.ui.components.backdrop.internal.InteractiveSpotShaderString
import com.music.violence.ui.components.backdrop.isRuntimeShaderSupported
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch

internal expect class SpotlightPainter() {
    fun drawSpotlight(
        scope: DrawScope,
        shader: RuntimeShader,
        color: Color,
        radius: Float,
        posX: Float,
        posY: Float,
    )

    fun release()
}

class InteractiveHighlight(
    val animationScope: CoroutineScope,
    val position: (size: Size, offset: Offset) -> Offset = { _, offset -> offset }
) : RememberObserver {

    private val pressProgressAnimationSpec = spring(0.5f, 300f, 0.001f)
    private val hoverProgressAnimationSpec = tween<Float>(durationMillis = 150)
    private val positionAnimationSpec = spring(0.5f, 300f, Offset.VisibilityThreshold)

    private val pressProgressAnimation = Animatable(0f, 0.001f)
    private val hoverProgressAnimation = Animatable(0f, 0.001f)
    private val positionAnimation = Animatable(Offset.Zero, Offset.VectorConverter, Offset.VisibilityThreshold)
    private var hoverPosition by mutableStateOf(Offset.Zero)

    private var startPosition = Offset.Zero
    val pressProgress: Float get() = pressProgressAnimation.value
    val hoverProgress: Float get() = hoverProgressAnimation.value
    val offset: Offset get() = positionAnimation.value - startPosition

    private val shader: RuntimeShader? =
        if (isRuntimeShaderSupported()) RuntimeShader(InteractiveSpotShaderString) else null
    private val spotlightPainter = SpotlightPainter()

    val modifier: Modifier =
        Modifier.drawWithContent {
            val press = pressProgressAnimation.value
            val hover = hoverProgressAnimation.value
            val combined = maxOf(press, hover * 0.42f)
            if (combined > 0.005f) {
                val activePos = if (press > 0.01f) positionAnimation.value else hoverPosition
                val clampedPos = position(size, activePos)
                val posX = clampedPos.x.fastCoerceIn(0f, size.width)
                val posY = clampedPos.y.fastCoerceIn(0f, size.height)
                if (shader != null) {
                    drawRect(
                        Color.White.copy(0.08f * press + 0.04f * hover),
                        blendMode = BlendMode.Plus
                    )
                    spotlightPainter.drawSpotlight(
                        scope = this,
                        shader = shader,
                        color = Color.White.copy(0.16f * press + 0.08f * hover),
                        radius = size.minDimension * 1.5f,
                        posX = posX,
                        posY = posY,
                    )
                } else {
                    drawRect(
                        Color.White.copy(0.20f * press + 0.07f * hover),
                        blendMode = BlendMode.Plus
                    )
                }
            }

            drawContent()
        }

    val gestureModifier: Modifier =
        Modifier
            .pointerInput(animationScope) {
                awaitPointerEventScope {
                    while (true) {
                        val event = awaitPointerEvent()
                        val pt = event.changes.firstOrNull()?.position
                        if (pt != null) hoverPosition = pt
                        when (event.type) {
                            PointerEventType.Enter -> {
                                animationScope.launch { hoverProgressAnimation.animateTo(1f, hoverProgressAnimationSpec) }
                            }
                            PointerEventType.Exit -> {
                                animationScope.launch { hoverProgressAnimation.animateTo(0f, hoverProgressAnimationSpec) }
                            }
                            PointerEventType.Move -> {
                                if (hoverProgressAnimation.targetValue < 0.5f) {
                                    animationScope.launch { hoverProgressAnimation.animateTo(1f, hoverProgressAnimationSpec) }
                                }
                            }
                        }
                    }
                }
            }
            .pointerInput(animationScope) {
                inspectDragGestures(
                    onDragStart = { down ->
                        startPosition = down.position
                        animationScope.launch {
                            launch { pressProgressAnimation.animateTo(1f, pressProgressAnimationSpec) }
                            launch { positionAnimation.snapTo(startPosition) }
                        }
                    },
                    onDragEnd = {
                        animationScope.launch {
                            launch { pressProgressAnimation.animateTo(0f, pressProgressAnimationSpec) }
                            launch { positionAnimation.animateTo(startPosition, positionAnimationSpec) }
                        }
                    },
                    onDragCancel = {
                        animationScope.launch {
                            launch { pressProgressAnimation.animateTo(0f, pressProgressAnimationSpec) }
                            launch { positionAnimation.animateTo(startPosition, positionAnimationSpec) }
                        }
                    }
                ) { change, _ ->
                    animationScope.launch { positionAnimation.snapTo(change.position) }
                }
            }

    override fun onRemembered() = Unit

    override fun onForgotten() {
        shader?.close()
        spotlightPainter.release()
    }

    override fun onAbandoned() {
        shader?.close()
        spotlightPainter.release()
    }
}
