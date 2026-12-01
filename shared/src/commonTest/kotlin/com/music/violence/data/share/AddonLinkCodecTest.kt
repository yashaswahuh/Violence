package com.music.violence.data.share

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertTrue

class AddonLinkCodecTest {

    @Test
    fun roundTripsCustomAndWebAddonLinks() {
        val uri = AddonLinkCodec.toUri(
            url = "https://vi-addon.example.workers.dev/c/abc123/manifest.json",
            name = "Vi-Addon Lossless",
        )
        assertTrue(uri.startsWith("violence://addon?v=1&u="))
        val parsed = IncomingLinks.parse(uri)
        val addon = assertIs<IncomingLink.Addon>(parsed)
        assertEquals("https://vi-addon.example.workers.dev/c/abc123/manifest.json", addon.ref.url)
        assertEquals("Vi-Addon Lossless", addon.ref.name)

        val webUri = AddonLinkCodec.toUri("https://vi-addon.example.workers.dev", name = "Vi", web = true)
        assertTrue(webUri.startsWith("https://yashaswahuh.is-a.dev/Violence/addon?v=1&u="))
        val webParsed = assertIs<IncomingLink.Addon>(IncomingLinks.parse(webUri))
        assertEquals("https://vi-addon.example.workers.dev", webParsed.ref.url)
    }

    @Test
    fun rejectsUnsafeSchemesAndPublicPlainHttp() {
        assertFalse(AddonLinkCodec.isAllowedAddonUrl("file:///etc/passwd"))
        assertFalse(AddonLinkCodec.isAllowedAddonUrl("javascript:alert(1)"))
        assertFalse(AddonLinkCodec.isAllowedAddonUrl("http://public-addon.example.com"))
        assertTrue(AddonLinkCodec.isAllowedAddonUrl("http://192.168.1.42:8787"))
        assertTrue(AddonLinkCodec.isAllowedAddonUrl("http://localhost:8787"))

        val bad = IncomingLinks.parse("violence://addon?v=1&u=http%3A%2F%2Fpublic.example.com")
        val inv = assertIs<IncomingLink.Invalid>(bad)
        assertEquals(InvalidReason.MALFORMED, inv.reason)
    }
}
