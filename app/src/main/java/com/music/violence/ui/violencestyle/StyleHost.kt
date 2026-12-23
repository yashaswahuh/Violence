package com.music.violence.ui.violencestyle

import android.app.ActivityManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.Build
import android.os.PowerManager
import android.provider.Settings
import androidx.compose.animation.core.AnimationSpec
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.movableContentOf
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.music.violence.data.settings.AppFont
import com.music.violence.data.settings.AppSettings
import com.music.violence.ui.theme.ViolenceTheme
import com.music.violence.ui.theme.rememberArtworkRawAccent
import com.music.violence.ui.theme.rememberArtworkRichSwatches
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow

/** The current song's artwork, reported by the app root so the accent can follow it. */
object ViolenceStyleSong {
    val artworkUrl = MutableStateFlow<String?>(null)

    /** True while the full player covers the page (the background clock stops). */
    val playerOpen = MutableStateFlow(false)

    /** True while audio is actively playing (used by playback-reactive Pixelfall motion). */
    val isPlaying = MutableStateFlow(false)

    /** Plain value writes; no-ops when unchanged. Safe to call with the style off. */
    fun report(url: String?, playerOpen: Boolean = false, isPlaying: Boolean = false) {
        artworkUrl.value = url
        this.playerOpen.value = playerOpen
        this.isPlaying.value = isPlaying
    }
}

/** The derived accent colours. Default is the Blue preset, never read while the style is off. */
val LocalViolenceAccent = compositionLocalOf { AccentTokens.DEFAULT }

/** Reads the system signals that decide LITE mode and reduced motion. */
internal object StyleSignals {
    fun isLowRam(context: Context): Boolean =
        (context.getSystemService(Context.ACTIVITY_SERVICE) as? ActivityManager)?.isLowRamDevice == true

    fun isBatterySaver(context: Context): Boolean =
        (context.getSystemService(Context.POWER_SERVICE) as? PowerManager)?.isPowerSaveMode == true

    /** Thermal status SEVERE (3) or worse, API 29+. */
    fun isThermalSevere(context: Context): Boolean {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) return false
        val status = (context.getSystemService(Context.POWER_SERVICE) as? PowerManager)?.currentThermalStatus ?: return false
        return status >= PowerManager.THERMAL_STATUS_SEVERE
    }

    fun animatorScale(context: Context): Float = try {
        Settings.Global.getFloat(context.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f)
    } catch (_: Exception) {
        1f
    }

    /**
     * System high-contrast text. UNCLEAR: this key is not in the public SDK (the constant is hidden),
     * so it may be absent on some devices; a missing value reads as off.
     */
    fun isHighContrast(context: Context): Boolean = try {
        Settings.Secure.getInt(context.contentResolver, "high_text_contrast_enabled", 0) == 1
    } catch (_: Exception) {
        false
    }

    /** The system accent on Android 12 and later; null below that. */
    fun deviceAccent(context: Context): Int? =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            context.getColor(android.R.color.system_accent1_500)
        } else {
            null
        }
}

/**
 * Drop-in replacement for the `ViolenceTheme(...)` call in MainActivity. With the style OFF it is
 * exactly `ViolenceTheme(darkTheme, font) { content() }`: no provider, no typography change, no
 * extra state. With it ON it applies the Inter typography and provides the style state, the accent
 * tokens and the heading styles to everything below.
 */
@Composable
fun ViolenceStyledTheme(
    darkTheme: Boolean,
    font: AppFont,
    content: @Composable () -> Unit,
) {
    val enabled by ViolenceStyleSettings.enabled.collectAsStateWithLifecycle()
    val pixelfall by ViolenceStyleSettings.pixelfall.collectAsStateWithLifecycle()
    ViolenceTheme(darkTheme = darkTheme, font = font) {
        // The app's whole UI sits in this slot. Turning the style on or off moves it between the plain
        // path and the host; without a movable slot Compose would treat that as a new subtree and drop every
        // remember (open pages, scroll positions, dialogs), so the owner would lose their place on a toggle.
        val current by rememberUpdatedState(content)
        val slot = remember { movableContentOf { current() } }
        if (enabled || pixelfall) {
            ViolenceStyleHost(styleEnabled = enabled, light = !darkTheme) { slot() }
        } else {
            slot()
        }
    }
}

