package com.music.violence.ui.screens

import com.music.violence.ui.eglass.AppToast
import android.content.Context
import android.widget.Toast
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.lazy.grid.LazyGridState
import com.music.violence.ui.eglass.DropdownMenu
import com.music.violence.ui.eglass.DropdownMenuItem
import com.music.violence.ui.eglass.GlassMenu
import com.music.violence.ui.eglass.GlassMenuEntry
import com.music.violence.ui.eglass.enhancedGlass
import androidx.compose.material3.Icon
import com.music.violence.ui.eglass.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.music.violence.R
import com.music.violence.data.YtMusicRepository
import com.music.violence.data.model.BrowseType
import com.music.violence.data.model.HomeShelf
import com.music.violence.data.model.LibraryPage
import com.music.violence.data.model.ShelfItem
import com.music.violence.data.model.UiState
import com.music.violence.data.settings.AppSettings
import com.music.violence.ui.MainViewModel
import com.music.violence.ui.components.BrowseTarget
import com.music.violence.ui.icons.ViolenceIcons

// The phone's half of the redesigned Library: which layout is on, what can be pinned, and the
// pieces of it the app puts around the shared page. Kept out of MainActivity, whose root composable
// is as large as one method is allowed to be.

/** The redesigned Library as the app sees it. */
@Immutable
class PhoneLibrary(
    /** The layout the shared page is to draw, or null while the redesign is switched off. */
    val redesign: LibraryRedesign?,
    private val libraryState: UiState<LibraryPage>,
) {
    val redesigned: Boolean get() = redesign != null

    private fun shelf(title: String): HomeShelf? =
        (libraryState as? UiState.Success)?.data?.shelves?.firstOrNull { it.title == title }

    /** Whether [browseId] is a card on the redesigned Library's Artists shelf, and so can be pinned as an artist. */
    fun isArtistCard(browseId: String?): Boolean = redesigned && browseId != null &&
        shelf(YtMusicRepository.ARTISTS_SHELF)?.items?.any { it.browseId == browseId } == true

    /**
     * Holding a card on the Library or one of its "Show all" grids: [otherwise], except that on the
     * redesign an artist's card that [otherwise] would ignore gets a menu too, if only to pin it.
     */
    @Composable
    fun rememberLongPress(openMenu: (BrowseTarget) -> Unit, otherwise: (ShelfItem) -> Unit): (ShelfItem) -> Unit =
        remember(this, openMenu, otherwise) {
            { item ->
                val id = item.browseId
                if (id != null && isArtistCard(id) && MainViewModel.browseTypeOf(id) == BrowseType.ARTIST) {
                    openMenu(
                        BrowseTarget(
                            browseId = id,
                            title = item.title,
                            subtitle = item.subtitle,
                            thumbnailUrl = item.thumbnailUrl,
                            type = BrowseType.ARTIST,
                        ),
                    )
                } else {
                    otherwise(item)
                }
            }
        }

    /**
     * The shelf a "Show all" page draws. The redesign's pin pages read theirs as it is now, so that
     * a playlist made from the "+" above one is there at once; every other page keeps [opened].
     */
    fun showAllShelf(opened: HomeShelf): HomeShelf =
        if (isPinPage(opened)) shelf(opened.title) ?: opened else opened

    fun isPinPage(shelf: HomeShelf): Boolean = redesigned &&
        (shelf.title == YtMusicRepository.PLAYLISTS_SHELF || shelf.title == YtMusicRepository.ARTISTS_SHELF)
}

@Composable
fun rememberPhoneLibrary(libraryState: UiState<LibraryPage>): PhoneLibrary {
    val on by AppSettings.newLibrary.collectAsStateWithLifecycle()
    val showSubscriptions by AppSettings.showLibrarySubscriptions.collectAsStateWithLifecycle()
    return remember(on, showSubscriptions, libraryState) {
        PhoneLibrary(LibraryRedesign(showSubscriptions).takeIf { on }, libraryState)
    }
}

