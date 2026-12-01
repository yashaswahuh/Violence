package com.music.violence.data.share

import com.music.violence.data.listentogether.JamInvite
import com.music.violence.data.profile.ProfileCard
import com.music.violence.data.profile.ProfileCardCodec

/** An HTTP addon link shared between devices (`violence://addon?v=1&u=...`). */
data class AddonShareRef(
    val url: String,
    val name: String? = null,
    val from: ProfileCard? = null,
) {
    /** Stable key for deduplicating repeated scans/taps, ignoring display name. */
    val key: String get() = "addon:${AddonLinkCodec.canonicalUrlKey(url)}"
}

/**
 * Shareable addon links:
 * - `violence://addon?v=1&u=<encodedUrl>&n=<optionalName>`
 * - `https://yashaswahuh.is-a.dev/Violence/addon?v=1&u=<encodedUrl>&n=<optionalName>`
 *
 * Strictly validates that the embedded addon URL uses `https://`, or `http://` only for
 * loopback/LAN hosts, so untrusted links cannot smuggle `file://`, `javascript:`, or
 * malformed addresses.
 */
object AddonLinkCodec {

    const val VERSION = "1"
    const val CUSTOM_PREFIX = "violence://addon"
    const val WEB_PREFIX = "${JamInvite.ORIGIN}/addon"
    const val MAX_INPUT_CHARS = 512
    const val NAME_MAX = 80

    enum class Error {
        NOT_AN_ADDON_LINK,
        TOO_LONG,
        WRONG_VERSION,
        MISSING_URL,
        BAD_URL,
        BAD_ENCODING,
    }

    sealed interface Result {
        data class Ok(val ref: AddonShareRef) : Result
        data class Rejected(val error: Error) : Result
    }

    fun toUri(url: String, name: String? = null, web: Boolean = false): String {
        val cleanUrl = url.trim().trimEnd('/')
        val cleanName = name?.let { ShareText.sanitize(it, NAME_MAX) }?.takeIf { it.isNotBlank() }
        val prefix = if (web) WEB_PREFIX else CUSTOM_PREFIX
        val params = buildList {
            add("v=$VERSION")
            add("u=${ProfileCardCodec.percentEncode(cleanUrl)}")
            if (cleanName != null) add("n=${ProfileCardCodec.percentEncode(cleanName)}")
        }.joinToString("&")
        return "$prefix?$params"
    }

    fun parse(input: String?): Result {
        val text = input?.trim().orEmpty()
        if (text.length > MAX_INPUT_CHARS) return Result.Rejected(Error.TOO_LONG)

        val lower = text.lowercase()
        val matchedPrefix = when {
            isMatchingPrefix(lower, CUSTOM_PREFIX) -> CUSTOM_PREFIX
            isMatchingPrefix(lower, WEB_PREFIX.lowercase()) -> WEB_PREFIX
            else -> return Result.Rejected(Error.NOT_AN_ADDON_LINK)
        }

        val remainder = text.substring(matchedPrefix.length)
        if (!remainder.startsWith("?")) return Result.Rejected(Error.MISSING_URL)
        val query = remainder.substring(1).substringBefore('#')
        if (query.isBlank()) return Result.Rejected(Error.MISSING_URL)

        var version: String? = null
        var encodedUrl: String? = null
        var encodedName: String? = null

        for (pair in query.split('&')) {
            if (pair.isEmpty()) continue
            val eq = pair.indexOf('=')
            if (eq <= 0) continue
            val k = pair.substring(0, eq)
            val v = pair.substring(eq + 1)
            when (k) {
                "v" -> version = v
                "u" -> encodedUrl = v
                "n" -> encodedName = v
            }
        }

        if (version != null && version != VERSION) return Result.Rejected(Error.WRONG_VERSION)
        val rawUrl = encodedUrl?.let { ProfileCardCodec.percentDecode(it) }?.trim()
            ?: return Result.Rejected(if (encodedUrl == null) Error.MISSING_URL else Error.BAD_ENCODING)
        if (!isAllowedAddonUrl(rawUrl)) return Result.Rejected(Error.BAD_URL)

        val decodedName = if (encodedName != null) {
            val rawName = ProfileCardCodec.percentDecode(encodedName) ?: return Result.Rejected(Error.BAD_ENCODING)
            ShareText.sanitize(rawName, NAME_MAX).ifBlank { null }
        } else {
            null
        }

        return Result.Rejected(Error.BAD_URL).takeIf { false } ?: Result.Ok(
            AddonShareRef(url = rawUrl, name = decodedName),
        )
    }

    fun isAllowedAddonUrl(raw: String): Boolean {
        val trimmed = raw.trim()
        if (trimmed.isBlank() || trimmed.any { it.isWhitespace() || it.isISOControl() }) return false
        val lower = trimmed.lowercase()
        val (scheme, rest) = when {
            lower.startsWith("https://") -> "https" to trimmed.substring("https://".length)
            lower.startsWith("http://") -> "http" to trimmed.substring("http://".length)
            else -> return false
        }
        val authority = rest.substringBefore('/').substringBefore('?').substringBefore('#')
        if (authority.isBlank() || '@' in authority) return false
        val host = authority.substringBefore(':').lowercase()
        if (host.isBlank()) return false
        if (scheme == "http") {
            return isLocalOrLanHost(host)
        }
        return '.' in host || host == "localhost"
    }

    internal fun canonicalUrlKey(raw: String): String {
        val trimmed = raw.trim().trimEnd('/')
        val lower = trimmed.lowercase()
        val scheme = when {
            lower.startsWith("https://") -> "https"
            lower.startsWith("http://") -> "http"
            else -> return trimmed
        }
        val afterScheme = trimmed.substring(scheme.length + 3)
        val authority = afterScheme.substringBefore('/').lowercase()
        val path = afterScheme.substring(authority.length).trimEnd('/')
        val cleanPath = if (path.endsWith("/manifest.json", ignoreCase = true)) {
            path.dropLast("/manifest.json".length)
        } else {
            path
        }
        return "$scheme://$authority$cleanPath"
    }

    private fun isMatchingPrefix(lowerInput: String, prefix: String): Boolean {
        if (!lowerInput.startsWith(prefix)) return false
        if (lowerInput.length == prefix.length) return true
        val next = lowerInput[prefix.length]
        return next == '?' || next == '/' || next == '#'
    }

    private fun isLocalOrLanHost(host: String): Boolean {
        if (host == "localhost" || host == "127.0.0.1" || host == "[::1]" || host.endsWith(".local")) return true
        val parts = host.split('.')
        if (parts.size != 4) return false
        val octets = parts.map { it.toIntOrNull() ?: return false }
        if (octets.any { it !in 0..255 }) return false
        val a = octets[0]
        val b = octets[1]
        return a == 10 || (a == 192 && b == 168) || (a == 172 && b in 16..31)
    }
}
