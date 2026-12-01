package com.music.violence.data.sources.addon

import kotlinx.serialization.json.Json
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class AddonProtocolTest {

    private val json = Json { ignoreUnknownKeys = true; isLenient = true }

    @Test
    fun decodesExtendedManifestAndExtras() {
        val manifest = json.decodeFromString<AddonManifestDto>(
            """
            {
              "id": "com.violence.viaddon",
              "name": "Vi-Addon",
              "version": "1.0.0",
              "resources": ["search", "stream", "lyrics", "autoeq"],
              "allowDownloads": 1,
              "checkValidLossless": 0,
              "settings": [
                {
                  "key": "quality",
                  "type": "select",
                  "label": "Audio Quality",
                  "default": "LOSSLESS",
                  "options": [{"value": "LOSSLESS", "label": "Lossless FLAC"}]
                }
              ]
            }
            """.trimIndent(),
        )
        assertTrue(manifest.downloadsAllowed)
        assertFalse(manifest.requiresLosslessOutput)
        assertTrue(manifest.declares("lyrics"))
        assertTrue(manifest.declares("autoeq"))
        assertEquals("Audio Quality", manifest.settings.single().displayLabel)
        assertEquals("LOSSLESS", manifest.settings.single().defaultValue)
    }
}
