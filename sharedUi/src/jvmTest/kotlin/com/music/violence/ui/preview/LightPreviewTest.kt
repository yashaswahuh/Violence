package com.music.violence.ui.preview

import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Alignment
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.platform.Font
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import com.music.violence.ui.violencestyle.AccentTokens
import com.music.violence.ui.violencestyle.BackgroundGeometry
import com.music.violence.ui.violencestyle.LocalViolenceLight
import com.music.violence.ui.violencestyle.LocalViolenceShared
import com.music.violence.ui.violencestyle.ViolenceSectionHeader
import com.music.violence.ui.violencestyle.ViolenceSharedStyle
import com.music.violence.ui.violencestyle.violenceCardRim
import java.io.File
import kotlin.test.Test
import org.jetbrains.skia.EncodedImageFormat

/**
 * The Home screen under Violence Style, light and dark, drawn with Compose Desktop on this PC. The shared
 * components are the real ones; the page, the glow, the hero card and the glass bar are stand-ins with
 * the same colour maths as the phone app. Runs only when VIOLENCE_PREVIEWS is 1.
 */
@OptIn(ExperimentalComposeUiApi::class)
class LightPreviewTest {

    private val serif = FontFamily(
        Font(File("../app/src/main/res/font/vs_bodoni_moda.ttf"), FontWeight.W400, FontStyle.Normal),
        Font(File("../app/src/main/res/font/vs_bodoni_moda_italic.ttf"), FontWeight.W400, FontStyle.Italic),
    )
    private val inter = FontFamily(Font(File("../app/src/main/res/font/vs_inter.ttf"), FontWeight.W400, FontStyle.Normal))
    private val ink = Color(0xFF16131C)

    private fun shared(argb: Int, light: Boolean): ViolenceSharedStyle {
        val t = AccentTokens.from(argb)
        val display = TextStyle(fontFamily = serif, fontWeight = FontWeight.W400, fontSize = 36.sp, lineHeight = 40.sp, letterSpacing = 0.01.em)
        return ViolenceSharedStyle(
            accent = Color(t.accent),
            accentSoft = Color(t.accentSoft),
            textAccent = Color(if (light) t.textAccentOnLight else t.textAccent),
            neutral = t.neutral,
            strength = 0.62f,
            displayCaps = display,
            displayItalic = display.copy(fontStyle = FontStyle.Italic),
            sectionCaps = display.copy(fontSize = 24.sp, lineHeight = 28.sp, letterSpacing = 0.02.em),
            cardTitleCaps = display.copy(fontSize = 20.sp, lineHeight = 24.sp, letterSpacing = 0.02.em),
            label = TextStyle(fontFamily = inter, fontSize = 13.sp, lineHeight = 16.sp),
            motion = false,
            light = light,
            ink = if (light) ink else Color.White,
        )
    }

