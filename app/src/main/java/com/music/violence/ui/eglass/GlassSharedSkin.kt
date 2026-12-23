/*
 * Enhanced Liquid Glass: the controls the shared UI module draws, in this glass.
 */
package com.music.violence.ui.eglass

import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.music.violence.ui.components.SharedWidgetSkin

object GlassSharedSkin : SharedWidgetSkin {
    @Composable
    override fun SegmentedControl(
        options: List<String>,
        selectedIndex: Int,
        onSelect: (Int) -> Unit,
        modifier: Modifier,
        enabled: Boolean,
    ) {
        GlassTabs(options, selectedIndex, onSelect, modifier, enabled)
    }

    @Composable
    override fun TextField(
        value: String,
        onValueChange: (String) -> Unit,
        placeholder: String,
        modifier: Modifier,
        enabled: Boolean,
        isPassword: Boolean,
        keyboardOptions: KeyboardOptions,
        keyboardActions: KeyboardActions,
    ) {
        GlassTextField(
            value = value,
            onValueChange = onValueChange,
            modifier = modifier,
            placeholder = placeholder,
            enabled = enabled,
            isPassword = isPassword,
            keyboardOptions = keyboardOptions,
            keyboardActions = keyboardActions,
        )
    }

    @Composable
    override fun SearchField(
        query: String,
        onQueryChange: (String) -> Unit,
        onSubmit: () -> Unit,
        placeholder: String,
        focusRequester: FocusRequester,
        modifier: Modifier,
    ) {
        GlassSearch(query, onQueryChange, onSubmit, placeholder, modifier, focusRequester)
    }

    @Composable
    override fun SliderBar(
        position: () -> Float,
        held: Boolean,
        presence: () -> Float,
        modifier: Modifier,
        track: DrawScope.() -> Unit,
    ) {
        GlassThumbBar(position, held, presence, modifier, track = track)
    }

    @Composable
    override fun Card(
        modifier: Modifier,
        cornerRadius: Dp,
        contentPadding: Dp,
        content: @Composable ColumnScope.() -> Unit,
    ) {
        GlassCard(
            modifier = modifier,
            shape = RoundedCornerShape(cornerRadius),
            contentPadding = contentPadding,
            content = content,
        )
    }

    @Composable
    override fun PillButton(
        onClick: () -> Unit,
        modifier: Modifier,
        accent: Boolean,
        small: Boolean,
        content: @Composable RowScope.() -> Unit,
    ) {
        GlassSurfaceButton(
            onClick = onClick,
            modifier = modifier,
            tint = if (accent) MaterialTheme.colorScheme.primary.copy(alpha = 0.72f) else null,
            minHeight = if (small) 32.dp else 40.dp,
            contentPadding = if (small) PaddingValues(horizontal = 14.dp, vertical = 4.dp) else PaddingValues(horizontal = 18.dp, vertical = 6.dp),
            content = content,
        )
    }
}
