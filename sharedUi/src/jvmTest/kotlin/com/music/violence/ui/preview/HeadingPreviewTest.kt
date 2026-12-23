package com.music.violence.ui.preview

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.platform.Font
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import com.music.violence.ui.violencestyle.LocalViolenceShared
import com.music.violence.ui.violencestyle.ViolenceSectionHeader
import com.music.violence.ui.violencestyle.ViolenceSharedStyle
import java.io.File
import kotlin.test.Test
import org.jetbrains.skia.EncodedImageFormat

/**
 * Draws the real Home heading, the "TOP PICKS for You" rule and the "RECENTS" rule to PNG files on
 * this PC, with Compose Desktop, so the design can be looked at without a phone. Runs only when the
 * environment variable VIOLENCE_PREVIEWS is 1. Output: ../fork-docs/card-previews/home-heading-*.png.
 * These are JVM renders on a made-up background, not device screenshots.
 */
@OptIn(ExperimentalComposeUiApi::class)
class HeadingPreviewTest {

    private fun font(name: String, style: FontStyle = FontStyle.Normal): FontFamily =
        FontFamily(Font(File("../app/src/main/res/font/$name"), FontWeight.W400, style))

    private fun style(accent: Color, textAccent: Color, neutral: Boolean = false, motion: Boolean = false): ViolenceSharedStyle {
        val serif = FontFamily(
            Font(File("../app/src/main/res/font/vs_bodoni_moda.ttf"), FontWeight.W400, FontStyle.Normal),
            Font(File("../app/src/main/res/font/vs_bodoni_moda_italic.ttf"), FontWeight.W400, FontStyle.Italic),
        )
        val display = TextStyle(fontFamily = serif, fontWeight = FontWeight.W400, fontSize = 36.sp, lineHeight = 40.sp, letterSpacing = 0.01.em)
        return ViolenceSharedStyle(
            accent = accent,
            accentSoft = accent.copy(alpha = 0.6f),
            textAccent = textAccent,
            neutral = neutral,
            strength = 0.62f,
            displayCaps = display,
            displayItalic = display.copy(fontStyle = FontStyle.Italic),
            sectionCaps = display.copy(fontSize = 24.sp, lineHeight = 28.sp, letterSpacing = 0.02.em),
            cardTitleCaps = display.copy(fontSize = 20.sp, lineHeight = 24.sp, letterSpacing = 0.02.em),
            label = TextStyle(fontFamily = font("vs_inter.ttf"), fontSize = 13.sp, lineHeight = 16.sp),
            motion = motion,
        )
    }

    private fun render(name: String, ground: Color, shared: ViolenceSharedStyle?, atMillis: Long = 0) {
        val scene = ImageComposeScene(width = 1080, height = 760, density = Density(2.75f)) {
            MaterialTheme(colorScheme = darkColorScheme()) {
                CompositionLocalProvider(LocalViolenceShared provides shared) {
                    Column(
                        Modifier
                            .fillMaxSize()
                            .background(Brush.verticalGradient(listOf(ground, Color(0xFF0B0506))))
                            .padding(top = 24.dp),
                    ) {
                        // (the wordmark is no longer previewed)
                        if (shared != null) {
                            ViolenceSectionHeader("Top Picks for You", "", null, "Show all", true, shared)
                            ViolenceSectionHeader("Recents", "", null, "Show all", false, shared)
                        }
                    }
                }
            }
        }
        try {
            scene.render(0L)
            val image = scene.render(atMillis * 1_000_000L)
            val bytes = image.encodeToData(EncodedImageFormat.PNG)!!.bytes
            val out = File("../fork-docs/card-previews/$name.png")
            out.parentFile.mkdirs()
            out.writeBytes(bytes)
        } finally {
            scene.close()
        }
    }

    @Test
    fun headings() {
        if (System.getenv("VIOLENCE_PREVIEWS") != "1") return
        render("home-heading-red", Color(0xFF5A1A1E), style(Color(0xFFFF5A5F), Color(0xFFFFB4B0), motion = true), atMillis = 1100)
        render("home-heading-blue", Color(0xFF14264F), style(Color(0xFF4C8DFF), Color(0xFFB3CCFF), motion = true), atMillis = 2000)
        render("home-heading-amber", Color(0xFF4A3010), style(Color(0xFFFFB02E), Color(0xFFFFDDA0), motion = true), atMillis = 600)
        render("home-heading-neutral", Color(0xFF1E1E22), style(Color.White, Color.White, neutral = true))
        render("home-heading-off", Color(0xFF5A1A1E), null)
    }
}
