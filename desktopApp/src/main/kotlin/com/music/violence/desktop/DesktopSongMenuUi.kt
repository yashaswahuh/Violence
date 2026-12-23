package com.music.violence.desktop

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
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.PlaylistAdd
import androidx.compose.material.icons.automirrored.rounded.PlaylistPlay
import androidx.compose.material.icons.automirrored.rounded.QueueMusic
import androidx.compose.material.icons.automirrored.rounded.Undo
import androidx.compose.material.icons.rounded.Album
import androidx.compose.material.icons.rounded.ArrowBack
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Bedtime
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.FastForward
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.VolumeDown
import androidx.compose.runtime.collectAsState
import androidx.compose.material.icons.rounded.DownloadDone
import androidx.compose.material.icons.rounded.HighQuality
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.Radio
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.ThumbDown
import androidx.compose.material.icons.rounded.ThumbDownOffAlt
import androidx.compose.material.icons.rounded.Translate
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import com.music.violence.ui.violencestyle.LocalDesktopAppStill
import com.music.violence.ui.violencestyle.LocalDesktopBackgroundBackdrop
import com.music.violence.ui.violencestyle.LocalDesktopChromaticAberration
import com.music.violence.ui.violencestyle.LocalViolenceAccent
import com.music.violence.ui.violencestyle.LocalViolenceStyle
import com.music.violence.ui.violencestyle.desktopLiquidPill
import com.music.violence.ui.violencestyle.isDesktopLiquidGlassActive
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntRect
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Popup
import androidx.compose.ui.window.PopupPositionProvider
import androidx.compose.ui.window.PopupProperties
import com.music.violence.data.model.LikeStatus
import com.music.violence.data.model.Song
import com.music.violence.ui.LyricsProviderState
import com.music.violence.ui.icons.ViolenceIcons
import java.util.Locale

/** The verbs the song menu needs that the player does not otherwise know about. */
internal data class DesktopSongActions(
    val signedIn: Boolean,
    val disliked: Boolean,
    val downloaded: Boolean,
    val downloadInProgress: Boolean,
    val sleepTimerMinutes: Int?,
    val sleepAfterTrack: Boolean,
    val onToggleDislike: (Song) -> Unit,
    val onAddToPlaylist: (Song) -> Unit,
    val onDownload: (Song) -> Unit,
    val onRemoveDownload: (Song) -> Unit,
    val onStartRadio: (Song) -> Unit,
    val onPlayNext: (Song) -> Unit,
    val onAddToQueue: (Song) -> Unit,
    val onOpenAlbum: (String) -> Unit,
    val onOpenArtist: (String) -> Unit,
    val onSleepTimer: (Int?) -> Unit,
    val onSleepAfterTrack: () -> Unit,
    val onShare: (Song) -> Unit,
    val onPreviewBestPart: ((Song) -> Unit)? = null,
    val previewingVideoId: String? = null,
)

/**
 * One lyrics provider as the song menu's provider drawer shows it: its label,
 * what its lookup turned up, and whether it is the one the sheet shows now.
 */
internal data class DesktopLyricsProviderRow(
    val label: String,
    val state: LyricsProviderState,
    val current: Boolean,
)

/** The "…" beside the player's heart, and the menu it opens. */
@Composable
internal fun DesktopSongMenuAnchor(
    song: Song,
    liked: Boolean,
    actions: DesktopSongActions,
    onToggleLike: () -> Unit,
    onRevertToOriginal: (() -> Unit)?,
    onUpgradeQuality: (() -> Unit)?,
    modifier: Modifier = Modifier,
) {
    var open by remember(song.videoId) { mutableStateOf(false) }
    Box(modifier) {
        DesktopMoreButton(onClick = { open = true })
        if (open) {
            DesktopSongMenuFor(
                song = song,
                liked = liked,
                actions = actions,
                onToggleLike = onToggleLike,
                onRevertToOriginal = onRevertToOriginal,
                onUpgradeQuality = onUpgradeQuality,
                onDismiss = { open = false },
            )
        }
    }
}

