package com.music.violence.data.sources.addon

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class AddonAuthSignerTest {
    @Test
    fun `headersFor signs canonical host, path, query and timestamp`() {
        val headers = AddonAuthSigner.headersFor(
            url = "https://hlok2u.example.workers.dev:443/search?q=music&quality=HI_RES",
            platform = "android",
            appVersion = "0.9.5",
            timestampSec = 1700000000L,
            nonce = "0123456789abcdef",
        )
        assertEquals("violence/android/0.9.5", headers[AddonAuthSigner.HEADER_CLIENT])
        val proof = headers[AddonAuthSigner.HEADER_PROOF]!!
        val parts = proof.split('.')
        assertEquals(3, parts.size)
        assertEquals("1700000000", parts[0])
        assertEquals("0123456789abcdef", parts[1])
        assertEquals(64, parts[2].length)
        assertTrue(parts[2].all { it in '0'..'9' || it in 'a'..'f' })

        val (host, path) = AddonAuthSigner.canonicalHostAndPath("http://localhost:8787/manifest.json")
        assertEquals("localhost:8787", host)
        assertEquals("/manifest.json", path)
    }
}
