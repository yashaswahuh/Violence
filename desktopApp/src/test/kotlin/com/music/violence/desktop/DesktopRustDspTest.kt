package com.music.violence.desktop

import com.music.violence.playback.EqCurve
import com.music.violence.playback.EqLayout
import com.music.violence.playback.audio.NativeAudioDsp
import com.music.violence.playback.autoeq.AutoEqEngine
import com.music.violence.playback.autoeq.AutoEqFilter
import com.music.violence.playback.autoeq.AutoEqFilterType
import com.music.violence.playback.autoeq.AutoEqProfile
import com.music.violence.playback.crossfeed.CrossfeedEngine
import com.music.violence.playback.crossfeed.CrossfeedPreset
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.log10
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertTrue

class DesktopRustDspTest {

    @BeforeTest
    fun installNativeLoader() {
        NativeAudioDsp.install {
            DesktopAnalysisRuntime.loadNative(NativeAudioDsp.LIBRARY_NAME)
        }
    }

    @Test
    fun nativeLibraryLoadsFromDesktopResources() {
        assertTrue(NativeAudioDsp.available, "Expected violence_rust native library to load on desktop JVM")
    }

    @Test
    fun desktopEqualizerBoostsAndLimitsInRust() {
        assertTrue(NativeAudioDsp.available)
        val eq = DesktopEqualizer()
        val gains = FloatArray(EqLayout.SLOTS).also { it[3] = 12f }
        val qs = FloatArray(EqLayout.SLOTS) { 0.707f }.also { it[3] = 1f }
        eq.setTuning(enabled = true, curve = EqCurve(gains, qs, preampDb = 0f), balance = 0f)
        eq.configure(channels = 2, sampleRate = 48_000)

        val frames = 4_096
        val buf = FloatArray(frames * 2)
        for (f in 0 until frames) {
            val s = (0.7 * sin(2.0 * PI * 1_000.0 * f / 48_000.0)).toFloat()
            buf[f * 2] = s
            buf[f * 2 + 1] = s
        }
        eq.process(buf, buf.size)

        val maxPeak = buf.maxOf { abs(it) }
        assertTrue(maxPeak <= 0.99f, "Peak limiter should clamp output, got $maxPeak")
        assertTrue(maxPeak > 0.8f, "Boosted signal should remain loud, got $maxPeak")
    }

    @Test
    fun desktopSpatialAudioWidensStereoInRust() {
        assertTrue(NativeAudioDsp.available)
        val spatial = DesktopSpatialAudio(channels = 2, sampleRate = 48_000)
        spatial.enabled = true

        val frames = 1_024
        val buf = FloatArray(frames * 2)
        for (f in 0 until frames) {
            buf[f * 2] = (0.5 * sin(2.0 * PI * 440.0 * f / 48_000.0)).toFloat()
            buf[f * 2 + 1] = 0f
        }
        spatial.process(buf, buf.size)

        val rightEnergy = (0 until frames).sumOf { (buf[it * 2 + 1] * buf[it * 2 + 1]).toDouble() }
        assertTrue(rightEnergy > 0.1, "Spatial widener should produce crossfeed/side energy on right channel")
    }

    @Test
    fun desktopRateConverterResamples48kTo44k1InRust() {
        assertTrue(NativeAudioDsp.available)
        val conv = DesktopRateConverter(fromRate = 48_000, toRate = 44_100, channels = 2)
        val inFrames = 4_800
        val input = FloatArray(inFrames * 2)
        for (f in 0 until inFrames) {
            val s = sin(2.0 * PI * 1_000.0 * f / 48_000.0).toFloat()
            input[f * 2] = s
            input[f * 2 + 1] = -s
        }
        val out = conv.process(input, input.size)
        assertTrue(conv.outputCount > 4_000 * 2, "Expected >4000 stereo frames, got ${conv.outputCount / 2}")
        val mid = 2_000
        val expected = sin(2.0 * PI * 1_000.0 * mid / 44_100.0).toFloat()
        assertTrue(abs(out[mid * 2] - expected) < 0.01f, "L mismatch: ${out[mid * 2]} vs $expected")
        assertTrue(abs(out[mid * 2 + 1] + expected) < 0.01f, "R mismatch: ${out[mid * 2 + 1]} vs ${-expected}")
    }

    @Test
    fun desktopAudioSpeedStretchesWithRustWsola() {
        assertTrue(NativeAudioDsp.available)
        val speed = DesktopAudioSpeed(channels = 2, sampleRate = 48_000)
        speed.speed = 1.25f

        val frames = 16_384
        val input = FloatArray(frames * 2)
        for (f in 0 until frames) {
            val s = (0.5 * sin(2.0 * PI * 440.0 * f / 48_000.0)).toFloat()
            input[f * 2] = s
            input[f * 2 + 1] = s
        }
        val out = speed.process(input, input.size)
        assertTrue(speed.outputCount > 0, "Expected stretched samples")
        var maxSample = 0f
        for (i in 0 until speed.outputCount) {
            val v = out[i]
            assertTrue(v.isFinite(), "Non-finite sample at $i")
            if (abs(v) > maxSample) maxSample = abs(v)
        }
        assertTrue(maxSample > 0.2f, "Stretched output should remain audible, got $maxSample")
    }

    @Test
    fun sharedAutoEqAndCrossfeedRunInRust() {
        assertTrue(NativeAudioDsp.available)
        val autoEq = AutoEqEngine()
        autoEq.setProfile(
            enabled = true,
            profile = AutoEqProfile(
                model = "Test",
                source = "Test",
                category = "over-ear",
                preampDb = 0f,
                filters = listOf(AutoEqFilter(AutoEqFilterType.PEAKING, 1_000f, 6f, 1f)),
            ),
        )
        autoEq.configure(channels = 2, sampleRate = 48_000)

        val frames = 24_000
        val buf = FloatArray(frames * 2)
        for (f in 0 until frames) {
            val s = (0.1 * sin(2.0 * PI * 1_000.0 * f / 48_000.0)).toFloat()
            buf[f * 2] = s
            buf[f * 2 + 1] = s
        }
        autoEq.process(buf, buf.size)

        var re = 0.0
        var im = 0.0
        val start = frames / 2
        val count = frames - start
        for (f in start until frames) {
            val s = buf[f * 2].toDouble()
            val phase = 2.0 * PI * 1_000.0 * f / 48_000.0
            re += s * cos(phase)
            im += s * sin(phase)
        }
        val amp = 2.0 * sqrt(re * re + im * im) / count
        val db = 20.0 * log10(amp / 0.1)
        assertTrue(abs(db - 6.0) < 0.35, "Expected ~6 dB AutoEQ boost, got $db dB")

        val cf = CrossfeedEngine()
        cf.configure(channels = 2, sampleRate = 48_000)
        cf.setParameters(enabled = true, preset = CrossfeedPreset.NATURAL)
        val mono = FloatArray(4_096 * 2) { 0.5f }
        cf.process(mono, mono.size)
        assertTrue(abs(mono[4_095 * 2] - 0.5f) < 0.01f, "Crossfeed mono identity drifted")
    }
}
