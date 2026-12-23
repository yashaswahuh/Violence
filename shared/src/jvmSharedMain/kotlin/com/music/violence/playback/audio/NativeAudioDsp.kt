package com.music.violence.playback.audio

import com.music.violence.data.DebugLog
import java.nio.ByteBuffer

/**
 * JNI bridge to `violence_rust` (`native/rust/violence_rust`):
 * compiled Rust kernels for real-time audio DSP, direct PCM conversion,
 * polyphase/sinc resampling, WSOLA pitch-preserving speed search, and FFT version alignment.
 *
 * Shared across Android, Android TV, and Desktop JVM targets. Desktop installs a custom
 * resource-unpacking loader via [install] before first use; Android and TV load
 * `libviolence_rust.so` directly via `System.loadLibrary`.
 *
 * Falls back cleanly to the Kotlin reference paths when the native library
 * is unavailable (e.g. JVM host unit tests without a matching native binary).
 */
object NativeAudioDsp {

    private const val TAG = "ViolenceRustDsp"
    const val LIBRARY_NAME = "violence_rust"

    @Volatile
    private var loader: (() -> Unit)? = null

    @Volatile
    private var loaded: Boolean = false

    @Volatile
    private var defaultAttempted: Boolean = false

    @Volatile
    private var customAttempted: Boolean = false

    /** Installs a platform-specific native library loader (e.g. unpacking from desktop JAR). */
    fun install(loader: () -> Unit) {
        synchronized(this) {
            this.loader = loader
            this.customAttempted = false
        }
    }

    // PcmBoundary encoding codes (must match native/rust/violence_rust/src/pcm.rs)
    const val ENC_PCM_16_LE = 0
    const val ENC_PCM_24_LE = 1
    const val ENC_PCM_32_LE = 2
    const val ENC_PCM_FLOAT_LE = 3

    // BitPerfectPcm / DacFormatConverter encoding codes
    const val BP_PCM_16_LE = 0
    const val BP_PCM_16_BE = 1
    const val BP_PCM_24_LE = 2
    const val BP_PCM_24_BE = 3
    const val BP_PCM_32_LE = 4
    const val BP_PCM_32_BE = 5
    const val BP_PCM_FLOAT_LE = 6

    val available: Boolean
        get() {
            if (loaded) return true
            val custom = loader
            if (custom != null && customAttempted) return false
            if (custom == null && defaultAttempted) return false
            return synchronized(this) {
                if (loaded) return@synchronized true
                val activeCustom = loader
                if (activeCustom != null) {
                    if (customAttempted) return@synchronized false
                    customAttempted = true
                    loaded = runCatching { activeCustom() }.onFailure {
                        runCatching { DebugLog.w(TAG, "Rust audio DSP unavailable; using Kotlin fallback", it) }
                    }.isSuccess
                } else {
                    if (defaultAttempted) return@synchronized false
                    defaultAttempted = true
                    loaded = runCatching { System.loadLibrary(LIBRARY_NAME) }.onFailure {
                        runCatching { DebugLog.w(TAG, "Rust audio DSP unavailable; using Kotlin fallback", it) }
                    }.isSuccess
                }
                loaded
            }
        }

    // ---- PCM Boundary & Bit-Perfect ----

    @JvmStatic
    external fun pcmDecodeDirect(
        inputBuf: ByteBuffer,
        inputPos: Int,
        inputRem: Int,
        encoding: Int,
        dstSamples: FloatArray,
        channels: Int,
        maxFrames: Int,
    ): Int

    @JvmStatic
    external fun pcmEncodeDirect(
        srcSamples: FloatArray,
        startFrame: Int,
        encoding: Int,
        outputBuf: ByteBuffer,
        outputPos: Int,
        outputRem: Int,
        channels: Int,
        framesToEncode: Int,
    ): Int

    @JvmStatic
    external fun bitPerfectConvertDirect(
        inputBuf: ByteBuffer,
        inputPos: Int,
        inputRem: Int,
        encoding: Int,
        channels: Int,
        outputBits: Int,
        outputBuf: ByteBuffer,
        outputPos: Int,
        outputRem: Int,
    ): Long

    // ---- EqualizerProcessor / DesktopEqualizer ----

    @JvmStatic external fun eqCreate(): Long
    @JvmStatic external fun eqDestroy(handle: Long)
    @JvmStatic external fun eqConfigure(handle: Long, sampleRate: Int, channels: Int)
    @JvmStatic external fun eqSetTarget(
        handle: Long,
        gains: FloatArray,
        qs: FloatArray,
        preampDb: Float,
        balance: Float,
    )
    @JvmStatic external fun eqFlush(handle: Long)
    @JvmStatic external fun eqReset(handle: Long)
    @JvmStatic external fun eqProcessF32(handle: Long, samples: FloatArray, frameCount: Int): Boolean
    @JvmStatic external fun eqProcessF32Limited(handle: Long, samples: FloatArray, frameCount: Int): Boolean
    @JvmStatic external fun eqProcessI16Direct(
        handle: Long,
        inBuf: ByteBuffer,
        inPos: Int,
        inRem: Int,
        outBuf: ByteBuffer,
        outPos: Int,
        outRem: Int,
        frameCount: Int,
    )

    // ---- AutoEqProcessor / AutoEqEngine ----

    @JvmStatic external fun autoEqCreate(): Long
    @JvmStatic external fun autoEqDestroy(handle: Long)
    @JvmStatic external fun autoEqConfigure(handle: Long, channels: Int, sampleRate: Int)
    @JvmStatic external fun autoEqSetTarget(
        handle: Long,
        enabled: Boolean,
        count: Int,
        kinds: IntArray,
        freqs: FloatArray,
        gains: FloatArray,
        qs: FloatArray,
        preampDb: Float,
    )
    @JvmStatic external fun autoEqReset(handle: Long)
    @JvmStatic external fun autoEqProcessF32(handle: Long, samples: FloatArray, sampleCount: Int): Boolean

