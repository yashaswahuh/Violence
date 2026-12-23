package com.music.violence.ui.violencestyle

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.shape.CornerBasedShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp

/**
 * The app's liquid glass for a pane that is part of the page, where it has some to give, bending
 * what falls behind the pane; with a click, a liquid glass button. Null in every other host, and it
 * gives null while glass is off or unsupported; the pane is then painted instead — see [pageGlass].
 */
val LocalPageGlass =
    staticCompositionLocalOf<(@Composable (shape: CornerBasedShape, onClick: (() -> Unit)?) -> Modifier?)?> { null }

/**
 * A pane of glass lying on the page, for the redesigned Library: the app's liquid glass where
 * [LocalPageGlass] gives it. Otherwise a painted one, with only as much of a veil as type needs, a
 * sheen coming down from its top and a rim that catches the light at two corners; [light] is that
 * pane for a light page, frosted pale to carry dark type. With [onClick] the pane is a button; leave
 * it null for a pane whose caller makes its own clickable.
 */
@Composable
fun Modifier.pageGlass(shape: CornerBasedShape, light: Boolean, onClick: (() -> Unit)? = null): Modifier {
    val liquid = LocalPageGlass.current?.invoke(shape, onClick)
    if (liquid != null) return then(liquid)
    return clip(shape)
        .background(if (light) LightVeil else DarkVeil)
        .background(if (light) LightSheen else DarkSheen)
        .border(1.dp, if (light) LightRim else DarkRim, shape)
        .then(if (onClick != null) Modifier.clickable(role = Role.Button, onClick = onClick) else Modifier)
}

private val DarkVeil = Color.Black.copy(alpha = 0.28f)
private val LightVeil = Color.White.copy(alpha = 0.40f)

private val DarkSheen = Brush.verticalGradient(
    listOf(Color.White.copy(alpha = 0.09f), Color.White.copy(alpha = 0.01f)),
)
private val LightSheen = Brush.verticalGradient(
    listOf(Color.White.copy(alpha = 0.30f), Color.White.copy(alpha = 0.06f)),
)

private val DarkRim = Brush.linearGradient(
    listOf(
        Color.White.copy(alpha = 0.40f),
        Color.White.copy(alpha = 0.07f),
        Color.White.copy(alpha = 0.20f),
    ),
)
private val LightRim = Brush.linearGradient(
    listOf(
        Color.White.copy(alpha = 0.95f),
        Color.Black.copy(alpha = 0.08f),
        Color.White.copy(alpha = 0.80f),
    ),
)
