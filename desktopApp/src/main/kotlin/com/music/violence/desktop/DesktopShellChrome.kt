package com.music.violence.desktop

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandHorizontally
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkHorizontally
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.hoverable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.ArrowForward
import androidx.compose.material.icons.rounded.ContentPaste
import androidx.compose.material.icons.rounded.FastForward
import androidx.compose.material.icons.rounded.FastRewind
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.Groups
import androidx.compose.material.icons.rounded.Headphones
import androidx.compose.material.icons.rounded.MoreHoriz
import androidx.compose.material.icons.rounded.OpenInFull
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PictureInPictureAlt
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.VolumeOff
import androidx.compose.material.icons.rounded.VolumeUp
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.music.violence.data.model.ROW_ART_PX
import com.music.violence.data.model.Song
import com.music.violence.ui.components.SourceQualityBadge
import com.music.violence.ui.components.sourceQualityBadge
import com.music.violence.ui.icons.ViolenceIcons
import com.music.violence.ui.player.rememberMixPulse
import com.music.violence.ui.profile.ProfileAvatar
import com.music.violence.ui.violencestyle.LocalDesktopChromaticAberration
import com.music.violence.ui.violencestyle.LocalViolenceAccent
import com.music.violence.ui.violencestyle.LocalViolenceStyle
import com.music.violence.ui.violencestyle.desktopLightweightGlass
import com.music.violence.ui.violencestyle.desktopLiquidPill
import com.music.violence.ui.violencestyle.violenceCapsuleGlowFor
import org.jetbrains.compose.resources.painterResource
import violence.desktopapp.generated.resources.Res
import violence.desktopapp.generated.resources.logo_mark

internal val DESKTOP_OVERLAY_TOP_BAR_HEIGHT = 54.dp
internal val DESKTOP_FLOATING_PILL_HEIGHT = 68.dp
internal val DESKTOP_FLOATING_PILL_BOTTOM_OFFSET = 16.dp

/**
 * Minimal, Web-aligned overlay top navigation strip (`48dp`):
 * frosted glass Back/Forward pills on the left, draggable native window caption across
 * empty space, and subtle Jam / Receive / Account actions on the right.
 */
