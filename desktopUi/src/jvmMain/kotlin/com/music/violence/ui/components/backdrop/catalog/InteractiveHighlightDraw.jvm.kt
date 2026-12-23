/*
 * Desktop port of Kyant0/AndroidLiquidGlass 2.0.2, utils/InteractiveHighlight.kt
 * https://github.com/Kyant0/AndroidLiquidGlass — Copyright 2025 Kyant0, Apache License 2.0
 */
package com.music.violence.ui.components.backdrop.catalog

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import com.music.violence.ui.components.backdrop.RuntimeShader
import com.music.violence.ui.components.backdrop.asSkikoRuntimeShader
import org.jetbrains.skia.BlendMode
import org.jetbrains.skia.Paint as SkiaPaint
import org.jetbrains.skia.Rect as SkiaRect

internal actual class SpotlightPainter {
    private val skiaPaint = SkiaPaint().apply {
        blendMode = BlendMode.PLUS
    }

    actual fun drawSpotlight(
        scope: DrawScope,
        shader: RuntimeShader,
        color: Color,
        radius: Float,
        posX: Float,
        posY: Float,
    ) {
        val w = scope.size.width
        val h = scope.size.height
        if (w < 1f || h < 1f) return
        shader.setFloatUniform("size", w, h)
        shader.setColorUniform("color", color)
        shader.setFloatUniform("radius", radius)
        shader.setFloatUniform("position", posX, posY)

        val skiaShader = shader.asSkikoRuntimeShader().makeShader()
        try {
            skiaPaint.shader = skiaShader
            scope.drawIntoCanvas { canvas ->
                canvas.nativeCanvas.drawRect(SkiaRect.makeWH(w, h), skiaPaint)
            }
        } finally {
            skiaPaint.shader = null
            runCatching { skiaShader.close() }
        }
    }

    actual fun release() {
        skiaPaint.shader = null
        runCatching { skiaPaint.close() }
    }
}
