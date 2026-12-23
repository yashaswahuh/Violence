package com.music.violence.ui.violencestyle

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawOutline
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/*
 * Pixelfall's hero cards stand off the page instead of lying flat on it: a soft shadow that carries the
 * song's colour, and, over the picture, a sheen at the top and a lit edge. Everything here returns the
 * receiver unchanged while Pixelfall is off, so no other look moves.
 */

/** Corner of a hero card under Pixelfall. */
val PixelfallHeroCornerDp: Dp = 22.dp

/** How far the shadow of a lifted card reaches; a row that holds such cards leaves this much room round them. */
val PixelfallLiftReach: Dp = 18.dp

/** The shadow under a card: the colour of the page's glow, strongest underneath. Apply before the clip. */
@Composable
fun Modifier.pixelfallLift(shape: Shape): Modifier {
    val pixelfall = LocalViolencePixelfall.current ?: return this
    val glow = Color(pixelfall.palette.vivid)
    return shadow(
        elevation = 14.dp,
        shape = shape,
        clip = false,
        ambientColor = glow.copy(alpha = 0.55f),
        spotColor = glow.copy(alpha = 0.9f),
    )
}

/** The light on the card itself: a sheen along the top and a one-pixel lit edge. Apply after the clip. */
@Composable
fun Modifier.pixelfallSheen(shape: Shape): Modifier {
    if (LocalViolencePixelfall.current == null) return this
    return drawWithCache {
        val outline = shape.createOutline(size, layoutDirection, this)
        val sheen = Brush.verticalGradient(
            0f to Color.White.copy(alpha = 0.16f),
            0.32f to Color.White.copy(alpha = 0.04f),
            0.5f to Color.Transparent,
            startY = 0f,
            endY = size.height,
        )
        val edge = Brush.linearGradient(
            0f to Color.White.copy(alpha = 0.55f),
            0.45f to Color.White.copy(alpha = 0.08f),
            1f to Color.White.copy(alpha = 0.26f),
            start = Offset.Zero,
            end = Offset(size.width, size.height),
        )
        val stroke = Stroke(1.2.dp.toPx())
        onDrawWithContent {
            drawContent()
            drawOutline(outline, sheen)
            drawOutline(outline, edge, style = stroke)
        }
    }
}