/** Pins or unpins a playlist or an artist; past the cap it says so and changes nothing. */
fun toggleLibraryPin(context: Context, browseId: String, artist: Boolean) {
    val pins = if (artist) AppSettings.pinnedArtists.value else AppSettings.pinnedPlaylists.value
    val wasPinned = browseId in pins
    val nowPinned = if (artist) {
        AppSettings.togglePinnedArtist(browseId)
    } else {
        AppSettings.togglePinnedPlaylist(browseId)
    }
    if (!nowPinned && !wasPinned) {
        val message = if (artist) {
            context.getString(R.string.pinned_artist_limit, AppSettings.MAX_PINNED_ARTISTS)
        } else {
            context.getString(R.string.pinned_playlist_limit, AppSettings.MAX_PINNED_PLAYLISTS)
        }
        AppToast.show(context, message, Toast.LENGTH_SHORT)
    }
}

/** A Library shelf's "Show all" grid, in whichever layout is on. */
@Composable
fun PhoneLibraryShowAll(
    library: PhoneLibrary,
    opened: HomeShelf,
    gridState: LazyGridState,
    onItemClick: (ShelfItem) -> Unit,
    onItemLongPress: (ShelfItem) -> Unit,
    onNewPlaylist: () -> Unit,
    contentPadding: PaddingValues,
) {
    val context = LocalContext.current
    val shelf = library.showAllShelf(opened)
    LibraryGridPage(
        shelf = shelf,
        gridState = gridState,
        onItemClick = onItemClick,
        onItemLongPress = onItemLongPress,
        // Only the Playlists shelf can grow one — see [PlaylistShelf]. The redesign has its "+"
        // in the top bar instead.
        onNewPlaylist = onNewPlaylist.takeIf {
            !library.redesigned && shelf.title == YtMusicRepository.PLAYLISTS_SHELF
        },
        onTogglePin = if (library.isPinPage(shelf)) {
            { item ->
                item.browseId?.let {
                    toggleLibraryPin(context, it, artist = shelf.title == YtMusicRepository.ARTISTS_SHELF)
                }
            }
        } else {
            null
        },
        contentPadding = contentPadding,
    )
}

/** The redesigned Library's one way to add a playlist, made or imported: a "+" in the top bar. */
@Composable
fun LibraryAddButton(onNewPlaylist: () -> Unit, onImport: () -> Unit) {
    if (enhancedGlass()) {
        val newTitle = stringResource(R.string.new_playlist)
        val importTitle = stringResource(R.string.import_spotify)
        GlassMenu(
            entries = listOf(
                GlassMenuEntry(
                    label = newTitle,
                    icon = { Icon(ViolenceIcons.Plus, contentDescription = null) },
                    onClick = onNewPlaylist,
                ),
                GlassMenuEntry(
                    label = importTitle,
                    icon = { Icon(ViolenceIcons.Download, contentDescription = null) },
                    onClick = onImport,
                ),
            ),
            trigger = { open ->
                IconButton(onClick = open) {
                    Icon(
                        ViolenceIcons.Plus,
                        contentDescription = stringResource(R.string.add_playlist),
                        tint = MaterialTheme.colorScheme.onSurface,
                    )
                }
            },
        )
        return
    }
    var open by remember { mutableStateOf(false) }
    Box {
        IconButton(onClick = { open = true }) {
            Icon(
                ViolenceIcons.Plus,
                contentDescription = stringResource(R.string.add_playlist),
                tint = MaterialTheme.colorScheme.onSurface,
            )
        }
        DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            DropdownMenuItem(
                text = { Text(stringResource(R.string.new_playlist)) },
                leadingIcon = { Icon(ViolenceIcons.Plus, contentDescription = null) },
                onClick = {
                    open = false
                    onNewPlaylist()
                },
            )
            DropdownMenuItem(
                text = {
                    Column {
                        Text(stringResource(R.string.import_spotify))
                        Text(
                            stringResource(R.string.import_spotify_subtitle),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                },
                leadingIcon = { Icon(ViolenceIcons.Download, contentDescription = null) },
                onClick = {
                    open = false
                    onImport()
                },
            )
        }
    }
}
