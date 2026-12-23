package com.music.violence.data.friends

import com.music.violence.data.profile.ProfileCard
import com.music.violence.data.profile.ProfileRules
import io.ktor.client.HttpClient
import io.ktor.client.engine.okhttp.OkHttp
import io.ktor.client.plugins.HttpTimeout
import io.ktor.client.plugins.timeout
import io.ktor.client.request.header
import io.ktor.client.request.parameter
import io.ktor.client.request.request
import io.ktor.client.request.setBody
import io.ktor.client.statement.bodyAsText
import io.ktor.http.ContentType
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpMethod
import io.ktor.http.contentType
import io.ktor.http.isSuccess
import kotlinx.coroutines.CancellationException
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonObjectBuilder
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonObject
import java.net.URI

/**
 * A refusal or a failure talking to the friends server. [code] is the server's own word for it, or
 * [UNREACHABLE] / [BAD_ANSWER]. The message never carries an address, a key or a name.
 */
class FriendsException(val code: String, val status: Int = 0) : Exception("friends request failed: $code") {
    companion object {
        const val UNREACHABLE = "unreachable"
        const val BAD_ANSWER = "bad_answer"
        const val NO_ACCOUNT = "no_account"
        const val NOT_ONLINE = "not_online"
        const val DISABLED = "friends_disabled"
        /** The server has used this month's allowance for friends. */
        const val RESTING = "resting"
    }
}

/**
 * The friends API of one server, as the holder of one key. See `backend/friends`.
 *
 * The key travels only in the Authorization header to [base]: redirects are not followed, so a
 * server cannot hand it on, and nothing here logs.
 */
class FriendsClient(base: String, private val key: String, private val http: HttpClient = sharedHttp) {

    private val base = requireNotNull(acceptServer(base)) { "not a server a key may be sent to" }

    /** Makes the account, or signs back in to it. The second value is true if it already existed. */
    suspend fun register(me: ProfileCard): Pair<ProfileCard, Boolean> {
        val answer = call(HttpMethod.Post, "/api/friends/register") { profile(me) }
            ?: throw FriendsException(FriendsException.BAD_ANSWER)
        val person = answer["me"]?.let { json.decodeFromJsonElement(PersonWire.serializer(), it) }?.card()
            ?: throw FriendsException(FriendsException.BAD_ANSWER)
        return person to ((answer["existing"] as? JsonPrimitive)?.content == "true")
    }

    /**
     * What this account can see: at once if it differs from [since], otherwise when it changes or
     * after [waitSeconds]. Null if it still is [since]: the server answers that with nothing.
     */
    suspend fun sync(since: Long, waitSeconds: Int): FriendsView? {
        val answer = call(HttpMethod.Get, "/api/friends/sync", mapOf("since" to since, "wait" to waitSeconds))
            ?: return null
        return runCatching { json.decodeFromJsonElement(ViewWire.serializer(), answer).view() }.getOrNull()
            ?: throw FriendsException(FriendsException.BAD_ANSWER)
    }

    suspend fun update(me: ProfileCard) {
        call(HttpMethod.Put, "/api/friends/me") { profile(me) }
    }

    /** Deletes the account and every friendship and request attached to it. */
    suspend fun delete() {
        call(HttpMethod.Delete, "/api/friends/me")
    }

    /** Asks [id] to be friends. True if that made them friends on the spot. */
    suspend fun request(id: String): Boolean {
        val answer = call(HttpMethod.Post, "/api/friends/requests") { put("to", checked(id)) }
        return (answer?.get("state") as? JsonPrimitive)?.contentOrNull == "accepted"
    }

    suspend fun accept(id: String) {
        call(HttpMethod.Post, "/api/friends/requests/${checked(id)}/accept")
    }

    /** Unfriends, declines their request or withdraws mine. */
    suspend fun remove(id: String) {
        call(HttpMethod.Delete, "/api/friends/${checked(id)}")
    }

