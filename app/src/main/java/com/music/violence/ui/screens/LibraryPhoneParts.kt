package com.music.violence.ui.screens

import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Cloud
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.Lan
import androidx.compose.material.icons.rounded.Repeat
import androidx.compose.material.icons.rounded.Storage
import com.music.violence.data.stats.SmartPlaylists
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.music.violence.R
import com.music.violence.sharedui.resources.Res
import com.music.violence.sharedui.resources.spotify_logo
import com.music.violence.data.model.ShelfItem
import com.music.violence.data.settings.AppSettings
import com.music.violence.download.Downloads
import com.music.violence.download.SavedCollection
import com.music.violence.ui.components.PAGE_GUTTER
import com.music.violence.ui.components.ReplayCardRowSkeleton
import com.music.violence.ui.performance.BackgroundVisualsController
import com.music.violence.ui.player.rememberArtworkColors
import com.music.violence.ui.rememberIsForeground
import com.music.violence.ui.replay.ReplayCardRow
import com.music.violence.ui.replay.ReplayHeroCard
import com.music.violence.ui.replay.ReplayPanel
import com.music.violence.ui.replay.ReplayPanelLead
import com.music.violence.ui.replay.ReplayPanelSkeleton
import com.music.violence.ui.replay.ReplayStoryPage
import com.music.violence.ui.violencestyle.LocalViolenceBackground
import com.music.violence.ui.violencestyle.LocalViolencePixelfall
import com.music.violence.ui.violencestyle.PixelfallPalettes
import com.music.violence.ui.violencestyle.StyleCapabilityRules
import com.music.violence.ui.violencestyle.StyleMotion
import com.music.violence.ui.violencestyle.StyleSignals
import com.music.violence.ui.violencestyle.ViolencePixelfall
import com.music.violence.ui.violencestyle.ViolenceStyleSettings
import com.music.violence.ui.violencestyle.ViolenceStyleSong

// The phone's halves of the shared Library page: its list of folders, what
// sits on its "On device" shelf, and the way in to Replay at its head.

/**
 * The phone's folders, drawn as a list under the Replay cards: Downloads and
 * Local Music, the song cache when Settings has it shown, and the two remote
 * libraries it can reach. The redesign leads with the cache and Local Music side
 * by side and makes Downloads the big button under them.
 */
@Composable
fun libraryLinks(): List<LibraryLink> {
    val webdavConfigured by AppSettings.webdavUrl.collectAsStateWithLifecycle()
    val smbHost by AppSettings.smbHost.collectAsStateWithLifecycle()
    val smbShare by AppSettings.smbShare.collectAsStateWithLifecycle()
    val showCacheFolder by AppSettings.showCacheFolder.collectAsStateWithLifecycle()
    val spotifyConnected by AppSettings.spotifySpdcToken.collectAsStateWithLifecycle()
    val redesigned by AppSettings.newLibrary.collectAsStateWithLifecycle()
    val showSmartPlaylists by AppSettings.showSmartPlaylists.collectAsStateWithLifecycle()
    fun link(title: String, subtitle: String, browseId: String, icon: ImageVector = deviceFolderIcon(browseId) ?: Icons.Rounded.Cloud) = LibraryLink(
        item = ShelfItem(
            title = title,
            subtitle = subtitle,
            thumbnailUrl = null,
            videoId = null,
            browseId = browseId,
        ),
        icon = icon,
    )
    val downloads = link(
        stringResource(R.string.downloads),
        stringResource(R.string.downloaded_songs),
        "local:downloads",
    )
    val local = link(
        stringResource(R.string.local_music),
        stringResource(R.string.audio_files_on_device),
        "local:all",
    )
    // Opt-in from Settings → Storage: what the song cache is holding from
    // YouTube and JioSaavn. See [com.music.violence.playback.AudioCache.cachedSongs].
    val cache = link(
        stringResource(R.string.cached_songs),
        stringResource(R.string.cached_songs_subtitle),
        CACHE_FOLDER_BROWSE_ID,
    ).takeIf { showCacheFolder }
    val device = if (redesigned) {
        listOfNotNull(cache, local, downloads.copy(featured = true))
    } else {
        listOfNotNull(downloads, local, cache)
    }
    val smartPlaylists = if (showSmartPlaylists) {
        listOf(
            SmartPlaylists.BROWSE_ON_REPEAT,
            SmartPlaylists.BROWSE_FORGOTTEN,
            SmartPlaylists.BROWSE_DEEP_CUTS,
        ).map { id ->
            link(
                SmartPlaylists.titleFor(id),
                SmartPlaylists.subtitleFor(id),
                id,
            )
        }
    } else {
        emptyList()
    }
    return device + smartPlaylists + listOfNotNull(
        // Only once set up in Sources; unconfigured, they'd just be dead ends.
        link(
            stringResource(R.string.webdav),
            stringResource(R.string.webdav_subtitle),
            com.music.violence.data.webdav.WebDavConfig.BROWSE_ID,
        ).takeIf { webdavConfigured.isNotBlank() },
        link(
            stringResource(R.string.smb),
            stringResource(R.string.smb_subtitle),
            com.music.violence.data.smb.SmbConfig.BROWSE_ID,
        ).takeIf { smbHost.isNotBlank() && smbShare.isNotBlank() },
        // Only while signed in to Spotify in Settings → Accounts; it opens that
        // account's playlists rather than a browse page.
        link(
            stringResource(R.string.spotify),
            stringResource(R.string.spotify_library_subtitle),
            SPOTIFY_BROWSE_ID,
        ).takeIf { spotifyConnected.isNotBlank() }?.copy(logo = Res.drawable.spotify_logo),
    )
}

