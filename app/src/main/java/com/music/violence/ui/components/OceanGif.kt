package com.music.violence.ui.components

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Matrix
import android.graphics.Movie
import android.media.MediaMetadataRetriever
import android.graphics.SurfaceTexture
import android.view.TextureView
import android.view.ViewGroup
import java.io.File
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.viewinterop.AndroidView
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.VideoSize
import androidx.media3.exoplayer.ExoPlayer
import com.music.violence.ui.rememberIsForeground

/**
 * The sea, from `assets/ocean.gif`: a short loop of sunlit water, played by hand with [Movie] so no
 * image-loading library has to learn GIFs and nothing is kept but the one decoded animation and a
 * small bitmap per place that shows it.
 */
object OceanGif {
    private var movie: Movie? = null
    private var loaded = false

    @Volatile
    private var cachedVideoStill: Bitmap? = null

    private fun movie(context: Context): Movie? {
        if (!loaded) {
            loaded = true
            movie = runCatching {
                context.applicationContext.assets.open("ocean.gif").use { Movie.decodeStream(it) }
            }.getOrNull()?.takeIf { it.width() > 0 && it.height() > 0 && it.duration() > 0 }
        }
        return movie
    }

    fun clip(context: Context): OceanClip? {
        val m = movie(context) ?: return null
        return object : OceanClip {
            override fun open(): OceanPlayer {
                val bitmap = Bitmap.createBitmap(m.width(), m.height(), Bitmap.Config.ARGB_8888)
                val canvas = Canvas(bitmap)
                val image = bitmap.asImageBitmap()
                return object : OceanPlayer {
                    override fun frame(millis: Long): ImageBitmap {
                        m.setTime((millis % m.duration()).toInt())
                        bitmap.eraseColor(0)
                        m.draw(canvas, 0f, 0f)
                        return image
                    }
                }
            }
        }
    }

    /**
     * One frame of the ocean video (`assets/welcome_bg.mp4`), the very picture the welcome pages and
     * the Replay card play, as a bitmap of its own for pictures that are drawn once (the Replay
     * poster). Blocks while the frame is decoded: call it off the main thread. Falls back to the
     * GIF's frame, then null, where the video cannot be read.
     */
    fun videoStill(context: Context, atMillis: Long = OCEAN_STILL_MILLIS): Bitmap? {
        if (atMillis == OCEAN_STILL_MILLIS) {
            cachedVideoStill?.takeIf { !it.isRecycled }?.let { return it }
        }
        val appContext = context.applicationContext
        val fromAssetFd = runCatching {
            val retriever = MediaMetadataRetriever()
            try {
                appContext.assets.openFd(OCEAN_VIDEO_ASSET).use { fd ->
                    retriever.setDataSource(fd.fileDescriptor, fd.startOffset, fd.length)
                    decodeVideoFrame(retriever, atMillis)
                }
            } finally {
                retriever.release()
            }
        }.getOrNull()
        val fromCacheFile = fromAssetFd ?: runCatching {
            val cacheFile = File(appContext.cacheDir, OCEAN_VIDEO_ASSET)
            if (!cacheFile.exists() || cacheFile.length() == 0L) {
                val tmp = File(appContext.cacheDir, "$OCEAN_VIDEO_ASSET.tmp")
                appContext.assets.open(OCEAN_VIDEO_ASSET).use { input ->
                    tmp.outputStream().use { output -> input.copyTo(output) }
                }
                if (!tmp.renameTo(cacheFile)) {
                    tmp.copyTo(cacheFile, overwrite = true)
                    tmp.delete()
                }
            }
            val retriever = MediaMetadataRetriever()
            try {
                retriever.setDataSource(cacheFile.absolutePath)
                decodeVideoFrame(retriever, atMillis)
            } finally {
                retriever.release()
            }
        }.getOrNull()
        if (fromCacheFile != null && atMillis == OCEAN_STILL_MILLIS) {
            cachedVideoStill = fromCacheFile
        }
        return fromCacheFile ?: still(context)
    }

    private fun decodeVideoFrame(retriever: MediaMetadataRetriever, atMillis: Long): Bitmap? {
        val us = atMillis * 1000L
        return retriever.getFrameAtTime(us, MediaMetadataRetriever.OPTION_CLOSEST)
            ?: retriever.getFrameAtTime(us, MediaMetadataRetriever.OPTION_CLOSEST_SYNC)
            ?: retriever.getFrameAtTime(-1L)
    }

    /** One frame of the GIF as a bitmap of its own. */
    fun still(context: Context, millis: Long = 700L): Bitmap? {
        val m = movie(context) ?: return null
        val bitmap = Bitmap.createBitmap(m.width(), m.height(), Bitmap.Config.ARGB_8888)
        m.setTime((millis % m.duration()).toInt())
        m.draw(Canvas(bitmap), 0f, 0f)
        return bitmap
    }
}

/** Makes the sea footage available to every [SparklingOcean] below. */
@Composable
fun ProvideOcean(content: @Composable () -> Unit) {
    val context = LocalContext.current
    val clip = remember { OceanGif.clip(context) }
    CompositionLocalProvider(
        LocalOceanClip provides clip,
        LocalOceanVideo provides { m, motion, shade ->
            OceanVideoBackground(modifier = m, motion = motion, shade = shade)
        },
        content = content,
    )
}

