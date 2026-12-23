package com.music.violence.ui.screens

import com.music.violence.sharedui.resources.*
import org.jetbrains.compose.resources.stringResource
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.pulltorefresh.PullToRefreshState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import com.music.violence.data.model.CARD_ART_PX
import com.music.violence.data.model.MoodGenre
import com.music.violence.data.model.MoodGenreSection
import com.music.violence.data.model.RadioPage
import com.music.violence.data.model.RadioStation
import com.music.violence.data.model.ShelfItem
import com.music.violence.data.model.TopPickMood
import com.music.violence.data.model.UiState
import com.music.violence.data.model.artworkAt
import com.music.violence.ui.components.MessageState
import com.music.violence.ui.components.PAGE_GUTTER
import com.music.violence.ui.components.PullToRefresh
import com.music.violence.ui.components.ShelfRow
import com.music.violence.ui.components.ShimmerBox

/**
 * The Radio tab: the account's mixes, stations for the artists and tracks it
 * has been playing, then the mood and genre stations anyone can start. Every
 * card starts a station where it stands; none of them opens a page.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun RadioScreen(
    state: UiState<RadioPage>,
    /** YouTube Music's mood and genre categories, the same list Explore lays out. */
    categories: UiState<List<MoodGenreSection>>,
    signedIn: Boolean,
    listState: LazyListState,
    /** A station and the name to play it under. */
    onStation: (RadioStation, String) -> Unit,
    onMood: (TopPickMood, String) -> Unit,
    onMoodsShowAll: () -> Unit,
    onGenre: (MoodGenre) -> Unit,
    onSignIn: () -> Unit,
    onRetry: () -> Unit,
    refreshing: Boolean,
    onRefresh: () -> Unit,
    pullState: PullToRefreshState,
    contentPadding: PaddingValues,
    modifier: Modifier = Modifier,
) {
    PullToRefresh(
        refreshing = refreshing,
        onRefresh = onRefresh,
        state = pullState,
        modifier = modifier,
    ) {
        BoxWithConstraints(Modifier.fillMaxSize()) {
            val columns = moodColumns(maxWidth)
            // The moods have a shelf of their own above, so what is left here
            // is the genres.
            val genres = (categories as? UiState.Success)?.data.orEmpty()
                .flatMap(MoodGenreSection::items)
                .filterNot { it.params in MOOD_PARAMS }
                .distinctBy { it.browseId to it.params }
                .chunked(columns)
            LazyColumn(
                state = listState,
                contentPadding = contentPadding,
                modifier = Modifier.fillMaxSize(),
            ) {
                item(key = "title") {
                    Text(
                        text = stringResource(Res.string.radio),
                        style = MaterialTheme.typography.displayLarge,
                        color = MaterialTheme.colorScheme.onBackground,
                        modifier = Modifier.padding(start = PAGE_GUTTER, end = PAGE_GUTTER, top = 8.dp, bottom = 14.dp),
                    )
                }
                if (!signedIn) {
                    item(key = "sign-in") {
                        MessageState(
                            message = stringResource(Res.string.radio_sign_in),
                            actionLabel = stringResource(Res.string.sign_in),
                            onAction = onSignIn,
                        )
                    }
                }
                when (state) {
                    UiState.Loading -> item(key = "loading") { StationSkeleton() }
                    is UiState.Error -> item(key = "error") {
                        MessageState(state.message, actionLabel = stringResource(Res.string.retry), onAction = onRetry)
                    }
                    is UiState.Success -> {
                        val page = state.data
                        if (page.mixes.isNotEmpty()) {
                            item(key = "mixes") {
                                StationShelf(stringResource(Res.string.radio_mixes), page.mixes, MIX_CARD_WIDTH) { station ->
                                    onStation(station, station.title)
                                }
                            }
                        }
                        if (page.artists.isNotEmpty()) {
                            item(key = "artists") { ArtistStationShelf(page.artists, onStation) }
                        }
                        if (page.songs.isNotEmpty()) {
                            item(key = "songs") {
                                StationShelf(stringResource(Res.string.radio_song_stations), page.songs, SONG_CARD_WIDTH) { station ->
                                    onStation(station, station.title)
                                }
                            }
                        }
                    }
                }
                item(key = "moods") { FindYourMoodShelf(onClick = onMood, onShowAll = onMoodsShowAll) }
                if (genres.isNotEmpty()) {
                    item(key = "genres-heading") { SectionHeader(stringResource(Res.string.radio_genre_stations)) }
                    items(genres, key = { row -> row.first().let { "genre|${it.browseId}|${it.params}" } }) { row ->
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(MOOD_SPACING),
                            modifier = Modifier.padding(horizontal = PAGE_GUTTER).padding(bottom = MOOD_SPACING),
                        ) {
                            row.forEach { genre ->
                                MoodGenreSleeve(
                                    item = genre,
                                    modifier = Modifier
                                        .weight(1f)
                                        .aspectRatio(MOOD_CARD_ASPECT)
                                        .clip(MOOD_CARD_SHAPE)
                                        .clickable { onGenre(genre) },
                                )
                            }
                            repeat(columns - row.size) { Spacer(Modifier.weight(1f)) }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun StationShelf(
    title: String,
    stations: List<RadioStation>,
    cardWidth: androidx.compose.ui.unit.Dp,
    onClick: (RadioStation) -> Unit,
) {
    Column(Modifier.padding(bottom = 26.dp)) {
        SectionHeader(title)
        ShelfRow(
            contentPadding = PaddingValues(horizontal = PAGE_GUTTER),
            horizontalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            items(stations, key = { it.watch.playlistId }) { station ->
                ShelfCard(
                    item = ShelfItem(
                        title = station.title,
                        subtitle = station.subtitle,
                        thumbnailUrl = station.imageUrl,
                        videoId = station.watch.videoId,
                        browseId = null,
                    ),
                    onClick = { onClick(station) },
                    modifier = Modifier.width(cardWidth),
                )
            }
        }
    }
}

/** Artists as circles, the way every other artist in the app is drawn. */
@Composable
private fun ArtistStationShelf(stations: List<RadioStation>, onStation: (RadioStation, String) -> Unit) {
    Column(Modifier.padding(bottom = 26.dp)) {
        SectionHeader(stringResource(Res.string.radio_artist_stations))
        ShelfRow(
            contentPadding = PaddingValues(horizontal = PAGE_GUTTER),
            horizontalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            items(stations, key = { it.watch.playlistId }) { station ->
                val label = stringResource(Res.string.radio_artist_label, station.title)
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    modifier = Modifier.width(ARTIST_WIDTH).clickable { onStation(station, label) },
                ) {
                    Box(
                        Modifier
                            .fillMaxWidth()
                            .aspectRatio(1f)
                            .clip(CircleShape)
                            .background(MaterialTheme.colorScheme.surfaceVariant),
                    ) {
                        AsyncImage(
                            model = station.imageUrl.artworkAt(CARD_ART_PX),
                            contentDescription = null,
                            contentScale = ContentScale.Crop,
                            modifier = Modifier.fillMaxSize(),
                        )
                    }
                    Spacer(Modifier.height(10.dp))
                    Text(
                        text = station.title,
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onBackground,
                        textAlign = TextAlign.Center,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
    }
}

@Composable
private fun StationSkeleton() {
    Row(
        horizontalArrangement = Arrangement.spacedBy(14.dp),
        modifier = Modifier.padding(start = PAGE_GUTTER, bottom = 26.dp),
    ) {
        repeat(3) {
            ShimmerBox(Modifier.width(SONG_CARD_WIDTH).aspectRatio(1f), RoundedCornerShape(12.dp))
        }
    }
}

private val MOOD_PARAMS: Set<String> = TopPickMood.entries.mapTo(HashSet()) { it.params }

private val MIX_CARD_WIDTH = 220.dp
private val SONG_CARD_WIDTH = 150.dp
private val ARTIST_WIDTH = 124.dp
