package com.music.violence.ui.screens

import com.music.violence.ui.eglass.AppToast
import android.content.ClipData
import android.content.ClipDescription
import android.content.ClipboardManager
import android.content.Context
import android.os.Build
import android.os.PersistableBundle
import android.widget.Toast
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import com.music.violence.ui.eglass.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.music.violence.R
import com.music.violence.data.friends.FriendTrack
import com.music.violence.data.friends.FriendsException
import com.music.violence.data.friends.FriendsOnline
import com.music.violence.data.listentogether.ListenTogether
import com.music.violence.data.profile.FriendCard
import com.music.violence.data.profile.ProfileCard
import com.music.violence.data.profile.ProfileManager
import com.music.violence.data.share.SongLinks
import com.music.violence.share.IncomingLinkHub
import com.music.violence.ui.components.GlassAlertDialog
import com.music.violence.ui.components.IosSwitch
import com.music.violence.ui.components.PillTextField
import com.music.violence.ui.icons.SfIcons
import com.music.violence.ui.profile.ProfileAvatar
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch

/** The line for a friends error code; see [FriendsOnline] and [FriendsException]. */
internal fun friendsErrorText(code: String): Int = when (code) {
    FriendsException.UNREACHABLE, "starting", "storage_unavailable" -> R.string.friends_online_error_unreachable
    FriendsException.DISABLED -> R.string.friends_online_error_disabled
    FriendsException.NO_ACCOUNT -> R.string.friends_online_error_no_account
    FriendsOnline.BAD_KEY -> R.string.friends_online_error_bad_code
    FriendsOnline.NO_PROFILE -> R.string.friends_online_need_profile
    FriendsOnline.NO_SERVER -> R.string.friends_online_need_server
    "rate_limited" -> R.string.friends_online_error_busy
    FriendsException.RESTING -> R.string.friends_online_error_resting
    "friends_full", "their_list_full", "server_full" -> R.string.friends_online_error_full
    else -> R.string.friends_online_error_generic
}

private fun Context.toast(text: String) = AppToast.show(this, text, Toast.LENGTH_SHORT)

private fun Context.toastError(code: String) = toast(getString(friendsErrorText(code)))

/** Runs one call to the server and says so if it fails. */
private fun CoroutineScope.friendsAction(context: Context, action: suspend () -> String?, done: () -> Unit = {}) {
    launch {
        val error = action()
        if (error == null) done() else context.toastError(error)
    }
}

/** Asks [card] to be friends and says how that went. False if nothing was delivered to them. */
internal suspend fun sendFriendRequest(context: Context, card: ProfileCard): Boolean {
    val (error, friends) = FriendsOnline.request(card.id)
    when {
        error == null && friends -> context.toast(context.getString(R.string.friends_online_now_friends, card.displayName))
        error == null -> context.toast(context.getString(R.string.friends_online_request_sent_to, card.displayName))
        error == FriendsException.NOT_ONLINE ->
            context.toast(context.getString(R.string.friends_online_they_off, card.displayName))
        else -> context.toastError(error)
    }
    return error == null
}

/** Whether removing [id] has to be told to the server: it knows of them, or has not answered yet. */
private fun FriendsOnline.State.knows(id: String): Boolean {
    if (!enabled) return false
    val seen = view ?: return true
    return seen.friends.any { it.card.id == id } || seen.outgoing.any { it.id == id } ||
        seen.incoming.any { it.id == id }
}

/** Removes everybody, here and, for those the server knows, there. */
internal suspend fun clearAllFriends(context: Context) {
    val online = FriendsOnline.state.value
    for (friend in ProfileManager.friends.value) {
        if (online.knows(friend.id)) {
            val error = FriendsOnline.remove(friend.id)
            if (error != null) {
                context.toastError(error)
                return
            }
        } else {
            ProfileManager.removeFriend(friend.id)
        }
    }
    context.toast(context.getString(R.string.friends_cleared))
}

// ------------------------------------------------------------------ turning it on --

