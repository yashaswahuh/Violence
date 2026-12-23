package com.music.violence.desktop

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.PlaylistPlay
import androidx.compose.material.icons.automirrored.rounded.QueueMusic
import androidx.compose.material.icons.rounded.Album
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.ContentPaste
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.Groups
import androidx.compose.material.icons.rounded.Insights
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.RemoveCircleOutline
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.isSecondaryPressed
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.music.violence.data.model.ShelfItem
import com.music.violence.ui.icons.ViolenceIcons
import com.music.violence.ui.profile.ProfileAvatar
import com.music.violence.ui.violencestyle.LocalDesktopBackgroundBackdrop
import com.music.violence.ui.violencestyle.LocalViolenceAccent
import com.music.violence.ui.violencestyle.LocalViolenceStyle
import com.music.violence.ui.violencestyle.desktopLightweightGlass
import com.music.violence.ui.violencestyle.desktopLiquidPanel
import com.music.violence.ui.violencestyle.isDesktopLiquidGlassActive
import com.music.violence.ui.violencestyle.violenceCapsuleGlowFor
import org.jetbrains.compose.resources.painterResource
import violence.desktopapp.generated.resources.Res
import violence.desktopapp.generated.resources.logo_mark

internal val DESKTOP_SIDEBAR_WIDTH = 252.dp
private const val HISTORY_KEY = "dest:HISTORY"
private const val DOWNLOADS_KEY = "dest:DOWNLOADS"
private const val LOCAL_MUSIC_KEY = "dest:LOCAL_MUSIC"

/**
 * Web-aligned frosted-glass navigation sidebar elevated with desktop-native library
 * shortcuts, playlist right-click actions, Listen Together presence, and window caption controls.
 */
