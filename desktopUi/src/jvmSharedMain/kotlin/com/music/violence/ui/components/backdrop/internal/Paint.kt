/*
 * Desktop port of Kyant0/backdrop v2.0.2 (io.github.kyant0:backdrop)
 * https://github.com/Kyant0/AndroidLiquidGlass — Copyright 2025 Kyant0, Apache License 2.0
 */
package com.music.violence.ui.components.backdrop.internal

import androidx.compose.ui.graphics.Paint
import com.music.violence.ui.components.backdrop.RuntimeShader

/**
 * Owns native Skia [MaskFilter] and [Shader] instances attached to a [Paint] so that
 * updating or detaching a node releases native memory deterministically instead of waiting
 * for JVM GC finalizers.
 */
internal expect class ManagedPaintEffects() {
    fun setBlur(paint: Paint, radius: Float)
    fun setRuntimeShader(paint: Paint, runtimeShader: RuntimeShader?)
    fun release(paint: Paint)
}
