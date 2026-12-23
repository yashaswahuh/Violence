package com.music.violence.playback.audio

import com.music.violence.playback.SingModeState
import kotlin.math.PI
import kotlin.math.exp

/**
 * Real-time Mid/Side vocal-band attenuator for opt-in Sing Mode.
 * Uses an exact phase-complementary 1st-order crossover at 180 Hz on the Mid channel
 * (`mid = bass + midHigh`), attenuating `midHigh` with a perceptual quadratic taper while
 * preserving mono sub-bass (< 180 Hz) and stereo accompaniment (`Side`).
 * Self-bypasses byte-identically when [SingModeState.enabled] is false.
 */
class VocalDuckProcessor : FloatAudioProcessor {

    private var sampleRate: Int = 48_000
    private var channelCount: Int = 2
    private var bassAlpha: Double = 0.023
    private var bassState: Double = 0.0
    private var smoothedLevel: Float = 1.0f

    val isActive: Boolean
        get() = SingModeState.enabled.value &&
            SingModeState.vocalLevel.value < 0.99f &&
            channelCount >= 2

    override fun configure(sampleRate: Int, channelCount: Int) {
        this.sampleRate = if (sampleRate > 0) sampleRate else 48_000
        this.channelCount = channelCount
        bassAlpha = 1.0 - exp(-2.0 * PI * BASS_CUTOFF_HZ / this.sampleRate)
        reset()
    }

    override fun process(block: AudioBlock) {
        if (block.frameCount == 0 || channelCount < 2) return
        val enabled = SingModeState.enabled.value
        val targetLevel = if (enabled) SingModeState.vocalLevel.value.coerceIn(0f, 1f) else 1.0f
        if (!enabled && smoothedLevel >= 0.999f) {
            return
        }

        val samples = block.samples
        val frames = block.frameCount
        val stride = channelCount
        val slew = 0.004f

        for (f in 0 until frames) {
            smoothedLevel += (targetLevel - smoothedLevel) * slew
            val idx = f * stride
            val l = samples[idx].toDouble()
            val r = samples[idx + 1].toDouble()
            val mid = 0.5 * (l + r)
            val side = 0.5 * (l - r)

            // Exact complementary crossover: bass + midHigh == mid (zero phase inversion).
            bassState += bassAlpha * (mid - bassState)
            val bass = bassState
            val midHigh = mid - bass

            // Quadratic taper makes the slider feel linear in perceived loudness.
            val vocalGain = (smoothedLevel * smoothedLevel).toDouble()
            val sideBoost = 1.0 + (1.0 - smoothedLevel) * 0.28
            val newMid = bass + midHigh * vocalGain
            val newSide = side * sideBoost

            samples[idx] = (newMid + newSide).toFloat()
            samples[idx + 1] = (newMid - newSide).toFloat()
        }
    }

    @Suppress("DEPRECATION")
    override fun flush() = reset()

    override fun reset() {
        bassState = 0.0
        smoothedLevel = if (SingModeState.enabled.value) SingModeState.vocalLevel.value else 1.0f
    }

    private companion object {
        const val BASS_CUTOFF_HZ = 180.0
    }
}