@Composable
internal fun DesktopSidebar(
    destination: DesktopDestination,
    settingsOpen: Boolean,
    replayOpen: Boolean,
    signedIn: Boolean,
    accountName: String?,
    accountAvatar: String?,
    accountPlaylists: List<ShelfItem>,
    localPlaylists: List<DesktopPlaylist>,
    openedCollectionId: String?,
    partyInSession: Boolean,
    partyMemberCount: Int,
    onDestinationSelected: (DesktopDestination) -> Unit,
    onOpenAccountPlaylist: (ShelfItem) -> Unit,
    onOpenLocalPlaylist: (DesktopPlaylist) -> Unit,
    onOpenSettings: () -> Unit,
    onOpenReplay: () -> Unit,
    onOpenAccounts: () -> Unit,
    onOpenProfile: () -> Unit,
    onOpenListenTogether: () -> Unit,
    onOpenReceive: () -> Unit,
    onPlayAccountPlaylist: (ShelfItem, Boolean) -> Unit = { _, _ -> },
    onQueueAccountPlaylist: (ShelfItem, Boolean) -> Unit = { _, _ -> },
    onDownloadAccountPlaylist: (ShelfItem) -> Unit = {},
    onShareAccountPlaylist: (ShelfItem) -> Unit = {},
    onRenameAccountPlaylist: (ShelfItem) -> Unit = {},
    onDeleteAccountPlaylist: (ShelfItem) -> Unit = {},
    onPlayLocalPlaylist: (DesktopPlaylist, Boolean) -> Unit = { _, _ -> },
    onQueueLocalPlaylist: (DesktopPlaylist, Boolean) -> Unit = { _, _ -> },
    onDownloadLocalPlaylist: (DesktopPlaylist) -> Unit = {},
    onRenameLocalPlaylist: (DesktopPlaylist) -> Unit = {},
    onDeleteLocalPlaylist: (DesktopPlaylist) -> Unit = {},
) {
    val titleBarEnabled by DesktopTitleBarSetting.enabled.collectAsState()
    val inlineCaption = DesktopPlatform.drawsOwnWindowFrame && !titleBarEnabled
    val hiddenSidebar by DesktopSidebarVisibility.hidden.collectAsState()
    val queued by DesktopDownloadQueue.active.collectAsState()
    val userProfile by DesktopProfileManager.profile.collectAsState()

    val noModalOverlay = !settingsOpen && !replayOpen && openedCollectionId == null
    val style = LocalViolenceStyle.current
    val backdropActive by DesktopWindowBackdrop.active.collectAsState()
    val useSystemMaterial = backdropActive != DesktopBackdrop.OFF && !style.enabled && !style.pixelfall
    val floatingRail = !useSystemMaterial && (isDesktopLiquidGlassActive() || style.pixelfall || style.enabled)
    val railShape = RoundedCornerShape(22.dp)

    Box(
        Modifier
            .width(if (floatingRail) DESKTOP_SIDEBAR_WIDTH + 12.dp else DESKTOP_SIDEBAR_WIDTH)
            .fillMaxHeight()
            .then(
                if (floatingRail) {
                    Modifier.padding(start = 12.dp, top = 12.dp, bottom = 12.dp)
                } else {
                    Modifier
                },
            ),
    ) {
        if (floatingRail) {
            Box(Modifier.matchParentSize().desktopLiquidPanel(shape = railShape, withShadow = false))
        } else {
            Box(Modifier.matchParentSize().desktopWindowGlass(DesktopChromeEdge.END, fade = 0.07f))
        }
        Column(
            Modifier
                .fillMaxSize()
                .then(if (floatingRail) Modifier.clip(railShape) else Modifier),
        ) {
            if (inlineCaption) {
                DesktopTitleBarDragArea(Modifier.fillMaxWidth().height(SIDEBAR_CAPTION_HEIGHT)) {
                    Box(
                        Modifier
                            .fillMaxSize()
                            .padding(start = if (DesktopPlatform.isMac) 16.dp else 12.dp),
                        contentAlignment = Alignment.CenterStart,
                    ) {
                        DesktopWindowButtons()
                    }
                }
            }

            // Brand header matching Web's Sidebar ("V Violence")
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 16.dp, end = 14.dp, top = if (inlineCaption) 8.dp else 18.dp, bottom = 12.dp)
                    .clip(RoundedCornerShape(8.dp))
                    .clickable { onDestinationSelected(DesktopDestination.HOME) }
                    .padding(horizontal = 4.dp, vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Image(
                    painter = painterResource(Res.drawable.logo_mark),
                    contentDescription = "Violence",
                    modifier = Modifier.size(width = 24.dp, height = 16.dp),
                )
                Spacer(Modifier.width(9.dp))
                Text(
                    text = "Violence",
                    style = MaterialTheme.typography.titleLarge.copy(
                        fontSize = 19.sp,
                        fontWeight = FontWeight.Bold,
                        letterSpacing = (-0.2).sp,
                    ),
                    color = Color.White,
                )
            }

            // Scrollable navigation body (Primary + Library + Playlists)
            LazyColumn(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f)
                    .padding(horizontal = 12.dp),
                contentPadding = PaddingValues(bottom = 10.dp),
            ) {
                item(key = "nav-search") {
                    DesktopSidebarItem(
                        icon = ViolenceIcons.Search,
                        label = DesktopStrings["search", "Search"],
                        selected = noModalOverlay && destination == DesktopDestination.SEARCH,
                        trailingText = if (DesktopPlatform.isMac) "⌘F" else "Ctrl+F",
                        onClick = { onDestinationSelected(DesktopDestination.SEARCH) },
                    )
                }
                item(key = "nav-home") {
                    DesktopSidebarItem(
                        icon = ViolenceIcons.Home,
                        label = DesktopStrings["home", "Home"],
                        selected = noModalOverlay && destination == DesktopDestination.HOME,
                        onClick = { onDestinationSelected(DesktopDestination.HOME) },
                    )
                }
                item(key = "nav-new") {
                    DesktopSidebarItem(
                        icon = ViolenceIcons.Explore,
                        label = "New",
                        selected = noModalOverlay && (destination == DesktopDestination.NEW || destination == DesktopDestination.MOODS_ALL),
                        onClick = { onDestinationSelected(DesktopDestination.NEW) },
                    )
                }

                item(key = "header-library") {
                    SidebarSectionHeader("Library")
                }

                if (HISTORY_KEY !in hiddenSidebar) {
                    item(key = "nav-recent") {
                        DesktopSidebarItem(
                            icon = ViolenceIcons.Clock,
                            label = "Recently Played",
                            selected = noModalOverlay && destination == DesktopDestination.RECENTLY_PLAYED,
                            onHide = { DesktopSidebarVisibility.hide(HISTORY_KEY, "Recently Played") },
                            onClick = { onDestinationSelected(DesktopDestination.RECENTLY_PLAYED) },
                        )
                    }
                }
                if (signedIn) {
                    item(key = "nav-artists") {
                        DesktopSidebarItem(
                            icon = Icons.Rounded.Person,
                            label = DesktopStrings["artists", "Artists"],
                            selected = noModalOverlay && destination == DesktopDestination.LIBRARY_ARTISTS,
                            onClick = { onDestinationSelected(DesktopDestination.LIBRARY_ARTISTS) },
                        )
                    }
                    item(key = "nav-albums") {
                        DesktopSidebarItem(
                            icon = Icons.Rounded.Album,
                            label = DesktopStrings["albums", "Albums"],
                            selected = noModalOverlay && destination == DesktopDestination.LIBRARY_ALBUMS,
                            onClick = { onDestinationSelected(DesktopDestination.LIBRARY_ALBUMS) },
                        )
                    }
                    item(key = "nav-songs") {
                        DesktopSidebarItem(
                            icon = ViolenceIcons.MusicNote,
                            label = "Songs",
                            selected = noModalOverlay && destination == DesktopDestination.LIBRARY_SONGS,
                            onClick = { onDestinationSelected(DesktopDestination.LIBRARY_SONGS) },
                        )
                    }
                    item(key = "nav-made-for-you") {
                        DesktopSidebarItem(
                            icon = Icons.Rounded.AutoAwesome,
                            label = "Made for You",
                            selected = noModalOverlay && destination == DesktopDestination.MADE_FOR_YOU,
                            onClick = { onDestinationSelected(DesktopDestination.MADE_FOR_YOU) },
                        )
                    }
                }
                if (DOWNLOADS_KEY !in hiddenSidebar) {
                    item(key = "nav-downloads") {
                        DesktopSidebarItem(
                            icon = ViolenceIcons.Download,
                            label = if (queued.isEmpty()) DesktopStrings["downloads", "Downloads"] else "${DesktopStrings["downloads", "Downloads"]} · ${queued.size}",
                            selected = noModalOverlay && destination == DesktopDestination.DOWNLOADS,
                            onHide = { DesktopSidebarVisibility.hide(DOWNLOADS_KEY, "Downloads") },
                            onClick = { onDestinationSelected(DesktopDestination.DOWNLOADS) },
                        )
                    }
                }
                if (LOCAL_MUSIC_KEY !in hiddenSidebar) {
                    item(key = "nav-local") {
                        DesktopSidebarItem(
                            icon = Icons.Rounded.Folder,
                            label = DesktopStrings["local_music", "Local Music"],
                            selected = noModalOverlay && destination == DesktopDestination.LOCAL_MUSIC,
                            onHide = { DesktopSidebarVisibility.hide(LOCAL_MUSIC_KEY, "Local Music") },
                            onClick = { onDestinationSelected(DesktopDestination.LOCAL_MUSIC) },
                        )
                    }
                }
                item(key = "nav-replay") {
                    DesktopSidebarItem(
                        icon = Icons.Rounded.Insights,
                        label = "Replay",
                        selected = replayOpen,
                        onClick = onOpenReplay,
                    )
                }

                item(key = "header-playlists") {
                    SidebarSectionHeader("Playlists")
                }
                item(key = "nav-all-playlists") {
                    DesktopSidebarItem(
                        icon = ViolenceIcons.Library,
                        label = "All Playlists",
                        selected = noModalOverlay && destination == DesktopDestination.ALL_PLAYLISTS,
                        onClick = { onDestinationSelected(DesktopDestination.ALL_PLAYLISTS) },
                    )
                }

                val visibleAccount = accountPlaylists.filterNot { "account:${it.browseId}" in hiddenSidebar }
                val visibleLocal = localPlaylists.filterNot { "local:${it.id}" in hiddenSidebar }

                items(visibleAccount, key = { "account:${it.browseId}" }) { playlist ->
                    DesktopSidebarItem(
                        icon = Icons.AutoMirrored.Rounded.PlaylistPlay,
                        label = playlist.title,
                        selected = openedCollectionId == playlist.browseId,
                        onClick = { onOpenAccountPlaylist(playlist) },
                        onHide = {
                            DesktopSidebarVisibility.hide("account:${playlist.browseId}", playlist.title)
                        },
                        menuContent = { onDismiss ->
                            DesktopMenuRow(Icons.Rounded.PlayArrow, DesktopStrings["play", "Play"]) { onDismiss(); onPlayAccountPlaylist(playlist, false) }
                            DesktopMenuRow(ViolenceIcons.Shuffle, DesktopStrings["shuffle", "Shuffle"]) { onDismiss(); onPlayAccountPlaylist(playlist, true) }
                            DesktopMenuRow(Icons.AutoMirrored.Rounded.QueueMusic, DesktopStrings["play_next", "Play next"]) { onDismiss(); onQueueAccountPlaylist(playlist, true) }
                            DesktopMenuRow(ViolenceIcons.Queue, DesktopStrings["add_to_queue", "Add to queue"]) { onDismiss(); onQueueAccountPlaylist(playlist, false) }
                            DesktopMenuRow(ViolenceIcons.Download, DesktopStrings["download_all", "Download all"]) { onDismiss(); onDownloadAccountPlaylist(playlist) }
                            DesktopMenuRow(Icons.Rounded.Share, DesktopStrings["share", "Copy link"]) { onDismiss(); onShareAccountPlaylist(playlist) }
                            DesktopMenuRow(Icons.Rounded.Edit, DesktopStrings["rename", "Rename"]) { onDismiss(); onRenameAccountPlaylist(playlist) }
                            DesktopMenuRow(Icons.Rounded.Delete, DesktopStrings["delete", "Delete"]) { onDismiss(); onDeleteAccountPlaylist(playlist) }
                            DesktopMenuDivider()
                            DesktopMenuRow(Icons.Rounded.VisibilityOff, DesktopStrings["hide_from_sidebar", "Hide from sidebar"]) {
                                onDismiss()
                                DesktopSidebarVisibility.hide("account:${playlist.browseId}", playlist.title)
                            }
                        },
                    )
                }

                items(visibleLocal, key = { "local:${it.id}" }) { playlist ->
                    DesktopSidebarItem(
                        icon = Icons.AutoMirrored.Rounded.PlaylistPlay,
                        label = playlist.title,
                        selected = openedCollectionId == playlist.id,
                        onClick = { onOpenLocalPlaylist(playlist) },
                        onHide = { DesktopSidebarVisibility.hide("local:${playlist.id}", playlist.title) },
                        menuContent = { onDismiss ->
                            DesktopMenuRow(Icons.Rounded.PlayArrow, DesktopStrings["play", "Play"]) { onDismiss(); onPlayLocalPlaylist(playlist, false) }
                            DesktopMenuRow(ViolenceIcons.Shuffle, DesktopStrings["shuffle", "Shuffle"]) { onDismiss(); onPlayLocalPlaylist(playlist, true) }
                            DesktopMenuRow(Icons.AutoMirrored.Rounded.QueueMusic, DesktopStrings["play_next", "Play next"]) { onDismiss(); onQueueLocalPlaylist(playlist, true) }
                            DesktopMenuRow(ViolenceIcons.Queue, DesktopStrings["add_to_queue", "Add to queue"]) { onDismiss(); onQueueLocalPlaylist(playlist, false) }
                            DesktopMenuRow(ViolenceIcons.Download, DesktopStrings["download_all", "Download all"]) { onDismiss(); onDownloadLocalPlaylist(playlist) }
                            DesktopMenuRow(Icons.Rounded.Edit, DesktopStrings["rename", "Rename"]) { onDismiss(); onRenameLocalPlaylist(playlist) }
                            DesktopMenuRow(Icons.Rounded.Delete, DesktopStrings["delete", "Delete"]) { onDismiss(); onDeleteLocalPlaylist(playlist) }
                            DesktopMenuDivider()
                            DesktopMenuRow(Icons.Rounded.VisibilityOff, DesktopStrings["hide_from_sidebar", "Hide from sidebar"]) {
                                onDismiss()
                                DesktopSidebarVisibility.hide("local:${playlist.id}", playlist.title)
                            }
                        },
                    )
                }

                if (visibleAccount.isEmpty() && visibleLocal.isEmpty()) {
                    item(key = "empty-playlists") {
                        Text(
                            "Your playlists will appear here",
                            modifier = Modifier.padding(horizontal = 9.dp, vertical = 8.dp),
                            color = DesktopSecondary.copy(alpha = 0.68f),
                            style = MaterialTheme.typography.bodySmall,
                        )
                    }
                }
            }

            // Footer: Jam, Account/Profile, Utility icons + Settings, Restore hidden, Attribution
            Column(
                Modifier
                    .fillMaxWidth()
                    .padding(start = 12.dp, end = 12.dp, top = 6.dp, bottom = 14.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                HorizontalDivider(color = desktopChromeDivider())
                Spacer(Modifier.height(2.dp))
                if (hiddenSidebar.isNotEmpty()) {
                    DesktopSidebarRestoreRow(hiddenSidebar)
                }
                DesktopSidebarItem(
                    icon = Icons.Rounded.Groups,
                    label = if (partyInSession) "Listen Together · $partyMemberCount" else "Listen Together",
                    selected = false,
                    onClick = onOpenListenTogether,
                )

                // Account / Profile row
                val displayName = userProfile?.displayName?.takeIf { it.isNotBlank() }
                    ?: accountName?.takeIf { it.isNotBlank() }
                    ?: if (signedIn) "Account" else "Sign in"
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .desktopHoverFill(corner = 10.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .clickable(onClick = if (userProfile != null) onOpenProfile else onOpenAccounts)
                        .padding(horizontal = 8.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    if (userProfile != null) {
                        ProfileAvatar(
                            avatarId = userProfile!!.avatarId,
                            color = userProfile!!.color,
                            name = userProfile!!.displayName,
                            size = 24.dp,
                        )
                    } else if (accountAvatar != null) {
                        DesktopArtwork(
                            accountAvatar,
                            Modifier
                                .size(24.dp)
                                .clip(CircleShape)
                                .border(0.75.dp, Color.White.copy(alpha = 0.18f), CircleShape),
                            contentScale = ContentScale.Crop,
                            px = 96,
                        )
                    } else {
                        Box(
                            Modifier
                                .size(24.dp)
                                .clip(CircleShape)
                                .background(Color.White.copy(alpha = 0.12f)),
                            contentAlignment = Alignment.Center,
                        ) {
                            Icon(Icons.Rounded.Person, null, tint = Color.White.copy(alpha = 0.85f), modifier = Modifier.size(15.dp))
                        }
                    }
                    Spacer(Modifier.width(10.dp))
                    Text(
                        text = displayName,
                        color = Color.White.copy(alpha = 0.90f),
                        style = MaterialTheme.typography.bodyMedium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f),
                    )
                    DesktopToolbarButton(onClick = onOpenReceive, size = 28.dp) {
                        Icon(
                            Icons.Rounded.ContentPaste,
                            "Receive link",
                            tint = DesktopSecondary,
                            modifier = Modifier.size(16.dp),
                        )
                    }
                    DesktopToolbarButton(onClick = onOpenSettings, size = 28.dp) {
                        Icon(
                            Icons.Rounded.Settings,
                            DesktopStrings["settings", "Settings"],
                            tint = if (settingsOpen) Color.White else DesktopSecondary,
                            modifier = Modifier.size(17.dp),
                        )
                    }
                }

                Text(
                    text = "Fork of BitChord (GPL-3.0)",
                    color = Color.White.copy(alpha = 0.36f),
                    style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp),
                )
            }
        }
        if (!floatingRail) {
            Box(
                Modifier
                    .align(Alignment.CenterEnd)
                    .width(1.dp)
                    .fillMaxHeight()
                    .background(desktopChromeDivider()),
            )
        }
    }
}