/**
 * The phone's "On device" shelf: the playlists and albums downloaded whole —
 * the same promise the folders above it make, here, now, without a network.
 * Nothing is truncated: the shelf is a row that scrolls, so "all of them"
 * costs nothing.
 */
@Composable
fun libraryDeviceItems(downloadedReleases: List<SavedCollection>): List<ShelfItem> {
    val downloadedPlaylist = stringResource(R.string.downloaded_playlist)
    return downloadedReleases.map { release ->
        ShelfItem(
            title = release.title,
            // The credit the release was downloaded with, because this is also
            // what the page it opens bills itself by — see `headerLines`, which
            // reads the kind and the owner back out of it. Saying "Downloaded
            // playlist" here instead would make that header read "Downloaded
            // playlist" over "PLAYLIST • 12 SONGS", and the shelf this card is on
            // already says where it lives.
            subtitle = release.subtitle.ifBlank { if (release.playlist) downloadedPlaylist else "" },
            thumbnailUrl = release.thumbnailUrl,
            videoId = null,
            browseId = Downloads.pageIdFor(release.id),
        )
    }
}

/**
 * The glyph a device folder is drawn with — its row on the Library page, and
 * the placeholder cover its own page opens on. Null for anything that isn't
 * one of the folders.
 */
fun deviceFolderIcon(browseId: String): ImageVector? = when (browseId) {
    "local:downloads" -> Icons.Rounded.Download
    "local:all" -> Icons.Rounded.Folder
    CACHE_FOLDER_BROWSE_ID -> Icons.Rounded.Storage
    SmartPlaylists.BROWSE_ON_REPEAT -> Icons.Rounded.Repeat
    SmartPlaylists.BROWSE_FORGOTTEN -> Icons.Rounded.History
    SmartPlaylists.BROWSE_DEEP_CUTS -> Icons.Rounded.AutoAwesome
    com.music.violence.data.webdav.WebDavConfig.BROWSE_ID -> Icons.Rounded.Cloud
    com.music.violence.data.smb.SmbConfig.BROWSE_ID -> Icons.Rounded.Lan
    else -> null
}

/** The Library row that opens the connected Spotify account; handled by the app, not a browse page. */
const val SPOTIFY_BROWSE_ID = "app:spotify"

/** The Cached songs folder's page id — one of the `local:` device folders. */
const val CACHE_FOLDER_BROWSE_ID = "local:cache"

/**
 * The phone's way in to Replay: its row of headline cards, placeholders for
 * them while the history is read, and nothing at all while there is not yet
 * enough listening to deal them — Settings still opens Replay either way.
 *
 * The redesigned Library draws one panel instead — see [LibraryReplayPanel].
 */
@Composable
fun LibraryReplayEntry(
    cards: List<ReplayHeroCard>,
    loading: Boolean,
    holder: String,
    memberSince: String?,
    onOpenReplay: (ReplayStoryPage) -> Unit,
    redesigned: Boolean = false,
) {
    if (redesigned) {
        val minutes = cards.firstOrNull { it.page == ReplayStoryPage.MINUTES }
        if (loading) {
            ReplayPanelSkeleton(Modifier.padding(horizontal = PAGE_GUTTER, vertical = 6.dp))
        } else if (minutes != null) {
            LibraryReplayPanel(minutes, cards, onOpenReplay)
        }
        return
    }
    if (loading) {
        ReplayCardRowSkeleton()
    } else if (cards.isNotEmpty()) {
        ReplayCardRow(
            cards = cards,
            holder = holder,
            memberSince = memberSince,
            onCardClick = onOpenReplay,
            modifier = Modifier.padding(vertical = 6.dp),
            contentPadding = PaddingValues(horizontal = PAGE_GUTTER),
        )
    }
}

