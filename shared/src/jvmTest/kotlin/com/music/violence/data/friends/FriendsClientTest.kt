package com.music.violence.data.friends

import com.music.violence.data.profile.Friends
import com.music.violence.data.profile.ProfileCard
import com.music.violence.data.profile.ProfileRepository
import com.music.violence.data.profile.ProfileRules
import com.music.violence.data.profile.ProfileStorage
import kotlinx.coroutines.runBlocking
import mockwebserver3.MockResponse
import mockwebserver3.MockWebServer
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class FriendsClientTest {

    private val server = MockWebServer()
    private val key = "0123456789ABCDEFGHJKMNPQRS"
    private val ann = ProfileCard("aaaaaaaa-aaaa-4aaa-8aaa-aaaaaaaaaaaa", "Ann", "cat", "ff9500")
    private val ben = ProfileCard("bbbbbbbb-bbbb-4bbb-8bbb-bbbbbbbbbbbb", "Ben", "fox", "34c759")

    @BeforeTest
    fun start() = server.start()

    @AfterTest
    fun stop() = server.close()

    private fun client() = FriendsClient("http://127.0.0.1:${server.port}", key)

    private fun answer(body: String, code: Int = 200) =
        server.enqueue(MockResponse.Builder().code(code).body(body).build())

    private fun person(card: ProfileCard, extra: String = "") =
        """{"id":"${card.id}","displayName":"${card.displayName}","avatarId":"${card.avatarId}","color":"${card.color}"$extra}"""

    @Test
    fun theIdOfAKeyMatchesTheServers() {
        // The same pair is asserted by backend/friends.
        assertEquals("be7dead1-1d28-898b-ae1b-ecc92d10c2d6", FriendsKey.idOf(key))
        assertNotNull(ProfileRules.normalizeId(FriendsKey.idOf(FriendsKey.generate())))
    }

    @Test
    fun aKeyTypedBackByHandIsRead() {
        assertEquals(key, FriendsKey.normalize(" o1234-56789 abcde-fghjk\nmnpqr-s "))
        assertEquals(key, FriendsKey.normalize(FriendsKey.grouped(key)))
        for (bad in listOf("", "short", key + "0", "U".repeat(26), "!".repeat(26))) {
            assertNull(FriendsKey.normalize(bad), bad)
        }
        val made = FriendsKey.generate()
        assertEquals(made, FriendsKey.normalize(made))
    }

    @Test
    fun aKeyIsOnlySentOverTlsOrToThisMachine() {
        assertEquals("https://jam.example", FriendsClient.acceptServer("https://jam.example/"))
        assertEquals("http://10.0.2.2:8000", FriendsClient.acceptServer("http://10.0.2.2:8000"))
        assertNull(FriendsClient.acceptServer("http://jam.example"))
        assertNull(FriendsClient.acceptServer("https://user@jam.example"))
        assertNull(FriendsClient.acceptServer("ftp://jam.example"))
        assertNull(FriendsClient.acceptServer(""))
        assertFailsWith<IllegalArgumentException> { FriendsClient("http://jam.example", key) }
    }

    @Test
    fun registeringSendsTheKeyAndTheProfile() = runBlocking {
        answer("""{"me":${person(ann)},"existing":false}""")
        assertEquals(ann to false, client().register(ann))
        val sent = server.takeRequest()
        assertEquals("POST", sent.method)
        assertEquals("/api/friends/register", sent.url.encodedPath)
        assertEquals("Bearer $key", sent.headers["Authorization"])
        assertEquals("""{"displayName":"Ann","avatarId":"cat","color":"ff9500"}""", sent.body?.utf8())
    }

    @Test
    fun aViewIsReadAndWhatCannotBeShownIsDropped() = runBlocking {
        val listening = ""","listening":{"videoId":"content://media/1","title":"Mine","thumbnailUrl":"https://nas.example/a.jpg","positionMs":5,"ageMs":1}"""
        answer(
            """{"version":7,"me":${person(ann)},"friends":[${person(ben, listening)},{"id":"nonsense","displayName":"X"}],""" +
                """"incoming":[],"outgoing":[],"invites":[{"id":"ab12","from":${person(ben)},"code":"ABC123","server":"http://plain.example"},""" +
                """{"id":"../me","from":${person(ben)},"code":"ABC123"}]}""",
        )
        val view = assertNotNull(client().sync(since = 3, waitSeconds = 15))
        assertEquals(7, view.version)
        assertEquals(listOf(ben), view.friends.map { it.card })
        val track = assertNotNull(view.friends.single().listening)
        assertEquals("Mine", track.title)
        assertNull(track.videoId)
        assertNull(track.thumbnailUrl)
        assertEquals(listOf(JamCall("ab12", ben, "ABC123", null)), view.invites)
        assertEquals("/api/friends/sync?since=3&wait=15", server.takeRequest().url.let { "${it.encodedPath}?${it.encodedQuery}" })
    }

    @Test
    fun aQuietSyncIsAnEmptyAnswer() = runBlocking {
        server.enqueue(MockResponse.Builder().code(204).build())
        assertNull(client().sync(since = 7, waitSeconds = 50))
        assertEquals("since=7&wait=50", server.takeRequest().url.encodedQuery)
    }

    @Test
    fun aCompressedViewIsRead() = runBlocking {
        val view = """{"version":9,"me":${person(ann)},"friends":[],"incoming":[],"outgoing":[],"invites":[]}"""
        val packed = java.io.ByteArrayOutputStream()
        java.util.zip.GZIPOutputStream(packed).use { it.write(view.encodeToByteArray()) }
        server.enqueue(MockResponse.Builder().addHeader("Content-Encoding", "gzip").body(okio.Buffer().write(packed.toByteArray())).build())
        assertEquals(9, client().sync(since = 0, waitSeconds = 0)?.version)
        assertEquals("gzip", server.takeRequest().headers["Accept-Encoding"])
    }

    @Test
    fun refusalsKeepTheServersWord() = runBlocking {
        answer("""{"error":"resting","message":"…"}""", 503)
        assertEquals(FriendsException.RESTING, assertFailsWith<FriendsException> { client().sync(1, 50) }.code)
        answer("""{"error":"not_online","message":"…"}""", 404)
        assertEquals("not_online", assertFailsWith<FriendsException> { client().request(ben.id) }.code)
        answer("404 page not found", 404)
        assertEquals(FriendsException.DISABLED, assertFailsWith<FriendsException> { client().delete() }.code)
        answer("<html>", 200)
        assertEquals(FriendsException.BAD_ANSWER, assertFailsWith<FriendsException> { client().delete() }.code)
    }

    @Test
    fun aRedirectIsNotFollowed() = runBlocking {
        server.enqueue(MockResponse.Builder().code(307).addHeader("Location", "http://127.0.0.1:${server.port}/elsewhere").build())
        answer("""{"ok":true}""")
        assertEquals(307, assertFailsWith<FriendsException> { client().delete() }.status)
        assertEquals(1, server.requestCount)
    }

    @Test
    fun onlyAYouTubeSongCarriesAnAddress() {
        val youtube = assertNotNull(FriendTrack.of("dQw4w9WgXcQ", "Song", "Band", "https://img.example/1.jpg", 1000))
        assertEquals("dQw4w9WgXcQ", youtube.videoId)
        assertEquals("https://img.example/1.jpg", youtube.thumbnailUrl)
        val file = assertNotNull(FriendTrack.of("smb://nas/music/a.flac", "A\nB", "", "content://art", -5))
        assertEquals(FriendTrack(null, "A B", null, null, 0), file)
        assertNull(FriendTrack.of("dQw4w9WgXcQ", "  ", null, null, 0))
        assertTrue(assertNotNull(FriendTrack.of(null, "é".repeat(300), null, null, 0)).title.encodeToByteArray().size <= 200)
    }

    @Test
    fun theLocalListFollowsTheServer() {
        val storage = object : ProfileStorage {
            val data = HashMap<String, String>()
            override fun read(key: String) = data[key]
            override fun write(key: String, value: String?) {
                if (value == null) data.remove(key) else data[key] = value
            }
        }
        val repository = ProfileRepository(storage, newId = { ann.id }, nowMs = { 1 })
        val paper = ProfileCard("cccccccc-cccc-4ccc-8ccc-cccccccccccc", "Cleo", "cat", "ff9500")
        repository.addFriend(paper)
        repository.addFriend(ben)
        repository.renameFriend(ben.id, "Benny")

        repository.mirrorFriends(listOf(ben.copy(displayName = "Benjamin")), previouslyOnline = emptySet())
        assertEquals(listOf("Cleo", "Benny"), repository.friends.value.map { it.shownName })
        assertEquals("Benjamin", repository.friends.value.last().displayName)

        // Ben ends it; Cleo was never online and stays.
        repository.mirrorFriends(emptyList(), previouslyOnline = setOf(ben.id))
        assertEquals(listOf("Cleo"), repository.friends.value.map { it.shownName })
        assertEquals(Friends.MAX, 200)
    }

    @Test
    fun adoptingAnIdentityKeepsTheListAndNeverListsYourself() {
        val storage = object : ProfileStorage {
            val data = HashMap<String, String>()
            override fun read(key: String) = data[key]
            override fun write(key: String, value: String?) {
                if (value == null) data.remove(key) else data[key] = value
            }
        }
        val repository = ProfileRepository(storage, newId = { ann.id }, nowMs = { 42 })
        repository.save("Ann", "cat", "ff9500")
        repository.addFriend(ben)
        repository.addFriend(ProfileCard("cccccccc-cccc-4ccc-8ccc-cccccccccccc", "Old me", "cat", "ff9500"))

        val adopted = repository.adopt(ProfileCard("cccccccc-cccc-4ccc-8ccc-cccccccccccc", "Ann", "cat", "ff9500"))
        assertEquals("cccccccc-cccc-4ccc-8ccc-cccccccccccc", adopted.id)
        assertEquals(42, adopted.createdAt)
        assertEquals(listOf(ben.id), repository.friends.value.map { it.id })
    }
}