    private fun render(name: String, argb: Int, light: Boolean) {
        val tokens = AccentTokens.from(argb)
        val style = shared(argb, light)
        val glow = if (light) lerp(Color(tokens.glowColor), Color.White, 0.30f) else Color(tokens.glowColor)
        val base = Color(if (light) BackgroundGeometry.baseColorLight(tokens.glowColor) else BackgroundGeometry.baseColor(tokens.glowColor))
        val glowAlpha = if (light) 0.62f * 0.62f else 0.62f
        val scene = ImageComposeScene(width = 1080, height = 1740, density = Density(2.75f)) {
            MaterialTheme(colorScheme = if (light) lightColorScheme(background = base, onBackground = ink) else darkColorScheme()) {
                CompositionLocalProvider(LocalViolenceShared provides style, LocalViolenceLight provides light) {
                    Box(
                        Modifier
                            .fillMaxSize()
                            .background(base)
                            .drawBehind {
                                drawCircle(
                                    Brush.radialGradient(0f to glow.copy(alpha = glowAlpha), 1f to Color.Transparent, center = Offset(size.width * 0.15f, size.height * 0.05f), radius = size.width * 0.95f),
                                    radius = size.width * 0.95f, center = Offset(size.width * 0.15f, size.height * 0.05f),
                                )
                                drawCircle(
                                    Brush.radialGradient(0f to glow.copy(alpha = glowAlpha * 0.7f), 1f to Color.Transparent, center = Offset(size.width * 0.95f, size.height * 0.35f), radius = size.width * 0.8f),
                                    radius = size.width * 0.8f, center = Offset(size.width * 0.95f, size.height * 0.35f),
                                )
                            },
                    ) {
                        Column(Modifier.fillMaxSize().padding(top = 36.dp)) {
                            Text(
                                "VIOLENCE",
                                style = TextStyle(fontFamily = inter, fontSize = 26.sp, fontWeight = FontWeight.Medium, letterSpacing = 0.42.em),
                                color = MaterialTheme.colorScheme.onBackground,
                                modifier = Modifier.padding(start = 20.dp, bottom = 14.dp, top = 8.dp),
                            )
                            ViolenceSectionHeader("Top Picks for You", "", null, "Show all", true, style)
                            // The hero card: artwork with its own dark scrim, so its type stays white in both.
                            val shape = RoundedCornerShape(26.dp)
                            Box(
                                Modifier
                                    .padding(horizontal = 28.dp, vertical = 6.dp)
                                    .width(230.dp)
                                    .height(250.dp)
                                    .violenceCardRim(style, true, shape)
                                    .background(Brush.verticalGradient(listOf(Color(0xFFE9A15C), Color(0xFF8A3E22), Color(0xFF2A1410))), shape),
                            ) {
                                Column(Modifier.align(Alignment.BottomStart).padding(16.dp)) {
                                    Text("New from Seedhe Maut", fontFamily = inter, fontSize = 13.sp, color = Color.White.copy(alpha = 0.8f))
                                    Text("BUZZ", fontFamily = serif, fontSize = 26.sp, color = Color.White)
                                    Text("Single · 2026", fontFamily = inter, fontSize = 13.sp, color = Color.White.copy(alpha = 0.7f))
                                }
                            }
                            Spacer(Modifier.height(10.dp))
                            ViolenceSectionHeader("Recents", "", null, "Show all", false, style)
                            for ((t, a) in listOf("Roshni" to "Bharg, Chaar Diwaari", "11K" to "Seedhe Maut")) {
                                Row(Modifier.fillMaxWidth().padding(horizontal = 28.dp, vertical = 5.dp), verticalAlignment = Alignment.CenterVertically) {
                                    Box(Modifier.size(48.dp).background(lerp(Color(tokens.accent), Color.Black, 0.35f), RoundedCornerShape(9.dp)))
                                    Spacer(Modifier.width(12.dp))
                                    Column {
                                        Text(t, fontFamily = inter, fontSize = 16.sp, color = MaterialTheme.colorScheme.onBackground)
                                        Text(a, fontFamily = inter, fontSize = 14.sp, color = style.ink.copy(alpha = 0.6f))
                                    }
                                }
                            }
                        }
                        // A glass bar with the accent capsule, in the colours the phone app uses.
                        val tintBase = if (light) 0xFFF6F6FA.toInt() else 0xFF101018.toInt()
                        fun mix(a: Int, b: Int) = (a + (b - a) * 0.12f).toInt()
                        val tint = Color(
                            255 shl 24 or
                                (mix((tintBase shr 16) and 255, (tokens.accent shr 16) and 255) shl 16) or
                                (mix((tintBase shr 8) and 255, (tokens.accent shr 8) and 255) shl 8) or
                                mix(tintBase and 255, tokens.accent and 255),
                        ).copy(alpha = if (light) 0.58f else 0.45f)
                        val edge = if (light) Brush.verticalGradient(listOf(Color.Black.copy(alpha = 0.10f), Color(tokens.accent).copy(alpha = 0.22f)))
                        else Brush.verticalGradient(listOf(Color.White.copy(alpha = 0.22f), Color(tokens.accent).copy(alpha = 0.14f)))
                        Row(
                            Modifier
                                .align(Alignment.BottomCenter)
                                .padding(bottom = 24.dp, start = 20.dp, end = 20.dp)
                                .fillMaxWidth()
                                .height(64.dp)
                                .background(tint, RoundedCornerShape(32.dp))
                                .border(0.75.dp, edge, RoundedCornerShape(32.dp))
                                .padding(horizontal = 8.dp),
                            horizontalArrangement = Arrangement.SpaceEvenly,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Box(Modifier.background(Color(tokens.accent).copy(alpha = 0.30f), RoundedCornerShape(26.dp)).padding(horizontal = 22.dp, vertical = 10.dp)) {
                                Text("Home", fontFamily = inter, fontSize = 13.sp, color = MaterialTheme.colorScheme.onBackground)
                            }
                            Text("Explore", fontFamily = inter, fontSize = 13.sp, color = MaterialTheme.colorScheme.onBackground.copy(alpha = 0.7f))
                            Text("Library", fontFamily = inter, fontSize = 13.sp, color = MaterialTheme.colorScheme.onBackground.copy(alpha = 0.7f))
                        }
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
    fun lightAndDark() {
        if (System.getenv("VIOLENCE_PREVIEWS") != "1") return
        render("home-light-pink", 0xFFE04A9B.toInt(), light = true)
        render("home-light-blue", 0xFF3F7BFF.toInt(), light = true)
        render("home-light-orange", 0xFFF28C28.toInt(), light = true)
        render("home-dark-pink", 0xFFE04A9B.toInt(), light = false)
    }
}
