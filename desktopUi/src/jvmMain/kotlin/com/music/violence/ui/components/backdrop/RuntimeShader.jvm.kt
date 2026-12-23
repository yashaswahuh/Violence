/*
 * Desktop port of Kyant0/backdrop v2.0.2 (io.github.kyant0:backdrop)
 * https://github.com/Kyant0/AndroidLiquidGlass — Copyright 2025 Kyant0, Apache License 2.0
 */
package com.music.violence.ui.components.backdrop

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.colorspace.ColorSpaces
import org.jetbrains.skia.RuntimeEffect
import org.jetbrains.skia.RuntimeShaderBuilder
import java.util.concurrent.ConcurrentHashMap

/**
 * Process-wide cache of compiled SkSL [RuntimeEffect]s.
 *
 * Compiling a shader per modifier node wastes native memory and CPU when multiple glass surfaces
 * share the same refraction/highlight shaders. Here each unique SkSL string is compiled at most
 * once per process, and each node owns only a lightweight [RuntimeShaderBuilder].
 */
internal object SkiaRuntimeEffectCache {
    private val effects = ConcurrentHashMap<String, RuntimeEffect>()

    fun obtain(shaderString: String): RuntimeEffect =
        effects.computeIfAbsent(shaderString) { RuntimeEffect.makeForShader(it) }

    internal fun cachedCount(): Int = effects.size
}

actual fun RuntimeShader(shaderString: String): RuntimeShader {
    val effect = SkiaRuntimeEffectCache.obtain(shaderString)
    return SkikoRuntimeShader(RuntimeShaderBuilder(effect))
}

fun RuntimeShader.asSkikoRuntimeShader(): RuntimeShaderBuilder =
    (this as SkikoRuntimeShader).shader

internal class SkikoRuntimeShader(val shader: RuntimeShaderBuilder) : RuntimeShader {

    @Volatile
    private var closed = false

    override fun setFloatUniform(name: String, value: Float) {
        shader.uniform(name, value)
    }

    override fun setFloatUniform(name: String, value1: Float, value2: Float) {
        shader.uniform(name, value1, value2)
    }

    override fun setFloatUniform(name: String, value1: Float, value2: Float, value3: Float) {
        shader.uniform(name, value1, value2, value3)
    }

    override fun setFloatUniform(name: String, value1: Float, value2: Float, value3: Float, value4: Float) {
        shader.uniform(name, value1, value2, value3, value4)
    }

    override fun setFloatUniform(name: String, values: FloatArray) {
        shader.uniform(name, values)
    }

    override fun setIntUniform(name: String, value: Int) {
        shader.uniform(name, value)
    }

    override fun setIntUniform(name: String, value1: Int, value2: Int) {
        shader.uniform(name, value1, value2)
    }

    override fun setIntUniform(name: String, value1: Int, value2: Int, value3: Int) {
        shader.uniform(name, value1, value2, value3)
    }

    override fun setIntUniform(name: String, value1: Int, value2: Int, value3: Int, value4: Int) {
        shader.uniform(name, value1, value2, value3, value4)
    }

    override fun setIntUniform(name: String, values: IntArray) {
        throw UnsupportedOperationException("Setting int array uniforms is not supported on Skia RuntimeShader.")
    }

    override fun setColorUniform(name: String, color: Color) {
        val srgb = color.convert(ColorSpaces.ExtendedSrgb)
        val a = srgb.alpha
        shader.uniform(name, srgb.red * a, srgb.green * a, srgb.blue * a, a)
    }

    override fun close() {
        if (!closed) {
            closed = true
            runCatching { shader.close() }
        }
    }
}