@Composable
private fun ViolenceStyleHost(styleEnabled: Boolean, light: Boolean, content: @Composable () -> Unit) {
    val context = LocalContext.current
    val unslop by ViolenceStyleSettings.unslop.collectAsStateWithLifecycle()
    ViolenceTypographyScope(enabled = styleEnabled, unslop = unslop) {
        val background by ViolenceStyleSettings.background.collectAsStateWithLifecycle()
        val motion by ViolenceStyleSettings.motion.collectAsStateWithLifecycle()
        val intensity by ViolenceStyleSettings.intensity.collectAsStateWithLifecycle()
        val source by ViolenceStyleSettings.accentSource.collectAsStateWithLifecycle()
        val custom by ViolenceStyleSettings.customColor.collectAsStateWithLifecycle()
        val headingFont by ViolenceStyleSettings.headingFont.collectAsStateWithLifecycle()
        val forcedTransparency by ViolenceStyleSettings.reduceTransparency.collectAsStateWithLifecycle()
        val detailGlow by ViolenceStyleSettings.detailGlow.collectAsStateWithLifecycle()
        val pixelfall by ViolenceStyleSettings.pixelfall.collectAsStateWithLifecycle()
        val pixelfallFramedArtwork by ViolenceStyleSettings.pixelfallFramedArtwork.collectAsStateWithLifecycle()
        val pixelfallTrueColors by ViolenceStyleSettings.pixelfallTrueColors.collectAsStateWithLifecycle()
        val songPlaying by ViolenceStyleSong.isPlaying.collectAsStateWithLifecycle()
        val visualsSuspended by com.music.violence.ui.performance.BackgroundVisualsController.isSuspended.collectAsStateWithLifecycle()
        val reduceDynamicBlur by AppSettings.reduceDynamicBlur.collectAsStateWithLifecycle()
        val reduceAnimation by AppSettings.reduceAnimation.collectAsStateWithLifecycle()

        val signalVersion = rememberSignalVersion(context)
        val sdk = Build.VERSION.SDK_INT
        val state = remember(
            background, motion, intensity, source, custom, headingFont, forcedTransparency,
            detailGlow, reduceDynamicBlur, reduceAnimation, signalVersion, unslop, pixelfall,
        ) {
            val lite = StyleCapabilityRules.liteReason(
                sdkInt = sdk,
                lowRamDevice = StyleSignals.isLowRam(context),
                batterySaver = StyleSignals.isBatterySaver(context),
                thermalSevere = StyleSignals.isThermalSevere(context),
                reduceDynamicBlur = reduceDynamicBlur,
                userReducedTransparency = forcedTransparency,
            )
            StyleState(
                enabled = styleEnabled,
                background = background,
                motion = motion,
                intensity = intensity,
                accentSource = source,
                customColor = custom,
                headingFont = headingFont,
                // System high-contrast text also asks for solid surfaces (S6 accessibility fix).
                reduceTransparency = StyleCapabilityRules.reduceTransparency(forcedTransparency, reduceDynamicBlur) ||
                    StyleSignals.isHighContrast(context),
                detailGlow = detailGlow,
                capability = StyleCapabilityRules.capability(lite),
                liteReason = lite,
                reduceMotion = reduceAnimation || StyleCapabilityRules.systemReducesMotion(StyleSignals.animatorScale(context)),
                highContrast = StyleSignals.isHighContrast(context),
                unslop = unslop,
                pixelfall = pixelfall,
            )
        }

        val pixelfallPalette = if (state.pixelfall) {
            rememberAnimatedPixelfallPalette(rememberPixelfallPalette(state, pixelfallTrueColors), state.reduceMotion)
        } else {
            null
        }
        val dayTokens = if (pixelfallPalette != null) {
            remember(pixelfallPalette.vivid) { AccentTokens.from(pixelfallPalette.vivid) }
        } else {
            rememberAccentTokens(state)
        }
        val pixelfallModel = pixelfallPalette?.let {
            ViolencePixelfall(
                palette = it,
                motion = if (state.reduceMotion) StyleMotion.OFF else state.motion,
                intensity = state.intensity,
                running = !visualsSuspended,
                playing = songPlaying,
                framedArtwork = pixelfallFramedArtwork,
            )
        }
        // In the light version small accent text has to be darker, or it vanishes on the light page.
        val tokens = remember(dayTokens, light) {
            if (light) dayTokens.copy(textAccent = dayTokens.textAccentOnLight) else dayTokens
        }
        val headings = remember(headingFont, unslop) { ViolenceHeadingStyles.build(headingFont.family(), unslop) }
        val shared = if (!styleEnabled) {
            null
        } else {
            remember(tokens, headings, state.intensity, state.effectiveMotion, light, unslop, state.pixelfall) {
                ViolenceSharedStyle(
                    accent = Color(tokens.accent),
                    accentSoft = Color(tokens.accentSoft),
                    textAccent = Color(tokens.textAccent),
                    neutral = tokens.neutral,
                    strength = state.intensity.peakAlpha,
                    displayCaps = headings.displayCaps,
                    displayItalic = headings.displayItalic,
                    sectionCaps = headings.sectionCaps,
                    cardTitleCaps = headings.cardTitleCaps,
                    label = headings.label,
                    motion = state.effectiveMotion != StyleMotion.OFF,
                    light = light,
                    ink = if (light) LIGHT_INK else Color.White,
                    unslop = unslop,
                    pixelfall = state.pixelfall,
                )
            }
        }
        // Over Pixelfall's colour the usual grey secondary text washes out, so the dark page lifts it.
        // Always applied (unchanged otherwise), so switching never rebuilds the app below.
        val baseScheme = MaterialTheme.colorScheme
        val scheme = remember(baseScheme, state.pixelfall, light) {
            if (state.pixelfall && !light) {
                baseScheme.copy(onSurfaceVariant = PIXELFALL_SECONDARY_TEXT)
            } else {
                baseScheme
            }
        }
        val backgroundLayer = androidx.compose.ui.graphics.rememberGraphicsLayer()
        val backgroundHolder = remember(backgroundLayer) { ViolenceBackgroundHolder(backgroundLayer) }

        // The start succeeded once this has been composed and one frame has been drawn.
        LaunchedEffect(Unit) {
            androidx.compose.runtime.withFrameNanos { }
            ViolenceStyleBoot.firstFrameDisplayed(context)
        }

        CompositionLocalProvider(
            LocalViolenceStyle provides state,
            LocalViolenceAccent provides tokens,
            LocalViolenceHeadings provides headings,
            LocalViolenceBackground provides backgroundHolder,
            LocalViolenceSeeThrough provides state.showsBackground(),
            LocalViolenceShared provides shared,
            LocalViolenceLight provides light,
            LocalViolencePixelfall provides pixelfallModel,
            LocalPageGlass provides { shape, onClick -> pageLiquidGlass(shape, onClick) },
        ) {
            MaterialTheme(
                colorScheme = scheme,
                shapes = MaterialTheme.shapes,
                typography = MaterialTheme.typography,
                content = content,
            )
        }
    }
}

