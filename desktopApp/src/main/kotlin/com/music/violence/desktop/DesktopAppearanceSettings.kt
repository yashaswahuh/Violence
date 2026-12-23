package com.music.violence.desktop

import com.music.violence.ui.violencestyle.StyleAccentSource
import com.music.violence.ui.violencestyle.StyleBackground
import com.music.violence.ui.violencestyle.StyleCapability
import com.music.violence.ui.violencestyle.StyleDefaults
import com.music.violence.ui.violencestyle.StyleHeadingFont
import com.music.violence.ui.violencestyle.StyleIntensity
import com.music.violence.ui.violencestyle.StyleMotion
import com.music.violence.ui.violencestyle.StyleState
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

/**
 * The toggles read far from the Settings sheet that sets them.
 *
 * Mirrors Android's `AppSettings` and `ViolenceStyleSettings`:
 * Standard desktop appearance flags plus the Violence Style foundation settings (default OFF).
 */
internal object DesktopAppearanceSettings {

    private fun flag(key: String, default: Boolean) =
        MutableStateFlow(DesktopPersistence().boolean(key, default))

    private fun <T : Enum<T>> enumFlag(key: String, default: T, values: Array<T>): MutableStateFlow<T> {
        val raw = DesktopPersistence().string(key, "")
        val initial = values.firstOrNull { it.name == raw } ?: default
        return MutableStateFlow(initial)
    }

    private fun intFlag(key: String, default: Int) =
        MutableStateFlow(DesktopPersistence().int(key, default))

    private val _reduceAnimation = flag(KEY_REDUCE_ANIMATION, false)
    private val _reduceDynamicBlur = flag(KEY_REDUCE_DYNAMIC_BLUR, false)
    private val _hideVolumeBar = flag(KEY_HIDE_VOLUME_BAR, false)
    private val _ambientBackdrop = flag(KEY_AMBIENT_BACKDROP, false)
    private val _saveSyncedLyricsWithDownloads = flag(KEY_SAVE_SYNCED_LYRICS_WITH_DOWNLOADS, true)
    private val _pauseBackgroundVisualsWhenHidden = flag(KEY_PAUSE_BACKGROUND_VISUALS_WHEN_HIDDEN, true)
    private val _constrainImageCacheMemory = flag(KEY_CONSTRAIN_IMAGE_CACHE_MEMORY, false)

    // Violence Style settings
    private val _violenceStyleEnabled = flag(KEY_VIOLENCE_STYLE_ENABLED, false)
    private val _styleBackground = enumFlag(KEY_STYLE_BACKGROUND, StyleDefaults.BACKGROUND, StyleBackground.entries.toTypedArray())
    private val _styleMotion = enumFlag(KEY_STYLE_MOTION, StyleDefaults.MOTION, StyleMotion.entries.toTypedArray())
    private val _styleIntensity = enumFlag(KEY_STYLE_INTENSITY, StyleDefaults.INTENSITY, StyleIntensity.entries.toTypedArray())
    private val _styleAccentSource = enumFlag(KEY_STYLE_ACCENT_SOURCE, StyleDefaults.ACCENT_SOURCE, StyleAccentSource.entries.toTypedArray())
    private val _styleCustomColor = intFlag(KEY_STYLE_CUSTOM_COLOR, StyleDefaults.CUSTOM_COLOR)
    private val _styleHeadingFont = enumFlag(KEY_STYLE_HEADING_FONT, StyleDefaults.HEADING_FONT, StyleHeadingFont.entries.toTypedArray())
    private val _styleReduceTransparency = flag(KEY_STYLE_REDUCE_TRANSPARENCY, false)
    private val _pixelfall = flag(KEY_PIXELFALL, true)
    private val _pixelfallTrueColors = flag(KEY_PIXELFALL_TRUE_COLORS, true)
    private val _liquidGlass = flag(KEY_LIQUID_GLASS, true)
    private val _enhancedLiquidGlass = flag(KEY_ENHANCED_LIQUID_GLASS, true)
    private val _liquidGlassDispersion = flag(KEY_LIQUID_GLASS_DISPERSION, true)

