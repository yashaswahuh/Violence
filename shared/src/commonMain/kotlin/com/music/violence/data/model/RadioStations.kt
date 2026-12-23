package com.music.violence.data.model

/** One station on the Radio tab: a YouTube Music watch queue with a name and a picture. */
data class RadioStation(
    val title: String,
    val subtitle: String,
    val imageUrl: String?,
    /** The queue a tap starts. */
    val watch: WatchTarget,
)

/**
 * The listener's own part of the Radio tab. The mood and genre stations under
 * it need nothing from the account, so they are not listed here.
 */
data class RadioPage(
    /** The account's mixes — My Supermix, Discover Mix and the rest. Signed in only. */
    val mixes: List<RadioStation> = emptyList(),
    /** An artist's Mix, for the artists the listener plays most. */
    val artists: List<RadioStation> = emptyList(),
    /** A station seeded from a track played recently. */
    val songs: List<RadioStation> = emptyList(),
) {
    val isEmpty: Boolean get() = mixes.isEmpty() && artists.isEmpty() && songs.isEmpty()
}