/**
 * Plays the bundled compressed HEVC ocean loop (`assets/welcome_bg.mp4`) full-bleed with
 * center-crop scaling, falling back seamlessly to [SparklingOcean] until the first frame lands
 * or if hardware decoding fails.
 */
@Composable
fun OceanVideoBackground(
    modifier: Modifier = Modifier,
    motion: Boolean = true,
    shade: Float = 0.30f,
) {
    val context = LocalContext.current
    val foreground = rememberIsForeground()
    var rendered by remember { mutableStateOf(false) }
    var failed by remember { mutableStateOf(false) }
    var videoAspect by remember { mutableFloatStateOf(OCEAN_VIDEO_ASPECT) }

    val player = remember {
        ExoPlayer.Builder(context).build().apply {
            volume = 0f
            repeatMode = Player.REPEAT_MODE_ONE
            trackSelectionParameters = trackSelectionParameters.buildUpon()
                .setTrackTypeDisabled(C.TRACK_TYPE_AUDIO, true)
                .build()
            setMediaItem(MediaItem.fromUri(OCEAN_VIDEO_ASSET_URI))
            prepare()
        }
    }

    DisposableEffect(player) {
        val listener = object : Player.Listener {
            override fun onVideoSizeChanged(videoSize: VideoSize) {
                val w = videoSize.width * videoSize.pixelWidthHeightRatio
                if (w > 0f && videoSize.height > 0) {
                    videoAspect = w / videoSize.height
                }
            }

            override fun onRenderedFirstFrame() {
                rendered = true
            }

            override fun onPlayerError(error: PlaybackException) {
                failed = true
                rendered = false
            }
        }
        player.addListener(listener)
        onDispose {
            player.removeListener(listener)
            player.release()
        }
    }

    LaunchedEffect(foreground, motion, failed) {
        player.playWhenReady = foreground && motion && !failed
    }

    val videoAlpha by animateFloatAsState(
        targetValue = if (rendered && !failed) 1f else 0f,
        animationSpec = tween(durationMillis = 320),
        label = "oceanVideoAlpha",
    )

    Box(modifier.fillMaxSize()) {
        if (!rendered || failed) {
            CompositionLocalProvider(LocalOceanVideo provides null) {
                SparklingOcean(modifier = Modifier.fillMaxSize(), motion = motion, shade = shade)
            }
        }
        if (!failed) {
            AndroidView(
                factory = { ctx ->
                    TextureView(ctx).apply {
                        layoutParams = ViewGroup.LayoutParams(
                            ViewGroup.LayoutParams.MATCH_PARENT,
                            ViewGroup.LayoutParams.MATCH_PARENT,
                        )
                        isOpaque = false
                        alpha = 0f
                        player.setVideoTextureView(this)
                        val delegate = surfaceTextureListener
                        surfaceTextureListener = object : TextureView.SurfaceTextureListener {
                            override fun onSurfaceTextureAvailable(s: SurfaceTexture, w: Int, h: Int) {
                                delegate?.onSurfaceTextureAvailable(s, w, h)
                                applyOceanCropTransform(videoAspect)
                            }

                            override fun onSurfaceTextureSizeChanged(s: SurfaceTexture, w: Int, h: Int) {
                                delegate?.onSurfaceTextureSizeChanged(s, w, h)
                                applyOceanCropTransform(videoAspect)
                            }

                            override fun onSurfaceTextureDestroyed(s: SurfaceTexture): Boolean =
                                delegate?.onSurfaceTextureDestroyed(s) ?: true

                            override fun onSurfaceTextureUpdated(s: SurfaceTexture) {
                                delegate?.onSurfaceTextureUpdated(s)
                            }
                        }
                    }
                },
                update = { view ->
                    view.alpha = videoAlpha
                    view.applyOceanCropTransform(videoAspect)
                },
                modifier = Modifier.fillMaxSize(),
            )
            if (shade > 0f) {
                Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = shade)))
            }
        }
    }
}

private fun TextureView.applyOceanCropTransform(videoAspect: Float) {
    if (width <= 0 || height <= 0 || !videoAspect.isFinite() || videoAspect <= 0f) return
    val viewAspect = width.toFloat() / height.toFloat()
    val sx: Float
    val sy: Float
    if (videoAspect > viewAspect) {
        sx = videoAspect / viewAspect
        sy = 1f
    } else {
        sx = 1f
        sy = viewAspect / videoAspect
    }
    setTransform(Matrix().apply { setScale(sx, sy, width / 2f, height / 2f) })
}

private const val OCEAN_VIDEO_ASSET = "welcome_bg.mp4"
private const val OCEAN_VIDEO_ASSET_URI = "asset:///welcome_bg.mp4"

/** Where in the loop the poster's still is taken: a bright stretch of the glitter, not the first frame. */
private const val OCEAN_STILL_MILLIS = 1_500L
private const val OCEAN_VIDEO_ASPECT = 640f / 960f
