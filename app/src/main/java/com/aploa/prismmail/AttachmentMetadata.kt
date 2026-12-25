package com.aploa.prismmail

import org.json.JSONArray
import org.json.JSONObject

internal data class MailAttachment(val index: Int, val name: String, val size: String, val mimeType: String)

/** Metadata only. Download paths are constructed from the authorized mail ID and index, never server-provided URLs. */
internal fun parseAttachments(values: JSONArray?): List<MailAttachment> {
    if (values == null) return emptyList()
    val result = LinkedHashMap<Int, MailAttachment>()
    for (i in 0 until values.length()) {
        val value = values.opt(i)
        val obj = value as? JSONObject
        val index = if (obj?.has("index") == true) {
            val raw = obj.opt("index")
            raw?.toString()?.toIntOrNull()?.takeIf { it >= 0 } ?: continue
        } else i
        val name = when (value) {
            is JSONObject -> value.optString("name").ifBlank { value.optString("filename") }
            is String -> value
            else -> continue
        }.ifBlank { "attachment_$index" }
        val mime = obj?.optString("content_type")?.substringBefore(';')?.trim()?.lowercase()
            ?.takeIf { it.matches(Regex("[a-z0-9!#$&^_.+-]+/[a-z0-9!#$&^_.+-]+")) }
            ?: "application/octet-stream"
        val size = obj?.optString("size")?.ifBlank {
            obj.optLong("size_bytes", -1).takeIf { it >= 0 }?.let { "$it B" }.orEmpty()
        }.orEmpty()
        result.putIfAbsent(index, MailAttachment(index, name, size, mime))
    }
    return result.values.toList()
}

internal fun saveAttachmentName(name: String): String =
    name.replace(Regex("[\\\\/\\p{Cntrl}]"), "_").trim().trim('.').take(180).ifBlank { "attachment" }
