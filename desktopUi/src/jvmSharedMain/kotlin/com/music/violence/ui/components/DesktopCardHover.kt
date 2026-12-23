package com.music.violence.ui.components

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.hoverable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.MoreHoriz
import androidx.compose.material.icons.rounded.PlayArrow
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
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.music.violence.sharedui.resources.Res
import com.music.violence.sharedui.resources.more
import com.music.violence.sharedui.resources.play
import com.music.violence.ui.violencestyle.desktopLightweightGlass
import org.jetbrains.compose.resources.stringResource

/**
 * Shared desktop hover scrim + bottom-left frosted Play platter + top-right "..." menu button,
 * aligned with the Web player's Lockups while preserving the Violence glass language.
 */
@Composable
fun BoxScope.CardHoverOverlay(
    hovered: Boolean,
    onPlayClick: (() -> Unit)? = null,
    onMenuClick: (() -> Unit)? = null,
    showPlayPlatter: Boolean = onPlayClick != null,
) {
    val alpha by animateFloatAsState(
        targetValue = if (hovered) 1f else 0f,
        animationSpec = tween(durationMillis = 120),
        label = "cardHoverAlpha",
    )
    if (alpha <= 0.01f) return
    Box(
        Modifier
            .matchParentSize()
            .graphicsLayer { this.alpha = alpha }
            .background(Color(0x4D111116)),
    ) {
        if (showPlayPlatter && onPlayClick != null) {
            val playInteraction = remember { MutableInteractionSource() }
            val playHovered by playInteraction.collectIsHoveredAsState()
            Box(
                modifier = Modifier
                    .align(Alignment.BottomStart)
                    .padding(10.dp)
                    .size(34.dp)
                    .desktopLightweightGlass(
                        shape = CircleShape,
                        fillColor = if (playHovered) Color(0xFFFA233B) else Color(0xA6161620),
                        highlightAlpha = 0.85f,
                        borderAlpha = 0.28f,
                    )
                    .hoverable(playInteraction)
                    .clickable(onClick = onPlayClick),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = Icons.Rounded.PlayArrow,
                    contentDescription = stringResource(Res.string.play),
                    tint = Color.White,
                    modifier = Modifier.size(18.dp),
                )
            }
        }
        if (onMenuClick != null) {
            val menuInteraction = remember { MutableInteractionSource() }
            val menuHovered by menuInteraction.collectIsHoveredAsState()
            Box(
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .padding(8.dp)
                    .size(32.dp)
                    .desktopLightweightGlass(
                        shape = CircleShape,
                        fillColor = if (menuHovered) Color(0xFFFA233B) else Color(0xA6161620),
                        highlightAlpha = 0.85f,
                        borderAlpha = 0.28f,
                    )
                    .hoverable(menuInteraction)
                    .clickable(onClick = onMenuClick),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = Icons.Rounded.MoreHoriz,
                    contentDescription = stringResource(Res.string.more),
                    tint = Color.White,
                    modifier = Modifier.size(17.dp),
                )
            }
        }
    }
}

/**
 * Standard desktop page heading matching Web's `PageHeader` (`34sp` bold title) and Android's
 * display headers, leaving top breathing room below the minimal overlay navigation pills.
 */
@Composable
fun DesktopPageHeader(
    title: String,
    subtitle: String? = null,
    modifier: Modifier = Modifier,
    trailing: (@Composable () -> Unit)? = null,
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = PAGE_GUTTER, vertical = 10.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(
                text = title,
                style = MaterialTheme.typography.displayLarge,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onBackground,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            if (!subtitle.isNullOrBlank()) {
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(top = 2.dp),
                )
            }
        }
        trailing?.invoke()
    }
}