/** The menu [DesktopSongMenuAnchor] opens, for a caller that has its own button. */
@Composable
internal fun DesktopSongMenuFor(
    song: Song,
    liked: Boolean,
    actions: DesktopSongActions,
    onToggleLike: () -> Unit,
    onRevertToOriginal: (() -> Unit)?,
    onUpgradeQuality: (() -> Unit)?,
    onDismiss: () -> Unit,
    /**
     * Opens the player's own overflow — the volume bar, the lyrics/output/queue
     * row and the lyric-sheet footer, which a desktop player hides behind this
     * menu rather than showing on the sleeve column. Only the player's menu
     * passes it; a song menu raised from a list has no player to overflow into.
     */
    onMore: (() -> Unit)? = null,
    /**
     * Switches the player's content column between the lyric sheet and the queue.
     * One row, labelled with whichever of the two is not showing — see
     * [queueShowing]. Null on a menu raised from a list, which has no player.
     */
    onSwitchLyricsQueue: (() -> Unit)? = null,
    /** Whether the player shows the queue now, so the row offers the lyrics. */
    queueShowing: Boolean = false,
    /**
     * Asks the shared player to switch the lyric sheet between the originals and
     * their translation — the toggle the desktop overflow used to hold, now a row
     * on this menu. Null on a menu raised from a list, which has no player.
     */
    onTranslate: (() -> Unit)? = null,
    /** Whether the sheet shows its translation now, for the row's checkmark. */
    showingTranslation: Boolean = false,
    /** Whether the playing track has lyrics to translate; false greys the row out. */
    translateEnabled: Boolean = true,
    /**
     * The lyrics providers to offer, each with its search state and whether it
     * is the one the sheet shows now. Passing a non-empty list with an
     * [onSelectLyricsProvider] adds a "Lyrics provider" row that opens them —
     * and the manual search box above them — inline. Null on a menu raised from
     * a list, which has no lyrics to switch.
     */
    lyricsProviders: List<DesktopLyricsProviderRow> = emptyList(),
    onSelectLyricsProvider: ((String) -> Unit)? = null,
    /**
     * Runs a manual lyrics lookup for a typed title and artist, across every
     * enabled provider. The submenu stays open through it, so the provider list
     * below the search box updates as the race resolves.
     */
    onSearchLyrics: ((title: String, artist: String) -> Unit)? = null,
    /**
     * The player's current lyrics offset and the means to change it. Passing a
     * setter adds a "Lyrics offset" row that opens a stepper; the offset shifts
     * every synced lyric against the clock and, on desktop, resets to zero for a
     * new track. Null on a menu raised from a list, which has no player to nudge.
     */
    lyricsOffsetMs: Int = 0,
    onSetLyricsOffset: ((Int) -> Unit)? = null,
    onJumpToBestPart: (() -> Unit)? = null,
    bestPartStartMs: Long? = null,
) {
    val close = onDismiss
    DesktopSongMenu(
        song = song,
        signedIn = actions.signedIn,
        likeStatus = when {
            liked -> LikeStatus.LIKE
            actions.disliked -> LikeStatus.DISLIKE
            else -> LikeStatus.INDIFFERENT
        },
        downloaded = actions.downloaded,
        downloadInProgress = actions.downloadInProgress,
        sleepTimerMinutes = actions.sleepTimerMinutes,
        sleepAfterTrack = actions.sleepAfterTrack,
        onRevertToOriginal = onRevertToOriginal?.let { { it(); close() } },
        onUpgradeQuality = onUpgradeQuality?.let { { it(); close() } },
        // Rating stays open: the menu says what the rating now is, and closing it is the
        // one way to not see that it worked.
        onToggleLike = onToggleLike,
        onToggleDislike = { actions.onToggleDislike(song) },
        onAddToPlaylist = { actions.onAddToPlaylist(song); close() },
        onDownload = { actions.onDownload(song); close() },
        onRemoveDownload = { actions.onRemoveDownload(song); close() },
        onStartRadio = { actions.onStartRadio(song); close() },
        onPlayNext = { actions.onPlayNext(song); close() },
        onAddToQueue = { actions.onAddToQueue(song); close() },
        onOpenAlbum = { id -> actions.onOpenAlbum(id); close() },
        onOpenArtist = { id -> actions.onOpenArtist(id); close() },
        onSleepTimer = { actions.onSleepTimer(it); close() },
        onSleepAfterTrack = { actions.onSleepAfterTrack(); close() },
        onShare = { actions.onShare(song); close() },
        onMore = onMore,
        onSwitchLyricsQueue = onSwitchLyricsQueue?.let { { it(); close() } },
        queueShowing = queueShowing,
        onTranslate = onTranslate?.let { { it(); close() } },
        showingTranslation = showingTranslation,
        translateEnabled = translateEnabled,
        // Neither closes the menu: the provider submenu shows the search running
        // and the state landing on each row, which closing would hide.
        lyricsProviders = lyricsProviders,
        onSelectLyricsProvider = onSelectLyricsProvider,
        onSearchLyrics = onSearchLyrics,
        lyricsOffsetMs = lyricsOffsetMs,
        onSetLyricsOffset = onSetLyricsOffset,
        onPreviewBestPart = actions.onPreviewBestPart?.let { cb -> { cb(song); close() } },
        isPreviewingBestPart = actions.previewingVideoId == song.videoId,
        onJumpToBestPart = onJumpToBestPart?.let { { it(); close() } },
        bestPartStartMs = bestPartStartMs,
        onDismiss = close,
    )
}

