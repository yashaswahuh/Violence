package com.music.violence.style

import com.music.violence.ui.violencestyle.AccentMath
import com.music.violence.ui.violencestyle.AccentPreset
import com.music.violence.ui.violencestyle.PixelfallColors
import com.music.violence.ui.violencestyle.PixelfallLayout
import com.music.violence.ui.violencestyle.PixelfallPalette
import com.music.violence.ui.violencestyle.PixelfallPalettes
import com.music.violence.ui.violencestyle.PixelfallRenderer
import com.music.violence.ui.violencestyle.StyleAccentSource
import com.music.violence.ui.violencestyle.StyleIntensity
import com.music.violence.ui.violencestyle.StyleMotion
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class PixelfallTest {

    private val palettes: List<PixelfallPalette> =
        AccentPreset.entries.map { PixelfallPalettes.from(it.argb) } +
            AccentPreset.entries.map { PixelfallPalettes.fromTrueArtwork(it.argb) } +
            listOf(
                PixelfallPalettes.NEUTRAL,
                PixelfallPalettes.from(0xFFFF1E5C.toInt()),
                PixelfallPalettes.from(0xFFF2C230.toInt(), listOf(0xFF3F7BFF.toInt())),
                PixelfallPalettes.fromTrueArtwork(0xFF2FBF71.toInt(), listOf(0xFFF2C230.toInt(), 0xFF1B5E20.toInt(), 0xFFFF8F00.toInt())),
            )

    private fun forEachGridSample(
        palette: PixelfallPalette,
        layout: PixelfallLayout,
        check: (v: Float, argb: Int) -> Unit,
    ) {
        val toned = PixelfallColors.tone(palette, layout)
        for (intensity in StyleIntensity.entries) {
            for (step in 0 until 8) {
                val seconds = step * 1.9
                for (gy in 0 until 24) {
                    val v = (gy + 0.5f) / 24f
                    for (gx in 0 until 12) {
                        val u = (gx + 0.5f) / 12f
                        check(v, PixelfallColors.sampleGlowAt(u, v, toned, layout, seconds, StyleMotion.NORMAL, intensity))
                    }
                }
            }
        }
    }

    @Test
    fun whiteTypeStaysReadableOnDarkPages() {
        val secondary = 0xFFC6C4D0.toInt()
        for (palette in palettes) {
            forEachGridSample(palette, PixelfallLayout.PAGE) { v, argb ->
                val white = AccentMath.contrastRatio(AccentMath.WHITE, argb)
                assertTrue(white >= 3.0, "$palette at v=$v: white contrast=$white")
                if (v >= 0.72f) {
                    assertTrue(white >= 7.0, "$palette at v=$v: lower white contrast=$white")
                    val grey = AccentMath.contrastRatio(secondary, argb)
                    assertTrue(grey >= 4.5, "$palette at v=$v: secondary contrast=$grey")
                }
            }
        }
    }

    @Test
    fun playerControlsStayReadable() {
        val secondary = 0xFFC6C4D0.toInt()
        for (palette in palettes) {
            forEachGridSample(palette, PixelfallLayout.PLAYER) { v, argb ->
                val white = AccentMath.contrastRatio(AccentMath.WHITE, argb)
                assertTrue(white >= 3.0, "$palette at v=$v: white contrast=$white")
                if (v >= 0.56f) {
                    assertTrue(white >= 7.0, "$palette at v=$v: control contrast=$white")
                    val grey = AccentMath.contrastRatio(secondary, argb)
                    assertTrue(grey >= 4.5, "$palette at v=$v: secondary control contrast=$grey")
                }
            }
        }
    }

    @Test
    fun darkInkStaysReadableOnLightPages() {
        val ink = 0xFF16131C.toInt()
        for (palette in palettes) {
            forEachGridSample(palette, PixelfallLayout.PAGE_LIGHT) { v, argb ->
                val contrast = AccentMath.contrastRatio(ink, argb)
                assertTrue(contrast >= 4.5, "$palette at v=$v: light ink contrast=$contrast")
            }
        }
    }

    @Test
    fun greyArtworkProducesNeutralPalette() {
        assertEquals(PixelfallPalettes.NEUTRAL, PixelfallPalettes.from(0xFF808080.toInt()))
        assertEquals(PixelfallPalettes.NEUTRAL, PixelfallPalettes.from(AccentMath.WHITE, listOf(0xFFE5384F.toInt())))
    }

    @Test
    fun secondChromaticSwatchDrivesDeepGlowHue() {
        val pink = 0xFFFF1E5C.toInt()
        val cyan = 0xFF26C6DA.toInt()
        val palette = PixelfallPalettes.from(pink, listOf(0xFF101010.toInt(), cyan))
        assertTrue(AccentMath.hueDistance(AccentMath.toHsl(palette.deepGlow).h, AccentMath.toHsl(cyan).h) < 3f)
        assertTrue(AccentMath.hueDistance(AccentMath.toHsl(palette.vivid).h, AccentMath.toHsl(pink).h) < 3f)
    }

    @Test
    fun resolveHonorsAccentSource() {
        val song = PixelfallPalettes.from(0xFF2FBF71.toInt())
        val custom = 0xFF3F7BFF.toInt()
        val device = 0xFFE5384F.toInt()
        assertEquals(song, PixelfallPalettes.resolve(StyleAccentSource.FROM_SONG, song, device, custom))
        assertEquals(PixelfallPalettes.from(device), PixelfallPalettes.resolve(StyleAccentSource.FROM_SONG, null, device, custom))
        assertEquals(PixelfallPalettes.from(device), PixelfallPalettes.resolve(StyleAccentSource.FROM_DEVICE, song, device, custom))
        assertEquals(PixelfallPalettes.from(custom), PixelfallPalettes.resolve(StyleAccentSource.CUSTOM, song, device, custom))
    }

    @Test
    fun softwareRendererIsStaticWhenMotionOffAndAnimatedWhenNormal() {
        val palette = PixelfallPalettes.from(0xFFFF1E5C.toInt())
        val w = 48
        val h = 96
        val stillA = PixelfallRenderer.render(palette, PixelfallLayout.PAGE, w, h, 0.0, StyleMotion.OFF, StyleIntensity.MEDIUM)
        val stillB = PixelfallRenderer.render(palette, PixelfallLayout.PAGE, w, h, 42.0, StyleMotion.OFF, StyleIntensity.MEDIUM)
        assertContentEquals(stillA, stillB)

        val animA = PixelfallRenderer.render(palette, PixelfallLayout.PAGE, w, h, 0.0, StyleMotion.NORMAL, StyleIntensity.MEDIUM)
        val animB = PixelfallRenderer.render(palette, PixelfallLayout.PAGE, w, h, 3.5, StyleMotion.NORMAL, StyleIntensity.MEDIUM)
        assertFalse(animA.contentEquals(animB))
    }

    @Test
    fun visualizerColumnsMoveVerticallyUpAndDownOverTime() {
        val palette = PixelfallPalettes.from(0xFFFF1E5C.toInt())
        val toned = PixelfallColors.tone(palette, PixelfallLayout.PAGE)
        val samples = (0 until 12).map { step ->
            PixelfallColors.sampleGlowAt(0.42f, 0.42f, toned, PixelfallLayout.PAGE, step * 0.35, StyleMotion.NORMAL, StyleIntensity.MEDIUM)
        }
        assertTrue(samples.distinct().size > 3, "Expected vertical visualizer pulses to vary color over time")
    }

    @Test
    fun trueArtworkMonochromeStaysInItsOwnHueFamily() {
        val green = 0xFF2FBF71.toInt()
        val palette = PixelfallPalettes.fromTrueArtwork(green)
        val greenHue = AccentMath.toHsl(green).h
        for (stop in listOf(palette.highlight, palette.soft, palette.vivid, palette.deepGlow, palette.floor)) {
            assertTrue(
                AccentMath.hueDistance(AccentMath.toHsl(stop).h, greenHue) < 40f,
                "Expected monochrome green cover stop to stay near green ($greenHue), got ${AccentMath.toHsl(stop).h}",
            )
        }
    }

    @Test
    fun trueArtworkMultiColorPreservesExtractedHues() {
        val emerald = 0xFF2FBF71.toInt()
        val gold = 0xFFF2C230.toInt()
        val deepTeal = 0xFF006064.toInt()
        val coral = 0xFFFF7043.toInt()
        val palette = PixelfallPalettes.fromTrueArtwork(emerald, listOf(deepTeal, gold, coral))
        assertTrue(AccentMath.hueDistance(AccentMath.toHsl(palette.vivid).h, AccentMath.toHsl(emerald).h) < 3f)
        assertTrue(AccentMath.hueDistance(AccentMath.toHsl(palette.deepGlow).h, AccentMath.toHsl(deepTeal).h) < 3f)
        assertTrue(AccentMath.hueDistance(AccentMath.toHsl(palette.soft).h, AccentMath.toHsl(gold).h) < 3f)
        assertTrue(AccentMath.hueDistance(AccentMath.toHsl(palette.highlight).h, AccentMath.toHsl(coral).h) < 3f)
        assertEquals(PixelfallPalettes.NEUTRAL, PixelfallPalettes.fromTrueArtwork(0xFF808080.toInt(), listOf(0xFF202020.toInt())))
    }
}
