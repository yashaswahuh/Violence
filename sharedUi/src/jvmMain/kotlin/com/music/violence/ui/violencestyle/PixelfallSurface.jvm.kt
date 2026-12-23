package com.music.violence.ui.violencestyle

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.layer.GraphicsLayer

@Composable
actual fun PixelfallSurface(
    palette: PixelfallPalette,
    layout: PixelfallLayout,
    motion: StyleMotion,
    intensity: StyleIntensity,
    running: Boolean,
    modifier: Modifier,
    playing: Boolean,
    record: GraphicsLayer?,
    onRecorded: () -> Unit,
) {
    PixelfallSoftwareSurface(
        palette = palette,
        layout = layout,
        motion = motion,
        intensity = intensity,
        running = running,
        modifier = modifier,
        playing = playing,
        record = record,
        onRecorded = onRecorded,
    )
}
