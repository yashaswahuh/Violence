package com.music.violence.data.stats

import com.music.violence.data.model.Song
import org.junit.Assert.assertEquals
import org.junit.Test

class SmartPlaylistsTest {

    private fun song(id: String) = Song(
        videoId = id,
        title = "Title $id",
        artist = "Artist",
        thumbnailUrl = null,
        durationText = "3:20",
    )

    private fun summary(period: ReplayPeriod, rows: List<RankedSong>) = ReplaySummary(
        period = period,
        label = period.name,
        totalMs = rows.sumOf { it.ms },
        totalPlays = rows.sumOf { it.plays },
        songs = rows,
        artists = emptyList(),
        albums = emptyList(),
        genres = emptyList(),
        hourOfDay = List(24) { 0L },
        busiestDay = null,
        busiestDayMs = 0L,
        distinctSongs = rows.size,
        distinctArtists = 1,
        distinctAlbums = 1,
        since = null,
    )

    @Test
    fun `builds on repeat and forgotten favorites from local replay summaries`() {
        val allTime = summary(
            ReplayPeriod.ALL_TIME,
            listOf(
                RankedSong(song("recentHit"), ms = 600_000L, plays = 8),
                RankedSong(song("oldFav"), ms = 900_000L, plays = 6),
                RankedSong(song("oneOff"), ms = 180_000L, plays = 1),
            ),
        )
        val thisMonth = summary(
            ReplayPeriod.THIS_MONTH,
            listOf(
                RankedSong(song("recentHit"), ms = 400_000L, plays = 5),
            ),
        )

        val onRepeat = SmartPlaylists.buildFromSummaries(SmartPlaylists.BROWSE_ON_REPEAT, allTime, thisMonth)
        assertEquals(listOf("recentHit"), onRepeat.map { it.videoId })

        val forgotten = SmartPlaylists.buildFromSummaries(SmartPlaylists.BROWSE_FORGOTTEN, allTime, thisMonth)
        assertEquals(listOf("oldFav"), forgotten.map { it.videoId })

        val deepCuts = SmartPlaylists.buildFromSummaries(SmartPlaylists.BROWSE_DEEP_CUTS, allTime, thisMonth)
        assertEquals(listOf("oldFav", "recentHit", "oneOff"), deepCuts.map { it.videoId })
    }
}
