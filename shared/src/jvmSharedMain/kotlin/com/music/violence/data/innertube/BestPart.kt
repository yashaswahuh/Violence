package com.music.violence.data.innertube

import com.music.violence.data.lyrics.LyricLine
import com.music.violence.playback.smart.TrackAnalysis
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.longOrNull
import kotlin.math.abs

/** Highlighted chorus / most-replayed segment of a track, in milliseconds. */
data class BestPart(
    val startMs: Long,
    val endMs: Long,
    val peakFraction: Float,
    val source: BestPartSource = BestPartSource.HEATMAP,
)

enum class BestPartSource {
    SPONSORBLOCK,
    HEATMAP,
    LYRICS_CHORUS,
    ENERGY,
}

data class SponsorBlockSignals(
    val highlightMs: Long?,
    val offTopicRanges: List<LongRange>,
)

/**
 * Multi-signal Best Part detector combining:
 * 1. SponsorBlock `poi_highlight` (crowd-sourced human highlight timestamps) + `music_offtopic` filter.
 * 2. Smoothed YouTube Most Replayed heatmap with prominence scoring, rising-edge onset, and lyric snapping.
 * 3. Synced lyrics repeated-chorus / `[Chorus]` tag detector (works offline & on all sources).
 * 4. Offline `TrackAnalysis` energy-curve fallback.
 */
object BestPartParser {

    private data class HeatMarker(
        val startMs: Long,
        val durationMs: Long,
        val score: Float,
    )

    internal fun parseSponsorBlock(array: JsonArray, videoId: String): SponsorBlockSignals {
        var highlightMs: Long? = null
        val offTopic = mutableListOf<LongRange>()
        for (entry in array) {
            val obj = entry as? JsonObject ?: continue
            if (obj["videoID"]?.jsonPrimitive?.contentOrNull != videoId) continue
            val segments = obj["segments"] as? JsonArray ?: continue
            for (segEl in segments) {
                val seg = segEl as? JsonObject ?: continue
                val category = seg["category"]?.jsonPrimitive?.contentOrNull ?: continue
                val times = seg["segment"] as? JsonArray ?: continue
                if (times.size < 2) continue
                val startSec = times[0].jsonPrimitive.doubleOrNull ?: continue
                val endSec = times[1].jsonPrimitive.doubleOrNull ?: continue
                val startMs = (startSec * 1000.0).toLong().coerceAtLeast(0L)
                val endMs = (endSec * 1000.0).toLong().coerceAtLeast(startMs)
                when (category) {
                    "poi_highlight" -> if (highlightMs == null) highlightMs = startMs
                    "music_offtopic" -> if (endMs > startMs) offTopic.add(startMs..endMs)
                }
            }
        }
        return SponsorBlockSignals(highlightMs = highlightMs, offTopicRanges = offTopic)
    }

    /** Combines SponsorBlock, YouTube heatmap, and synced lyrics into the highest-confidence Best Part. */
    fun resolveBestPart(
        durationMs: Long,
        sponsorBlock: SponsorBlockSignals? = null,
        heatmapRoot: JsonObject? = null,
        lyrics: List<LyricLine>? = null,
    ): BestPart? {
        val validLyrics = lyrics?.filter { !it.isGap && it.timeMs > 0L }.orEmpty()
        val offTopic = sponsorBlock?.offTopicRanges.orEmpty()

        // Tier 1: Human-voted SponsorBlock highlight, optionally snapped to lyric line start.
        sponsorBlock?.highlightMs?.let { rawMs ->
            val totalMs = durationMs.coerceAtLeast(rawMs + DEFAULT_SPAN_MS)
            val snapped = snapToLyricLine(rawMs, validLyrics, maxDeltaMs = 2_500L)
            val endMs = (snapped + DEFAULT_SPAN_MS).coerceAtMost(totalMs)
            return BestPart(
                startMs = snapped,
                endMs = endMs,
                peakFraction = (snapped.toFloat() / totalMs.toFloat()).coerceIn(0.05f, 0.95f),
                source = BestPartSource.SPONSORBLOCK,
            )
        }

        val chorusCandidate = fromLyrics(validLyrics, durationMs)

        // Tier 2: Smoothed YouTube Most Replayed heatmap with prominence, rising-edge onset, and chorus/lyric fusion.
        heatmapRoot?.let { root ->
            parseHeatMarkers(
                root = root,
                durationMs = durationMs,
                offTopicRanges = offTopic,
                lyrics = validLyrics,
                chorusHint = chorusCandidate,
            )?.let { return it }
        }

        // Tier 3: Synced lyrics repeated-chorus detector (works on local tracks, JioSaavn, and tracks without heatmaps).
        return chorusCandidate
    }