/** The offer, while online friends are off. */
@Composable
internal fun OnlineFriendsOffer() {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val profile by ProfileManager.profile.collectAsStateWithLifecycle()
    val customServer by ListenTogether.customServerUrl.collectAsStateWithLifecycle()
    val server = remember(customServer) { FriendsOnline.serverForNewAccount() }
    var confirm by rememberSaveable { mutableStateOf(false) }
    var restoring by rememberSaveable { mutableStateOf(false) }
    var busy by remember { mutableStateOf(false) }

    SettingsGroup(header = stringResource(R.string.friends_online_header)) {
        SettingsRow(
            icon = SfIcons.Groups,
            title = stringResource(R.string.friends_online_turn_on),
            subtitle = stringResource(
                when {
                    server == null -> R.string.friends_online_need_server
                    profile == null -> R.string.friends_online_need_profile
                    else -> R.string.friends_online_turn_on_subtitle
                },
            ),
            enabled = server != null && profile != null && !busy,
            onClick = { confirm = true },
        )
        HorizontalDivider(thickness = 0.5.dp, color = MaterialTheme.colorScheme.outline)
        SettingsRow(
            title = stringResource(R.string.friends_online_restore),
            enabled = server != null && !busy,
            onClick = { restoring = true },
        )
    }

    if (confirm) {
        GlassAlertDialog(
            onDismissRequest = { confirm = false },
            title = { Text(stringResource(R.string.friends_online_turn_on)) },
            text = { Text(stringResource(R.string.friends_online_turn_on_body)) },
            confirmButton = {
                TextButton(onClick = {
                    confirm = false
                    busy = true
                    scope.launch {
                        FriendsOnline.turnOn()?.let { context.toastError(it) }
                        busy = false
                    }
                }) { Text(stringResource(R.string.friends_online_confirm)) }
            },
            dismissButton = { TextButton(onClick = { confirm = false }) { Text(stringResource(R.string.cancel)) } },
        )
    }

    if (restoring) {
        var typed by remember { mutableStateOf("") }
        GlassAlertDialog(
            onDismissRequest = { restoring = false },
            title = { Text(stringResource(R.string.friends_online_restore)) },
            text = {
                PillTextField(
                    value = typed,
                    onValueChange = { typed = it.take(48) },
                    placeholder = stringResource(R.string.friends_online_restore_hint),
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                )
            },
            confirmButton = {
                TextButton(
                    enabled = typed.isNotBlank() && !busy,
                    onClick = {
                        busy = true
                        scope.launch {
                            val error = FriendsOnline.restore(typed)
                            busy = false
                            when (error) {
                                null -> restoring = false
                                FriendsException.NO_ACCOUNT ->
                                    context.toast(context.getString(R.string.friends_online_error_unknown_code))
                                else -> context.toastError(error)
                            }
                        }
                    },
                ) { Text(stringResource(R.string.friends_online_restore_confirm)) }
            },
            dismissButton = { TextButton(onClick = { restoring = false }) { Text(stringResource(R.string.cancel)) } },
        )
    }
}

