package com.music.violence.wear.data

import android.content.Context
import android.content.SharedPreferences
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow

/** Preferences local to the Wear OS companion app. */
object WearSettings {
    private const val PREFS_NAME = "wear_settings"
    private const val KEY_PIXELFALL = "pixelfall_enabled"
    private const val KEY_PIXELFALL_TRUE_COLORS = "pixelfall_true_colors"

    private var prefs: SharedPreferences? = null

    private val _pixelfallEnabled = MutableStateFlow(false)
    val pixelfallEnabled = _pixelfallEnabled.asStateFlow()

    private val _pixelfallTrueColors = MutableStateFlow(true)
    val pixelfallTrueColors = _pixelfallTrueColors.asStateFlow()

    fun init(context: Context) {
        if (prefs != null) return
        val p = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        prefs = p
        _pixelfallEnabled.value = p.getBoolean(KEY_PIXELFALL, false)
        _pixelfallTrueColors.value = p.getBoolean(KEY_PIXELFALL_TRUE_COLORS, true)
    }

    fun setPixelfallEnabled(enabled: Boolean) {
        _pixelfallEnabled.value = enabled
        prefs?.edit()?.putBoolean(KEY_PIXELFALL, enabled)?.apply()
    }

    fun setPixelfallTrueColors(enabled: Boolean) {
        _pixelfallTrueColors.value = enabled
        prefs?.edit()?.putBoolean(KEY_PIXELFALL_TRUE_COLORS, enabled)?.apply()
    }
}