    // ---- CrossfeedProcessor / CrossfeedEngine ----

    @JvmStatic external fun crossfeedCreate(): Long
    @JvmStatic external fun crossfeedDestroy(handle: Long)
    @JvmStatic external fun crossfeedConfigure(handle: Long, channels: Int, sampleRate: Int)
    @JvmStatic external fun crossfeedSetParams(
        handle: Long,
        enabled: Boolean,
        cutoffHz: Float,
        levelDb: Float,
        delayUs: Float,
    )
    @JvmStatic external fun crossfeedReset(handle: Long)
    @JvmStatic external fun crossfeedProcessF32(handle: Long, samples: FloatArray, sampleCount: Int)

    // ---- SpatialAudioProcessor / DesktopSpatialAudio ----

    @JvmStatic external fun spatialCreate(): Long
    @JvmStatic external fun spatialDestroy(handle: Long)
    @JvmStatic external fun spatialConfigure(handle: Long, sampleRate: Int, channels: Int)
    @JvmStatic external fun spatialFlush(handle: Long)
    @JvmStatic external fun spatialReset(handle: Long)
    @JvmStatic external fun spatialProcessF32(handle: Long, samples: FloatArray, frameCount: Int)
    @JvmStatic external fun spatialProcessI16Direct(
        handle: Long,
        inBuf: ByteBuffer,
        inPos: Int,
        inRem: Int,
        outBuf: ByteBuffer,
        outPos: Int,
        outRem: Int,
        frameCount: Int,
    )

    // ---- TransitionFilterProcessor ----

    @JvmStatic external fun transitionCreate(): Long
    @JvmStatic external fun transitionDestroy(handle: Long)
    @JvmStatic external fun transitionConfigure(
        handle: Long,
        sampleRate: Int,
        channels: Int,
        targetLowHz: Float,
        targetHighHz: Float,
        echoGen: Int,
    )
    @JvmStatic external fun transitionFlush(
        handle: Long,
        targetLowHz: Float,
        targetHighHz: Float,
        echoGen: Int,
    )
    @JvmStatic external fun transitionReset(handle: Long, echoGen: Int)
    @JvmStatic external fun transitionProcessF32(
        handle: Long,
        samples: FloatArray,
        frameCount: Int,
        targetLowHz: Float,
        targetHighHz: Float,
        echoEngaged: Boolean,
        echoSend: Float,
        echoDry: Float,
        echoSeconds: Float,
        echoGen: Int,
    ): Boolean
    @JvmStatic external fun transitionProcessI16Direct(
        handle: Long,
        inBuf: ByteBuffer,
        inPos: Int,
        inRem: Int,
        outBuf: ByteBuffer,
        outPos: Int,
        outRem: Int,
        frameCount: Int,
        targetLowHz: Float,
        targetHighHz: Float,
    ): Boolean

    // ---- LoudnessProcessor ----

    @JvmStatic external fun loudnessCreate(): Long
    @JvmStatic external fun loudnessDestroy(handle: Long)
    @JvmStatic external fun loudnessConfigure(handle: Long, sampleRate: Int, channels: Int)
    @JvmStatic external fun loudnessFlush(handle: Long)
    @JvmStatic external fun loudnessReset(handle: Long)
    @JvmStatic external fun loudnessProcessF32(
        handle: Long,
        samples: FloatArray,
        frameCount: Int,
        targetGain: Float,
        targetTrim: Float,
        holdLimiter: Boolean,
        snap: Boolean,
    )

    // ---- DacFormatConverter ----

    @JvmStatic external fun dacCreate(
        encoding: Int,
        channels: Int,
        inputRate: Int,
        outputRate: Int,
        validBits: Int,
        containerBits: Int,
    ): Long
    @JvmStatic external fun dacDestroy(handle: Long)
    @JvmStatic external fun dacReset(handle: Long)
    @JvmStatic external fun dacProcessDirect(
        handle: Long,
        inBuf: ByteBuffer,
        inPos: Int,
        inRem: Int,
        outBuf: ByteBuffer,
        outPos: Int,
        outRem: Int,
    ): Long
    @JvmStatic external fun dacDrainDirect(
        handle: Long,
        outBuf: ByteBuffer,
        outPos: Int,
        outRem: Int,
    ): Long

    // ---- VersionAudioAligner ----

    @JvmStatic external fun alignerEnergyEnvelope(
        samples: FloatArray,
        sampleRate: Double,
        hopMs: Double,
        winMs: Double,
    ): FloatArray

    @JvmStatic external fun alignerCrossCorrelate(
        sourceEnv: FloatArray,
        targetEnv: FloatArray,
        hopMs: Double,
        maxLagSec: Double,
    ): DoubleArray

    // ---- DesktopRateConverter (Windowed-Sinc Float32 Resampler) ----

    @JvmStatic external fun sincCreate(fromRate: Int, toRate: Int, channels: Int): Long
    @JvmStatic external fun sincDestroy(handle: Long)
    @JvmStatic external fun sincMaxOutputSamples(handle: Long, inputCount: Int): Int
    @JvmStatic external fun sincProcess(
        handle: Long,
        input: FloatArray,
        inputCount: Int,
        output: FloatArray,
    ): Int

    // ---- DesktopAudioSpeed (WSOLA Best-Join Correlation Search) ----

    @JvmStatic external fun wsolaBestOffset(
        tail: FloatArray,
        pending: FloatArray,
        pendingFrames: Int,
        channels: Int,
        hop: Int,
        search: Int,
        from: Int,
        lastOffset: Int,
    ): Int
}
