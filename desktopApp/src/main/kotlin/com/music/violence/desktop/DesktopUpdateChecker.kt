package com.music.violence.desktop

import io.ktor.client.HttpClient
import io.ktor.client.engine.cio.CIO
import io.ktor.client.plugins.HttpTimeout
import io.ktor.client.request.get
import io.ktor.client.request.header
import io.ktor.client.statement.bodyAsText
import io.ktor.http.isSuccess
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import java.net.URI

/**
 * Checks `update.json` from [resolvedInfoUrl] at most once a day and notifies the user
 * when a newer desktop version or release is available.
 *
 * Sideloaded installations are not auto-replaced; the user is offered a download link
 * or directed to the release page.
 */
internal object DesktopUpdateChecker {

    data class UpdateInfo(
        val version: String,
        val releaseUrl: String,
        /** The installer for this platform, or null when the release has none. */
        val downloadUrl: String?,
        val notes: String?,
    )

    data class ParsedUpdate(
        val versionCode: Int?,
        val versionName: String,
        val notes: String?,
        val page: String,
        val downloadUrl: String?,
        val sha256: String?,
    )

    const val DEFAULT_UPDATE_URL = "https://yashaswahuh.is-a.dev/Violence/updates/update.json"
    internal const val GITHUB_REPO = "yashaswahuh/Violence"
    private const val GITHUB_RELEASES_URL = "https://api.github.com/repos/$GITHUB_REPO/releases?per_page=5"
    internal const val CHECK_INTERVAL_MS = 24L * 60 * 60 * 1000L
    private const val PREFS_KEY_LAST_CHECK = "desktop_update_last_check_ms"
    private const val PREFS_KEY_LAST_BODY = "desktop_update_last_body"
    private const val PREFS_KEY_GH_LAST_CHECK = "desktop_update_gh_last_check_ms"
    private const val PREFS_KEY_GH_LAST_BODY = "desktop_update_gh_last_body"

    val currentVersion: String = System.getProperty("violence.version") ?: "v1.0.0"
    val currentVersionCode: Int = System.getProperty("violence.version.code")?.toIntOrNull() ?: 40

    fun resolvedInfoUrl(): String =
        System.getProperty("violence.update.url")?.takeIf(String::isNotBlank)
            ?: System.getenv("UPDATE_INFO_URL")?.takeIf(String::isNotBlank)
            ?: DEFAULT_UPDATE_URL

    private val json = Json { ignoreUnknownKeys = true }

    private val http = HttpClient(CIO) {
        install(HttpTimeout) {
            requestTimeoutMillis = 15_000
            connectTimeoutMillis = 10_000
        }
    }

    suspend fun check(persistence: DesktopPersistence = DesktopPersistence()): UpdateInfo? =
        withContext(Dispatchers.IO) {
            runCatching {
                val infoUrl = resolvedInfoUrl().trim()
                val primaryOk = infoUrl.startsWith("https://", ignoreCase = true) || infoUrl.startsWith("file://", ignoreCase = true)
                val now = System.currentTimeMillis()
                val parsed = (if (primaryOk) {
                    loadCachedOrFetch(persistence, infoUrl, PREFS_KEY_LAST_CHECK, PREFS_KEY_LAST_BODY, now, github = false) {
                        parseUpdate(it, infoUrl)
                    }
                } else {
                    null
                }) ?: loadCachedOrFetch(persistence, GITHUB_RELEASES_URL, PREFS_KEY_GH_LAST_CHECK, PREFS_KEY_GH_LAST_BODY, now, github = true) {
                    parseGithubReleases(it)
                } ?: return@runCatching null

                val isNewerVersion = if (parsed.versionCode != null && parsed.versionCode > 0) {
                    parsed.versionCode > currentVersionCode
                } else {
                    isNewer(parsed.versionName.removePrefix("v"), currentVersion.removePrefix("v"))
                }
                if (!isNewerVersion) return@runCatching null

                UpdateInfo(
                    version = parsed.versionName,
                    releaseUrl = parsed.page,
                    downloadUrl = parsed.downloadUrl,
                    notes = parsed.notes,
                )
            }.getOrNull()
        }

    private suspend fun loadCachedOrFetch(
        persistence: DesktopPersistence,
        url: String,
        checkKey: String,
        bodyKey: String,
        now: Long,
        github: Boolean,
        parser: (String) -> ParsedUpdate?,
    ): ParsedUpdate? {
        val last = persistence.preferences.getLong(checkKey, 0L)
        var body = persistence.preferences.get(bodyKey, null)
        if (body == null || now - last >= CHECK_INTERVAL_MS || now < last) {
            val fetched = fetch(url, github)
            if (fetched != null && parser(fetched) != null) {
                body = fetched
                persistence.preferences.putLong(checkKey, now)
                persistence.saveString(bodyKey, fetched)
            } else if (fetched != null) {
                body = null
            }
        }
        return body?.let(parser)
    }

