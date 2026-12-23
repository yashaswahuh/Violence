package com.music.violence.data.friends

import com.music.violence.ui.eglass.AppToast
import android.content.Context
import android.content.SharedPreferences
import android.os.SystemClock
import android.widget.Toast
import androidx.lifecycle.DefaultLifecycleObserver
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.ProcessLifecycleOwner
import com.music.violence.R
import com.music.violence.auth.EncryptedPrefs
import com.music.violence.data.listentogether.JamInviteLink
import com.music.violence.data.listentogether.ListenTogether
import com.music.violence.data.listentogether.ParsedJamInvite
import com.music.violence.data.listentogether.ServerUrlValidationResult
import com.music.violence.data.model.Song
import com.music.violence.data.profile.ProfileCard
import com.music.violence.data.profile.ProfileManager
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * This phone's side of online friends: the key, the account on the user's Jam server, and the list
 * kept in step with it.
 *
 * Off until the user turns it on. The key goes only to the server the account was made on, which is
 * remembered with it, so pointing Jam somewhere else (or opening somebody's invite to another
 * server) never sends it there. While the app is on screen a request is held open on that server,
 * which is how a friend request or a Jam invitation arrives; nothing arrives while it is closed.
 *
 * What is playing is sent only while the user has switched sharing on. Nothing in this file logs.
 *
 * Everything is called and kept on the main thread. A build that never calls [init] has the feature
 * off and every call does nothing.
 */
object FriendsOnline {

    /**
     * Online friends are on hold: not ready for any build that people get. While this is false the
     * app offers nothing of it and talks to no friends server. The server has its own switch,
     * `JAM_FRIENDS_ENABLED`; see `backend/friends/README.md`.
     */
    const val AVAILABLE = false

    private const val PREFS = "violence_friends"
    private const val PREFS_PLAIN = "violence_friends_plain"
    private const val KEY_KEY = "key"
    private const val KEY_SERVER = "server"
    private const val KEY_LINKED = "linked"
    private const val KEY_ANNOUNCED = "announced"
    private const val KEY_SHARE = "share_listening"

    /**
     * How long the server holds a quiet sync. On a free host every answer counts against a
     * monthly allowance, so few long waits beat many short ones.
     */
    private const val WAIT_SECONDS = 50
    private const val BETWEEN_SYNCS_MS = 1_000L
    private const val FIRST_RETRY_MS = 5_000L
    private const val LAST_RETRY_MS = 60_000L

    /** Asked again this long after the server said friends are resting for the month. */
    private const val RESTING_RETRY_MS = 6 * 60 * 60_000L

    /** A song is mentioned a moment after it settles, so skipping through a queue says little. */
    private const val SETTLE_MS = 1_500L

    /** The server forgets a song after ten minutes unless it is mentioned again. */
    private const val STILL_PLAYING_MS = 4 * 60_000L

    /** Error codes of this side, alongside the server's own in [FriendsException]. */
    const val NO_PROFILE = "no_profile"
    const val NO_SERVER = "no_server"
    const val BAD_KEY = "bad_key"
    const val NO_JAM = "no_jam"

    data class State(
        val enabled: Boolean = false,
        /** Null until the server has answered since the app started. */
        val view: FriendsView? = null,
        val shareListening: Boolean = false,
        /** The code of what is wrong with the connection, or null. */
        val problem: String? = null,
    )

    private val _state = MutableStateFlow(State())
    val state: StateFlow<State> = _state.asStateFlow()

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val foreground = MutableStateFlow(false)

    private var app: Context? = null
    private var prefs: SharedPreferences? = null
    private var client: FriendsClient? = null

    private class Playing(val track: FriendTrack, val positionMs: Long, val at: Long)

    private var playing: Playing? = null
    private var mentioned = false
    private var mentionJob: Job? = null

    /** Call once from `Application.onCreate`, on the main thread, after ProfileManager. */
    fun init(context: Context) {
        if (!AVAILABLE) return
        val application = context.applicationContext
        app = application
        ProcessLifecycleOwner.get().lifecycle.addObserver(object : DefaultLifecycleObserver {
            override fun onStart(owner: LifecycleOwner) {
                foreground.value = true
            }

            override fun onStop(owner: LifecycleOwner) {
                foreground.value = false
            }
        })
        scope.launch {
            // Opening the encrypted store goes through the Keystore, which is slow enough to keep
            // off the launch.
            val opened = withContext(Dispatchers.IO) { EncryptedPrefs.open(application, PREFS, PREFS_PLAIN) }
            prefs = opened
            client = clientFor(opened.getString(KEY_KEY, null), opened.getString(KEY_SERVER, null))
            _state.value = State(enabled = client != null, shareListening = opened.getBoolean(KEY_SHARE, false))
            launch { keepUp() }
            launch { followProfile() }
        }
    }

    private fun clientFor(key: String?, server: String?): FriendsClient? {
        if (key == null || server == null || FriendsClient.acceptServer(server) == null) return null
        return FriendsClient(server, key)
    }