/** Everything the player can do to the track it is playing, in one menu. */
@Composable
internal fun DesktopSongMenu(
    song: Song,
    signedIn: Boolean,
    likeStatus: LikeStatus,
    downloaded: Boolean,
    downloadInProgress: Boolean,
    onRemoveDownload: () -> Unit,
    sleepTimerMinutes: Int?,
    sleepAfterTrack: Boolean,
    /** Sends the playing track back to YouTube's own upload and keeps it there. */
    onRevertToOriginal: (() -> Unit)?,
    /** The way back from a revert, for a track pinned to YouTube's own upload. */
    onUpgradeQuality: (() -> Unit)?,
    onToggleLike: () -> Unit,
    onToggleDislike: () -> Unit,
    onAddToPlaylist: () -> Unit,
    onDownload: () -> Unit,
    onStartRadio: () -> Unit,
    onPlayNext: () -> Unit,
    onAddToQueue: () -> Unit,
    onOpenAlbum: ((String) -> Unit)?,
    onOpenArtist: ((String) -> Unit)?,
    onSleepTimer: (Int?) -> Unit,
    onSleepAfterTrack: () -> Unit,
    onShare: () -> Unit,
    /** Opens the player's own overflow; null on a menu raised from a list. */
    onMore: (() -> Unit)? = null,
    /** Switch the player between lyrics and queue; null when there is no player. */
    onSwitchLyricsQueue: (() -> Unit)? = null,
    queueShowing: Boolean = false,
    /** Show the translation of the lyric sheet; null when there is no player to switch. */
    onTranslate: (() -> Unit)? = null,
    showingTranslation: Boolean = false,
    translateEnabled: Boolean = true,
    /** Providers to offer with their search state; empty hides the "Lyrics provider" row. */
    lyricsProviders: List<DesktopLyricsProviderRow> = emptyList(),
    onSelectLyricsProvider: ((String) -> Unit)? = null,
    /** Manual title+artist lookup across the enabled providers; null hides the search box. */
    onSearchLyrics: ((title: String, artist: String) -> Unit)? = null,
    /** The player's lyrics offset and its setter; a null setter hides the "Lyrics offset" row. */
    lyricsOffsetMs: Int = 0,
    onSetLyricsOffset: ((Int) -> Unit)? = null,
    onPreviewBestPart: (() -> Unit)? = null,
    isPreviewingBestPart: Boolean = false,
    onJumpToBestPart: (() -> Unit)? = null,
    bestPartStartMs: Long? = null,
    onDismiss: () -> Unit,
) {
    var pickingSleepTimer by remember { mutableStateOf(false) }
    var pickingLyricsProvider by remember { mutableStateOf(false) }
    var pickingLyricsOffset by remember { mutableStateOf(false) }
    val liked = likeStatus == LikeStatus.LIKE
    val disliked = likeStatus == LikeStatus.DISLIKE
    // A local file or a finished download has no YouTube identity behind it to rate, queue into a
    // playlist, fetch again, or share a link for.
    val isOffline = song.localUri != null

    DesktopMenuSurface(onDismiss = onDismiss) {
        // One drawer for both: the manual search box on top, and under it every
        // provider with what its lookup turned up — the lyric sheet's old footer
        // and its provider picker, folded into the song menu.
        if (pickingLyricsProvider) {
            DesktopMenuHeader(DesktopStrings["d_lyrics_provider", "Lyrics provider"]) { pickingLyricsProvider = false }
            DesktopMenuDivider()
            if (onSearchLyrics != null) {
                DesktopLyricsSearchForm(
                    initialTitle = song.title,
                    initialArtist = song.artist,
                    onSearch = { title, artist -> onSearchLyrics(title, artist) },
                )
                DesktopMenuDivider()
            }
            lyricsProviders.forEach { provider ->
                val status = when {
                    provider.current -> DesktopStrings["d_found", "Found"]
                    provider.state == LyricsProviderState.FOUND -> DesktopStrings["d_found", "Found"]
                    provider.state == LyricsProviderState.NOT_FOUND -> DesktopStrings["d_not_found", "Not found"]
                    provider.state == LyricsProviderState.FETCHING -> DesktopStrings["d_searching", "Searching…"]
                    else -> ""
                }
                DesktopMenuRow(
                    icon = ViolenceIcons.MusicNote,
                    label = provider.label,
                    value = status,
                    selected = provider.current,
                    // A provider the search already drew a blank on cannot be
                    // switched to; the current one is what is already showing.
                    enabled = !provider.current && provider.state != LyricsProviderState.NOT_FOUND,
                ) { onSelectLyricsProvider?.invoke(provider.label) }
            }
            return@DesktopMenuSurface
        }
        // The lyric sheet's offset drawer folded into this menu: two steppers and
        // a reset, shifting every synced line against the clock by a tenth of a
        // second at a time.
        if (pickingLyricsOffset && onSetLyricsOffset != null) {
            DesktopMenuHeader(DesktopStrings["d_lyrics_offset", "Lyrics offset"]) { pickingLyricsOffset = false }
            DesktopMenuDivider()
            DesktopLyricsOffsetControl(lyricsOffsetMs) { onSetLyricsOffset(it) }
            return@DesktopMenuSurface
        }
        if (pickingSleepTimer) {
            val fadeToSilence by DesktopSleepTimer.fadeToSilence.collectAsState()
            val finishCurrentTrack by DesktopSleepTimer.finishCurrentTrack.collectAsState()
            DesktopMenuHeader(DesktopStrings["sleep_timer", "Sleep timer"]) { pickingSleepTimer = false }
            DesktopMenuDivider()
            DesktopSleepTimer.presets.forEach { minutes ->
                DesktopMenuRow(
                    icon = Icons.Rounded.Bedtime,
                    label = "$minutes minutes",
                    selected = sleepTimerMinutes == minutes && !sleepAfterTrack,
                ) { onSleepTimer(minutes) }
            }
            DesktopMenuRow(
                icon = Icons.Rounded.Bedtime,
                label = DesktopStrings["d_end_of_this_track", "End of this track"],
                selected = sleepAfterTrack,
                onClick = onSleepAfterTrack,
            )
            DesktopMenuDivider()
            DesktopMenuRow(
                icon = Icons.Rounded.VolumeDown,
                label = DesktopStrings["sleep_timer_fade", "Smooth fade to silence"],
                selected = fadeToSilence,
                onClick = { DesktopSleepTimer.setFadeToSilence(!fadeToSilence) },
            )
            DesktopMenuRow(
                icon = Icons.Rounded.FastForward,
                label = DesktopStrings["sleep_timer_finish_track", "Finish current track"],
                selected = finishCurrentTrack,
                onClick = { DesktopSleepTimer.setFinishCurrentTrack(!finishCurrentTrack) },
            )
            if (sleepTimerMinutes != null || sleepAfterTrack) {
                DesktopMenuDivider()
                DesktopMenuRow(Icons.Rounded.Bedtime, DesktopStrings["d_turn_off", "Turn off"]) { onSleepTimer(null) }
            }
            return@DesktopMenuSurface
        }

        // The two are never both offered.
        (onRevertToOriginal ?: onUpgradeQuality)?.let { action ->
            DesktopMenuRow(
                icon = if (onRevertToOriginal != null) Icons.AutoMirrored.Rounded.Undo else Icons.Rounded.HighQuality,
                label = if (onRevertToOriginal != null) "Revert to original" else "Upgrade quality",
                onClick = action,
            )
            DesktopMenuDivider()
        }

        if (signedIn && !isOffline) {
            DesktopMenuRow(
                icon = if (liked) ViolenceIcons.HeartFilled else ViolenceIcons.Heart,
                label = if (liked) "Remove from liked" else "Like",
                tint = if (liked) DesktopAccent else null,
                onClick = onToggleLike,
            )
            DesktopMenuRow(
                icon = if (disliked) Icons.Rounded.ThumbDown else Icons.Rounded.ThumbDownOffAlt,
                label = if (disliked) "Undo dislike" else "Dislike",
                tint = if (disliked) DesktopAccent else null,
                onClick = onToggleDislike,
            )
        }
        if (!isOffline) {
            DesktopMenuRow(Icons.AutoMirrored.Rounded.PlaylistAdd, DesktopStrings["add_to_playlist", "Add to playlist"], onClick = onAddToPlaylist)
        }
        if (signedIn || !isOffline) DesktopMenuDivider()

        // A saved copy is offered its own way out whatever the track is playing from — a download
        // being played *is* a local file, and hiding the row there left no way to remove it.
        // Only starting a new download needs a YouTube identity behind it.
        when {
            downloadInProgress -> DesktopMenuRow(
                icon = ViolenceIcons.Download,
                label = DesktopStrings["cancel_download", "Cancel download"],
                busy = true,
                onClick = onDownload,
            )
            downloaded -> DesktopMenuRow(
                icon = Icons.Rounded.DownloadDone,
                label = DesktopStrings["saved_to_downloads", "Saved to Downloads"],
                tint = DesktopAccent,
                value = DesktopStrings["delete", "Delete"],
                onClick = onRemoveDownload,
            )
            !isOffline -> DesktopMenuRow(
                icon = ViolenceIcons.Download,
                label = DesktopStrings["download", "Download"],
                onClick = onDownload,
            )
        }
        DesktopMenuRow(Icons.Rounded.Radio, DesktopStrings["start_radio", "Start radio"], onClick = onStartRadio)
        DesktopMenuRow(Icons.AutoMirrored.Rounded.PlaylistPlay, DesktopStrings["play_next", "Play next"], onClick = onPlayNext)
        DesktopMenuRow(Icons.AutoMirrored.Rounded.QueueMusic, DesktopStrings["add_to_queue", "Add to queue"], onClick = onAddToQueue)
        if (onJumpToBestPart != null || onPreviewBestPart != null) {
            DesktopMenuDivider()
            onJumpToBestPart?.let { jump ->
                val startLabel = bestPartStartMs?.let { ms ->
                    val secs = (ms / 1_000L).coerceAtLeast(0L)
                    "${secs / 60}:${(secs % 60).toString().padStart(2, '0')}"
                }.orEmpty()
                DesktopMenuRow(
                    icon = Icons.Rounded.AutoAwesome,
                    label = DesktopStrings["best_part_jump", "Jump to Best Part"],
                    value = startLabel,
                    onClick = jump,
                )
            }
            onPreviewBestPart?.let { preview ->
                DesktopMenuRow(
                    icon = Icons.Rounded.AutoAwesome,
                    label = if (isPreviewingBestPart) {
                        DesktopStrings["stop_best_part_preview", "Stop Best Part preview"]
                    } else {
                        DesktopStrings["preview_best_part", "Preview Best Part"]
                    },
                    tint = if (isPreviewingBestPart) DesktopAccent else null,
                    onClick = preview,
                )
            }
        }
        // What the player's content column shows, and the ways of reading the
        // lyrics: one row switches the column between the sheet and the queue,
        // named for whichever is not on screen; the translation the overflow used
        // to hold lives here, and "Lyrics provider" opens the search box and the
        // providers with what each turned up. Only the player's menu passes them.
        if (onSwitchLyricsQueue != null || onTranslate != null || onSelectLyricsProvider != null || onSetLyricsOffset != null) {
            DesktopMenuDivider()
            onSwitchLyricsQueue?.let {
                if (queueShowing) {
                    DesktopMenuRow(ViolenceIcons.LyricsQuote, DesktopStrings["d_view_lyrics", "View lyrics"], onClick = it)
                } else {
                    DesktopMenuRow(ViolenceIcons.Queue, DesktopStrings["d_view_queue", "View queue"], onClick = it)
                }
            }
            onTranslate?.let {
                DesktopMenuRow(
                    icon = Icons.Rounded.Translate,
                    label = DesktopStrings["d_translate", "Translate"],
                    enabled = translateEnabled,
                    selected = showingTranslation,
                    onClick = it,
                )
            }
            if (onSelectLyricsProvider != null && lyricsProviders.isNotEmpty()) {
                DesktopMenuRow(
                    icon = ViolenceIcons.MusicNote,
                    label = DesktopStrings["d_lyrics_provider", "Lyrics provider"],
                    value = lyricsProviders.firstOrNull { it.current }?.label.orEmpty(),
                ) { pickingLyricsProvider = true }
            }
            if (onSetLyricsOffset != null) {
                DesktopMenuRow(
                    icon = Icons.Rounded.Tune,
                    label = DesktopStrings["d_lyrics_offset", "Lyrics offset"],
                    value = if (lyricsOffsetMs != 0) formatLyricsOffset(lyricsOffsetMs) else "",
                ) { pickingLyricsOffset = true }
            }
        }

        val albumId = song.albumId
        val artistId = song.artistId
        if ((albumId != null && onOpenAlbum != null) || (artistId != null && onOpenArtist != null)) {
            DesktopMenuDivider()
            if (albumId != null && onOpenAlbum != null) {
                DesktopMenuRow(Icons.Rounded.Album, DesktopStrings["open_album", "Open album"]) { onOpenAlbum(albumId) }
            }
            if (artistId != null && onOpenArtist != null) {
                DesktopMenuRow(Icons.Rounded.Person, DesktopStrings["open_artist", "Open artist"]) { onOpenArtist(artistId) }
            }
        }

        DesktopMenuDivider()
        DesktopMenuRow(
            icon = Icons.Rounded.Bedtime,
            label = DesktopStrings["sleep_timer", "Sleep timer"],
            value = sleepTimerLabel(sleepTimerMinutes, sleepAfterTrack),
        ) { pickingSleepTimer = true }
        if (!isOffline) {
            DesktopMenuRow(Icons.Rounded.Share, DesktopStrings["share", "Share"], onClick = onShare)
        }
        onMore?.let {
            DesktopMenuDivider()
            DesktopMenuRow(Icons.Rounded.Tune, DesktopStrings["d_more", "More…"], onClick = it)
        }
    }
}

