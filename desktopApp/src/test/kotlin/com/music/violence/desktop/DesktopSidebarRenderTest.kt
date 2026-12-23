package com.music.violence.desktop

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.Modifier
import androidx.compose.ui.awt.ComposeWindow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.music.violence.ui.violencestyle.AccentTokens
import com.music.violence.ui.violencestyle.DesktopViolenceBackground
import com.music.violence.ui.violencestyle.LocalDesktopLiquidGlassEnabled
import com.music.violence.ui.violencestyle.LocalViolenceAccent
import com.music.violence.ui.violencestyle.LocalViolencePixelfall
import com.music.violence.ui.violencestyle.LocalViolenceStyle
import com.music.violence.ui.violencestyle.PixelfallPalette
import com.music.violence.ui.violencestyle.StyleIntensity
import com.music.violence.ui.violencestyle.StyleMotion
import com.music.violence.ui.violencestyle.StyleState
import com.music.violence.ui.violencestyle.ViolencePixelfall
import org.jetbrains.skia.Bitmap
import org.junit.Assert.assertTrue
import org.junit.Assume
import org.junit.Test
import java.awt.Dimension
import java.awt.GraphicsEnvironment
import javax.swing.SwingUtilities

class DesktopSidebarRenderTest {

    @Test
    fun sidebarAndContentRenderInImageComposeScene() {
        val styleState = StyleState.DISABLED.copy(pixelfall = true, motion = StyleMotion.SUBTLE, intensity = StyleIntensity.MEDIUM)
        val pixelfall = ViolencePixelfall(
            palette = PixelfallPalette(
                highlight = 0xFFFFB74D.toInt(),
                soft = 0xFF7E57C2.toInt(),
                vivid = 0xFFE53935.toInt(),
                deepGlow = 0xFF1A237E.toInt(),
                floor = 0xFF05050A.toInt(),
            ),
            motion = StyleMotion.SUBTLE,
            intensity = StyleIntensity.MEDIUM,
            running = true,
            playing = true,
        )
        val tokens = AccentTokens.from(0xFFFFFFFF.toInt())
        val scene = ImageComposeScene(width = 1400, height = 800, density = Density(1f)) {
            MaterialTheme(colorScheme = desktopColorScheme()) {
                CompositionLocalProvider(
                    LocalDesktopLiquidGlassEnabled provides true,
                    LocalViolenceStyle provides styleState,
                    LocalViolenceAccent provides tokens,
                    LocalViolencePixelfall provides pixelfall,
                ) {
                    DesktopFrame(
                        containerColor = Color(0xFF05050A),
                        backdrop = {
                            DesktopViolenceBackground(style = styleState, tokens = tokens, pixelfall = pixelfall)
                        },
                        topBar = { compact ->
                            DesktopOverlayTopBar(
                                compact = compact,
                                canGoBack = true, canGoForward = false,
                                onBack = {}, onForward = {}, accountAvatar = null,
                                onOpenAccounts = {}, partyInSession = false, partyMemberCount = 0,
                                onOpenListenTogether = {}, onOpenReceive = {}, onOpenProfile = {},
                            )
                        },
                        sidebar = {
                            DesktopSidebar(
                                destination = DesktopDestination.HOME,
                                settingsOpen = false, replayOpen = false, signedIn = false,
                                accountName = null, accountAvatar = null,
                                accountPlaylists = emptyList(), localPlaylists = emptyList(),
                                openedCollectionId = null, partyInSession = false, partyMemberCount = 0,
                                onDestinationSelected = {}, onOpenAccountPlaylist = {}, onOpenLocalPlaylist = {},
                                onOpenSettings = {}, onOpenReplay = {}, onOpenAccounts = {}, onOpenProfile = {},
                                onOpenListenTogether = {}, onOpenReceive = {},
                            )
                        },
                        bottomBar = { _ -> },
                        content = { pad ->
                            Box(Modifier.fillMaxSize().padding(pad)) {
                                Text("HOME CONTENT MARKER", color = Color.White, fontSize = 28.sp)
                            }
                        },
                    )
                }
            }
        }
        try {
            scene.render(0L)
            scene.render(16_000_000L)
            val image = scene.render(32_000_000L)
            val bitmap = Bitmap.makeFromImage(image)
            try {
                var sidebarBright = 0
                var contentWhite = 0
                for (y in 20 until 780 step 2) {
                    for (x in 16 until 250 step 4) {
                        val c = bitmap.getColor(x, y)
                        if (((c shr 16) and 0xFF) > 130 && ((c shr 8) and 0xFF) > 130 && (c and 0xFF) > 130) sidebarBright++
                    }
                    for (x in 270 until 900 step 2) {
                        val c = bitmap.getColor(x, y)
                        if (((c shr 16) and 0xFF) > 200 && ((c shr 8) and 0xFF) > 200 && (c and 0xFF) > 200) contentWhite++
                    }
                }
                assertTrue("sidebarBright=$sidebarBright contentWhite=$contentWhite", sidebarBright > 20 && contentWhite > 15)
            } finally {
                bitmap.close()
                image.close()
            }
        } finally {
            scene.close()
        }
    }

