package com.music.violence.playback.audio

import com.music.violence.playback.SingModeState
import org.junit.After
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.sin

class VocalDuckProcessorTest {

    private val processor = VocalDuckProcessor()

    @Before
    fun setUp() {
        SingModeState.setEnabled(false)
        SingModeState.setVocalLevel(SingModeState.DEFAULT_VOCAL_LEVEL)
        processor.configure(48_000, 2)
    }

    @After
    fun tearDown() {
        SingModeState.setEnabled(false)
    }

    @Test
    fun `bypasses byte-identically when sing mode is disabled`() {
        val block = AudioBlock(channelCount = 2, capacityFrames = 512)
        block.setFrameCount(512)
        for (i in 0 until block.sampleCount) {
            block.samples[i] = sin(i * 0.05f) * 0.4f
        }
        val expected = block.samples.copyOf()

        processor.process(block)

        assertArrayEquals(expected, block.samples, 0f)
    }

    @Test
    fun `ducks center vocal band while preserving stereo side signal when enabled`() {
        SingModeState.setEnabled(true)
        SingModeState.setVocalLevel(0.0f)
        processor.configure(48_000, 2)

        val frames = 2048
        val block = AudioBlock(channelCount = 2, capacityFrames = frames)
        block.setFrameCount(frames)

        // 1 kHz center-panned vocal-band tone + 1 kHz stereo side tone
        val freq = 1000.0
        for (f in 0 until frames) {
            val mid = 0.5f * sin(2.0 * PI * freq * f / 48_000.0).toFloat()
            val side = 0.2f * sin(2.0 * PI * 300.0 * f / 48_000.0).toFloat()
            block.samples[f * 2] = mid + side
            block.samples[f * 2 + 1] = mid - side
        }

        processor.process(block)

        // Check tail after biquad settling + gain slew
        var midPeak = 0f
        var sidePeak = 0f
        for (f in 1500 until frames) {
            val l = block.samples[f * 2]
            val r = block.samples[f * 2 + 1]
            midPeak = maxOf(midPeak, abs(0.5f * (l + r)))
            sidePeak = maxOf(sidePeak, abs(0.5f * (l - r)))
        }
        assertTrue("Expected center 1 kHz vocal to be attenuated, midPeak=$midPeak", midPeak < 0.15f)
        assertTrue("Expected stereo side signal preserved, sidePeak=$sidePeak", sidePeak > 0.15f)
    }
}
