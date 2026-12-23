/*
 * Desktop port of Kyant0/backdrop v2.0.2 (io.github.kyant0:backdrop)
 * https://github.com/Kyant0/AndroidLiquidGlass — Copyright 2025 Kyant0, Apache License 2.0
 */
package com.music.violence.ui.components.backdrop

internal expect fun isSkiaRuntimeShaderSupported(): Boolean

fun isRenderEffectSupported(): Boolean = true

fun isRuntimeShaderSupported(): Boolean = isSkiaRuntimeShaderSupported()