private fun sleepTimerLabel(minutes: Int?, afterTrack: Boolean): String = when {
    afterTrack -> "End of track"
    minutes != null -> "$minutes min"
    else -> ""
}

/**
 * The "Search lyrics" submenu's body: a title and an artist field, prefilled
 * with the track's own credits, and the two ways out. A manual ask for when the
 * automatic lookup found nothing and the listener knows better than the tag —
 * a cover, a mislabelled upload, a feature the credits left off.
 */
@Composable
private fun DesktopLyricsSearchForm(
    initialTitle: String,
    initialArtist: String,
    onSearch: (title: String, artist: String) -> Unit,
) {
    var title by remember { mutableStateOf(initialTitle) }
    var artist by remember { mutableStateOf(initialArtist) }
    Column(
        Modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp, vertical = 6.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        OutlinedTextField(
            value = title,
            onValueChange = { title = it },
            label = { Text(DesktopStrings["d_song_title", "Song title"]) },
            singleLine = true,
            modifier = Modifier.fillMaxWidth(),
        )
        OutlinedTextField(
            value = artist,
            onValueChange = { artist = it },
            label = { Text(DesktopStrings["d_song_artists", "Song artists"]) },
            singleLine = true,
            modifier = Modifier.fillMaxWidth(),
        )
        Row(
            Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.End,
        ) {
            TextButton(onClick = { onSearch(title.trim(), artist.trim()) }, enabled = title.isNotBlank()) {
                Text(DesktopStrings["d_search", "Search"])
            }
        }
    }
}

