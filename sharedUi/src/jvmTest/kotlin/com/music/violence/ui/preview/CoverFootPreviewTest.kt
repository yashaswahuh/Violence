package com.music.violence.ui.preview

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.toComposeImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import java.io.File
import kotlin.test.Test
import org.jetbrains.skia.EncodedImageFormat

/**
 * The foot of a full-screen cover on an album page, scrolled the way the phone screenshot is: the page has the
 * accent glow on it, and the cover fades either into a solid copy of the page colour (the old fade, which has
 * a straight edge where the glow meets it) or into the page itself (the new one). Runs only when
 * VIOLENCE_PREVIEWS is 1 and VIOLENCE_COVER names a picture.
 */
@OptIn(ExperimentalComposeUiApi::class)
class CoverFootPreviewTest {

    private val wash = Color(0xFF3A3722)
    private val glow = Color(0xFFD9B04A)

    private fun render(name: String, toPage: Boolean, cover: androidx.compose.ui.graphics.ImageBitmap) {
        val scene = ImageComposeScene(width = 722, height = 1100, density = Density(1f)) {
            Box(
                Modifier
                    .fillMaxSize()
                    .background(wash)
                    .drawBehind {
                        // The page's glow: from the top edge, wide, fading out.
                        drawRect(
                            Brush.radialGradient(
                                0f to glow.copy(alpha = 0.30f),
                                0.5f to glow.copy(alpha = 0.135f),
                                1f to glow.copy(alpha = 0f),
                                center = Offset(size.width / 2f, 0f),
                                radius = size.width * 1.1f,
                            ),
                        )
                    },
            ) {
                // The cover, scrolled up so its foot sits near the top of the screen.
                Box(
                    Modifier
                        .fillMaxWidth()
                        .height(866.dp)
                        .offset(y = (-500).dp)
                        .then(
                            if (toPage) {
                                Modifier
                                    .graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }
                                    .drawWithContent {
                                        drawContent()
                                        drawRect(
                                            Brush.verticalGradient(
                                                0.45f to Color.Black,
                                                0.65f to Color.Black.copy(alpha = 0.70f),
                                                0.82f to Color.Black.copy(alpha = 0.28f),
                                                0.94f to Color.Black.copy(alpha = 0.05f),
                                                1.00f to Color.Transparent,
                                            ),
                                            blendMode = BlendMode.DstIn,
                                        )
                                    }
                            } else {
                                Modifier
                            },
                        ),
                ) {
                    Image(cover, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
                    if (!toPage) {
                        Box(
                            Modifier.fillMaxSize().background(
                                Brush.verticalGradient(
                                    0.45f to Color.Transparent,
                                    0.65f to wash.copy(alpha = 0.30f),
                                    0.82f to wash.copy(alpha = 0.72f),
                                    0.94f to wash.copy(alpha = 0.95f),
                                    1.00f to wash,
                                ),
                            ),
                        )
                    }
                }
            }
        }
        try {
            scene.render(0L)
            val bytes = scene.render(0L).encodeToData(EncodedImageFormat.PNG)!!.bytes
            File("../fork-docs/card-previews/$name.png").apply { parentFile.mkdirs() }.writeBytes(bytes)
        } finally {
            scene.close()
        }
    }

    @Test
    fun foot() {
        if (System.getenv("VIOLENCE_PREVIEWS") != "1") return
        val cover = org.jetbrains.skia.Image.makeFromEncoded(File(System.getenv("VIOLENCE_COVER") ?: return).readBytes()).toComposeImageBitmap()
        render("cover-foot-old", toPage = false, cover = cover)
        render("cover-foot-new", toPage = true, cover = cover)
    }
}
