package com.music.violence.ui.violencestyle

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Pixelfall is the other look, used instead of Violence Style, and supplies its own background. */
class PixelfallRulesTest {

    private val pixelfallOn = StyleState.DISABLED.copy(pixelfall = true, motion = StyleMotion.NORMAL)

    @Test
    fun disabledByDefault() {
        assertFalse(StyleState.DISABLED.pixelfall)
    }

    @Test
    fun showsBackgroundEvenWhenStyleBackgroundIsOff() {
        val state = pixelfallOn.copy(background = StyleBackground.OFF)
        assertTrue(state.showsBackground())
        assertTrue(StyleCapabilityRules.backgroundClockMayRun(state, appInForeground = true, playerCoversPage = false))
    }

    @Test
    fun onlyOneOfTheStyleAndPixelfallIsKept() {
        assertEquals(false, StyleChoice.styleOn(savedStyle = true, savedPixelfall = true))
        assertEquals(true, StyleChoice.styleOn(savedStyle = true, savedPixelfall = false))
        assertEquals(false, StyleChoice.styleOn(savedStyle = false, savedPixelfall = true))
        assertEquals(false, StyleChoice.styleOn(savedStyle = false, savedPixelfall = false))
    }

    @Test
    fun pausesUnderSameCapabilityAndMotionRules() {
        val state = pixelfallOn
        assertFalse(StyleCapabilityRules.backgroundClockMayRun(state, appInForeground = false, playerCoversPage = false))
        assertFalse(StyleCapabilityRules.backgroundClockMayRun(state, appInForeground = true, playerCoversPage = true))
        assertFalse(StyleCapabilityRules.backgroundClockMayRun(state.copy(reduceMotion = true), true, false))
        assertFalse(StyleCapabilityRules.backgroundClockMayRun(state.copy(capability = StyleCapability.LITE), true, false))
    }
}