/**
 * The "Lyrics offset" submenu's body: two steppers either side of the current shift and, once it
 * is off zero, a reset. A tenth of a second at a time, within the same five-second range the
 * lyric sheet's own drawer uses, so a line landing a beat early or late can be nudged into place.
 */
@Composable
private fun DesktopLyricsOffsetControl(currentMs: Int, onChange: (Int) -> Unit) {
    Column(
        Modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp, vertical = 6.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Row(
            Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            DesktopOffsetStepper("−", enabled = currentMs > MIN_LYRICS_OFFSET_MS) {
                onChange(currentMs - LYRICS_OFFSET_STEP_MS)
            }
            Text(
                text = formatLyricsOffset(currentMs),
                modifier = Modifier.weight(1f),
                textAlign = TextAlign.Center,
                style = MaterialTheme.typography.titleMedium,
                color = Color.White,
            )
            DesktopOffsetStepper("+", enabled = currentMs < MAX_LYRICS_OFFSET_MS) {
                onChange(currentMs + LYRICS_OFFSET_STEP_MS)
            }
        }
        if (currentMs != 0) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.Center) {
                TextButton(onClick = { onChange(0) }) {
                    Text(DesktopStrings["d_reset", "Reset"])
                }
            }
        }
    }
}

/** One round −/+ button of the offset control, dimmed once the range is reached. */
@Composable
private fun DesktopOffsetStepper(label: String, enabled: Boolean, onClick: () -> Unit) {
    Box(
        Modifier
            .size(38.dp)
            .clip(CircleShape)
            .background(Color.White.copy(alpha = if (enabled) 0.08f else 0.03f))
            .clickable(enabled = enabled, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.titleLarge,
            color = if (enabled) Color.White else DesktopSecondary,
        )
    }
}

