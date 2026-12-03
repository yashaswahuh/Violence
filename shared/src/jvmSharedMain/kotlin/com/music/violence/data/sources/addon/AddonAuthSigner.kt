package com.music.violence.data.sources.addon

import java.net.URI
import java.security.SecureRandom
import javax.crypto.Mac
import javax.crypto.spec.SecretKeySpec

/**
 * Violence Addon Auth v1 request signer (modeled on BitChord Addon Auth v1).
 *
 * Signs every addon request with `X-Violence-Client` and `X-Violence-App-Proof`
 * (`<tsSec>.<nonce>.<hmacSha256Hex>`) so addons locked to Violence can verify
 * that calls originate from a Violence app instance.
 */
object AddonAuthSigner {

    const val HEADER_CLIENT = "X-Violence-Client"
    const val HEADER_PROOF = "X-Violence-App-Proof"
    const val DEFAULT_LOCK_SECRET = "violence-addon-lock-v1-8f2a9c4d7e1b6a305d8e2c9f4b1a7d63"

    private val random = SecureRandom()

    fun headersFor(
        url: String,
        platform: String,
        appVersion: String = "0.9.5",
        method: String = "GET",
        secret: String = DEFAULT_LOCK_SECRET,
        timestampSec: Long = System.currentTimeMillis() / 1000L,
        nonce: String = nextNonce(),
    ): Map<String, String> {
        val (host, pathAndQuery) = canonicalHostAndPath(url)
        val tsStr = timestampSec.toString()
        val payload = "${method.uppercase()}\n$pathAndQuery\n$host\n$tsStr\n$nonce"
        val sig = hmacSha256Hex(secret, payload)
        return mapOf(
            HEADER_CLIENT to "violence/${platform.lowercase()}/$appVersion",
            HEADER_PROOF to "$tsStr.$nonce.$sig",
        )
    }

    internal fun canonicalHostAndPath(url: String): Pair<String, String> {
        val uri = URI(url)
        val scheme = uri.scheme?.lowercase() ?: "https"
        val rawHost = uri.host?.lowercase().orEmpty()
        val port = uri.port
        val host = if (port != -1 && !((scheme == "http" && port == 80) || (scheme == "https" && port == 443))) {
            "$rawHost:$port"
        } else {
            rawHost
        }
        val rawPath = uri.rawPath?.ifEmpty { "/" } ?: "/"
        val rawQuery = uri.rawQuery?.let { "?$it" }.orEmpty()
        return host to (rawPath + rawQuery)
    }

    private fun hmacSha256Hex(secret: String, payload: String): String {
        val mac = Mac.getInstance("HmacSHA256")
        mac.init(SecretKeySpec(secret.toByteArray(Charsets.UTF_8), "HmacSHA256"))
        val bytes = mac.doFinal(payload.toByteArray(Charsets.UTF_8))
        return buildString(bytes.size * 2) {
            for (b in bytes) append(((b.toInt() ushr 4) and 0xF).toString(16)).append((b.toInt() and 0xF).toString(16))
        }
    }

    private fun nextNonce(): String {
        val bytes = ByteArray(8)
        random.nextBytes(bytes)
        return buildString(16) {
            for (b in bytes) append(((b.toInt() ushr 4) and 0xF).toString(16)).append((b.toInt() and 0xF).toString(16))
        }
    }
}
