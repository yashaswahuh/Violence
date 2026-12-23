package com.music.violence.data

import com.music.violence.data.model.RadioPage
import com.music.violence.data.model.RadioStation
import com.music.violence.data.model.ShelfItem
import com.music.violence.data.model.Song
import com.music.violence.data.model.WatchTarget
import com.music.violence.data.model.normalizedArtistName
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit

/**
 * Builds the Radio tab out of YouTube Music's own stations:
 *  - the account's mixes, off its Mixed for you page (one request);
 *  - an artist's Mix for each of the listener's top artists (one request an
 *    artist, for the page whose header carries the button);
 *  - a track radio for recent plays, which costs nothing until tapped.
 *
 * Signed out there is no history and there are no mixes, so this app's own
 * listening chart stands in. Queues are fetched only when a station is tapped.
 */
object RadioStations {

    private const val ARTISTS = 10
    private const val SONGS = 12
    private const val ARTIST_PAGES_AT_ONCE = 4

    /** Fails only when the account has mixes or artists to show and every request for them failed. */
    suspend fun build(local: TopPicks.LocalTaste): Result<RadioPage> = coroutineScope {
        val historyAsync = async { YtMusicRepository.recentHistory() }
        val mixesAsync = async { YtMusicRepository.mixedForYou() }

        val historyResult = historyAsync.await()
        val history = historyResult.getOrNull().orEmpty()
        val ranked = TopPicks.rankArtists(history, local.artists).take(ARTISTS)
        val limiter = Semaphore(ARTIST_PAGES_AT_ONCE)
        val pages = ranked.map { artist ->
            async { artist to limiter.withPermit { YtMusicRepository.artistLanding(artist.browseId!!) } }
        }.awaitAll()
        val artists = pages.mapNotNull { (ref, result) ->
            val page = result.getOrNull() ?: return@mapNotNull null
            val radio = page.radio ?: return@mapNotNull null
            val name = page.name ?: ref.name
            RadioStation(title = name, subtitle = "", imageUrl = page.thumbnailUrl, watch = radio)
        }.distinctBy { it.watch.playlistId }

        val mixesResult = mixesAsync.await()
        val result = RadioPage(
            mixes = mixStations(mixesResult.getOrNull().orEmpty()),
            artists = artists,
            songs = songStations(history + local.songs, SONGS),
        )
        val failure = mixesResult.exceptionOrNull() ?: historyResult.exceptionOrNull()
            ?: pages.firstNotNullOfOrNull { it.second.exceptionOrNull() }
        if (result.isEmpty && failure != null) Result.failure(failure) else Result.success(result)
    }
}

/**
 * The track stations offered from [recent] plays, newest first: one a track,
 * and one an artist so a binge on a single album doesn't fill the whole row.
 */
internal fun songStations(recent: List<Song>, limit: Int): List<RadioStation> =
    recent.asSequence()
        // A radio is seeded by a YouTube id; a file on the device has none.
        .filter { it.videoId.isNotBlank() && it.localUri == null }
        .distinctBy { it.videoId }
        .distinctBy { normalizedArtistName(it.artist).ifEmpty { it.videoId } }
        .take(limit)
        .map { song ->
            RadioStation(
                title = song.title,
                subtitle = song.artist,
                imageUrl = song.thumbnailUrl,
                watch = WatchTarget(playlistId = "RDAMVM${song.videoId}", videoId = song.videoId),
            )
        }
        .toList()

/** The stations among a Mixed for you page's cards: the ones backed by a generated (`RD…`) playlist. */
internal fun mixStations(cards: List<ShelfItem>): List<RadioStation> =
    cards.mapNotNull { card ->
        val playlistId = card.browseId?.removePrefix("VL")?.takeIf { it.startsWith("RD") }
            ?: return@mapNotNull null
        RadioStation(card.title, card.subtitle, card.thumbnailUrl, WatchTarget(playlistId = playlistId))
    }.distinctBy { it.watch.playlistId }
