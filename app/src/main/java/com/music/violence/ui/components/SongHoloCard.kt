package com.music.violence.ui.components

import android.content.Context
import android.graphics.RuntimeShader
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.os.Build
import androidx.annotation.RequiresApi
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ShaderBrush
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import com.music.violence.ui.theme.rememberArtworkRawAccent
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil3.compose.AsyncImage
import com.music.violence.data.model.CARD_ART_PX
import com.music.violence.data.model.artworkAt
import com.music.violence.data.settings.HoloFoilStyle
import com.music.violence.data.stats.SongShareStats
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

/**
 * Pure math helpers for [SongHoloCard], kept top-level so JVM unit tests can verify them
 * without an Android runtime.
 */
internal object HoloCardMath {
    const val MAX_TILT_DEGREES = 15f
    private const val GYRO_RANGE_RAD = 0.55f

    /** Clamps a normalized tilt axis into [-1, 1]. */
    fun clampAxis(value: Float): Float = value.coerceIn(-1f, 1f)

    /** Converts a relative pitch/roll delta (radians) into a clamped normalized tilt [-1, 1]. */
    fun normalizeGyroDelta(deltaRad: Float): Float = clampAxis(deltaRad / GYRO_RANGE_RAD)

    /** Converts normalized tilt [-1, 1] into 3D rotation degrees. */
    fun toRotationDegrees(normalized: Float): Float = clampAxis(normalized) * MAX_TILT_DEGREES

    /** Compact human-readable listening time for a card stat chip. */
    fun formatListenTime(ms: Long): String {
        if (ms <= 0L) return "0m"
        val totalMinutes = (ms / 60_000L).coerceAtLeast(1L)
        val hours = totalMinutes / 60L
        val minutes = totalMinutes % 60L
        return when {
            hours >= 100L -> "${hours}h"
            hours > 0L && minutes > 0L -> "${hours}h ${minutes}m"
            hours > 0L -> "${hours}h"
            else -> "${minutes}m"
        }
    }

    /** Short badge label for the card's top-left foil tag. */
    fun rarityTag(rank: Int?, isLiked: Boolean, showRank: Boolean): String = when {
        showRank && rank != null && rank in 1..3 -> "#$rank ALL-TIME"
        showRank && rank != null && rank <= 25 -> "TOP #$rank"
        isLiked -> "FAVORITE"
        else -> "TRACK CARD"
    }
}

/**
 * Interactive collectible holographic card for a shared song.
 *
 * Tilts in 3D via touch drag, gyroscope (when enabled), and a slow idle shimmer.
 * Renders an AGSL holographic foil + glitter + glare shader on Android 13+ (API 33+)
 * and a Compose gradient/glare fallback on API 26-32.
 */
