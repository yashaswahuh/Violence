package com.music.violence.ui.tv.screens

import kotlinx.coroutines.launch
import androidx.compose.ui.platform.LocalContext
import androidx.compose.runtime.rememberCoroutineScope
import android.widget.Toast
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.music.violence.BuildConfig
import com.music.violence.data.AppUpdateChecker
import com.music.violence.data.listentogether.ListenTogether
import com.music.violence.data.profile.ProfileManager
import com.music.violence.data.settings.AppSettings
import com.music.violence.data.settings.TvSettings
import com.music.violence.ui.MainViewModel
import com.music.violence.ui.tv.TvAppMark
import com.music.violence.ui.tv.audio.TvSpatialAudioEngine
import com.music.violence.ui.tv.components.TvChromePinned
import com.music.violence.ui.tv.components.TvListHeader
import com.music.violence.ui.tv.components.TvListRow
import com.music.violence.data.sources.SourceRegistry
import com.music.violence.ui.tv.dialogs.TvSourcesDialog
import com.music.violence.ui.tv.dialogs.TvAboutDialog
import com.music.violence.ui.tv.dialogs.TvEqualizerDialog
import com.music.violence.ui.tv.dialogs.TvFriendsDialog
import com.music.violence.ui.tv.dialogs.TvListenTogetherDialog
import com.music.violence.ui.tv.dialogs.TvProfileDialog
import com.music.violence.ui.tv.dialogs.TvLyricsSourcesDialog
import com.music.violence.ui.tv.dialogs.TvRefreshRateDialog
import com.music.violence.ui.tv.dialogs.TvScrobbleDialog
import com.music.violence.data.settings.TvPlayerStyle
import com.music.violence.ui.tv.dialogs.TvThemeDialog
import com.music.violence.ui.tv.dialogs.TvUpdateDialog
import com.music.violence.ui.tv.display.TvRefreshRateController
import com.music.violence.ui.tv.personalization.AppThemeOption
import com.music.violence.ui.tv.theme.TvDimensions
import com.music.violence.ui.tv.theme.TvGlass
import com.music.violence.ui.tv.theme.TvType

// Discord Rich Presence is hidden on TV for now; TvDiscordDialog is kept for when it returns.
private enum class SettingsSheet { Theme, RefreshRate, Equalizer, Sources, Scrobbling, LyricsSources, Update, About, Jam, Profile, Friends }

private const val DefaultBlurb = "Playback, sound and display preferences for Violence on this TV."

/**
 * Settings, as tvOS lays it out: the app on the left with a plain description of
 * whatever row has focus, the grouped rows on the right. Values are written out
 * ("On", "6 s") and change in place on select; rows that need a choice open one.
 */
