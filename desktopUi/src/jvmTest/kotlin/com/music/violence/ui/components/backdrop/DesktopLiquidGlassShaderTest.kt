package com.music.violence.ui.components.backdrop

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import com.music.violence.ui.components.backdrop.backdrops.layerBackdrop
import com.music.violence.ui.components.backdrop.backdrops.rememberLayerBackdrop
import com.music.violence.ui.components.backdrop.internal.AmbientHighlightShaderString
import com.music.violence.ui.components.backdrop.internal.DefaultHighlightShaderString
import com.music.violence.ui.components.backdrop.internal.InteractiveSpotShaderString
import com.music.violence.ui.components.backdrop.internal.RoundedRectRefractionShaderString
import com.music.violence.ui.components.backdrop.internal.RoundedRectRefractionWithDispersionShaderString
import com.music.violence.ui.components.backdrop.internal.RuntimeShaderEffect
import com.music.violence.ui.eglass.ENHANCED_GLASS_SHADER
import com.music.violence.ui.eglass.GlassOpticsPresets
import com.music.violence.ui.eglass.LocalDesktopEnhancedGlass
import com.music.violence.ui.eglass.PlatformGlassRenderer
import com.music.violence.ui.eglass.shapeLens
import com.music.violence.ui.violencestyle.LocalDesktopBackgroundBackdrop
import com.music.violence.ui.violencestyle.LocalDesktopContentBackdrop
import com.music.violence.ui.violencestyle.LocalDesktopLiquidGlassEnabled
import com.music.violence.ui.violencestyle.desktopLiquidPageTile
import com.music.violence.ui.violencestyle.desktopLiquidPanel
import com.music.violence.ui.violencestyle.desktopLiquidPill
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

class DesktopLiquidGlassShaderTest {

    @Test
    fun allLiquidGlassSkslShadersCompileOnSkiko() {
        assertTrue(isRenderEffectSupported())
        assertTrue(isRuntimeShaderSupported())

        val shaders = listOf(
            RoundedRectRefractionShaderString,
            RoundedRectRefractionWithDispersionShaderString,
            DefaultHighlightShaderString,
            AmbientHighlightShaderString,
            InteractiveSpotShaderString,
        )
        shaders.forEach { source ->
            val effect = SkiaRuntimeEffectCache.obtain(source)
            assertNotNull(effect)
        }
    }

    @Test
    fun runtimeEffectCacheDeduplicatesCompilation() {
        val first = SkiaRuntimeEffectCache.obtain(RoundedRectRefractionShaderString)
        val second = SkiaRuntimeEffectCache.obtain(RoundedRectRefractionShaderString)
        assertSame(first, second)
    }

    @Test
    fun runtimeShaderBindsAllUniformsAndBuildsImageFilterAndShader() {
        val refraction = RuntimeShader(RoundedRectRefractionWithDispersionShaderString)
        try {
            refraction.setFloatUniform("size", 240f, 64f)
            refraction.setFloatUniform("offset", 0f, 0f)
            refraction.setFloatUniform("cornerRadii", floatArrayOf(32f, 32f, 32f, 32f))
            refraction.setFloatUniform("refractionHeight", 14f)
            refraction.setFloatUniform("refractionAmount", -22f)
            refraction.setFloatUniform("depthEffect", 1f)
            refraction.setFloatUniform("chromaticAberration", 1f)
            val renderEffect = RuntimeShaderEffect(refraction, "content")
            assertNotNull(renderEffect.asSkiaImageFilter())
        } finally {
            refraction.close()
        }

        val highlight = RuntimeShader(DefaultHighlightShaderString)
        try {
            highlight.setFloatUniform("size", 240f, 64f)
            highlight.setFloatUniform("cornerRadii", floatArrayOf(32f, 32f, 32f, 32f))
            highlight.setColorUniform("color", Color.White.copy(alpha = 0.5f))
            highlight.setFloatUniform("angle", 0.7853982f)
            highlight.setFloatUniform("falloff", 1.15f)
            val skiaShader = highlight.asSkikoRuntimeShader().makeShader()
            assertNotNull(skiaShader)
            skiaShader.close()
        } finally {
            highlight.close()
        }

        val spotlight = RuntimeShader(InteractiveSpotShaderString)
        try {
            spotlight.setFloatUniform("size", 240f, 64f)
            spotlight.setColorUniform("color", Color.White.copy(alpha = 0.16f))
            spotlight.setFloatUniform("radius", 96f)
            spotlight.setFloatUniform("position", 120f, 32f)
            val skiaShader = spotlight.asSkikoRuntimeShader().makeShader()
            assertNotNull(skiaShader)
            skiaShader.close()
        } finally {
            spotlight.close()
        }
    }