private fun formatLyricsOffset(offsetMs: Int): String =
    String.format(Locale.getDefault(), "%+.1f s", offsetMs / 1_000f)

/** The offset's step and its five-second range either way, matching the lyric sheet's drawer. */
private const val LYRICS_OFFSET_STEP_MS = 100
private const val MIN_LYRICS_OFFSET_MS = -5_000
private const val MAX_LYRICS_OFFSET_MS = 5_000

/** Liquid-glass dropdown menu matching [DesktopSongMenu]'s surface optics. */
@Composable
internal fun DesktopGlassDropdownMenu(
    expanded: Boolean,
    onDismissRequest: () -> Unit,
    content: @Composable androidx.compose.foundation.layout.ColumnScope.() -> Unit,
) {
    if (expanded) {
        DesktopMenuSurface(onDismiss = onDismissRequest, content = content)
    }
}

/** The panel a menu is drawn in: a floating card in the app's own crystal-clear Liquid Glass. */
@Composable
internal fun DesktopMenuSurface(
    onDismiss: () -> Unit,
    content: @Composable androidx.compose.foundation.layout.ColumnScope.() -> Unit,
) {
    val still = LocalDesktopAppStill.current
    val liveBg = LocalDesktopBackgroundBackdrop.current
    DisposableEffect(still) {
        still?.acquire()
        onDispose { still?.release() }
    }
    Popup(
        popupPositionProvider = remember { DesktopMenuPosition() },
        onDismissRequest = onDismiss,
        properties = PopupProperties(focusable = true),
    ) {
        val shape = RoundedCornerShape(18.dp)
        val style = LocalViolenceStyle.current
        val tokens = LocalViolenceAccent.current
        // Use the captured window still once ready, falling back to live Pixelfall backdrop on frame 0
        // so the menu never flashes solid black while the async snapshot completes.
        val menuBackdrop = when {
            still != null && still.backdrop.hasStill -> still.backdrop
            liveBg != null -> liveBg
            else -> still?.backdrop
        }
        val glassTint = if ((style.enabled || style.pixelfall) && !tokens.neutral) {
            Color(tokens.accentSoft).copy(alpha = 0.26f)
        } else {
            Color(0x3812131B)
        }
        val cardModifier = if (menuBackdrop != null && isDesktopLiquidGlassActive()) {
            Modifier.desktopLiquidPill(
                shape = shape,
                backdrop = menuBackdrop,
                surfaceTint = glassTint,
                blurRadius = 10.dp,
                refractionHeight = 14.dp,
                refractionAmount = 22.dp,
                chromaticAberration = LocalDesktopChromaticAberration.current,
                interactive = false,
                withShadow = true,
            )
        } else {
            Modifier.desktopCard(shape, withShadow = true)
        }
        Column(
            Modifier
                .widthIn(min = 216.dp, max = 300.dp)
                .then(cardModifier)
                .padding(vertical = 6.dp)
                // A menu with every optional row on it is taller than a small window; capped and
                // scrolled rather than run off the screen.
                .heightIn(max = 460.dp)
                .verticalScroll(rememberScrollState()),
        ) {
            content()
        }
    }
}