    fun parseHeatMarkers(
        root: JsonObject,
        durationMs: Long,
        offTopicRanges: List<LongRange> = emptyList(),
        lyrics: List<LyricLine> = emptyList(),
        chorusHint: BestPart? = null,
    ): BestPart? {
        val raw = mutableListOf<HeatMarker>()
        collectMarkers(root, raw)
        if (raw.size < 4) return null

        val markers = raw.sortedBy { it.startMs }
        val lastEnd = markers.maxOf { it.startMs + it.durationMs }
        val totalMs = if (durationMs > 0L) durationMs else maxOf(lastEnd, 1L)

        // 3-point Gaussian smoothing [0.25, 0.5, 0.25] removes single-bucket scrub noise.
        val smoothed = FloatArray(markers.size) { i ->
            val prev = markers[maxOf(0, i - 1)].score
            val cur = markers[i].score
            val next = markers[minOf(markers.lastIndex, i + 1)].score
            prev * 0.25f + cur * 0.50f + next * 0.25f
        }

        val introEnd = minOf(INTRO_GUARD_MS, (totalMs * INTRO_FRACTION).toLong())
        val outroStart = (totalMs * OUTRO_FRACTION).toLong()

        var bestIdx = -1
        var bestCombined = -1f
        for (i in markers.indices) {
            val m = markers[i]
            if (m.startMs < introEnd || m.startMs > outroStart) continue
            if (offTopicRanges.any { m.startMs in it }) continue
            val s = smoothed[i]
            if (s < MIN_PEAK_SCORE) continue

            // Prominence above local neighborhood floor distinguishes real chorus spikes from flat curves.
            val lo = maxOf(0, i - 5)
            val hi = minOf(markers.lastIndex, i + 5)
            var localMin = s
            for (k in lo..hi) {
                if (smoothed[k] < localMin) localMin = smoothed[k]
            }
            val prominence = (s - localMin).coerceAtLeast(0f)

            // Boost peaks corroborated by the repeated lyric chorus window.
            val chorusBonus = if (chorusHint != null && m.startMs in (chorusHint.startMs - 5_000L)..(chorusHint.endMs + 5_000L)) {
                0.20f
            } else {
                0f
            }
            val combined = s * 0.65f + prominence * 0.65f + chorusBonus
            if (combined > bestCombined) {
                bestCombined = combined
                bestIdx = i
            }
        }
        if (bestIdx < 0) return null

        // Walk backward to the rising edge (where replay actually begins, not mid-hook).
        val peakScore = smoothed[bestIdx]
        val onsetThreshold = peakScore * ONSET_THRESHOLD_RATIO
        var left = bestIdx
        while (left > 0 && smoothed[left - 1] >= onsetThreshold) {
            val leadInMs = markers[bestIdx].startMs - markers[left - 1].startMs
            if (leadInMs > MAX_LEAD_IN_MS) break
            if (markers[left - 1].startMs < introEnd) break
            left--
        }

        // Expand forward across the chorus plateau.
        var right = bestIdx
        while (right + 1 < markers.size && smoothed[right + 1] >= onsetThreshold) {
            val nextEnd = markers[right + 1].startMs + markers[right + 1].durationMs
            if (nextEnd - markers[left].startMs > MAX_SPAN_MS) break
            right++
        }

        val rawStartMs = markers[left].startMs.coerceAtLeast(0L)
        val snappedStartMs = snapToLyricLine(rawStartMs, lyrics, maxDeltaMs = 4_500L)
        val rawEndMs = markers[right].startMs + markers[right].durationMs
        val endMs = maxOf(rawEndMs, snappedStartMs + 12_000L).coerceIn(snappedStartMs + 1_000L, totalMs)
        val peakFraction = (snappedStartMs.toFloat() / totalMs.toFloat()).coerceIn(0.05f, 0.95f)
        return BestPart(
            startMs = snappedStartMs,
            endMs = endMs,
            peakFraction = peakFraction,
            source = BestPartSource.HEATMAP,
        )
    }