    @Test
    fun backdropEffectScopeScalesDensityAndSizeTogether() {
        val shape = RoundedCornerShape(22)
        val scope = object : BackdropEffectScopeImpl() {
            override val shape: Shape = shape
        }

        // Simulate a 600x400 px draw scope at 2.0f density and 0.25f backdropScale
        val fakeDrawScope = object : DrawScope by androidx.compose.ui.graphics.drawscope.CanvasDrawScope() {
            override val density: Float = 2.0f
            override val fontScale: Float = 1.0f
            override val size: Size = Size(600f, 400f)
            override val layoutDirection: LayoutDirection = LayoutDirection.Ltr
        }
        assertTrue(scope.update(fakeDrawScope, contentScale = 0.25f))
        assertEquals(150f, scope.size.width, 0.001f)
        assertEquals(100f, scope.size.height, 0.001f)
        assertEquals(0.5f, scope.density, 0.001f)

        // Ensure fixed-Dp value converts consistently at scaled density
        val radiusPx = with(scope as Density) { 16.0f * density }
        assertEquals(8.0f, radiusPx, 0.001f)
    }

    @Test
    fun desktopLiquidPanelRendersChildContentOverLayerBackdrop() {
        val scene = ImageComposeScene(width = 800, height = 600, density = Density(1f)) {
            val bgBackdrop = rememberLayerBackdrop(enabled = true)
            CompositionLocalProvider(
                LocalDesktopLiquidGlassEnabled provides true,
                LocalDesktopBackgroundBackdrop provides bgBackdrop,
            ) {
                Box(Modifier.fillMaxSize().background(Color(0xFF202020))) {
                    Box(Modifier.fillMaxSize().layerBackdrop(bgBackdrop)) {
                        Box(Modifier.fillMaxSize().background(Color(0xFF202020)))
                    }
                    Row(Modifier.fillMaxSize()) {
                        Box(
                            Modifier
                                .width(260.dp)
                                .fillMaxHeight()
                                .padding(start = 12.dp, top = 12.dp, bottom = 12.dp)
                                .desktopLiquidPanel(shape = RoundedCornerShape(22.dp)),
                        ) {
                            Box(Modifier.padding(24.dp).size(100.dp).background(Color.White))
                        }
                    }
                }
            }
        }
        try {
            // Render two frames so global positions + backdrop layer are populated
            scene.render(0L)
            val image = scene.render(16_000_000L)
            val bitmap = org.jetbrains.skia.Bitmap.makeFromImage(image)
            try {
                // Sample inside the white child box at (60, 60) -> padding(12) + padding(24) = 36..136
                val childPixel = bitmap.getColor(80, 80)
                val r = (childPixel shr 16) and 0xFF
                val g = (childPixel shr 8) and 0xFF
                val b = childPixel and 0xFF
                assertTrue(
                    "Expected white child inside desktopLiquidPanel to be visible, got rgb=($r,$g,$b)",
                    r > 200 && g > 200 && b > 200,
                )
            } finally {
                bitmap.close()
                image.close()
            }
        } finally {
            scene.close()
        }
    }

