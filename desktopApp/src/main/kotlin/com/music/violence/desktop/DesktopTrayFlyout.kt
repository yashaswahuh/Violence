package com.music.violence.desktop

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.basicMarquee
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.hoverable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsHoveredAsState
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
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.FastForward
import androidx.compose.material.icons.rounded.FastRewind
import androidx.compose.material.icons.rounded.Minimize
import androidx.compose.material.icons.rounded.OpenInFull
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PictureInPictureAlt
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.DialogWindow
import androidx.compose.ui.window.rememberDialogState
import com.music.violence.ui.components.backdrop.Backdrop
import com.music.violence.ui.components.backdrop.backdrops.layerBackdrop
import com.music.violence.ui.components.backdrop.backdrops.rememberLayerBackdrop
import com.music.violence.ui.violencestyle.LocalDesktopBackgroundBackdrop
import com.music.violence.ui.violencestyle.LocalDesktopChromaticAberration
import com.music.violence.ui.violencestyle.LocalDesktopLiquidGlassEnabled
import com.music.violence.ui.violencestyle.LocalDesktopReduceDynamicBlur
import com.music.violence.ui.violencestyle.LocalPixelfallFrameSink
import com.music.violence.ui.violencestyle.LocalViolenceAccent
import com.music.violence.ui.violencestyle.LocalViolencePixelfall
import com.music.violence.ui.violencestyle.LocalViolenceStyle
import com.music.violence.ui.violencestyle.PixelfallLayout
import com.music.violence.ui.violencestyle.PixelfallSurface
import com.music.violence.ui.violencestyle.desktopLightweightGlass
import com.music.violence.ui.violencestyle.desktopLiquidPanel
import com.music.violence.ui.violencestyle.desktopLiquidPill
import com.music.violence.ui.violencestyle.isDesktopLiquidGlassActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.jetbrains.compose.resources.painterResource
import violence.desktopapp.generated.resources.Res
import violence.desktopapp.generated.resources.logo_mark
import java.awt.EventQueue
import java.awt.GraphicsEnvironment
import java.awt.Point
import java.awt.Toolkit
import java.awt.event.WindowAdapter
import java.awt.event.WindowEvent
import kotlin.math.roundToInt

private val TrayWidth = 304.dp
private val TrayHeight = 338.dp
private val TrayDefaultCrimson = Color(0xFFE22D4B)
private val TrayDefaultBright = Color(0xFFFF3B5C)

/**
 * Liquid Glass + Pixelfall tray flyout matching [DesktopMiniPlayerWindow].
 * Unmounted when closed so it consumes zero Skia/compositor memory in the background.
 */
internal object DesktopTrayFlyout {

    private val _visible = MutableStateFlow(false)
    val visible: StateFlow<Boolean> = _visible.asStateFlow()

    private val _anchor = MutableStateFlow(Point(0, 0))
    val anchor: StateFlow<Point> = _anchor.asStateFlow()

    private val _fallbackTitle = MutableStateFlow<String?>(null)
    val fallbackTitle: StateFlow<String?> = _fallbackTitle.asStateFlow()

    private val _fallbackPlaying = MutableStateFlow(false)
    val fallbackPlaying: StateFlow<Boolean> = _fallbackPlaying.asStateFlow()

    @Volatile
    internal var openedAtMs: Long = 0L
        private set

    fun update(title: String?, isPlaying: Boolean) {
        _fallbackTitle.value = title
        _fallbackPlaying.value = isPlaying
    }

    fun showAt(targetX: Int, targetY: Int) {
        openedAtMs = System.currentTimeMillis()
        _anchor.value = Point(targetX, targetY)
        _visible.value = true
    }

    fun toggle(targetX: Int, targetY: Int) {
        if (_visible.value && System.currentTimeMillis() - openedAtMs > 250L) {
            hide()
        } else {
            showAt(targetX, targetY)
        }
    }

    fun hide() {
        _visible.value = false
    }
}