    // Ensure Pixelfall is enabled by default for upgrading users (unless Violence Style is on),
    // and never leave both Violence Style and Pixelfall active simultaneously.
    init {
        val prefs = DesktopPersistence()
        if (!prefs.boolean(KEY_PIXELFALL_DEFAULT_V1, false)) {
            prefs.saveBoolean(KEY_PIXELFALL_DEFAULT_V1, true)
            if (!_violenceStyleEnabled.value && !_pixelfall.value) {
                prefs.saveBoolean(KEY_PIXELFALL, true)
                _pixelfall.value = true
            }
        }
        if (_pixelfall.value && _violenceStyleEnabled.value) {
            prefs.saveBoolean(KEY_VIOLENCE_STYLE_ENABLED, false)
            _violenceStyleEnabled.value = false
        }
        if (!_liquidGlass.value && _enhancedLiquidGlass.value) {
            prefs.saveBoolean(KEY_ENHANCED_LIQUID_GLASS, false)
            _enhancedLiquidGlass.value = false
        }
    }

    private val _styleState = MutableStateFlow(buildStyleState())

    /** Master StateFlow emitting the live StyleState snapshot whenever any appearance or style option changes. */
    val styleState: StateFlow<StyleState> = _styleState

    /** Freezes the main player's gradient instead of drifting. */
    val reduceAnimation: StateFlow<Boolean> = _reduceAnimation

    /** Swaps frosted glass for solid fills across the app. */
    val reduceDynamicBlur: StateFlow<Boolean> = _reduceDynamicBlur

    /** Removes the volume slider from the main player. */
    val hideVolumeBar: StateFlow<Boolean> = _hideVolumeBar

    /** Diffuses current artwork colors under the window glass chrome like Apple Music. */
    val ambientBackdrop: StateFlow<Boolean> = _ambientBackdrop

    /** Save synced lyrics alongside downloads (.lyrics.json). Default ON. */
    val saveSyncedLyricsWithDownloads: StateFlow<Boolean> = _saveSyncedLyricsWithDownloads

    /** Pauses animation clocks and video canvas decoders when window is minimized or closed to tray. Default OFF. */
    val pauseBackgroundVisualsWhenHidden: StateFlow<Boolean> = _pauseBackgroundVisualsWhenHidden

    /** Downsamples decoded artwork strictly to widget dimensions and caps memory allocation. Default OFF. */
    val constrainImageCacheMemory: StateFlow<Boolean> = _constrainImageCacheMemory

    /** Master toggle for Violence Style (luminous dark skin). Default OFF. */
    val violenceStyleEnabled: StateFlow<Boolean> = _violenceStyleEnabled
    val styleBackground: StateFlow<StyleBackground> = _styleBackground
    val styleMotion: StateFlow<StyleMotion> = _styleMotion
    val styleIntensity: StateFlow<StyleIntensity> = _styleIntensity
    val styleAccentSource: StateFlow<StyleAccentSource> = _styleAccentSource
    val styleCustomColor: StateFlow<Int> = _styleCustomColor
    val styleHeadingFont: StateFlow<StyleHeadingFont> = _styleHeadingFont
    val styleReduceTransparency: StateFlow<Boolean> = _styleReduceTransparency

    /** Pixelfall (experimental): animated dithered visualizer gradients from song art. Default ON for desktop redesign. */
    val pixelfall: StateFlow<Boolean> = _pixelfall

    /** Pixelfall multi-swatch extraction (true) vs preset-leaning harmonies (false). Default ON. */
    val pixelfallTrueColors: StateFlow<Boolean> = _pixelfallTrueColors

    /** Real-time SkSL Liquid Glass surfaces over Pixelfall. Default ON. */
    val liquidGlass: StateFlow<Boolean> = _liquidGlass

