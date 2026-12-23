package com.music.violence.ui.replay

import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.MutableState
import com.music.violence.ui.components.GlassBottomSheet

/**
 * The two things Replay draws over the whole window: its story cards, from the page [story] holds
 * while it holds one, and the sheet that shares a picture of the Replay while [sharing].
 *
 * Mounted at the root rather than inside the page's pane, because a story covers the window: on a
 * tablet the page is only the left half of the row, and a story laid out inside it would run
 * alongside the player instead of over it. And in a file of its own rather than in the app's root
 * composable, which is as large as one method is allowed to be.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ReplayOverlays(
    replay: ReplayState,
    story: MutableState<ReplayStoryPage?>,
    sharing: MutableState<Boolean>,
    /** The card the share sheet was asked for, or null for the whole Replay. */
    sharePage: MutableState<ReplayStoryPage?>,
    /** The signed-in account name embossed on the shared card. */
    holder: String,
) {
    val summary = replay.summary?.takeUnless { it.isEmpty } ?: return
    story.value?.let { start ->
        ReplayStories(
            summary = summary,
            start = start,
            onClose = { story.value = null },
            onShare = { card ->
                sharePage.value = card
                sharing.value = true
            },
            paused = sharing.value,
        )
    }
    if (sharing.value) {
        GlassBottomSheet(
            onDismissRequest = { sharing.value = false },
            // Straight to full height. The sheet is a picture and two buttons, and half-open it
            // showed the picture with both buttons below the fold — a sheet whose only two
            // controls need a drag to reach.
            sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
            containerColor = MaterialTheme.colorScheme.background,
        ) {
            ReplayShareSheet(
                summary = summary,
                holder = holder,
                memberSince = replay.memberSince,
                page = sharePage.value,
                onDismiss = { sharing.value = false },
            )
        }
    }
}
