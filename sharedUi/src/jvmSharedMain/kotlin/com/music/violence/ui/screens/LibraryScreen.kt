package com.music.violence.ui.screens

import com.music.violence.sharedui.resources.*
import org.jetbrains.compose.resources.DrawableResource
import org.jetbrains.compose.resources.painterResource
import androidx.compose.foundation.shape.RoundedCornerShape
import org.jetbrains.compose.resources.stringResource
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import com.music.violence.ui.components.ShelfRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.pulltorefresh.PullToRefreshState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.music.violence.data.YtMusicRepository
import com.music.violence.data.model.HomeShelf
import com.music.violence.data.model.LibraryPage
import com.music.violence.data.model.ShelfItem
import com.music.violence.data.model.UiState
import com.music.violence.data.settings.LibrarySort
import com.music.violence.ui.AppUi
import com.music.violence.ui.icons.ViolenceIcons
import com.music.violence.ui.components.LIBRARY_GRID_SPACING
import com.music.violence.ui.components.MessageState
import com.music.violence.ui.components.PAGE_GUTTER
import com.music.violence.ui.components.PullToRefresh
import com.music.violence.ui.components.SHELF_CARD_WIDTH
import com.music.violence.ui.components.libraryGrid
import com.music.violence.ui.components.librarySkeleton
import com.music.violence.ui.violencestyle.pageGlass

/**
 * What the redesigned Library (experimental, behind a setting) does differently; a null one draws the
 * page as it has always been.
 *
 * The redesign leaves the create and import tiles off the Playlists row, as the app's top bar carries
 * one "+" for both; keeps pinned playlists and artists at the head of their rows, marked on the cover;
 * and draws the folders as glass buttons two across rather than a list, with a [LibraryLink.featured]
 * one as a bigger button of its own.
 */
data class LibraryRedesign(
    /** Whether the account's Subscriptions shelf is drawn. */
    val showSubscriptions: Boolean,
)

