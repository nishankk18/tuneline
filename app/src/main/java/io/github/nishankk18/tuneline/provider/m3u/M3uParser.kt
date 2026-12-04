package io.github.nishankk18.tuneline.provider.m3u

import java.io.BufferedReader

data class M3uHeader(
    val tvgUrls: List<String> = emptyList(),
    val tvgShiftHours: Double = 0.0,
    val catchup: String? = null,
    val catchupSource: String? = null,
    val catchupDays: Int = 0,
    val userAgent: String? = null,
)

data class M3uEntry(
    val name: String,
    val url: String,
    val attrs: Map<String, String>,
    val group: String,
    /** Request headers from #EXTVLCOPT, #EXTHTTP or "url|Header=value" syntax. */
    val headers: Map<String, String>,
    val isDash: Boolean = false,
    val drm: Boolean = false,
) {
    val tvgId: String? get() = attrs["tvg-id"]?.takeIf { it.isNotBlank() }
    val tvgName: String? get() = attrs["tvg-name"]?.takeIf { it.isNotBlank() }
    val logo: String? get() = (attrs["tvg-logo"] ?: attrs["logo"])?.takeIf { it.isNotBlank() }
    val chno: Int? get() = (attrs["tvg-chno"] ?: attrs["channel-number"] ?: attrs["tvg-num"])?.trim()?.toIntOrNull()
    val catchup: String? get() = (attrs["catchup"] ?: attrs["catchup-type"])?.takeIf { it.isNotBlank() }
    val catchupSource: String? get() = attrs["catchup-source"]?.takeIf { it.isNotBlank() }
    val catchupDays: Int? get() = (attrs["catchup-days"] ?: attrs["timeshift"] ?: attrs["tvg-rec"])?.trim()?.toIntOrNull()
}

/**
 * Line-by-line M3U/M3U8 parser. Handles BOMs, CRLF, quoted attributes containing commas,
 * #EXTGRP, #EXTVLCOPT, #KODIPROP, #EXTHTTP and Kodi-style "url|User-Agent=..." headers.
 */