/** Bumped when battery saver changes or the app returns to the foreground, so the signals are re-read. */
@Composable
private fun rememberSignalVersion(context: Context): Int {
    var version by remember { mutableIntStateOf(0) }
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    DisposableEffect(context, lifecycle) {
        val receiver = object : BroadcastReceiver() {
            override fun onReceive(c: Context?, intent: Intent?) {
                version++
            }
        }
        androidx.core.content.ContextCompat.registerReceiver(
            context,
            receiver,
            IntentFilter(PowerManager.ACTION_POWER_SAVE_MODE_CHANGED),
            androidx.core.content.ContextCompat.RECEIVER_NOT_EXPORTED,
        )
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) version++
        }
        lifecycle.addObserver(observer)
        onDispose {
            lifecycle.removeObserver(observer)
            context.unregisterReceiver(receiver)
        }
    }
    return version
}

/**
 * Resolves the accent and animates it: about 800 ms FastOutSlowIn, a cut under reduce motion. The
 * song colour is debounced (400 ms) so fast skipping does not flicker, and a song with dull or
 * missing artwork keeps the previous accent.
 */
@Composable
private fun rememberAccentTokens(state: StyleState): AccentTokens {
    val context = LocalContext.current
    val stableUrl = rememberStableSongUrl()

    val fromSong = state.accentSource == StyleAccentSource.FROM_SONG
    // Read the raw vibrant swatch from the cover rather than the theme-washed ArtworkPalette accent,
    // so AccentEngine performs a single perceptual OKLCH clamp without double-washing the hue.
    val songColor: Int? = if (!fromSong || stableUrl == null) null else rememberArtworkRawAccent(stableUrl)

    var held by remember { mutableStateOf<Int?>(null) }
    LaunchedEffect(songColor) {
        if (songColor == null) return@LaunchedEffect
        val colour = if (AccentMath.isDull(songColor)) AccentPreset.WHITE.argb else songColor
        if (AccentEngine.shouldReplace(held, colour)) held = colour
    }

    val resolved = AccentEngine.resolve(
        source = state.accentSource,
        songColor = held,
        deviceAccent = StyleSignals.deviceAccent(context),
        custom = state.customColor,
    )
    return rememberAnimatedTokens(resolved.argb, state)
}