/**
 * The signed-in library: the saved collections, as shelves of cards.
 *
 * Deliberately only the collections. This page used to end with two runs of
 * track rows — "Liked Music" and "Songs" — which are two overlapping answers
 * to the same question and read as one list that couldn't make up its mind: a
 * track that stopped being liked didn't leave the page, it moved down it, into
 * a section most people had taken for more of the same. Liked Music is a
 * playlist, and it is reached the way every other playlist here is, by opening
 * its card.
 *
 * The liked list is still fetched — it is what the rest of the app reads a
 * track's rating off (see MainViewModel's `likeStatuses`); it just isn't a
 * second place to browse it.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun LibraryScreen(
    signedIn: Boolean,
    state: UiState<LibraryPage>,
    listState: LazyListState,
    onShelfItemClick: (ShelfItem) -> Unit,
    onShelfItemLongPress: (ShelfItem) -> Unit,
    onNewPlaylist: () -> Unit,
    onImportSpotifyPlaylist: (() -> Unit)? = null,
    /**
     * A shelf's "Show all" — every shelf's row here stops at five cards (see
     * [LibraryGridShelf]), so this is the only way to reach whatever didn't
     * fit.
     */
    onShowAll: (HomeShelf) -> Unit,
    /**
     * The way in to Replay at the head of the page — the row of Replay cards,
     * their placeholders while the history is read, or nothing at all.
     */
    replay: @Composable () -> Unit,
    onSignIn: () -> Unit,
    onRetry: () -> Unit,
    refreshing: Boolean,
    onRefresh: () -> Unit,
    pullState: PullToRefreshState,
    modifier: Modifier = Modifier,
    contentPadding: PaddingValues,
    /**
     * The device's folders — downloads, local files, the remote libraries this
     * build supports — drawn as a list under the Replay cards. Built by the
     * app, since which of those exist is the platform's business.
     */
    links: List<LibraryLink>,
    /**
     * The "On device" shelf under that list: the releases kept on this device
     * whole. Left off the page entirely while there are none.
     */
    deviceItems: List<ShelfItem>,
    /** The big "Library" heading; the desktop's pages carry none. */
    showTitle: Boolean = true,
    /** The experimental layout, or null for the page as it was — see [LibraryRedesign]. */
    redesign: LibraryRedesign? = null,
) {
    val pinnedPlaylists by AppUi.host.pinnedPlaylists.collectAsStateWithLifecycle()
    val pinnedArtists by AppUi.host.pinnedArtists.collectAsStateWithLifecycle()
    val librarySort by AppUi.host.librarySort.collectAsStateWithLifecycle()
    val onDevice = stringResource(Res.string.on_device)
    PullToRefresh(
        refreshing = refreshing,
        onRefresh = onRefresh,
        state = pullState,
        modifier = modifier,
    ) {
        LazyColumn(
            state = listState,
            modifier = Modifier.fillMaxSize(),
            contentPadding = contentPadding,
        ) {
            if (showTitle) {
                item {
                    Text(
                        text = stringResource(Res.string.library),
                        style = MaterialTheme.typography.displayLarge,
                        color = MaterialTheme.colorScheme.onBackground,
                        modifier = Modifier.padding(horizontal = PAGE_GUTTER, vertical = 8.dp),
                    )
                }
            }
            item(key = "replay") { replay() }
            if (links.isNotEmpty()) {
                item(key = "links") {
                    if (redesign != null) {
                        LibraryLinkTiles(links = links, onClick = onShelfItemClick)
                    } else {
                        LibraryLinkList(links = links, onClick = onShelfItemClick)
                    }
                }
            }
            if (deviceItems.isNotEmpty()) {
                item(key = "shelf:$onDevice") {
                    val onDeviceShelf = HomeShelf(title = onDevice, items = deviceItems)
                    LibraryGridShelf(
                        shelf = onDeviceShelf,
                        onItemClick = onShelfItemClick,
                        onItemLongPress = onShelfItemLongPress,
                        onShowAll = { onShowAll(onDeviceShelf) },
                    )
                }
            }
            if (!signedIn) {
                if (redesign == null) {
                    item(key = "shelf:$PLAYLISTS") {
                        val emptyPlaylists = HomeShelf(PLAYLISTS, emptyList())
                        PlaylistShelf(
                            shelf = emptyPlaylists,
                            onItemClick = onShelfItemClick,
                            onItemLongPress = onShelfItemLongPress,
                            onNewPlaylist = onNewPlaylist,
                            onImportSpotifyPlaylist = onImportSpotifyPlaylist,
                            onShowAll = { onShowAll(emptyPlaylists) },
                        )
                    }
                }
                item {
                    MessageState(
                        message = stringResource(Res.string.library_sign_in_description),
                        actionLabel = stringResource(Res.string.sign_in),
                        onAction = onSignIn,
                    )
                }
                return@LazyColumn
            }
            when (state) {
                is UiState.Loading -> librarySkeleton()
                is UiState.Error -> item {
                    MessageState(state.message, actionLabel = stringResource(Res.string.retry), onAction = onRetry)
                }
                is UiState.Success -> {
                    // A fresh account has no Playlists shelf at all, and that
                    // is exactly the account most in need of the button that
                    // makes one — so the row is drawn either way, empty but
                    // for the tile that creates the first playlist.
                    val shelves = if (redesign != null && !redesign.showSubscriptions) {
                        state.data.shelves.filterNot { it.title == SUBSCRIPTIONS }
                    } else {
                        state.data.shelves
                    }
                    if (shelves.none { it.title == PLAYLISTS }) {
                        item(key = "shelf:$PLAYLISTS") {
                            if (redesign != null) {
                                NoPlaylists()
                            } else {
                                val emptyPlaylists = HomeShelf(PLAYLISTS, emptyList())
                                PlaylistShelf(
                                    shelf = emptyPlaylists,
                                    onItemClick = onShelfItemClick,
                                    onItemLongPress = onShelfItemLongPress,
                                    onNewPlaylist = onNewPlaylist,
                                    onImportSpotifyPlaylist = onImportSpotifyPlaylist,
                                    onShowAll = { onShowAll(emptyPlaylists) },
                                )
                            }
                        }
                    }
                    shelves.forEach { shelf ->
                        item(key = "shelf:${shelf.title}") {
                            if (redesign != null && shelf.title == PLAYLISTS && shelf.items.isEmpty()) {
                                NoPlaylists()
                            } else if (redesign != null && (shelf.title == PLAYLISTS || shelf.title == ARTISTS)) {
                                val playlists = shelf.title == PLAYLISTS
                                val pins = if (playlists) pinnedPlaylists else pinnedArtists
                                // Pins lead whatever the sort: the row only shows five, and a pin
                                // sorted off the end of it would not be one.
                                val ordered = (if (playlists) shelf.sortedForLibrary(librarySort) else shelf)
                                    .pinnedFirst(pins)
                                LibraryGridShelf(
                                    shelf = ordered,
                                    onItemClick = onShelfItemClick,
                                    onItemLongPress = onShelfItemLongPress,
                                    // As it came, so that unpinning on the page it opens can put a
                                    // card back where it was.
                                    onShowAll = { onShowAll(shelf) },
                                    // Always, since that page is where cards are pinned.
                                    alwaysShowAll = true,
                                    coverPin = { item -> CoverPin(pinned = true).takeIf { item.browseId in pins } },
                                )
                            } else if (shelf.title == PLAYLISTS) {
                                // Same rule as the grid: an explicit sort reorders the
                                // whole row, pinned cards included.
                                val pinnedFirst = shelf.pinnedFirst(pinnedPlaylists).sortedForLibrary(librarySort)
                                PlaylistShelf(
                                    shelf = pinnedFirst,
                                    onItemClick = onShelfItemClick,
                                    onItemLongPress = onShelfItemLongPress,
                                    onNewPlaylist = onNewPlaylist,
                                    onImportSpotifyPlaylist = onImportSpotifyPlaylist,
                                    onShowAll = { onShowAll(pinnedFirst) },
                                    pinnedPlaylists = pinnedPlaylists,
                                )
                            } else {
                                LibraryGridShelf(
                                    shelf = shelf,
                                    onItemClick = onShelfItemClick,
                                    onItemLongPress = onShelfItemLongPress,
                                    onShowAll = { onShowAll(shelf) },
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

/** One of the Library's folder rows: the page [item] opens, behind [icon]. */
/** [logo], when set, is drawn in place of [icon] — a service's own mark. */
data class LibraryLink(
    val item: ShelfItem,
    val icon: ImageVector,
    val logo: DrawableResource? = null,
    /** On the redesigned Library, drawn as one big button across the page, where it falls in the list. */
    val featured: Boolean = false,
)

/**
 * The folders as a plain list — icon, name, chevron, hairlines between — the
 * way a music app's library has always opened, rather than as cards that all
 * look alike because none of them has artwork.
 */
@Composable
private fun LibraryLinkList(links: List<LibraryLink>, onClick: (ShelfItem) -> Unit) {
    Column(Modifier.padding(top = 4.dp, bottom = 22.dp)) {
        links.forEachIndexed { index, link ->
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 54.dp)
                    .clickable { onClick(link.item) }
                    .padding(horizontal = PAGE_GUTTER),
            ) {
                if (link.logo != null) {
                    // A mark, not a glyph: white on dark, black on light, with
                    // its cut-outs left clear.
                    Icon(
                        painter = painterResource(link.logo),
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onBackground,
                        modifier = Modifier.size(LINK_ICON_SIZE),
                    )
                } else {
                    Icon(
                        imageVector = link.icon,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(LINK_ICON_SIZE),
                    )
                }
                Spacer(Modifier.width(LINK_ICON_GAP))
                Text(
                    text = link.item.title,
                    style = MaterialTheme.typography.bodyLarge,
                    color = MaterialTheme.colorScheme.onBackground,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
                Icon(
                    imageVector = ViolenceIcons.ChevronRight,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = .6f),
                    modifier = Modifier.size(20.dp),
                )
            }
            if (index < links.lastIndex) {
                HorizontalDivider(
                    modifier = Modifier.padding(start = PAGE_GUTTER + LINK_ICON_SIZE + LINK_ICON_GAP),
                    thickness = 0.5.dp,
                    color = MaterialTheme.colorScheme.outline,
                )
            }
        }
    }
}

private val LINK_ICON_SIZE = 24.dp
private val LINK_ICON_GAP = 16.dp

/**
 * The redesign's folders: capsules of liquid glass two across, with the featured one a
 * larger capsule the width of the page between those listed before and after it. One left without a
 * partner lies across the page instead of leaving half of it bare.
 */
@Composable
private fun LibraryLinkTiles(links: List<LibraryLink>, onClick: (ShelfItem) -> Unit) {
    val featured = links.indexOfFirst { it.featured }
    val rows = if (featured < 0) {
        links.chunked(2)
    } else {
        links.take(featured).chunked(2) + listOf(listOf(links[featured])) + links.drop(featured + 1).chunked(2)
    }
    Column(
        modifier = Modifier.padding(start = PAGE_GUTTER, end = PAGE_GUTTER, top = 10.dp, bottom = 26.dp),
        verticalArrangement = Arrangement.spacedBy(LINK_SPACING),
    ) {
        rows.forEach { row ->
            Row(horizontalArrangement = Arrangement.spacedBy(LINK_SPACING)) {
                row.forEach { link -> LibraryLinkCapsule(link, onClick, Modifier.weight(1f)) }
            }
        }
    }
}

/** One folder as a button: its glyph and name in the middle of a capsule of liquid glass. */
@Composable
private fun LibraryLinkCapsule(link: LibraryLink, onClick: (ShelfItem) -> Unit, modifier: Modifier) {
    val ink = MaterialTheme.colorScheme.onBackground
    val glyph = if (link.featured) FEATURED_GLYPH_SIZE else LINK_ICON_SIZE
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.Center,
        modifier = modifier
            .pageGlass(LinkCapsuleShape, light = ink.luminance() < 0.5f, onClick = { onClick(link.item) })
            .heightIn(min = if (link.featured) FEATURED_HEIGHT else LINK_HEIGHT)
            .padding(horizontal = 16.dp, vertical = 10.dp),
    ) {
        if (link.logo != null) {
            Icon(
                painter = painterResource(link.logo),
                contentDescription = null,
                tint = ink,
                modifier = Modifier.size(glyph),
            )
        } else {
            Icon(imageVector = link.icon, contentDescription = null, tint = ink, modifier = Modifier.size(glyph))
        }
        Spacer(Modifier.width(if (link.featured) 14.dp else 10.dp))
        Text(
            text = link.item.title,
            style = if (link.featured) MaterialTheme.typography.titleLarge else MaterialTheme.typography.titleSmall,
            fontWeight = FontWeight.W600,
            color = ink,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

/** Round-ended at either height, like the bars. */
private val LinkCapsuleShape = RoundedCornerShape(percent = 50)
private val LINK_HEIGHT = 60.dp
private val FEATURED_HEIGHT = 80.dp
private val FEATURED_GLYPH_SIZE = 30.dp
private val LINK_SPACING = 12.dp

/** The redesign's Playlists section with nothing in it yet: it says where playlists are made. */
@Composable
private fun NoPlaylists() {
    Column(Modifier.padding(bottom = 26.dp)) {
        SectionHeader(title = PLAYLISTS)
        Text(
            text = stringResource(Res.string.library_no_playlists),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(horizontal = PAGE_GUTTER),
        )
    }
}

/**
 * The one shelf on this page that can be written to: it leads with the tile
 * that creates a playlist, and holding a card gets rename and delete on top of
 * the queue actions every other shelf's menu offers.
 */
@Composable
private fun PlaylistShelf(
    shelf: HomeShelf,
    onItemClick: (ShelfItem) -> Unit,
    onItemLongPress: (ShelfItem) -> Unit,
    onNewPlaylist: () -> Unit,
    onImportSpotifyPlaylist: (() -> Unit)? = null,
    onShowAll: () -> Unit,
    pinnedPlaylists: List<String> = emptyList(),
) {
    LibraryGridShelf(
        shelf = shelf,
        onItemClick = onItemClick,
        onItemLongPress = onItemLongPress,
        onShowAll = onShowAll,
        pinnedPlaylists = pinnedPlaylists,
        leadingCard = {
            Row(horizontalArrangement = Arrangement.spacedBy(LIBRARY_GRID_SPACING)) {
                NewShelfCard(
                    icon = ViolenceIcons.Plus,
                    label = stringResource(Res.string.new_playlist),
                    subtitle = stringResource(Res.string.saved_to_youtube_music),
                    onClick = onNewPlaylist,
                )
                if (onImportSpotifyPlaylist != null) {
                    NewShelfCard(
                        icon = ViolenceIcons.Download,
                        label = stringResource(Res.string.import_spotify),
                        subtitle = stringResource(Res.string.import_spotify_subtitle),
                        onClick = onImportSpotifyPlaylist,
                        logo = Res.drawable.spotify_logo,
                        secondLogo = Res.drawable.apple_music_logo,
                        labelMaxLines = 2,
                    )
                }
            }
        },
    )
}

/** A Library shelf's preview row never swipes past this many cards. */
private const val LIBRARY_ROW_MAX_ITEMS = 5

/**
 * A Library shelf: a sideways-scrolling row of [SHELF_CARD_WIDTH] cards, the
 * same as every other shelf, but stopped at [LIBRARY_ROW_MAX_ITEMS] rather
 * than left to run the shelf's whole length — with a "Show all" beside the
 * title whenever there's more than that, opening the rest as a
 * vertically-scrolling grid instead. See [LibraryGridPage].
 *
 * [leadingCard], if given, occupies the first slot and counts against that
 * cap — see [PlaylistShelf].
 */
@Composable
internal fun LibraryGridShelf(
    shelf: HomeShelf,
    onItemClick: (ShelfItem) -> Unit,
    onItemLongPress: (ShelfItem) -> Unit,
    onShowAll: () -> Unit,
    leadingCard: (@Composable () -> Unit)? = null,
    pinnedPlaylists: List<String> = emptyList(),
    /** "Show all" even when every card already fits the row. */
    alwaysShowAll: Boolean = false,
    coverPin: (ShelfItem) -> CoverPin? = { null },
) {
    val leadingCount = if (leadingCard != null) 1 else 0
    val visibleItems = shelf.items.take((LIBRARY_ROW_MAX_ITEMS - leadingCount).coerceAtLeast(0))
    Column(Modifier.padding(bottom = 26.dp)) {
        SectionHeader(
            title = shelf.title,
            subtitle = shelf.subtitle,
            onShowAll = onShowAll.takeIf { alwaysShowAll || shelf.items.size + leadingCount > LIBRARY_ROW_MAX_ITEMS },
        )
        ShelfRow(
            contentPadding = PaddingValues(horizontal = PAGE_GUTTER),
            horizontalArrangement = Arrangement.spacedBy(LIBRARY_GRID_SPACING),
        ) {
            leadingCard?.let { card -> item(key = "leading") { card() } }
            items(visibleItems) { item ->
                ShelfCard(
                    item = item,
                    onClick = { onItemClick(item) },
                    onLongPress = { onItemLongPress(item) },
                    isPinned = item.browseId != null && item.browseId in pinnedPlaylists,
                    coverPin = coverPin(item),
                )
            }
        }
    }
}

/**
 * Everything a Library shelf's "Show all" opens onto — the same cards, at the
 * same [libraryGrid] width, run down the screen instead of stopping at one row.
 */
@Composable
fun LibraryGridPage(
    shelf: HomeShelf,
    gridState: LazyGridState,
    onItemClick: (ShelfItem) -> Unit,
    onItemLongPress: (ShelfItem) -> Unit,
    contentPadding: PaddingValues,
    modifier: Modifier = Modifier,
    onNewPlaylist: (() -> Unit)? = null,
    /**
     * Set by the redesigned Library on its Playlists and Artists pages: every cover then carries a
     * pin that this toggles, and the pinned cards lead whatever the sort.
     */
    onTogglePin: ((ShelfItem) -> Unit)? = null,
) {
    // Re-read live rather than trusting [shelf] to already be sorted: this page
    // is opened from a snapshot (see `AppRoute.LibraryShowAll`), and a
    // pin toggled from this page's own long-press menu must move the card
    // immediately rather than waiting for the row underneath to be revisited.
    val pinnedPlaylists by AppUi.host.pinnedPlaylists.collectAsStateWithLifecycle()
    val pinnedArtists by AppUi.host.pinnedArtists.collectAsStateWithLifecycle()
    val librarySort by AppUi.host.librarySort.collectAsStateWithLifecycle()
    val pins = if (onTogglePin != null && shelf.title == ARTISTS) pinnedArtists else pinnedPlaylists
    val sortedShelf = if (onTogglePin != null) {
        shelf.sortedForLibrary(librarySort).pinnedFirst(pins)
    } else {
        // Pinning wins over the default order, but an explicit sort is a stronger,
        // more deliberate signal than a pin and is left to reorder the whole grid,
        // pinned cards included.
        shelf.pinnedFirst(pins).sortedForLibrary(librarySort)
    }
    BoxWithConstraints(modifier.fillMaxSize()) {
        val grid = libraryGrid(maxWidth - PAGE_GUTTER * 2)
        LazyVerticalGrid(
            columns = GridCells.Fixed(grid.columns),
            state = gridState,
            contentPadding = contentPadding,
            horizontalArrangement = Arrangement.spacedBy(LIBRARY_GRID_SPACING),
            verticalArrangement = Arrangement.spacedBy(20.dp),
            modifier = Modifier.padding(horizontal = PAGE_GUTTER),
        ) {
            if (onNewPlaylist != null) {
                item(key = "leading") {
                    NewShelfCard(
                        icon = ViolenceIcons.Plus,
                        label = stringResource(Res.string.new_playlist),
                        subtitle = stringResource(Res.string.saved_to_youtube_music),
                        onClick = onNewPlaylist,
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            }
            items(sortedShelf.items, key = { it.browseId ?: it.title }) { item ->
                ShelfCard(
                    item = item,
                    onClick = { onItemClick(item) },
                    onLongPress = { onItemLongPress(item) },
                    modifier = Modifier.fillMaxWidth(),
                    isPinned = onTogglePin == null && item.browseId != null && item.browseId in pins,
                    coverPin = onTogglePin?.let { toggle ->
                        CoverPin(pinned = item.browseId in pins, onToggle = { toggle(item) })
                    },
                )
            }
        }
    }
}

/**
 * Moves whichever of this shelf's cards are in [pinned] to the front, in the
 * order they were pinned, leaving everything else in its existing order behind
 * them.
 *
 * A no-op on a shelf of some other kind: playlist pins and artist pins are kept
 * apart, so neither matches a card on the other's shelf.
 */
private fun HomeShelf.pinnedFirst(pinned: List<String>): HomeShelf {
    if (pinned.isEmpty()) return this
    val byId = items.filter { it.browseId != null }.associateBy { it.browseId }
    val pinnedItems = pinned.mapNotNull { byId[it] }
    if (pinnedItems.isEmpty()) return this
    val pinnedSet = pinnedItems.toSet()
    return copy(items = pinnedItems + items.filter { it !in pinnedSet })
}

/**
 * A card's title is all a Library shelf carries, so [LibrarySort.DEFAULT] is
 * the only option that isn't alphabetical — everything else sorts on it.
 */
private fun HomeShelf.sortedForLibrary(sort: LibrarySort): HomeShelf = when (sort) {
    LibrarySort.DEFAULT -> this
    LibrarySort.DEFAULT_REVERSED -> copy(items = items.asReversed())
    LibrarySort.TITLE_ASC -> copy(items = items.sortedWith(compareBy(String.CASE_INSENSITIVE_ORDER) { it.title }))
    LibrarySort.TITLE_DESC -> copy(
        items = items.sortedWith(compareByDescending(String.CASE_INSENSITIVE_ORDER) { it.title }),
    )
}

/** The library feed whose cards are the account's own — see [PlaylistShelf]. */
private const val PLAYLISTS = YtMusicRepository.PLAYLISTS_SHELF
private const val ARTISTS = YtMusicRepository.ARTISTS_SHELF
private const val SUBSCRIPTIONS = YtMusicRepository.SUBSCRIPTIONS_SHELF
