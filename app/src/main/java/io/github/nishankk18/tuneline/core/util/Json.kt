package io.github.nishankk18.tuneline.core.util

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive

/**
 * IPTV panels return the same field as a number, a string, "" or null depending on the server,
 * so every provider reads JSON through these forgiving accessors instead of strict DTOs.
 */
val LenientJson = Json {
    ignoreUnknownKeys = true
    isLenient = true
    coerceInputValues = true
    explicitNulls = false
}

fun JsonElement?.obj(): JsonObject? = this as? JsonObject

fun JsonElement?.arr(): JsonArray? = this as? JsonArray

fun JsonObject.str(key: String): String? {
    val p = this[key] as? JsonPrimitive ?: return null
    if (p is JsonNull) return null
    val s = p.content.trim()
    return s.ifEmpty { null }
}

fun JsonObject.int(key: String): Int? = str(key)?.let { it.toIntOrNull() ?: it.toDoubleOrNull()?.toInt() }

fun JsonObject.long(key: String): Long? = str(key)?.let { it.toLongOrNull() ?: it.toDoubleOrNull()?.toLong() }

fun JsonObject.bool(key: String): Boolean = when (str(key)?.lowercase()) {
    "1", "true", "yes" -> true
    else -> false
}

/** A field that may be a string or an array of strings (Xtream backdrop_path). */
fun JsonObject.firstString(key: String): String? = when (val e = this[key]) {
    is JsonArray -> e.firstNotNullOfOrNull { (it as? JsonPrimitive)?.content?.takeIf(String::isNotBlank) }
    is JsonPrimitive -> if (e is JsonNull) null else e.content.takeIf(String::isNotBlank)
    else -> null
}
