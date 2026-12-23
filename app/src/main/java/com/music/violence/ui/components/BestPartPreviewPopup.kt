package com.music.violence.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil3.compose.AsyncImage
import com.music.violence.data.model.Song
import com.music.violence.data.settings.AppSettings
import com.music.violence.playback.BestPartPreviewState
import com.music.violence.ui.effects.shinyTextOverlay
import com.music.violence.ui.eglass.GlassOpticsPresets
import com.music.violence.ui.eglass.enhancedGlass
import com.music.violence.ui.eglass.glassEdge
import com.music.violence.ui.eglass.glassPane
import com.music.violence.ui.eglass.glassRise
import com.music.violence.ui.eglass.glassShaderSupported
import com.music.violence.ui.eglass.glassWindowBackdrop
import com.music.violence.ui.player.LocalPlayerFrost
import com.music.violence.ui.utils.containSheetGestures
import dev.chrisbanes.haze.HazeState

private val PREVIEW_CARD_SHAPE = RoundedCornerShape(26.dp)

/**
 * Glass/Haze popup shown while [com.music.violence.playback.BestPartPreviewer] auditions a
 * track's Best Part. Uses Enhanced Liquid Glass + Haze fallback, Coil artwork, and ShinyText.
 */
@Composable
fun BestPartPreviewPopup(
    state: BestPartPreviewState?,
    hazeState: HazeState,
    onPlayFull: (Song) -> Unit,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val reduceDynamicBlur by AppSettings.reduceDynamicBlur.collectAsStateWithLifecycle()
    val frost = LocalPlayerFrost.current

    AnimatedVisibility(
        visible = state != null,
        enter = fadeIn() + scaleIn(initialScale = 0.94f),
        exit = fadeOut() + scaleOut(targetScale = 0.94f),
        modifier = modifier.fillMaxSize(),
    ) {
        val active = state ?: return@AnimatedVisibility
        Box(
            modifier = Modifier
                .fillMaxSize()
                .containSheetGestures()
                .background(Color.Black.copy(alpha = 0.42f))
                .clickable(
                    indication = null,
                    interactionSource = remember { MutableInteractionSource() },
                    onClick = onDismiss,
                ),
            contentAlignment = Alignment.Center,
        ) {
            Column(
                modifier = Modifier
                    .width(312.dp)
                    .then(
                        if (enhancedGlass()) {
                            val windowBackdrop = glassWindowBackdrop(LocalAppBackdrop.current)
                            val backdrop = if (!reduceDynamicBlur && glassShaderSupported) windowBackdrop else null
                            val base = GlassOpticsPresets.surface(dark = true)
                            val optics = if (backdrop == null) {
                                base.copy(tint = MenuFrostDark.copy(alpha = 0.96f))
                            } else {
                                base.copy(tint = MenuFrostDark.copy(alpha = 0.72f))
                            }
                            Modifier
                                .glassRise()
                                .glassPane(PREVIEW_CARD_SHAPE, optics, MenuFrostDark, backdrop)
                                .glassEdge(PREVIEW_CARD_SHAPE, dark = true)
                                .clip(PREVIEW_CARD_SHAPE)
                        } else {
                            Modifier
                                .clip(PREVIEW_CARD_SHAPE)
                                .then(
                                    when {
                                        reduceDynamicBlur -> Modifier.background(MenuFrostDark)
                                        frost != null -> with(frost) {
                                            Modifier.frostPanel(PREVIEW_CARD_SHAPE, MenuFrostDark.copy(alpha = MENU_FROST_ALPHA))
                                        }
                                        else -> Modifier.liveMenuFrost(hazeState, MenuFrostDark)
                                    },
                                )
                                .border(1.dp, Color.White.copy(alpha = 0.14f), PREVIEW_CARD_SHAPE)
                        },
                    )
                    .clickable(
                        indication = null,
                        interactionSource = remember { MutableInteractionSource() },
                        onClick = {},
                    )
                    .padding(18.dp),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.AutoAwesome,
                            contentDescription = null,
                            tint = Color.White.copy(alpha = 0.9f),
                            modifier = Modifier.size(14.dp),
                        )
                        val secs = (active.startMs / 1000L).coerceAtLeast(0L)
                        val startLabel = "${secs / 60}:${(secs % 60).toString().padStart(2, '0')}"
                        Text(
                            text = "Best Part · $startLabel",
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.W700,
                            color = Color.White.copy(alpha = 0.92f),
                            modifier = Modifier.shinyTextOverlay(enabled = true),
                        )
                    }
                    Box(
                        modifier = Modifier
                            .size(28.dp)
                            .clip(CircleShape)
                            .background(Color.White.copy(alpha = 0.12f))
                            .clickable(onClick = onDismiss),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Close,
                            contentDescription = null,
                            tint = Color.White.copy(alpha = 0.85f),
                            modifier = Modifier.size(16.dp),
                        )
                    }
                }

                Spacer(Modifier.height(14.dp))

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Box(
                        modifier = Modifier
                            .size(58.dp)
                            .clip(RoundedCornerShape(12.dp))
                            .background(Color.White.copy(alpha = 0.10f)),
                        contentAlignment = Alignment.Center,
                    ) {
                        AsyncImage(
                            model = active.song.thumbnailUrl,
                            contentDescription = active.song.title,
                            contentScale = ContentScale.Crop,
                            modifier = Modifier.fillMaxSize(),
                        )
                        if (active.loading) {
                            Box(
                                Modifier
                                    .fillMaxSize()
                                    .background(Color.Black.copy(alpha = 0.45f)),
                                contentAlignment = Alignment.Center,
                            ) {
                                CircularProgressIndicator(
                                    color = Color.White,
                                    strokeWidth = 2.dp,
                                    modifier = Modifier.size(20.dp),
                                )
                            }
                        }
                    }
                    Spacer(Modifier.width(12.dp))
                    Column(Modifier.weight(1f)) {
                        Text(
                            text = active.song.title,
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.W700,
                            color = Color.White,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Text(
                            text = active.song.artist,
                            style = MaterialTheme.typography.bodySmall,
                            color = Color.White.copy(alpha = 0.68f),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }

                Spacer(Modifier.height(14.dp))

                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(5.dp)
                        .clip(CircleShape)
                        .background(Color.White.copy(alpha = 0.18f)),
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth(active.progress.coerceIn(0f, 1f))
                            .height(5.dp)
                            .clip(CircleShape)
                            .background(Color.White.copy(alpha = 0.92f)),
                    )
                }

                Spacer(Modifier.height(16.dp))

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Row(
                        modifier = Modifier
                            .weight(1f)
                            .height(42.dp)
                            .clip(CircleShape)
                            .background(Color.White)
                            .clickable { onPlayFull(active.song) },
                        horizontalArrangement = Arrangement.Center,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.PlayArrow,
                            contentDescription = null,
                            tint = Color.Black,
                            modifier = Modifier.size(18.dp),
                        )
                        Spacer(Modifier.width(4.dp))
                        Text(
                            text = "Play Full",
                            style = MaterialTheme.typography.labelLarge,
                            fontWeight = FontWeight.W700,
                            color = Color.Black,
                        )
                    }
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .height(42.dp)
                            .clip(CircleShape)
                            .background(Color.White.copy(alpha = 0.14f))
                            .clickable(onClick = onDismiss),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            text = "Stop",
                            style = MaterialTheme.typography.labelLarge,
                            fontWeight = FontWeight.W600,
                            color = Color.White,
                        )
                    }
                }
            }
        }
    }
}
