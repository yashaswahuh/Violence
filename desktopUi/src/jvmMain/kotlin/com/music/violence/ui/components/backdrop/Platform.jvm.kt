/*
 * Desktop port of Kyant0/backdrop v2.0.2 (io.github.kyant0:backdrop)
 * https://github.com/Kyant0/AndroidLiquidGlass — Copyright 2025 Kyant0, Apache License 2.0
 */
package com.music.violence.ui.components.backdrop

import com.music.violence.ui.components.backdrop.internal.RoundedRectRefractionShaderString
import org.jetbrains.skia.RuntimeEffect

private val runtimeShaderSupported: Boolean by lazy {
    runCatching {
        RuntimeEffect.makeForShader(RoundedRectRefractionShaderString).close()
        true
    }.getOrDefault(false)
}

internal actual fun isSkiaRuntimeShaderSupported(): Boolean = runtimeShaderSupported
