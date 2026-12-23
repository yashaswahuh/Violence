package com.music.violence.playback.audio

import com.music.violence.playback.autoeq.AutoEqEngine
import com.music.violence.playback.autoeq.AutoEqFilterType
import com.music.violence.playback.autoeq.AutoEqProfile

/**
 * Float32 AudioProcessor stage integrating [AutoEqEngine] into Violence's [DspChain].
 *
 * Implements high-precision, in-place parametric equalization for headphone calibration
 * with zero-cost bypass when disabled or flat.
 */
class AutoEqProcessor(
    val engine: AutoEqEngine = AutoEqEngine(),
) : FloatAudioProcessor {

    private class NativeTarget(
        val enabled: Boolean,
        val count: Int,
        val kinds: IntArray,
        val freqs: FloatArray,
        val gains: FloatArray,
        val qs: FloatArray,
        val preampDb: Float,
    ) {
        companion object {
            val BYPASS = NativeTarget(
                enabled = false,
                count = 0,
                kinds = IntArray(AutoEqEngine.MAX_FILTERS),
                freqs = FloatArray(AutoEqEngine.MAX_FILTERS) { 1000f },
                gains = FloatArray(AutoEqEngine.MAX_FILTERS),
                qs = FloatArray(AutoEqEngine.MAX_FILTERS) { 0.707f },
                preampDb = 0f,
            )
        }
    }

    @Volatile
    private var nativeHandle: Long = if (NativeAudioDsp.available) NativeAudioDsp.autoEqCreate() else 0L

    @Volatile
    private var target: NativeTarget = NativeTarget.BYPASS

    private var appliedTarget: NativeTarget? = null

    @Volatile
    private var nativeShaping: Boolean = false

    private fun syncTarget(h: Long, t: NativeTarget) {
        if (t === appliedTarget) return
        NativeAudioDsp.autoEqSetTarget(h, t.enabled, t.count, t.kinds, t.freqs, t.gains, t.qs, t.preampDb)
        appliedTarget = t
    }

    override fun configure(sampleRate: Int, channelCount: Int) {
        val h = nativeHandle
        if (h != 0L) {
            syncTarget(h, target)
            NativeAudioDsp.autoEqConfigure(h, channelCount, sampleRate)
            return
        }
        engine.configure(channelCount, sampleRate)
    }

    override fun process(block: AudioBlock) {
        if (block.frameCount == 0) return
        val h = nativeHandle
        if (h != 0L) {
            val t = target
            if (!t.enabled && !nativeShaping) return
            syncTarget(h, t)
            nativeShaping = NativeAudioDsp.autoEqProcessF32(h, block.samples, block.sampleCount)
            return
        }
        if (!engine.isShaping()) return
        engine.process(block.samples, block.sampleCount)
    }

    override fun flush() {
        val h = nativeHandle
        if (h != 0L) {
            syncTarget(h, target)
            NativeAudioDsp.autoEqReset(h)
            nativeShaping = target.enabled && target.count > 0
            return
        }
        engine.reset()
    }

    override fun reset() {
        val h = nativeHandle
        if (h != 0L) {
            syncTarget(h, target)
            NativeAudioDsp.autoEqReset(h)
            nativeShaping = target.enabled && target.count > 0
            return
        }
        engine.reset()
    }

    fun setProfile(enabled: Boolean, profile: AutoEqProfile?) {
        if (nativeHandle != 0L) {
            if (!enabled || profile == null || profile.filters.isEmpty()) {
                target = NativeTarget.BYPASS
            } else {
                val max = AutoEqEngine.MAX_FILTERS
                val filters = profile.filters.take(max)
                val count = filters.size
                val kinds = IntArray(max)
                val freqs = FloatArray(max) { 1000f }
                val gains = FloatArray(max)
                val qs = FloatArray(max) { 0.707f }
                for (i in 0 until count) {
                    val f = filters[i]
                    kinds[i] = when (f.type) {
                        AutoEqFilterType.LOW_SHELF -> AutoEqEngine.KIND_LOW_SHELF
                        AutoEqFilterType.HIGH_SHELF -> AutoEqEngine.KIND_HIGH_SHELF
                        AutoEqFilterType.PEAKING -> AutoEqEngine.KIND_PEAKING
                    }
                    freqs[i] = f.frequencyHz
                    gains[i] = f.gainDb
                    qs[i] = f.q
                }
                target = NativeTarget(true, count, kinds, freqs, gains, qs, profile.preampDb)
                nativeShaping = true
            }
            return
        }
        engine.setProfile(enabled, profile)
    }

    fun isShaping(): Boolean = if (nativeHandle != 0L) {
        target.enabled && (target.count > 0 || nativeShaping)
    } else {
        engine.isShaping()
    }

    @Suppress("deprecation")
    protected fun finalize() {
        val h = nativeHandle
        if (h != 0L) {
            nativeHandle = 0L
            NativeAudioDsp.autoEqDestroy(h)
        }
    }
}
