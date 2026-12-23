package com.music.violence.ui.violencestyle

import kotlin.math.exp
import kotlin.math.sqrt

/** Live audio-reactive envelope sampled by Pixelfall's render clock and shader uniforms. */
data class AudioPulseSample(
    val energy: Float,
    val beat: Float,
)

/**
 * Lock-free audio energy & onset detector fed by [DspChain.process] on the audio thread
 * and read on Compose's draw thread without allocations or locks.
 */
object PixelfallAudioPulse {
    @Volatile
    private var energy: Float = 0f

    @Volatile
    private var beat: Float = 0f

    @Volatile
    private var avgEnergy: Float = 0f

    @Volatile
    private var lastUpdateMs: Long = 0L

    /** Scans a Float32 PCM block read-only and updates smoothed energy and beat onset state. */
    fun onAudioBlock(
        samples: FloatArray,
        sampleCount: Int,
        sampleRate: Int,
        nowMs: Long = System.currentTimeMillis(),
    ) {
        if (sampleCount <= 0 || samples.isEmpty()) return
        val limit = minOf(sampleCount, samples.size)
        val stride = maxOf(1, limit / 64)
        var sumSq = 0.0
        var count = 0
        var i = 0
        while (i < limit) {
            val s = samples[i].toDouble()
            sumSq += s * s
            count++
            i += stride
        }
        if (count == 0) return

        val rms = sqrt(sumSq / count).toFloat()
        val inst = (rms * 3.2f).coerceIn(0f, 1f)
        val prevAvg = avgEnergy
        val nextAvg = prevAvg * 0.94f + inst * 0.06f
        avgEnergy = nextAvg
        energy = energy * 0.72f + inst * 0.28f

        val rate = if (sampleRate > 0) sampleRate else 48_000
        val blockSec = (limit / 2f / rate).coerceIn(0.002f, 0.2f)
        val decayedBeat = beat * exp(-blockSec / 0.18f)
        val nextBeat = if (inst > nextAvg * 1.24f && inst > 0.12f) {
            maxOf(decayedBeat, ((inst - nextAvg) * 2.6f).coerceIn(0f, 1f))
        } else {
            decayedBeat
        }
        beat = nextBeat
        lastUpdateMs = nowMs
    }

    /** Samples the current reactive envelope; fades smoothly to zero when paused or stale. */
    fun sample(
        playing: Boolean,
        nowMs: Long = System.currentTimeMillis(),
    ): AudioPulseSample {
        val ts = lastUpdateMs
        if (!playing || ts == 0L) return ZERO
        val age = nowMs - ts
        if (age > STALE_TIMEOUT_MS) return ZERO
        val fade = if (age <= FADE_START_MS) {
            1f
        } else {
            1f - (age - FADE_START_MS).toFloat() / (STALE_TIMEOUT_MS - FADE_START_MS)
        }
        return AudioPulseSample(
            energy = (energy * fade).coerceIn(0f, 1f),
            beat = (beat * fade).coerceIn(0f, 1f),
        )
    }

    fun reset() {
        energy = 0f
        beat = 0f
        avgEnergy = 0f
        lastUpdateMs = 0L
    }

    private const val FADE_START_MS = 120L
    private const val STALE_TIMEOUT_MS = 450L
    private val ZERO = AudioPulseSample(0f, 0f)
}