    @Test
    fun enhancedLiquidGlassShaderCompilesAndRendersAllDesktopVariants() {
        val effect = SkiaRuntimeEffectCache.obtain(ENHANCED_GLASS_SHADER)
        assertNotNull(effect)
        assertSame(effect, SkiaRuntimeEffectCache.obtain(ENHANCED_GLASS_SHADER))

        // Verify PlatformGlassRenderer builds a valid Skia ImageFilter for both blurred and crisp optics
        val renderer = PlatformGlassRenderer()
        try {
            val density = Density(1f)
            val lens = with(density) {
                shapeLens(RoundedCornerShape(24.dp), Size(320f, 64f), GlassOpticsPresets.bar(dark = true))
            }
            val filter = renderer.buildBackdropEffect(
                density = density,
                frame = lens,
                scale = 1f,
                originX = 0f,
                originY = 0f,
                layerSize = Size(320f, 64f),
                floor = Color(0xFF0E0E12),
                seeThrough = 1f,
                blurSigmaPx = 2f,
            )
            assertNotNull(filter.asSkiaImageFilter())
        } finally {
            renderer.release()
        }

        // Render panel, pill, and page tile with Enhanced Liquid Glass enabled
        val scene = ImageComposeScene(width = 800, height = 600, density = Density(1f)) {
            val bgBackdrop = rememberLayerBackdrop(enabled = true)
            CompositionLocalProvider(
                LocalDesktopLiquidGlassEnabled provides true,
                LocalDesktopEnhancedGlass provides true,
                LocalDesktopBackgroundBackdrop provides bgBackdrop,
                LocalDesktopContentBackdrop provides bgBackdrop,
            ) {
                Box(Modifier.fillMaxSize().background(Color(0xFF141828))) {
                    Box(Modifier.fillMaxSize().layerBackdrop(bgBackdrop)) {
                        Box(Modifier.fillMaxSize().background(Color(0xFF283868)))
                    }
                    Row(Modifier.fillMaxSize()) {
                        Box(
                            Modifier
                                .width(260.dp)
                                .fillMaxHeight()
                                .padding(12.dp)
                                .desktopLiquidPanel(shape = RoundedCornerShape(22.dp)),
                        ) {
                            Box(Modifier.padding(24.dp).size(100.dp).background(Color.White))
                        }
                        Box(
                            Modifier
                                .padding(20.dp)
                                .size(220.dp, 64.dp)
                                .desktopLiquidPill(shape = RoundedCornerShape(32.dp), interactive = true),
                        ) {
                            Box(Modifier.padding(16.dp).size(32.dp).background(Color.White))
                        }
                        Box(
                            Modifier
                                .padding(20.dp)
                                .size(140.dp, 64.dp)
                                .desktopLiquidPageTile(shape = RoundedCornerShape(18.dp), onClick = {}),
                        ) {
                            Box(Modifier.padding(16.dp).size(24.dp).background(Color.White))
                        }
                    }
                }
            }
        }
        try {
            scene.render(0L)
            val image = scene.render(16_000_000L)
            val bitmap = org.jetbrains.skia.Bitmap.makeFromImage(image)
            try {
                // White child inside Enhanced Liquid Glass panel
                val panelChild = bitmap.getColor(80, 80)
                val pr = (panelChild shr 16) and 0xFF
                val pg = (panelChild shr 8) and 0xFF
                val pb = panelChild and 0xFF
                assertTrue(
                    "Expected white child inside Enhanced Liquid Glass panel, got rgb=($pr,$pg,$pb)",
                    pr > 200 && pg > 200 && pb > 200,
                )
                // Glass body outside child should refract the blue backdrop rather than be pure black
                val glassPixel = bitmap.getColor(200, 300)
                val gb = glassPixel and 0xFF
                assertTrue(
                    "Expected refracted blue backdrop through Enhanced Liquid Glass panel, got b=$gb",
                    gb > 20,
                )
            } finally {
                bitmap.close()
                image.close()
            }
        } finally {
            scene.close()
        }
    }
}
