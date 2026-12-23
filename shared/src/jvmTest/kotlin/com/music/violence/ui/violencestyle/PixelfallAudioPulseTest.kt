package com.music.violence.ui.violencestyle

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

class PixelfallAudioPulseTest {

    @Before
    fun setUp() {
        PixelfallAudioPulse.reset()
    }

    @Test
    fun `silence produces zero pulse and does not mutate buffer`() {
        val silence = FloatArray(1024) { 0f }
        val copy = silence.copyOf()

        PixelfallAudioPulse.onAudioBlock(silence, silence.size, 48_000, nowMs = 1_000L)

        assertArrayEquals(copy, silence, 0f)
        val sampled = PixelfallAudioPulse.sample(playing = true, nowMs = 1_020L)
        assertEquals(0f, sampled.energy, 0.0001f)
        assertEquals(0f, sampled.beat, 0.0001f)
    }

    @Test
    fun `transient louder than baseline boosts energy and beat`() {
        val quiet = FloatArray(1024) { 0.02f }
        repeat(8) { idx ->
            PixelfallAudioPulse.onAudioBlock(quiet, quiet.size, 48_000, nowMs = 1_000L + idx * 20L)
        }
        val punch = FloatArray(1024) { 0.45f }
        val copy = punch.copyOf()
        PixelfallAudioPulse.onAudioBlock(punch, punch.size, 48_000, nowMs = 1_200L)

        assertArrayEquals(copy, punch, 0f)
        val sampled = PixelfallAudioPulse.sample(playing = true, nowMs = 1_210L)
        assertTrue("Expected energy > 0, got ${sampled.energy}", sampled.energy > 0.1f)
        assertTrue("Expected beat > 0, got ${sampled.beat}", sampled.beat > 0.2f)
    }

    @Test
    fun `paused or stale samples decay to zero`() {
        val loud = FloatArray(1024) { 0.40f }
        PixelfallAudioPulse.onAudioBlock(loud, loud.size, 48_000, nowMs = 2_000L)

        val paused = PixelfallAudioPulse.sample(playing = false, nowMs = 2_010L)
        assertEquals(0f, paused.energy, 0.0001f)
        assertEquals(0f, paused.beat, 0.0001f)

        val stale = PixelfallAudioPulse.sample(playing = true, nowMs = 2_600L)
        assertEquals(0f, stale.energy, 0.0001f)
        assertEquals(0f, stale.beat, 0.0001f)
    }
}
