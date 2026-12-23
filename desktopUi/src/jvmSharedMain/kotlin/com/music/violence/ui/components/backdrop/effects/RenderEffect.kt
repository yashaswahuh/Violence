/*
 * Desktop port of Kyant0/backdrop v2.0.2 (io.github.kyant0:backdrop)
 * https://github.com/Kyant0/AndroidLiquidGlass — Copyright 2025 Kyant0, Apache License 2.0
 */
package com.music.violence.ui.components.backdrop.effects

import androidx.compose.ui.graphics.RenderEffect
import com.music.violence.ui.components.backdrop.BackdropEffectScope
import com.music.violence.ui.components.backdrop.RuntimeShader
import com.music.violence.ui.components.backdrop.internal.RuntimeShaderEffect
import com.music.violence.ui.components.backdrop.internal.chain
import com.music.violence.ui.components.backdrop.isRenderEffectSupported
import com.music.violence.ui.components.backdrop.isRuntimeShaderSupported

fun BackdropEffectScope.effect(effect: RenderEffect) {
    if (!isRenderEffectSupported()) return

    renderEffect = renderEffect.chain(effect)
}

fun BackdropEffectScope.runtimeShaderEffect(
    key: String,
    shaderString: String,
    uniformShaderName: String,
    block: RuntimeShader.() -> Unit
) {
    if (!isRuntimeShaderSupported()) return

    val effect =
        RuntimeShaderEffect(
            runtimeShader = obtainRuntimeShader(key, shaderString).apply(block),
            uniformShaderName = uniformShaderName
        )
    renderEffect = renderEffect.chain(effect)
}
