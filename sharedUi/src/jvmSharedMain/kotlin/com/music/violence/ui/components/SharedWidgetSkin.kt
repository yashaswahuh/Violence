package com.music.violence.ui.components

import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.runtime.Composable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/**
 * Another drawing of the few controls this module shares between apps.
 *
 * The phone provides one while Enhanced Liquid Glass is on, so that the pickers,
 * fields and bars written here wear the same glass as the rest of it. Nothing
 * else provides one, and every control draws itself as before.
 */
interface SharedWidgetSkin {
    @Composable
    fun SegmentedControl(
        options: List<String>,
        selectedIndex: Int,
        onSelect: (Int) -> Unit,
        modifier: Modifier,
        enabled: Boolean,
    )

    @Composable
    fun TextField(
        value: String,
        onValueChange: (String) -> Unit,
        placeholder: String,
        modifier: Modifier,
        enabled: Boolean,
        isPassword: Boolean,
        keyboardOptions: KeyboardOptions,
        keyboardActions: KeyboardActions,
    )

    @Composable
    fun SearchField(
        query: String,
        onQueryChange: (String) -> Unit,
        onSubmit: () -> Unit,
        placeholder: String,
        focusRequester: FocusRequester,
        modifier: Modifier,
    )

    /**
     * A bar with a thumb on it.
     *
     * @param position where the thumb sits, 0..1.
     * @param held whether a finger is on the bar.
     * @param presence 0..1, how much of a thumb there is; none while the bar is busy.
     * @param track draws the bar itself, centred in whatever size it is given.
     */
    @Composable
    fun SliderBar(
        position: () -> Float,
        held: Boolean,
        presence: () -> Float,
        modifier: Modifier,
        track: DrawScope.() -> Unit,
    )

    @Composable
    fun Card(
        modifier: Modifier = Modifier,
        cornerRadius: Dp = 24.dp,
        contentPadding: Dp = 0.dp,
        content: @Composable ColumnScope.() -> Unit,
    )

    @Composable
    fun PillButton(
        onClick: () -> Unit,
        modifier: Modifier = Modifier,
        accent: Boolean = false,
        small: Boolean = false,
        content: @Composable RowScope.() -> Unit,
    )
}

val LocalSharedWidgetSkin = staticCompositionLocalOf<SharedWidgetSkin?> { null }
