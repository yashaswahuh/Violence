package com.music.violence.desktop

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.hoverable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Album
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Repeat
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.music.violence.data.model.CARD_ART_PX
import com.music.violence.data.model.LibraryPage
import com.music.violence.data.model.ShelfItem
import com.music.violence.data.model.Song
import com.music.violence.data.model.UiState
import com.music.violence.data.model.artworkAt
import com.music.violence.data.settings.LibrarySort
import com.music.violence.ui.components.CardHoverOverlay
import com.music.violence.ui.components.DesktopPageHeader
import com.music.violence.ui.components.LIBRARY_GRID_SPACING
import com.music.violence.ui.components.PAGE_GUTTER
import com.music.violence.ui.components.contextClick
import com.music.violence.ui.components.libraryGrid
import com.music.violence.ui.components.longPressMenuClickable
import com.music.violence.ui.icons.ViolenceIcons
import com.music.violence.ui.violencestyle.pageGlass

private fun List<ShelfItem>.sortedByLibrarySort(sort: LibrarySort): List<ShelfItem> = when (sort) {
    LibrarySort.DEFAULT -> this
    LibrarySort.DEFAULT_REVERSED -> asReversed()
    LibrarySort.TITLE_ASC -> sortedWith(compareBy(String.CASE_INSENSITIVE_ORDER) { it.title })
    LibrarySort.TITLE_DESC -> sortedWith(compareByDescending(String.CASE_INSENSITIVE_ORDER) { it.title })
}

/**
 * On-device Smart Playlists generated from [DesktopListeningStats] history without network calls.
 */
internal object DesktopSmartPlaylists {
    const val BROWSE_ON_REPEAT = "smart:on_repeat"
    const val BROWSE_FORGOTTEN = "smart:forgotten"
    const val BROWSE_DEEP_CUTS = "smart:deep_cuts"

    val ALL_IDS = listOf(BROWSE_ON_REPEAT, BROWSE_FORGOTTEN, BROWSE_DEEP_CUTS)

    fun isSmartPlaylist(browseId: String): Boolean =
        browseId == BROWSE_ON_REPEAT || browseId == BROWSE_FORGOTTEN || browseId == BROWSE_DEEP_CUTS

    fun titleFor(browseId: String): String = when (browseId) {
        BROWSE_ON_REPEAT -> DesktopStrings["smart_playlists_on_repeat", "On Repeat"]
        BROWSE_FORGOTTEN -> DesktopStrings["smart_playlists_forgotten", "Forgotten Favorites"]
        BROWSE_DEEP_CUTS -> DesktopStrings["smart_playlists_deep_cuts", "Deep Cuts"]
        else -> ""
    }

    fun subtitleFor(browseId: String): String = when (browseId) {
        BROWSE_ON_REPEAT -> DesktopStrings["smart_playlists_on_repeat_subtitle", "Your top tracks this month"]
        BROWSE_FORGOTTEN -> DesktopStrings["smart_playlists_forgotten_subtitle", "Favorites you haven't played lately"]
        BROWSE_DEEP_CUTS -> DesktopStrings["smart_playlists_deep_cuts_subtitle", "Most listening time overall"]
        else -> ""
    }

    fun iconFor(browseId: String): ImageVector? = when (browseId) {
        BROWSE_ON_REPEAT -> Icons.Rounded.Repeat
        BROWSE_FORGOTTEN -> Icons.Rounded.History
        BROWSE_DEEP_CUTS -> Icons.Rounded.AutoAwesome
        else -> null
    }

    fun songsFor(browseId: String): List<Song> {
        val allTime = DesktopListeningStats.summary(DesktopReplayPeriod.ALL_TIME)
        val thisMonth = DesktopListeningStats.summary(DesktopReplayPeriod.THIS_MONTH)
        return buildFromSummaries(browseId, allTime, thisMonth)
    }

