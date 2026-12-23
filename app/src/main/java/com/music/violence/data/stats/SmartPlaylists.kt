package com.music.violence.data.stats

import com.music.violence.data.model.Song

/**
 * On-device Smart Playlists generated from [ListeningStats] history without network calls.
 */
object SmartPlaylists {
    const val BROWSE_ON_REPEAT = "smart:on_repeat"
    const val BROWSE_FORGOTTEN = "smart:forgotten"
    const val BROWSE_DEEP_CUTS = "smart:deep_cuts"

    fun isSmartPlaylist(browseId: String): Boolean =
        browseId == BROWSE_ON_REPEAT || browseId == BROWSE_FORGOTTEN || browseId == BROWSE_DEEP_CUTS

    fun titleFor(browseId: String): String = when (browseId) {
        BROWSE_ON_REPEAT -> "On Repeat"
        BROWSE_FORGOTTEN -> "Forgotten Favorites"
        BROWSE_DEEP_CUTS -> "Deep Cuts"
        else -> ""
    }

    fun subtitleFor(browseId: String): String = when (browseId) {
        BROWSE_ON_REPEAT -> "Your top tracks this month"
        BROWSE_FORGOTTEN -> "Favorites you haven't played lately"
        BROWSE_DEEP_CUTS -> "Most listening time overall"
        else -> ""
    }

    suspend fun songsFor(browseId: String): List<Song> {
        val allTime = ListeningStats.summary(ReplayPeriod.ALL_TIME)
        val thisMonth = ListeningStats.summary(ReplayPeriod.THIS_MONTH)
        return buildFromSummaries(browseId, allTime, thisMonth)
    }

    internal fun buildFromSummaries(
        browseId: String,
        allTime: ReplaySummary,
        thisMonth: ReplaySummary,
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
                .sortedByDescending { it.ms }
                .take(LIMIT)
                .map { it.song }
        }
        else -> emptyList()
    }

    private const val LIMIT = 25
}