    /**
     * Detects the main chorus from synced lyrics using either explicit `[Chorus]`/`[Hook]` markers
     * or repeated multi-line stanza self-similarity.
     */
    fun fromLyrics(lyrics: List<LyricLine>, durationMs: Long): BestPart? {
        val singing = lyrics.filter { !it.isGap && it.timeMs > 0L }
        if (singing.size < 6) return null
        val totalMs = if (durationMs > 0L) durationMs else (singing.last().timeMs + 10_000L)
        val introEnd = minOf(INTRO_GUARD_MS, (totalMs * 0.10).toLong())
        val outroStart = (totalMs * 0.88).toLong()

        // 1. Explicit section header like "[Chorus]" or "[Hook]".
        for (i in singing.indices) {
            val trimmed = singing[i].text.trim()
            if (CHORUS_TAG_REGEX.matches(trimmed) && i + 1 < singing.size) {
                val target = singing[i + 1]
                if (target.timeMs in introEnd..outroStart) {
                    val endMs = (target.timeMs + DEFAULT_SPAN_MS).coerceAtMost(totalMs)
                    return BestPart(
                        startMs = target.timeMs,
                        endMs = endMs,
                        peakFraction = (target.timeMs.toFloat() / totalMs.toFloat()).coerceIn(0.05f, 0.95f),
                        source = BestPartSource.LYRICS_CHORUS,
                    )
                }
            }
        }

        // 2. Repeated stanza detection: choruses repeat 2+ times across the track.
        val normalized = singing.map { normalizeLyric(it.text) }
        val counts = HashMap<String, Int>()
        for (line in normalized) {
            if (line.length >= 4) {
                counts[line] = (counts[line] ?: 0) + 1
            }
        }
        if (counts.values.none { it >= 2 }) return null

        var bestStartIdx = -1
        var bestScore = 0.0
        val windowSize = 3
        for (i in 0..singing.size - windowSize) {
            val startMs = singing[i].timeMs
            if (startMs < introEnd || startMs > outroStart) continue
            if ((counts[normalized[i]] ?: 0) < 2) continue

            var repeatedLines = 0
            var totalRepeats = 0
            for (k in 0 until windowSize) {
                val c = counts[normalized[i + k]] ?: 0
                if (c >= 2) {
                    repeatedLines++
                    totalRepeats += c
                }
            }
            if (repeatedLines < 2) continue

            // Prefer the first full chorus (typically 18%–55% into the track) over late outro repeats.
            val frac = startMs.toDouble() / totalMs.toDouble()
            val positionWeight = when {
                frac in 0.18..0.55 -> 1.25
                frac < 0.18 -> 0.85
                else -> 0.95
            }
            val score = (repeatedLines * 3.0 + totalRepeats) * positionWeight
            if (score > bestScore) {
                bestScore = score
                bestStartIdx = i
            }
        }
        if (bestStartIdx < 0) return null

        val startMs = singing[bestStartIdx].timeMs
        val endIdx = minOf(singing.lastIndex, bestStartIdx + 5)
        val endMs = maxOf(singing[endIdx].timeMs, startMs + 14_000L).coerceAtMost(totalMs)
        return BestPart(
            startMs = startMs,
            endMs = endMs,
            peakFraction = (startMs.toFloat() / totalMs.toFloat()).coerceIn(0.05f, 0.95f),
            source = BestPartSource.LYRICS_CHORUS,
        )
    }

    /** Offline fallback from [TrackAnalysis.energyCurve] when YouTube heatmap & lyrics are unavailable. */
    fun fromEnergyCurve(analysis: TrackAnalysis): BestPart? {
        val curve = analysis.energyCurve
        val durationSec = analysis.duration
        if (curve.size < 6 || durationSec <= 20.0) return null

        val totalMs = (durationSec * 1000.0).toLong().coerceAtLeast(1L)
        val introSec = minOf(12.0, durationSec * 0.12)
        val outroSec = durationSec * 0.88
        val windowSec = 12.0

        var bestMean = -1.0
        var bestStartSec = -1.0
        for (i in curve.indices) {
            val start = curve[i].time
            if (start < introSec || start + windowSec > outroSec) continue
            var sum = 0.0
            var count = 0
            for (j in i until curve.size) {
                if (curve[j].time - start > windowSec) break
                sum += curve[j].energy
                count++
            }
            if (count > 0) {
                val mean = sum / count
                if (mean > bestMean) {
                    bestMean = mean
                    bestStartSec = start
                }
            }
        }
        if (bestStartSec < 0.0 || bestMean <= 0.0) return null

        val snappedStartSec = analysis.phraseBoundaries
            .minByOrNull { abs(it - bestStartSec) }
            ?.takeIf { abs(it - bestStartSec) <= 3.0 }
            ?: bestStartSec

        val startMs = (snappedStartSec * 1000.0).toLong().coerceIn(0L, totalMs - 1_000L)
        val endMs = (startMs + 15_000L).coerceAtMost(totalMs)
        val peakFraction = (startMs.toFloat() / totalMs.toFloat()).coerceIn(0.05f, 0.95f)
        return BestPart(
            startMs = startMs,
            endMs = endMs,
            peakFraction = peakFraction,
            source = BestPartSource.ENERGY,
        )
    }

