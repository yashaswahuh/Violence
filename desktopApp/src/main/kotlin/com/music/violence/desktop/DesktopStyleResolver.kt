package com.music.violence.desktop

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.Color
import com.music.violence.data.model.Song
import com.music.violence.ui.violencestyle.AccentEngine
import com.music.violence.ui.violencestyle.AccentMath
import com.music.violence.ui.violencestyle.AccentPreset
import com.music.violence.ui.violencestyle.AccentTokens
import com.music.violence.ui.violencestyle.PixelfallPalette
import com.music.violence.ui.violencestyle.PixelfallPalettes
import com.music.violence.ui.violencestyle.StyleAccentSource
import com.music.violence.ui.violencestyle.StyleMotion
import com.music.violence.ui.violencestyle.StyleState
import com.music.violence.ui.violencestyle.ViolencePixelfall
import kotlinx.coroutines.delay

internal data class DesktopResolvedStyle(
    val tokens: AccentTokens,
    val pixelfall: ViolencePixelfall?,
)

@Composable
internal fun rememberDesktopResolvedStyle(
    song: Song?,
    isPlaying: Boolean,
    styleState: StyleState,
    pixelfallTrueColors: Boolean,
    initialAccentArgb: Int? = null,
    initialPixelfallPalette: PixelfallPalette? = null,
): DesktopResolvedStyle {
    val songArtworkUrl = song?.thumbnailUrl
    var stableArtworkUrl by remember { mutableStateOf(songArtworkUrl) }
    LaunchedEffect(songArtworkUrl) {
        if (songArtworkUrl != stableArtworkUrl) {
            delay(400L) // SONG_DEBOUNCE_MS
            stableArtworkUrl = songArtworkUrl
        }
    }

    val fromSong = styleState.accentSource == StyleAccentSource.FROM_SONG
    val nowPlayingPalette = rememberDesktopArtworkPalette(if (fromSong) stableArtworkUrl else null)

    var heldSongAccent by remember { mutableStateOf(initialAccentArgb?.takeIf { fromSong }) }
    val songColorArgb = remember(song?.videoId, nowPlayingPalette, fromSong) {
        if (song != null && fromSong) {
            colorToArgb(nowPlayingPalette.primary)
        } else {
            null
        }
    }

    LaunchedEffect(songColorArgb) {
        if (songColorArgb == null) return@LaunchedEffect
        val colour = if (AccentMath.isDull(songColorArgb)) AccentPreset.WHITE.argb else songColorArgb
        if (AccentEngine.shouldReplace(heldSongAccent, colour)) {
            heldSongAccent = colour
        }
    }

    val resolvedAccent = remember(styleState.accentSource, heldSongAccent, styleState.customColor) {
        AccentEngine.resolve(
            source = styleState.accentSource,
            songColor = heldSongAccent,
            deviceAccent = null,
            custom = styleState.customColor,
            previousSongAccent = heldSongAccent,
        )
    }

    var heldPixelfallPalette by remember {
        mutableStateOf(initialPixelfallPalette?.takeIf { styleState.pixelfall && fromSong })
    }
    var lastPixelfallTrueColors by remember { mutableStateOf(pixelfallTrueColors) }
    LaunchedEffect(song?.videoId, nowPlayingPalette, fromSong, pixelfallTrueColors, styleState.pixelfall) {
        if (!styleState.pixelfall || !fromSong || song == null) return@LaunchedEffect
        val swatches = nowPlayingPalette.swatches
        if (swatches.isEmpty()) return@LaunchedEffect
        val next = if (pixelfallTrueColors) {
            PixelfallPalettes.fromTrueArtwork(swatches.first(), swatches.drop(1))
        } else {
            PixelfallPalettes.from(swatches.first(), swatches.drop(1))
        }
        val current = heldPixelfallPalette
        val modeChanged = lastPixelfallTrueColors != pixelfallTrueColors
        if (
            current == null ||
            modeChanged ||
            AccentEngine.shouldReplace(current.vivid, next.vivid) ||
            AccentEngine.shouldReplace(current.deepGlow, next.deepGlow)
        ) {
            heldPixelfallPalette = next
            lastPixelfallTrueColors = pixelfallTrueColors
        }
    }

    val pixelfallTarget = if (styleState.pixelfall) {
        PixelfallPalettes.resolve(
            source = styleState.accentSource,
            song = heldPixelfallPalette,
            deviceAccent = null,
            custom = styleState.customColor,
            trueColors = pixelfallTrueColors,
        )
    } else {
        null
    }
    val pixelfallSpec = if (styleState.reduceMotion) {
        snap<Color>()
    } else {
        tween<Color>(800, easing = FastOutSlowInEasing)
    }
    val pfHighlight by animateColorAsState(
        Color(pixelfallTarget?.highlight ?: PixelfallPalettes.NEUTRAL.highlight),
        pixelfallSpec,
        label = "desktopPfHighlight",
    )
    val pfSoft by animateColorAsState(
        Color(pixelfallTarget?.soft ?: PixelfallPalettes.NEUTRAL.soft),
        pixelfallSpec,
        label = "desktopPfSoft",
    )
    val pfVivid by animateColorAsState(
        Color(pixelfallTarget?.vivid ?: PixelfallPalettes.NEUTRAL.vivid),
        pixelfallSpec,
        label = "desktopPfVivid",
    )
    val pfDeep by animateColorAsState(
        Color(pixelfallTarget?.deepGlow ?: PixelfallPalettes.NEUTRAL.deepGlow),
        pixelfallSpec,
        label = "desktopPfDeep",
    )
    val pfFloor by animateColorAsState(
        Color(pixelfallTarget?.floor ?: PixelfallPalettes.NEUTRAL.floor),
        pixelfallSpec,
        label = "desktopPfFloor",
    )
    val desktopPixelfall = if (styleState.pixelfall) {
        ViolencePixelfall(
            palette = PixelfallPalette(
                highlight = colorToArgb(pfHighlight),
                soft = colorToArgb(pfSoft),
                vivid = colorToArgb(pfVivid),
                deepGlow = colorToArgb(pfDeep),
                floor = colorToArgb(pfFloor),
            ),
            motion = styleState.effectiveMotion,
            intensity = styleState.intensity,
            running = true,
            playing = isPlaying,
            framedArtwork = true,
        )
    } else {
        null
    }

    val animatedAccentColor by animateColorAsState(
        targetValue = Color(resolvedAccent.argb),
        animationSpec = if (styleState.effectiveMotion == StyleMotion.OFF) snap() else tween(800, easing = FastOutSlowInEasing),
        label = "desktopViolenceStyleAccent",
    )
    val tokens = remember(animatedAccentColor) {
        AccentTokens.from(colorToArgb(animatedAccentColor))
    }

    return DesktopResolvedStyle(tokens = tokens, pixelfall = desktopPixelfall)
}

private fun colorToArgb(color: Color): Int =
    (((color.alpha * 255f).toInt() and 0xFF) shl 24) or
        (((color.red * 255f).toInt() and 0xFF) shl 16) or
        (((color.green * 255f).toInt() and 0xFF) shl 8) or
        ((color.blue * 255f).toInt() and 0xFF)
