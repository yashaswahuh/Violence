package com.music.violence.playback

import android.content.Context
import android.net.Uri
import android.widget.Toast
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.exoplayer.ExoPlayer
import com.music.violence.data.innertube.BestPartCache
import com.music.violence.data.innertube.StreamResolver
import com.music.violence.data.model.Song
import com.music.violence.ui.eglass.AppToast
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

data class BestPartPreviewState(
    val song: Song,
    val startMs: Long,
    val progress: Float,
    val loading: Boolean,
)

/**
 * Plays a short 15-second fade-in/out audition of a song's [BestPart] without replacing
 * the active playback queue, publishing live state for [BestPartPreviewPopup].
 */
object BestPartPreviewer {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    private val _previewingVideoId = MutableStateFlow<String?>(null)
    val previewingVideoId: StateFlow<String?> = _previewingVideoId

    private val _state = MutableStateFlow<BestPartPreviewState?>(null)
    val state: StateFlow<BestPartPreviewState?> = _state

    private var player: ExoPlayer? = null
    private var job: Job? = null

    fun toggle(context: Context, song: Song) {
        if (_previewingVideoId.value == song.videoId) {
            stop()
            return
        }
        start(context.applicationContext, song)
    }

    fun stop() {
        job?.cancel()
        job = null
        player?.runCatching { release() }
        player = null
        _previewingVideoId.value = null
        _state.value = null
    }

    private fun start(appContext: Context, song: Song) {
        stop()
        val videoId = song.videoId
        _previewingVideoId.value = videoId
        _state.value = BestPartPreviewState(
            song = song,
            startMs = DEFAULT_PREVIEW_START_MS,
            progress = 0f,
            loading = true,
        )
        job = scope.launch {
            try {
                val durationMs = parseDurationTextMs(song.durationText)
                val resolvedPart = withContext(Dispatchers.IO) {
                    BestPartCache.resolve(videoId, durationMs)
                }
                val startMs = resolvedPart?.startMs ?: DEFAULT_PREVIEW_START_MS
                _state.value = BestPartPreviewState(
                    song = song,
                    startMs = startMs,
                    progress = 0f,
                    loading = true,
                )
                val mediaUri = song.localUri?.let(Uri::parse) ?: withContext(Dispatchers.IO) {
                    Uri.parse(StreamResolver.resolve(videoId))
                }

                val previewPlayer = ExoPlayer.Builder(appContext).build().apply {
                    setAudioAttributes(
                        AudioAttributes.Builder()
                            .setUsage(C.USAGE_MEDIA)
                            .setContentType(C.AUDIO_CONTENT_TYPE_MUSIC)
                            .build(),
                        true,
                    )
                    volume = 0f
                    setMediaItem(MediaItem.fromUri(mediaUri))
                    seekTo(startMs)
                    prepare()
                    playWhenReady = true
                }
                player = previewPlayer

                var ready = false
                previewPlayer.addListener(object : Player.Listener {
                    override fun onPlaybackStateChanged(playbackState: Int) {
                        if (playbackState == Player.STATE_READY) ready = true
                        if (playbackState == Player.STATE_ENDED) stop()
                    }

                    override fun onPlayerError(error: PlaybackException) {
                        stop()
                    }
                })

                var waitedMs = 0L
                while (!ready && waitedMs < 6_000L) {
                    delay(50L)
                    waitedMs += 50L
                }
                if (!ready) {
                    AppToast.show(appContext, "Couldn't load preview", Toast.LENGTH_SHORT)
                    stop()
                    return@launch
                }

                val totalTicks = (PREVIEW_TOTAL_MS / TICK_MS).toInt()
                val fadeInTicks = (FADE_IN_MS / TICK_MS).toInt()
                val fadeOutStartTick = totalTicks - (FADE_OUT_MS / TICK_MS).toInt()
                for (tick in 0..totalTicks) {
                    val vol = when {
                        tick < fadeInTicks -> tick.toFloat() / fadeInTicks.toFloat()
                        tick >= fadeOutStartTick -> (totalTicks - tick).toFloat() / (totalTicks - fadeOutStartTick).coerceAtLeast(1).toFloat()
                        else -> 1f
                    }.coerceIn(0f, 1f)
                    previewPlayer.volume = vol
                    _state.value = BestPartPreviewState(
                        song = song,
                        startMs = startMs,
                        progress = (tick.toFloat() / totalTicks.toFloat()).coerceIn(0f, 1f),
                        loading = false,
                    )
                    delay(TICK_MS)
                }
                stop()
            } catch (_: Throwable) {
                if (_previewingVideoId.value == videoId) {
                    AppToast.show(appContext, "Couldn't load preview", Toast.LENGTH_SHORT)
                    stop()
                }
            }
        }
    }

    private fun parseDurationTextMs(text: String?): Long {
        if (text.isNullOrBlank()) return 0L
        val parts = text.trim().split(':').mapNotNull { it.toLongOrNull() }
        if (parts.isEmpty()) return 0L
        var seconds = 0L
        for (p in parts) seconds = seconds * 60L + p
        return seconds * 1000L
    }

    private const val DEFAULT_PREVIEW_START_MS = 35_000L
    private const val FADE_IN_MS = 1_500L
    private const val FADE_OUT_MS = 2_000L
    private const val PREVIEW_TOTAL_MS = 15_000L
    private const val TICK_MS = 100L
}