    private fun snapToLyricLine(targetMs: Long, lyrics: List<LyricLine>, maxDeltaMs: Long): Long {
        if (lyrics.isEmpty()) return targetMs
        // Prefer a line starting slightly before/at the onset so the chorus never starts mid-sentence.
        val best = lyrics
            .filter { abs(it.timeMs - targetMs) <= maxDeltaMs }
            .minByOrNull { line ->
                val diff = line.timeMs - targetMs
                if (diff <= 0L) abs(diff) else diff * 3L / 2L
            }
        return best?.timeMs ?: targetMs
    }

    private fun normalizeLyric(text: String): String =
        text.lowercase()
            .replace(NON_WORD_REGEX, " ")
            .replace(MULTI_SPACE_REGEX, " ")
            .trim()

    private fun collectMarkers(element: JsonElement, out: MutableList<HeatMarker>) {
        when (element) {
            is JsonObject -> {
                val renderer = element["heatMarkerRenderer"] as? JsonObject ?: element
                val startMs = renderer["timeRangeStartMillis"]?.jsonPrimitive?.contentOrNull?.toLongOrNull()
                    ?: renderer["startMillis"]?.jsonPrimitive?.contentOrNull?.toLongOrNull()
                    ?: renderer["startMillis"]?.jsonPrimitive?.longOrNull
                val durationMs = renderer["markerDurationMillis"]?.jsonPrimitive?.contentOrNull?.toLongOrNull()
                    ?: renderer["durationMillis"]?.jsonPrimitive?.contentOrNull?.toLongOrNull()
                    ?: renderer["durationMillis"]?.jsonPrimitive?.longOrNull
                val score = renderer["heatMarkerIntensityScoreNormalized"]?.jsonPrimitive?.doubleOrNull?.toFloat()
                    ?: renderer["intensityScoreNormalized"]?.jsonPrimitive?.doubleOrNull?.toFloat()
                if (startMs != null && durationMs != null && score != null && durationMs > 0L) {
                    out.add(HeatMarker(startMs, durationMs, score))
                    return
                }
                element.values.forEach { collectMarkers(it, out) }
            }
            is JsonArray -> element.forEach { collectMarkers(it, out) }
            else -> Unit
        }
    }

    private val CHORUS_TAG_REGEX = Regex("""^\[?\s*(?:chorus|hook|refrain)\b.*\]?$""", RegexOption.IGNORE_CASE)
    private val NON_WORD_REGEX = Regex("""[^\p{L}\p{N}\s]""")
    private val MULTI_SPACE_REGEX = Regex("""\s+""")

    private const val INTRO_GUARD_MS = 12_000L
    private const val INTRO_FRACTION = 0.12
    private const val OUTRO_FRACTION = 0.90
    private const val MIN_PEAK_SCORE = 0.45f
    private const val ONSET_THRESHOLD_RATIO = 0.62f
    private const val MAX_LEAD_IN_MS = 12_000L
    private const val MAX_SPAN_MS = 28_000L
    private const val DEFAULT_SPAN_MS = 18_000L
}

/**
 * In-memory LRU cache of raw remote signals (SponsorBlock + YouTube heatmap) per videoId,
 * fused on the fly with live synced lyrics whenever lyrics arrive.
 */
object BestPartCache {
    private const val MAX_ENTRIES = 128

    private data class RemoteSignals(
        val sponsorBlock: SponsorBlockSignals?,
        val heatmapRoot: JsonObject?,
    )

    private val lock = Any()
    private val remoteCache = object : LinkedHashMap<String, RemoteSignals>(0, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, RemoteSignals>): Boolean =
            size > MAX_ENTRIES
    }

    suspend fun resolve(
        videoId: String,
        durationMs: Long,
        lyrics: List<LyricLine>? = null,
    ): BestPart? {
        val isYouTube = videoId.isNotBlank() && !videoId.startsWith("local:") && !videoId.contains(":")
        val signals = if (isYouTube) {
            fetchRemoteSignals(videoId)
        } else {
            null
        }
        return BestPartParser.resolveBestPart(
            durationMs = durationMs,
            sponsorBlock = signals?.sponsorBlock,
            heatmapRoot = signals?.heatmapRoot,
            lyrics = lyrics,
        )
    }

    private suspend fun fetchRemoteSignals(videoId: String): RemoteSignals {
        synchronized(lock) {
            remoteCache[videoId]?.let { return it }
        }
        val fetched = coroutineScope {
            val sbDeferred = async {
                runCatching {
                    BestPartParser.parseSponsorBlock(Innertube.fetchSponsorBlock(videoId), videoId)
                }.getOrNull()
            }
            val heatDeferred = async {
                runCatching { Innertube.fetchHeatMarkers(videoId) }.getOrNull()
            }
            RemoteSignals(
                sponsorBlock = sbDeferred.await(),
                heatmapRoot = heatDeferred.await(),
            )
        }
        synchronized(lock) {
            remoteCache[videoId] = fetched
        }
        return fetched
    }
}
