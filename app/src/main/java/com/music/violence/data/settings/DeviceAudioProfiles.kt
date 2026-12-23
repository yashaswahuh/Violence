package com.music.violence.data.settings

import android.content.Context
import android.content.SharedPreferences
import com.music.violence.R
import com.music.violence.data.settings.AppSettings.audioQualityWifi
import com.music.violence.ui.eglass.AppToast
import android.widget.Toast
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

@Serializable
data class DeviceAudioProfile(
    val autoEqEnabled: Boolean,
    val autoEqModel: String,
    val autoEqSource: String,
    val autoEqCategory: String = "",
    val crossfeedEnabled: Boolean,
    val crossfeedPreset: String,
    val audioQualityWifi: String,
)

/**
 * Per-output-device audio calibration snapshots (AutoEQ + Crossfeed + Wi-Fi quality).
 * Stored in `bitchord_settings` under `device_audio_profiles` and applied automatically
 * when switching to a saved headset or USB DAC.
 */
object DeviceAudioProfiles {
    private const val PREFS_NAME = "bitchord_settings"
    private const val KEY_PROFILES = "device_audio_profiles"

    private val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
    }

    private var prefs: SharedPreferences? = null
    val profiles = MutableStateFlow<Map<String, DeviceAudioProfile>>(emptyMap())

    fun init(context: Context) {
        val p = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        prefs = p
        val raw = p.getString(KEY_PROFILES, null).orEmpty()
        profiles.value = runCatching {
            if (raw.isBlank()) emptyMap() else json.decodeFromString<Map<String, DeviceAudioProfile>>(raw)
        }.getOrDefault(emptyMap())
    }

    fun isSaveableDevice(deviceName: String?): Boolean =
        !deviceName.isNullOrBlank() && deviceName != "System default"

    fun hasProfile(deviceName: String): Boolean = profiles.value.containsKey(deviceName)

    fun saveForDevice(deviceName: String, context: Context? = null) {
        if (!isSaveableDevice(deviceName)) return
        val snapshot = DeviceAudioProfile(
            autoEqEnabled = AppSettings.autoEqEnabled.value,
            autoEqModel = AppSettings.autoEqSelectedModel.value,
            autoEqSource = AppSettings.autoEqSelectedSource.value,
            autoEqCategory = AppSettings.autoEqSelectedCategory.value,
            crossfeedEnabled = AppSettings.crossfeedEnabled.value,
            crossfeedPreset = AppSettings.crossfeedPreset.value,
            audioQualityWifi = audioQualityWifi.value.name,
        )
        val updated = profiles.value.toMutableMap().apply { put(deviceName, snapshot) }
        persist(updated)
        context?.let {
            AppToast.show(it, "Saved audio profile for $deviceName", Toast.LENGTH_SHORT)
        }
    }

    fun removeForDevice(deviceName: String, context: Context? = null) {
        if (!profiles.value.containsKey(deviceName)) return
        val updated = profiles.value.toMutableMap().apply { remove(deviceName) }
        persist(updated)
        context?.let {
            AppToast.show(it, "Removed profile for $deviceName", Toast.LENGTH_SHORT)
        }
    }

    /** Applies the saved profile for [deviceName], returning true when a matching profile was active. */
    fun applyForDevice(deviceName: String?): Boolean {
        if (!isSaveableDevice(deviceName)) return false
        val profile = profiles.value[deviceName] ?: return false
        AppSettings.setAutoEqEnabled(profile.autoEqEnabled)
        if (profile.autoEqModel.isNotBlank()) {
            AppSettings.setAutoEqProfile(profile.autoEqModel, profile.autoEqSource, profile.autoEqCategory)
        }
        AppSettings.setCrossfeedEnabled(profile.crossfeedEnabled)
        if (profile.crossfeedPreset.isNotBlank()) {
            AppSettings.setCrossfeedPreset(profile.crossfeedPreset)
        }
        AudioQuality.entries.firstOrNull { it.name == profile.audioQualityWifi }?.let {
            AppSettings.setAudioQualityWifi(it)
        }
        return true
    }

    private fun persist(map: Map<String, DeviceAudioProfile>) {
        profiles.value = map
        prefs?.edit()?.putString(KEY_PROFILES, json.encodeToString(map))?.apply()
    }
}