/** Sharing, the recovery code and the way out, while online friends are on. */
@Composable
internal fun OnlineFriendsSettings(state: FriendsOnline.State) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var showCode by rememberSaveable { mutableStateOf(false) }
    var confirmOff by rememberSaveable { mutableStateOf(false) }
    var serverGone by rememberSaveable { mutableStateOf(false) }

    SettingsGroup(
        header = stringResource(R.string.friends_online_header),
        footer = stringResource(R.string.friends_online_footer),
    ) {
        SettingsRow(
            title = stringResource(R.string.friends_online_share),
            subtitle = stringResource(R.string.friends_online_share_subtitle),
            onClick = { FriendsOnline.setShareListening(!state.shareListening) },
            trailing = { IosSwitch(checked = state.shareListening, onCheckedChange = FriendsOnline::setShareListening) },
        )
        HorizontalDivider(thickness = 0.5.dp, color = MaterialTheme.colorScheme.outline)
        SettingsRow(
            title = stringResource(R.string.friends_online_code),
            subtitle = stringResource(R.string.friends_online_code_subtitle),
            onClick = { showCode = true },
        )
        HorizontalDivider(thickness = 0.5.dp, color = MaterialTheme.colorScheme.outline)
        DestructiveRow(label = stringResource(R.string.friends_online_turn_off)) { confirmOff = true }
    }

    if (showCode) {
        val code = remember { FriendsOnline.recoveryCode().orEmpty() }
        GlassAlertDialog(
            onDismissRequest = { showCode = false },
            title = { Text(stringResource(R.string.friends_online_code)) },
            text = {
                Column {
                    Text(stringResource(R.string.friends_online_code_body))
                    Spacer(Modifier.height(14.dp))
                    Text(code, style = MaterialTheme.typography.titleMedium, fontFamily = FontFamily.Monospace)
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    copySecret(context, code)
                    context.toast(context.getString(R.string.friends_online_copied))
                    showCode = false
                }) { Text(stringResource(R.string.friends_online_copy)) }
            },
            dismissButton = { TextButton(onClick = { showCode = false }) { Text(stringResource(R.string.cancel)) } },
        )
    }

    if (confirmOff) {
        GlassAlertDialog(
            onDismissRequest = { confirmOff = false },
            title = { Text(stringResource(R.string.friends_online_turn_off)) },
            text = { Text(stringResource(R.string.friends_online_turn_off_body)) },
            confirmButton = {
                TextButton(onClick = {
                    confirmOff = false
                    scope.launch {
                        val error = FriendsOnline.turnOff()
                        if (error != null) serverGone = true
                    }
                }) { Text(stringResource(R.string.friends_online_turn_off_confirm), color = MaterialTheme.colorScheme.error) }
            },
            dismissButton = { TextButton(onClick = { confirmOff = false }) { Text(stringResource(R.string.cancel)) } },
        )
    }

    if (serverGone) {
        GlassAlertDialog(
            onDismissRequest = { serverGone = false },
            title = { Text(stringResource(R.string.friends_online_turn_off)) },
            text = { Text(stringResource(R.string.friends_online_turn_off_local)) },
            confirmButton = {
                TextButton(onClick = {
                    serverGone = false
                    FriendsOnline.forget()
                }) { Text(stringResource(R.string.friends_online_turn_off_confirm), color = MaterialTheme.colorScheme.error) }
            },
            dismissButton = { TextButton(onClick = { serverGone = false }) { Text(stringResource(R.string.cancel)) } },
        )
    }
}

/** The recovery code is a credential: keep the clipboard preview from showing it. */
private fun copySecret(context: Context, text: String) {
    val clip = ClipData.newPlainText("Violence", text)
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
        clip.description.extras = PersistableBundle().apply { putBoolean(ClipDescription.EXTRA_IS_SENSITIVE, true) }
    }
    context.getSystemService(ClipboardManager::class.java)?.setPrimaryClip(clip)
}

// ----------------------------------------------------------------------- the lists --

