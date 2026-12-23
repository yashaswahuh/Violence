package com.music.violence.ui.violencestyle

import androidx.compose.foundation.shape.CornerBasedShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier

/**
 * Desktop's counterpart to `:sharedUi`'s `LocalPageGlass`: provides true refractive Liquid Glass
 * for panes/buttons that sit on top of the page (sampling the background behind the page).
 */
val LocalPageGlass =
    staticCompositionLocalOf<(@Composable (shape: CornerBasedShape, onClick: (() -> Unit)?) -> Modifier?)?> { null }

/**
 * Applies true Liquid Glass from [LocalPageGlass] when available, or falls back to
 * [desktopPaintedGlassFallback].
 */
@Composable
fun Modifier.pageGlass(
    shape: CornerBasedShape,
    light: Boolean = false,
    onClick: (() -> Unit)? = null,
): Modifier {
    val liquid = LocalPageGlass.current?.invoke(shape, onClick)
    if (liquid != null) return then(liquid)
    return desktopLiquidPageTile(shape = shape, onClick = onClick)
}
