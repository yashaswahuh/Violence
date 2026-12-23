package com.music.violence.playback

import kotlinx.coroutines.flow.MutableStateFlow

/**
 * Opt-in Vocal-Ducking Sing Mode state.
 * Always defaults to OFF (`enabled = false`) and never auto-enables when opening lyrics.
 */
object SingModeState {
    val enabled = MutableStateFlow(false)
    val vocalLevel = MutableStateFlow(DEFAULT_VOCAL_LEVEL)

    fun toggle() {
        enabled.value = !enabled.value
    }

    fun setEnabled(on: Boolean) {
        enabled.value = on
    }

    fun setVocalLevel(level: Float) {
        vocalLevel.value = level.coerceIn(0f, 1f)
    }

    const val DEFAULT_VOCAL_LEVEL = 0.25f
}
