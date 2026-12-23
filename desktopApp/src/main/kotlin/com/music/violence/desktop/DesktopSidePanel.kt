package com.music.violence.desktop

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandHorizontally
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkHorizontally
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.PointerIcon
import androidx.compose.ui.input.pointer.pointerHoverIcon
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.music.violence.ui.violencestyle.LocalViolenceAccent
import com.music.violence.ui.violencestyle.LocalViolenceStyle
import com.music.violence.ui.violencestyle.desktopLightweightGlass
import com.music.violence.ui.violencestyle.desktopLiquidPanel
import com.music.violence.ui.violencestyle.isDesktopLiquidGlassActive
import java.awt.Cursor

/** What the column beside the page is showing. */
internal enum class DesktopSidePanel { LYRICS, QUEUE }

/**
 * Resizable, tabbed right-hand frosted glass panel for Lyrics and Up Next Queue.
 * The main page and bottom floating pill automatically re-center beside it.
 */
@Composable
internal fun DesktopSidePanelColumn(
    panel: DesktopSidePanel?,
    onSelectPanel: (DesktopSidePanel) -> Unit,
    onClose: () -> Unit,
    content: @Composable (DesktopSidePanel) -> Unit,
) {
    val persistence = remember { DesktopPersistence() }
    var panelWidthDp by remember {
        mutableStateOf(
            persistence.float(KEY_SIDE_PANEL_WIDTH, DEFAULT_SIDE_PANEL_WIDTH_DP)
                .coerceIn(MIN_SIDE_PANEL_WIDTH_DP, MAX_SIDE_PANEL_WIDTH_DP),
        )
    }
    val density = LocalDensity.current

    // Held through the exit, so the column slides out with what it had in it rather than empty.
    var shown by remember { mutableStateOf(panel) }
    if (panel != null) shown = panel

    val style = LocalViolenceStyle.current
    val backdropActive by DesktopWindowBackdrop.active.collectAsState()
    val useSystemMaterial = backdropActive != DesktopBackdrop.OFF && !style.enabled && !style.pixelfall
    val floatingPanel = !useSystemMaterial && (isDesktopLiquidGlassActive() || style.pixelfall || style.enabled)
    val panelShape = RoundedCornerShape(22.dp)

    AnimatedVisibility(
        visible = panel != null,
        enter = expandHorizontally(tween(SLIDE_MS, easing = FastOutSlowInEasing), expandFrom = Alignment.Start) +
            fadeIn(tween(SLIDE_MS)),
        exit = shrinkHorizontally(tween(SLIDE_MS, easing = FastOutSlowInEasing), shrinkTowards = Alignment.Start) +
            fadeOut(tween(SLIDE_MS / 2)),
    ) {
        Row(
            Modifier
                .width(if (floatingPanel) panelWidthDp.dp + 12.dp else panelWidthDp.dp)
                .fillMaxHeight()
                .then(if (floatingPanel) Modifier.padding(top = 12.dp, bottom = 12.dp, end = 12.dp) else Modifier),
        ) {
            // Left-edge drag-to-resize handle
            Box(
                Modifier
                    .width(if (floatingPanel) 8.dp else 5.dp)
                    .fillMaxHeight()
                    .pointerHoverIcon(PointerIcon(Cursor.getPredefinedCursor(Cursor.E_RESIZE_CURSOR)))
                    .draggable(
                        orientation = Orientation.Horizontal,
                        state = rememberDraggableState { deltaPx ->
                            val deltaDp = with(density) { deltaPx.toDp().value }
                            val next = (panelWidthDp - deltaDp).coerceIn(MIN_SIDE_PANEL_WIDTH_DP, MAX_SIDE_PANEL_WIDTH_DP)
                            panelWidthDp = next
                        },
                        onDragStopped = {
                            persistence.saveFloat(KEY_SIDE_PANEL_WIDTH, panelWidthDp)
                        },
                    ),
                contentAlignment = Alignment.Center,
            ) {
                if (floatingPanel) {
                    Box(
                        Modifier
                            .width(3.dp)
                            .height(40.dp)
                            .clip(CircleShape)
                            .background(Color.White.copy(alpha = 0.22f)),
                    )
                } else {
                    Box(
                        Modifier
                            .align(Alignment.CenterStart)
                            .width(1.dp)
                            .fillMaxHeight()
                            .background(desktopChromeDivider()),
                    )
                }
            }

            Box(
                Modifier
                    .weight(1f)
                    .fillMaxHeight(),
            ) {
                if (floatingPanel) {
                    Box(Modifier.matchParentSize().desktopLiquidPanel(shape = panelShape))
                } else {
                    Box(Modifier.matchParentSize().desktopChromeGlass())
                }
                Column(
                    Modifier
                        .fillMaxSize()
                        .then(if (floatingPanel) Modifier.clip(panelShape) else Modifier),
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(HEADER_HEIGHT)
                            .padding(start = 14.dp, end = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        SidePanelTabSwitcher(
                            selected = shown ?: DesktopSidePanel.LYRICS,
                            onSelect = onSelectPanel,
                        )
                        DesktopToolbarButton(onClick = onClose, size = 28.dp) {
                            Icon(
                                Icons.Rounded.Close,
                                DesktopStrings["close", "Close"],
                                tint = DesktopSecondary,
                                modifier = Modifier.size(16.dp),
                            )
                        }
                    }
                    Crossfade(
                        targetState = shown ?: return@Column,
                        animationSpec = tween(CROSSFADE_MS),
                        label = "sidePanel",
                        modifier = Modifier.fillMaxWidth().weight(1f),
                    ) { which ->
                        Box(
                            Modifier
                                .fillMaxSize()
                                .padding(
                                    start = if (which == DesktopSidePanel.LYRICS) 16.dp else 12.dp,
                                    end = if (which == DesktopSidePanel.LYRICS) 16.dp else 4.dp,
                                    bottom = 14.dp,
                                ),
                        ) {
                            content(which)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun SidePanelTabSwitcher(
    selected: DesktopSidePanel,
    onSelect: (DesktopSidePanel) -> Unit,
) {
    val style = LocalViolenceStyle.current
    val tokens = LocalViolenceAccent.current
    val activeBg = if (style.enabled || style.pixelfall) Color(tokens.accentSoft).copy(alpha = 0.85f) else Color.White.copy(alpha = 0.16f)
    val trackShape = RoundedCornerShape(percent = 50)
    Row(
        modifier = Modifier
            .desktopLightweightGlass(
                shape = trackShape,
                fillColor = Color.White.copy(alpha = 0.06f),
                highlightAlpha = 0.45f,
                borderAlpha = 0.14f,
            )
            .padding(3.dp),
        horizontalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        DesktopSidePanel.entries.forEach { tab ->
            val isSelected = tab == selected
            val label = when (tab) {
                DesktopSidePanel.LYRICS -> DesktopStrings["lyrics", "Lyrics"]
                DesktopSidePanel.QUEUE -> DesktopStrings["queue", "Up Next"]
            }
            val pillShape = RoundedCornerShape(percent = 50)
            Box(
                modifier = Modifier
                    .then(
                        if (isSelected) {
                            Modifier.desktopLightweightGlass(
                                shape = pillShape,
                                fillColor = activeBg,
                                highlightAlpha = 0.65f,
                                borderAlpha = 0.22f,
                            )
                        } else {
                            Modifier.clip(pillShape)
                        },
                    )
                    .clickable { onSelect(tab) }
                    .padding(horizontal = 13.dp, vertical = 5.dp),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = label,
                    color = if (isSelected) Color.White else DesktopSecondary,
                    style = MaterialTheme.typography.labelMedium.copy(fontSize = 12.sp),
                    fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Medium,
                )
            }
        }
    }
}

private const val KEY_SIDE_PANEL_WIDTH = "side_panel_width_dp"
private const val DEFAULT_SIDE_PANEL_WIDTH_DP = 360f
private const val MIN_SIDE_PANEL_WIDTH_DP = 320f
private const val MAX_SIDE_PANEL_WIDTH_DP = 480f
private val HEADER_HEIGHT = 48.dp
private const val SLIDE_MS = 260
private const val CROSSFADE_MS = 160
