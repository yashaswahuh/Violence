package com.music.violence.playback.audio

import com.music.violence.playback.crossfeed.CrossfeedEngine
import com.music.violence.playback.crossfeed.CrossfeedPreset

/**
 * Float32 AudioProcessor stage integrating [CrossfeedEngine] into Violence's [DspChain].
 *
 * Implements high-fidelity Bauer stereophonic-to-binaural (bs2b) crossfeed for headphone listening,
 * with zero-cost self-bypass when disabled or bypassed.
 */
class CrossfeedProcessor(
    val engine: CrossfeedEngine = CrossfeedEngine(),
) : FloatAudioProcessor {

    @Volatile
    private var nativeHandle: Long = if (NativeAudioDsp.available) NativeAudioDsp.crossfeedCreate() else 0L

    @Volatile
    private var targetEnabled: Boolean = false

    @Volatile
    private var targetPreset: CrossfeedPreset = CrossfeedPreset.NATURAL

    private var appliedEnabled: Boolean? = null
    private var appliedPreset: CrossfeedPreset? = null
    private var channels: Int = 2

    private fun syncParams(h: Long, enabled: Boolean, preset: CrossfeedPreset) {
        if (enabled == appliedEnabled && preset == appliedPreset) return
        NativeAudioDsp.crossfeedSetParams(h, enabled, preset.cutoffHz, preset.levelDb, preset.delayUs)
        appliedEnabled = enabled
        appliedPreset = preset
    }

    override fun configure(sampleRate: Int, channelCount: Int) {
        channels = channelCount
        val h = nativeHandle
        if (h != 0L) {
            syncParams(h, targetEnabled, targetPreset)
            NativeAudioDsp.crossfeedConfigure(h, channelCount, sampleRate)
            return
        }
        engine.configure(channelCount, sampleRate)
    }

    override fun process(block: AudioBlock) {
        if (block.frameCount == 0) return
        val h = nativeHandle
        if (h != 0L) {
            val enabled = targetEnabled
            val preset = targetPreset
            if (!enabled || preset == CrossfeedPreset.BYPASS || channels != 2) return
            syncParams(h, enabled, preset)
            NativeAudioDsp.crossfeedProcessF32(h, block.samples, block.sampleCount)
            return
        }
        if (!engine.isShaping()) return
        engine.process(block.samples, block.sampleCount)
    }

    override fun flush() {
        val h = nativeHandle
        if (h != 0L) {
            NativeAudioDsp.crossfeedReset(h)
            return
        }
        engine.reset()
    }

    override fun reset() {
        val h = nativeHandle
        if (h != 0L) {
            NativeAudioDsp.crossfeedReset(h)
            return
        }
        engine.reset()
    }

    fun setParameters(enabled: Boolean, preset: CrossfeedPreset) {
        if (nativeHandle != 0L) {
            targetEnabled = enabled
            targetPreset = preset
            return
        }
        engine.setParameters(enabled, preset)
    }

    fun isShaping(): Boolean = if (nativeHandle != 0L) {
        targetEnabled && targetPreset != CrossfeedPreset.BYPASS && channels == 2
    } else {
        engine.isShaping()
    }

    @Suppress("deprecation")
    protected fun finalize() {
        val h = nativeHandle
        if (h != 0L) {
            nativeHandle = 0L
            NativeAudioDsp.crossfeedDestroy(h)
        }
    }
}