    /** Enhanced Liquid Glass optics (bevel refraction, studio rim, caustic, press glow). Default ON. */
    val enhancedLiquidGlass: StateFlow<Boolean> = _enhancedLiquidGlass

    /** Prismatic chromatic dispersion along curved glass edges. Default ON. */
    val liquidGlassDispersion: StateFlow<Boolean> = _liquidGlassDispersion

    fun setReduceAnimation(value: Boolean) = write(KEY_REDUCE_ANIMATION, value, _reduceAnimation)
    fun setReduceDynamicBlur(value: Boolean) = write(KEY_REDUCE_DYNAMIC_BLUR, value, _reduceDynamicBlur)
    fun setHideVolumeBar(value: Boolean) = write(KEY_HIDE_VOLUME_BAR, value, _hideVolumeBar)
    fun setAmbientBackdrop(value: Boolean) = write(KEY_AMBIENT_BACKDROP, value, _ambientBackdrop)
    fun setSaveSyncedLyricsWithDownloads(value: Boolean) = write(KEY_SAVE_SYNCED_LYRICS_WITH_DOWNLOADS, value, _saveSyncedLyricsWithDownloads)
    fun setPauseBackgroundVisualsWhenHidden(value: Boolean) = write(KEY_PAUSE_BACKGROUND_VISUALS_WHEN_HIDDEN, value, _pauseBackgroundVisualsWhenHidden)
    fun setConstrainImageCacheMemory(value: Boolean) = write(KEY_CONSTRAIN_IMAGE_CACHE_MEMORY, value, _constrainImageCacheMemory)

    /** Only one of Violence Style and Pixelfall is ever on: turning one on turns the other off. */
    fun setViolenceStyleEnabled(value: Boolean) {
        if (value && _pixelfall.value) write(KEY_PIXELFALL, false, _pixelfall)
        write(KEY_VIOLENCE_STYLE_ENABLED, value, _violenceStyleEnabled)
    }
    fun setStyleBackground(value: StyleBackground) = writeEnum(KEY_STYLE_BACKGROUND, value, _styleBackground)
    fun setStyleMotion(value: StyleMotion) = writeEnum(KEY_STYLE_MOTION, value, _styleMotion)
    fun setStyleIntensity(value: StyleIntensity) = writeEnum(KEY_STYLE_INTENSITY, value, _styleIntensity)
    fun setStyleAccentSource(value: StyleAccentSource) = writeEnum(KEY_STYLE_ACCENT_SOURCE, value, _styleAccentSource)
    fun setStyleCustomColor(value: Int) = writeInt(KEY_STYLE_CUSTOM_COLOR, value, _styleCustomColor)
    fun setStyleHeadingFont(value: StyleHeadingFont) = writeEnum(KEY_STYLE_HEADING_FONT, value, _styleHeadingFont)
    fun setStyleReduceTransparency(value: Boolean) = write(KEY_STYLE_REDUCE_TRANSPARENCY, value, _styleReduceTransparency)
    fun setPixelfall(value: Boolean) {
        if (value && _violenceStyleEnabled.value) write(KEY_VIOLENCE_STYLE_ENABLED, false, _violenceStyleEnabled)
        write(KEY_PIXELFALL, value, _pixelfall)
    }
    fun setPixelfallTrueColors(value: Boolean) = write(KEY_PIXELFALL_TRUE_COLORS, value, _pixelfallTrueColors)
    fun setLiquidGlass(value: Boolean) {
        if (!value && _enhancedLiquidGlass.value) {
            write(KEY_ENHANCED_LIQUID_GLASS, false, _enhancedLiquidGlass)
        }
        write(KEY_LIQUID_GLASS, value, _liquidGlass)
    }
    fun setEnhancedLiquidGlass(value: Boolean) = write(KEY_ENHANCED_LIQUID_GLASS, value, _enhancedLiquidGlass)
    fun setLiquidGlassDispersion(value: Boolean) = write(KEY_LIQUID_GLASS_DISPERSION, value, _liquidGlassDispersion)