    internal fun buildFromSummaries(
        browseId: String,
        allTime: DesktopReplaySummary,
        thisMonth: DesktopReplaySummary,
    ): List<Song> = when (browseId) {
        BROWSE_ON_REPEAT -> {
            val source = if (thisMonth.songs.isNotEmpty()) thisMonth.songs else allTime.songs
            source.take(LIMIT).map { it.song }
        }
        BROWSE_FORGOTTEN -> {
            val recentIds = thisMonth.songs.mapTo(HashSet()) { it.song.videoId }
            allTime.songs
                .filter { it.plays >= 3 && it.song.videoId !in recentIds }
                .sortedByDescending { it.plays }
                .take(LIMIT)
                .map { it.song }
        }
        BROWSE_DEEP_CUTS -> {
            allTime.songs
                .sortedByDescending { it.listenedMs }
                .take(LIMIT)
                .map { it.song }
        }
        else -> emptyList()
    }

    private const val LIMIT = 25
}

/**
 * Dedicated "All Playlists" grid matching Web's `/library/playlists` while surfacing
 * desktop New Playlist, Spotify Import, Local Playlists, Smart On-Device Playlists, and Library Sort actions.
 */
@Composable
internal fun DesktopAllPlaylistsPage(
    signedIn: Boolean,
    libraryState: UiState<LibraryPage>,
    localPlaylists: List<DesktopPlaylist>,
    onOpenAccountPlaylist: (ShelfItem) -> Unit,
    onOpenLocalPlaylist: (DesktopPlaylist) -> Unit,
    onOpenSmartPlaylist: (String) -> Unit = {},
    onNewPlaylist: () -> Unit,
    onImportSpotify: () -> Unit,
    onSignIn: () -> Unit,
    onRetry: () -> Unit,
    onMenuSong: (Song) -> Unit,
    contentPadding: PaddingValues,
) {
    val sort by DesktopAppUiHost.librarySort.collectAsState()
    var filter by remember { mutableStateOf("") }

    DesktopPageScaffold(contentPadding) {
        Column(Modifier.fillMaxSize()) {
            DesktopPageHeader(
                title = "All Playlists",
                trailing = {
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        val pillShape = RoundedCornerShape(50)
                        Row(
                            modifier = Modifier
                                .height(38.dp)
                                .pageGlass(shape = pillShape, onClick = onImportSpotify)
                                .padding(horizontal = 16.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Icon(ViolenceIcons.Download, null, tint = Color.White, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Import Spotify", color = Color.White, style = MaterialTheme.typography.labelLarge)
                        }
                        Button(
                            onClick = onNewPlaylist,
                            colors = ButtonDefaults.buttonColors(containerColor = Color.White, contentColor = Color.Black),
                            shape = pillShape,
                        ) {
                            Icon(ViolenceIcons.Plus, null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("New Playlist")
                        }
                        DesktopLibrarySortMenu()
                    }
                },
            )
            DesktopSearchField(
                query = filter,
                onQueryChange = { filter = it },
                onSearch = {},
                placeholder = "Filter playlists",
                modifier = Modifier.padding(horizontal = PAGE_GUTTER, vertical = 6.dp),
            )

            val accountPlaylists = ((libraryState as? UiState.Success)?.data?.shelves
                ?.firstOrNull { it.title.equals("Playlists", ignoreCase = true) }
                ?.items.orEmpty())
                .sortedByLibrarySort(sort)
                .filter { filter.isBlank() || it.title.contains(filter.trim(), ignoreCase = true) }

            val localFiltered = localPlaylists.filter {
                filter.isBlank() || it.title.contains(filter.trim(), ignoreCase = true)
            }

            val smartEntries = remember(filter) {
                DesktopSmartPlaylists.ALL_IDS.mapNotNull { id ->
                    val title = DesktopSmartPlaylists.titleFor(id)
                    if (filter.isNotBlank() && !title.contains(filter.trim(), ignoreCase = true)) {
                        return@mapNotNull null
                    }
                    val songs = DesktopSmartPlaylists.songsFor(id)
                    Triple(id, title, songs)
                }
            }

            if (signedIn && libraryState is UiState.Loading && localFiltered.isEmpty() && smartEntries.isEmpty()) {
                DesktopLoadingPage("Loading playlists…")
                return@Column
            }
            if (signedIn && libraryState is UiState.Error && localFiltered.isEmpty() && smartEntries.isEmpty()) {
                DesktopErrorPage(libraryState.message, onRetry)
                return@Column
            }

            if (accountPlaylists.isEmpty() && localFiltered.isEmpty() && smartEntries.isEmpty()) {
                if (!signedIn) {
                    DesktopEmptyPage(
                        ViolenceIcons.Library,
                        "Sign in to see your playlists",
                        "Create a local playlist above or sign in to sync your YouTube Music playlists.",
                    )
                } else {
                    DesktopEmptyPage(
                        ViolenceIcons.Library,
                        "No playlists found",
                        "Create a new playlist or adjust your filter.",
                    )
                }
                return@Column
            }

            BoxWithConstraints(Modifier.weight(1f).fillMaxWidth()) {
                val grid = libraryGrid(maxWidth - PAGE_GUTTER * 2)
                LazyVerticalGrid(
                    columns = GridCells.Fixed(grid.columns),
                    contentPadding = pagePadding(
                        start = PAGE_GUTTER,
                        top = 12.dp,
                        end = PAGE_GUTTER,
                        bottom = 32.dp,
                    ),
                    horizontalArrangement = Arrangement.spacedBy(LIBRARY_GRID_SPACING),
                    verticalArrangement = Arrangement.spacedBy(20.dp),
                ) {
                    items(smartEntries, key = { "smart:${it.first}" }) { (id, title, songs) ->
                        DesktopGridCard(
                            title = title,
                            subtitle = if (songs.isNotEmpty()) {
                                "${songs.size} songs · ${DesktopSmartPlaylists.subtitleFor(id)}"
                            } else {
                                DesktopSmartPlaylists.subtitleFor(id)
                            },
                            thumbnailUrl = songs.firstOrNull()?.thumbnailUrl,
                            circular = false,
                            placeholderIcon = DesktopSmartPlaylists.iconFor(id),
                            onClick = { onOpenSmartPlaylist(id) },
                            onMenuClick = songs.firstOrNull()?.let { first -> { onMenuSong(first) } },
                        )
                    }
                    items(localFiltered, key = { "local:${it.id}" }) { playlist ->
                        DesktopGridCard(
                            title = playlist.title,
                            subtitle = "Local · ${playlist.songs.size} songs",
                            thumbnailUrl = playlist.songs.firstOrNull()?.thumbnailUrl,
                            circular = false,
                            onClick = { onOpenLocalPlaylist(playlist) },
                            onMenuClick = playlist.songs.firstOrNull()?.let { first -> { onMenuSong(first) } },
                        )
                    }
                    items(accountPlaylists, key = { "yt:${it.browseId ?: it.title}" }) { item ->
                        DesktopGridCard(
                            title = item.title,
                            subtitle = item.subtitle.ifBlank { "Playlist" },
                            thumbnailUrl = item.thumbnailUrl,
                            circular = false,
                            onClick = { onOpenAccountPlaylist(item) },
                            onMenuClick = item.videoId?.let {
                                {
                                    onMenuSong(
                                        Song(
                                            videoId = it,
                                            title = item.title,
                                            artist = item.subtitle,
                                            thumbnailUrl = item.thumbnailUrl,
                                        ),
                                    )
                                }
                            },
                        )
                    }
                }
            }
        }
    }
}

/** Dedicated "Artists" circular grid matching Web's `/library/artists`. */
@Composable
internal fun DesktopLibraryArtistsPage(
    libraryState: UiState<LibraryPage>,
    onOpenArtist: (ShelfItem) -> Unit,
    onRetry: () -> Unit,
    contentPadding: PaddingValues,
) {
    val sort by DesktopAppUiHost.librarySort.collectAsState()
    var filter by remember { mutableStateOf("") }

    DesktopPageScaffold(contentPadding) {
        Column(Modifier.fillMaxSize()) {
            DesktopPageHeader(
                title = DesktopStrings["artists", "Artists"],
                trailing = { DesktopLibrarySortMenu() },
            )
            DesktopSearchField(
                query = filter,
                onQueryChange = { filter = it },
                onSearch = {},
                placeholder = "Filter artists",
                modifier = Modifier.padding(horizontal = PAGE_GUTTER, vertical = 6.dp),
            )
            when (libraryState) {
                UiState.Loading -> DesktopLoadingPage("Loading artists…")
                is UiState.Error -> DesktopErrorPage(libraryState.message, onRetry)
                is UiState.Success -> {
                    val artists = remember(libraryState, sort, filter) {
                        val needle = filter.trim()
                        val raw = libraryState.data.shelves
                            .filter {
                                it.title.equals("Artists", ignoreCase = true) ||
                                    it.title.equals("Subscriptions", ignoreCase = true)
                            }
                            .flatMap { it.items }
                            .distinctBy { it.browseId ?: it.title }
                        raw.sortedByLibrarySort(sort)
                            .filter { needle.isBlank() || it.title.contains(needle, ignoreCase = true) }
                    }
                    if (artists.isEmpty()) {
                        DesktopEmptyPage(Icons.Rounded.Person, "No artists yet", "Artists you follow or save will appear here.")
                    } else {
                        BoxWithConstraints(Modifier.weight(1f).fillMaxWidth()) {
                            val grid = libraryGrid(maxWidth - PAGE_GUTTER * 2)
                            LazyVerticalGrid(
                                columns = GridCells.Fixed(grid.columns),
                                contentPadding = pagePadding(start = PAGE_GUTTER, top = 12.dp, end = PAGE_GUTTER, bottom = 32.dp),
                                horizontalArrangement = Arrangement.spacedBy(LIBRARY_GRID_SPACING),
                                verticalArrangement = Arrangement.spacedBy(22.dp),
                            ) {
                                items(artists, key = { it.browseId ?: it.title }) { item ->
                                    DesktopGridCard(
                                        title = item.title,
                                        subtitle = item.subtitle,
                                        thumbnailUrl = item.thumbnailUrl,
                                        circular = true,
                                        onClick = { onOpenArtist(item) },
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

/** Dedicated "Albums" square grid matching Web's `/library/albums`. */
@Composable
internal fun DesktopLibraryAlbumsPage(
    libraryState: UiState<LibraryPage>,
    onOpenAlbum: (ShelfItem) -> Unit,
    onRetry: () -> Unit,
    contentPadding: PaddingValues,
) {
    val sort by DesktopAppUiHost.librarySort.collectAsState()
    var filter by remember { mutableStateOf("") }

    DesktopPageScaffold(contentPadding) {
        Column(Modifier.fillMaxSize()) {
            DesktopPageHeader(
                title = DesktopStrings["albums", "Albums"],
                trailing = { DesktopLibrarySortMenu() },
            )
            DesktopSearchField(
                query = filter,
                onQueryChange = { filter = it },
                onSearch = {},
                placeholder = "Filter albums",
                modifier = Modifier.padding(horizontal = PAGE_GUTTER, vertical = 6.dp),
            )
            when (libraryState) {
                UiState.Loading -> DesktopLoadingPage("Loading albums…")
                is UiState.Error -> DesktopErrorPage(libraryState.message, onRetry)
                is UiState.Success -> {
                    val albums = remember(libraryState, sort, filter) {
                        val needle = filter.trim()
                        val raw = libraryState.data.shelves
                            .firstOrNull { it.title.equals("Albums", ignoreCase = true) }
                            ?.items.orEmpty()
                        raw.sortedByLibrarySort(sort)
                            .filter {
                                needle.isBlank() ||
                                    it.title.contains(needle, ignoreCase = true) ||
                                    it.subtitle.contains(needle, ignoreCase = true)
                            }
                    }
                    if (albums.isEmpty()) {
                        DesktopEmptyPage(Icons.Rounded.Album, "No albums yet", "Albums you add to your library will appear here.")
                    } else {
                        BoxWithConstraints(Modifier.weight(1f).fillMaxWidth()) {
                            val grid = libraryGrid(maxWidth - PAGE_GUTTER * 2)
                            LazyVerticalGrid(
                                columns = GridCells.Fixed(grid.columns),
                                contentPadding = pagePadding(start = PAGE_GUTTER, top = 12.dp, end = PAGE_GUTTER, bottom = 32.dp),
                                horizontalArrangement = Arrangement.spacedBy(LIBRARY_GRID_SPACING),
                                verticalArrangement = Arrangement.spacedBy(20.dp),
                            ) {
                                items(albums, key = { it.browseId ?: it.title }) { item ->
                                    DesktopGridCard(
                                        title = item.title,
                                        subtitle = item.subtitle,
                                        thumbnailUrl = item.thumbnailUrl,
                                        circular = false,
                                        onClick = { onOpenAlbum(item) },
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

/** Dedicated "Songs" track table matching Web's `/library/songs`, with desktop filter, download, and context menus. */
@Composable
internal fun DesktopLibrarySongsPage(
    libraryState: UiState<LibraryPage>,
    likedIds: Set<String>,
    downloadedIds: Set<String>,
    downloadInProgress: Set<String>,
    onPlaySongs: (List<Song>, Int) -> Unit,
    onShuffleSongs: (List<Song>) -> Unit,
    onToggleLike: (Song) -> Unit,
    onDownload: (Song) -> Unit,
    onAddToPlaylist: (Song) -> Unit,
    onRetry: () -> Unit,
    menu: (@Composable (Song) -> Unit)?,
    contentPadding: PaddingValues,
) {
    var filter by remember { mutableStateOf("") }
    DesktopPageScaffold(contentPadding) {
        Column(Modifier.fillMaxSize()) {
            val allSongs = remember(libraryState) {
                val data = (libraryState as? UiState.Success)?.data ?: return@remember emptyList()
                (data.likedSongs + data.librarySongs).distinctBy { it.videoId }
            }
            val shown = remember(allSongs, filter) {
                val needle = filter.trim()
                if (needle.isBlank()) allSongs
                else allSongs.filter {
                    it.title.contains(needle, ignoreCase = true) ||
                        it.artist.contains(needle, ignoreCase = true) ||
                        it.albumName.orEmpty().contains(needle, ignoreCase = true)
                }
            }

            DesktopPageHeader(
                title = "Songs",
                subtitle = if (allSongs.isNotEmpty()) "${allSongs.size} songs" else null,
                trailing = if (shown.isNotEmpty()) {
                    {
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            OutlinedButton(
                                onClick = { onShuffleSongs(shown) },
                                colors = ButtonDefaults.outlinedButtonColors(contentColor = Color.White),
                                shape = RoundedCornerShape(50),
                            ) {
                                Icon(ViolenceIcons.Shuffle, null, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(6.dp))
                                Text(DesktopStrings["shuffle", "Shuffle"])
                            }
                            Button(
                                onClick = { onPlaySongs(shown, 0) },
                                colors = ButtonDefaults.buttonColors(containerColor = Color.White, contentColor = Color.Black),
                                shape = RoundedCornerShape(50),
                            ) {
                                Icon(Icons.Rounded.PlayArrow, null, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(4.dp))
                                Text(DesktopStrings["play", "Play"])
                            }
                        }
                    }
                } else null,
            )

            DesktopSearchField(
                query = filter,
                onQueryChange = { filter = it },
                onSearch = {},
                placeholder = "Filter songs",
                modifier = Modifier.padding(horizontal = PAGE_GUTTER, vertical = 6.dp),
            )

            when (libraryState) {
                UiState.Loading -> DesktopLoadingPage("Loading songs…")
                is UiState.Error -> DesktopErrorPage(libraryState.message, onRetry)
                is UiState.Success -> {
                    if (shown.isEmpty()) {
                        DesktopEmptyPage(ViolenceIcons.MusicNote, "No songs yet", "Liked and saved songs will appear here.")
                    } else {
                        val isCurrentRow = rememberPlayingRowMatcher(shown)
                        LazyColumn(
                            modifier = Modifier.weight(1f).fillMaxWidth(),
                            contentPadding = pagePadding(start = PAGE_GUTTER, top = 8.dp, end = PAGE_GUTTER, bottom = 32.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp),
                        ) {
                            itemsIndexed(shown, key = { i, song -> "${song.videoId}-$i" }) { index, song ->
                                DesktopSongRow(
                                    song = song,
                                    isCurrent = isCurrentRow(song),
                                    liked = song.videoId in likedIds,
                                    onClick = { onPlaySongs(shown, index) },
                                    onToggleLike = onToggleLike,
                                    onDownload = onDownload,
                                    onAddToPlaylist = onAddToPlaylist,
                                    downloaded = song.videoId in downloadedIds,
                                    downloadInProgress = song.videoId in downloadInProgress,
                                    number = index + 1,
                                    menu = menu,
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

/** Dedicated "Made for You" mixes grid matching Web's `/library/made-for-you`. */
@Composable
internal fun DesktopMadeForYouPage(
    state: UiState<List<ShelfItem>>,
    onItemClick: (ShelfItem) -> Unit,
    onRetry: () -> Unit,
    contentPadding: PaddingValues,
) {
    DesktopPageScaffold(contentPadding) {
        Column(Modifier.fillMaxSize()) {
            DesktopPageHeader(title = "Made for You")
            when (state) {
                UiState.Loading -> DesktopLoadingPage("Loading your mixes…")
                is UiState.Error -> DesktopErrorPage(state.message, onRetry)
                is UiState.Success -> {
                    val items = state.data
                    if (items.isEmpty()) {
                        DesktopEmptyPage(Icons.Rounded.AutoAwesome, "Nothing here yet", "Your personalized mixes will appear here.")
                    } else {
                        BoxWithConstraints(Modifier.weight(1f).fillMaxWidth()) {
                            val grid = libraryGrid(maxWidth - PAGE_GUTTER * 2)
                            LazyVerticalGrid(
                                columns = GridCells.Fixed(grid.columns),
                                contentPadding = pagePadding(start = PAGE_GUTTER, top = 12.dp, end = PAGE_GUTTER, bottom = 32.dp),
                                horizontalArrangement = Arrangement.spacedBy(LIBRARY_GRID_SPACING),
                                verticalArrangement = Arrangement.spacedBy(20.dp),
                            ) {
                                items(items, key = { it.browseId ?: it.videoId ?: it.title }) { item ->
                                    DesktopGridCard(
                                        title = item.title,
                                        subtitle = item.subtitle,
                                        thumbnailUrl = item.thumbnailUrl,
                                        circular = false,
                                        onClick = { onItemClick(item) },
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun DesktopGridCard(
    title: String,
    subtitle: String,
    thumbnailUrl: String?,
    circular: Boolean,
    onClick: () -> Unit,
    onMenuClick: (() -> Unit)? = null,
    placeholderIcon: ImageVector? = null,
) {
    val interaction = remember { MutableInteractionSource() }
    val hovered by interaction.collectIsHoveredAsState()
    val shape = if (circular) CircleShape else RoundedCornerShape(10.dp)
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .hoverable(interaction)
            .longPressMenuClickable(onClick = onClick, onLongClick = onMenuClick)
            .contextClick(onMenuClick),
        horizontalAlignment = if (circular) Alignment.CenterHorizontally else Alignment.Start,
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(1f)
                .clip(shape)
                .background(DesktopGlass)
                .border(0.75.dp, Color.White.copy(alpha = 0.12f), shape),
            contentAlignment = Alignment.Center,
        ) {
            if (thumbnailUrl != null || placeholderIcon == null) {
                DesktopArtwork(
                    thumbnailUrl.artworkAt(CARD_ART_PX),
                    Modifier.fillMaxSize(),
                    contentScale = ContentScale.Crop,
                    px = CARD_ART_PX,
                )
            } else {
                Icon(
                    imageVector = placeholderIcon,
                    contentDescription = null,
                    tint = Color.White.copy(alpha = 0.72f),
                    modifier = Modifier.size(42.dp),
                )
            }
            if (!circular) {
                CardHoverOverlay(
                    hovered = hovered,
                    onPlayClick = onClick,
                    onMenuClick = onMenuClick,
                    showPlayPlatter = true,
                )
            }
        }
        Spacer(Modifier.height(8.dp))
        Text(
            text = title,
            color = Color.White,
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.Medium,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            textAlign = if (circular) TextAlign.Center else TextAlign.Start,
        )
        if (subtitle.isNotBlank() && !circular) {
            Text(
                text = subtitle,
                color = DesktopSecondary,
                style = MaterialTheme.typography.bodySmall,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}