/**
 * The redesigned Library's Replay: the [cards]' headline figure and who led it, each opening Replay
 * at its own page. The album and the listening persona are left for Replay itself to say.
 */
@Composable
private fun LibraryReplayPanel(
    minutes: ReplayHeroCard,
    cards: List<ReplayHeroCard>,
    onOpenReplay: (ReplayStoryPage) -> Unit,
) {
    val artist = cards.firstOrNull { it.page == ReplayStoryPage.ARTISTS }
    val song = cards.firstOrNull { it.page == ReplayStoryPage.SONGS }
    val album = cards.firstOrNull { it.page == ReplayStoryPage.ALBUMS }
    val lead = (artist ?: song)?.let { head ->
        ReplayPanelLead(
            title = head.value,
            subtitle = if (artist != null && song != null) {
                stringResource(R.string.replay_on_repeat, song.value)
            } else {
                head.label
            },
            covers = listOfNotNull(artist, song, album).map { it.artworkUrl },
            onClick = { onOpenReplay(head.page) },
        )
    }
    ReplayPanel(
        title = listOfNotNull(stringResource(R.string.replay), minutes.period).joinToString(" · "),
        figure = minutes.value,
        caption = listOfNotNull(minutes.label, minutes.plays).joinToString(" · "),
        lead = lead,
        pixelfall = rememberPanelPixelfall(minutes.artworkUrl),
        onClick = { onOpenReplay(ReplayStoryPage.INTRO) },
        onFigureClick = { onOpenReplay(ReplayStoryPage.MINUTES) },
        modifier = Modifier.padding(horizontal = PAGE_GUTTER, vertical = 6.dp),
        pageFall = rememberPageFall(),
    )
}

/**
 * The Pixelfall behind the page, for the Replay panel's number to be a clearing onto, or null where
 * the page has none to show: with Pixelfall off, or before its first picture.
 */
@Composable
private fun rememberPageFall(): (DrawScope.() -> Unit)? {
    val background = LocalViolenceBackground.current
    val falling = LocalViolencePixelfall.current != null && background?.ready == true
    return remember(background, falling) {
        if (background == null || !falling) return@remember null
        val draw: DrawScope.() -> Unit = { background.drawWhereItLies(this) }
        draw
    }
}

/**
 * What a fall of the Replay panel's own is made from, for when there is none behind the page to show
 * (see [rememberPageFall]): the page's colours if Pixelfall is on, else those of [artworkUrl], the
 * cover of the song played most. Either way its clock stops where the page background's would.
 */
@Composable
private fun rememberPanelPixelfall(artworkUrl: String?): ViolencePixelfall {
    val foreground = rememberIsForeground()
    val suspended by BackgroundVisualsController.isSuspended.collectAsStateWithLifecycle()
    val playerOpen by ViolenceStyleSong.playerOpen.collectAsStateWithLifecycle()
    val running = foreground && !suspended && !playerOpen
    val page = LocalViolencePixelfall.current
    if (page != null) return page.copy(running = running && page.running)

    val context = LocalContext.current
    val motion by ViolenceStyleSettings.motion.collectAsStateWithLifecycle()
    val intensity by ViolenceStyleSettings.intensity.collectAsStateWithLifecycle()
    val reduceAnimation by AppSettings.reduceAnimation.collectAsStateWithLifecycle()
    val playing by ViolenceStyleSong.isPlaying.collectAsStateWithLifecycle()
    val still = remember(context, reduceAnimation) {
        reduceAnimation || StyleCapabilityRules.systemReducesMotion(StyleSignals.animatorScale(context))
    }
    val colors = rememberArtworkColors(artworkUrl).colors
    val palette = remember(colors) {
        PixelfallPalettes.fromTrueArtwork(colors.first().toArgb(), colors.drop(1).map { it.toArgb() })
    }
    return ViolencePixelfall(
        palette = palette,
        motion = if (still) StyleMotion.OFF else motion,
        intensity = intensity,
        running = running,
        playing = playing,
    )
}
