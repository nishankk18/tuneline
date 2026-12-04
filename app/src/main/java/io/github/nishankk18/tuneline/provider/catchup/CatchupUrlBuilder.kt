package io.github.nishankk18.tuneline.provider.catchup

import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter

/**
 * Builds archive URLs for M3U channels from their catchup / catchup-source attributes.
 * Supports the modes used by Kodi's IPTV Simple client and TiviMate:
 * default, append, shift (timeshift), flussonic (fs / flussonic-hls / flussonic-ts) and xc.
 */
class CatchupUrlBuilder(
    private val zone: ZoneId = ZoneId.systemDefault(),
    private val nowSec: () -> Long = { System.currentTimeMillis() / 1000 },
) {

    /**
     * @param streamUrl the live URL
     * @param mode the M3U catchup / catchup-type value (null treated as "default" when a source exists)
     * @param source the catchup-source template
     * @param start programme start (UTC epoch seconds), already adjusted for any seek offset
     * @param end programme end (UTC epoch seconds)
     */
    fun build(streamUrl: String, mode: String?, source: String?, start: Long, end: Long): String? {
        val m = mode?.lowercase()?.trim().orEmpty()
        return when {
            m == "append" && !source.isNullOrBlank() -> streamUrl + expand(source, start, end)
            m == "shift" || m == "timeshift" -> {
                val sep = if (streamUrl.contains('?')) "&" else "?"
                "$streamUrl${sep}utc=$start&lutc=${nowSec()}"
            }
            m.startsWith("flussonic") || m == "fs" -> flussonic(streamUrl, start, end, m)
            m == "xc" -> xtream(streamUrl, start, end)
            !source.isNullOrBlank() -> {
                val expanded = expand(source, start, end)
                // A relative source is appended to the stream URL (Kodi behaviour).
                if (expanded.startsWith("http", ignoreCase = true) || expanded.startsWith("rtmp", ignoreCase = true)) expanded
                else streamUrl + expanded
            }
            else -> null
        }
    }

    fun expand(template: String, start: Long, end: Long): String {
        val duration = (end - start).coerceAtLeast(0)
        val now = nowSec()
        val startZ = Instant.ofEpochSecond(start).atZone(zone)
        val endZ = Instant.ofEpochSecond(end).atZone(zone)
        var out = template

        // Kodi-style formatted times: ${(b)yyyy-MM-dd HH:mm} and ${(e)...}
        out = FORMATTED.replace(out) { mr ->
            val which = mr.groupValues[1]
            val fmt = mr.groupValues[2]
            runCatching { DateTimeFormatter.ofPattern(fmt).format(if (which == "b") startZ else endZ) }.getOrDefault(mr.value)
        }
        // {duration:60} = duration divided by N.
        out = DURATION_DIV.replace(out) { mr ->
            val div = mr.groupValues[1].toLongOrNull()?.takeIf { it > 0 } ?: 1
            (duration / div).toString()
        }
        // {utc:yyyy-MM-dd} style format specifiers on start/end.
        out = UTC_FMT.replace(out) { mr ->
            val t = if (mr.groupValues[1] == "utc" || mr.groupValues[1] == "start") startZ else endZ
            runCatching { DateTimeFormatter.ofPattern(mr.groupValues[2]).format(t) }.getOrDefault(mr.value)
        }

        val pairs = listOf(
            "{utc}" to start, "\${start}" to start, "{start}" to start, "\${timestamp}" to now,
            "{utcend}" to end, "\${end}" to end, "{end}" to end,
            "{lutc}" to now, "\${now}" to now, "{now}" to now, "{timestamp}" to now,
            "{duration}" to duration, "\${duration}" to duration,
            "{offset}" to (now - start).coerceAtLeast(0), "\${offset}" to (now - start).coerceAtLeast(0),
        )
        for ((k, v) in pairs) out = out.replace(k, v.toString())

        val parts = mapOf(
            "{Y}" to "%04d".format(startZ.year),
            "{m}" to "%02d".format(startZ.monthValue),
            "{d}" to "%02d".format(startZ.dayOfMonth),
            "{H}" to "%02d".format(startZ.hour),
            "{M}" to "%02d".format(startZ.minute),
            "{S}" to "%02d".format(startZ.second),
        )
        for ((k, v) in parts) out = out.replace(k, v)
        return out
    }

    private fun flussonic(url: String, start: Long, end: Long, mode: String): String? {
        val duration = (end - start).coerceAtLeast(60)
        val m = FLUSSONIC.find(url) ?: return null
        val base = m.groupValues[1]
        val channel = m.groupValues[2]
        val file = m.groupValues[3]
        val query = m.groupValues[4]
        val useTs = mode == "flussonic-ts" || file == "mpegts" || file.endsWith(".ts")
        return if (useTs) {
            "$base/$channel/timeshift_abs-$start.ts$query"
        } else {
            val stem = if (file.startsWith("video")) "video" else "index"
            "$base/$channel/$stem-$start-$duration.m3u8$query"
        }
    }

    /** Rewrites an Xtream-style live URL (host/live/u/p/id.ts or host/u/p/id) into the timeshift form. */
    private fun xtream(url: String, start: Long, end: Long): String? {
        val m = XC.find(url) ?: return null
        val base = m.groupValues[1]
        val user = m.groupValues[2]
        val pass = m.groupValues[3]
        val id = m.groupValues[4]
        val ext = m.groupValues[5].ifEmpty { "ts" }
        val minutes = ((end - start) / 60).coerceAtLeast(1)
        val t = DateTimeFormatter.ofPattern("yyyy-MM-dd:HH-mm").format(Instant.ofEpochSecond(start).atZone(zone))
        return "$base/timeshift/$user/$pass/$minutes/$t/$id.$ext"
    }

    companion object {
        private val FORMATTED = Regex("""\$\{\((b|e)\)([^}]+)\}""")
        private val DURATION_DIV = Regex("""\{duration:(\d+)\}""")
        private val UTC_FMT = Regex("""\{(utc|start|utcend|end):([^}]+)\}""")
        private val FLUSSONIC = Regex("""^(https?://[^/]+(?:/[^?]*)?)/([^/?]+)/([^/?]+)(\?.*)?$""")
        private val XC = Regex("""^(https?://[^/]+)/(?:live/)?([^/]+)/([^/]+)/(\d+)(?:\.(\w+))?$""")
    }
}