@Composable
fun SongHoloCard(
    title: String,
    artist: String?,
    artworkUrl: String?,
    album: String?,
    durationText: String?,
    stats: SongShareStats,
    isLiked: Boolean,
    foilStyle: HoloFoilStyle,
    gyroTiltEnabled: Boolean,
    showPlays: Boolean,
    showRank: Boolean,
    showMeta: Boolean,
    showLiked: Boolean,
    reduceMotion: Boolean,
    modifier: Modifier = Modifier,
) {
    val density = LocalDensity.current.density
    var dragging by remember { mutableStateOf(false) }
    var dragX by remember { mutableFloatStateOf(0f) }
    var dragY by remember { mutableFloatStateOf(0f) }

    val gyro = rememberGyroTilt(enabled = gyroTiltEnabled && !reduceMotion)

    val idlePhase by if (reduceMotion) {
        remember { mutableFloatStateOf(0f) }
    } else {
        rememberInfiniteTransition(label = "holoIdle").animateFloat(
            initialValue = 0f,
            targetValue = (2.0 * PI).toFloat(),
            animationSpec = infiniteRepeatable(
                animation = tween(durationMillis = 7000, easing = LinearEasing),
                repeatMode = RepeatMode.Restart,
            ),
            label = "holoIdlePhase",
        )
    }

    val targetX = HoloCardMath.clampAxis(if (dragging) dragX else gyro.x)
    val targetY = HoloCardMath.clampAxis(if (dragging) dragY else gyro.y)

    val tiltX by animateFloatAsState(
        targetValue = targetX,
        animationSpec = spring(
            dampingRatio = if (dragging) Spring.DampingRatioNoBouncy else Spring.DampingRatioMediumBouncy,
            stiffness = if (dragging) Spring.StiffnessHigh else Spring.StiffnessLow,
        ),
        label = "holoTiltX",
    )
    val tiltY by animateFloatAsState(
        targetValue = targetY,
        animationSpec = spring(
            dampingRatio = if (dragging) Spring.DampingRatioNoBouncy else Spring.DampingRatioMediumBouncy,
            stiffness = if (dragging) Spring.StiffnessHigh else Spring.StiffnessLow,
        ),
        label = "holoTiltY",
    )

    val cardShape = RoundedCornerShape(24.dp)
    val resolvedArt = remember(artworkUrl, stats.art) {
        (artworkUrl ?: stats.art).artworkAt(CARD_ART_PX)
    }
    val rawAccent = rememberArtworkRawAccent(resolvedArt)
    val fallbackAccent = MaterialTheme.colorScheme.primary
    val songAccent = remember(rawAccent, fallbackAccent) {
        rawAccent?.let(::Color) ?: fallbackAccent
    }
    val resolvedAlbum = album?.takeIf { it.isNotBlank() } ?: stats.album?.takeIf { it.isNotBlank() }
    val metaLine = remember(resolvedAlbum, durationText, showMeta) {
        if (!showMeta) null
        else listOfNotNull(
            resolvedAlbum,
            durationText?.takeIf { it.isNotBlank() },
        ).joinToString(" \u2022 ").ifBlank { null }
    }
    val tag = HoloCardMath.rarityTag(
        rank = stats.rank,
        isLiked = isLiked && showLiked,
        showRank = showRank,
    )

    val borderBrush = remember(tiltX, tiltY, foilStyle, songAccent) {
        reflectiveBorderBrush(foilStyle, songAccent, tiltX, tiltY)
    }

    Box(
        modifier = modifier
            .widthIn(max = 276.dp)
            .fillMaxWidth()
            .graphicsLayer {
                rotationY = HoloCardMath.toRotationDegrees(tiltX)
                rotationX = -HoloCardMath.toRotationDegrees(tiltY)
                cameraDistance = 14f * density
            }
            .shadow(
                elevation = 24.dp,
                shape = cardShape,
                ambientColor = Color.Black.copy(alpha = 0.65f),
                spotColor = foilAccentColor(foilStyle, songAccent).copy(alpha = 0.38f),
            )
            .clip(cardShape)
            .background(
                Brush.verticalGradient(
                    listOf(
                        Color(0xFF151821),
                        Color(0xFF0B0D13),
                        Color(0xFF0E1018),
                    ),
                ),
            )
            .border(width = 1.dp, brush = borderBrush, shape = cardShape)
            .pointerInput(Unit) {
                detectDragGestures(
                    onDragStart = { dragging = true },
                    onDragEnd = {
                        dragging = false
                        dragX = 0f
                        dragY = 0f
                    },
                    onDragCancel = {
                        dragging = false
                        dragX = 0f
                        dragY = 0f
                    },
                    onDrag = { change, dragAmount ->
                        change.consume()
                        val w = size.width.coerceAtLeast(1)
                        val h = size.height.coerceAtLeast(1)
                        dragX = HoloCardMath.clampAxis(dragX + dragAmount.x / (w * 0.45f))
                        dragY = HoloCardMath.clampAxis(dragY + dragAmount.y / (h * 0.45f))
                    },
                )
            },
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp),
        ) {
            // Top reflective chrome header strip (React Bits Reflective Card)
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    modifier = Modifier
                        .clip(RoundedCornerShape(50))
                        .background(Color.White.copy(alpha = 0.08f))
                        .border(0.5.dp, Color.White.copy(alpha = 0.18f), RoundedCornerShape(50))
                        .padding(horizontal = 10.dp, vertical = 4.dp),
                ) {
                    Box(
                        Modifier
                            .size(6.dp)
                            .clip(CircleShape)
                            .background(lerp(songAccent, Color.White, 0.35f)),
                    )
                    Text(
                        text = tag,
                        style = MaterialTheme.typography.labelSmall.copy(
                            fontWeight = FontWeight.SemiBold,
                            letterSpacing = 1.2.sp,
                            fontSize = 9.5.sp,
                        ),
                        color = Color.White.copy(alpha = 0.90f),
                    )
                }
                if (isLiked && showLiked) {
                    Box(
                        modifier = Modifier
                            .size(26.dp)
                            .clip(CircleShape)
                            .background(Color.White.copy(alpha = 0.09f))
                            .border(0.5.dp, Color.White.copy(alpha = 0.20f), CircleShape),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Favorite,
                            contentDescription = null,
                            tint = Color(0xFFFF5C8D),
                            modifier = Modifier.size(13.dp),
                        )
                    }
                }
            }

            Spacer(Modifier.height(10.dp))
            Box(
                Modifier
                    .fillMaxWidth()
                    .height(0.75.dp)
                    .background(
                        Brush.horizontalGradient(
                            listOf(
                                Color.Transparent,
                                Color.White.copy(alpha = 0.22f),
                                Color.Transparent,
                            ),
                        ),
                    ),
            )
            Spacer(Modifier.height(12.dp))

            // Reflective glass artwork frame
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .aspectRatio(1f)
                    .clip(RoundedCornerShape(16.dp))
                    .background(Color(0xFF171A24))
                    .border(
                        width = 0.75.dp,
                        color = Color.White.copy(alpha = 0.22f),
                        shape = RoundedCornerShape(16.dp),
                    ),
                contentAlignment = Alignment.Center,
            ) {
                if (resolvedArt != null) {
                    AsyncImage(
                        model = resolvedArt,
                        contentDescription = title,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize(),
                    )
                } else {
                    Icon(
                        imageVector = Icons.Rounded.MusicNote,
                        contentDescription = null,
                        tint = Color.White.copy(alpha = 0.45f),
                        modifier = Modifier.size(56.dp),
                    )
                }
                // Subtle glass edge sheen inside artwork frame
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(48.dp)
                        .align(Alignment.BottomCenter)
                        .background(
                            Brush.verticalGradient(
                                listOf(Color.Transparent, Color.Black.copy(alpha = 0.42f)),
                            ),
                        ),
                )
            }

            Spacer(Modifier.height(12.dp))

            // Title, artist, and optional album/duration
            Text(
                text = title,
                style = MaterialTheme.typography.titleMedium.copy(
                    fontWeight = FontWeight.SemiBold,
                    letterSpacing = (-0.2).sp,
                ),
                color = Color.White,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            if (!artist.isNullOrBlank()) {
                Text(
                    text = artist,
                    style = MaterialTheme.typography.bodySmall,
                    color = Color.White.copy(alpha = 0.72f),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            if (metaLine != null) {
                Spacer(Modifier.height(2.dp))
                Text(
                    text = metaLine,
                    style = MaterialTheme.typography.labelSmall,
                    color = Color.White.copy(alpha = 0.50f),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }

            // Stats chips row
            val statChips = buildList {
                if (showPlays && stats.plays > 0) {
                    add("PLAYS" to stats.plays.toString())
                }
                if (showPlays && stats.listenedMs > 0L) {
                    add("LISTENED" to HoloCardMath.formatListenTime(stats.listenedMs))
                }
                if (showRank && stats.rank != null) {
                    add("RANK" to "#${stats.rank}")
                }
            }
            if (statChips.isNotEmpty()) {
                Spacer(Modifier.height(10.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    statChips.forEach { (label, value) ->
                        HoloStatChip(
                            label = label,
                            value = value,
                            modifier = Modifier.weight(1f),
                        )
                    }
                }
            }
        }

        // Holographic foil + sparkle + glare overlay
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            HoloFoilOverlayApi33(
                tiltX = tiltX,
                tiltY = tiltY,
                phase = idlePhase,
                foilStyle = foilStyle,
                accent = songAccent,
                modifier = Modifier.matchParentSize(),
            )
        } else {
            HoloFoilOverlayFallback(
                tiltX = tiltX,
                tiltY = tiltY,
                foilStyle = foilStyle,
                accent = songAccent,
                modifier = Modifier.matchParentSize(),
            )
        }
    }
}

@Composable
private fun HoloStatChip(
    label: String,
    value: String,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier
            .clip(RoundedCornerShape(10.dp))
            .background(Color.White.copy(alpha = 0.08f))
            .border(0.75.dp, Color.White.copy(alpha = 0.12f), RoundedCornerShape(10.dp))
            .padding(horizontal = 8.dp, vertical = 6.dp),
        horizontalAlignment = Alignment.Start,
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall.copy(
                fontSize = 9.sp,
                letterSpacing = 0.8.sp,
                fontWeight = FontWeight.SemiBold,
            ),
            color = Color.White.copy(alpha = 0.52f),
            maxLines = 1,
        )
        val displayValue = com.music.violence.ui.effects.rememberNumberTickerText(value)
        Text(
            text = displayValue,
            style = MaterialTheme.typography.labelLarge.copy(
                fontWeight = FontWeight.Bold,
            ),
            color = Color.White.copy(alpha = 0.94f),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@RequiresApi(Build.VERSION_CODES.TIRAMISU)
@Composable
private fun HoloFoilOverlayApi33(
    tiltX: Float,
    tiltY: Float,
    phase: Float,
    foilStyle: HoloFoilStyle,
    accent: Color,
    modifier: Modifier = Modifier,
) {
    val shader = remember { RuntimeShader(HOLO_FOIL_AGSL) }
    val lightTint = remember(accent) { lerp(accent, Color.White, 0.42f) }
    val deepTint = remember(accent) { lerp(accent, Color(0xFF0A0C12), 0.38f) }
    Canvas(modifier = modifier) {
        if (size.width <= 0f || size.height <= 0f) return@Canvas
        shader.setFloatUniform("uResolution", size.width, size.height)
        shader.setFloatUniform("uTilt", tiltX, tiltY)
        shader.setFloatUniform("uPhase", phase)
        shader.setFloatUniform("uStyle", foilStyle.ordinal.toFloat())
        shader.setFloatUniform("uAccentA", lightTint.red, lightTint.green, lightTint.blue)
        shader.setFloatUniform("uAccentB", accent.red, accent.green, accent.blue)
        shader.setFloatUniform("uAccentC", deepTint.red, deepTint.green, deepTint.blue)
        drawRect(
            brush = ShaderBrush(shader),
            blendMode = BlendMode.Screen,
        )
    }
}

@Composable
private fun HoloFoilOverlayFallback(
    tiltX: Float,
    tiltY: Float,
    foilStyle: HoloFoilStyle,
    accent: Color,
    modifier: Modifier = Modifier,
) {
    val lightTint = remember(accent) { lerp(accent, Color.White, 0.45f) }
    val deepTint = remember(accent) { lerp(accent, Color.Black, 0.35f) }
    Canvas(modifier = modifier) {
        val w = size.width
        val h = size.height
        val shiftX = tiltX * w * 0.45f
        val shiftY = tiltY * h * 0.45f

        val foilColors = when (foilStyle) {
            HoloFoilStyle.GOLD -> listOf(
                Color.Transparent,
                lerp(Color(0xFFFFD54F), accent, 0.28f).copy(alpha = 0.16f),
                lerp(Color(0xFFFF8F00), accent, 0.25f).copy(alpha = 0.13f),
                Color(0xFFFFF8E1).copy(alpha = 0.15f),
                Color.Transparent,
            )
            HoloFoilStyle.GLITTER -> listOf(
                Color.Transparent,
                lightTint.copy(alpha = 0.13f),
                accent.copy(alpha = 0.12f),
                Color.White.copy(alpha = 0.10f),
                Color.Transparent,
            )
            HoloFoilStyle.SHARDS, HoloFoilStyle.PRISM -> listOf(
                Color.Transparent,
                deepTint.copy(alpha = 0.12f),
                accent.copy(alpha = 0.16f),
                lightTint.copy(alpha = 0.15f),
                accent.copy(alpha = 0.11f),
                Color.Transparent,
            )
        }
        drawRect(
            brush = Brush.linearGradient(
                colors = foilColors,
                start = Offset(-w * 0.3f + shiftX, -h * 0.3f + shiftY),
                end = Offset(w * 1.3f + shiftX, h * 1.3f + shiftY),
            ),
            blendMode = BlendMode.Screen,
        )

        val glareCenter = Offset(w * (0.5f + tiltX * 0.42f), h * (0.5f + tiltY * 0.42f))
        drawRect(
            brush = Brush.radialGradient(
                colors = listOf(
                    Color.White.copy(alpha = 0.16f),
                    lightTint.copy(alpha = 0.05f),
                    Color.Transparent,
                ),
                center = glareCenter,
                radius = maxOf(w, h) * 0.55f,
            ),
            blendMode = BlendMode.Screen,
        )
    }
}

private fun foilAccentColor(style: HoloFoilStyle, accent: Color): Color = when (style) {
    HoloFoilStyle.GOLD -> lerp(Color(0xFFFFCA28), accent, 0.30f)
    HoloFoilStyle.PRISM, HoloFoilStyle.SHARDS, HoloFoilStyle.GLITTER -> accent
}

private fun reflectiveBorderBrush(style: HoloFoilStyle, accent: Color, tiltX: Float, tiltY: Float): Brush {
    val chromeTint = when (style) {
        HoloFoilStyle.GOLD -> lerp(Color(0xFFFFE0A3), accent, 0.18f)
        HoloFoilStyle.PRISM, HoloFoilStyle.SHARDS, HoloFoilStyle.GLITTER -> lerp(Color.White, accent, 0.22f)
    }
    return Brush.linearGradient(
        colors = listOf(
            Color.White.copy(alpha = 0.55f),
            chromeTint.copy(alpha = 0.24f),
            Color.White.copy(alpha = 0.08f),
            chromeTint.copy(alpha = 0.42f),
        ),
        start = Offset(tiltX * 200f, tiltY * 200f),
        end = Offset(460f + tiltX * 200f, 640f + tiltY * 200f),
    )
}

private data class GyroTilt(val x: Float = 0f, val y: Float = 0f)

/**
 * Reads device orientation relative to the resting angle when the card first appeared,
 * so the card starts level and reacts smoothly as the phone tilts.
 */
@Composable
private fun rememberGyroTilt(enabled: Boolean): GyroTilt {
    val context = LocalContext.current
    var tilt by remember { mutableStateOf(GyroTilt()) }

    DisposableEffect(context, enabled) {
        if (!enabled) {
            tilt = GyroTilt()
            return@DisposableEffect onDispose { }
        }
        val manager = context.getSystemService(Context.SENSOR_SERVICE) as? SensorManager
        val sensor = manager?.getDefaultSensor(Sensor.TYPE_ROTATION_VECTOR)
            ?: manager?.getDefaultSensor(Sensor.TYPE_GAME_ROTATION_VECTOR)
        if (manager == null || sensor == null) {
            return@DisposableEffect onDispose { }
        }

        val currentR = FloatArray(9)
        var baseR: FloatArray? = null

        val listener = object : SensorEventListener {
            override fun onSensorChanged(event: SensorEvent) {
                SensorManager.getRotationMatrixFromVector(currentR, event.values)
                val origin = baseR
                if (origin == null) {
                    baseR = currentR.copyOf()
                    tilt = GyroTilt(0f, 0f)
                    return
                }
                // Relative rotation R_rel = baseR^T * currentR avoids Euler gimbal lock
                // when holding the phone upright, and guarantees (0, 0) on open.
                val relX = origin[0] * currentR[2] + origin[3] * currentR[5] + origin[6] * currentR[8]
                val relY = origin[1] * currentR[2] + origin[4] * currentR[5] + origin[7] * currentR[8]
                val dx = HoloCardMath.normalizeGyroDelta(relX)
                val dy = HoloCardMath.normalizeGyroDelta(relY)
                tilt = GyroTilt(x = dx, y = -dy)
            }

            override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) = Unit
        }
        manager.registerListener(listener, sensor, SensorManager.SENSOR_DELAY_UI)
        onDispose { manager.unregisterListener(listener) }
    }

    return tilt
}

/**
 * AGSL brushed-chrome & specular glass shader inspired by React Bits ReflectiveCard:
 * subtle horizontal brushed-metal roughness, tilt-tracking radial specular reflection,
 * diagonal liquid-chrome sheen band, and Fresnel glass rim lighting.
 */
private const val HOLO_FOIL_AGSL = """
uniform float2 uResolution;
uniform float2 uTilt;
uniform float uPhase;
uniform float uStyle;
uniform float3 uAccentA;
uniform float3 uAccentB;
uniform float3 uAccentC;

float hash21(float2 p) {
    p = fract(p * float2(123.34, 456.21));
    p += dot(p, p + 45.32);
    return fract(p.x * p.y);
}

half4 main(float2 fragCoord) {
    float2 uv = fragCoord / uResolution;
    float aspect = uResolution.y / max(uResolution.x, 1.0);
    float2 tilt = uTilt;
    float tiltMag = clamp(length(tilt), 0.14, 1.0);

    // 1. Fine horizontal brushed-metal / frosted-glass micro-grain
    float grain = (hash21(floor(uv * float2(260.0, 48.0))) - 0.5) * 0.045;

    // 2. Dynamic radial specular reflection following virtual light / tilt
    float2 lightPos = float2(0.5 + tilt.x * 0.46, 0.42 + tilt.y * 0.46);
    float dLight = length((uv - lightPos) * float2(1.0, aspect));
    float specular = exp(-dLight * dLight * 5.2) * (0.22 + 0.16 * tiltMag);

    // 3. Sharp diagonal liquid-chrome sheen sweeping across surface
    float sweep = uv.x * 0.85 + uv.y * 0.55 - (0.68 + tilt.x * 0.42 + tilt.y * 0.32 + sin(uPhase) * 0.05);
    float band = exp(-sweep * sweep * 38.0) * (0.14 + 0.14 * tiltMag);
    float secondaryBand = exp(-(sweep + 0.22) * (sweep + 0.22) * 80.0) * 0.07;

    // 4. Fresnel glass edge highlight (brightest toward the tilted light side)
    float edgeDist = min(min(uv.x, 1.0 - uv.x), min(uv.y, 1.0 - uv.y));
    float fresnel = (1.0 - smoothstep(0.0, 0.055, edgeDist)) * (0.16 + 0.12 * tiltMag);

    // Subtle chrome temperature from song accent (or champagne gold when Gold style is chosen)
    half3 tint = (uStyle > 1.5 && uStyle < 2.5)
        ? mix(half3(1.0, 0.90, 0.68), half3(uAccentA), half(0.18))
        : mix(half3(0.94, 0.96, 1.0), half3(uAccentA), half(0.22));

    half3 outRgb = tint * half(specular + band + secondaryBand + fresnel + max(grain, 0.0));
    return half4(clamp(outRgb, half3(0.0), half3(1.0)), half(1.0));
}
"""
