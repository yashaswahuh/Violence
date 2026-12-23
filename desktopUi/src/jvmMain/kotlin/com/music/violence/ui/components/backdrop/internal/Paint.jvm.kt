/*
 * Desktop port of Kyant0/backdrop v2.0.2 (io.github.kyant0:backdrop)
 * https://github.com/Kyant0/AndroidLiquidGlass — Copyright 2025 Kyant0, Apache License 2.0
 */
package com.music.violence.ui.components.backdrop.internal

import androidx.compose.ui.graphics.Paint
import com.music.violence.ui.components.backdrop.RuntimeShader
import com.music.violence.ui.components.backdrop.asSkikoRuntimeShader
import org.jetbrains.skia.FilterBlurMode
import org.jetbrains.skia.MaskFilter
import org.jetbrains.skia.Shader

internal actual class ManagedPaintEffects {
    private var currentMaskFilter: MaskFilter? = null
    private var lastRadius: Float = Float.NaN
    private var currentShader: Shader? = null

    actual fun setBlur(paint: Paint, radius: Float) {
        if (lastRadius == radius) return
        lastRadius = radius
        val next = if (radius > 0f) {
            MaskFilter.makeBlur(FilterBlurMode.NORMAL, MaskFilter.convertRadiusToSigma(radius))
        } else {
            null
        }
        val prev = currentMaskFilter
        currentMaskFilter = next
        paint.asFrameworkPaint().maskFilter = next
        if (prev != null && prev !== next) {
            runCatching { prev.close() }
        }
    }

    actual fun setRuntimeShader(paint: Paint, runtimeShader: RuntimeShader?) {
        val next = runtimeShader?.asSkikoRuntimeShader()?.makeShader()
        val prev = currentShader
        currentShader = next
        paint.asFrameworkPaint().shader = next
        if (prev != null && prev !== next) {
            runCatching { prev.close() }
        }
    }

    actual fun release(paint: Paint) {
        val framework = paint.asFrameworkPaint()
        framework.maskFilter = null
        framework.shader = null
        currentMaskFilter?.let { mf ->
            currentMaskFilter = null
            runCatching { mf.close() }
        }
        currentShader?.let { sh ->
            currentShader = null
            runCatching { sh.close() }
        }
        lastRadius = Float.NaN
    }
}