/** People waiting for an answer, and requests to people who are not on this phone's list. */
@Composable
internal fun OnlineRequests(state: FriendsOnline.State, listed: List<FriendCard>) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val view = state.view ?: return

    if (view.incoming.isNotEmpty()) {
        SettingsGroup(header = stringResource(R.string.friends_online_requests)) {
            view.incoming.forEachIndexed { index, person ->
                if (index > 0) HorizontalDivider(thickness = 0.5.dp, color = MaterialTheme.colorScheme.outline)
                Column(Modifier.fillMaxWidth().padding(start = 16.dp, end = 8.dp, top = 10.dp)) {
                    PersonLine(person, stringResource(R.string.friends_online_wants))
                    Row(Modifier.align(Alignment.End)) {
                        TextButton(onClick = { scope.friendsAction(context, { FriendsOnline.remove(person.id) }) }) {
                            Text(stringResource(R.string.friends_online_decline), color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        TextButton(onClick = { scope.friendsAction(context, { FriendsOnline.accept(person.id) }) }) {
                            Text(stringResource(R.string.friends_online_accept))
                        }
                    }
                }
            }
        }
    }

    // After a recovery the list starts from friends alone, so requests still out are shown here.
    val elsewhere = view.outgoing.filter { waiting -> listed.none { it.id == waiting.id } }
    if (elsewhere.isNotEmpty()) {
        SettingsGroup(header = stringResource(R.string.friends_online_waiting)) {
            elsewhere.forEachIndexed { index, person ->
                if (index > 0) HorizontalDivider(thickness = 0.5.dp, color = MaterialTheme.colorScheme.outline)
                Row(
                    Modifier.fillMaxWidth().padding(start = 16.dp, end = 8.dp, top = 6.dp, bottom = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(Modifier.weight(1f)) { PersonLine(person, null) }
                    TextButton(onClick = { scope.friendsAction(context, { FriendsOnline.remove(person.id) }) }) {
                        Text(stringResource(R.string.friends_online_cancel_request))
                    }
                }
            }
        }
    }
}

@Composable
private fun PersonLine(person: ProfileCard, note: String?) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        ProfileAvatar(person.avatarId, person.color, person.displayName, 40.dp)
        Spacer(Modifier.width(14.dp))
        Column {
            Text(
                person.displayName,
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onBackground,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            if (note != null) {
                Text(note, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
}

private fun FriendTrack.line(): String = listOfNotNull(title, artist).joinToString(" · ")

/** The line under a friend's name that says how things stand online, if there is anything to say. */
@Composable
internal fun FriendOnlineLine(state: FriendsOnline.State, id: String) {
    val view = state.view ?: return
    val friend = view.friends.firstOrNull { it.card.id == id }
    val track = friend?.listening
    val text = when {
        track != null -> stringResource(R.string.friends_online_listening, track.line())
        friend != null -> return
        view.outgoing.any { it.id == id } -> stringResource(R.string.friends_online_sent)
        view.incoming.any { it.id == id } -> stringResource(R.string.friends_online_wants)
        else -> stringResource(R.string.friends_online_not_yet)
    }
    Text(
        text = text,
        style = MaterialTheme.typography.bodySmall,
        color = if (track != null) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
    )
}

/** What can be done online about one friend, inside their dialog. [close] dismisses it. */
@Composable
internal fun FriendOnlineActions(state: FriendsOnline.State, friend: FriendCard, close: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val party by ListenTogether.state.collectAsStateWithLifecycle()
    val view = state.view ?: return
    val online = view.friends.firstOrNull { it.card.id == friend.id }

    online?.listening?.let { track ->
        Text(
            stringResource(R.string.friends_online_listening, track.line()),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(top = 10.dp),
        )
        val link = track.videoId?.let { SongLinks.youtube(it, track.title, track.artist) }
            ?: SongLinks.search(track.title, track.artist)
        if (link != null) {
            TextButton(onClick = {
                close()
                // The same "play this song?" question any shared song gets.
                IncomingLinkHub.reopen(SongLinks.toUri(link))
            }) { Text(stringResource(R.string.friends_online_play)) }
        }
    }
    if (online != null && party.code != null) {
        TextButton(onClick = {
            val name = friend.shownName
            scope.friendsAction(context, { FriendsOnline.inviteToJam(friend.id) }) {
                context.toast(context.getString(R.string.friends_online_invited, name))
                close()
            }
        }) { Text(stringResource(R.string.friends_online_invite)) }
    }
    if (online == null && view.outgoing.none { it.id == friend.id }) {
        val card = ProfileCard(friend.id, friend.displayName, friend.avatarId, friend.color)
        TextButton(onClick = {
            scope.launch { if (sendFriendRequest(context, card)) close() }
        }) { Text(stringResource(R.string.friends_online_send_request)) }
    }
}

/** Removes [id], telling the server where it needs to be told. */
internal fun CoroutineScope.removeFriend(context: Context, state: FriendsOnline.State, id: String) {
    if (state.knows(id)) friendsAction(context, { FriendsOnline.remove(id) }) else ProfileManager.removeFriend(id)
}
