package com.music.violence.desktop

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.serialization.Serializable
import kotlinx.serialization.decodeFromString
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

/**
 * The playback signal chain as it stands right now — what the engine can say about each stage
 * between the stream arriving and the samples reaching the device.
 *
 * Every field is nullable because the chain is only partly built until something is playing.
 */
internal data class DesktopAudioPipeline(
    /** What the engine is actually playing, which the screen's own copy can lag behind. */
    val sourceFormat: DesktopStreamFormat? = null,
    val decoderName: String? = null,
    val decodedSampleRateHz: Int? = null,
    val decodedChannels: Int? = null,
    val outputSampleRateHz: Int? = null,
    val outputChannels: Int? = null,
    val outputIsFloat: Boolean? = null,
    val outputBytesPerSample: Int? = null,
    val deviceName: String? = null,
    val bufferBytes: Int = 0,
    val equalizerEnabled: Boolean = false,
    val crossfeedEnabled: Boolean = false,
    val skipSilence: Boolean = false,
    val singModeEnabled: Boolean = false,
) {
    /** The decoder under its usual name, the same one the quality badge shows. */
    val decoderLabel: String?
        get() = decoderName?.let { DesktopStreamFormat(codec = it).codecLabel }

    /** Whether the decoder's rate had to be converted to reach the device. */
    val resampling: Boolean
        get() = decodedSampleRateHz != null && outputSampleRateHz != null &&
            decodedSampleRateHz != outputSampleRateHz
}

@Serializable
internal data class DesktopDeviceAudioProfile(
    val autoEqEnabled: Boolean,
    val autoEqModel: String,
    val autoEqSource: String,
    val autoEqCustom: String = "",
    val crossfeedEnabled: Boolean,
    val crossfeedPreset: String,
)

/**
 * Per-output-device audio calibration snapshots (AutoEQ + Crossfeed).
 * Persisted via [DesktopPersistence] under `device_audio_profiles` and applied
 * automatically when switching to a saved output device.
 */
internal object DesktopDeviceAudioProfiles {
    private const val KEY_PROFILES = "device_audio_profiles"

    private val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
    }

    private val lock = Any()
    private val _profiles = MutableStateFlow(load())
    val profiles: StateFlow<Map<String, DesktopDeviceAudioProfile>> = _profiles.asStateFlow()

    fun isSaveableDevice(deviceName: String?): Boolean =
        !deviceName.isNullOrBlank() && deviceName != "System default"

    fun hasProfile(deviceName: String): Boolean = _profiles.value.containsKey(deviceName)

    fun saveForDevice(deviceName: String) {
        if (!isSaveableDevice(deviceName)) return
        val snapshot = DesktopDeviceAudioProfile(
            autoEqEnabled = DesktopEqualizerSettings.autoEqEnabled.value,
            autoEqModel = DesktopEqualizerSettings.autoEqModel.value,
            autoEqSource = DesktopEqualizerSettings.autoEqSource.value,
            autoEqCustom = DesktopEqualizerSettings.autoEqCustom.value,
            crossfeedEnabled = DesktopEqualizerSettings.crossfeedEnabled.value,
            crossfeedPreset = DesktopEqualizerSettings.crossfeedPreset.value,
        )
        saveProfile(deviceName, snapshot)
    }

    internal fun saveProfile(deviceName: String, profile: DesktopDeviceAudioProfile) {
        if (!isSaveableDevice(deviceName)) return
        synchronized(lock) {
            val updated = _profiles.value.toMutableMap().apply { put(deviceName, profile) }
            persist(updated)
        }
    }

    fun removeForDevice(deviceName: String) {
        synchronized(lock) {
            if (!_profiles.value.containsKey(deviceName)) return
            val updated = _profiles.value.toMutableMap().apply { remove(deviceName) }
            persist(updated)
        }
    }

    /** Applies the saved profile for [deviceName], returning true when a matching profile was active. */
    fun applyForDevice(deviceName: String?): Boolean {
        if (!isSaveableDevice(deviceName)) return false
        val profile = _profiles.value[deviceName] ?: return false
        DesktopEqualizerSettings.setAutoEqEnabled(profile.autoEqEnabled)
        if (profile.autoEqModel.isNotBlank() || profile.autoEqSource.isNotBlank()) {
            DesktopEqualizerSettings.setAutoEqProfile(profile.autoEqModel, profile.autoEqSource)
        }
        DesktopEqualizerSettings.setAutoEqCustom(profile.autoEqCustom)
        DesktopEqualizerSettings.setCrossfeedEnabled(profile.crossfeedEnabled)
        if (profile.crossfeedPreset.isNotBlank()) {
            DesktopEqualizerSettings.setCrossfeedPreset(profile.crossfeedPreset)
        }
        return true
    }

    private fun load(): Map<String, DesktopDeviceAudioProfile> {
        val raw = DesktopPersistence().string(KEY_PROFILES, "")
        return runCatching {
            if (raw.isBlank()) emptyMap() else json.decodeFromString<Map<String, DesktopDeviceAudioProfile>>(raw)
        }.getOrDefault(emptyMap())
    }

    private fun persist(map: Map<String, DesktopDeviceAudioProfile>) {
        _profiles.value = map
        DesktopPersistence().saveString(KEY_PROFILES, json.encodeToString(map))
    }
}