    /** The server an account would be made on: the user's own Jam server, else the built-in one. */
    fun serverForNewAccount(): String? =
        FriendsClient.acceptServer(ListenTogether.customServerUrl.value.ifBlank { ListenTogether.defaultServer })

    /** The key, in groups, for the user to write down. */
    fun recoveryCode(): String? = prefs?.getString(KEY_KEY, null)?.let(FriendsKey::grouped)

    // ------------------------------------------------------------- the account --

    /** Makes an account for the profile on this phone. Returns null, or what went wrong. */
    suspend fun turnOn(): String? {
        val profile = ProfileManager.current() ?: return NO_PROFILE
        val server = serverForNewAccount() ?: return NO_SERVER
        val key = FriendsKey.generate()
        val fresh = FriendsClient(server, key)
        return lasting {
            attempt {
                val (me, _) = fresh.register(profile.toCard().copy(id = FriendsKey.idOf(key)))
                remember(key, server, fresh, me)
            }
        }
    }

    /** Takes an account back with its recovery code. Returns null, or what went wrong. */
    suspend fun restore(typed: String): String? {
        val key = FriendsKey.normalize(typed) ?: return BAD_KEY
        val server = serverForNewAccount() ?: return NO_SERVER
        val fresh = FriendsClient(server, key)
        return lasting {
            attempt {
                val view = fresh.sync(since = 0, waitSeconds = 0) ?: throw FriendsException(FriendsException.BAD_ANSWER)
                remember(key, server, fresh, view.me)
            }
        }
    }

    private fun remember(key: String, server: String, fresh: FriendsClient, me: ProfileCard) {
        val store = prefs ?: return
        // The key first: an account whose key was lost could never be reached or deleted again.
        store.edit().putString(KEY_KEY, key).putString(KEY_SERVER, server).remove(KEY_LINKED).remove(KEY_ANNOUNCED).apply()
        ProfileManager.adopt(me)
        client = fresh
        _state.update { it.copy(enabled = true, view = null, problem = null) }
    }

    /** Deletes the account on the server and forgets the key. Returns null, or what went wrong. */
    suspend fun turnOff(): String? {
        val current = client ?: return null
        return lasting {
            attempt {
                current.delete()
                forget()
            }
        }
    }

    /**
     * Runs [action] to the end even if the screen that asked is closed meanwhile: a free server
     * can take a minute to wake, and an account made on it must not be left without its key.
     */
    private suspend fun lasting(action: suspend () -> String?): String? = scope.async { action() }.await()

    /** Forgets the key without the server, which keeps the account. For a server that is gone. */
    fun forget() {
        prefs?.edit()?.remove(KEY_KEY)?.remove(KEY_SERVER)?.remove(KEY_LINKED)?.remove(KEY_ANNOUNCED)?.apply()
        client = null
        mentionJob?.cancel()
        mentioned = false
        _state.update { State(shareListening = it.shareListening) }
    }

    // ------------------------------------------------------------- friendships --

    /** Asks [id] to be friends. Returns null and whether that made them friends, or what went wrong. */
    suspend fun request(id: String): Pair<String?, Boolean> {
        val current = client ?: return FriendsException.DISABLED to false
        var friends = false
        val error = attempt { friends = current.request(id) }
        return error to friends
    }

    suspend fun accept(id: String): String? = withClient { it.accept(id) }

    /**
     * Unfriends, declines or withdraws, and takes [id] off the list on this phone. Nothing is
     * removed here unless the server heard, or the next sync would only bring them back.
     */
    suspend fun remove(id: String): String? {
        val error = withClient { it.remove(id) }
        if (error == null) {
            ProfileManager.removeFriend(id)
            saveIds(KEY_LINKED, ids(KEY_LINKED) - id)
        }
        return error
    }

    /** Invites [id] into the Jam this phone is in. */
    suspend fun inviteToJam(id: String): String? {
        val code = ListenTogether.state.value.code ?: return NO_JAM
        // The built-in server's address is never passed around; the friend's app has its own.
        val server = ListenTogether.activePartyServerBase()
            ?.takeIf { it != ListenTogether.defaultServer && it.startsWith("https://") }
        return withClient { it.invite(id, code, server) }
    }

    private suspend fun withClient(action: suspend (FriendsClient) -> Unit): String? {
        val current = client ?: return FriendsException.DISABLED
        return attempt { action(current) }
    }

    private suspend fun attempt(action: suspend () -> Unit): String? = try {
        action()
        null
    } catch (e: CancellationException) {
        throw e
    } catch (e: FriendsException) {
        e.code
    }

    // ----------------------------------------------------------------- keeping up --

    private suspend fun keepUp() {
        combine(foreground, state.map { it.enabled }.distinctUntilChanged()) { shown, on -> shown && on }
            .distinctUntilChanged()
            .collectLatest { wanted -> if (wanted) poll() }
    }