@Composable
internal fun DesktopOverlayTopBar(
    compact: Boolean,
    canGoBack: Boolean,
    canGoForward: Boolean,
    onBack: () -> Unit,
    onForward: () -> Unit,
    accountAvatar: String?,
    onOpenAccounts: () -> Unit,
    partyInSession: Boolean,
    partyMemberCount: Int,
    onOpenListenTogether: () -> Unit,
    onOpenReceive: () -> Unit,
    onOpenProfile: () -> Unit,
) {
    val titleBarEnabled by DesktopTitleBarSetting.enabled.collectAsState()
    val inlineCaption = DesktopPlatform.drawsOwnWindowFrame && !titleBarEnabled
    val userProfile by DesktopProfileManager.profile.collectAsState()

    DesktopTitleBarDragArea(
        Modifier
            .fillMaxWidth()
            .height(DESKTOP_OVERLAY_TOP_BAR_HEIGHT),
    ) {
        Row(
            Modifier
                .fillMaxSize()
                .padding(horizontal = 16.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (compact && inlineCaption) {
                DesktopWindowButtons()
                Spacer(Modifier.width(10.dp))
            }
            Row(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                OverlayNavPillButton(
                    enabled = canGoBack,
                    onClick = onBack,
                ) {
                    Icon(
                        Icons.AutoMirrored.Rounded.ArrowBack,
                        DesktopStrings["back", "Back"],
                        tint = if (canGoBack) Color.White else Color.White.copy(alpha = 0.35f),
                        modifier = Modifier.size(17.dp),
                    )
                }
                OverlayNavPillButton(
                    enabled = canGoForward,
                    onClick = onForward,
                ) {
                    Icon(
                        Icons.AutoMirrored.Rounded.ArrowForward,
                        "Forward",
                        tint = if (canGoForward) Color.White else Color.White.copy(alpha = 0.35f),
                        modifier = Modifier.size(17.dp),
                    )
                }
            }

            Spacer(Modifier.weight(1f))

            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                if (partyInSession) {
                    val pillShape = RoundedCornerShape(percent = 50)
                    Row(
                        modifier = Modifier
                            .height(34.dp)
                            .desktopBarGlass(pillShape, interactive = true)
                            .clickable(onClick = onOpenListenTogether)
                            .padding(horizontal = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        Icon(Icons.Rounded.Groups, null, tint = Color(0xFF32D74B), modifier = Modifier.size(15.dp))
                        Text(
                            text = "Jam · $partyMemberCount",
                            style = MaterialTheme.typography.labelSmall,
                            color = Color.White,
                            fontWeight = FontWeight.SemiBold,
                        )
                    }
                }
                if (compact) {
                    OverlayNavPillButton(enabled = true, onClick = onOpenReceive) {
                        Icon(
                            Icons.Rounded.ContentPaste,
                            "Receive link",
                            tint = Color.White.copy(alpha = 0.88f),
                            modifier = Modifier.size(15.dp),
                        )
                    }
                }
                if (userProfile != null) {
                    Box(
                        Modifier
                            .size(34.dp)
                            .desktopBarGlass(CircleShape, interactive = true)
                            .clickable(onClick = onOpenProfile),
                        contentAlignment = Alignment.Center,
                    ) {
                        ProfileAvatar(
                            avatarId = userProfile!!.avatarId,
                            color = userProfile!!.color,
                            name = userProfile!!.displayName,
                            size = 24.dp,
                        )
                    }
                }
                DesktopAccountButton(avatar = accountAvatar, onClick = onOpenAccounts)
            }
        }
    }
}

@Composable
private fun OverlayNavPillButton(
    enabled: Boolean,
    onClick: () -> Unit,
    content: @Composable () -> Unit,
) {
    Box(
        Modifier
            .size(34.dp)
            .desktopBarGlass(CircleShape, interactive = enabled)
            .desktopHoverWash(restAlpha = 0f, hoverAlpha = 0.12f)
            .clickable(enabled = enabled, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        content()
    }
}

/**
 * Web-aligned bottom floating glass player pill (`58dp` tall, `max 740dp` wide, rounded pill),
 * elevated with native desktop controls: live Automix scrubber, quality badge, Audio Output
 * device picker, Mini-Player toggle, and expandable inline volume slider.
 */
@Composable
internal fun DesktopFloatingPlayerPill(
    song: Song?,
    liked: Boolean,
    isPlaying: Boolean,
    isLoading: Boolean,
    previousEnabled: Boolean,
    progressProvider: () -> Float,
    volume: Float,
    shuffle: Boolean,
    repeatMode: DesktopRepeatMode,
    sidePanel: DesktopSidePanel?,
    onPlayPause: () -> Unit,
    onPrevious: () -> Unit,
    onNext: () -> Unit,
    onShuffleChange: (Boolean) -> Unit,
    onRepeatModeChange: (DesktopRepeatMode) -> Unit,
    onSeekFraction: (Float) -> Unit,
    onToggleLike: () -> Unit,
    onOpenNowPlaying: () -> Unit,
    onOpenArtist: ((String?, String) -> Unit)? = null,
    onVolumeChange: (Float) -> Unit,
    onOpenAudioOutput: () -> Unit,
    onOpenLyrics: () -> Unit,
    onOpenQueue: () -> Unit,
    songActions: DesktopSongActions?,
    onRevertToOriginal: (() -> Unit)? = null,
    onUpgradeQuality: (() -> Unit)? = null,
    modifier: Modifier = Modifier,
) {
    val styleState = LocalViolenceStyle.current
    val tokens = LocalViolenceAccent.current
    val mixBlend = DesktopPlayerSettings.smartMixBlend.collectAsState()
    val transitionWindow = DesktopPlayerSettings.smartTransitionWindow.collectAsState()
    val reduceAnimation by DesktopPlayerSettings.reduceAnimation.collectAsState()
    val mixPulse = rememberMixPulse({ mixBlend.value }, enabled = !reduceAnimation, slow = true)

    val pillShape = RoundedCornerShape(percent = 50)
    val activeAccent = if ((styleState.enabled || styleState.pixelfall) && !tokens.neutral) {
        Color(tokens.accent)
    } else {
        Color(0xFFFA586A)
    }

    val pillInteraction = remember { MutableInteractionSource() }
    val pillHovered by pillInteraction.collectIsHoveredAsState()
    var volumeOpen by remember { mutableStateOf(false) }
    var songMenuOpen by remember(song?.videoId) { mutableStateOf(false) }

    Box(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 20.dp, vertical = DESKTOP_FLOATING_PILL_BOTTOM_OFFSET),
        contentAlignment = Alignment.Center,
    ) {
        Row(
            modifier = Modifier
                .widthIn(min = 540.dp, max = 780.dp)
                .fillMaxWidth()
                .height(DESKTOP_FLOATING_PILL_HEIGHT)
                .hoverable(pillInteraction)
                .desktopLiquidPill(
                    shape = pillShape,
                    blurRadius = 10.dp,
                    refractionHeight = 14.dp,
                    refractionAmount = 24.dp,
                    chromaticAberration = LocalDesktopChromaticAberration.current,
                )
                .then(
                    if (isPlaying && (styleState.enabled || styleState.pixelfall)) {
                        Modifier.violenceCapsuleGlowFor(styleState, tokens, cornerRadius = 32.dp)
                    } else {
                        Modifier
                    },
                )
                .padding(horizontal = 16.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            // Left transport cluster
            Row(
                horizontalArrangement = Arrangement.spacedBy(1.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                DesktopToolbarButton(onClick = { onShuffleChange(!shuffle) }, size = 28.dp) {
                    Icon(
                        ViolenceIcons.Shuffle,
                        DesktopStrings["shuffle", "Shuffle"],
                        tint = if (shuffle) activeAccent else DesktopSecondary,
                        modifier = Modifier.size(17.dp),
                    )
                }
                DesktopToolbarButton(onClick = onPrevious, enabled = song != null && previousEnabled, size = 28.dp) {
                    Icon(
                        Icons.Rounded.FastRewind,
                        DesktopStrings["widget_previous", "Previous"],
                        tint = if (song != null && previousEnabled) Color.White else DesktopSecondary.copy(alpha = 0.40f),
                        modifier = Modifier.size(20.dp),
                    )
                }
                DesktopToolbarButton(onClick = onPlayPause, enabled = song != null, size = 36.dp) {
                    val playFill = if (song != null && isPlaying) {
                        activeAccent.copy(alpha = 0.24f)
                    } else {
                        Color.White.copy(alpha = 0.10f)
                    }
                    Box(
                        Modifier
                            .size(34.dp)
                            .desktopLightweightGlass(
                                shape = CircleShape,
                                fillColor = playFill,
                                highlightAlpha = 0.72f,
                                borderAlpha = 0.22f,
                            ),
                        contentAlignment = Alignment.Center,
                    ) {
                        if (isLoading) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(16.dp),
                                color = Color.White,
                                strokeWidth = 2.dp,
                            )
                        } else {
                            Icon(
                                if (isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                                if (isPlaying) "Pause" else "Play",
                                tint = if (song != null) Color.White else DesktopSecondary.copy(alpha = 0.45f),
                                modifier = Modifier.size(21.dp),
                            )
                        }
                    }
                }
                DesktopToolbarButton(onClick = onNext, enabled = song != null, size = 28.dp) {
                    Icon(
                        Icons.Rounded.FastForward,
                        DesktopStrings["widget_next", "Next"],
                        tint = if (song != null) Color.White else DesktopSecondary.copy(alpha = 0.40f),
                        modifier = Modifier.size(20.dp),
                    )
                }
                DesktopToolbarButton(onClick = { onRepeatModeChange(repeatMode.next()) }, size = 28.dp) {
                    val tint = if (repeatMode != DesktopRepeatMode.OFF) activeAccent else DesktopSecondary
                    if (repeatMode == DesktopRepeatMode.ONE) {
                        Text(
                            "1",
                            color = tint,
                            fontWeight = FontWeight.Bold,
                            style = MaterialTheme.typography.labelMedium,
                            modifier = Modifier.semantics { contentDescription = "Repeat one" },
                        )
                    } else {
                        Icon(
                            ViolenceIcons.Repeat,
                            "Repeat ${repeatMode.label()}",
                            tint = tint,
                            modifier = Modifier.size(17.dp),
                        )
                    }
                }
            }

            // Center LCD
            Box(
                Modifier
                    .weight(1f)
                    .fillMaxHeight()
                    .padding(horizontal = 12.dp),
                contentAlignment = Alignment.Center,
            ) {
                if (song == null) {
                    androidx.compose.foundation.Image(
                        painter = painterResource(Res.drawable.logo_mark),
                        contentDescription = "Violence",
                        alpha = 0.42f,
                        modifier = Modifier.size(width = 26.dp, height = 17.dp),
                    )
                } else {
                    Column(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(top = 7.dp, bottom = 3.dp),
                        verticalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Row(
                            Modifier
                                .fillMaxWidth()
                                .weight(1f),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            // Artwork with hover expand glyph (matching Web Lcd.tsx)
                            val artShape = RoundedCornerShape(9.dp)
                            Box(
                                Modifier
                                    .size(38.dp)
                                    .clip(artShape)
                                    .border(0.6.dp, Color.White.copy(alpha = 0.22f), artShape)
                                    .clickable(onClick = onOpenNowPlaying),
                            ) {
                                DesktopArtwork(
                                    song.thumbnailUrl,
                                    Modifier.fillMaxSize(),
                                    px = ROW_ART_PX,
                                )
                                if (pillHovered) {
                                    Box(
                                        Modifier
                                            .fillMaxSize()
                                            .background(Color.Black.copy(alpha = 0.48f)),
                                        contentAlignment = Alignment.Center,
                                    ) {
                                        Icon(
                                            Icons.Rounded.OpenInFull,
                                            "Open Now Playing",
                                            tint = Color.White,
                                            modifier = Modifier.size(14.dp),
                                        )
                                    }
                                }
                            }
                            Spacer(Modifier.width(10.dp))
                            Column(
                                Modifier
                                    .weight(1f)
                                    .clickable(onClick = onOpenNowPlaying),
                                verticalArrangement = Arrangement.spacedBy(1.dp),
                            ) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Text(
                                        text = song.title,
                                        color = Color.White,
                                        style = MaterialTheme.typography.labelLarge,
                                        fontWeight = FontWeight.SemiBold,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier.weight(1f, fill = false),
                                    )
                                    song.sourceQualityBadge()?.let { quality ->
                                        Spacer(Modifier.width(6.dp))
                                        SourceQualityBadge(
                                            quality = quality,
                                            color = activeAccent,
                                            style = MaterialTheme.typography.labelSmall.copy(fontSize = 9.sp),
                                        )
                                    }
                                }
                                Text(
                                    text = song.artist,
                                    color = DesktopSecondary,
                                    style = MaterialTheme.typography.labelSmall,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = if (onOpenArtist != null && song.artist.isNotBlank()) {
                                        Modifier.clickable { onOpenArtist(song.artistId, song.artist) }
                                    } else {
                                        Modifier
                                    },
                                )
                            }
                            if (isPlaying) {
                                Spacer(Modifier.width(6.dp))
                                Icon(
                                    Icons.Rounded.GraphicEq,
                                    contentDescription = null,
                                    tint = activeAccent.copy(alpha = mixPulse.alpha(0.92f)),
                                    modifier = Modifier.size(15.dp),
                                )
                            }
                        }

                        Spacer(Modifier.height(4.dp))

                        // Bottom-edge interactive scrubber inside LCD with clean separation from art & artist
                        val progress = progressProvider().coerceIn(0f, 1f)
                        DesktopThinSlider(
                            value = progress + (1f - progress) * mixPulse.cover,
                            onValueChange = onSeekFraction,
                            mixing = mixBlend.value != null,
                            transitionWindow = transitionWindow.value
                                ?.takeIf { it.end > it.start }
                                ?.let { it.start..it.end },
                            idleHeight = 2.5.dp,
                            activeHeight = 5.dp,
                            verticalHitPadding = 6.dp,
                            activeColor = activeAccent.copy(alpha = mixPulse.alpha(0.92f)),
                            inactiveColor = Color.White.copy(alpha = 0.14f),
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }
                }
            }

            // Right actions + expandable volume
            val latestVolume by rememberUpdatedState(volume)
            Row(
                modifier = Modifier
                    .pointerInput(Unit) {
                        awaitPointerEventScope {
                            while (true) {
                                val event = awaitPointerEvent(PointerEventPass.Final)
                                if (event.type == PointerEventType.Exit) {
                                    volumeOpen = false
                                }
                            }
                        }
                    },
                horizontalArrangement = Arrangement.spacedBy(2.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                AnimatedVisibility(
                    visible = !volumeOpen,
                    enter = fadeIn(),
                    exit = fadeOut(),
                ) {
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(2.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        if (song != null) {
                            DesktopToolbarButton(onClick = onToggleLike, size = 28.dp) {
                                Icon(
                                    if (liked) ViolenceIcons.HeartFilled else ViolenceIcons.Heart,
                                    "Favorite",
                                    tint = if (liked) activeAccent else Color.White.copy(alpha = 0.85f),
                                    modifier = Modifier.size(16.dp),
                                )
                            }
                            if (songActions != null) {
                                Box {
                                    DesktopToolbarButton(onClick = { songMenuOpen = true }, size = 28.dp) {
                                        Icon(
                                            Icons.Rounded.MoreHoriz,
                                            DesktopStrings["more", "More"],
                                            tint = Color.White.copy(alpha = 0.85f),
                                            modifier = Modifier.size(18.dp),
                                        )
                                    }
                                    if (songMenuOpen) {
                                        DesktopSongMenuFor(
                                            song = song,
                                            liked = liked,
                                            actions = songActions,
                                            onToggleLike = onToggleLike,
                                            onRevertToOriginal = onRevertToOriginal,
                                            onUpgradeQuality = onUpgradeQuality,
                                            onDismiss = { songMenuOpen = false },
                                        )
                                    }
                                }
                            }
                        }
                        DesktopToolbarButton(onClick = onOpenLyrics, size = 28.dp) {
                            Icon(
                                ViolenceIcons.LyricsQuote,
                                DesktopStrings["lyrics", "Lyrics"],
                                tint = if (sidePanel == DesktopSidePanel.LYRICS) activeAccent else Color.White.copy(alpha = 0.85f),
                                modifier = Modifier.size(17.dp),
                            )
                        }
                        DesktopToolbarButton(onClick = onOpenQueue, size = 28.dp) {
                            Icon(
                                ViolenceIcons.Queue,
                                DesktopStrings["queue", "Queue"],
                                tint = if (sidePanel == DesktopSidePanel.QUEUE) activeAccent else Color.White.copy(alpha = 0.85f),
                                modifier = Modifier.size(17.dp),
                            )
                        }
                        DesktopToolbarButton(onClick = onOpenAudioOutput, size = 28.dp) {
                            Icon(
                                Icons.Rounded.Headphones,
                                DesktopStrings["audio_output", "Audio output"],
                                tint = Color.White.copy(alpha = 0.85f),
                                modifier = Modifier.size(16.dp),
                            )
                        }
                        DesktopToolbarButton(onClick = { DesktopMiniPlayerManager.toggle() }, size = 28.dp) {
                            Icon(
                                Icons.Rounded.PictureInPictureAlt,
                                "Mini Player (Ctrl+M)",
                                tint = Color.White.copy(alpha = 0.85f),
                                modifier = Modifier.size(16.dp),
                            )
                        }
                    }
                }

                AnimatedVisibility(
                    visible = volumeOpen,
                    enter = expandHorizontally(expandFrom = Alignment.End) + fadeIn(),
                    exit = shrinkHorizontally(shrinkTowards = Alignment.End) + fadeOut(),
                ) {
                    Row(
                        Modifier.padding(end = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        DesktopThinSlider(
                            value = volume,
                            onValueChange = onVolumeChange,
                            idleHeight = 4.dp,
                            activeHeight = 8.dp,
                            activeColor = activeAccent,
                            modifier = Modifier.width(88.dp),
                        )
                    }
                }

                DesktopToolbarButton(
                    onClick = { volumeOpen = !volumeOpen },
                    size = 28.dp,
                ) {
                    Icon(
                        if (volume <= 0.001f) Icons.Rounded.VolumeOff else Icons.Rounded.VolumeUp,
                        DesktopStrings["d_volume", "Volume"],
                        tint = if (volumeOpen) activeAccent else Color.White.copy(alpha = 0.85f),
                        modifier = Modifier
                            .size(17.dp)
                            .pointerInput(Unit) {
                                awaitPointerEventScope {
                                    while (true) {
                                        val event = awaitPointerEvent()
                                        if (event.type == PointerEventType.Scroll) {
                                            val delta = event.changes.firstOrNull()?.scrollDelta?.y ?: 0f
                                            if (delta != 0f) {
                                                onVolumeChange((latestVolume - delta * 0.05f).coerceIn(0f, 1f))
                                            }
                                        }
                                    }
                                }
                            },
                    )
                }
            }
        }
    }
}

@Composable
internal fun DesktopBottomChrome(
    compact: Boolean,
    destination: DesktopDestination,
    song: Song?,
    isPlaying: Boolean,
    onDestinationSelected: (DesktopDestination) -> Unit,
    onExpand: () -> Unit,
    onPlayPause: () -> Unit,
    onNext: () -> Unit,
) {
    Column(
        Modifier
            .fillMaxWidth()
            .padding(horizontal = 10.dp, vertical = 8.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        if (compact && song != null) {
            DesktopMiniPlayer(
                song = song,
                isPlaying = isPlaying,
                onExpand = onExpand,
                onPlayPause = onPlayPause,
                onNext = onNext,
            )
        }
        DesktopFloatingNavigation(destination, onDestinationSelected)
    }
}

@Composable
private fun DesktopFloatingNavigation(
    destination: DesktopDestination,
    onDestinationSelected: (DesktopDestination) -> Unit,
) {
    val tabs = listOf(
        DesktopDestination.HOME to (ViolenceIcons.Home to "Home"),
        DesktopDestination.NEW to (ViolenceIcons.Explore to "New"),
        DesktopDestination.LIBRARY to (ViolenceIcons.Library to "Library"),
        DesktopDestination.SEARCH to (ViolenceIcons.Search to "Search"),
    )
    val selected = tabs.firstOrNull { it.first == destination }?.first ?: DesktopDestination.LIBRARY
    val shape = RoundedCornerShape(percent = 50)
    Surface(
        modifier = Modifier
            .widthIn(max = 440.dp)
            .fillMaxWidth()
            .desktopBarGlass(shape),
        shape = shape,
        color = Color.Transparent,
        tonalElevation = 0.dp,
    ) {
        Row(
            Modifier
                .fillMaxWidth()
                .padding(6.dp),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            val style = LocalViolenceStyle.current
            val tokens = LocalViolenceAccent.current
            tabs.forEach { (item, iconAndLabel) ->
                val isSelected = item == selected
                val navBg = if (isSelected) {
                    if (style.enabled || style.pixelfall) Color(tokens.accentSoft).copy(alpha = 0.85f)
                    else DesktopAccent.copy(alpha = 0.18f)
                } else Color.Transparent
                val navTint = if (isSelected) {
                    if (style.enabled || style.pixelfall) Color(tokens.accent) else DesktopAccent
                } else DesktopSecondary
                Column(
                    Modifier
                        .weight(1f)
                        .then(
                            if (isSelected) {
                                Modifier.desktopLightweightGlass(
                                    shape = RoundedCornerShape(percent = 50),
                                    fillColor = navBg,
                                    highlightAlpha = 0.72f,
                                    borderAlpha = 0.24f,
                                )
                            } else {
                                Modifier.clip(RoundedCornerShape(percent = 50))
                            },
                        )
                        .then(if (isSelected && (style.enabled || style.pixelfall)) Modifier.violenceCapsuleGlowFor(style, tokens) else Modifier)
                        .clickable { onDestinationSelected(item) }
                        .padding(vertical = 8.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Icon(iconAndLabel.first, iconAndLabel.second, tint = navTint, modifier = Modifier.size(20.dp))
                    Text(iconAndLabel.second, color = if (isSelected) Color.White else DesktopSecondary, style = MaterialTheme.typography.labelSmall)
                }
            }
        }
    }
}

@Composable
private fun DesktopMiniPlayer(
    song: Song,
    isPlaying: Boolean,
    onExpand: () -> Unit,
    onPlayPause: () -> Unit,
    onNext: () -> Unit,
) {
    val shape = RoundedCornerShape(percent = 50)
    Row(
        Modifier
            .widthIn(max = 440.dp)
            .fillMaxWidth()
            .desktopBarGlass(shape)
            .clickable(onClick = onExpand)
            .padding(horizontal = 12.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        DesktopArtwork(song.thumbnailUrl, Modifier.size(40.dp).clip(RoundedCornerShape(8.dp)), px = ROW_ART_PX)
        Spacer(Modifier.width(10.dp))
        Column(Modifier.weight(1f)) {
            Text(song.title, maxLines = 1, overflow = TextOverflow.Ellipsis, fontWeight = FontWeight.SemiBold)
            Text(song.artist, color = DesktopSecondary, style = MaterialTheme.typography.bodySmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        IconButton(onClick = onPlayPause) {
            Icon(if (isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow, if (isPlaying) "Pause" else "Play", tint = Color.White)
        }
        IconButton(onClick = onNext) {
            Icon(Icons.Rounded.FastForward, DesktopStrings["widget_next", "Next"], tint = Color.White)
        }
    }
}
