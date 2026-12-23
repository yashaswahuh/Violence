package com.music.violence.desktop

import com.music.violence.data.model.Song
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class DesktopV099FeaturesTest {

    private fun song(id: String) = Song(
        videoId = id,
        title = "Track $id",
        artist = "Artist $id",
        thumbnailUrl = null,
        fromAutoplay = false,
    )

    @Test
    fun `smart playlists build on repeat, forgotten favorites, and deep cuts`() {
        val s1 = song("a")
        val s2 = song("b")
        val s3 = song("c")
        val s4 = song("d")

        val thisMonth = DesktopReplaySummary(
            period = DesktopReplayPeriod.THIS_MONTH,
            songs = listOf(
                DesktopReplayEntry(s1, listenedMs = 200_000L, plays = 5),
                DesktopReplayEntry(s2, listenedMs = 100_000L, plays = 2),
            ),
        )
        val allTime = DesktopReplaySummary(
            period = DesktopReplayPeriod.ALL_TIME,
            songs = listOf(
                DesktopReplayEntry(s1, listenedMs = 500_000L, plays = 8),
                DesktopReplayEntry(s2, listenedMs = 100_000L, plays = 2),
                DesktopReplayEntry(s3, listenedMs = 300_000L, plays = 4),
                DesktopReplayEntry(s4, listenedMs = 900_000L, plays = 2),
            ),
        )

        assertEquals(
            listOf("a", "b"),
            DesktopSmartPlaylists.buildFromSummaries(DesktopSmartPlaylists.BROWSE_ON_REPEAT, allTime, thisMonth).map { it.videoId },
        )
        // Forgotten Favorites requires >= 3 plays all-time and absent from thisMonth.
        assertEquals(
            listOf("c"),
            DesktopSmartPlaylists.buildFromSummaries(DesktopSmartPlaylists.BROWSE_FORGOTTEN, allTime, thisMonth).map { it.videoId },
        )
        // Deep Cuts sorts all-time by listenedMs descending.
        assertEquals(
            listOf("d", "a", "c", "b"),
            DesktopSmartPlaylists.buildFromSummaries(DesktopSmartPlaylists.BROWSE_DEEP_CUTS, allTime, thisMonth).map { it.videoId },
        )
    }

    @Test
    fun `device audio profiles save, apply, and remove per output device`() {
        val device = "Test-DAC-${System.nanoTime()}"
        val prevAutoEq = DesktopEqualizerSettings.autoEqEnabled.value
        val prevModel = DesktopEqualizerSettings.autoEqModel.value
        val prevSource = DesktopEqualizerSettings.autoEqSource.value
        val prevCustom = DesktopEqualizerSettings.autoEqCustom.value
        val prevCrossfeed = DesktopEqualizerSettings.crossfeedEnabled.value
        val prevPreset = DesktopEqualizerSettings.crossfeedPreset.value
        try {
            assertFalse(DesktopDeviceAudioProfiles.isSaveableDevice(null))
            assertFalse(DesktopDeviceAudioProfiles.isSaveableDevice("System default"))
            assertTrue(DesktopDeviceAudioProfiles.isSaveableDevice(device))

            DesktopEqualizerSettings.setAutoEqEnabled(true)
            DesktopEqualizerSettings.setAutoEqProfile("HD 600", "oratory1990")
            DesktopEqualizerSettings.setAutoEqCustom("")
            DesktopEqualizerSettings.setCrossfeedEnabled(true)
            DesktopEqualizerSettings.setCrossfeedPreset("jan_meier")

            DesktopDeviceAudioProfiles.saveForDevice(device)
            assertTrue(DesktopDeviceAudioProfiles.hasProfile(device))

            DesktopEqualizerSettings.setAutoEqEnabled(false)
            DesktopEqualizerSettings.setAutoEqProfile("", "")
            DesktopEqualizerSettings.setCrossfeedEnabled(false)
            DesktopEqualizerSettings.setCrossfeedPreset("natural")

            assertTrue(DesktopDeviceAudioProfiles.applyForDevice(device))
            assertTrue(DesktopEqualizerSettings.autoEqEnabled.value)
            assertEquals("HD 600", DesktopEqualizerSettings.autoEqModel.value)
            assertEquals("oratory1990", DesktopEqualizerSettings.autoEqSource.value)
            assertTrue(DesktopEqualizerSettings.crossfeedEnabled.value)
            assertEquals("jan_meier", DesktopEqualizerSettings.crossfeedPreset.value)

            DesktopDeviceAudioProfiles.removeForDevice(device)
            assertFalse(DesktopDeviceAudioProfiles.hasProfile(device))
        } finally {
            DesktopDeviceAudioProfiles.removeForDevice(device)
            DesktopEqualizerSettings.setAutoEqEnabled(prevAutoEq)
            DesktopEqualizerSettings.setAutoEqProfile(prevModel, prevSource)
            DesktopEqualizerSettings.setAutoEqCustom(prevCustom)
            DesktopEqualizerSettings.setCrossfeedEnabled(prevCrossfeed)
            DesktopEqualizerSettings.setCrossfeedPreset(prevPreset)
        }
    }
}