object M3uParser {
    private val ATTR = Regex("""([\w-]+)\s*=\s*"([^"]*)"""")
    private val ATTR_UNQUOTED = Regex("""([\w-]+)=([^\s",]+)""")

    suspend fun parse(
        reader: BufferedReader,
        onHeader: suspend (M3uHeader) -> Unit = {},
        onEntry: suspend (M3uEntry) -> Unit,
    ) {
        var header = M3uHeader()
        var pendingInf: String? = null
        var pendingGroup: String? = null
        val pendingHeaders = LinkedHashMap<String, String>()
        var pendingDash = false
        var pendingDrm = false
        var first = true

        while (true) {
            var line = reader.readLine() ?: break
            if (first) {
                line = line.removePrefix("\uFEFF")
                first = false
            }
            line = line.trim()
            if (line.isEmpty()) continue

            when {
                line.startsWith("#EXTM3U", ignoreCase = true) -> {
                    header = parseHeader(line)
                    onHeader(header)
                }
                line.startsWith("#EXTINF", ignoreCase = true) -> {
                    pendingInf = line
                }
                line.startsWith("#EXTGRP:", ignoreCase = true) -> {
                    pendingGroup = line.substringAfter(':').trim()
                }
                line.startsWith("#EXTVLCOPT:", ignoreCase = true) -> {
                    val opt = line.substringAfter(':')
                    val k = opt.substringBefore('=').trim().lowercase()
                    val v = opt.substringAfter('=', "").trim()
                    when (k) {
                        "http-user-agent" -> pendingHeaders["User-Agent"] = v
                        "http-referrer", "http-referer" -> pendingHeaders["Referer"] = v
                        "http-origin" -> pendingHeaders["Origin"] = v
                    }
                }
                line.startsWith("#EXTHTTP:", ignoreCase = true) -> {
                    // #EXTHTTP:{"cookie":"...","User-Agent":"..."}
                    Regex(""""([^"]+)"\s*:\s*"([^"]*)"""").findAll(line.substringAfter(':')).forEach {
                        val k = it.groupValues[1]
                        pendingHeaders[if (k.equals("cookie", true)) "Cookie" else k] = it.groupValues[2]
                    }
                }
                line.startsWith("#KODIPROP:", ignoreCase = true) -> {
                    val prop = line.substringAfter(':')
                    val k = prop.substringBefore('=').trim().lowercase()
                    val v = prop.substringAfter('=', "").trim()
                    if (k.endsWith("manifest_type") && v.equals("mpd", true)) pendingDash = true
                    if (k.endsWith("license_type") || k.endsWith("license_key")) pendingDrm = true
                    if (k.endsWith("stream_headers")) parsePipeHeaders(v).forEach { (hk, hv) -> pendingHeaders[hk] = hv }
                }
                line.startsWith("#") -> Unit
                else -> {
                    val inf = pendingInf
                    if (inf != null) {
                        val (url, pipeHeaders) = splitPipe(line)
                        val attrs = parseAttrs(inf)
                        val name = displayName(inf).ifBlank { attrs["tvg-name"].orEmpty() }.ifBlank { url.substringAfterLast('/') }
                        val group = attrs["group-title"]?.takeIf { it.isNotBlank() } ?: pendingGroup ?: ""
                        val headers = LinkedHashMap(pendingHeaders).apply { putAll(pipeHeaders) }
                        onEntry(
                            M3uEntry(
                                name = name.trim(),
                                url = url,
                                attrs = attrs,
                                group = group.trim(),
                                headers = headers,
                                isDash = pendingDash || url.contains(".mpd", true),
                                drm = pendingDrm,
                            )
                        )
                    }
                    pendingInf = null
                    pendingGroup = null
                    pendingHeaders.clear()
                    pendingDash = false
                    pendingDrm = false
                }
            }
        }
    }

    fun parseHeader(line: String): M3uHeader {
        val attrs = parseAttrs(line)
        val urls = listOfNotNull(attrs["url-tvg"], attrs["x-tvg-url"], attrs["tvg-url"])
            .flatMap { it.split(',') }
            .map { it.trim() }
            .filter { it.isNotEmpty() }
            .distinct()
        return M3uHeader(
            tvgUrls = urls,
            tvgShiftHours = attrs["tvg-shift"]?.toDoubleOrNull() ?: 0.0,
            catchup = (attrs["catchup"] ?: attrs["catchup-type"])?.takeIf { it.isNotBlank() },
            catchupSource = attrs["catchup-source"]?.takeIf { it.isNotBlank() },
            catchupDays = (attrs["catchup-days"])?.toIntOrNull() ?: 0,
            userAgent = attrs["user-agent"] ?: attrs["http-user-agent"],
        )
    }

    fun parseAttrs(line: String): Map<String, String> {
        val out = LinkedHashMap<String, String>()
        // Only look at the part before the display-name comma so names can't inject attributes.
        val head = line.substring(0, nameCommaIndex(line).takeIf { it >= 0 } ?: line.length)
        ATTR.findAll(head).forEach { out[it.groupValues[1].lowercase()] = it.groupValues[2] }
        ATTR_UNQUOTED.findAll(head).forEach { out.putIfAbsent(it.groupValues[1].lowercase(), it.groupValues[2]) }
        return out
    }

    /** Text after the comma that follows the last quoted attribute (names may contain commas). */
    fun displayName(line: String): String {
        val i = nameCommaIndex(line)
        return if (i >= 0) line.substring(i + 1).trim() else ""
    }

    private fun nameCommaIndex(line: String): Int {
        var inQuotes = false
        for (i in line.indices) {
            val c = line[i]
            if (c == '"') inQuotes = !inQuotes
            else if (c == ',' && !inQuotes) return i
        }
        return -1
    }

    private fun splitPipe(raw: String): Pair<String, Map<String, String>> {
        val i = raw.indexOf('|')
        if (i < 0) return raw to emptyMap()
        return raw.substring(0, i) to parsePipeHeaders(raw.substring(i + 1))
    }

    private fun parsePipeHeaders(s: String): Map<String, String> =
        s.split('&').mapNotNull { kv ->
            val k = kv.substringBefore('=').trim()
            val v = kv.substringAfter('=', "").trim()
            if (k.isEmpty() || v.isEmpty()) null
            else normalizeHeaderName(k) to java.net.URLDecoder.decode(v, "UTF-8")
        }.toMap()

    private fun normalizeHeaderName(k: String) = when (k.lowercase()) {
        "user-agent" -> "User-Agent"
        "referer", "referrer" -> "Referer"
        "origin" -> "Origin"
        "cookie" -> "Cookie"
        else -> k
    }
}