    @Test
    fun sidebarAndContentRenderOnDirect3D() {
        Assume.assumeFalse(GraphicsEnvironment.isHeadless())
        val styleState = StyleState.DISABLED.copy(pixelfall = true, motion = StyleMotion.SUBTLE, intensity = StyleIntensity.MEDIUM)
        val pixelfall = ViolencePixelfall(
            palette = PixelfallPalette(
                highlight = 0xFFFFB74D.toInt(),
                soft = 0xFF7E57C2.toInt(),
                vivid = 0xFFE53935.toInt(),
                deepGlow = 0xFF1A237E.toInt(),
                floor = 0xFF05050A.toInt(),
            ),
            motion = StyleMotion.SUBTLE,
            intensity = StyleIntensity.MEDIUM,
            running = true,
            playing = true,
        )
        val tokens = AccentTokens.from(0xFFFFFFFF.toInt())
        var win: ComposeWindow? = null
        try {
            SwingUtilities.invokeAndWait {
                val w = ComposeWindow()
                w.isUndecorated = true
                w.size = Dimension(1220, 780)
                w.setLocation(50, 50)
                w.setContent {
                    MaterialTheme(colorScheme = desktopColorScheme()) {
                        val fakeActions = DesktopWindowActions(minimize = {}, toggleMaximize = {}, close = {})
                        CompositionLocalProvider(
                            LocalDesktopLiquidGlassEnabled provides true,
                            LocalViolenceStyle provides styleState,
                            LocalViolenceAccent provides tokens,
                            LocalViolencePixelfall provides pixelfall,
                            LocalDesktopWindowActions provides fakeActions,
                        ) {
                            DesktopFrame(
                                containerColor = Color(0xFF05050A),
                                backdrop = {
                                    DesktopViolenceBackground(style = styleState, tokens = tokens, pixelfall = pixelfall)
                                },
                                topBar = { compact ->
                                    DesktopOverlayTopBar(
                                        compact = compact,
                                        canGoBack = true, canGoForward = false,
                                        onBack = {}, onForward = {}, accountAvatar = null,
                                        onOpenAccounts = {}, partyInSession = false, partyMemberCount = 0,
                                        onOpenListenTogether = {}, onOpenReceive = {}, onOpenProfile = {},
                                    )
                                },
                                sidebar = {
                                    DesktopSidebar(
                                        destination = DesktopDestination.HOME,
                                        settingsOpen = false, replayOpen = false, signedIn = false,
                                        accountName = null, accountAvatar = null,
                                        accountPlaylists = emptyList(), localPlaylists = emptyList(),
                                        openedCollectionId = null, partyInSession = false, partyMemberCount = 0,
                                        onDestinationSelected = {}, onOpenAccountPlaylist = {}, onOpenLocalPlaylist = {},
                                        onOpenSettings = {}, onOpenReplay = {}, onOpenAccounts = {}, onOpenProfile = {},
                                        onOpenListenTogether = {}, onOpenReceive = {},
                                    )
                                },
                                bottomBar = { _ -> },
                                content = { pad ->
                                    Box(Modifier.fillMaxSize().padding(pad)) {
                                        Text("HOME CONTENT MARKER", color = Color.White, fontSize = 28.sp)
                                    }
                                },
                            )
                        }
                    }
                }
                w.isVisible = true
                win = w
            }
            Thread.sleep(800)
            var shot: Bitmap? = null
            SwingUtilities.invokeAndWait {
                fun findSkiaLayer(c: java.awt.Component): org.jetbrains.skiko.SkiaLayer? {
                    if (c is org.jetbrains.skiko.SkiaLayer) return c
                    if (c is java.awt.Container) {
                        for (child in c.components) findSkiaLayer(child)?.let { return it }
                    }
                    return null
                }
                val layer = findSkiaLayer(win!!)
                layer?.renderImmediately()
                shot = layer?.screenshot()
            }
            val bmp = shot ?: error("screenshot null")
            try {
                var sidebarBright = 0
                var contentWhite = 0
                var contentColorPx = 0
                for (y in 20 until 750 step 2) {
                    for (x in 16 until 250 step 2) {
                        val rgb = bmp.getColor(x, y)
                        val r = (rgb shr 16) and 0xFF
                        val g = (rgb shr 8) and 0xFF
                        val b = rgb and 0xFF
                        if (r > 200 && g > 200 && b > 200) sidebarBright++
                    }
                    for (x in 270 until 900 step 2) {
                        val rgb = bmp.getColor(x, y)
                        val r = (rgb shr 16) and 0xFF
                        val g = (rgb shr 8) and 0xFF
                        val b = rgb and 0xFF
                        if (r > 200 && g > 200 && b > 200) contentWhite++
                        if (r > 40 || g > 40 || b > 40) contentColorPx++
                    }
                }
                println("D3D CHECK: sidebarBright=$sidebarBright contentWhite=$contentWhite contentColorPx=$contentColorPx")
                assertTrue(
                    "D3D CHECK failed: sidebarBright=$sidebarBright contentWhite=$contentWhite contentColorPx=$contentColorPx",
                    sidebarBright > 20 && contentWhite > 15 && contentColorPx > 500,
                )
            } finally {
                bmp.close()
            }
        } finally {
            win?.let { w -> SwingUtilities.invokeAndWait { w.dispose() } }
        }
    }
}