    private suspend fun fetch(url: String, github: Boolean = false): String? = runCatching {
        val response = http.get(url) {
            header("Cache-Control", "no-cache")
            if (github) {
                header("Accept", "application/vnd.github+json")
                header("User-Agent", "Violence-updater")
            } else {
                header("Accept", "application/json")
            }
        }
        if (response.status.isSuccess()) response.bodyAsText() else null
    }.getOrNull()

    internal fun parseGithubReleases(
        body: String,
        os: String = currentPlatformOs(),
    ): ParsedUpdate? = runCatching {
        val release = json.parseToJsonElement(body).jsonArray
            .mapNotNull { it as? JsonObject }
            .firstOrNull { (it["draft"] as? JsonPrimitive)?.contentOrNull != "true" }
            ?: return@runCatching null
        val tag = release["tag_name"]?.jsonPrimitive?.contentOrNull?.trim()?.takeIf(String::isNotEmpty)
            ?: return@runCatching null
        val version = tag.removePrefix("v").removePrefix("V")
        val notes = release["body"]?.jsonPrimitive?.contentOrNull?.trim()?.takeIf(String::isNotEmpty)?.take(4000)
        val page = release["html_url"]?.jsonPrimitive?.contentOrNull?.takeIf { it.startsWith("https://") }
            ?: "https://github.com/$GITHUB_REPO/releases"
        val assets = (release["assets"] as? JsonArray).orEmpty().mapNotNull { it as? JsonObject }
        val asset = pickGithubAsset(assets, os)
        val url = asset?.get("browser_download_url")?.jsonPrimitive?.contentOrNull?.takeIf { it.startsWith("https://") }
        val sha = asset?.get("digest")?.jsonPrimitive?.contentOrNull?.removePrefix("sha256:")?.trim()?.lowercase()
            ?.takeIf { Regex("[0-9a-f]{64}").matches(it) }
        ParsedUpdate(versionCode = null, versionName = version, notes = notes, page = page, downloadUrl = url, sha256 = sha)
    }.getOrNull()

    private fun pickGithubAsset(assets: List<JsonObject>, os: String): JsonObject? {
        fun nameOf(a: JsonObject) = a["name"]?.jsonPrimitive?.contentOrNull.orEmpty().lowercase()
        return when (os.lowercase()) {
            "windows" -> assets.firstOrNull { nameOf(it).endsWith(".exe") }
                ?: assets.firstOrNull { nameOf(it).endsWith(".msi") }
            "linux" -> assets.firstOrNull { nameOf(it).endsWith(".appimage") }
                ?: assets.firstOrNull { nameOf(it).endsWith(".deb") }
                ?: assets.firstOrNull { nameOf(it).endsWith(".rpm") }
            "macos-arm64" -> assets.firstOrNull { val n = nameOf(it); (n.endsWith(".dmg") || n.endsWith(".pkg")) && ("arm64" in n || "aarch64" in n) }
                ?: assets.firstOrNull { val n = nameOf(it); n.endsWith(".dmg") || n.endsWith(".pkg") }
            "macos-x64" -> assets.firstOrNull { val n = nameOf(it); (n.endsWith(".dmg") || n.endsWith(".pkg")) && ("x64" in n || "x86_64" in n || "intel" in n) }
                ?: assets.firstOrNull { val n = nameOf(it); (n.endsWith(".dmg") || n.endsWith(".pkg")) && "arm64" !in n && "aarch64" !in n }
                ?: assets.firstOrNull { val n = nameOf(it); n.endsWith(".dmg") || n.endsWith(".pkg") }
            else -> null
        }
    }

