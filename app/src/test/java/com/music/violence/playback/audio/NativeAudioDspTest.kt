package com.music.violence.playback.audio

import com.music.violence.playback.EqualizerProcessor
import com.music.violence.playback.LoudnessProcessor
import com.music.violence.playback.SpatialAudioProcessor
import com.music.violence.playback.TransitionFilterProcessor
import com.music.violence.playback.autoeq.AutoEqFilter
import com.music.violence.playback.autoeq.AutoEqFilterType
import com.music.violence.playback.autoeq.AutoEqProfile
import com.music.violence.playback.crossfeed.CrossfeedPreset
import com.music.violence.playback.manualCurve
import com.music.violence.playback.smart.VersionAudioAligner
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.sin

class NativeAudioDspTest {

    @Test
    fun rustBridgeExercisesEveryAudioKernelCleanly() {
        if (System.getenv("VIOLENCE_REQUIRE_RUST_NATIVE") == "1") {
            assertTrue("Expected violence_rust native library to load", NativeAudioDsp.available)
        }
        if (!NativeAudioDsp.available) return

        // 1. PcmBoundary direct decode + encode round-trip (16-bit)
        val inBuf = ByteBuffer.allocateDirect(8 * 2).order(ByteOrder.LITTLE_ENDIAN)
        val expected = shortArrayOf(-32768, -1000, 0, 1000, 12345, -12345, 32767, 42)
        expected.forEach { inBuf.putShort(it) }
        inBuf.flip()
        val block = AudioBlock(channelCount = 2, capacityFrames = 4)
        assertEquals(4, PcmBoundary.decode(inBuf, PcmEncoding.PCM_16BIT, block))
        val outBuf = ByteBuffer.allocateDirect(8 * 2).order(ByteOrder.LITTLE_ENDIAN)
        assertEquals(4, PcmBoundary.encode(block, PcmEncoding.PCM_16BIT, outBuf))
        outBuf.flip()
        for (i in expected.indices) {
            assertEquals("sample $i", expected[i], outBuf.short)
        }

        // 2. Full DspChain (Spatial + Crossfeed + AutoEq + Equalizer + Transition + Loudness)
        val spatial = SpatialAudioProcessor().apply { enabled = true }
        val crossfeed = CrossfeedProcessor().apply { setParameters(true, CrossfeedPreset.NATURAL) }
        val autoEq = AutoEqProcessor().apply {
            setProfile(
                true,
                AutoEqProfile(
                    model = "Test",
                    source = "Test",
                    category = "over-ear",
                    preampDb = -2f,
                    filters = listOf(AutoEqFilter(AutoEqFilterType.PEAKING, 1000f, 3f, 1.4f)),
                ),
            )
        }
        val eq = EqualizerProcessor().apply {
            setTuning(true, manualCurve(listOf(3f, 0f, 0f, 2f, 0f, 0f, -1f)), 0f)
        }
        val transition = TransitionFilterProcessor().apply {
            setCutoffs(4000f, 120f)
            setEcho(0.25f, 0.5f, 0.8f)
        }
        val loudness = LoudnessProcessor().apply {
            gainFor = { 1.1f }
            track("t1", null)
        }
        val chain = DspChain(spatial, crossfeed, autoEq, eq, transition, loudness)
        chain.configure(48_000, 2)

        val dspBlock = AudioBlock(channelCount = 2, capacityFrames = 512)
        for (f in 0 until 512) {
            val s = (0.4 * sin(2.0 * PI * 440.0 * f / 48_000.0)).toFloat()
            dspBlock.samples[f * 2] = s
            dspBlock.samples[f * 2 + 1] = s * 0.8f
        }
        dspBlock.reset(512)
        chain.process(dspBlock)
        var maxMag = 0f
        for (i in 0 until dspBlock.sampleCount) {
            val v = dspBlock.samples[i]
            assertTrue("non-finite DSP output at $i: $v", v.isFinite())
            if (abs(v) > maxMag) maxMag = abs(v)
        }
        assertTrue("expected non-silent DSP output", maxMag > 0.01f)
        assertTrue("expected limiter ceiling respected, max=$maxMag", maxMag <= 1.0f)

        // 3. VersionAudioAligner FFT correlation
        val src = FloatArray(600) { sin(it * 0.13).toFloat().let { x -> x * x } }
        val lag = 45
        val tgt = FloatArray(600) { idx -> if (idx >= lag) src[idx - lag] else 0f }
        val corr = VersionAudioAligner.crossCorrelate(src, tgt)
        assertEquals(lag, corr.lagFrames)
        assertTrue("expected high correlation, got ${corr.confidence}", corr.confidence > 0.95)
    }
}