@Composable
private fun SidebarSectionHeader(title: String) {
    Text(
        text = title,
        style = MaterialTheme.typography.labelMedium.copy(
            fontSize = 12.sp,
            fontWeight = FontWeight.SemiBold,
        ),
        color = DesktopSecondary.copy(alpha = 0.88f),
        modifier = Modifier.padding(start = 10.dp, end = 8.dp, top = 16.dp, bottom = 5.dp),
    )
}

@Composable
internal fun DesktopSidebarItem(
    icon: ImageVector,
    label: String,
    selected: Boolean,
    trailingText: String? = null,
    /** When set, a right-click offers to hide the row — see [DesktopSidebarVisibility]. */
    onHide: (() -> Unit)? = null,
    menuContent: (@Composable ColumnScope.(onDismiss: () -> Unit) -> Unit)? = null,
    onClick: () -> Unit,
) {
    val style = LocalViolenceStyle.current
    val tokens = LocalViolenceAccent.current
    var menuOpen by remember { mutableStateOf(false) }
    val itemBg = if (selected) {
        if (style.enabled || style.pixelfall) Color(tokens.accentSoft).copy(alpha = 0.82f)
        else Color.White.copy(alpha = 0.14f)
    } else Color.Transparent
    val iconTint = if (selected) {
        if (style.enabled || style.pixelfall) Color(tokens.accent) else Color(0xFFFA586A)
    } else DesktopSecondary
    val hasMenu = menuContent != null || onHide != null
    val sidebarShape = RoundedCornerShape(12.dp)
    Box {
        Row(
            Modifier
                .fillMaxWidth()
                .desktopHoverFill(corner = 12.dp)
                .then(
                    if (selected) {
                        Modifier.desktopLightweightGlass(
                            shape = sidebarShape,
                            fillColor = itemBg,
                            highlightAlpha = 0.65f,
                            borderAlpha = 0.20f,
                        )
                    } else {
                        Modifier.clip(sidebarShape)
                    },
                )
                .then(if (selected && (style.enabled || style.pixelfall)) Modifier.violenceCapsuleGlowFor(style, tokens, cornerRadius = 12.dp) else Modifier)
                .clickable(onClick = onClick)
                .then(
                    if (!hasMenu) Modifier
                    else Modifier.pointerInput(Unit) {
                        awaitPointerEventScope {
                            while (true) {
                                val event = awaitPointerEvent(PointerEventPass.Initial)
                                if (event.type == PointerEventType.Press && event.buttons.isSecondaryPressed) {
                                    menuOpen = true
                                    event.changes.forEach { it.consume() }
                                }
                            }
                        }
                    },
                )
                .padding(horizontal = 10.dp, vertical = 7.5.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(icon, label, tint = iconTint, modifier = Modifier.size(18.dp))
            Spacer(Modifier.width(10.dp))
            Text(
                label,
                color = if (selected) Color.White else Color.White.copy(alpha = 0.86f),
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
            if (trailingText != null) {
                Box(
                    Modifier
                        .clip(RoundedCornerShape(6.dp))
                        .background(Color.White.copy(alpha = 0.08f))
                        .border(0.5.dp, Color.White.copy(alpha = 0.14f), RoundedCornerShape(6.dp))
                        .padding(horizontal = 6.dp, vertical = 2.dp),
                ) {
                    Text(
                        text = trailingText,
                        style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp),
                        color = DesktopSecondary.copy(alpha = 0.85f),
                    )
                }
            }
        }
        if (hasMenu) {
            DesktopGlassDropdownMenu(
                expanded = menuOpen,
                onDismissRequest = { menuOpen = false },
            ) {
                if (menuContent != null) {
                    menuContent { menuOpen = false }
                } else if (onHide != null) {
                    DesktopMenuRow(Icons.Rounded.VisibilityOff, DesktopStrings["hide_from_sidebar", "Hide from sidebar"]) {
                        menuOpen = false
                        onHide()
                    }
                }
            }
        }
    }
}

@Composable
private fun DesktopSidebarRestoreRow(hidden: Map<String, String>) {
    var open by remember { mutableStateOf(false) }
    Box {
        Row(
            Modifier
                .fillMaxWidth()
                .desktopHoverFill()
                .clip(RoundedCornerShape(7.dp))
                .clickable { open = true }
                .padding(horizontal = 9.dp, vertical = 7.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(
                Icons.Rounded.RemoveCircleOutline,
                null,
                tint = DesktopSecondary,
                modifier = Modifier.size(18.dp),
            )
            Spacer(Modifier.width(10.dp))
            Text(
                DesktopStrings.format("n_hidden", hidden.size, fallback = "%1\$d hidden"),
                color = DesktopSecondary,
                style = MaterialTheme.typography.bodyMedium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        DesktopGlassDropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            hidden.forEach { (key, label) ->
                DesktopMenuRow(icon = null, label = label) {
                    DesktopSidebarVisibility.show(key)
                    if (DesktopSidebarVisibility.hidden.value.isEmpty()) open = false
                }
            }
            if (hidden.size > 1) {
                DesktopMenuDivider()
                DesktopMenuRow(icon = null, label = DesktopStrings["show_all", "Show all"]) {
                    DesktopSidebarVisibility.showAll()
                    open = false
                }
            }
        }
    }
}