    internal fun parseUpdate(
        body: String,
        infoUrl: String,
        os: String = currentPlatformOs(),
    ): ParsedUpdate? = runCatching {
        val root = json.parseToJsonElement(body).jsonObject
        val desktopObj = root["desktop"] as? JsonObject
        val code = desktopObj?.get("versionCode")?.jsonPrimitive?.intOrNull
            ?: root["versionCode"]?.jsonPrimitive?.intOrNull
        val name = desktopObj?.get("versionName")?.jsonPrimitive?.contentOrNull?.takeIf(String::isNotBlank)
            ?: root["versionName"]?.jsonPrimitive?.contentOrNull?.takeIf(String::isNotBlank)
            ?: desktopObj?.get("tag_name")?.jsonPrimitive?.contentOrNull?.takeIf(String::isNotBlank)
            ?: root["tag_name"]?.jsonPrimitive?.contentOrNull?.takeIf(String::isNotBlank)
            ?: return@runCatching null

        val notes = when (val c = root["changelog"] ?: desktopObj?.get("changelog")) {
            is JsonArray -> c.mapNotNull { (it as? JsonPrimitive)?.contentOrNull?.trim()?.takeIf(String::isNotEmpty) }
                .joinToString("\n")
            is JsonPrimitive -> c.contentOrNull?.trim()
            else -> null
        }?.takeIf(String::isNotEmpty)

        val page = root["page"]?.jsonPrimitive?.contentOrNull?.let { resolveHttps(infoUrl, it) }
            ?: desktopObj?.get("page")?.jsonPrimitive?.contentOrNull?.let { resolveHttps(infoUrl, it) }
            ?: infoUrl

        val downloadUrl = resolveInstallerUrl(desktopObj, root, infoUrl, os)
        val sha = desktopObj?.get("sha256")?.jsonPrimitive?.contentOrNull?.trim()?.lowercase()
            ?.takeIf { Regex("[0-9a-f]{64}").matches(it) }

        ParsedUpdate(code, name, notes, page, downloadUrl, sha)
    }.getOrNull()

    private fun resolveInstallerUrl(
        desktopObj: JsonObject?,
        root: JsonObject,
        infoUrl: String,
        os: String,
    ): String? {
        if (desktopObj != null) {
            val key = when (os.lowercase()) {
                "windows" -> listOf("windows", "windows-x64-setup.exe", "msi", "exe", "url")
                "linux" -> listOf("linux", "AppImage", "deb", "url")
                "macos-arm64" -> listOf("macos-arm64", "macos_arm64", "dmg-arm64", "macos", "dmg", "pkg", "url")
                "macos-x64" -> listOf("macos-x64", "macos_x64", "dmg-x64", "macos", "dmg", "pkg", "url")
                "macos" -> {
                    val archSpecific = if (isArm64Arch()) {
                        listOf("macos-arm64", "macos_arm64", "dmg-arm64")
                    } else {
                        listOf("macos-x64", "macos_x64", "dmg-x64")
                    }
                    archSpecific + listOf("macos", "dmg", "pkg", "url")
                }
                else -> listOf("url")
            }
            for (k in key) {
                val candidate = desktopObj[k]?.jsonPrimitive?.contentOrNull?.takeIf(String::isNotBlank)
                if (candidate != null) {
                    val resolved = resolveHttps(infoUrl, candidate)
                    if (resolved != null) return resolved
                }
            }
        }
        val fallbackUrl = root["desktopUrl"]?.jsonPrimitive?.contentOrNull?.takeIf(String::isNotBlank)
        if (fallbackUrl != null) {
            return resolveHttps(infoUrl, fallbackUrl)
        }
        return null
    }

    private fun isArm64Arch(): Boolean {
        val arch = System.getProperty("os.arch").orEmpty().lowercase()
        return arch == "aarch64" || arch == "arm64"
    }

    private fun currentPlatformOs(): String = when {
        DesktopPlatform.isWindows -> "windows"
        DesktopPlatform.isLinux -> "linux"
        DesktopPlatform.isMac -> if (isArm64Arch()) "macos-arm64" else "macos-x64"
        else -> "unknown"
    }

    private fun resolveHttps(base: String, ref: String): String? = runCatching {
        URI(base).resolve(ref.trim())
            .takeIf { it.scheme.equals("https", ignoreCase = true) || it.scheme.equals("file", ignoreCase = true) }
            ?.toString()
    }.getOrNull()

    private class Parsed(val parts: List<Int>, val preRelease: Boolean)

    private fun parse(raw: String): Parsed {
        val cleaned = raw.trim().removePrefix("v").removePrefix("V")
        val dash = cleaned.indexOf('-')
        val base = if (dash >= 0) cleaned.substring(0, dash) else cleaned
        return Parsed(base.split('.').map { it.toIntOrNull() ?: 0 }, dash >= 0)
    }

    /** Numeric comparison, with a `-betaN` build counted as older than the plain release it leads up to. */
    internal fun isNewer(latest: String, current: String): Boolean {
        val l = parse(latest)
        val c = parse(current)
        for (i in 0 until maxOf(l.parts.size, c.parts.size)) {
            val a = l.parts.getOrElse(i) { 0 }
            val b = c.parts.getOrElse(i) { 0 }
            if (a != b) return a > b
        }
        return c.preRelease && !l.preRelease
    }
}
