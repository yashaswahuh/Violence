package com.music.violence.data

import com.music.violence.data.model.ShelfItem
import com.music.violence.data.model.Song
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class RadioStationsTest {

    private fun song(id: String, artist: String, localUri: String? = null) =
        Song(videoId = id, title = "title $id", artist = artist, thumbnailUrl = null, localUri = localUri)

    private fun card(browseId: String?, title: String = "mix") =
        ShelfItem(title = title, subtitle = "", thumbnailUrl = null, videoId = null, browseId = browseId)

    @Test
    fun aTrackStationIsThatTracksRadio() {
        val station = songStations(listOf(song("abc", "A")), limit = 5).single()
        assertEquals("RDAMVMabc", station.watch.playlistId)
        assertEquals("abc", station.watch.videoId)
        assertEquals("title abc", station.title)
        assertEquals("A", station.subtitle)
    }

    @Test
    fun oneStationAnArtistNewestFirst() {
        val recent = listOf(song("1", "A"), song("2", "A"), song("3", "B"), song("1", "A"), song("4", "C"))
        assertEquals(listOf("1", "3", "4"), songStations(recent, limit = 5).map { it.watch.videoId })
        assertEquals(listOf("1", "3"), songStations(recent, limit = 2).map { it.watch.videoId })
    }

    @Test
    fun filesOnTheDeviceSeedNoStation() {
        val recent = listOf(song("local", "A", localUri = "file:///a.mp3"), song("", "B"), song("2", "C"))
        assertEquals(listOf("2"), songStations(recent, limit = 5).map { it.watch.videoId })
    }

    @Test
    fun onlyGeneratedPlaylistsAreMixes() {
        val stations = mixStations(
            listOf(card("VLRDTMAK5uy_one"), card("MPREb_album"), card(null), card("UCartist"), card("VLRDTMAK5uy_one")),
        )
        assertEquals(listOf("RDTMAK5uy_one"), stations.map { it.watch.playlistId })
        assertNull(stations.single().watch.videoId)
    }
}
