package com.music.violence.data.friends

import com.music.violence.data.profile.AvatarCatalog
import com.music.violence.data.profile.ProfileCard
import com.music.violence.data.profile.ProfileRules
import kotlinx.serialization.Serializable

/** The song a friend is listening to, or the one to say this device is. */
data class FriendTrack(
    /** A YouTube video id; null for a song that has none, such as a file on the phone. */
    val videoId: String?,
    val title: String,
    val artist: String?,
    val thumbnailUrl: String?,
    val durationMs: Long,
) {
    companion object {
        private val VIDEO_ID = Regex("[A-Za-z0-9_-]{11}")
        private const val MAX_TEXT_BYTES = 200

        /**
         * What may be said about a song. Only a YouTube song carries an id and a picture: a
         * downloaded, WebDAV or SMB song's id and artwork are addresses on this phone or the
         * listener's own server, and stay here. Null if there is no title to show.
         */
        fun of(
            videoId: String?,
            title: String,
            artist: String?,
            thumbnailUrl: String?,
            durationMs: Long,
        ): FriendTrack? {
            val shownTitle = clip(title) ?: return null
            val id = videoId?.takeIf { VIDEO_ID.matches(it) }
            return FriendTrack(
                videoId = id,
                title = shownTitle,
                artist = artist?.let(::clip),
                thumbnailUrl = thumbnailUrl?.takeIf { id != null && it.startsWith("https://") && it.length <= 500 },
                durationMs = durationMs.coerceAtLeast(0),
            )
        }

        /** One line of text within the server's limit, cut between characters. */
        private fun clip(text: String): String? {
            val line = text.map { if (it.isISOControl() || it in '‪'..'‮' || it in '⁦'..'⁩') ' ' else it }
                .joinToString("")
                .trim()
            val out = StringBuilder()
            var bytes = 0
            var i = 0
            while (i < line.length) {
                val point = line.codePointAt(i)
                val size = String(Character.toChars(point)).encodeToByteArray().size
                if (bytes + size > MAX_TEXT_BYTES) break
                out.appendCodePoint(point)
                bytes += size
                i += Character.charCount(point)
            }
            return out.toString().trim().ifEmpty { null }
        }
    }
}

/** A friend as the server shows them. */
data class OnlineFriend(val card: ProfileCard, val listening: FriendTrack?)

/** An invitation into a friend's Jam. [server] is null when theirs is the built-in one. */
data class JamCall(val id: String, val from: ProfileCard, val code: String, val server: String?)

/** Everything this account is shown, as of [version]. */
data class FriendsView(
    val version: Long,
    val me: ProfileCard,
    val friends: List<OnlineFriend>,
    /** People waiting for an answer. */
    val incoming: List<ProfileCard>,
    /** People this account is waiting on. */
    val outgoing: List<ProfileCard>,
    val invites: List<JamCall>,
)

// ------------------------------------------------------------- the wire, untrusted --

@Serializable
internal data class PersonWire(
    val id: String = "",
    val displayName: String = "",
    val avatarId: String = "",
    val color: String = "",
    val listening: TrackWire? = null,
) {
    /** The same rules a pasted card goes through; null for a person who cannot be shown. */
    fun card(): ProfileCard? {
        return ProfileCard(
            id = ProfileRules.normalizeId(id) ?: return null,
            displayName = ProfileRules.normalizeName(displayName) ?: return null,
            avatarId = if (AvatarCatalog.isKnown(avatarId)) avatarId else ProfileRules.DEFAULT_AVATAR_ID,
            color = ProfileRules.normalizeColor(color) ?: ProfileRules.DEFAULT_COLOR,
        )
    }
}

@Serializable
internal data class TrackWire(
    val videoId: String? = null,
    val title: String = "",
    val artist: String? = null,
    val thumbnailUrl: String? = null,
    val durationMs: Long = 0,
) {
    fun track(): FriendTrack? = FriendTrack.of(videoId, title, artist, thumbnailUrl, durationMs)
}

@Serializable
internal data class InviteWire(
    val id: String = "",
    val from: PersonWire = PersonWire(),
    val code: String = "",
    val server: String? = null,
) {
    fun call(): JamCall? {
        val sender = from.card() ?: return null
        if (!INVITE_ID.matches(id) || !JAM_CODE.matches(code)) return null
        return JamCall(id, sender, code, server?.takeIf { it.startsWith("https://") && it.length <= 300 })
    }

    private companion object {
        val INVITE_ID = Regex("[0-9a-f]{1,64}")
        val JAM_CODE = Regex("[0-9A-Z]{6}")
    }
}

@Serializable
internal data class ViewWire(
    val version: Long = 0,
    val me: PersonWire,
    val friends: List<PersonWire> = emptyList(),
    val incoming: List<PersonWire> = emptyList(),
    val outgoing: List<PersonWire> = emptyList(),
    val invites: List<InviteWire> = emptyList(),
) {
    fun view(): FriendsView? = FriendsView(
        version = version,
        me = me.card() ?: return null,
        friends = friends.mapNotNull { wire -> wire.card()?.let { OnlineFriend(it, wire.listening?.track()) } },
        incoming = incoming.mapNotNull { it.card() },
        outgoing = outgoing.mapNotNull { it.card() },
        invites = invites.mapNotNull { it.call() },
    )
}