@Composable
internal fun DesktopTrayFlyoutWindow() {
    val anchor by DesktopTrayFlyout.anchor.collectAsState()
    val dialogState = rememberDialogState(size = DpSize(TrayWidth, TrayHeight))

    DialogWindow(
        onCloseRequest = { DesktopTrayFlyout.hide() },
        visible = true,
        title = "Violence",
        state = dialogState,
        undecorated = true,
        transparent = true,
        resizable = false,
    ) {
        val awtWindow = window

        DisposableEffect(awtWindow) {
            awtWindow.isAlwaysOnTop = true
            awtWindow.background = java.awt.Color(0, 0, 0, 0)
            val focusListener = object : WindowAdapter() {
                override fun windowLostFocus(e: WindowEvent?) {
                    // Ignore transient focus loss immediately after clicking the Windows tray icon.
                    if (System.currentTimeMillis() - DesktopTrayFlyout.openedAtMs > 350L) {
                        DesktopTrayFlyout.hide()
                    }
                }
            }
            awtWindow.addWindowFocusListener(focusListener)
            EventQueue.invokeLater {
                awtWindow.toFront()
                awtWindow.requestFocus()
            }
            onDispose {
                awtWindow.removeWindowFocusListener(focusListener)
            }
        }

        LaunchedEffect(awtWindow, anchor) {
            val ge = GraphicsEnvironment.getLocalGraphicsEnvironment()
            val device = ge.screenDevices.firstOrNull {
                it.defaultConfiguration.bounds.contains(anchor)
            } ?: ge.defaultScreenDevice
            val gc = device.defaultConfiguration
            val bounds = gc.bounds
            val insets = Toolkit.getDefaultToolkit().getScreenInsets(gc)
            val transform = gc.defaultTransform
            val pxW = (TrayWidth.value * transform.scaleX).roundToInt().coerceAtLeast(awtWindow.width)
            val pxH = (TrayHeight.value * transform.scaleY).roundToInt().coerceAtLeast(awtWindow.height)

            val usableX = bounds.x + insets.left
            val usableY = bounds.y + insets.top
            val usableW = bounds.width - insets.left - insets.right
            val usableH = bounds.height - insets.top - insets.bottom

            val x = (anchor.x - pxW / 2).coerceIn(usableX + 8, (usableX + usableW - pxW - 8).coerceAtLeast(usableX + 8))
            val y = if (anchor.y > usableY + usableH / 2) {
                (usableY + usableH - pxH - 8).coerceAtLeast(usableY + 8)
            } else {
                (usableY + 8).coerceAtMost((usableY + usableH - pxH - 8).coerceAtLeast(usableY + 8))
            }
            awtWindow.setLocation(x, y)
        }

        val liquidGlassOn by DesktopAppearanceSettings.liquidGlass.collectAsState()
        val enhancedLiquidGlassOn by DesktopAppearanceSettings.enhancedLiquidGlass.collectAsState()
        val liquidGlassDispersion by DesktopAppearanceSettings.liquidGlassDispersion.collectAsState()
        val reduceDynamicBlur by DesktopAppearanceSettings.reduceDynamicBlur.collectAsState()
        val styleState by DesktopAppearanceSettings.styleState.collectAsState()
        val pixelfallTrueColors by DesktopAppearanceSettings.pixelfallTrueColors.collectAsState()

        val song by DesktopMiniPlayerManager.currentSong.collectAsState()
        val miniPlaying by DesktopMiniPlayerManager.isPlaying.collectAsState()
        val fallbackTitle by DesktopTrayFlyout.fallbackTitle.collectAsState()
        val fallbackPlaying by DesktopTrayFlyout.fallbackPlaying.collectAsState()
        val isPlaying = if (song != null) miniPlaying else fallbackPlaying

        val initialTokens = remember { DesktopMiniPlayerManager.styleTokens.value }
        val initialPixelfall = remember { DesktopMiniPlayerManager.pixelfallState.value }
        val resolvedStyle = rememberDesktopResolvedStyle(
            song = song,
            isPlaying = isPlaying,
            styleState = styleState,
            pixelfallTrueColors = pixelfallTrueColors,
            initialAccentArgb = initialTokens?.accent,
            initialPixelfallPalette = initialPixelfall?.palette,
        )
        val tokens = resolvedStyle.tokens
        val pixelfall = resolvedStyle.pixelfall

        MaterialTheme(
            colorScheme = desktopColorScheme(styleState, tokens),
            typography = desktopTypography(styleState.enabled, styleState.headingFont),
        ) {
            CompositionLocalProvider(
                LocalDesktopLiquidGlassEnabled provides liquidGlassOn,
                com.music.violence.ui.eglass.LocalDesktopEnhancedGlass provides (liquidGlassOn && enhancedLiquidGlassOn),
                LocalDesktopChromaticAberration provides liquidGlassDispersion,
                LocalDesktopReduceDynamicBlur provides reduceDynamicBlur,
                LocalViolenceStyle provides styleState,
                LocalViolenceAccent provides tokens,
                LocalViolencePixelfall provides pixelfall,
            ) {
                TrayFlyoutContent(
                    songTitle = song?.title?.ifBlank { null }
                        ?: fallbackTitle?.substringBefore(" — ")?.substringBefore(" - ")?.trim()
                        ?: "Violence",
                    songArtist = song?.artist?.ifBlank { null }
                        ?: fallbackTitle?.let {
                            when {
                                it.contains(" — ") -> it.substringAfter(" — ").trim()
                                it.contains(" - ") -> it.substringAfter(" - ").trim()
                                else -> "Violence"
                            }
                        }
                        ?: "Not playing",
                    thumbnailUrl = song?.thumbnailUrl,
                    isPlaying = isPlaying,
                )
            }
        }
    }
}

