package com.music.violence.data.sources.addon

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull

/**
 * Shared BitChord & Violence HTTP addon wire protocol DTOs.
 *
 * Kept in `:shared` so Android Phone, Android TV, and Desktop share one canonical
 * definition of manifests, settings schemas, search rows, streams, and optional
 * extras (`lyrics`, `canvas`, `autoeq`).
 */
@Serializable
data class AddonManifestDto(
    @SerialName("id") val id: String = "",
    @SerialName("name") val name: String = "",
    @SerialName("version") val version: String = "",
    @SerialName("description") val description: String = "",
    @SerialName("resources") val resources: List<String> = emptyList(),
    @SerialName("settings") val settings: List<AddonSettingDto> = emptyList(),
    @SerialName("allowDownloads") val allowDownloads: JsonElement? = null,
    @SerialName("checkValidLossless") val checkValidLossless: JsonElement? = null,
) {
    val downloadsAllowed: Boolean get() = allowDownloads.asAddonFlag() ?: true
    val requiresLosslessOutput: Boolean get() = checkValidLossless.asAddonFlag() ?: false
    val displayName: String get() = name.ifBlank { id }
    val isPlayable: Boolean get() = resources.isEmpty() || declares("search")

    fun declares(resource: String): Boolean =
        resources.any { it.equals(resource, ignoreCase = true) }
}

@Serializable
data class AddonSettingDto(
    @SerialName("key") val key: String = "",
    @SerialName("type") val type: String = "",
    @SerialName("label") val label: String = "",
    @SerialName("help") val help: String = "",
    @SerialName("default") val default: JsonElement? = null,
    @SerialName("options") val options: List<AddonSettingOptionDto> = emptyList(),
) {
    val defaultValue: String? get() = default?.asAddonQueryValue()
    val displayLabel: String get() = label.ifBlank { key }
}

@Serializable
data class AddonSettingOptionDto(
    @SerialName("value") val value: JsonElement? = null,
    @SerialName("label") val label: String = "",
) {
    val stringValue: String? get() = value?.asAddonQueryValue()
    val displayLabel: String get() = label.ifBlank { stringValue.orEmpty() }
}

@Serializable
data class AddonLyricsResponseDto(
    @SerialName("syncedLyrics") val syncedLyrics: String? = null,
    @SerialName("plainLyrics") val plainLyrics: String? = null,
    @SerialName("source") val source: String? = null,
)

@Serializable
data class AddonCanvasResponseDto(
    @SerialName("url") val url: String = "",
    @SerialName("mimeType") val mimeType: String? = null,
    @SerialName("source") val source: String? = null,
)

@Serializable
data class AddonAutoEqProfileDto(
    @SerialName("model") val model: String = "",
    @SerialName("source") val source: String = "",
    @SerialName("category") val category: String = "",
    @SerialName("parametricText") val parametricText: String = "",
)

@Serializable
data class AddonAutoEqResponseDto(
    @SerialName("profiles") val profiles: List<AddonAutoEqProfileDto> = emptyList(),
)

fun JsonElement?.asAddonFlag(): Boolean? {
    val primitive = this as? JsonPrimitive ?: return null
    if (primitive is JsonNull) return null
    primitive.booleanOrNull?.let { return it }
    return when (primitive.content.trim().lowercase()) {
        "1", "true", "yes", "on" -> true
        "0", "false", "no", "off" -> false
        else -> primitive.content.toDoubleOrNull()?.let { it != 0.0 }
    }
}

fun JsonElement.asAddonQueryValue(): String? {
    if (this is JsonNull) return null
    val primitive = this as? JsonPrimitive ?: return null
    return primitive.content.ifBlank { null }
}