@Composable
fun TvSettingsScreen(
    viewModel: MainViewModel,
    onOpenAccount: () -> Unit,
    onRunSetupAgain: () -> Unit,
    modifier: Modifier = Modifier,
    /** A Listen Together code that arrived as a violence://party/<CODE> link: opens the Jam dialog filled in. */
    jamInviteCode: String? = null,
    onJamInviteHandled: () -> Unit = {},
) {
    TvChromePinned()
    val jamState by ListenTogether.state.collectAsState()
    val signedIn by viewModel.signedIn.collectAsState()
    val account by viewModel.account.collectAsState()

    val automix by AppSettings.smartFadeEnabled.collectAsState()
    val crossfade by AppSettings.crossfadeSeconds.collectAsState()
    val autoplay by AppSettings.autoplay.collectAsState()
    val skipSilence by AppSettings.skipSilence.collectAsState()
    val eqEnabled by AppSettings.equalizerEnabled.collectAsState()
    val spatial by TvSettings.spatialAudioEnabled.collectAsState()
    val loudness by AppSettings.loudnessNormalization.collectAsState()
    val usbDac by AppSettings.preferUsbDac.collectAsState()
    val syncedLyrics by AppSettings.syncedLyrics.collectAsState()
    val lyricsSources by AppSettings.lyricsSources.collectAsState()
    val canvas by AppSettings.animatedCanvas.collectAsState()
    val lyricsCanvas by TvSettings.tvLyricsCanvasEnabled.collectAsState()
    val nerdStats by AppSettings.showNerdStats.collectAsState()
    val themeId by TvSettings.tvTheme.collectAsState()
    val playerStyle by TvSettings.tvPlayerStyle.collectAsState()
    val uiScale by TvSettings.tvUiScale.collectAsState()
    val refreshRate by TvRefreshRateController.preference.collectAsState()
    val reduceMotion by AppSettings.reduceAnimation.collectAsState()
    val reduceTransparency by AppSettings.reduceDynamicBlur.collectAsState()
    val pixelfallOn by TvSettings.tvPixelfallEnabled.collectAsState()
    val pixelfallTrueColors by TvSettings.tvPixelfallTrueColors.collectAsState()

    var blurb by remember { mutableStateOf(DefaultBlurb) }
    var sheet by remember { mutableStateOf<SettingsSheet?>(null) }
    val update by AppUpdateChecker.available.collectAsState()
    val context = LocalContext.current
    val updateScope = rememberCoroutineScope()
    var checkingForUpdate by remember { mutableStateOf(false) }
    val myProfile by ProfileManager.profile.collectAsState()
    val friendList by ProfileManager.friends.collectAsState()
    LaunchedEffect(jamInviteCode) {
        if (jamInviteCode != null) sheet = SettingsSheet.Jam
    }

    Row(
        modifier = modifier
            .fillMaxSize()
            .padding(top = TvDimensions.ContentTop),
    ) {
        Column(
            modifier = Modifier
                .weight(0.42f)
                .fillMaxHeight()
                .padding(horizontal = 32.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center,
        ) {
            TvAppMark(size = 120.dp)
            Spacer(modifier = Modifier.height(22.dp))
            AnimatedContent(
                targetState = blurb,
                transitionSpec = { fadeIn().togetherWith(fadeOut()) },
                label = "settingsBlurb",
            ) { text ->
                Text(
                    text = text,
                    style = TvType.Callout,
                    color = TvGlass.TextSecondary,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.widthIn(max = 272.dp),
                )
            }
        }

        LazyColumn(
            modifier = Modifier
                .weight(0.58f)
                .fillMaxHeight(),
            contentPadding = PaddingValues(end = TvDimensions.SafeMarginHorizontal, bottom = 38.dp),
            verticalArrangement = Arrangement.spacedBy(5.dp),
        ) {
            item { TvListHeader("Account") }
            item {
                TvListRow(
                    title = "YouTube Music",
                    value = if (signedIn) account?.name ?: "Signed In" else "Sign In",
                    onFocused = { blurb = "Your library, playlists and recommendations come from this account." },
                    onClick = onOpenAccount,
                )
            }

            item { TvListHeader("Playback") }
            item {
                TvListRow(
                    title = "Automix",
                    value = onOff(automix),
                    onFocused = { blurb = "Blends one song into the next, matched to their tempo." },
                    onClick = { AppSettings.setSmartFadeEnabled(!automix) },
                )
            }
            item {
                TvListRow(
                    title = "Crossfade",
                    value = if (crossfade > 0) "$crossfade s" else "Off",
                    onFocused = { blurb = "Fades each song out as the next one fades in. Select to change the length." },
                    onClick = {
                        AppSettings.setCrossfadeSeconds(
                            when (crossfade) {
                                0 -> 3
                                3 -> 6
                                6 -> 10
                                else -> 0
                            },
                        )
                    },
                )
            }
            item {
                TvListRow(
                    title = "Autoplay",
                    value = onOff(autoplay),
                    onFocused = { blurb = "When the queue ends, keeps playing music similar to what you were listening to." },
                    onClick = { AppSettings.setAutoplay(!autoplay) },
                )
            }
            item {
                TvListRow(
                    title = "Skip Silence",
                    value = onOff(skipSilence),
                    onFocused = { blurb = "Skips over silent stretches at the start and end of songs." },
                    onClick = { AppSettings.setSkipSilence(!skipSilence) },
                )
            }

            item { TvListHeader("Sound") }
            item {
                TvListRow(
                    title = "Equalizer",
                    value = onOff(eqEnabled),
                    onFocused = { blurb = "Shape the sound with presets or seven bands of your own." },
                    onClick = { sheet = SettingsSheet.Equalizer },
                )
            }
            item {
                TvListRow(
                    title = "Spatial Audio",
                    value = onOff(spatial),
                    onFocused = { blurb = "Widens stereo music using the TV's audio virtualizer, where it has one." },
                    onClick = {
                        TvSettings.setSpatialAudioEnabled(!spatial)
                        TvSpatialAudioEngine.setEnabled(!spatial)
                    },
                )
            }
            item {
                TvListRow(
                    title = "Sound Check",
                    value = onOff(loudness),
                    onFocused = { blurb = "Plays every song at the same perceived loudness." },
                    onClick = { AppSettings.setLoudnessNormalization(!loudness) },
                )
            }
            item {
                val allSources by SourceRegistry.configs.collectAsState()
                val addonCount = allSources.count { it.kind.isUserAdded && it.enabled }
                TvListRow(
                    title = "Sources & Addons",
                    value = if (addonCount == 0) "YouTube" else "$addonCount Addon${if (addonCount == 1) "" else "s"}",
                    onFocused = { blurb = "Add custom BitChord/Violence addon links or modules for lossless audio." },
                    onClick = { sheet = SettingsSheet.Sources },
                )
            }
            item {
                TvListRow(
                    title = "USB DAC",
                    value = onOff(usbDac),
                    onFocused = { blurb = "Sends audio straight to a connected USB DAC, unchanged, when one is attached." },
                    onClick = { AppSettings.setPreferUsbDac(!usbDac) },
                )
            }

            item { TvListHeader("Now Playing") }
            item {
                TvListRow(
                    title = "Synced Lyrics",
                    value = onOff(syncedLyrics),
                    onFocused = { blurb = "Lyrics that follow along with the song, line by line." },
                    onClick = { AppSettings.setSyncedLyrics(!syncedLyrics) },
                )
            }
            item {
                TvListRow(
                    title = "Lyrics Sources",
                    value = "${lyricsSources.size} On",
                    onFocused = { blurb = "Choose which lyric databases to ask, and in what order." },
                    onClick = { sheet = SettingsSheet.LyricsSources },
                )
            }
            item {
                TvListRow(
                    title = "Motion Artwork",
                    value = onOff(canvas),
                    onFocused = { blurb = "Plays a song's looping video artwork behind the player, when it has one." },
                    onClick = { AppSettings.setAnimatedCanvas(!canvas) },
                )
            }
            item {
                TvListRow(
                    title = "Motion Artwork in Lyrics",
                    value = onOff(lyricsCanvas),
                    onFocused = { blurb = "Keeps the video artwork playing behind full-screen lyrics." },
                    onClick = { TvSettings.setTvLyricsCanvasEnabled(!lyricsCanvas) },
                )
            }
            item {
                TvListRow(
                    title = "Stats for Nerds",
                    value = onOff(nerdStats),
                    onFocused = { blurb = "Shows the codec, bitrate and sample rate of what's playing." },
                    onClick = { AppSettings.setShowNerdStats(!nerdStats) },
                )
            }

            item { TvListHeader("Display") }
            item {
                TvListRow(
                    title = "Appearance",
                    value = AppThemeOption.fromId(themeId).title,
                    onFocused = { blurb = "The background behind Violence's pages." },
                    onClick = { sheet = SettingsSheet.Theme },
                )
            }
            item {
                TvListRow(
                    title = "Player Background",
                    value = playerStyle.label,
                    onFocused = { blurb = "What Now Playing shows behind the song: the artwork's colours, or AMOLED's pure black." },
                    onClick = {
                        val styles = TvPlayerStyle.entries
                        TvSettings.setTvPlayerStyle(styles[(playerStyle.ordinal + 1) % styles.size])
                    },
                )
            }
            item {
                TvListRow(
                    title = "Interface Size",
                    value = "${(uiScale * 100).toInt()}%",
                    onFocused = { blurb = "Makes everything larger or smaller. Select to step through sizes." },
                    onClick = {
                        val steps = listOf(0.8f, 0.9f, 1f, 1.1f, 1.2f, 1.3f)
                        val next = steps.firstOrNull { it > uiScale + 0.01f } ?: steps.first()
                        TvSettings.setTvUiScale(next)
                    },
                )
            }
            item {
                TvListRow(
                    title = "Refresh Rate",
                    value = refreshRate.label.substringBefore(" ("),
                    onFocused = { blurb = "How often the screen redraws while you browse." },
                    onClick = { sheet = SettingsSheet.RefreshRate },
                )
            }
            item {
                TvListRow(
                    title = "Reduce Motion",
                    value = onOff(reduceMotion),
                    onFocused = { blurb = "Calms the moving background and other decorative animation." },
                    onClick = { AppSettings.setReduceAnimation(!reduceMotion) },
                )
            }
            item {
                TvListRow(
                    title = "Reduce Transparency",
                    value = onOff(reduceTransparency),
                    onFocused = { blurb = "Replaces blurred backgrounds with solid ones. Helps on slower TVs." },
                    onClick = { AppSettings.setReduceDynamicBlur(!reduceTransparency) },
                )
            }

            item { TvListHeader("Experimental") }
            item {
                TvListRow(
                    title = "Pixelfall",
                    value = onOff(pixelfallOn),
                    onFocused = { blurb = "Animated dithered visualizer curtains and glowing gradient backdrop driven by the song's colours." },
                    onClick = { TvSettings.setTvPixelfallEnabled(!pixelfallOn) },
                )
            }
            if (pixelfallOn) {
                item {
                    TvListRow(
                        title = "True Song-Art Colours",
                        value = onOff(pixelfallTrueColors),
                        onFocused = { blurb = "Builds all five gradient stops directly from the cover's prominent colours instead of close presets." },
                        onClick = { TvSettings.setTvPixelfallTrueColors(!pixelfallTrueColors) },
                    )
                }
            }

            item { TvListHeader("Violence Profile") }
            item {
                TvListRow(
                    title = "Profile",
                    value = myProfile?.displayName ?: "Create",
                    onFocused = { blurb = "Your name and picture in Listen Together. It is separate from your YouTube Music account, and nothing else about you is shared." },
                    onClick = { sheet = SettingsSheet.Profile },
                )
            }
            item {
                TvListRow(
                    title = "Friends",
                    value = if (friendList.isEmpty()) "None" else friendList.size.toString(),
                    onFocused = { blurb = "People you added from a profile link. Saved only on this TV." },
                    onClick = { sheet = SettingsSheet.Friends },
                )
            }

            item { TvListHeader("Listen Together") }
            item {
                TvListRow(
                    title = "Listen Together",
                    value = if (jamState.inParty) "In party ${jamState.code.orEmpty()}" else "Start or Join",
                    onFocused = { blurb = "Listen to the same music at the same moment as friends: start a party, or join one with its code." },
                    onClick = { sheet = SettingsSheet.Jam },
                )
            }

            item { TvListHeader("Connections") }
            item {
                TvListRow(
                    title = "Scrobbling",
                    onFocused = { blurb = "Last.fm and ListenBrainz." },
                    onClick = { sheet = SettingsSheet.Scrobbling },
                )
            }

            item { TvListHeader("General") }
            if (update != null) {
                item {
                    TvListRow(
                        title = "Software Update",
                        value = "${update?.version.orEmpty()} Available",
                        onFocused = { blurb = "Download and install the new version of Violence for TV." },
                        onClick = { sheet = SettingsSheet.Update },
                    )
                }
            }
            item {
                TvListRow(
                    title = "Check for Updates",
                    value = if (checkingForUpdate) "Checking..." else BuildConfig.VERSION_NAME,
                    onFocused = { blurb = "Look for a newer version of Violence for TV." },
                    onClick = {
                        if (!checkingForUpdate) {
                            checkingForUpdate = true
                            updateScope.launch {
                                val result = AppUpdateChecker.checkNow(context)
                                checkingForUpdate = false
                                when (result) {
                                    is AppUpdateChecker.CheckResult.Available -> sheet = SettingsSheet.Update
                                    AppUpdateChecker.CheckResult.UpToDate ->
                                        Toast.makeText(context, "Violence is up to date.", Toast.LENGTH_SHORT).show()
                                    AppUpdateChecker.CheckResult.Failed ->
                                        Toast.makeText(context, "Couldn't check for updates. Try again later.", Toast.LENGTH_SHORT).show()
                                    AppUpdateChecker.CheckResult.NotConfigured ->
                                        Toast.makeText(context, "Updates aren't set up for this build.", Toast.LENGTH_SHORT).show()
                                }
                            }
                        }
                    },
                )
            }
            item {
                TvListRow(
                    title = "Set Up Again",
                    onFocused = { blurb = "Go through the first-time setup again." },
                    onClick = onRunSetupAgain,
                )
            }
            item {
                TvListRow(
                    title = "About",
                    value = BuildConfig.VERSION_NAME,
                    onFocused = { blurb = DefaultBlurb },
                    onClick = { sheet = SettingsSheet.About },
                )
            }
        }
    }

    when (sheet) {
        SettingsSheet.Theme -> TvThemeDialog(onDismiss = { sheet = null })
        SettingsSheet.RefreshRate -> TvRefreshRateDialog(onDismiss = { sheet = null })
        SettingsSheet.Equalizer -> TvEqualizerDialog(onDismiss = { sheet = null })
        SettingsSheet.Sources -> TvSourcesDialog(onDismiss = { sheet = null })
        SettingsSheet.Scrobbling -> TvScrobbleDialog(onDismiss = { sheet = null })
        SettingsSheet.LyricsSources -> TvLyricsSourcesDialog(onDismiss = { sheet = null })
        SettingsSheet.Update -> update?.let { TvUpdateDialog(update = it, onDismiss = { sheet = null }) }
        SettingsSheet.About -> TvAboutDialog(onDismiss = { sheet = null })
        SettingsSheet.Profile -> TvProfileDialog(onDismiss = { sheet = null })
        SettingsSheet.Friends -> TvFriendsDialog(onDismiss = { sheet = null })
        SettingsSheet.Jam -> TvListenTogetherDialog(
            initialCode = jamInviteCode,
            onDismiss = {
                sheet = null
                onJamInviteHandled()
            },
        )
        null -> Unit
    }
}

private fun onOff(value: Boolean) = if (value) "On" else "Off"