@Composable
private fun TrayFlyoutContent(
    songTitle: String,
    songArtist: String,
    thumbnailUrl: String?,
    isPlaying: Boolean,
) {
    val style = LocalViolenceStyle.current
    val tokens = LocalViolenceAccent.current
    val pixelfall = LocalViolencePixelfall.current
    val liquidActive = isDesktopLiquidGlassActive()

    val accentColor = remember(style.enabled, style.pixelfall, style.customColor, tokens) {
        when {
            (style.enabled || style.pixelfall) && !tokens.neutral -> Color(tokens.accent)
            style.enabled && style.customColor != 0 -> Color(style.customColor)
            else -> TrayDefaultCrimson
        }
    }
    val accentBright = remember(accentColor) {
        if (accentColor == TrayDefaultCrimson) TrayDefaultBright else accentColor
    }
    val cardShape = remember { RoundedCornerShape(20.dp) }
    val trayBackdrop = rememberLayerBackdrop(enabled = liquidActive)
    val trayFrameSink = remember(trayBackdrop) { { trayBackdrop.requestRefresh() } }
    val glassTint = remember(style.enabled, style.pixelfall, tokens, liquidActive) {
        when {
            (style.enabled || style.pixelfall) && !tokens.neutral -> Color(tokens.accentSoft).copy(alpha = if (liquidActive) 0.44f else 0.80f)
            liquidActive -> Color(0x6C12131B)
            else -> Color(0xEC101016)
        }
    }

    CompositionLocalProvider(
        LocalPixelfallFrameSink provides (if (liquidActive) trayFrameSink else null),
        LocalDesktopBackgroundBackdrop provides (if (liquidActive) trayBackdrop else null),
    ) {
        Box(
            Modifier
                .fillMaxSize()
                .clip(cardShape)
                .onPreviewKeyEvent { event ->
                    if (event.type == KeyEventType.KeyUp && event.key == Key.Escape) {
                        DesktopTrayFlyout.hide()
                        true
                    } else {
                        false
                    }
                },
        ) {
            Box(
                Modifier
                    .fillMaxSize()
                    .clip(cardShape)
                    .layerBackdrop(trayBackdrop)
                    .background(Color(0xDC08090E)),
            ) {
                if (pixelfall != null && !style.reduceTransparency) {
                    PixelfallSurface(
                        palette = pixelfall.palette,
                        layout = PixelfallLayout.PLAYER,
                        motion = pixelfall.motion,
                        intensity = pixelfall.intensity,
                        running = pixelfall.running,
                        playing = isPlaying,
                        modifier = Modifier.fillMaxSize(),
                    )
                } else {
                    Box(
                        Modifier
                            .fillMaxSize()
                            .drawBehind {
                                drawCircle(
                                    brush = Brush.radialGradient(
                                        colors = listOf(accentColor.copy(alpha = 0.24f), Color.Transparent),
                                        center = Offset(size.width * 0.2f, size.height * 0.18f),
                                        radius = size.maxDimension * 0.85f,
                                    ),
                                )
                            },
                    )
                }
                Box(
                    Modifier
                        .fillMaxSize()
                        .background(
                            Brush.verticalGradient(
                                listOf(
                                    Color.Black.copy(alpha = 0.28f),
                                    Color.Black.copy(alpha = 0.22f),
                                    Color.Black.copy(alpha = 0.34f),
                                ),
                            ),
                        ),
                )
            }

            Box(
                Modifier
                    .matchParentSize()
                    .desktopLiquidPill(
                        shape = cardShape,
                        backdrop = trayBackdrop,
                        surfaceTint = glassTint.copy(alpha = if (liquidActive) 0.28f else glassTint.alpha),
                        blurRadius = 10.dp,
                        refractionHeight = 14.dp,
                        refractionAmount = 22.dp,
                        chromaticAberration = LocalDesktopChromaticAberration.current,
                        interactive = false,
                        withShadow = false,
                    ),
            )

            Column(
                Modifier
                    .fillMaxSize()
                    .clip(cardShape)
                    .padding(10.dp),
            ) {
                // Now Playing glass card with real cover art & transport controls
                Column(
                    Modifier
                        .fillMaxWidth()
                        .desktopLightweightGlass(
                            shape = RoundedCornerShape(14.dp),
                            fillColor = Color.White.copy(alpha = 0.08f),
                            highlightAlpha = 0.45f,
                            borderAlpha = 0.18f,
                        )
                        .padding(10.dp),
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Box(
                            modifier = Modifier
                                .size(42.dp)
                                .drawBehind {
                                    if (isPlaying) {
                                        drawCircle(
                                            color = accentColor.copy(alpha = 0.34f),
                                            radius = 24.dp.toPx(),
                                            center = center,
                                        )
                                    }
                                }
                                .clip(RoundedCornerShape(10.dp))
                                .background(Color(0xFF181820))
                                .border(0.75.dp, Color.White.copy(alpha = 0.24f), RoundedCornerShape(10.dp)),
                            contentAlignment = Alignment.Center,
                        ) {
                            if (!thumbnailUrl.isNullOrBlank()) {
                                DesktopArtwork(
                                    url = thumbnailUrl,
                                    modifier = Modifier.fillMaxSize().clip(RoundedCornerShape(10.dp)),
                                    px = 128,
                                )
                            } else {
                                Image(
                                    painter = painterResource(Res.drawable.logo_mark),
                                    contentDescription = "Violence",
                                    modifier = Modifier.size(22.dp),
                                )
                            }
                        }

                        Spacer(Modifier.width(10.dp))

                        Column(Modifier.weight(1f)) {
                            Text(
                                text = songTitle,
                                color = Color.White,
                                fontSize = 13.sp,
                                fontWeight = FontWeight.SemiBold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.basicMarquee(iterations = Int.MAX_VALUE),
                            )
                            Spacer(Modifier.height(2.dp))
                            Text(
                                text = songArtist,
                                color = Color.White.copy(alpha = 0.72f),
                                fontSize = 11.5.sp,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }

                    Spacer(Modifier.height(10.dp))

                    Row(
                        Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.Center,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        TrayTransportButton(Icons.Rounded.FastRewind, "Previous") {
                            DesktopTrayMenu.triggerPrevious()
                        }
                        Spacer(Modifier.width(14.dp))
                        TrayHeroPlayButton(
                            isPlaying = isPlaying,
                            accentBright = accentBright,
                            accentDark = accentColor,
                            backdrop = trayBackdrop,
                            onClick = { DesktopTrayMenu.triggerPlayPause() },
                        )
                        Spacer(Modifier.width(14.dp))
                        TrayTransportButton(Icons.Rounded.FastForward, "Next") {
                            DesktopTrayMenu.triggerNext()
                        }
                    }
                }

                Spacer(Modifier.height(8.dp))

                TrayActionRow(
                    icon = Icons.Rounded.OpenInFull,
                    label = DesktopStrings["widget_open_violence", "Open Violence"],
                    accent = accentBright,
                ) {
                    DesktopTrayFlyout.hide()
                    DesktopTrayMenu.triggerOpenPlayer()
                }
                TrayActionRow(
                    icon = Icons.Rounded.PictureInPictureAlt,
                    label = "Mini Player",
                    shortcut = if (DesktopPlatform.isMac) "⌘M" else "Ctrl+M",
                    accent = accentBright,
                ) {
                    DesktopTrayFlyout.hide()
                    DesktopTrayMenu.triggerToggleMiniPlayer()
                }
                TrayActionRow(
                    icon = Icons.Rounded.Minimize,
                    label = DesktopStrings["d_minimize_to_tray", "Minimize to Tray"],
                    accent = accentBright,
                ) {
                    DesktopTrayFlyout.hide()
                    DesktopTrayMenu.triggerMinimizeToTray()
                }
                TrayActionRow(
                    icon = Icons.Rounded.Settings,
                    label = DesktopStrings["settings", "Settings"],
                    accent = accentBright,
                ) {
                    DesktopTrayFlyout.hide()
                    DesktopTrayMenu.triggerOpenSettings()
                }

                HorizontalDivider(
                    Modifier.padding(vertical = 4.dp, horizontal = 6.dp),
                    thickness = 0.5.dp,
                    color = Color.White.copy(alpha = 0.14f),
                )

                TrayActionRow(
                    icon = Icons.Rounded.Close,
                    label = DesktopStrings["d_quit_violence", "Quit Violence"],
                    accent = Color(0xFFFF6961),
                    destructive = true,
                ) {
                    DesktopTrayFlyout.hide()
                    DesktopTrayMenu.triggerQuit()
                }
            }
        }
    }
}

@Composable
private fun TrayTransportButton(
    icon: ImageVector,
    description: String,
    onClick: () -> Unit,
) {
    val interaction = remember { MutableInteractionSource() }
    val hovered by interaction.collectIsHoveredAsState()
    Box(
        Modifier
            .size(30.dp)
            .clip(CircleShape)
            .background(if (hovered) Color.White.copy(alpha = 0.14f) else Color.Transparent)
            .hoverable(interaction)
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Icon(icon, description, tint = Color.White.copy(alpha = if (hovered) 1f else 0.88f), modifier = Modifier.size(18.dp))
    }
}

@Composable
private fun TrayHeroPlayButton(
    isPlaying: Boolean,
    accentBright: Color,
    accentDark: Color,
    backdrop: Backdrop,
    onClick: () -> Unit,
) {
    val interaction = remember { MutableInteractionSource() }
    val hovered by interaction.collectIsHoveredAsState()
    Box(
        Modifier
            .size(36.dp)
            .drawBehind {
                drawCircle(
                    color = accentDark.copy(alpha = if (hovered) 0.42f else 0.28f),
                    radius = 21.dp.toPx(),
                    center = center,
                )
            }
            .desktopLiquidPanel(
                shape = CircleShape,
                backdrop = backdrop,
                surfaceTint = accentBright.copy(alpha = if (hovered) 0.88f else 0.76f),
                blurRadius = 8.dp,
                refractionHeight = 6.dp,
                refractionAmount = 10.dp,
                withShadow = false,
            )
            .hoverable(interaction)
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            imageVector = if (isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
            contentDescription = if (isPlaying) "Pause" else "Play",
            tint = Color.White,
            modifier = Modifier.size(20.dp),
        )
    }
}

@Composable
private fun TrayActionRow(
    icon: ImageVector,
    label: String,
    accent: Color,
    shortcut: String? = null,
    destructive: Boolean = false,
    onClick: () -> Unit,
) {
    val interaction = remember { MutableInteractionSource() }
    val hovered by interaction.collectIsHoveredAsState()
    val bg = when {
        hovered && destructive -> Color(0xFFFF453A).copy(alpha = 0.18f)
        hovered -> Color.White.copy(alpha = 0.12f)
        else -> Color.Transparent
    }
    Row(
        Modifier
            .fillMaxWidth()
            .height(34.dp)
            .clip(RoundedCornerShape(10.dp))
            .background(bg)
            .hoverable(interaction)
            .clickable(onClick = onClick)
            .padding(horizontal = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = when {
                hovered && destructive -> Color(0xFFFF6961)
                hovered -> accent
                else -> Color.White.copy(alpha = 0.72f)
            },
            modifier = Modifier.size(16.dp),
        )
        Spacer(Modifier.width(10.dp))
        Text(
            text = label,
            color = when {
                hovered && destructive -> Color(0xFFFF8594)
                hovered -> Color.White
                else -> Color.White.copy(alpha = 0.90f)
            },
            fontSize = 12.5.sp,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f),
        )
        if (shortcut != null) {
            Box(
                Modifier
                    .clip(RoundedCornerShape(6.dp))
                    .background(Color.White.copy(alpha = 0.08f))
                    .border(0.5.dp, Color.White.copy(alpha = 0.14f), RoundedCornerShape(6.dp))
                    .padding(horizontal = 6.dp, vertical = 2.dp),
            ) {
                Text(
                    text = shortcut,
                    fontSize = 10.sp,
                    color = if (hovered) accent else Color.White.copy(alpha = 0.65f),
                )
            }
        }
    }
}