/** Where a menu hangs relative to the button that opened it. */
private class DesktopMenuPosition : PopupPositionProvider {

    private var above: Boolean? = null

    override fun calculatePosition(
        anchorBounds: IntRect,
        windowSize: IntSize,
        layoutDirection: LayoutDirection,
        popupContentSize: IntSize,
    ): IntOffset {
        val margin = MENU_MARGIN
        val below = anchorBounds.bottom + margin
        val above = anchorBounds.top - popupContentSize.height - margin
        val fitsBelow = below + popupContentSize.height + margin <= windowSize.height
        val fitsAbove = above >= margin
        val placeAbove = this.above ?: (!fitsBelow && fitsAbove)
        if (this.above == null) this.above = placeAbove
        val y = when {
            placeAbove && fitsAbove -> above
            fitsBelow -> below
            // Neither side has room, so it is as tall as the window allows and sits between the
            // margins.
            else -> margin
        }
        val x = anchorBounds.left.coerceIn(
            margin,
            (windowSize.width - popupContentSize.width - margin).coerceAtLeast(margin),
        )
        return IntOffset(x, y.coerceAtMost((windowSize.height - popupContentSize.height - margin).coerceAtLeast(margin)))
    }
}

/** Air kept between a menu and the window's edges. */
private const val MENU_MARGIN = 12

