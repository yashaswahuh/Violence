package com.music.violence.data.sources.module

import android.content.Context
import java.io.File

/**
 * App-private file store for user-imported `.js` module scripts (`local-addon://<id>`).
 * Kept safe inside `filesDir/addons` so scripts never require external storage permissions
 * and are automatically deleted when the user removes the source.
 */
object LocalAddonStorage {

    const val SCHEME = "local-addon://"

    private var rootDir: File? = null

    fun init(context: Context) {
        rootDir = File(context.applicationContext.filesDir, "addons").apply { mkdirs() }
    }

    fun isLocalUrl(url: String): Boolean = url.startsWith(SCHEME)

    fun idFromUrl(url: String): String? =
        url.takeIf { isLocalUrl(it) }?.removePrefix(SCHEME)?.trim()?.takeIf { it.isNotEmpty() }

    fun save(id: String, jsCode: String) {
        val dir = rootDir ?: return
        dir.mkdirs()
        File(dir, "${safeId(id)}.js").writeText(jsCode, Charsets.UTF_8)
    }

    fun read(id: String): String? {
        val dir = rootDir ?: return null
        val file = File(dir, "${safeId(id)}.js")
        return if (file.isFile) file.readText(Charsets.UTF_8) else null
    }

    fun delete(id: String) {
        val dir = rootDir ?: return
        File(dir, "${safeId(id)}.js").delete()
    }

    private fun safeId(id: String): String =
        id.replace(Regex("[^A-Za-z0-9._-]"), "_")
}