    /** Builds the current StyleState snapshot. */
    fun currentStyleState(): StyleState = _styleState.value

    private fun buildStyleState(): StyleState {
        val enabled = _violenceStyleEnabled.value
        val pixelfallOn = _pixelfall.value
        return if (!enabled && !pixelfallOn) StyleState.DISABLED else StyleState(
            enabled = enabled,
            background = _styleBackground.value,
            motion = _styleMotion.value,
            intensity = _styleIntensity.value,
            accentSource = _styleAccentSource.value,
            customColor = _styleCustomColor.value,
            headingFont = _styleHeadingFont.value,
            reduceTransparency = _styleReduceTransparency.value || _reduceDynamicBlur.value,
            detailGlow = StyleDefaults.DETAIL_GLOW,
            capability = StyleCapability.FULL,
            liteReason = null,
            reduceMotion = _reduceAnimation.value,
            highContrast = false,
            pixelfall = pixelfallOn,
        )
    }

    private fun updateStyleState() {
        _styleState.value = buildStyleState()
    }

    private fun write(key: String, value: Boolean, into: MutableStateFlow<Boolean>) {
        DesktopPersistence().saveBoolean(key, value)
        into.value = value
        updateStyleState()
    }

    private fun <T : Enum<T>> writeEnum(key: String, value: T, into: MutableStateFlow<T>) {
        DesktopPersistence().saveString(key, value.name)
        into.value = value
        updateStyleState()
    }

    private fun writeInt(key: String, value: Int, into: MutableStateFlow<Int>) {
        DesktopPersistence().saveInt(key, value)
        into.value = value
        updateStyleState()
    }

    internal const val KEY_REDUCE_ANIMATION = "reduce_animation"
    internal const val KEY_REDUCE_DYNAMIC_BLUR = "reduce_dynamic_blur"
    internal const val KEY_HIDE_VOLUME_BAR = "hide_volume_bar"
    internal const val KEY_AMBIENT_BACKDROP = "ambient_backdrop"
    internal const val KEY_SAVE_SYNCED_LYRICS_WITH_DOWNLOADS = "save_synced_lyrics_with_downloads"
    internal const val KEY_PAUSE_BACKGROUND_VISUALS_WHEN_HIDDEN = "pause_background_visuals_when_hidden"
    internal const val KEY_CONSTRAIN_IMAGE_CACHE_MEMORY = "constrain_image_cache_memory"

    internal const val KEY_VIOLENCE_STYLE_ENABLED = "violence_style.enabled"
    internal const val KEY_STYLE_BACKGROUND = "violence_style.background"
    internal const val KEY_STYLE_MOTION = "violence_style.motion"
    internal const val KEY_STYLE_INTENSITY = "violence_style.intensity"
    internal const val KEY_STYLE_ACCENT_SOURCE = "violence_style.accent_source"
    internal const val KEY_STYLE_CUSTOM_COLOR = "violence_style.custom_color"
    internal const val KEY_STYLE_HEADING_FONT = "violence_style.heading_font"
    internal const val KEY_STYLE_REDUCE_TRANSPARENCY = "violence_style.reduce_transparency"
    internal const val KEY_PIXELFALL = "violence_style.pixelfall"
    internal const val KEY_PIXELFALL_DEFAULT_V1 = "violence_style.pixelfall_default_v1"
    internal const val KEY_PIXELFALL_TRUE_COLORS = "violence_style.pixelfall_true_colors"
    internal const val KEY_LIQUID_GLASS = "desktop_liquid_glass"
    internal const val KEY_ENHANCED_LIQUID_GLASS = "desktop_enhanced_liquid_glass"
    internal const val KEY_LIQUID_GLASS_DISPERSION = "desktop_liquid_glass_dispersion"
}