    private suspend fun poll() {
        var since = 0L
        var retry = FIRST_RETRY_MS
        while (true) {
            val current = client ?: return
            try {
                if (ProfileManager.current() == null) {
                    // The profile was deleted while the server could not be told.
                    current.delete()
                    forget()
                    return
                }
                val view = current.sync(since, WAIT_SECONDS)
                if (current !== client) return
                retry = FIRST_RETRY_MS
                if (view != null) {
                    since = view.version
                    apply(current, view)
                } else if (_state.value.problem != null) {
                    // Nothing changed, and the server is back.
                    _state.update { it.copy(problem = null) }
                }
                delay(BETWEEN_SYNCS_MS)
            } catch (e: FriendsException) {
                _state.update { it.copy(problem = e.code) }
                since = 0
                if (e.code == FriendsException.RESTING) {
                    delay(RESTING_RETRY_MS)
                    continue
                }
                delay(retry)
                retry = (retry * 2).coerceAtMost(LAST_RETRY_MS)
            }
        }
    }

    private suspend fun apply(current: FriendsClient, view: FriendsView) {
        val friends = view.friends.map { it.card }
        ProfileManager.mirrorFriends(friends, ids(KEY_LINKED))
        saveIds(KEY_LINKED, friends.mapTo(HashSet()) { it.id })
        announceRequests(view.incoming)
        _state.update { it.copy(view = view, problem = null) }

        view.invites.lastOrNull()?.let(::offer)
        view.invites.forEach { attempt { current.dismiss(it.id) } }

        val mine = ProfileManager.current()?.toCard()
        if (mine != null && mine != view.me) attempt { current.update(mine) }
    }

    /** Hands an invitation to the Jam screen, which shows the party and asks before joining. */
    private fun offer(call: JamCall) {
        val context = app ?: return
        if (ListenTogether.state.value.code == call.code) return
        val server = call.server?.let {
            (ListenTogether.parseAndNormalizeServerUrl(it) as? ServerUrlValidationResult.Valid)?.normalizedUrl
        }
        val name = ProfileManager.friendName(call.from.id) ?: call.from.displayName
        AppToast.show(context, context.getString(R.string.friends_online_invited_you, name), Toast.LENGTH_LONG)
        JamInviteLink.offer(ParsedJamInvite(code = call.code, serverUrl = server, fromName = name))
    }

    /** One line, once, for each new request. */
    private fun announceRequests(incoming: List<ProfileCard>) {
        val context = app ?: return
        val before = ids(KEY_ANNOUNCED)
        incoming.lastOrNull { it.id !in before }?.let {
            AppToast.show(context, context.getString(R.string.friends_online_new_request, it.displayName), Toast.LENGTH_LONG)
        }
        saveIds(KEY_ANNOUNCED, incoming.mapTo(HashSet()) { it.id })
    }

    /** An edit to the profile reaches friends at once; a deleted profile takes the account with it. */
    private suspend fun followProfile() {
        ProfileManager.profile.map { it?.toCard() }.distinctUntilChanged().collectLatest { card ->
            val current = client ?: return@collectLatest
            if (card == null) {
                attempt {
                    current.delete()
                    forget()
                }
            } else if (card.id == prefs?.getString(KEY_KEY, null)?.let(FriendsKey::idOf)) {
                attempt { current.update(card) }
            }
        }
    }

    private fun ids(key: String): Set<String> = prefs?.getStringSet(key, null)?.toSet().orEmpty()

    private fun saveIds(key: String, ids: Set<String>) {
        if (ids != ids(key)) prefs?.edit()?.putStringSet(key, ids)?.apply()
    }

    // -------------------------------------------------------------- listening now --

    fun setShareListening(share: Boolean) {
        prefs?.edit()?.putBoolean(KEY_SHARE, share)?.apply()
        _state.update { it.copy(shareListening = share) }
        mention()
    }

    /** Told by the player whenever what is audible changes. Cheap, and silent unless sharing is on. */
    fun onPlayback(song: Song?, isPlaying: Boolean, positionMs: Long, durationMs: Long?) {
        if (app == null) return
        val track = if (isPlaying && song != null) {
            FriendTrack.of(song.videoId, song.title, song.artist, song.thumbnailUrl, durationMs ?: 0)
        } else {
            null
        }
        playing = track?.let { Playing(it, positionMs.coerceAtLeast(0), SystemClock.elapsedRealtime()) }
        mention()
    }

    /** Brings what the server shows in line with [playing] and the sharing switch. */
    private fun mention() {
        mentionJob?.cancel()
        val current = client ?: return
        val share = _state.value.shareListening
        if (!mentioned && (!share || playing == null)) return
        // Resting for the month: nobody would see it, and every refusal costs the server bytes.
        if (_state.value.problem == FriendsException.RESTING) return
        mentionJob = scope.launch {
            delay(SETTLE_MS)
            while (true) {
                val now = playing.takeIf { _state.value.shareListening }
                val position = now?.let {
                    val moved = it.positionMs + SystemClock.elapsedRealtime() - it.at
                    if (it.track.durationMs > 0) moved.coerceAtMost(it.track.durationMs) else moved
                } ?: 0
                // Set before sending: a pause while a song is on its way must still be told,
                // even if this job is cancelled before the server answers.
                if (now != null) mentioned = true
                if (attempt { current.listening(now?.track, position) } == null && now == null) mentioned = false
                if (now == null) break
                delay(STILL_PLAYING_MS)
            }
        }
    }
}