/** A submenu's title, and the way back out of it. */
@Composable
private fun DesktopMenuHeader(title: String, onBack: () -> Unit) {
    Row(
        Modifier
            .fillMaxWidth()
            .heightIn(min = 32.dp)
            .clickable(onClick = onBack)
            .padding(horizontal = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(Icons.Rounded.ArrowBack, DesktopStrings["back", "Back"], tint = DesktopSecondary, modifier = Modifier.size(15.dp))
        Spacer(Modifier.width(10.dp))
        Text(
            title,
            style = MaterialTheme.typography.bodyMedium,
            fontWeight = FontWeight.SemiBold,
            color = Color.White,
        )
    }
}

@Composable
internal fun DesktopMenuDivider() {
    HorizontalDivider(
        Modifier.padding(vertical = 5.dp),
        thickness = 0.5.dp,
        color = DesktopCardEdge,
    )
}

/** One menu row. */
@Composable
internal fun DesktopMenuRow(
    icon: ImageVector?,
    label: String,
    tint: Color? = null,
    value: String = "",
    selected: Boolean = false,
    enabled: Boolean = true,
    busy: Boolean = false,
    onClick: () -> Unit,
) {
    val interaction = remember { MutableInteractionSource() }
    val hovered by interaction.collectIsHoveredAsState()
    Row(
        Modifier
            .fillMaxWidth()
            .padding(horizontal = 5.dp)
            .clip(RoundedCornerShape(7.dp))
            .background(if (hovered && enabled) DesktopRowHover else Color.Transparent)
            .hoverable(interaction, enabled = enabled)
            .clickable(enabled = enabled, onClick = onClick)
            .heightIn(min = 32.dp)
            .padding(horizontal = 9.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (busy) {
            CircularProgressIndicator(Modifier.size(15.dp), color = DesktopAccent, strokeWidth = 2.dp)
            Spacer(Modifier.width(11.dp))
        } else if (icon != null) {
            Icon(
                icon,
                null,
                tint = tint ?: if (enabled) Color.White.copy(alpha = 0.82f) else DesktopSecondary,
                modifier = Modifier.size(16.dp),
            )
            Spacer(Modifier.width(11.dp))
        }
        Text(
            label,
            Modifier.weight(1f),
            style = MaterialTheme.typography.bodyMedium,
            color = tint ?: if (enabled) Color.White else DesktopSecondary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        if (value.isNotBlank()) {
            Text(value, style = MaterialTheme.typography.bodySmall, color = DesktopSecondary)
        }
        if (selected) {
            Spacer(Modifier.width(8.dp))
            Icon(ViolenceIcons.Check, null, tint = DesktopAccent, modifier = Modifier.size(15.dp))
        }
    }
}

/** The "…" the menu hangs off, sized and tinted to sit beside the player's heart. */
@Composable
internal fun DesktopMoreButton(onClick: () -> Unit, modifier: Modifier = Modifier) {
    val interaction = remember { MutableInteractionSource() }
    val hovered by interaction.collectIsHoveredAsState()
    Box(
        modifier
            .size(34.dp)
            .clip(RoundedCornerShape(17.dp))
            .background(if (hovered) Color.White.copy(alpha = 0.12f) else Color.Transparent)
            .hoverable(interaction)
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        // Three dots drawn rather than taken from the icon set.
        Row(horizontalArrangement = Arrangement.spacedBy(3.dp)) {
            repeat(3) {
                Box(
                    Modifier
                        .size(3.5.dp)
                        .clip(RoundedCornerShape(2.dp))
                        .background(Color.White.copy(alpha = 0.75f)),
                )
            }
        }
    }
}

/**
 * Floating glass card shown while [DesktopBestPartPreviewer] auditions a track's Best Part.
 */
@Composable
internal fun DesktopBestPartPreviewPopup(
    state: DesktopBestPartPreviewState?,
    onPlayFull: (Song) -> Unit,
    onDismiss: () -> Unit,
) {
    val active = state ?: return
    val shape = RoundedCornerShape(22.dp)
    val still = LocalDesktopAppStill.current
    val liveBg = LocalDesktopBackgroundBackdrop.current
    val backdrop = when {
        still != null && still.backdrop.hasStill -> still.backdrop
        liveBg != null -> liveBg
        else -> still?.backdrop
    }
    val cardModifier = if (backdrop != null && isDesktopLiquidGlassActive()) {
        Modifier.desktopLiquidPill(
            shape = shape,
            backdrop = backdrop,
            surfaceTint = Color(0x5212131B),
            blurRadius = 12.dp,
            refractionHeight = 14.dp,
            refractionAmount = 22.dp,
            chromaticAberration = LocalDesktopChromaticAberration.current,
            interactive = false,
            withShadow = true,
        )
    } else {
        Modifier.desktopCard(shape, withShadow = true)
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black.copy(alpha = 0.42f))
            .clickable(
                indication = null,
                interactionSource = remember { MutableInteractionSource() },
                onClick = onDismiss,
            ),
        contentAlignment = Alignment.Center,
    ) {
        Column(
            modifier = Modifier
                .width(320.dp)
                .then(cardModifier)
                .clickable(
                    indication = null,
                    interactionSource = remember { MutableInteractionSource() },
                    onClick = {},
                )
                .padding(18.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.AutoAwesome,
                        contentDescription = null,
                        tint = Color.White.copy(alpha = 0.9f),
                        modifier = Modifier.size(14.dp),
                    )
                    val secs = (active.startMs / 1000L).coerceAtLeast(0L)
                    val startLabel = "${secs / 60}:${(secs % 60).toString().padStart(2, '0')}"
                    Text(
                        text = "${DesktopStrings["best_part", "Best Part"]} · $startLabel",
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.Bold,
                        color = Color.White.copy(alpha = 0.92f),
                    )
                }
                Box(
                    modifier = Modifier
                        .size(28.dp)
                        .clip(CircleShape)
                        .background(Color.White.copy(alpha = 0.12f))
                        .clickable(onClick = onDismiss),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Close,
                        contentDescription = DesktopStrings["close", "Close"],
                        tint = Color.White.copy(alpha = 0.85f),
                        modifier = Modifier.size(16.dp),
                    )
                }
            }

            Spacer(Modifier.height(14.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(
                    modifier = Modifier
                        .size(56.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .background(Color.White.copy(alpha = 0.10f)),
                    contentAlignment = Alignment.Center,
                ) {
                    DesktopArtwork(
                        url = active.song.thumbnailUrl,
                        modifier = Modifier.fillMaxSize(),
                        px = 128,
                    )
                    if (active.loading) {
                        Box(
                            Modifier
                                .fillMaxSize()
                                .background(Color.Black.copy(alpha = 0.45f)),
                            contentAlignment = Alignment.Center,
                        ) {
                            CircularProgressIndicator(
                                color = Color.White,
                                strokeWidth = 2.dp,
                                modifier = Modifier.size(20.dp),
                            )
                        }
                    }
                }
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    Text(
                        text = active.song.title,
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        color = Color.White,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        text = active.song.artist,
                        style = MaterialTheme.typography.bodySmall,
                        color = Color.White.copy(alpha = 0.68f),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }

            Spacer(Modifier.height(14.dp))

            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(5.dp)
                    .clip(CircleShape)
                    .background(Color.White.copy(alpha = 0.18f)),
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth(active.progress.coerceIn(0f, 1f))
                        .height(5.dp)
                        .clip(CircleShape)
                        .background(Color.White.copy(alpha = 0.92f)),
                )
            }

            Spacer(Modifier.height(16.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Row(
                    modifier = Modifier
                        .weight(1f)
                        .height(40.dp)
                        .clip(CircleShape)
                        .background(Color.White)
                        .clickable { onPlayFull(active.song) },
                    horizontalArrangement = Arrangement.Center,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(
                        imageVector = Icons.Rounded.PlayArrow,
                        contentDescription = null,
                        tint = Color.Black,
                        modifier = Modifier.size(18.dp),
                    )
                    Spacer(Modifier.width(4.dp))
                    Text(
                        text = DesktopStrings["best_part_play_full", "Play Full"],
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.Bold,
                        color = Color.Black,
                    )
                }
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .height(40.dp)
                        .clip(CircleShape)
                        .background(Color.White.copy(alpha = 0.14f))
                        .clickable(onClick = onDismiss),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = DesktopStrings["stop", "Stop"],
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.SemiBold,
                        color = Color.White,
                    )
                }
            }
        }
    }
}
