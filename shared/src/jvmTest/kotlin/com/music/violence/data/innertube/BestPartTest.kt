package com.music.violence.data.innertube

import com.music.violence.data.lyrics.LyricLine
import com.music.violence.playback.smart.EnergySample
import com.music.violence.playback.smart.TrackAnalysis
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class BestPartTest {

    @Test
    fun `parseSponsorBlock extracts poi_highlight and music_offtopic`() {
        val raw = Json.parseToJsonElement(
            """
            [
              {
                "videoID": "abc12345678",
                "segments": [
                  { "category": "music_offtopic", "segment": [0.0, 22.5] },
                  { "category": "poi_highlight", "segment": [64.2, 64.2] }
                ]
              }
            ]
            """.trimIndent(),
        ).jsonArray

        val sb = BestPartParser.parseSponsorBlock(raw, "abc12345678")
        assertEquals(64_200L, sb.highlightMs)
        assertEquals(1, sb.offTopicRanges.size)
        assertEquals(0L..22_500L, sb.offTopicRanges.first())

        val lyrics = listOf(
            LyricLine(timeMs = 63_400L, text = "Main chorus starts right here"),
            LyricLine(timeMs = 68_000L, text = "Second line of the hook"),
        )
        val resolved = BestPartParser.resolveBestPart(
            durationMs = 200_000L,
            sponsorBlock = sb,
            lyrics = lyrics,
        )
        assertNotNull(resolved)
        assertEquals(BestPartSource.SPONSORBLOCK, resolved!!.source)
        assertEquals(63_400L, resolved.startMs)
    }

    @Test
    fun `parseHeatMarkers skips intro and snaps rising edge to lyric line`() {
        val payload = Json.parseToJsonElement(
            """
            {
              "frameworkUpdates": {
                "entityBatchUpdate": {
                  "mutations": [
                    {
                      "payload": {
                        "macroMarkersListEntity": {
                          "markersList": {
                            "markers": [
                              { "startMillis": "0", "durationMillis": "10000", "intensityScoreNormalized": 0.99 },
                              { "startMillis": "15000", "durationMillis": "10000", "intensityScoreNormalized": 0.20 },
                              { "startMillis": "45000", "durationMillis": "10000", "intensityScoreNormalized": 0.74 },
                              { "startMillis": "55000", "durationMillis": "10000", "intensityScoreNormalized": 0.96 },
                              { "startMillis": "65000", "durationMillis": "10000", "intensityScoreNormalized": 0.78 },
                              { "startMillis": "75000", "durationMillis": "10000", "intensityScoreNormalized": 0.25 }
                            ]
                          }
                        }
                      }
                    }
                  ]
                }
              }
            }
            """.trimIndent(),
        ).jsonObject

        val lyrics = listOf(
            LyricLine(timeMs = 43_800L, text = "Hook starts here cleanly"),
            LyricLine(timeMs = 52_000L, text = "Next hook line"),
        )
        val best = BestPartParser.parseHeatMarkers(
            root = payload,
            durationMs = 180_000L,
            lyrics = lyrics,
        )
        assertNotNull(best)
        assertEquals(43_800L, best!!.startMs)
        assertTrue(best.endMs >= 55_000L)
    }

    @Test
    fun `parseHeatMarkers returns null when heatmap has no clear peak`() {
        val payload = Json.parseToJsonElement(
            """
            {
              "markers": [
                { "startMillis": "15000", "durationMillis": "10000", "intensityScoreNormalized": 0.22 },
                { "startMillis": "25000", "durationMillis": "10000", "intensityScoreNormalized": 0.31 },
                { "startMillis": "35000", "durationMillis": "10000", "intensityScoreNormalized": 0.40 },
                { "startMillis": "45000", "durationMillis": "10000", "intensityScoreNormalized": 0.28 }
              ]
            }
            """.trimIndent(),
        ).jsonObject

        assertNull(BestPartParser.parseHeatMarkers(payload, durationMs = 120_000L))
    }

    @Test
    fun `fromLyrics finds repeated chorus stanza accurately`() {
        val lyrics = listOf(
            LyricLine(10_000L, "Opening verse line one"),
            LyricLine(16_000L, "Opening verse line two"),
            LyricLine(24_000L, "Pre chorus build up"),
            LyricLine(52_000L, "Such keh raha hai deewana"),
            LyricLine(57_000L, "Dil dil na kisi se lagana"),
            LyricLine(62_000L, "Jhoote hain yaar ke vaade saare"),
            LyricLine(90_000L, "Second verse unique line"),
            LyricLine(96_000L, "Another unique verse line"),
            LyricLine(130_000L, "Such keh raha hai deewana"),
            LyricLine(135_000L, "Dil dil na kisi se lagana"),
            LyricLine(140_000L, "Jhoote hain yaar ke vaade saare"),
        )

        val best = BestPartParser.fromLyrics(lyrics, durationMs = 210_000L)
        assertNotNull(best)
        assertEquals(BestPartSource.LYRICS_CHORUS, best!!.source)
        assertEquals(52_000L, best.startMs)
    }

    @Test
    fun `fromEnergyCurve picks high energy chorus window and snaps to phrase`() {
        val curve = (0..110 step 2).map { sec ->
            val energy = when {
                sec in 48..66 -> 0.92
                else -> 0.25
            }
            EnergySample(time = sec.toDouble(), energy = energy)
        }
        val analysis = TrackAnalysis(
            status = TrackAnalysis.STATUS_READY,
            duration = 120.0,
            energyCurve = curve,
            phraseBoundaries = listOf(16.0, 47.0, 80.0),
        )

        val best = BestPartParser.fromEnergyCurve(analysis)
        assertNotNull(best)
        assertEquals(47_000L, best!!.startMs)
    }
}
