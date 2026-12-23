package com.music.violence.ui.effects

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class UiEffectsConfigTest {

    @Test
    fun bitmaskRoundTripsEveryFlag() {
        val allOn = UiEffectsConfig.fromMask(UiEffectsConfig.ALL_ON_MASK)
        assertEquals(UiEffectsConfig.TOTAL_COUNT, allOn.enabledCount)
        assertEquals(UiEffectsConfig.ALL_ON_MASK, allOn.toMask())

        val single = UiEffectsConfig.fromMask(UiEffectsConfig.BIT_DITHER or UiEffectsConfig.BIT_SHINY_TEXT)
        assertEquals(2, single.enabledCount)
        assertTrue(single.dither)
        assertTrue(single.shinyText)
        assertFalse(single.pixelCard)
    }

    @Test
    fun retiredEffectsAreDroppedFromASavedMask() {
        // Bits 3 (Noise) and 12 (Gooey Nav) used to be effects: a mask saved with them keeps the rest.
        val saved = UiEffectsConfig.BIT_DITHER or (1 shl 3) or (1 shl 12)
        assertEquals(UiEffectsConfig.BIT_DITHER, UiEffectsConfig.sanitized(saved))
        assertEquals(UiEffectsConfig.BIT_DITHER, UiEffectsConfig.fromMask(saved).toMask())
    }

    @Test
    fun bayerAndCellHashStayInUnitRange() {
        for (y in 0 until 4) {
            for (x in 0 until 4) {
                val threshold = ReactBitsMath.bayer4(x, y)
                assertTrue(threshold in 0f..<1f)
                val h = ReactBitsMath.cellHash(x, y, seed = 7)
                assertTrue(h in 0f..1f)
            }
        }
    }

    @Test
    fun scrambleStepRevealsPrefixAndPreservesPunctuation() {
        val input = "Top Picks!"
        val partial = ReactBitsMath.scrambleStep(input, revealedCount = 4, tick = 3)
        assertEquals(input.length, partial.length)
        assertTrue(partial.startsWith("Top "))
        assertEquals('!', partial.last())
        assertEquals(input, ReactBitsMath.scrambleStep(input, revealedCount = input.length, tick = 5))
    }

    @Test
    fun interpolateNumbersPreservesFormattingAndPunctuation() {
        assertEquals("0", ReactBitsMath.interpolateNumbers("420", 0f))
        assertEquals("210", ReactBitsMath.interpolateNumbers("420", 0.5f))
        assertEquals("420", ReactBitsMath.interpolateNumbers("420", 1f))
        assertEquals("#5", ReactBitsMath.interpolateNumbers("#10", 0.5f))
        assertEquals("1,000", ReactBitsMath.interpolateNumbers("2,000", 0.5f))
        assertEquals("1h 15m", ReactBitsMath.interpolateNumbers("2h 30m", 0.5f))
        assertEquals("Top Artist", ReactBitsMath.interpolateNumbers("Top Artist", 0.5f))
    }

    @Test
    fun shuffledIndicesProducesFullPermutation() {
        val perm = ReactBitsMath.shuffledIndices(64, seed = 42)
        assertEquals(64, perm.size)
        assertEquals((0 until 64).toSet(), perm.toSet())
    }
}