/** The current song's artwork, held back briefly so fast skipping does not flicker. */
@Composable
private fun rememberStableSongUrl(): String? {
    val songUrl by ViolenceStyleSong.artworkUrl.collectAsStateWithLifecycle()
    var stableUrl by remember { mutableStateOf(songUrl) }
    LaunchedEffect(songUrl) {
        if (songUrl != stableUrl) {
            delay(SONG_DEBOUNCE_MS)
            stableUrl = songUrl
        }
    }
    return stableUrl
}

/** The tokens of [argb], reached by a short fade from the previous colour. */
@Composable
private fun rememberAnimatedTokens(argb: Int, state: StyleState): AccentTokens {
    val animated by animateColorAsState(
        targetValue = Color(argb),
        animationSpec = if (state.reduceMotion) snap() else tween(ACCENT_FADE_MS, easing = FastOutSlowInEasing),
        label = "violenceStyleAccent",
    )
    return remember(animated) { AccentTokens.from(animated.toArgb()) }
}

/** Pixelfall's five colours, driven by the current song's artwork swatches or the accent source. */
@Composable
private fun rememberPixelfallPalette(state: StyleState, trueColors: Boolean): PixelfallPalette {
    val context = LocalContext.current
    val stableUrl = rememberStableSongUrl()
    val fromSong = state.accentSource == StyleAccentSource.FROM_SONG
    val swatches = rememberArtworkRichSwatches(if (fromSong) stableUrl else null)
    var held by remember { mutableStateOf<PixelfallPalette?>(null) }
    var lastTrueColors by remember { mutableStateOf(trueColors) }
    LaunchedEffect(swatches, trueColors) {
        val colours = swatches ?: return@LaunchedEffect
        val next = if (trueColors) {
            PixelfallPalettes.fromTrueArtwork(colours.first(), colours.drop(1))
        } else {
            PixelfallPalettes.from(colours.first(), colours.drop(1))
        }
        val current = held
        val modeChanged = lastTrueColors != trueColors
        if (
            current == null ||
            modeChanged ||
            AccentEngine.shouldReplace(current.vivid, next.vivid) ||
            AccentEngine.shouldReplace(current.deepGlow, next.deepGlow)
        ) {
            held = next
            lastTrueColors = trueColors
        }
    }
    return PixelfallPalettes.resolve(
        source = state.accentSource,
        song = held,
        deviceAccent = StyleSignals.deviceAccent(context),
        custom = state.customColor,
        trueColors = trueColors,
    )
}

/** Smoothly crossfades all five Pixelfall stops when the song accent changes. */
@Composable
private fun rememberAnimatedPixelfallPalette(target: PixelfallPalette, reduceMotion: Boolean): PixelfallPalette {
    val spec: AnimationSpec<Color> = if (reduceMotion) snap() else tween(ACCENT_FADE_MS, easing = FastOutSlowInEasing)
    val highlight by animateColorAsState(Color(target.highlight), spec, label = "pixelfallHighlight")
    val soft by animateColorAsState(Color(target.soft), spec, label = "pixelfallSoft")
    val vivid by animateColorAsState(Color(target.vivid), spec, label = "pixelfallVivid")
    val deepGlow by animateColorAsState(Color(target.deepGlow), spec, label = "pixelfallDeepGlow")
    val floor by animateColorAsState(Color(target.floor), spec, label = "pixelfallFloor")
    return PixelfallPalette(
        highlight = highlight.toArgb(),
        soft = soft.toArgb(),
        vivid = vivid.toArgb(),
        deepGlow = deepGlow.toArgb(),
        floor = floor.toArgb(),
    )
}

private val PIXELFALL_SECONDARY_TEXT = Color(0xFFC6C4D0)

/** The colour of type and lines on the light page: a near-black with a hint of violet. */
internal val LIGHT_INK = Color(0xFF16131C)

private const val SONG_DEBOUNCE_MS = 400L
private const val NEUTRAL_SETTLE_MS = 700L
private const val ACCENT_FADE_MS = 800