    /** Says what is playing, [positionMs] into it, or with a null [track] that nothing is. */
    suspend fun listening(track: FriendTrack?, positionMs: Long) {
        call(HttpMethod.Put, "/api/friends/listening") {
            if (track != null) {
                putJsonObject("track") {
                    track.videoId?.let { put("videoId", it) }
                    put("title", track.title)
                    track.artist?.let { put("artist", it) }
                    track.thumbnailUrl?.let { put("thumbnailUrl", it) }
                    put("durationMs", track.durationMs)
                }
                put("positionMs", positionMs.coerceAtLeast(0))
            }
        }
    }

    /** Invites a friend into the Jam [code]; [server] is null for the built-in one. */
    suspend fun invite(id: String, code: String, server: String?) {
        call(HttpMethod.Post, "/api/friends/${checked(id)}/invite") {
            put("code", code)
            server?.let { put("server", it) }
        }
    }

    suspend fun dismiss(inviteId: String) {
        require(inviteId.all { it in '0'..'9' || it in 'a'..'f' })
        call(HttpMethod.Delete, "/api/friends/invites/$inviteId")
    }

    private fun JsonObjectBuilder.profile(card: ProfileCard) {
        put("displayName", card.displayName)
        put("avatarId", card.avatarId)
        put("color", card.color)
    }

    private fun checked(id: String): String = requireNotNull(ProfileRules.normalizeId(id)) { "not a profile id" }

    private suspend fun call(
        method: HttpMethod,
        path: String,
        query: Map<String, Any> = emptyMap(),
        body: (JsonObjectBuilder.() -> Unit)? = null,
    ): JsonObject? {
        val status: Int
        val success: Boolean
        val text: String
        try {
            val response = http.request(base + path) {
                this.method = method
                header(HttpHeaders.Authorization, "Bearer $key")
                query.forEach { (name, value) -> parameter(name, value) }
                // A held sync answers within a minute; a free server waking up adds another.
                timeout { requestTimeoutMillis = REQUEST_TIMEOUT_MS }
                if (body != null) {
                    contentType(ContentType.Application.Json)
                    setBody(buildJsonObject(body).toString())
                }
            }
            status = response.status.value
            success = response.status.isSuccess()
            text = response.bodyAsText()
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            throw FriendsException(FriendsException.UNREACHABLE)
        }
        if (status == 204) return null
        val answer = runCatching { json.parseToJsonElement(text).jsonObject }.getOrNull()
        if (success) return answer ?: throw FriendsException(FriendsException.BAD_ANSWER, status)
        val code = (answer?.get("error") as? JsonPrimitive)?.contentOrNull
        // An older Jam server knows nothing of friends and says so with a plain 404.
        throw FriendsException(code ?: if (status == 404) FriendsException.DISABLED else FriendsException.BAD_ANSWER, status)
    }

    companion object {
        private const val REQUEST_TIMEOUT_MS = 130_000L

        private val json = Json { ignoreUnknownKeys = true }

        private val sharedHttp: HttpClient by lazy {
            HttpClient(OkHttp) {
                engine {
                    config {
                        followRedirects(false)
                        followSslRedirects(false)
                        readTimeout(0, java.util.concurrent.TimeUnit.MILLISECONDS)
                    }
                }
                install(HttpTimeout)
                followRedirects = false
                expectSuccess = false
            }
        }

        /** Hosts a development build may reach without TLS: this machine, seen from an emulator too. */
        private val LOCAL_HOSTS = setOf("localhost", "127.0.0.1", "10.0.2.2")

        /** [url] without a trailing slash if a key may be sent there: https, or a local address. */
        fun acceptServer(url: String): String? {
            val trimmed = url.trim().trimEnd('/')
            val uri = runCatching { URI(trimmed) }.getOrNull() ?: return null
            val host = uri.host?.lowercase() ?: return null
            if (uri.rawUserInfo != null || uri.rawQuery != null || uri.rawFragment != null) return null
            return when (uri.scheme?.lowercase()) {
                "https" -> trimmed
                "http" -> trimmed.takeIf { host in LOCAL_HOSTS }
                else -> null
            }
        }
    }
}
